package com.qr2017.game.othello

import com.qr2017.game.net.LanGameAdapter

/**
 * 黑白棋接局域网。
 *
 * token 是 `"r,c"`。
 *
 * ## 这里最容易错的一点：黑白棋会「跳过」
 *
 * 一方下完后如果对方无子可下，[Othello.place] 会把 `turn` **留在自己这边**
 * （`lastSkipped` 记下被跳过的一方）。所以「谁走」**不能用着法数奇偶判断**，
 * 必须看 [Othello.turn]。网络层原来按 `tokens.size % 2` 判轮次，
 * 接到黑白棋上就会把该连下的那一方误判成「还没轮到你」。
 */
class OthelloLanAdapter : LanGameAdapter {

    val game = Othello()

    override val gameId: String = "othello"

    override fun play(token: String): Boolean {
        val (r, c) = split(token) ?: return false
        return game.place(r, c)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Othello()
        for (t in tokens) {
            val (r, c) = split(t) ?: return false
            if (!g.place(r, c)) return false
        }
        // Othello 没有 copyFrom，走它自己的存档格式搬状态
        return game.deserialize(g.serialize())
    }

    override fun isOver(): Boolean = game.isOver

    override fun isDraw(): Boolean = game.isOver && game.winner() == 0

    override fun winnerSeat(): Int = when (game.winner()) {
        Othello.BLACK -> 0
        Othello.WHITE -> 1
        else -> -1
    }

    /** `turn == 0` 是终局（双方都无子可下），这时谁都不该再走。 */
    override fun isMyTurn(seat: Int): Boolean {
        val t = game.turn
        if (t == Othello.EMPTY) return false
        return t == (if (seat == 0) Othello.BLACK else Othello.WHITE)
    }

    override fun reset() = game.reset()

    private fun split(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val r = p[0].toIntOrNull() ?: return null
        val c = p[1].toIntOrNull() ?: return null
        if (r !in 0 until game.size || c !in 0 until game.size) return null
        return r to c
    }
}
