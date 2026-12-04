package com.qr2017.game.net

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * 局域网对局的**主机**（开房间的那一头）。自己永远坐 0 号位（先手）。
 *
 * ## 线程模型（这块是这类代码最容易出错的地方）
 *
 * 三个线程：
 * - **accept 线程**：等连接，来一个就起一个会话；
 * - **读线程**：只做 `readLine` + `parse`，解析完立刻 `post` 到主线程；
 * - **广播线程**：每秒发一条 UDP「房间在这儿」，方便对方在列表里看到。
 *
 * **所有 adapter 调用都在主线程**（`post` 里）。读线程绝不直接碰棋盘 ——
 * 否则界面正在 `onDraw` 时棋盘被别的线程改了，轻则画面撕裂，重则
 * 数组越界崩溃，而且是那种一天复现一次、日志里什么都没有的崩溃。
 *
 * ## 权威性
 *
 * 主机是唯一权威：着法合法性由这里判，`tokens` 只有这里能改。
 * 客户端发来的着法先过 `adapter.play()`，非法就回 `ERR` 并补一条 `SYNC`，
 * 让它从正确局面重新对齐 —— 这比让它自己猜哪里错了可靠。
 */
class LanHost(
    private val adapter: LanGameAdapter,
    private val post: (Runnable) -> Unit,
    private val listener: LanSession.Listener
) : LanSession {

    /** 只有主线程会动这个列表。 */
    private val tokens = ArrayList<String>()

    private val writeLock = Any()
    private var writer: BufferedWriter? = null

    private var server: ServerSocket? = null
    @Volatile
    private var peer: Socket? = null
    private var udp: DatagramSocket? = null

    /**
     * 座位占没占。用 CAS 而不是「连上就置 true」：
     * accept 和 Hello 之间有几十毫秒空窗，两个人同时连进来时
     * 只看 `peerReady` 会让两个人都以为自己是唯一的对手。
     */
    private val slot = java.util.concurrent.atomic.AtomicBoolean(false)

    /** 主线程写、广播线程读，必须 volatile，否则广播会一直发到进程退出。 */
    @Volatile
    private var peerReady = false

    @Volatile
    private var closed = false

    override fun start() {
        Thread({ acceptLoop() }, "lan-host-accept").apply { isDaemon = true }.start()
        Thread({ broadcastLoop() }, "lan-host-udp").apply { isDaemon = true }.start()
    }

    private fun acceptLoop() {
        val ss: ServerSocket
        try {
            ss = ServerSocket(LanProto.PORT)
        } catch (e: Exception) {
            post { listener.onError("端口 ${LanProto.PORT} 打不开：${e.message ?: "未知原因"}") }
            return
        }
        server = ss
        post { listener.onWaiting() }

        while (!closed) {
            val s = try {
                ss.accept()
            } catch (e: Exception) {
                break
            }
            // 已经有对手了（或者刚有人占了位在握手）→ 回 FULL 就关，
            // 别让第三个人以为连上了
            if (!slot.compareAndSet(false, true)) {
                try {
                    val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    w.write(LanProto.encode(LanProto.Msg.Full) + "\n")
                    w.flush()
                } catch (_: Exception) {
                }
                try { s.close() } catch (_: Exception) {}
                continue
            }
            peer = s
            Thread({ serve(s) }, "lan-host-peer").apply { isDaemon = true }.start()
        }
    }

    private fun serve(s: Socket) {
        val reader = try {
            BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
        } catch (e: Exception) {
            post { listener.onError("连接建立失败") }
            return
        }

        // 握手阶段给 10 秒上限。
        //
        // 不加这条的话，任何连上来却不说话的连接（端口扫描、App 被杀在握手途中）
        // 会永远占着座位 —— 表现是「房间显示有人，但对方永远进不来，也踢不掉」。
        // 握手完成后必须把超时清回 0：对局中间的等待可能是几分钟，
        // 留着超时会把正常对局当成断线踢掉。
        try {
            s.soTimeout = 10_000
        } catch (_: Exception) {
        }
        var handshaken = false

        try {
            while (!closed) {
                // readLine 在对方断开时返回 null —— 这就是「对面走了」的唯一可靠信号
                val line = reader.readLine() ?: break
                val m = LanProto.parse(line) ?: continue
                if (!handshaken) {
                    if (m !is LanProto.Msg.Hello) break
                    handshaken = true
                    // 握手成功后取消读超时，正常对局的空档不该被判定为断线
                    runCatching { s.soTimeout = 0 }
                }
                post { handle(m) }
            }
        } catch (e: Exception) {
            // 静默断开（拔网线/切 Wi-Fi）在这条路径上，不打好过打一堆吓人的堆栈
        }
        dropPeer(if (handshaken) "对手离开了" else null)
    }

    /**
     * 放掉座位 + 清掉写端。
     *
     * [reason] 为 null 表示「还没握手就断了」，这种不值得弹窗打扰用户
     * （多半是有人扫端口或者对方的连接试探）。
     */
    private fun dropPeer(reason: String?) {
        if (closed) return
        slot.set(false)
        peer = null
        synchronized(writeLock) { writer = null }
        post {
            val wasReady = peerReady
            peerReady = false
            if (reason != null && wasReady) listener.onPeerLeft(reason)
        }
    }

    /** 主线程。 */
    private fun handle(m: LanProto.Msg) {
        when (m) {
            is LanProto.Msg.Hello -> {
                if (m.version != LanProto.VERSION) {
                    send(LanProto.Msg.Bye("版本不一致"))
                    listener.onError("对方版本不一致，双方都得是同一个版本")
                    return
                }
                if (m.gameId != adapter.gameId) {
                    send(LanProto.Msg.Bye("游戏不一致"))
                    listener.onError("对方开的不是 ${adapter.gameId}")
                    return
                }
                peerReady = true
                send(LanProto.Msg.Welcome(1))
                send(LanProto.Msg.Sync(tokens))
                listener.onReady(0)
                listener.onSync(tokens)
            }

            is LanProto.Msg.Move -> {
                if (!peerReady) return
                // 偶数手是主机（座位 0），奇数手是客机（座位 1）
                if (tokens.size % 2 != 1) {
                    send(LanProto.Msg.Err("还没轮到你"))
                    return
                }
                if (!adapter.play(m.token)) {
                    send(LanProto.Msg.Err("这步不合法"))
                    // 补一条全量，让它从正确局面重来，而不是各自猜
                    send(LanProto.Msg.Sync(tokens))
                    listener.onError("对方走了不合法的一步，已拒绝")
                    return
                }
                tokens.add(m.token)
                send(LanProto.Msg.Move(m.token))
                listener.onMove(m.token, 1)
            }

            is LanProto.Msg.Ping -> send(LanProto.Msg.Pong)
            // 对方礼貌退出：同样要放座位，否则「他退了我就再也开不了新一轮」
            is LanProto.Msg.Bye -> {
                // 先抓住 socket 再放座位 —— dropPeer 里会把 peer 置 null，
                // 顺序反了就关不掉，那个连接会一直挂到超时
                val s = peer
                dropPeer(m.reason.ifEmpty { "对手离开了" })
                try { s?.close() } catch (_: Exception) {}
            }
            else -> Unit
        }
    }

    override fun sendMove(token: String) {
        if (!peerReady) {
            listener.onError("对手还没连上")
            return
        }
        if (tokens.size % 2 != 0) {
            listener.onError("还没轮到你")
            return
        }
        if (!adapter.play(token)) {
            listener.onError("这步下不了")
            return
        }
        tokens.add(token)
        send(LanProto.Msg.Move(token))
        listener.onMove(token, 0)
    }

    /** 重开一局：清历史并让双方都从空局开始。 */
    fun restart() {
        tokens.clear()
        send(LanProto.Msg.Sync(tokens))
        listener.onSync(tokens)
    }

    fun hasPeer(): Boolean = peerReady

    private fun send(m: LanProto.Msg) {
        val line = LanProto.encode(m)
        synchronized(writeLock) {
            val w = writer ?: run {
                // 第一条消息时 writer 还没建（要等 socket 的 outputStream 可用）
                val out = peer?.getOutputStream() ?: return
                BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8)).also { writer = it }
            }
            try {
                w.write(line + "\n")
                w.flush()
            } catch (e: Exception) {
                // 写失败就是对方没了，交给读线程去报 onPeerLeft，这里不重复报
            }
        }
    }

    private fun broadcastLoop() {
        val sock = try {
            DatagramSocket().apply { broadcast = true }
        } catch (e: Exception) {
            return
        }
        udp = sock
        val payload = "${LanProto.DISCOVERY_MAGIC} ${LanProto.PORT} ${adapter.gameId}".toByteArray()
        // **不能写 `while (!closed && !peerReady)`**：
        // 一旦有了对手广播就永久停了，对手走了之后这个房间再也搜不到 ——
        // 表现是「第一局能玩，结束后对方在列表里找不到我了」。
        // 广播只是一秒一个几十字节的 UDP 包，一直发没有任何代价。
        while (!closed) {
            try {
                sock.send(
                    DatagramPacket(
                        payload, payload.size,
                        InetAddress.getByName("255.255.255.255"), LanProto.DISCOVERY_PORT
                    )
                )
            } catch (_: Exception) {
            }
            try {
                Thread.sleep(1000)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        if (peerReady) send(LanProto.Msg.Bye("主机关闭了房间"))
        try { peer?.close() } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        try { udp?.close() } catch (_: Exception) {}
    }
}
