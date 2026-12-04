package com.qr2017.game.connect4

import com.qr2017.game.net.LanGameAdapter

/**
 * 四子棋接局域网。
 *
 * token 就是列号（`"3"`）—— 四子棋没有「选子再落子」，点一列棋子自己掉下去，
 * 所以一步的全部信息就是一个列号。
 *
 * 注意 [Connect4.place] 只吃列号、行由 `landingRow()` 算出来，
 * 所以对面收到 `"3"` 之后自己算落点，两边结果必然一致（重力是确定的）。
 */
class Connect4LanAdapter : LanGameAdapter {

    val game = Connect4()

    override val gameId: String = "connect4"

    override fun play(token: String): Boolean {
        val c = token.toIntOrNull() ?: return false
        if (c !in 0 until game.cols) return false
        return game.place(c)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Connect4()
        for (t in tokens) {
            val c = t.toIntOrNull() ?: return false
            if (!g.place(c)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver(): Boolean = game.isOver

    override fun isDraw(): Boolean = game.draw

    override fun winnerSeat(): Int = when (game.winner) {
        Connect4.RED -> 0
        Connect4.YELLOW -> 1
        else -> -1
    }

    /** 四子棋严格轮流，不跳过，比 turn 就够。 */
    override fun isMyTurn(seat: Int): Boolean =
        game.turn == (if (seat == 0) Connect4.RED else Connect4.YELLOW)

    override fun reset() = game.reset()
}
