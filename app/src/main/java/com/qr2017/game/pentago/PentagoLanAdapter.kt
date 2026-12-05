package com.qr2017.game.pentago

import com.qr2017.game.net.LanGameAdapter

/**
 * Pentago 联机适配器。token 是 `r,c,quad,dir` 四段，dir 用 1 / -1。
 *
 * **一整回合一个 token**：`r,c` 单独发出去会造出「放了珠子还没转」的
 * 中间态，而那个态在规则里不存在，重放时会卡死。
 */
class PentagoLanAdapter : LanGameAdapter {
    val game = Pentago()

    override val gameId = "pentago"

    override fun play(token: String): Boolean {
        val p = token.split(',')
        if (p.size != 4) return false
        val r = p[0].toIntOrNull() ?: return false
        val c = p[1].toIntOrNull() ?: return false
        val q = p[2].toIntOrNull() ?: return false
        val d = p[3].toIntOrNull() ?: return false
        return game.play(r, c, q, d)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Pentago()
        for (t in tokens) {
            val p = t.split(',')
            if (p.size != 4) return false
            val r = p[0].toIntOrNull() ?: return false
            val c = p[1].toIntOrNull() ?: return false
            val q = p[2].toIntOrNull() ?: return false
            val d = p[3].toIntOrNull() ?: return false
            if (!g.play(r, c, q, d)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.draw

    override fun winnerSeat() = when (game.winner) {
        Pentago.W -> 0
        Pentago.B -> 1
        else -> -1
    }

    /** 座位 0 = 白（先手），1 = 黑。旋转强制，所以没有"连走两手"的情况。 */
    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Pentago.W else Pentago.B)

    override fun reset() = game.reset()
}
