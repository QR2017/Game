package com.qr2017.game.net

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 局域网对局的**客机**（加入房间的那一头）。座位由主机分配。
 *
 * 跟 [LanHost] 一样：读线程只解析，局面只在主线程改。
 *
 * ## 一条容易忘的规矩
 *
 * **客户端绝不本地先行落子。** 点了之后只发 `MOVE`，等主机把同一条 `MOVE`
 * 广播回来才真正落子。看起来慢了十几毫秒，但换来的是「双方看到的局面
 * 一定一致」—— 本地先落、再被主机拒绝时回滚，那种闪一下又消失的棋子
 * 比慢一点点难受得多。
 */
class LanClient(
    private val host: String,
    adapter: LanGameAdapter,
    private val post: (Runnable) -> Unit,
    private val listener: LanSession.Listener
) : LanSession {

    /**
     * 当前规则层。**可能被主机换掉**，所以不能是 `val`。
     *
     * 读线程要读 `adapter.gameId` 发握手，主线程会换它 —— 必须 volatile。
     */
    @Volatile
    private var adapter: LanGameAdapter = adapter

    /**
     * 出站写专用线程。**跟 [LanHost] 同一个理由**：
     *
     * `sendMove()` 是用户点击触发的（主线程），Android 不允许在主线程做网络 I/O。
     * 原来直接写 → 抛 `NetworkOnMainThreadException` → 被 `catch` 吞掉，
     * 表现为「点了棋但对方没反应」，而且一点提示都没有。
     */
    private val writeExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "lan-client-write").apply { isDaemon = true }
    }

    /** 只在写线程/初始化时赋值。
     *
     * **必须 volatile**：它在读线程（run）里赋值、在写线程（writeExec）里读，
     * 普通字段的跨线程可见性没保证 —— 写线程可能长期看到 null，
     * 然后所有 send 都默默 return。这种 bug 概率很低但一旦发生就是「什么都没发」。
     */
    @Volatile
    private var writer: BufferedWriter? = null

    private var socket: Socket? = null

    /** 主机分配的座位。0 先手 / 1 后手。握手前是 -1。 */
    @Volatile
    private var seat = -1

    @Volatile
    private var closed = false

    override fun start() {
        Thread({ run() }, "lan-client").apply { isDaemon = true }.start()
    }

    private fun run() {
        // 连不上时重试：Wi-Fi 刚切换、对方刚点「开房」的前一秒，
        // 第一次被拒很常见，直接报错会让人以为“坏了”。
        //
        // **端口被拒也必须重试。** 原来这里写的是 `if (e is ConnectException) break`，
        // 理由是“端口被拒重试也无用”—— 但 `LanHost.start()` 是**异步绑定**的，
        // 主机线程还没把 ServerSocket 绑上时，客户端拿到的正好就是 ConnectException。
        // 于是“对方刚点开房、我同时点加入”这种最常见的操作反而必输，
        // CI 上那条「第一个人没连上」就是这么挂的（本机快，看不出来）。
        // 真没开房间时多等 500ms 再报错完全可以接受。
        var last: Exception? = null
        var s: Socket? = null
        for (attempt in 0 until 3) {
            // **每次都要新建 Socket。**
            // 用过的 Socket 失败后状态已经废了，拿它再 connect() 会直接抛
            // “already connected / closed”，重试就成了假动作。
            val sock = Socket()
            try {
                sock.connect(InetSocketAddress(host, LanProto.PORT), 4000)
                s = sock
                last = null
                break
            } catch (e: Exception) {
                last = e
                try { sock.close() } catch (_: Exception) {}
                // 端口被拒后马上重试没意义，但等 250ms 让对面把端口绑上是有效的
                try { Thread.sleep(250) } catch (_: InterruptedException) { break }
            }
        }
        val connected = s
        if (connected == null) {
            val e = last ?: Exception("未知")
            // **失败原因必须区分**，否则只会看到一个干巴巴的「连不上」：
            // - ConnectException(refused) = 对方端口没开：房间页已经退出，或对方是旧版本
            // - SocketTimeoutException = 包发出去了没人应：**AP 隔离**或防火墙，最常见
            // - NoRouteToHost / Unreachable = 手机不在同一个子网（双频路由常见）
            // - UnknownHostException = 显示的 IP 不是合法地址（IPv6 混进来的典型症状）
            val kind = when (e) {
                is java.net.ConnectException -> "对方没有开房间（端口被拒）"
                is java.net.SocketTimeoutException -> "连不通：多半是路由器开了 AP 隔离，或两台不在同一子网"
                is java.net.NoRouteToHostException -> "两台手机不在同一个网络里"
                is java.net.UnknownHostException -> "地址格式不对：$host"
                else -> e.javaClass.simpleName + ": " + (e.message ?: "未知")
            }
            post { listener.onError("连不上 $host —— $kind") }
            return
        }
        socket = connected
        // 小包不用等 Nagle 攒够一车：一步棋就十几个字节，攒起来只会平白多几十毫秒
        runCatching { connected.tcpNoDelay = true }
        post { listener.onDiag("已连上 $host，发送握手…") }

        val reader: BufferedReader
        try {
            // 连上之后也给个读超时。
            // 不给的话，对方接受了连接却一句不说（比如它那边崩在握手前），
            // 客户端会永远停在「正在连接…」—— 这种「什么都不发生」比报错难查一百倍。
            connected.soTimeout = 10_000
            writer = BufferedWriter(OutputStreamWriter(connected.getOutputStream(), Charsets.UTF_8))
            reader = BufferedReader(InputStreamReader(connected.getInputStream(), Charsets.UTF_8))
        } catch (e: Exception) {
            post { listener.onError("连接建立失败：${e.javaClass.simpleName}") }
            try { connected.close() } catch (_: Exception) {}
            return
        }

        send(LanProto.Msg.Hello(LanProto.VERSION, adapter.gameId))

        // 收到第一条真正的应答就把读超时撤掉：对局中的空档可能是几分钟
        var greeted = false
        try {
            while (!closed) {
                val line = reader.readLine() ?: break
                val m = LanProto.parse(line) ?: continue
                if (!greeted && (m is LanProto.Msg.Welcome || m is LanProto.Msg.Full || m is LanProto.Msg.Bye)) {
                    greeted = true
                    runCatching { connected.soTimeout = 0 }
                }
                post { handle(m) }
            }
        } catch (e: java.net.SocketTimeoutException) {
            // 握手期超时 ⇒ 对方没应答，说清楚是「没回应」而不是「断了」
            post { listener.onError("对方没有应答（10 秒）—— 确认对方还停在等待页面") }
            return
        } catch (_: Exception) {
        }

        if (!closed) {
            post {
                if (seat >= 0) listener.onPeerLeft("主机断开了")
                else listener.onError("对方没有应答")
            }
        }
    }

    /** 主线程。 */
    private fun handle(m: LanProto.Msg) {
        when (m) {
            is LanProto.Msg.Welcome -> {
                // 握手只发生一次；之后再收到 WELCOME 就是**房主换了先后手**。
                //
                // 两者必须分开处理：onReady 会挂上整个对局页，
                // 对局中再走一遍等于重进房间。换座只要重绑棋盘 + 刷新标签。
                val wasSeated = seat >= 0
                seat = m.seat
                if (wasSeated) {
                    listener.onDiag("房主换了先后手，座位 ${m.seat}")
                    listener.onSeatChanged(m.seat)
                } else {
                    listener.onDiag("握手完成，座位 ${m.seat}")
                    listener.onReady(m.seat)
                }
            }

            is LanProto.Msg.Sync -> {
                // 全量重放：非法就整体作废，别留一个半拉子局面
                if (!adapter.replayAll(m.tokens)) {
                    listener.onError("对方发来的局面对不上，已断开")
                    close()
                    return
                }
                listener.onSync(m.tokens)
            }

            is LanProto.Msg.Move -> {
                if (!adapter.play(m.token)) {
                    listener.onError("收到一步下不了的棋，已忽略")
                    return
                }
                // 刚才是对方走的，对方座位 = 1 - 我
                listener.onMove(m.token, 1 - seat.coerceAtLeast(0))
            }

            is LanProto.Msg.Err -> listener.onError(m.reason)

            /**
             * 主机换了棋类。
             *
             * 客户端**没有拒绝权**：房间的棋类以主机为准，否则两边各持一套
             * 就会永远对不上。这里只建一次实例，交给会话持有，
             * 界面再从会话里取 —— **绝不能界面另建一个**，
             * 那样画面走了一步而校验层不知道。
             */
            is LanProto.Msg.Game -> {
                // 已经是这个游戏了就别重建：
                // 换掉实例会让调用方（界面 / 测试）持有的引用变成旧的，
                // 那种「明明落子了但棋盘没变」最难查。
                if (m.gameId == adapter.gameId) return
                val next = LanBoards.byId(m.gameId)
                if (next == null) {
                    listener.onError("对方换成了不认识的游戏（${m.gameId}）")
                    close()
                    return
                }
                adapter = next.newAdapter()
                listener.onGameChanged(m.gameId)
            }

            is LanProto.Msg.Bye -> {
                listener.onPeerLeft(m.reason)
            }
            is LanProto.Msg.Full -> {
                listener.onError("房间已经满了")
                close()
            }
            is LanProto.Msg.Ping -> send(LanProto.Msg.Pong)
            else -> Unit
        }
    }

    override fun sendMove(token: String) {
        if (seat < 0) {
            listener.onError("还没连上")
            return
        }
        // 本地也问一次规则层：黑白棋会跳过，奇偶判断在这里同样会错。
        // 真正的权威仍是主机，这里只是为了不让玩家白点一下。
        //
        // 用 canPlay 而不是 isMyTurn：军棋布阵阶段两边同时能动手，
        // 「轮到谁」回答不了「这一条能不能发」。
        if (!adapter.canPlay(seat, token)) {
            listener.onError("还没轮到你")
            return
        }
        send(LanProto.Msg.Move(token))
    }

    /** 握手完成没：拿到座位算真连上了。给测试和界面状态判断用。 */
    fun hasSeat(): Boolean = seat >= 0

    override fun setAdapter(adapter: LanGameAdapter) {
        this.adapter = adapter
    }

    override fun lastAdapter(): LanGameAdapter = adapter

    private fun send(m: LanProto.Msg) {
        val line = LanProto.encode(m)
        try {
            // 一定要移到写线程：主线程写 socket 在真机上直接抛异常
            writeExec.execute {
                try {
                    val w = writer ?: return@execute
                    w.write(line + "\n")
                    w.flush()
                } catch (_: Exception) {
                    // 对方没了。交给读线程报 onPeerLeft，这里不重复报
                }
            }
        } catch (_: Exception) {
            // 线程池已关，丢弃
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        // Bye 要先排队、给它时间发出去，然后才关 socket —— 否则对方只会看到
        // 一条断开的连接，还以为是我这边崩了
        if (seat >= 0) send(LanProto.Msg.Bye("我退出了"))
        writeExec.shutdown()
        try { writeExec.awaitTermination(300, TimeUnit.MILLISECONDS) } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
    }
}
