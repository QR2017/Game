package com.qr2017.game.connect6

import com.qr2017.game.net.LanGameAdapter

/**
 * 六子棋的联机适配器。
 *
 * token 是 `r,c`，和五子棋一样 —— 但**轮次绝不能用着法数奇偶推**：
 * 每回合要落两颗，同一方会连发两次 token。只能问规则层的 [Connect6.turn]
 * 和 [Connect6.stonesLeft]（见 [Connect6.isMyTurnSeat]）。
 */
class Connect6LanAdapter : LanGameAdapter {
    val game = Connect6()

    override val gameId = "connect6"

    override fun play(token: String): Boolean {
        val p = token.split(',')
        if (p.size != 2) return false
        val r = p[0].toIntOrNull() ?: return false
        val c = p[1].toIntOrNull() ?: return false
        return game.place(r, c)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Connect6()
        for (t in tokens) {
            val p = t.split(',')
            if (p.size != 2) return false
            val r = p[0].toIntOrNull() ?: return false
            val c = p[1].toIntOrNull() ?: return false
            if (!g.place(r, c)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.draw

    override fun winnerSeat() = when (game.winner) {
        Connect6.BLACK -> 0
        Connect6.WHITE -> 1
        else -> -1
    }

    /** 座位 0 = 黑（先手），1 = 白。一回合两子，所以只能问规则层。 */
    override fun isMyTurn(seat: Int) = game.isMyTurnSeat(seat)

    override fun reset() = game.reset()
}