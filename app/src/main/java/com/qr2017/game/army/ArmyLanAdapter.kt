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
 * ## token 形态（两种）
 *
 * - `s<side><30 字符布阵码>`：布阵。**自己摆自己那半场**，不带逗号（见下）；
 * - `f,t`：走子（起点、终点）。
 *
 * ## 为什么布阵 token 前缀里还要带阵营
 *
 * 布阵本来只是「把我这半场摆成什么样」，看上去有 `Army.applySetup` 就够。
 * 但客户端是**不可控的**：改装过的客户端完全可以发一条「用红方编码去铺蓝方半场」，
 * 而 `applySetup(BLUE, code)` 会老老实实按蓝方视角解释那串码 —— 结果是他把
 * 自己的子摆到了对方阵地的形状上。带上 `R`/`B` 只是多一个字符，
 * 主机就能在 [canPlay] 里直接比对这个字符和座位是否对得上，不用再去猜。
 *
 * 布阵码用 30 个字符而不是 30 个逗号分隔的整数：文本协议一行一条，
 * 逗号串动辄 90+ 字节，字符码只要 30 字节，还顺手满足了「token 不许含空格」。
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

    // 开局**不**铺默认布阵：联机版也要让玩家自己摆（用户 2026-12-15 报的问题）。
    // 两边各自发一条布阵 token，最后落地的那条顺带开战（见 Army.applySetup）。

    /**
     * 已经提交过布阵的阵营。
     *
     * 为什么不用「本方半场是不是空的」来判断：布阵时本地要先把子摆上去给玩家看，
     * 提交那一刻自己的半场**必然已经满了** —— 拿它当「是否重复提交」的判据，
     * 自己那条 token 会被自己拒掉。所以单独记一份。
     */
    private val setupDone = HashSet<Int>()

    /** 布阵时手上选中的兵种，0 = 没选。放在这里只为了扛住操作栏重建。 */
    var pickedType = 0

    override fun play(token: String): Boolean {
        if (token.startsWith(SETUP_PREFIX)) return playSetup(token)
        val (f, t) = two(token) ?: return false
        return game.move(f, t)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = fresh()
        val done = HashSet<Int>()
        for (tk in tokens) {
            if (tk.startsWith(SETUP_PREFIX)) {
                val side = sideOfTag(tk.getOrNull(1)) ?: return false
                val code = tk.substring(2)
                if (!g.applySetup(side, code)) return false
                done.add(side)
            } else {
                val (f, t) = two(tk) ?: return false
                if (!g.move(f, t)) return false
            }
        }
        // 重放时同样要补这一步：`applySetup` 不再自己开战（见 playSetup 的注释），
        // 少了它重放出来的局面会停在 inSetup=true，之后每一步走子都会被 move() 拒掉。
        if (done.size == 2 && g.inSetup) g.finishSetup()
        if (!game.deserialize(g.serialize())) return false
        setupDone.clear()
        setupDone.addAll(done)
        pickedType = 0
        return true
    }

    override fun isOver() = game.isOver

    override fun isDraw() = false   // 军棋没有和棋

    override fun winnerSeat() = when (game.winner) {
        Army.RED -> 0
        Army.BLUE -> 1
        else -> -1
    }

    /** 座位 0 = 红（先手），1 = 蓝。布阵阶段两边都「轮到」自己。 */
    override fun isMyTurn(seat: Int) =
        !game.isOver &&
            (game.inSetup || game.turn == (if (seat == 0) Army.RED else Army.BLUE))

    /**
     * 布阵阶段要额外挡两件事：
     *
     * 1. **不能替对方布阵** —— token 里的阵营字符必须和座位对得上；
     * 2. **已经摆过了就别再摆** —— 否则可以反复重摆，把已经开打的局面前提改掉。
     *
     * 走子阶段照旧交给 [isMyTurn]。
     */
    override fun canPlay(seat: Int, token: String): Boolean {
        // 布阵没结束之前，走子 token 一律不受理 —— 规则层也会拒（Army.move），
        // 但在这里挡掉能直接回一句「还没轮到你」，不用等 play 失败再补全量同步。
        if (!token.startsWith(SETUP_PREFIX)) return !game.inSetup && isMyTurn(seat)
        if (!game.inSetup) return false
        val mine = if (seat == 0) Army.RED else Army.BLUE
        return sideOfTag(token.getOrNull(1)) == mine && mine !in setupDone
    }

    override fun reset() {
        game.deserialize(fresh().serialize())
        setupDone.clear()
        pickedType = 0
    }

    /** 一个空局面（双方都还没布阵）。 */
    private fun fresh(): Army = Army()

    /** 把某一方当前的布阵编成可以直接发出去的 token。 */
    fun setupToken(side: Int): String =
        SETUP_PREFIX + tagOf(side) + game.encodeSetup(side)

    /** 这一方是不是已经提交过布阵了（界面据此收起布阵条）。 */
    fun hasSetup(side: Int): Boolean = side in setupDone

    private fun playSetup(token: String): Boolean {
        val side = sideOfTag(token.getOrNull(1)) ?: return false
        if (side in setupDone) return false
        if (!game.applySetup(side, token.substring(2))) return false
        setupDone.add(side)
        // 两边都摆好就开战。
        //
        // **放在适配器而不是 Army 里**：Army 是规则层，单机档的「开始对局」
        // 由玩家按按钮触发（ArmyActivity.onAction 调 finishSetup），
        // 规则层自己不该悄悄开局 —— 那样单人布阵摆到第 25 颗就自动开打了。
        // 联机这边没有「开始」按钮可点，只能由最后一条布阵落地来触发，
        // 所以这个副作用属于联机语义，归适配器。
        if (setupDone.size == 2) game.finishSetup()
        return true
    }

    companion object {
        /** 布阵 token 的前缀。第二个字符是阵营（`R`/`B`），后面 30 个字符是布阵码。 */
        const val SETUP_PREFIX = "s"

        fun tagOf(side: Int) = if (side == Army.RED) 'R' else 'B'

        fun sideOfTag(c: Char?): Int? = when (c) {
            'R' -> Army.RED
            'B' -> Army.BLUE
            else -> null
        }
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
