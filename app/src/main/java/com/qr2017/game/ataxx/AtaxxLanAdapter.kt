package com.qr2017.game.ataxx

import com.qr2017.game.net.LanGameAdapter

/**
 * 同化棋接局域网。
 *
 * token 是 `"from,to"`（两个格子下标）。同化棋一步必须带上「从哪跳到哪」，
 * 只给落点无法复原 —— 相邻格是复制（原子留子）、隔一格是跳跃（原子变空），
 * 这两种的差别全在 from 上。
 *
 * ## 走过一手可能连走两次
 *
 * [Ataxx.nextTurn] 里，换手后如果对方**一步都走不了**，会「过一手」把 turn
 * 换回来（标准 Ataxx 的 pass 规则）。所以轮次不能用 token 数目判断，
 * 必须问规则层，见 [isMyTurn]。
 */
class AtaxxLanAdapter : LanGameAdapter {

    val game = Ataxx()

    override val gameId: String = "ataxx"

    override fun play(token: String): Boolean {
        val (f, t) = split(token) ?: return false
        return game.move(f, t) >= 0
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Ataxx()
        for (t in tokens) {
            val (f, to) = split(t) ?: return false
            if (g.move(f, to) < 0) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver(): Boolean = game.isOver

    /** 同化棋没有「和棋」概念上的单独标记，`winner == 0` 就是平。 */
    override fun isDraw(): Boolean = game.isOver && game.winner == 0

    override fun winnerSeat(): Int = when (game.winner) {
        Ataxx.P1 -> 0
        Ataxx.P2 -> 1
        else -> -1
    }

    override fun isMyTurn(seat: Int): Boolean {
        if (game.isOver) return false
        return game.turn == (if (seat == 0) Ataxx.P1 else Ataxx.P2)
    }

    override fun reset() = game.newGame()

    private fun split(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val f = p[0].toIntOrNull() ?: return null
        val t = p[1].toIntOrNull() ?: return null
        if (f !in 0 until Ataxx.CELLS || t !in 0 until Ataxx.CELLS) return null
        return f to t
    }
}
