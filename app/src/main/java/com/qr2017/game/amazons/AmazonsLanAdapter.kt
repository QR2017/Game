package com.qr2017.game.amazons

import com.qr2017.game.net.LanGameAdapter

/**
 * 亚马逊棋联机适配器。token 是 `from,to,arrow` 三段。
 *
 * **必须一整手一个 token**：拆成两条的话，「走了一步还没射箭」就成了
 * 真实存在的中间态，任何一方断线重连都会卡在半手棋上。
 */
class AmazonsLanAdapter : LanGameAdapter {
    val game = Amazons()

    override val gameId = "amazons"

    override fun play(token: String): Boolean {
        val p = token.split(',')
        if (p.size != 3) return false
        val f = p[0].toIntOrNull() ?: return false
        val t = p[1].toIntOrNull() ?: return false
        val a = p[2].toIntOrNull() ?: return false
        return game.play(f, t, a)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Amazons()
        for (tok in tokens) {
            val p = tok.split(',')
            if (p.size != 3) return false
            val f = p[0].toIntOrNull() ?: return false
            val t = p[1].toIntOrNull() ?: return false
            val a = p[2].toIntOrNull() ?: return false
            if (!g.play(f, t, a)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.winner != 0

    override fun isDraw() = false

    override fun winnerSeat() = when (game.winner) {
        Amazons.A -> 0
        Amazons.B -> 1
        else -> -1
    }

    override fun isMyTurn(seat: Int) =
        game.winner == 0 && game.turn == (if (seat == 0) Amazons.A else Amazons.B)

    /**
     * 开局是固定摆位，两边各自 reset 就一致 —— 不需要第 0 手。
     */
    override fun reset() = game.reset()
}
