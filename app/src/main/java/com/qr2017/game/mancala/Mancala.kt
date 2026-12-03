package com.qr2017.game.mancala

/**
 * 播棋（Kalah）。纯 Kotlin，不碰 Android。
 *
 * ## 盘面
 *
 * 14 个坑，逆时针编号（索引递增 = 逆时针）：
 *
 * ```
 *        13                  6
 *   ┌──┐12 11 10  9  8  7┌──┐
 *   │  │                  │  │
 *   │  │ 0  1  2  3  4  5 │  │
 *   └──┘                  └──┘
 * ```
 *
 * 底排 0..5 是 P1 的六个小坑，6 是 P1 的大坑（store）；
 * 顶排 7..12 是 P2 的六个小坑，**13 是 P2 的大坑**。
 *
 * 顶排小坑从右往左编号（7 在最右、12 在最左），这样 `opp(i) = 12 - i`
 * 才是几何上真正正对的两个坑 —— 编号写反了的表现是
 * 「抢吃时抓走了斜对面的子」，玩家一局就能看出来。
 *
 * ## 一条规则
 *
 * 抓一个己方小坑里的全部种子，逆时针**逐坑撒一颗**，**跳过对方大坑**。
 * 就这一句话，剩下三条都是它的后果：
 *
 * 1. **最后一颗落在自己大坑 → 再走一次**（这是播棋能连环的原因）。
 * 2. **最后一颗落在自己空坑，且对面坑有子 → 全抢进自己大坑**。
 * 3. 一方小坑全空 → 结束，各自小坑剩下的归各自大坑，比大坑多少。
 *
 * ## 为什么值得做
 *
 * 全库 11 个棋类全是「在棋盘上放子/走子/吃子」，没有一个是**搬运**。
 * 播棋的操作是"抓一把撒一圈"，撒的过程本身就在改局面 ——
 * 撒到对方地盘等于白送，这是它和所有落子游戏的分水岭。
 */
class Mancala {

    companion object {
        const val P1 = 1
        const val P2 = 2

        /** 一格几颗种子。 */
        const val SEEDS = 4

        /** 总格数。 */
        const val CELLS = 14

        /** 一方的小坑数。 */
        const val PITS = 6

        const val STORE1 = 6
        const val STORE2 = 13

        /** 总种子数，测试用来验守恒。 */
        const val TOTAL_SEEDS = SEEDS * PITS * 2

        /** 某一方的小坑下标。 */
        fun pitOf(who: Int): IntRange = if (who == P1) 0..5 else 7..12

        fun storeOf(who: Int): Int = if (who == P1) STORE1 else STORE2

        /** 对面坑。0↔12、5↔7。 */
        fun opp(i: Int): Int =
            if (i <= 5) 12 - i else if (i in 7..12) 12 - i else -1

        fun other(who: Int) = if (who == P1) P2 else P1

        /** 这一手的结果，界面和音效都用它。 */
        const val NORMAL = 0
        const val EXTRA = 1
        const val CAPTURE = 2

        /** 估值里的终局量级。 */
        private const val MATE = 100_000

        // ---------- 棋盘几何（单位：格宽 cell） ----------
        //
        // **放在规则层不是审美问题**：View 在 JVM 单测里实例化不了（要 Context），
        // 几何全写进 View 的私有 companion，画歪了测试也拦不住（中国跳棋踩过）。
        // 这里定比例，View 只负责 乘 scale + 居中。

        /** 大坑宽。曾经是屏宽的 14.5%，比小坑直径还宽 —— 两侧像两堵墙。 */
        const val STORE_W_CELLS = 1.20f

        /** 小坑半径。直径 0.92 格，坑与坑之间留 0.08 格。 */
        const val PIT_R_CELLS = 0.46f

        /** 托盘四周留白。 */
        const val EDGE_CELLS = 0.16f

        /** 大坑与小坑列之间的缝。 */
        const val STORE_GAP_CELLS = 0.08f

        /** 上下两排之间的空档下限（格）。曾经是「半个 View」，两排隔了 540px。 */
        const val MID_CELLS = 0.66f

        /**
         * 空档上限。手机竖屏容器很高，允许两排拉开一点（托盘不至于细成一条），
         * **但不能照图高无限拉开** —— 那正是「两排隔半屏」的另一个源头。
         */
        const val MID_MAX_CELLS = 1.50f

        /** 托盘横向跨度（单位格）。6 个小坑各占 1 格，两头各一个大坑。 */
        fun spanXCells(): Float =
            PITS + 2 * STORE_W_CELLS + 2 * EDGE_CELLS + 2 * STORE_GAP_CELLS

        /** 托盘纵向跨度：两排各 1 格 + 上下留白 + 中间空档。 */
        fun spanYCells(mid: Float = MID_CELLS): Float = 2f + 2 * EDGE_CELLS + mid

        /** 大坑高（= 托盘内高），单位格。 */
        fun storeHCells(mid: Float = MID_CELLS): Float = spanYCells(mid) - 2 * EDGE_CELLS
    }

    /** 14 个坑的种子数。 */
    val b = IntArray(CELLS)

    var turn = P1
        private set

    /** 0 未结束 / P1 / P2 / 平局也是 0（用 [ended] 区分）。 */
    var winner = 0
        private set

    /** 是否走完了。平局时 [winner] == 0 但这里为 true —— 两者必须分开，否则平局会被当成"继续下"。 */
    var ended = false
        private set

    /** 双方各走了几手（额外回合算两手）。 */
    var moves1 = 0
        private set
    var moves2 = 0
        private set

    private val history = ArrayList<Snapshot>()

    /** 最后一手的落点，界面用来高亮。 */
    var lastPit = -1
        private set

    init {
        reset()
    }

    val isOver: Boolean get() = ended

    fun reset() {
        b.fill(0)
        for (p in pitOf(P1)) b[p] = SEEDS
        for (p in pitOf(P2)) b[p] = SEEDS
        turn = P1
        winner = 0
        ended = false
        moves1 = 0
        moves2 = 0
        lastPit = -1
        history.clear()
    }

    /**
     * 某一方大坑里的种子数。
     *
     * **不能叫 `storeOf`** —— 伴生对象里已经有一个 `storeOf` 返回下标，
     * 同名的话成员函数会遮蔽它，`b[storeOf(who)]` 就变成调自己：
     * 无限递归，Kotlin 还报"类型推断递归"（CI run 47065042754 正是这个）。
     */
    fun seedsIn(who: Int): Int = b[storeOf(who)]

    /** 某一方小坑里的种子总数。 */
    fun pitSeeds(who: Int) = pitOf(who).sumOf { b[it] }

    /** 该方现在能走的坑。 */
    fun legal(who: Int = turn): List<Int> =
        if (isOver) emptyList() else pitOf(who).filter { b[it] > 0 }

    /** 是否整个小坑区都空了（结束条件）。 */
    fun sideEmpty(who: Int) = pitSeeds(who) == 0

    // ---------- 走子 ----------

    /**
     * 从 [pit] 抓一把撒出去。返回 [NORMAL] / [EXTRA] / [CAPTURE]。
     *
     * 不合法（不是这方的坑、坑是空的、局已结束）返回 -1。
     */
    fun sow(pit: Int): Int {
        if (isOver) return -1
        if (pit !in pitOf(turn)) return -1
        var n = b[pit]
        if (n <= 0) return -1

        push()
        b[pit] = 0
        val skip = storeOf(other(turn))
        var i = pit
        while (n > 0) {
            i = (i + 1) % CELLS
            if (i == skip) continue    // 跳过对方大坑
            b[i]++
            n--
        }
        lastPit = i
        if (turn == P1) moves1++ else moves2++

        var result = NORMAL
        if (i == storeOf(turn)) {
            // ① 落自己大坑 → 再来一次
            result = EXTRA
        } else if (i in pitOf(turn) && b[i] == 1) {
            // ② 落自己空坑（刚变 1）→ 看对面
            val o = opp(i)
            if (o >= 0 && b[o] > 0) {
                b[storeOf(turn)] += b[o] + 1
                b[o] = 0
                b[i] = 0
                result = CAPTURE
            }
            turn = other(turn)
        } else {
            turn = other(turn)
        }

        settle()
        return result
    }

    /** 结束后把小坑剩的收进各自大坑，并判胜负。 */
    private fun settle() {
        if (!sideEmpty(P1) && !sideEmpty(P2)) return
        // 收尾：各自小坑的种子归各自大坑
        for (p in pitOf(P1)) { b[STORE1] += b[p]; b[p] = 0 }
        for (p in pitOf(P2)) { b[STORE2] += b[p]; b[p] = 0 }
        winner = when {
            b[STORE1] > b[STORE2] -> P1
            b[STORE2] > b[STORE1] -> P2
            else -> 0
        }
        // 平局也标记为"已结束"，所以用一个单独的标志位
        ended = true
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val s = history.removeAt(history.size - 1)
        s.b.copyInto(b)
        turn = s.turn
        winner = s.winner
        ended = s.ended
        moves1 = s.m1
        moves2 = s.m2
        lastPit = s.lastPit
        return true
    }

    private fun push() {
        history.add(Snapshot(b.copyOf(), turn, winner, ended, moves1, moves2, lastPit))
        // 历史太长要封顶：一局最多几十手，给 200 够用
        if (history.size > 200) history.removeAt(0)
    }

    // ---------- AI ----------

    /**
     * AI 走一步，返回坑号，没着法返回 -1。
     *
     * @param level 0 简单（随机）/ 1 普通（深度 3）/ 2 困难（深度 7）
     * @param who   谁在下
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        val moves = legal(who)
        if (moves.isEmpty()) return -1
        if (level == 0) return moves.random()

        val depth = if (level >= 2) 7 else 3
        var best = moves[0]
        var bestScore = Int.MIN_VALUE + 1
        var alpha = Int.MIN_VALUE + 1
        for (pit in moves) {
            val u = snap()
            sow(pit)
            // 额外回合还是自己走
            val next = if (!isOver && turn == who) who else other(who)
            val v = -negamax(depth - 1, next, -MATE, -alpha)
            restore(u)
            if (v > bestScore) { bestScore = v; best = pit }
            if (bestScore > alpha) alpha = bestScore
        }
        return best
    }

    private fun negamax(depth: Int, who: Int, alpha0: Int, beta0: Int): Int {
        if (isOver) {
            return when {
                winner == who -> MATE + depth
                winner == 0 -> 0          // 平局
                else -> -MATE - depth
            }
        }
        if (depth == 0) return evaluate(who)
        val moves = legal(who)
        if (moves.isEmpty()) return evaluate(who)

        var alpha = alpha0
        val beta = beta0
        var best = Int.MIN_VALUE + 1
        for (pit in moves) {
            val u = snap()
            sow(pit)
            val next = if (!isOver && turn == who) who else other(who)
            val v = -negamax(depth - 1, next, -beta, -alpha)
            restore(u)
            if (v > best) best = v
            if (best > alpha) alpha = best
            if (alpha >= beta) break
        }
        return best
    }

    /** 站在 [me] 的角度估分。大坑差是主项，小坑里的种子是潜力。 */
    private fun evaluate(me: Int): Int {
        val foe = other(me)
        var s = (b[storeOf(me)] - b[storeOf(foe)]) * 40
        s += (pitSeeds(me) - pitSeeds(foe)) * 2
        // 己方靠近大坑的坑有子，更容易滚进大坑（5 号对 P1、7 号对 P2）
        s += b[if (me == P1) 5 else 7] * 3
        return s
    }

    private fun snap() = Snapshot(b.copyOf(), turn, winner, ended, moves1, moves2, lastPit)

    private fun restore(s: Snapshot) {
        s.b.copyInto(b)
        turn = s.turn; winner = s.winner; ended = s.ended
        moves1 = s.m1; moves2 = s.m2; lastPit = s.lastPit
    }

    private class Snapshot(
        val b: IntArray, val turn: Int, val winner: Int, val ended: Boolean,
        val m1: Int, val m2: Int, val lastPit: Int
    )

    // ---------- 存档 ----------

    /** `turn|over|winner|m1|m2|lastPit|14 个坑` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(if (ended) 1 else 0).append('|')
        sb.append(winner).append('|').append(moves1).append('|').append(moves2).append('|')
        sb.append(lastPit).append('|')
        sb.append(b.joinToString(","))
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 7) return false
        val t = p[0].toIntOrNull() ?: return false
        val ov = p[1].toIntOrNull() ?: return false
        val w = p[2].toIntOrNull() ?: return false
        val m1 = p[3].toIntOrNull() ?: return false
        val m2 = p[4].toIntOrNull() ?: return false
        val lp = p[5].toIntOrNull() ?: return false
        if (t != P1 && t != P2) return false
        if (ov != 0 && ov != 1) return false
        if (w != 0 && w != P1 && w != P2) return false
        if (m1 < 0 || m2 < 0) return false
        if (lp < -1 || lp >= CELLS) return false

        val parts = p[6].split(',')
        if (parts.size != CELLS) return false
        val parsed = IntArray(CELLS)
        for ((i, v) in parts.withIndex()) {
            val n = v.toIntOrNull() ?: return false
            if (n < 0 || n > TOTAL_SEEDS) return false
            parsed[i] = n
        }
        // 种子守恒：总和不许超过 48。**不能写等号** ——
        // 收尾阶段小坑已经倒空、大坑还没加分，中间态会小于 48。
        if (parsed.sum() > TOTAL_SEEDS) return false

        parsed.copyInto(b)
        turn = t; ended = ov == 1; winner = w
        moves1 = m1; moves2 = m2; lastPit = lp
        return true
    }
}
