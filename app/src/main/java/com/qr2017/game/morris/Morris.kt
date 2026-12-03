package com.qr2017.game.morris

/**
 * 米字棋（Nine Men's Morris / 三子棋）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * ## 棋盘
 *
 * 24 个点，排成「三个同心方框 + 四个中点连线」。点编号固定，
 * 坐标用 7×7 网格的一对 (列, 行)，View 层直接拿它画图：
 *
 * ```
 * 0-----------1-----------2
 * |           |           |
 * |   3-------4-------5   |
 * |   |       |       |   |
 * |   |   6---7---8   |   |
 * |   |   |       |   |   |
 * 9--10--11      12--13--14
 * |   |   |       |   |   |
 * |   |   15--16--17   |   |
 * |   |       |       |   |
 * |   18------19------20  |
 * |           |           |
 * 21----------22----------23
 * ```
 *
 * ## 三个阶段
 *
 * 1. **摆子**：双方各 9 颗，轮流放到空点。
 * 2. **走子**：子摆完后，轮流把己方一子移到相邻空点。
 * 3. **飞子**：一方只剩 3 颗时，可以飞到任意空点（不再受相邻限制）。
 *
 * ## 成三（mill）
 *
 * 三个己方子连成一条直线（共 16 条）就能吃掉对方一子。
 * **但不能吃对方已经成三的子** —— 除非对方所有子都在三连里，
 * 那时才可以吃。这条是米字棋最容易被漏掉的规则，
 * 漏了会变成「谁先成三谁被反复拆散」，棋的味道全没了。
 *
 * ## 胜负
 *
 * 对方总子数（盘上 + 手里）不足 3 → 对方输；
 * 或者走子阶段对方一步都走不了（被堵死）→ 对方输。
 */
class Morris {

    companion object {
        const val EMPTY = 0
        const val P1 = 1
        const val P2 = 2

        /** 每方开局手牌数。 */
        const val HAND = 9

        /** 每方最少要有几颗子（盘上+手里）才算活着。 */
        const val MIN_ALIVE = 3

        /** 24 个点的 7×7 网格坐标，下标就是点编号。 */
        val COORD: List<Pair<Int, Int>> = listOf(
            0 to 0, 3 to 0, 6 to 0,
            1 to 1, 3 to 1, 5 to 1,
            2 to 2, 3 to 2, 4 to 2,
            0 to 3, 1 to 3, 2 to 3, 4 to 3, 5 to 3, 6 to 3,
            2 to 4, 3 to 4, 4 to 4,
            1 to 5, 3 to 5, 5 to 5,
            0 to 6, 3 to 6, 6 to 6
        )

        /**
         * 相邻点。**必须和 COORD 的几何一致** ——
         * 表错了会出现「视觉上连着、程序说不能走」，玩家一眼就看出是 bug。
         * 这 24 条已经逐条按坐标验过（见 tools/morris_check.py）。
         */
        val ADJ: List<IntArray> = listOf(
            intArrayOf(1, 9),               // 0
            intArrayOf(0, 2, 4),            // 1
            intArrayOf(1, 14),              // 2
            intArrayOf(4, 10),              // 3
            intArrayOf(1, 3, 5, 7),         // 4
            intArrayOf(4, 13),              // 5
            intArrayOf(7, 11),              // 6
            intArrayOf(4, 6, 8),            // 7
            intArrayOf(7, 12),              // 8
            intArrayOf(0, 10, 21),          // 9
            intArrayOf(3, 9, 11, 18),       // 10
            intArrayOf(6, 10, 15),          // 11
            intArrayOf(8, 13, 17),          // 12
            intArrayOf(5, 12, 14, 20),      // 13
            intArrayOf(2, 13, 23),          // 14
            intArrayOf(11, 16),             // 15
            intArrayOf(15, 17, 19),         // 16
            intArrayOf(12, 16),             // 17
            intArrayOf(10, 19),             // 18
            intArrayOf(16, 18, 20, 22),     // 19
            intArrayOf(13, 19),             // 20
            intArrayOf(9, 22),              // 21
            intArrayOf(19, 21, 23),         // 22
            intArrayOf(14, 22)              // 23
        )

        /** 16 条三连。 */
        val MILLS: List<IntArray> = listOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
            intArrayOf(9, 10, 11), intArrayOf(12, 13, 14), intArrayOf(15, 16, 17),
            intArrayOf(18, 19, 20), intArrayOf(21, 22, 23),
            intArrayOf(0, 9, 21), intArrayOf(3, 10, 18), intArrayOf(6, 11, 15),
            intArrayOf(1, 4, 7), intArrayOf(16, 19, 22), intArrayOf(8, 12, 17),
            intArrayOf(5, 13, 20), intArrayOf(2, 14, 23)
        )

        /** 每个点属于哪几条三连，AI 估值要用。 */
        private val MILLS_OF: List<List<IntArray>> = List(24) { p ->
            MILLS.filter { p in it }
        }

        fun other(who: Int) = if (who == P1) P2 else P1

        /** AI 着法的三种形态，`aiMove` 返回值的第一位就是它。 */
        const val PLACE = -1
        const val CAPTURE = -2

        /** 估值里的必胜/必败量级，比任何局面分都大。 */
        private const val MATE = 100_000
    }

    /** 盘面：`at[p]` 是 0 / P1 / P2。 */
    val at = IntArray(24)

    /** 手里还剩几颗。 */
    var hand1 = HAND
        private set
    var hand2 = HAND
        private set

    var turn = P1
        private set

    /** 谁该吃子（成三后还没吃）；0 表示没有待办。 */
    var pending = 0
        private set

    /** 0 未结束 / P1 / P2。 */
    var winner = 0
        private set

    /** 双方各走了多少手，用于成绩（玩家步数越少越好）。 */
    var moves1 = 0
        private set
    var moves2 = 0
        private set

    val isOver: Boolean get() = winner != 0

    /** 还在摆子阶段。 */
    val placing: Boolean get() = hand1 > 0 || hand2 > 0

    fun count(who: Int): Int = at.count { it == who }

    fun total(who: Int) = count(who) + if (who == P1) hand1 else hand2

    /** 现在能不能飞（只剩 3 颗）。 */
    fun canFly(who: Int) = !placing && total(who) == 3

    /** 这个点是不是 who 的三连之一（用于「不能吃已成三的子」）。 */
    fun inMill(p: Int, who: Int): Boolean =
        MILLS_OF[p].any { m -> m.all { at[it] == who } }

    /** 落子之后，这个点是否构成新的三连。 */
    fun makesMill(p: Int, who: Int): Boolean =
        MILLS_OF[p].any { m -> m.all { at[it] == who } }

    fun reset() {
        at.fill(EMPTY)
        hand1 = HAND
        hand2 = HAND
        turn = P1
        pending = 0
        winner = 0
        moves1 = 0
        moves2 = 0
    }

    // ---------- 着法 ----------

    /**
     * 摆子。**有待吃子时不允许摆** —— 成三之后必须先吃，
     * 否则「先摆下一子再回头吃」会让对手以为漏算了。
     */
    fun place(p: Int): Boolean {
        if (isOver || pending != 0) return false
        if (p !in 0 until 24 || at[p] != EMPTY) return false
        val h = if (turn == P1) hand1 else hand2
        if (h <= 0) return false

        at[p] = turn
        if (turn == P1) { hand1--; moves1++ } else { hand2--; moves2++ }
        if (turn == P1 && makesMill(p, P1) || turn == P2 && makesMill(p, P2)) {
            pending = turn
        } else {
            turn = other(turn)
        }
        settleIfQuiet()
        return true
    }

    /**
     * 走子/飞子。摆子阶段不允许。
     *
     * `from` 必须是当前行动方的子，`to` 必须是空点；
     * 不能飞时 `to` 必须在 `from` 的相邻表里。
     */
    fun move(from: Int, to: Int): Boolean {
        if (isOver || pending != 0 || placing) return false
        if (from !in 0 until 24 || to !in 0 until 24) return false
        if (at[from] != turn || at[to] != EMPTY) return false
        if (!canFly(turn) && to !in ADJ[from]) return false

        at[from] = EMPTY
        at[to] = turn
        if (turn == P1) moves1++ else moves2++
        if (makesMill(to, turn)) pending = turn else turn = other(turn)
        settleIfQuiet()
        return true
    }

    /**
     * 吃子。只有 `pending == 行动方` 时可用。
     *
     * **不能吃对方已成三的子**，除非对方所有子都在三连里。
     */
    fun capture(p: Int): Boolean {
        if (isOver || pending == 0) return false
        val foe = other(pending)
        if (p !in 0 until 24 || at[p] != foe) return false

        // 对方是否所有子都成三了
        val allInMill = (0 until 24).filter { at[it] == foe }.all { inMill(it, foe) }
        if (!allInMill && inMill(p, foe)) return false

        at[p] = EMPTY
        pending = 0
        turn = other(turn)
        settleIfQuiet()
        return true
    }

    /** 有成三待吃时，可选的目标。界面用它高亮。 */
    fun captureTargets(): List<Int> {
        if (pending == 0) return emptyList()
        val foe = other(pending)
        val cand = (0 until 24).filter { at[it] == foe }
        val allInMill = cand.all { inMill(it, foe) }
        return if (allInMill) cand else cand.filter { !inMill(it, foe) }
    }

    /** 当前行动方的所有合法着法。AI 和「是否被堵死」都要用。 */
    fun legalMoves(who: Int = turn): List<IntArray> {
        if (isOver || pending != 0) return emptyList()
        if (placing) {
            if ((if (who == P1) hand1 else hand2) <= 0) return emptyList()
            return (0 until 24).filter { at[it] == EMPTY }.map { intArrayOf(-1, it) }
        }
        val fly = canFly(who)
        val out = ArrayList<IntArray>()
        for (p in 0 until 24) {
            if (at[p] != who) continue
            if (fly) {
                for (q in 0 until 24) if (at[q] == EMPTY) out.add(intArrayOf(p, q))
            } else {
                for (q in ADJ[p]) if (at[q] == EMPTY) out.add(intArrayOf(p, q))
            }
        }
        return out
    }

    /** 把待吃子处理完、且没有待吃时，检查终局。 */
    private fun settleIfQuiet() {
        if (pending != 0) return
        // 子数不足 3 直接判负
        if (total(P1) < MIN_ALIVE) { winner = P2; return }
        if (total(P2) < MIN_ALIVE) { winner = P1; return }
        // 摆完子后，轮到谁走不动谁输
        if (!placing && legalMoves(turn).isEmpty()) {
            winner = other(turn)
        }
    }

    // ---------- AI ----------

    /** 当前行动方（考虑待吃子）的全部着法。 */
    private fun allMovesFor(who: Int): List<IntArray> {
        if (isOver) return emptyList()
        if (pending == who) {
            return captureTargets().map { intArrayOf(CAPTURE, it) }
        }
        if (pending != 0) return emptyList()
        if (placing) {
            if ((if (who == P1) hand1 else hand2) <= 0) return emptyList()
            return (0 until 24).filter { at[it] == EMPTY }.map { intArrayOf(PLACE, it) }
        }
        return legalMoves(who)
    }

    /** 在真实规则上执行一步，返回执行前的快照，供 [restore]。 */
    private fun applyReal(mv: IntArray, who: Int): Snapshot {
        val u = snapshot()
        when (mv[0]) {
            PLACE -> place(mv[1])
            CAPTURE -> capture(mv[1])
            else -> move(mv[0], mv[1])
        }
        return u
    }

    /**
     * AI 走一步。返回 `intArrayOf(from, to)`：
     * `from == PLACE(-1)` 表示摆子到 `to`，`from == CAPTURE(-2)` 表示吃 `to`。
     * 没着法返回 null。
     *
     * @param level 0 简单 / 1 普通 / 2 困难
     * @param who   谁在下（必须是它的回合，或它有待吃子）
     */
    fun aiMove(level: Int, who: Int = turn): IntArray? {
        if (isOver) return null
        val moves = allMovesFor(who)
        if (moves.isEmpty()) return null
        if (level == 0) return moves.random()

        // 简单就随机；普通深度 2，困难深度 4。
        val depth = if (level >= 2) 4 else 2
        var best = moves[0]
        var bestScore = Int.MIN_VALUE + 1
        var alpha = Int.MIN_VALUE + 1
        for (mv in moves) {
            val u = applyReal(mv, who)
            // 执行后若轮到同一方（还有待吃子），仍然算 it 走；否则换人
            val next = if (pending == who) who else other(who)
            val v = -negamax(depth - 1, next, -MATE, -alpha)
            restore(u)
            if (v > bestScore) { bestScore = v; best = mv }
            if (bestScore > alpha) alpha = bestScore
        }
        return best
    }

    /**
     * negamax + α-β。站在 `who` 的角度返回分值。
     *
     * 走子一律通过真实规则函数 [applyReal] 执行，
     * 所以「成三后必须先吃、吃子后有子不满足 3 才算死」这些规则
     * 在搜索里和实战完全一致 —— 不会出现 AI 自认为赢了、实战却不认。
     */
    private fun negamax(depth: Int, who: Int, alpha0: Int, beta0: Int): Int {
        if (winner != 0) return if (winner == who) MATE + depth else -MATE - depth
        if (depth == 0) return evaluate(who)
        val moves = allMovesFor(who)
        if (moves.isEmpty()) return -MATE - depth   // 无路可走 = 输

        var alpha = alpha0
        val beta = beta0
        var best = Int.MIN_VALUE + 1
        for (mv in moves) {
            val u = applyReal(mv, who)
            val next = if (pending == who) who else other(who)
            val v = -negamax(depth - 1, next, -beta, -alpha)
            restore(u)
            if (v > best) best = v
            if (best > alpha) alpha = best
            if (alpha >= beta) break
        }
        return best
    }

    /** 局面估值，站在 `me` 的角度（不改变任何状态）。 */
    private fun evaluate(me: Int): Int {
        val foe = other(me)
        var s = 0
        // 子数差：最直接的实力指标
        s += (total(me) - total(foe)) * 120
        for (m in MILLS) {
            val mine = m.count { at[it] == me }
            val theirs = m.count { at[it] == foe }
            val empty = m.count { at[it] == EMPTY }
            if (mine == 3) s += 200
            if (theirs == 3) s -= 200
            if (mine == 2 && empty == 1) s += 40
            if (theirs == 2 && empty == 1) s -= 40
            if (mine == 1 && empty == 2) s += 4
        }
        // 中心点略优（活动空间大）
        for (p in 0 until 24) {
            if (at[p] == me) s += centerBonus(p)
            else if (at[p] == foe) s -= centerBonus(p)
        }
        // 机动性
        if (!placing && pending == 0) {
            s += (legalMoves(me).size - legalMoves(foe).size) * 6
        }
        return s
    }

    private fun centerBonus(p: Int): Int {
        val (c, r) = COORD[p]
        val d = kotlin.math.abs(c - 3) + kotlin.math.abs(r - 3)
        return when (d) { 0 -> 6; 1 -> 4; 2 -> 2; else -> 0 }
    }

    private fun snapshot(): Snapshot =
        Snapshot(at.copyOf(), hand1, hand2, turn, pending, winner, moves1, moves2)

    private fun restore(s: Snapshot) {
        s.at.copyInto(at)
        hand1 = s.hand1; hand2 = s.hand2
        turn = s.turn; pending = s.pending; winner = s.winner
        moves1 = s.moves1; moves2 = s.moves2
    }

    private class Snapshot(
        val at: IntArray, val hand1: Int, val hand2: Int,
        val turn: Int, val pending: Int, val winner: Int,
        val moves1: Int, val moves2: Int
    )

    // ---------- 存档 ----------

    /** `turn|hand1|hand2|pending|winner|moves1|moves2|盘面24位` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(hand1).append('|').append(hand2).append('|')
        sb.append(pending).append('|').append(winner).append('|')
        sb.append(moves1).append('|').append(moves2).append('|')
        for (v in at) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 8) return false
        val t = p[0].toIntOrNull() ?: return false
        val h1 = p[1].toIntOrNull() ?: return false
        val h2 = p[2].toIntOrNull() ?: return false
        val pd = p[3].toIntOrNull() ?: return false
        val w = p[4].toIntOrNull() ?: return false
        val m1 = p[5].toIntOrNull() ?: return false
        val m2 = p[6].toIntOrNull() ?: return false
        if (t != P1 && t != P2) return false
        if (h1 !in 0..HAND || h2 !in 0..HAND) return false
        if (pd != 0 && pd != P1 && pd != P2) return false
        if (w != 0 && w != P1 && w != P2) return false
        if (m1 < 0 || m2 < 0) return false

        val cells = p[7]
        if (cells.length != 24) return false
        val parsed = IntArray(24)
        for ((i, ch) in cells.withIndex()) {
            val v = when (ch) { '0' -> EMPTY; '1' -> P1; '2' -> P2; else -> return false }
            parsed[i] = v
        }
        // 盘上子 + 手里未摆的子 ≤ 9。**不能写等号**：
        // 被吃掉一颗之后总数就永久小于 9，用等号会把「已经有吃子的存档」全部拒之门外，
        // 玩家吃掉对方一子、退出再进，棋局就被重置了。
        val c1 = parsed.count { it == P1 }
        val c2 = parsed.count { it == P2 }
        if (c1 + h1 > HAND || c2 + h2 > HAND) return false

        parsed.copyInto(at)
        turn = t; hand1 = h1; hand2 = h2; pending = pd
        winner = w; moves1 = m1; moves2 = m2
        return true
    }
}
