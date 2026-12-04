package com.qr2017.game.net

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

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
    private val adapter: LanGameAdapter,
    private val post: (Runnable) -> Unit,
    private val listener: LanSession.Listener
) : LanSession {

    private val writeLock = Any()
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null

    /** 主机分配的座位。0 先手 / 1 后手。握手前是 -1。 */
    @Volatile
    private var seat = -1

    @Volatile
    private var closed = false

    override fun start() {
        Thread({ run() }, "lan-client").apply { isDaemon = true }.start()
    }

    private fun run() {
        val s = Socket()
        try {
            // 4 秒够扫一遍常见家用网络了；再长就是对方根本没开房间
            s.connect(InetSocketAddress(host, LanProto.PORT), 4000)
        } catch (e: Exception) {
            post { listener.onError("连不上 $host：${e.message ?: "超时"}") }
            return
        }
        socket = s

        val reader: BufferedReader
        try {
            writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
        } catch (e: Exception) {
            post { listener.onError("连接建立失败") }
            return
        }

        send(LanProto.Msg.Hello(LanProto.VERSION, adapter.gameId))

        try {
            while (!closed) {
                val line = reader.readLine() ?: break
                val m = LanProto.parse(line) ?: continue
                post { handle(m) }
            }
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
                seat = m.seat
                listener.onReady(m.seat)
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
        send(LanProto.Msg.Move(token))
    }

    private fun send(m: LanProto.Msg) {
        val line = LanProto.encode(m)
        synchronized(writeLock) {
            val w = writer ?: return
            try {
                w.write(line + "\n")
                w.flush()
            } catch (_: Exception) {
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        if (seat >= 0) send(LanProto.Msg.Bye("我退出了"))
        try { socket?.close() } catch (_: Exception) {}
    }
}
