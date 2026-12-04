package com.qr2017.game.gomoku

import com.qr2017.game.net.LanGameAdapter

/**
 * 把五子棋接到局域网协议上。
 *
 * 五子棋的 token 就是 `"r,c"` —— 天然不含空格，符合 [com.qr2017.game.net.LanProto]
 * 的文本协议约束。**不传整个棋盘**：对方只收到「第 r 行第 c 列」，
 * 自己那份 [Gomoku] 按顺序落子，两边局面因此必然一致。
 *
 * 为什么不让服务端下发局面快照：快照要序列化 225 个格子，每步都发既费流量
 * 又多一套「快照怎么校验」的逻辑；而重放本身就是现成的（[Gomoku.serialize]
 * 的格式就是全量），出问题直接重放全部 token 即可。
 */
class GomokuLanAdapter : LanGameAdapter {

    val game = Gomoku()

    override val gameId: String = "gomoku"

    override fun play(token: String): Boolean {
        val (r, c) = split(token) ?: return false
        return game.place(r, c)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Gomoku()
        for (t in tokens) {
            val (r, c) = split(t) ?: return false
            if (!g.place(r, c)) return false
        }
        // 全部走通才搬到真身，中途失败不留半拉子局面
        game.copyFrom(g)
        return true
    }

    override fun isOver(): Boolean = game.isOver

    override fun isDraw(): Boolean = game.draw

    override fun winnerSeat(): Int = when (game.winner) {
        Gomoku.BLACK -> 0
        Gomoku.WHITE -> 1
        else -> -1
    }

    /** 五子棋不会跳过，双方严格轮流，所以比 `turn` 就够。 */
    override fun isMyTurn(seat: Int): Boolean =
        game.turn == (if (seat == 0) Gomoku.BLACK else Gomoku.WHITE)

    override fun reset() = game.reset()

    /** `"7,7"` → (7,7)。格式不对一律 null，绝不猜。 */
    private fun split(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val r = p[0].toIntOrNull() ?: return null
        val c = p[1].toIntOrNull() ?: return null
        if (r !in 0 until game.size || c !in 0 until game.size) return null
        return r to c
    }
}
