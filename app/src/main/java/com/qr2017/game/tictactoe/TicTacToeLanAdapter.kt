package com.qr2017.game.tictactoe

import com.qr2017.game.net.LanGameAdapter

/**
 * 井字棋的联机适配器。
 *
 * token 是**一个格子下标**（`"4"`），不是 `r,c` —— 3×3 只有九格，
 * 一个数字比 `1,2` 省一半字节，肉眼读日志也好认。
 *
 * 轮次不能按着法奇偶推？这里**可以**（没有跳过、没有额外回合），
 * 但仍然照规矩问规则层：[TicTacToe.turn] 是唯一真相源，
 * 以后万一加「三子连成后继续下」之类变体也不会错。
 */
class TicTacToeLanAdapter : LanGameAdapter {
    val game = TicTacToe()

    override val gameId = "tictactoe"

    override fun play(token: String): Boolean {
        val i = token.toIntOrNull() ?: return false
        if (i !in 0 until TicTacToe.CELLS) return false
        return game.place(i / TicTacToe.SIZE, i % TicTacToe.SIZE)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = TicTacToe()
        for (t in tokens) {
            val i = t.toIntOrNull() ?: return false
            if (i !in 0 until TicTacToe.CELLS) return false
            if (!g.place(i / TicTacToe.SIZE, i % TicTacToe.SIZE)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.draw

    override fun winnerSeat() = when (game.winner) {
        TicTacToe.X -> 0
        TicTacToe.O -> 1
        else -> -1
    }

    /** 座位 0 = 叉（先手），1 = 圈。 */
    override fun isMyTurn(seat: Int) = !game.isOver && game.turn == (if (seat == 0) TicTacToe.X else TicTacToe.O)

    override fun reset() = game.reset()
}