package com.qr2017.game.hex

import com.qr2017.game.net.LanGameAdapter

/**
 * 六角棋联机适配器。token 是 `r,c`。
 *
 * **座位与颜色的绑定**：0 = 先手 = 上下连通（[Hex.SOUTH]），1 = 左右连通。
 * 这个绑定必须和 `HexLanBoard.bind` 里给 View 灌的局面一致 ——
 * 否则会出现「我明明连成左右了却判我输」。
 */
class HexLanAdapter : LanGameAdapter {
    val game = Hex()

    override val gameId = "hex"

    override fun play(token: String): Boolean {
        val p = token.split(',')
        if (p.size != 2) return false
        val r = p[0].toIntOrNull() ?: return false
        val c = p[1].toIntOrNull() ?: return false
        return game.place(r, c)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Hex()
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

    /** 六角棋没有和棋 —— 填满必然有一方连通，所以恒为 false。 */
    override fun isDraw() = game.draw

    override fun winnerSeat() = when (game.winner) {
        Hex.SOUTH -> 0
        Hex.EAST -> 1
        else -> -1
    }

    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Hex.SOUTH else Hex.EAST)

    override fun reset() = game.reset()
}
