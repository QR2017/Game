package com.qr2017.game.net

/**
 * 局域网对局的线路协议。纯 Kotlin，不碰 Android —— 所以能在 JVM 单测里直接跑。
 *
 * ## 为什么是「一行一条」的文本，不是 JSON
 *
 * 只有十来种消息、字段都是整数和短串，引一个 JSON 库（或手写解析器）换来的
 * 是几百行代码和一堆边界情况。文本协议的好处：
 * - 抓包能直接看懂（`MOVE 7,7`），出问题时不用再写解码脚本；
 * - 单测里构造消息就是拼一个字符串；
 * - 没有反射，混淆后也不会坏。
 *
 * 代价是 token 里不能有空格和换行 —— **这是硬约束**，编码时由各游戏的
 * `LanGameAdapter` 保证（五子棋的 token 是 `r,c`，天然安全）。
 *
 * ## 两处容易踩的地方
 *
 * 1. **TCP 是字节流不是消息流**：一次 write 可能被拆成两次 recv，两次 write
 *    也可能粘成一次 recv。所以必须靠行分隔符切帧，不能假设「一次读=一条消息」。
 * 2. **`SYNC 0` 是合法消息**（开局/重开都是它），解析时不能把空列表当成错误。
 */
object LanProto {

    /** 协议版本。字段变了就 +1，主机见到不认识的版本直接拒绝，别硬着头皮跑。 */
    const val VERSION = 2

    /** 对局端口。固定端口是为了让别人能直接用 IP 加进来，不用输端口号。 */
    const val PORT = 45771

    /** 房间广播端口。主机每秒往这个端口发一条「我这儿有房间」。 */
    const val DISCOVERY_PORT = 45772

    /** 广播报文开头。带上它才认，免得把别人的 UDP 包当成房间。 */
    const val DISCOVERY_MAGIC = "QRGAME1"

    sealed class Msg {
        /** 客户端连上后第一句：我是谁、玩哪个游戏。 */
        data class Hello(val version: Int, val gameId: String) : Msg()

        /** 主机回：你坐哪一边。0 = 先手（黑），1 = 后手（白）。 */
        data class Welcome(val seat: Int) : Msg()

        /** 全量着法。**永远发全量**，重连时客户端从空局重放，不做增量补发。 */
        data class Sync(val tokens: List<String>) : Msg()

        /** 一步棋。主机校验通过后广播，发送方也要等这条回声才落子。 */
        data class Move(val token: String) : Msg()

        /** 主机拒绝：不是你的回合 / 着法非法。 */
        data class Err(val reason: String) : Msg()

        /**
         * 换游戏。**只允许在开局前换**（着法数 0）。
         *
         * 两边必须一起换：主机换完发这条，客户端收到后才跟着切，
         * 否则一边下象棋一边下跳棋，第一步就会互相拒绝。
         */
        data class Game(val gameId: String) : Msg()

        /** 主动告辞。 */
        data class Bye(val reason: String) : Msg()

        /** 房间满了。 */
        object Full : Msg()

        object Ping : Msg()
        object Pong : Msg()
    }

    fun encode(m: Msg): String = when (m) {
        is Msg.Hello -> "HELLO $VERSION ${m.gameId}"
        is Msg.Welcome -> "WELCOME ${m.seat}"
        is Msg.Sync ->
            if (m.tokens.isEmpty()) "SYNC 0"
            else "SYNC ${m.tokens.size} ${m.tokens.joinToString(" ")}"
        is Msg.Move -> "MOVE ${m.token}"
        is Msg.Err -> "ERR ${m.reason}"
        is Msg.Game -> "GAME ${m.gameId}"
        is Msg.Bye -> "BYE ${m.reason}"
        Msg.Full -> "FULL"
        Msg.Ping -> "PING"
        Msg.Pong -> "PONG"
    }

    /** 解析一条（不含换行的）消息。认不出来一律返回 null，由调用方决定是断线还是忽略。 */
    fun parse(line: String): Msg? {
        val s = line.trim()
        if (s.isEmpty()) return null
        val p = s.split(' ')
        return when (p[0]) {
            "HELLO" -> {
                val v = p.getOrNull(1)?.toIntOrNull() ?: return null
                val id = p.getOrNull(2) ?: return null
                if (id.isEmpty()) return null
                Msg.Hello(v, id)
            }
            "WELCOME" -> Msg.Welcome(p.getOrNull(1)?.toIntOrNull() ?: return null)
            "SYNC" -> {
                val n = p.getOrNull(1)?.toIntOrNull() ?: return null
                // 数量必须和实际 token 数对得上，否则就是坏包，宁可断线也别半懂不懂地重放
                if (n < 0 || p.size - 2 != n) return null
                Msg.Sync(if (n == 0) emptyList() else p.subList(2, p.size))
            }
            "MOVE" -> Msg.Move(p.getOrNull(1) ?: return null)
            "ERR" -> Msg.Err(p.drop(1).joinToString(" ").ifEmpty { "?" })
            "GAME" -> {
                val id = p.getOrNull(1) ?: return null
                if (id.isEmpty()) return null
                Msg.Game(id)
            }
            "BYE" -> Msg.Bye(p.drop(1).joinToString(" ").ifEmpty { "?" })
            "FULL" -> Msg.Full
            "PING" -> Msg.Ping
            "PONG" -> Msg.Pong
            else -> null
        }
    }
}
