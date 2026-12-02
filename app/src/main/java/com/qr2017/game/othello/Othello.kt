package com.qr2017.game.othello

import kotlin.random.Random

/**
 * 黑白棋（Reversi / Othello）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 8×8。玩家执黑先手，AI 执白。
 *
 * ## 规则里最容易做错的三件事
 *
 * 1. **必须夹住才可能落子** —— 只在空位放下自己的子、把这个方向上
 *    连续的一串对手子夹在两头之间，才合法。一步夹不住任何东西 = 不能下。
 * 2. **无子可下要跳过**，不是判负。一方被跳过时另一方能连走。
 * 3. **两边都不能下才终局**，按子数多者胜；平局是和棋。
 *    很多人以为"下满 60 格才结束"，其实经常提前结束。
 *
 * ## AI 三档
 *
 * - **简单**：随机挑一个合法点，但会优先选能多翻的地方（不至于挨打不还手）。
 * - **普通**：单层贪心，用带**位置权重**的估值（角和边比中间值钱），
 *           顺带看一步对手的最佳回应。
 * - **困难**：α-β 搜索深度 5，估值加**行动力**（对手可下点数越少越好）
 *           和**稳定子**（角上的子永远翻不掉）。
 *
 * 黑白棋的 AI 有个反直觉的地方：**中盘翻得多不代表好**，
 * 把子翻光会让对手无子可下反而被迫让出角。所以困难档的估值
 * 特意压制"自己子多"这一项。
 */
class Othello(val size: Int = 8, private val rng: Random = Random.Default) {

    companion object {
        const val EMPTY = 0
        const val BLACK = 1
        const val WHITE = 2

        /** 一次 AI 思考最多展开多少个节点。 */
        private const val NODE_BUDGET = 3_000

        private val DIRS = listOf(
            -1 to -1, -1 to 0, -1 to 1,
            0 to -1, 0 to 1,
            1 to -1, 1 to 0, 1 to 1
        )

        /**
         * 位置权重表：角 100（永不翻），角旁 -25（等于送角），边 12，中心区 1~6。
         */
        private val WEIGHT = intArrayOf(
            100, -25, 12, 6, 6, 12, -25, 100,
            -25, -35, -2, -2, -2, -2, -35, -25,
            12, -2, 1, 1, 1, 1, -2, 12,
            6, -2, 1, 2, 2, 1, -2, 6,
            6, -2, 1, 2, 2, 1, -2, 6,
            12, -2, 1, 1, 1, 1, -2, 12,
            -25, -35, -2, -2, -2, -2, -35, -25,
            100, -25, 12, 6, 6, 12, -25, 100
        )
    }

    /** 按行展开。 */
    val board = IntArray(size * size)

    /** 当前该谁下；0 表示双方都动不了（终局）。 */
    var turn = BLACK
        internal set

    /** 已经走了几手（不含跳过）。 */
    var plies = 0
        private set

    /** 上一手是否被跳过 —— 界面要提示"对方无子可下"。 */
    var lastSkipped = 0
        private set

    init {
        reset()
    }

    fun reset() {
        board.fill(EMPTY)
        // 标准开局：中间四格交叉摆
        val a = size / 2 - 1
        val b = size / 2
        set(a, a, WHITE)
        set(b, b, WHITE)
        set(a, b, BLACK)
        set(b, a, BLACK)
        turn = BLACK
        plies = 0
        lastSkipped = 0
    }

    private fun set(r: Int, c: Int, v: Int) {
        if (r in 0 until size && c in 0 until size) board[r * size + c] = v
    }

    fun at(r: Int, c: Int): Int =
        if (r in 0 until size && c in 0 until size) board[r * size + c] else -1

    private fun other(who: Int) = if (who == BLACK) WHITE else BLACK

    fun count(who: Int): Int = board.count { it == who }

    /**
     * 在 (r,c) 落 `who` 的子会翻掉哪些格子。
     *
     * 返回被翻的格子下标列表；**空表示这步不合法**。
     * 这是整个游戏唯一的合法性判据，落子/提示/AI 全用这一份。
     */
    fun flips(r: Int, c: Int, who: Int): IntArray {
        if (r !in 0 until size || c !in 0 until size) return IntArray(0)
        if (board[r * size + c] != EMPTY) return IntArray(0)

        val foe = other(who)
        val out = ArrayList<Int>(16)
        for ((dr, dc) in DIRS) {
            val line = ArrayList<Int>(8)
            var rr = r + dr
            var cc = c + dc
            while (rr in 0 until size && cc in 0 until size && board[rr * size + cc] == foe) {
                line.add(rr * size + cc)
                rr += dr
                cc += dc
            }
            // 必须是「对手子 + 自己的子」收尾，中间夹空或出界都不算
            if (line.isNotEmpty() &&
                rr in 0 until size && cc in 0 until size &&
                board[rr * size + cc] == who
            ) {
                out.addAll(line)
            }
        }
        return out.toIntArray()
    }

    /** 当前方所有合法点。 */
    fun legalMoves(who: Int = turn): List<Int> {
        val out = ArrayList<Int>(16)
        for (i in 0 until size * size) {
            if (board[i] != EMPTY) continue
            if (flips(i / size, i % size, who).isNotEmpty()) out.add(i)
        }
        return out
    }

    fun canPlay(who: Int = turn): Boolean {
        for (i in 0 until size * size) {
            if (board[i] != EMPTY) continue
            if (flips(i / size, i % size, who).isNotEmpty()) return true
        }
        return false
    }

    /**
     * 落子。**不合法返回 false**。
     *
     * 落完自动轮换；若对方无子可下则**跳回自己**（并记 [lastSkipped]）。
     */
    fun place(r: Int, c: Int): Boolean {
        val who = turn
        if (who == EMPTY) return false
        val f = flips(r, c, who)
        if (f.isEmpty()) return false

        board[r * size + c] = who
        for (i in f) board[i] = who
        plies++
        lastSkipped = 0

        val foe = other(who)
        turn = if (canPlay(foe)) {
            foe
        } else {
            // 对方没得下 —— 若自己还能下就继续，否则终局（双方都停）
            lastSkipped = foe
            if (canPlay(who)) who else 0
        }
        return true
    }

    /** 双方都无子可下 —— 终局。`turn == 0` 表示这个状态。 */
    val isOver: Boolean get() = turn == 0

    /** 胜方：0 平局，其余返回 BLACK/WHITE。**只在终局时有意义**。 */
    fun winner(): Int {
        val b = count(BLACK)
        val w = count(WHITE)
        return when {
            b > w -> BLACK
            w > b -> WHITE
            else -> 0
        }
    }

    // ---------- AI ----------

    /**
     * @param level 0 简单 / 1 普通 / 2 困难
     * @param who   谁在下
     * @return 落子格子下标；无子可下返回 -1
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        val moves = legalMoves(who)
        if (moves.isEmpty()) return -1

        // 只有一步就下它，省得白算
        if (moves.size == 1) return moves[0]

        return when (level) {
            0 -> pickEasy(moves, who)
            1 -> pickNormal(moves, who)
            else -> pickHard(moves, who)
        }
    }

    private fun pickEasy(moves: List<Int>, who: Int): Int {
        // 稍微偏好翻得多的，但只在"翻得不算少"的里面随机选
        val scored = moves.map { it to flips(it / size, it % size, who).size }
        val max = scored.maxOf { it.second }
        val good = scored.filter { it.second >= max - 1 }
        return good[rng.nextInt(good.size)].first
    }

    private fun pickNormal(moves: List<Int>, who: Int): Int {
        var best = moves[0]
        var bestScore = Int.MIN_VALUE
        for (i in moves) {
            val s = placeAndScore(i, who) { evaluateSimple(who) }
            if (s > bestScore) {
                bestScore = s
                best = i
            }
        }
        return best
    }

    private fun pickHard(moves: List<Int>, who: Int): Int {
        // 先按静态分排序，好棋先搜，剪枝才有效
        // 注意：flips 要求目标格是空的，所以**不能先摆子再算**
        val ordered = moves.sortedByDescending { i ->
            WEIGHT[i] + flips(i / size, i % size, who).size
        }.take(8)

        var best = ordered.first()
        var bestScore = Int.MIN_VALUE
        var alpha = Int.MIN_VALUE + 1

        // alpha 逐轮收紧；Kotlin 的 lambda 捕获的是变量本身，
        // 所以里面读到的一定是最新值，剪枝不会退化。
        // 预算整次思考共享：写在循环里等于每个候选点各给一份，
        // 8 个候选就变成 8 倍总量，手机上会明显卡顿
        budget = NODE_BUDGET
        for (i in ordered) {
            val s = placeAndScore(i, who) {
                minimax(4, alpha, Int.MAX_VALUE, other(who), who)
            }
            if (s > bestScore) {
                bestScore = s
                best = i
            }
            if (s > alpha) alpha = s
        }
        return best
    }

    private var budget = 0

    /**
     * 在 i 落子、回调算分、再还原。
     *
     * 还原时**连 turn / plies / lastSkipped 一起还要** ——
     * 只还原 board 是最常见的内存态 bug：AI 算完轮到谁就乱了。
     */
    private inline fun placeAndScore(i: Int, who: Int, score: () -> Int): Int {
        val backup = board.copyOf()
        val bt = turn
        val bp = plies
        val bs = lastSkipped

        // **必须先算 flips 再落子** —— flips() 要求目标格是空的，
        // 先写 board[i] 会让它返回空数组，AI 模拟的每一步就都不翻子了
        val f = flips(i / size, i % size, who)
        board[i] = who
        for (j in f) board[j] = who

        val s = score()

        backup.copyInto(board)
        turn = bt
        plies = bp
        lastSkipped = bs
        return s
    }

    private fun minimax(depth: Int, alpha0: Int, beta0: Int, turn: Int, me: Int): Int {
        // 预算用尽就按当前估值交差 —— 宁可少算两层，也不能让界面卡住几秒。
        // 手机上的"想很久"和"卡死了"是同一件事。
        if (budget <= 0) return evaluateFull(me)
        budget--
        if (depth == 0) return evaluateFull(me)

        val moves = legalMoves(turn)
        if (moves.isEmpty()) {
            // 这一方没得下 —— 看对方能不能下
            if (!canPlay(other(turn))) {
                // 双方都停 = 终局，直接按子数差给分（乘个大数，压过一切）
                val diff = count(me) - count(other(me))
                return if (diff > 0) 100_000 + diff else if (diff < 0) -100_000 + diff else 0
            }
            // 跳过，换对方走，深度不减（没有落子，不算一层）
            return minimax(depth, alpha0, beta0, other(turn), me)
        }

        val ordered = moves.sortedByDescending { i -> WEIGHT[i] }.take(10)

        if (turn == me) {
            var value = Int.MIN_VALUE + 1
            var alpha = alpha0
            for (i in ordered) {
                val s = placeAndScore(i, turn) {
                    minimax(depth - 1, alpha, beta0, other(turn), me)
                }
                if (s > value) value = s
                if (value > alpha) alpha = value
                if (alpha >= beta0) break
            }
            return value
        } else {
            var value = Int.MAX_VALUE
            var beta = beta0
            for (i in ordered) {
                val s = placeAndScore(i, turn) {
                    minimax(depth - 1, alpha0, beta, other(turn), me)
                }
                if (s < value) value = s
                if (value < beta) beta = value
                if (alpha0 >= beta) break
            }
            return value
        }
    }

    /**
     * 简单估值：只看位置权重 + 翻转数。
     *
     * 位置权重是黑白棋最要紧的常识：**角最值钱**（权重 100，占住就永远翻不掉），
     * 角旁边那几格最危险（-25）—— 占了等于把角让给对手。
     */
    private fun evaluateSimple(me: Int): Int {
        var s = 0
        for (i in 0 until size * size) {
            when (board[i]) {
                me -> s += WEIGHT[i]
                other(me) -> s -= WEIGHT[i]
            }
        }
        return s
    }

    /**
     * 困难档估值：位置 + 行动力 + 稳定子，并且**压低子数差**。
     *
     * 子数差只给很小权重（最后才重要）。中盘子多 = 可下点少 = 挨打，
     * 这是黑白棋新手最常犯的错，AI 也不该犯。
     */
    private fun evaluateFull(me: Int): Int {
        var pos = 0
        for (i in 0 until size * size) {
            when (board[i]) {
                me -> pos += WEIGHT[i]
                other(me) -> pos -= WEIGHT[i]
            }
        }
        val myMoves = legalMoves(me).size
        val foeMoves = legalMoves(other(me)).size
        val mobility = (myMoves - foeMoves) * 12
        val corners = cornersTaken(me)
        val diff = (count(me) - count(other(me)))
        return pos * 3 + mobility + corners * 40 + diff
    }

    /** 占住的角数差。 */
    private fun cornersTaken(me: Int): Int {
        var s = 0
        for ((r, c) in listOf(0 to 0, 0 to size - 1, size - 1 to 0, size - 1 to size - 1)) {
            when (at(r, c)) {
                me -> s++
                other(me) -> s--
            }
        }
        return s
    }

    // ---------- 存档 ----------

    /** `size|turn|plies|格子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(turn).append('|').append(plies).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 4) return false
        if (p[0].toIntOrNull() != size) return false
        val t = p[1].toIntOrNull() ?: return false
        val pl = p[2].toIntOrNull() ?: return false
        if (t !in 0..2) return false
        if (pl < 0) return false

        val cells = p[3]
        if (cells.length != size * size) return false
        val parsed = IntArray(size * size)
        var nb = 0
        var nw = 0
        for ((i, ch) in cells.withIndex()) {
            val v = when (ch) {
                '0' -> EMPTY
                '1' -> BLACK
                '2' -> WHITE
                else -> return false
            }
            parsed[i] = v
            if (v == BLACK) nb++
            if (v == WHITE) nw++
        }
        // 开局 4 子，之后每步至少翻 1 子，所以子数不该少于 4
        if (nb + nw < 4) return false
        if (nb < 1 || nw < 1) return false

        parsed.copyInto(board)
        turn = t
        plies = pl
        lastSkipped = 0
        return true
    }

}
