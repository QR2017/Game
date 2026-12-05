package com.qr2017.game.quoridor

import com.qr2017.game.net.LanGameAdapter

/**
 * 步步围的联机适配器。
 *
 * token 三种形态：`p{r},{c}` 走子 / `h{r},{c}` 横墙 / `v{r},{c}` 竖墙。
 * 走子和放墙都在同一手上换人，所以轮次直接问 [Quoridor.turn]。
 */
class QuoridorLanAdapter : LanGameAdapter {
    val game = Quoridor()

    override val gameId = "quoridor"

    override fun play(token: String): Boolean = game.play(token)

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Quoridor()
        for (t in tokens) {
            if (!g.play(t)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver

    override fun isDraw() = false   // 被封死才会结束，没有和棋

    override fun winnerSeat() = game.winner

    override fun isMyTurn(seat: Int) = game.isMyTurnSeat(seat)

    override fun reset() = game.reset()
}