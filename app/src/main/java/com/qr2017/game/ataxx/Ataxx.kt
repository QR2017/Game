package com.qr2017.game.ataxx

/**
 * 同化棋（Ataxx）。纯 Kotlin，不碰 Android。
 *
 * ## 规则（就两条）
 *
 * 1. 轮到你时选一个**自己的子**，两种走法：
 *    - **相邻空格 = 复制**：原格留子，落点再多一颗（盘上子数 +1）
 *    - **距离 2 = 跳跃**：原格空出来，子挪过去（中间是什么都行，子数不变）
 * 2. 落点**周围 8 格里的敌子，全部变成你的子**。
 *
 * ⚠️ 这两者的差别是这游戏能不能玩下去的关键：**只有相邻格会增殖**。
 * 如果两种都写成「移动」，总数永远是 2 颗子，棋盘永远铺不满 ——
 * 我第一版就是这么写的，被自己写的一条 `now == prev || now == prev`
 * 恒真断言掩盖了（断言写错 = 测试全绿但规则是错的）。
 *
 * 开局棋盘正中两两对角的 2 颗子（红白各一），谁先手由调用方决定。
 * 一方无子可走（子被吃光、或全被堵死）就结束，子多者胜；
 * 双方连续 1 次都无子可下也算结束（此时按子数判）。
 *
 * ## 为什么它和库里那 12 个棋类都不重样
 *
 * 五子/黑白/四子/象棋/围棋…… 全是「在棋盘上放子、走子、吃子（提子）」。
 * 同化棋的关键动作是**「落点周围的敌子变阵营」** —— 不是把子从棋盘上拿掉，
 * 而是直接把它染成自己的颜色。所以一局的子数**总数不变**（除非跳到自己子旁），
 * 盘面是「此消彼长」而不是「越下越少」。这是全库第一个"变子"机制的棋。
 *
 * ## 为什么用 7×7
 *
 * 常见规格是 7×7（84 格，开局 2 子留 82 空）。9×9 在手机上格子会太小，
 * 5×5 又太快（十几手就满了）。7×7 在手机上一个格子约 48dp，点得准。
 */
class Ataxx {

    companion object {
        const val EMPTY = 0
        const val P1 = 1
        const val P2 = 2

        const val SIZE = 7
        const val CELLS = SIZE * SIZE

        /** 8 个方向的 (行, 列) 增量。 */
        val DIR8: List<Pair<Int, Int>> = listOf(
            -1 to -1, -1 to 0, -1 to 1,
            0 to -1, 0 to 1,
            1 to -1, 1 to 0, 1 to 1
        )

        fun other(who: Int) = if (who == P1) P2 else P1

        /** 估值里的必胜/必败量级。 */
        private const val MATE = 100_000

        /**
         * 搜索节点预算。
         *
         * 7×7 上开局分支因子约 40，depth 4 不带剪枝是 40⁴≈2.6M 节点；
         * 就算 alpha-beta 砍到平方根量级也有几万，**手机上会卡住一两秒**。
         * 所以给一个硬上限：超了就退回静态评估 —— 搜索变成「算多少算多少」，
         * 不会因为盘面大而卡到玩家以为死机。
         */
        private const val NODE_BUDGET = 15_000
    }

    /** 盘面，按下标存 P1/P2/EMPTY。 */
    val at = IntArray(CELLS)

    var turn = P1
        private set

    /** 0 未结束 / P1 / P2 / 平局也是 0（用 [isOver] 区分）。 */
    var winner = 0
        private set

    /** 有一方已经无子可走了吗（结束标志）。 */
    var ended = false
        private set

    var moves1 = 0
        private set
    var moves2 = 0
        private set

    /** 最近一次落点，界面高亮用。 */
    var lastTo = -1
        private set

    init {
        newGame()
    }

    fun newGame() {
        at.fill(EMPTY)
        // 标准 Ataxx 开局：**四个角**各一颗，红在左上/右下，蓝在右上/左下。
        //
        // ⚠️ 原来这里是「正中对角两颗」((2,2) 红 / (3,3) 蓝) —— 那是个**严重错误**：
        // 两颗子只隔一个对角，先手第一手就能把对方的子同化掉，
        // 于是**开局一手定胜负**（实测 15 种着法里有 5 种直接清盘）。
        // 表现就是「谁先手谁赢」「AI 赢完重开还是立刻赢，切不回来」。
        //
        // 四角开局是标准摆法：双方距离 4 格以上，头几手只能各自铺路，
        // 实测随机对局 71~102 手才结束，才有"对弈"可言。
        set(0, 0, P1)
        set(SIZE - 1, SIZE - 1, P1)
        set(0, SIZE - 1, P2)
        set(SIZE - 1, 0, P2)
        turn = P1
        winner = 0
        ended = false
        moves1 = 0
        moves2 = 0
        lastTo = -1
    }

    private fun set(r: Int, c: Int, v: Int) {
        if (r in 0 until SIZE && c in 0 until SIZE) at[r * SIZE + c] = v
    }

    fun cell(r: Int, c: Int): Int =
        if (r in 0 until SIZE && c in 0 until SIZE) at[r * SIZE + c] else -1

    fun count(who: Int): Int = at.count { it == who }

    val isOver: Boolean get() = ended

    /** 某一方的所有着法。每步 = (from, to)。跳子用距离 2。 */
    fun movesFor(who: Int): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (f in 0 until CELLS) {
            if (at[f] != who) continue
            val fr = f / SIZE
            val fc = f % SIZE
            for (sr in -2..2) {
                for (sc in -2..2) {
                    val dist = maxOf(kotlin.math.abs(sr), kotlin.math.abs(sc))
                    if (dist != 1 && dist != 2) continue
                    // dist 2 必须是「直线」（横/竖/对角）。(1,2) 这种马步不算
                    if (dist == 2 && sr != 0 && sc != 0 && kotlin.math.abs(sr) != kotlin.math.abs(sc)) continue
                    val tr = fr + sr
                    val tc = fc + sc
                    if (tr !in 0 until SIZE || tc !in 0 until SIZE) continue
                    val t = tr * SIZE + tc
                    if (at[t] != EMPTY) continue
                    out.add(intArrayOf(f, t))
                }
            }
        }
        return out
    }

    fun legal(): List<IntArray> = movesFor(turn)

    /**
     * 落子。返回同化了几颗敌子（0 也有可能，比如跳到空角落）。
     * 非法则返回 -1。
     *
     * 相邻格落子**不**清空原格 —— 那是复制，盘上子数 +1。
     */
    fun move(from: Int, to: Int): Int {
        if (ended) return -1
        if (from !in 0 until CELLS || to !in 0 until CELLS) return -1
        if (at[from] != turn || at[to] != EMPTY) return -1
        val fr = from / SIZE
        val fc = from % SIZE
        val tr = to / SIZE
        val tc = to % SIZE
        val dr = kotlin.math.abs(tr - fr)
        val dc = kotlin.math.abs(tc - fc)
        val d = maxOf(dr, dc)
        // 走一格，或沿 8 方向跳两格（横/竖/对角）。(1,2) 马步不算
        val legal = (d == 1) || (d == 2 && (dr == 0 || dc == 0 || dr == dc))
        if (!legal) return -1

        // 相邻格是「复制」（原格留子），距离 2 是「跳跃」（原格空出）
        if (maxOf(dr, dc) == 2) at[from] = EMPTY
        at[to] = turn
        val foe = other(turn)
        var flipped = 0
        for ((sr, sc) in DIR8) {
            val r = tr + sr
            val c = tc + sc
            if (r !in 0 until SIZE || c !in 0 until SIZE) continue
            val i = r * SIZE + c
            if (at[i] == foe) {
                at[i] = turn
                flipped++
            }
        }
        if (turn == P1) moves1++ else moves2++
        lastTo = to
        nextTurn()
        return flipped
    }

    /** 换手。
     *
     * - 一方**一颗子都没有** → 立刻终局（这是最常见的结果）
     * - 换到的一方走不了 → 让它「过」，由对方走（标准 Ataxx 的 pass 规则）；
     *   两边都走不了才终局
     *
     * 第一版写成「换到的一方走不了就直接终局」，问题是子还在、只是被堵死时
     * 提前结束会把本来能继续的局判成输赢，子数也不代表局面强弱。
     */
    private fun nextTurn() {
        turn = other(turn)
        if (count(turn) == 0 || count(other(turn)) == 0) {
            ended = true
            settle()
            return
        }
        if (movesFor(turn).isEmpty()) {
            val back = other(turn)
            if (movesFor(back).isEmpty()) {
                ended = true
                settle()
            } else {
                turn = back    // 对方过一手
            }
        }
    }

    private fun settle() {
        val a = count(P1)
        val b = count(P2)
        winner = when {
            a > b -> P1
            b > a -> P2
            else -> 0
        }
    }

    // ---------- AI ----------

    /** 本次 `aiMove` 已展开的节点数，超 [NODE_BUDGET] 就停。 */
    private var nodes = 0

    /**
     * 选一步。`level`：0 随机 / 1 贪心 / 2 深度 2 / 3 深度 4。
     * 估值 = 子数差 + 角/活子加分（见 [evaluate]）。
     */
    fun aiMove(level: Int, who: Int = turn): IntArray? {
        val moves = movesFor(who)
        if (moves.isEmpty()) return null
        if (level == 0) return moves.random()
        val depth = when (level) {
            1 -> 0
            2 -> 2
            else -> 4
        }
        nodes = 0
        var best = moves[0]
        var bestScore = Int.MIN_VALUE
        for (m in moves) {
            val g = copy()
            g.move(m[0], m[1])
            val s = if (g.ended) {
                when (g.winner) {
                    who -> MATE
                    Ataxx.other(who) -> -MATE
                    else -> 0
                }
            } else {
                negamax(g, depth, who, -MATE, MATE)
            }
            if (s > bestScore) {
                bestScore = s
                best = m
            }
            if (nodes > NODE_BUDGET) break   // 预算用完，已挑出的最优就收
        }
        return best
    }

    /** 以 [me] 为视角的极大极小（对手取负）。 */
    private fun negamax(g: Ataxx, depth: Int, me: Int, alpha0: Int, beta0: Int): Int {
        nodes++
        if (nodes > NODE_BUDGET) return g.evaluate(me)
        if (g.ended || depth == 0) return g.evaluate(me)
        val moves = g.movesFor(g.turn)
        if (moves.isEmpty()) return g.evaluate(me)
        var alpha = alpha0
        var best = Int.MIN_VALUE
        for (m in moves) {
            val c = g.copy()
            c.move(m[0], m[1])
            val s = -negamax(c, depth - 1, Ataxx.other(me), -beta0, -alpha)
            if (s > best) best = s
            if (best > alpha) alpha = best
            if (alpha >= beta0) break
        }
        return best
    }

    /**
     * 站 [me] 视角的静态评估。
     *
     * **主项是子数差**，副项是「活子」：旁边有空格的子才能继续扩张。
     *
     * 早期版本这里调 `movesFor()` 算机动性 —— 一次评估要枚举两方的全部着法（≈1200 次操作），
     * 搜索里一次 `aiMove` 会调几千次，手机上直接卡住。
     * 现在只数空格邻居，O(49×8)，成本差两个量级而信息量差不多。
     */
    fun evaluate(me: Int): Int {
        val foe = other(me)
        var mine = 0
        var theirs = 0
        var bonus = 0
        for (i in 0 until CELLS) {
            val v = at[i]
            if (v != me && v != foe) continue
            val sign = if (v == me) 1 else -1
            if (v == me) mine++ else theirs++
            val r = i / SIZE
            val c = i % SIZE
            // 角上的子邻居最少，最难被同化
            if ((r == 0 || r == SIZE - 1) && (c == 0 || c == SIZE - 1)) bonus += 12 * sign
            // 旁边有空位才能扩张
            if (hasEmptyNeighbor(r, c)) bonus += 3 * sign
        }
        return (mine - theirs) * 100 + bonus
    }

    private fun hasEmptyNeighbor(r: Int, c: Int): Boolean {
        for ((dr, dc) in DIR8) {
            val rr = r + dr
            val cc = c + dc
            if (rr in 0 until SIZE && cc in 0 until SIZE && at[rr * SIZE + cc] == EMPTY) return true
        }
        return false
    }

    fun copy(): Ataxx {
        val g = Ataxx()
        System.arraycopy(at, 0, g.at, 0, CELLS)
        g.turn = turn
        g.winner = winner
        g.ended = ended
        g.moves1 = moves1
        g.moves2 = moves2
        g.lastTo = lastTo
        return g
    }

    // ---------- 存档 ----------

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(ended).append('|').append(winner)
            .append('|').append(moves1).append('|').append(moves2)
            .append('|').append(lastTo).append('|')
        for (v in at) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 7) return false
        val t = p[0].toIntOrNull() ?: return false
        if (t != P1 && t != P2) return false
        val en = p[1].toBooleanStrictOrNull() ?: return false
        val w = p[2].toIntOrNull() ?: return false
        if (w !in 0..2) return false
        val m1 = p[3].toIntOrNull() ?: return false
        val m2 = p[4].toIntOrNull() ?: return false
        if (m1 < 0 || m2 < 0) return false
        val lt = p[5].toIntOrNull() ?: return false
        if (lt < -1 || lt >= CELLS) return false
        val cells = p[6]
        if (cells.length != CELLS) return false
        val parsed = IntArray(CELLS)
        for ((i, ch) in cells.withIndex()) {
            if (ch !in '0'..'2') return false
            parsed[i] = ch - '0'
        }
        // 至少双方各剩一颗才可能是活局；全空/单方全空读回来也没意义
        if (parsed.count { it == P1 } == 0 && parsed.count { it == P2 } == 0) return false
        parsed.copyInto(at)
        turn = t; ended = en; winner = w
        moves1 = m1; moves2 = m2; lastTo = lt
        return true
    }
}
