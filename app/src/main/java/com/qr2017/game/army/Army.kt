package com.qr2017.game.army

/**
 * 陆战棋（军棋）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 棋盘
 *
 * 12 行 × 5 列 = 60 格。**上 6 行一方、下 6 行一方**，中间 row5/row6 之间是前线。
 * 每方有 5 个**行营**（camp）与 2 个**大本营**（HQ，放军旗），其余 25 格布子。
 *
 * ```
 * 蓝方（row0-5）
 *   row0  .  HQ .  HQ .
 *   row1  ── 铁路 ──
 *   row2  .  C  .  C  .
 *   row3  .  .  C  .  .
 *   row4  .  C  .  C  .
 *   row5  ── 铁路 ──
 *   row6  ── 铁路 ──
 *   row7  .  C  .  C  .
 *   row8  .  .  C  .  .
 *   row9  .  C  .  C  .
 *   row10 ── 铁路 ──
 *   row11 .  HQ .  HQ .
 * 红方（row6-11）
 * ```
 *
 * ## 走法
 *
 * - **一步**：走到正交相邻的空格或敌格（吃子）。
 * - **行营内可斜走一步**（行营画了 X，四个斜向都通）。
 * - **铁路**：在铁路上可沿直线走**任意格**，但路径上不能有棋子阻挡。
 *   `row1/5/6/10` 整行是铁路，`col0/col4` 整列是铁路。
 * - **地雷、军旗不能移动**。
 *
 * ## 吃子（军衔判定）
 *
 * - 大子吃小子；同级**同归于尽**。
 * - **炸弹**与任何子同归于尽（包括地雷）。
 * - **地雷**：只有**工兵**能挖（工兵吃雷）；其他子碰地雷同归于尽。
 * - 军旗被吃 → 输。
 * - **行营里的棋子不能被攻击**（进入行营即安全，只有出来才会被打）。
 *
 * ## 这里不做的（留给网络层）
 *
 * 军棋是**隐藏信息**游戏：对方棋子的身份我是看不见的。规则层持完整局面，
 * 但对外只应通过 [viewFor] 给出「某一方实际能看到什么」。联机时主机当裁判，
 * 用它判定每一步，再把结果下发给客户端 —— 见 0.3.0 的协议扩展。
 */
class Army {

    companion object {
        const val ROWS = 12
        const val COLS = 5
        const val CELLS = ROWS * COLS

        /** 阵营。正数红方，负数蓝方。 */
        const val RED = 1
        const val BLUE = -1

        // ---- 兵种（取值即军衔，**越大越强**） ----
        //
        // 军旗/地雷/炸弹取最小值，因为它们**不参与比大小** ——
        // clash() 里先行单独判定（撞旗即胜、工兵挖雷、炸弹同归）。
        // 反过来写会把整盘棋的强弱颠倒：0.2.20 第一次提交就把司令写成了
        // 4、军长写成了 5，结果「司令打不过军长」，CI 当场抓出来。
        const val FLAG = 1      // 军旗
        const val MINE = 2      // 地雷
        const val BOMB = 3      // 炸弹
        const val ENG = 4       // 工兵  ← 最弱，但只有它能挖雷
        const val PLAT = 5      // 排长
        const val COMP = 6      // 连长
        const val BATT = 7      // 营长
        const val REGT = 8      // 团长
        const val BRIG = 9      // 旅长
        const val DIV = 10      // 师长
        const val ARMY = 11     // 军长
        const val CIC = 12      // 司令  ← 最强

        /** 最大兵种编号。存档上界校验用它，别再用 ENG 当上界。 */
        const val MAX_TYPE = 12

        /**
         * 一方半场的布阵编码长度 = 6 行 × 5 列 = 30 字符。
         *
         * 见 [applySetup] / [encodeSetup]。联机的布阵 token 靠它做长度校验，
         * 写成一个常量而不是散落的 `30`，改棋盘时才不会漏改一处。
         */
        const val SETUP_CODE_LEN = 30

        /** 每方各兵种数量（合计 25）。 */
        val COUNTS = mapOf(
            FLAG to 1, MINE to 3, BOMB to 2, CIC to 1, ARMY to 1,
            DIV to 2, BRIG to 2, REGT to 2, BATT to 2, COMP to 3,
            PLAT to 3, ENG to 3
        )

        fun idx(r: Int, c: Int) = r * COLS + c
        fun row(i: Int) = i / COLS
        fun col(i: Int) = i % COLS
        fun inBoard(r: Int, c: Int) = r in 0 until ROWS && c in 0 until COLS

        /** 是否是行营。红蓝各 5 个，共 10 个。 */
        fun isCamp(r: Int, c: Int): Boolean = CAMP.contains(idx(r, c))

        /** 是否大本营（放军旗）。 */
        fun isHq(r: Int, c: Int): Boolean = HQ.contains(idx(r, c))

        /** 该格是否在铁路上。 */
        fun isRail(r: Int, c: Int): Boolean = r in RAIL_ROWS || c in RAIL_COLS

        /** 某格属于哪一方（0 红 1 蓝），按前后半场划分。 */
        fun sideOfRow(r: Int): Int = if (r >= 6) RED else BLUE

        /** 行营编号：红侧 (9,1)(9,3)(8,2)(7,1)(7,3)，蓝侧镜像。 */
        val CAMP: Set<Int> = setOf(
            idx(9, 1), idx(9, 3), idx(8, 2), idx(7, 1), idx(7, 3),
            idx(2, 1), idx(2, 3), idx(3, 2), idx(4, 1), idx(4, 3)
        )

        val HQ: Set<Int> = setOf(
            idx(11, 1), idx(11, 3), idx(0, 1), idx(0, 3)
        )

        val RAIL_ROWS: Set<Int> = setOf(1, 5, 6, 10)
        val RAIL_COLS: Set<Int> = setOf(0, 4)

        /** 兵种名。 */
        fun nameOf(type: Int): String = when (type) {
            FLAG -> "军旗"
            MINE -> "地雷"
            BOMB -> "炸弹"
            CIC -> "司令"
            ARMY -> "军长"
            DIV -> "师长"
            BRIG -> "旅长"
            REGT -> "团长"
            BATT -> "营长"
            COMP -> "连长"
            PLAT -> "排长"
            ENG -> "工兵"
            else -> ""
        }

        fun typeOf(v: Int) = if (v < 0) -v else v
        fun sideOf(v: Int) = if (v > 0) RED else if (v < 0) BLUE else 0

        /**
         * 一个字的简写。棋盘一格只有那么大，5 列宽度下两个汉字会糊成一团。
         */
        fun shortNameOf(type: Int): String = when (type) {
            FLAG -> "旗"
            MINE -> "雷"
            BOMB -> "炸"
            CIC -> "司"
            ARMY -> "军"
            DIV -> "师"
            BRIG -> "旅"
            REGT -> "团"
            BATT -> "营"
            COMP -> "连"
            PLAT -> "排"
            ENG -> "工"
            else -> ""
        }

        /** 兵种价值（用于 AI 评估）。军旗单独按极高价值处理。 */
        fun valueOf(type: Int): Int = when (type) {
            FLAG -> 1000
            MINE -> 40
            BOMB -> 55
            CIC -> 90
            ARMY -> 75
            DIV -> 60
            BRIG -> 48
            REGT -> 38
            BATT -> 28
            COMP -> 18
            PLAT -> 12
            ENG -> 14
            else -> 0
        }
    }

    /** 完整局面。0 空；正红负蓝，绝对值是兵种。 */
    val board = IntArray(CELLS)

    /** 轮到谁走。 */
    var turn = RED
        private set

    /**
     * 是否处于**布阵阶段**。开局前双方各自摆子，摆完才进入对局。
     *
     * 布阵由 [place] 负责；它对每方独立生效（红蓝各摆各的半场），
     * 所以单人打 AI 时 AI 的半场可以用 [setupDefault] 一次铺好，
     * 联机时则由各自的客户端摆自己那半场、主机汇总校验。
     */
    var inSetup = true
        private set

    /** 赢家：RED / BLUE / 0 未结束。 */
    var winner = 0
        private set

    var isOver = false
        private set

    /** 走了几步。布阵不算步数，只有真正落子才 +1。 */
    var plies = 0
        private set

    /**
     * 已经「翻明」的格子。
     *
     * 军棋是隐藏信息游戏：对方的子平时看不见身份。但**交过手之后**，
     * 活下来的那颗子身份就暴露了（现实里就是被翻开、不再盖回去）。
     * 这里记格子而不是记棋子，因为局面里没有独立的棋子 id。
     */
    val revealed = HashSet<Int>()

    fun at(i: Int): Int = if (i in board.indices) board[i] else 0
    fun at(r: Int, c: Int): Int = if (inBoard(r, c)) board[idx(r, c)] else 0

    /**
     * 某方布阵时还**没摆出去的**兵种列表（按兵种升序）。
     *
     * 布阵界面拿它画「待摆子」抽屉：摆一颗少一颗，撤销一颗多一颗。
     * 只统计该方半场的已摆子（行营里不会有子）。
     */
    fun pendingFor(side: Int): List<Int> {
        val left = HashMap<Int, Int>()
        for ((t, n) in COUNTS) left[t] = n
        for (r in if (side == RED) 6 until 12 else 0 until 6) {
            for (c in 0 until COLS) {
                val v = board[idx(r, c)]
                if (v != 0 && sideOf(v) == side) {
                    val t = typeOf(v)
                    left[t] = (left[t] ?: 0) - 1
                }
            }
        }
        val out = ArrayList<Int>()
        for (t in left.keys.sorted()) repeat(maxOf(0, left[t] ?: 0)) { out.add(t) }
        return out
    }

    /** 某个格子能不能布子：必须在 [side] 的己方半场，且不是行营。 */
    fun canPlace(side: Int, i: Int): Boolean {
        if (i !in 0 until CELLS) return false
        val r = row(i)
        if (sideOfRow(r) != side) return false
        if (i in CAMP) return false
        return board[i] == 0
    }

    /** 布一颗子。池子里还有这种兵种才允许。 */
    fun place(side: Int, i: Int, type: Int): Boolean {
        if (!inSetup) return false
        if (!canPlace(side, i)) return false
        if (type !in COUNTS) return false
        if (pendingFor(side).count { it == type } <= 0) return false
        // 大本营可放任意子（每方 2 个，军旗占其一，另一个放诱饵）。
        // 军旗**必须**在大本营；其余子不限制 —— 但**不能把两个大本营都占满**，
        // 否则军旗无处可放，这局直接布不完。
        val hq = i in HQ
        if (type == FLAG && !hq) return false
        if (type != FLAG && hq) {
            val flagPlaced = (0 until CELLS).any { typeOf(board[it]) == FLAG && sideOf(board[it]) == side }
            if (!flagPlaced) {
                // 除当前格外还得留一个空的大本营给军旗
                val freeHq = HQ.count { it != i && sideOfRow(row(it)) == side && board[it] == 0 }
                if (freeHq <= 0) return false
            }
        }
        // 地雷不能放第一排（前线）
        if (type == MINE) {
            val frontline = if (side == RED) 6 else 5
            if (row(i) == frontline) return false
        }
        board[i] = type * side
        return true
    }

    /** 撤掉一颗已摆的子，放回池子。 */
    fun unplace(side: Int, i: Int): Boolean {
        if (!inSetup) return false
        val v = board[i]
        if (v == 0 || sideOf(v) != side) return false
        board[i] = 0
        return true
    }

    /** 某方是否已经摆满 25 子。 */
    fun setupComplete(side: Int): Boolean = pendingFor(side).isEmpty()

    /**
     * 把某一方的半场按编码铺好（联机布阵用）。
     *
     * 编码是 **30 个字符**，按该方 12×5 半场逐行排列（蓝方 row0-5、红方 row6-11），
     * 每格一个字符：`0` 空，`1`~`9` 兵种 1~9，`a`/`b`/`c` 兵种 10/11/12。
     * 行营必须是 `0`。
     *
     * 之所以要字符编码而不是直接下发 60 个整数：token 里不能有空格，
     * 逗号虽然能用但 30 个整数拼起来动辄 90+ 字节，一行一条的文本协议里太占地方。
     *
     * 校验覆盖 [place] 的全部约束（数量、军旗进大本营、地雷不上一线、行营空着），
     * **任何一条不满足就整体拒绝**，不做部分应用 —— 半套布阵比没布阵更难查。
     */
    fun applySetup(side: Int, code: String): Boolean {
        // 已经开战了就不能再改布阵 —— 走到这里说明收到了迟到的或伪造的布阵包
        if (!inSetup) return false
        if (code.length != SETUP_CODE_LEN) return false
        val rows = if (side == RED) 6 until 12 else 0 until 6
        val staged = IntArray(CELLS)
        val counts = HashMap<Int, Int>()
        var k = 0
        for (r in rows) {
            for (c in 0 until COLS) {
                val i = idx(r, c)
                val ch = code[k++]
                val t = decodeType(ch)
                if (t < 0) return false
                if (t == 0) continue
                // 行营不能有子
                if (i in CAMP) return false
                // 地雷不能放最前线
                if (t == MINE && r == (if (side == RED) 6 else 5)) return false
                staged[i] = t * side
                counts[t] = (counts[t] ?: 0) + 1
            }
        }
        // 数量必须和标准配置完全一致
        for ((t, n) in COUNTS) if ((counts[t] ?: 0) != n) return false
        // 军旗必须在大本营
        var flagAt = -1
        for (i in 0 until CELLS) if (typeOf(staged[i]) == FLAG && staged[i] != 0) flagAt = i
        if (flagAt < 0 || flagAt !in HQ) return false

        // 通过校验才整体落地：先清本方半场，再铺
        for (r in rows) for (c in 0 until COLS) board[idx(r, c)] = 0
        for (i in 0 until CELLS) if (staged[i] != 0) board[i] = staged[i]
        // 布阵改过之后，之前攒的「已翻明」不再可信
        revealed.clear()
        return true
    }

    /**
     * 把某一方半场编成 30 字符（见 [applySetup]）。
     *
     * 没摆满也照编 —— 界面要能拿它显示「现在摆成什么样」，
     * 而「能不能提交」由 [setupComplete] 单独判。
     */
    fun encodeSetup(side: Int): String {
        val rows = if (side == RED) 6 until 12 else 0 until 6
        val sb = StringBuilder(SETUP_CODE_LEN)
        for (r in rows) {
            for (c in 0 until COLS) {
                // 别人的子不可能落在本方半场，所以只看 typeOf 就够
                val v = board[idx(r, c)]
                sb.append(encodeType(if (v == 0) 0 else typeOf(v)))
            }
        }
        return sb.toString()
    }

    private fun encodeType(t: Int): Char = when {
        t <= 0 -> '0'
        t <= 9 -> ('0' + t)
        else -> ('a' + (t - 10))
    }

    private fun decodeType(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'c' -> 10 + (ch - 'a')
        else -> -1
    }

    /** 结束布阵：双方都摆满才允许开局。 */
    fun finishSetup(): Boolean {
        if (!setupComplete(RED) || !setupComplete(BLUE)) return false
        inSetup = false
        turn = RED
        return true
    }

    /**
     * 吃子判定：`attacker` 打 `defender`，返回结果。
     *
     * - `ATT_WIN`：进攻方吃掉防守方，占领该格
     * - `DEF_WIN`：进攻方被吃掉，防守方留下
     * - `BOTH`：同归于尽，该格变空
     */
    enum class Clash { ATT_WIN, DEF_WIN, BOTH }

    fun clash(attacker: Int, defender: Int): Clash {
        val a = typeOf(attacker)
        val d = typeOf(defender)

        // 军旗：被任何能走到的子吃掉即夺旗。必须放在最前 ——
        // 否则「炸弹与任何子同归于尽」会先把炸弹撞旗判成 BOTH，
        // 结果是「炸掉旗不算赢」，与规则相反。
        if (d == FLAG) return Clash.ATT_WIN
        // 地雷：只有工兵能挖，其他任何子（含炸弹）碰雷都同归于尽
        if (d == MINE) {
            return if (a == ENG) Clash.ATT_WIN else Clash.BOTH
        }
        // 炸弹：与任何子同归于尽
        if (a == BOMB || d == BOMB) return Clash.BOTH
        // 同军衔同归于尽
        if (a == d) return Clash.BOTH
        // 大子吃小子
        return if (a > d) Clash.ATT_WIN else Clash.DEF_WIN
    }

    /**
     * 从 [from] 到 [to] 的走法是否**几何合法**（不考虑行营安全/轮次）。
     *
     * 返回 null 表示不合法；否则返回途经的中间格（铁路多格时用于检查阻挡）。
     */
    fun pathTo(from: Int, to: Int): List<Int>? {
        if (from !in 0 until CELLS || to !in 0 until CELLS) return null
        val v = board[from]
        if (v == 0) return null
        val t = typeOf(v)
        if (t == MINE || t == FLAG) return null   // 地雷、军旗不能动

        val fr = row(from); val fc = col(from)
        val tr = row(to); val tc = col(to)

        // 大本营里的子**出不来**（军旗、诱饵都是死子）。
        // 但外面**可以进去** —— 否则军旗永远吃不到，这局就赢不了。
        // 布阵时每方 25 子正好铺满 25 格（含 2 个大本营），开局后才有子进出。
        if (isHq(fr, fc)) return null

        // ① 正交一步
        if (Math.abs(fr - tr) + Math.abs(fc - tc) == 1) return emptyList()

        // ② 行营里可斜走一步。**只允许从行营出发** —— 盘面上的斜线就是画在
        // 行营里的四道叉，站在行营外的子并不能斜着走进去。
        val dr = Math.abs(fr - tr); val dc = Math.abs(fc - tc)
        if (dr == 1 && dc == 1 && isCamp(fr, fc)) {
            return emptyList()
        }

        // ③ 铁路直线多格：同一行或同一列，且沿途每格都是铁路，路径无子
        if (fr == tr && isRail(fr, fc) && isRail(tr, tc)) {
            val step = if (tc > fc) 1 else -1
            val mids = ArrayList<Int>()
            var c = fc + step
            while (c != tc) {
                val i = idx(fr, c)
                if (!isRail(fr, c)) return null
                if (board[i] != 0) return null
                mids.add(i); c += step
            }
            return mids
        }
        if (fc == tc && isRail(fr, fc) && isRail(tr, tc)) {
            val step = if (tr > fr) 1 else -1
            val mids = ArrayList<Int>()
            var r = fr + step
            while (r != tr) {
                val i = idx(r, fc)
                if (!isRail(r, fc)) return null
                if (board[i] != 0) return null
                mids.add(i); r += step
            }
            return mids
        }

        return null
    }

    /**
     * 执行一步。成功返回 true，并更新轮次/胜负。
     *
     * 不合法（几何、轮次、行营安全、目标有己方子）一律返回 false 且不留副作用。
     */
    fun move(from: Int, to: Int): Boolean {
        if (isOver) return false
        // 布阵阶段不许走子。
        //
        // 不加这条的话，联机时对面发来一个 `f,t`（比如改装客户端故意提前走子），
        // 布阵中的局面照样能走通 —— 因为布阵时 turn 已经是 RED，
        // 红方的子也已经在自己的半场上。那会让「两边都摆好才开战」这个前提直接失效。
        if (inSetup) return false
        val v = board[from]
        if (v == 0 || sideOf(v) != turn) return false

        val path = pathTo(from, to) ?: return false
        val target = board[to]
        if (target != 0 && sideOf(target) == sideOf(v)) return false

        val tr = row(to); val tc = col(to)
        // 目标在行营且已有敌子：行营里的子不能被攻击
        if (target != 0 && isCamp(tr, tc)) return false

        if (target == 0) {
            if (from in revealed) { revealed.remove(from); revealed.add(to) }
            board[to] = v; board[from] = 0
        } else {
            // 交手之后，活下来的那颗子身份公开
            revealed.remove(from)
            revealed.add(to)
            when (clash(v, target)) {
                Clash.ATT_WIN -> {
                    board[to] = v; board[from] = 0
                    if (typeOf(target) == FLAG) {
                        winner = sideOf(v); isOver = true; return true
                    }
                }
                Clash.DEF_WIN -> {
                    board[from] = 0
                }
                Clash.BOTH -> {
                    board[from] = 0; board[to] = 0
                }
            }
        }

        plies++
        if (!isOver) turn = -turn
        return true
    }

    /**
     * [from] 这颗子当前所有可走的落点（已排除己方子、行营里的敌子、几何不合法）。
     * 界面用它画落点提示；和 [move] 的判定必须一致，否则会出现「能点但走不动」。
     */
    fun legalTargets(from: Int): List<Int> {
        if (isOver) return emptyList()
        val v = at(from)
        if (v == 0 || sideOf(v) != turn) return emptyList()
        val out = ArrayList<Int>()
        for (to in 0 until CELLS) {
            if (to == from) continue
            if (pathTo(from, to) == null) continue
            val t = board[to]
            if (t != 0) {
                if (sideOf(t) == sideOf(v)) continue
                if (isCamp(row(to), col(to))) continue   // 行营里的敌子打不了
            }
            out.add(to)
        }
        return out
    }

    /** 这个位置上的棋子，[viewer] 这一方能不能看见真实身份。 */
    fun visibleTo(t: Int, viewer: Int): Boolean {
        val v = board[t]
        if (v == 0) return true
        // 自己的子永远看得见；对方的子只有交手翻明后才看得见
        return sideOf(v) == viewer || t in revealed
    }

    /**
     * AI 选一步。
     *
     * 军棋是隐藏信息游戏，AI **不应该** 看穿对方的子 —— 那等于作弊，
     * 玩起来就变成「它总能躲开炸弹、专挑司令打」，毫无乐趣。
     *
     * 所以这里只用「AI 自己视角能确定的信息」：
     * - 自己的子身份全知道（真实兵种）；
     * - 对方的子，**翻明过的**按真实兵种算，没翻明的一律当成「未知的中等子」估值。
     *
     * 评分只看两件事：① 吃子的期望收益；② 是否靠近对方大本营（想夺旗）。
     * 短视但足够像人 —— 难度靠 [level] 控制随机性：简单有大量随机，困难基本取最优。
     *
     * 返回 `from * CELLS + to`，无着可走返回 -1。
     */
    fun aiMove(level: Int, side: Int): Int {
        if (isOver || inSetup || turn != side) return -1

        val cands = ArrayList<Int>()   // 编码后的着法
        val scores = ArrayList<Int>()

        for (from in 0 until CELLS) {
            val v = board[from]
            if (v == 0 || sideOf(v) != side) continue
            for (to in legalTargets(from)) {
                cands.add(from * CELLS + to)
                scores.add(scoreMove(from, to, side))
            }
        }
        if (cands.isEmpty()) return -1

        // 简单：在「不亏」的着法里随机；普通：取最优附近；困难：取最优
        val rnd = java.util.Random()
        return when (level) {
            0 -> {
                // 简单档：只在收益不为负的着法里挑，且有一半概率随便走
                val ok = cands.indices.filter { scores[it] >= 0 }
                if (ok.isEmpty() || rnd.nextInt(2) == 0) cands[rnd.nextInt(cands.size)]
                else cands[ok[rnd.nextInt(ok.size)]]
            }
            1 -> {
                // 普通：取前若干个里随机，避免每局都一模一样
                val order = cands.indices.sortedByDescending { scores[it] }
                val top = order.take(maxOf(1, minOf(3, order.size)))
                cands[top[rnd.nextInt(top.size)]]
            }
            else -> {
                // 困难：纯最优（同分随机一个）
                val best = scores.maxOrNull() ?: return -1
                val picks = cands.indices.filter { scores[it] == best }
                cands[picks[rnd.nextInt(picks.size)]]
            }
        }
    }

    /** 用「AI 自己知道的」信息给一步打分。不要在这里偷看对方的暗子。 */
    private fun scoreMove(from: Int, to: Int, side: Int): Int {
        val me = board[from]
        val target = board[to]
        var s = 0

        if (target != 0) {
            val myVal = valueOf(typeOf(me))
            val known = to in revealed
            if (known) {
                // 翻明过：按真实兵种算输赢
                s += when (clash(me, target)) {
                    Clash.ATT_WIN -> {
                        val tv = valueOf(typeOf(target))
                        if (typeOf(target) == FLAG) 2000 else tv
                    }
                    Clash.DEF_WIN -> -myVal
                    Clash.BOTH -> valueOf(typeOf(target)) - myVal
                }
            } else {
                // 未翻明：猜是「中等子」。不敢拿大子去赌，也不白送小子。
                val guess = 30
                s += if (myVal > 55) -myVal / 2 else guess / 2
            }
        }

        // 靠近对方大本营加分（夺旗动机）
        val tr = row(to)
        val dist = if (side == RED) tr else (ROWS - 1 - tr)
        s += (ROWS - 1 - dist) * 2

        // 走到行营里更安全（行营里的子不会被打）
        if (isCamp(tr, col(to))) s += 6
        // 地雷/军旗本来就不能动，走不到这里
        if (typeOf(me) == BOMB && target != 0) s += 4   // 炸弹撞子是它的用处
        return s
    }

    /**
     * 以 [viewer] 视角导出可下发的局面串（给网络层用）。
     *
     * 每格三态：`0` 空 / `数字` 己方兵种 / `?` 对方未知。
     * 简单、可解析，客户端据此画自己的明子与对方的背面。
     */
    fun viewFor(viewer: Int): String {
        val sb = StringBuilder()
        for (i in 0 until CELLS) {
            if (i > 0) sb.append(',')
            val v = board[i]
            sb.append(
                when {
                    v == 0 -> "0"
                    sideOf(v) == viewer -> typeOf(v).toString()
                    else -> "?"
                }
            )
        }
        return sb.toString()
    }

    fun reset() {
        board.fill(0)
        revealed.clear()
        turn = RED
        winner = 0
        isOver = false
        plies = 0
        inSetup = true
    }

    /**
     * 存档。
     *
     * 格式：`版本|turn|winner|isOver|inSetup|明子位图|board...`
     * board 用逗号分隔 60 个整数。明子用 60 位二进制串（1=已翻明）。
     * **有消灭机制的对局**只需要能读回，不做等式校验（总数会因吃子变动）。
     */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append("2|").append(turn).append('|').append(winner).append('|')
            .append(if (isOver) 1 else 0).append('|').append(if (inSetup) 1 else 0).append('|')
            .append(plies).append('|')
        for (i in 0 until CELLS) sb.append(if (i in revealed) '1' else '0')
        sb.append('|')
        for (i in 0 until CELLS) {
            if (i > 0) sb.append(',')
            sb.append(board[i])
        }
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val parts = s.split('|')
        if (parts.size != 8) return false
        val t = parts[1].toIntOrNull() ?: return false
        val w = parts[2].toIntOrNull() ?: return false
        val over = parts[3] == "1"
        val setup = parts[4] == "1"
        val nPlies = parts[5].toIntOrNull() ?: return false
        val mask = parts[6]
        val cells = parts[7].split(',')
        if (cells.size != CELLS || mask.length != CELLS) return false
        val nb = IntArray(CELLS)
        for (i in 0 until CELLS) {
            val v = cells[i].toIntOrNull() ?: return false
            if (typeOf(v) > MAX_TYPE) return false
            nb[i] = v
        }
        board.fill(0); nb.copyInto(board)
        revealed.clear()
        for (i in 0 until CELLS) if (mask[i] == '1') revealed.add(i)
        turn = t
        winner = w
        isOver = over
        inSetup = setup
        plies = nPlies
        return true
    }

    /**
     * 默认布阵（测试与 AI 用）。
     *
     * 每方 30 格里有 5 个行营不能布子，**正好剩 25 格 = 25 子**，
     * 其中 2 个大本营也属于可布子点（军旗放其一）。
     * 这里只给一个合法且凑满 25 子的基线；真实对局由玩家各自布阵。
     */
    fun setupDefault(side: Int) {
        val rows = if (side == RED) 6 until 12 else 0 until 6
        val cells = rows.flatMap { r -> (0 until COLS).map { idx(r, it) } }
        val placeable = cells.filter { it !in CAMP }   // 25 格（含 2 个大本营）
        for (i in cells) board[i] = 0                   // 只清本方半场

        // 军旗放进本方的一个大本营
        val hqs = placeable.filter { it in HQ }.sorted()
        board[hqs.first()] = FLAG * side

        // 其余 24 子铺进剩下的 24 个可布子点。
        //
        // **顺序必须从「自己后方」往「前线」排**：MINE 是 types 里的第一个，
        // 若按默认顺序铺，三颗雷会全落在最前线 —— 既违反「地雷不能放前线」，
        // 也等于把雷送给对手。这里按到己方底线的距离降序排，雷自然落在最后一排。
        val types = ArrayList<Int>()
        for ((t, n) in COUNTS) if (t != FLAG) repeat(n) { types.add(t) }
        val rest = placeable.filter { it != hqs.first() }
            .sortedByDescending { if (side == RED) row(it) else ROWS - 1 - row(it) }
        for ((k, t) in types.withIndex()) board[rest[k]] = t * side
    }
}
