package com.qr2017.game.santorini

import com.qr2017.game.net.LanGameAdapter

/**
 * 圣托里尼的联机适配器。
 *
 * token 是 `from,to,build` 三个格子下标；胜利那手建造位写 -1。
 * 一手包含移动+建造两步，所以轮次问 [Santorini.turn] 即可。
 */
class SantoriniLanAdapter : LanGameAdapter {
    val game = Santorini()

    override val gameId = "santorini"

    override fun play(token: String): Boolean = game.playToken(token)

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Santorini()
        for (t in tokens) {
            if (!g.playToken(t)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver

    override fun isDraw() = false   // 一方动不了就直接判负，没有和棋

    override fun winnerSeat() = game.winner

    override fun isMyTurn(seat: Int) = game.isMyTurnSeat(seat)

    override fun reset() = game.reset()
}