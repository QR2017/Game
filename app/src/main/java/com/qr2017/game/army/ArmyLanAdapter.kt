package com.qr2017.game.army

import com.qr2017.game.net.LanGameAdapter

/**
 * 陆战棋的联机适配器。
 *
 * ## 和明棋最大的不同：这里藏着不能说的信息
 *
 * 军棋是**隐藏信息**游戏 —— 对方的子平时看不见兵种。而现有联机协议
 * 是「两边各自重放同一串 token」，重放出来的是一模一样的完整局面，
 * 等于把双方的布阵都摆在桌上。**这条路走不通。**
 *
 * 所以联机版改成 **主机当裁判**：
 *
 * - 主机拿完整局面（就是本类里的 `game`），负责判合法性、判胜负；
 * - 客户端只拿 [Army.viewFor] 下发的**自己视角**（对方的子一律是 `?`）；
 * - 客户端发上来的 token 先在主机校验，通过了才广播。
 *
 * token 形态：`f,t`（起点、终点）。布阵不上线 —— 联机版双方都用
 * [Army.setupDefault] 的默认布阵（见 `ArmyLanBoard` 注释），
 * 这样两边起始局面确定且可重放，先保证能下。
 *
 * ## 裁判模式下客户端这份 `game` 是「影子」
 *
 * 客户端重放 token 只是为了让 [ArmyView] 有东西可画；
 * 它算出来的胜负不作为权威，一切以主机下发的同步为准。
 * 因此 [game] 里对方的子对客户端而言**确实是暗的** —— 重放时
 * 也会走真实规则，但客户端看不到真实身份，这正是想要的效果。
 */
class ArmyLanAdapter : LanGameAdapter {

    val game = Army()

    override val gameId = "army"

    init {
        // 开局就把双方按默认布阵铺好 —— 联机版不做布阵阶段。
        game.setupDefault(Army.RED)
        game.setupDefault(Army.BLUE)
        game.finishSetup()
    }

    override fun play(token: String): Boolean {
        val (f, t) = two(token) ?: return false
        return game.move(f, t)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = fresh()
        for (tk in tokens) {
            val (f, t) = two(tk) ?: return false
            if (!g.move(f, t)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver

    override fun isDraw() = false   // 军棋没有和棋

    override fun winnerSeat() = when (game.winner) {
        Army.RED -> 0
        Army.BLUE -> 1
        else -> -1
    }

    /** 座位 0 = 红（先手），1 = 蓝。 */
    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Army.RED else Army.BLUE)

    override fun reset() {
        game.deserialize(fresh().serialize())
    }

    /** 一个新铺好默认布阵的开局局面。 */
    private fun fresh(): Army {
        val g = Army()
        g.setupDefault(Army.RED)
        g.setupDefault(Army.BLUE)
        g.finishSetup()
        return g
    }

    private fun two(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val f = p[0].toIntOrNull() ?: return null
        val t = p[1].toIntOrNull() ?: return null
        if (f !in 0 until Army.CELLS) return null
        if (t !in 0 until Army.CELLS) return null
        return f to t
    }
}