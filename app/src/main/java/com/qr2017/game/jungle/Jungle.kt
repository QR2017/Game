package com.qr2017.game.jungle

import kotlin.random.Random

/**
 * 斗兽棋（兽棋 / 动物棋）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 7 列 × 9 行。棋子用 `rank * side` 表示：正数红方、负数蓝方，
 * 绝对值就是战力（1 鼠 … 8 象）。0 是空格。
 *
 * ## 为什么用"带符号的数字"而不是对象
 *
 * 每个格子一个 Int，整个棋盘就是 63 个 Int 的数组。
 * AI 搜索要复制棋盘几十万次，用对象数组会产生海量小对象，GC 直接卡住。
 * 带符号的 Int 还有个好处：换边只要取负，不用查表。
 *
 * ## 规则要点（这几条最容易写错）
 *
 * 1. **鼠吃象，象不能吃鼠** —— 鼠是唯一能下水的，也是唯一能杀象的（钻象鼻子）。
 * 2. **水中不能互吃**：陆上棋子不能吃水里的鼠，水里的鼠也不能吃陆上的棋子。
 * 3. **陷阱会让棋子战力归零**：走进**对方**的陷阱，任何对方棋子都能吃它；
 *    站在自己陷阱里不受影响。
 * 4. **虎狮跳河**：横竖跳，中间整段必须是水（不能有棋子），落点必须能落。
 * 5. **进对方兽穴即胜**，不能进自己的穴。
 */
class Jungle(private val rng: Random = Random.Default) {

    companion object {
        const val COLS = 7
        const val ROWS = 9

        const val EMPTY = 0

        /** 红方（下方）。蓝方就是它的相反数。 */
        const val RED = 1
        const val BLUE = -1

        // 战力
        const val RAT = 1
        const val CAT = 2
        const val DOG = 3
        const val WOLF = 4
        const val LEOPARD = 5
        const val TIGER = 6
        const val LION = 7
        const val ELEPHANT = 8

        /** 一次 AI 思考最多展开多少节点，整次思考共享。 */
        private const val NODE_BUDGET = 12_000

        private val NAMES = arrayOf(
            "", "鼠", "猫", "狗", "狼", "豹", "虎", "狮", "象"
        )

        /** 兽穴：红在下、蓝在上。进了对方的穴就赢。 */
        val DEN_RED = 8 * COLS + 3
        val DEN_BLUE = 0 * COLS + 3

        /** 陷阱。红方陷阱护红、弱蓝；蓝方陷阱反之。 */
        private val TRAP_RED = setOf(8 * COLS + 2, 8 * COLS + 4, 7 * COLS + 3)
        private val TRAP_BLUE = setOf(0 * COLS + 2, 0 * COLS + 4, 1 * COLS + 3)

        /**
         * 水域。标准斗兽棋是中间两片 2×3 的河：
         * 行 3~5，列 1~2 和 4~5。只有鼠能进。
         */
        private fun isWater(r: Int, c: Int): Boolean =
            r in 3..5 && (c == 1 || c == 2 || c == 4 || c == 5)

        /** 战力 → 汉字。**不要叫 nameOf** —— 会和下面同签名的成员函数撞车，
         *  类成员优先于 companion，结果是自己递归自己，渲染时栈溢出。 */
        private fun rankName(rank: Int) = NAMES[rank.coerceIn(0, 8)]
    }

    /** 按行展开，`board[r * COLS + c]`。r = 0 是最上面（蓝方大本营）。 */
    val board = IntArray(COLS * ROWS)

    var turn = RED
        private set

    /** 0 表示还没结束，否则是赢的一方（RED / BLUE）。 */
    var winner = 0
        private set

    var plies = 0
        private set

    private var redMoves = 0
    private var blueMoves = 0
    val movesOfRed: Int get() = redMoves
    val movesOfBlue: Int get() = blueMoves

    val isOver: Boolean get() = winner != 0

    init {
        reset()
    }

    fun reset() {
        board.fill(EMPTY)
        // 蓝方（上）
        put(0, 0, LION, BLUE)
        put(0, 6, TIGER, BLUE)
        put(1, 1, DOG, BLUE)
        put(1, 5, CAT, BLUE)
        put(2, 0, RAT, BLUE)
        put(2, 2, LEOPARD, BLUE)
        put(2, 4, WOLF, BLUE)
        put(2, 6, ELEPHANT, BLUE)
        // 红方（下），镜像
        put(8, 0, TIGER, RED)
        put(8, 6, LION, RED)
        put(7, 1, CAT, RED)
        put(7, 5, DOG, RED)
        put(6, 0, ELEPHANT, RED)
        put(6, 2, WOLF, RED)
        put(6, 4, LEOPARD, RED)
        put(6, 6, RAT, RED)

        turn = RED
        winner = 0
        plies = 0
        redMoves = 0
        blueMoves = 0
    }

    private fun put(r: Int, c: Int, rank: Int, side: Int) {
        board[r * COLS + c] = rank * side
    }

    fun at(r: Int, c: Int): Int =
        if (r in 0 until ROWS && c in 0 until COLS) board[r * COLS + c] else 0

    fun at(idx: Int): Int = board[idx]

    fun rankOf(v: Int): Int = if (v < 0) -v else v
    fun sideOf(v: Int): Int = if (v > 0) RED else if (v < 0) BLUE else 0
    fun nameOf(v: Int): String = if (v == 0) "" else rankName(rankOf(v))

    fun isWaterIdx(idx: Int): Boolean = isWater(idx / COLS, idx % COLS)

    /** 这个位置的棋子当前**实际战力**（站在对方陷阱里算 0）。 */
    fun effectiveRank(idx: Int): Int {
        val v = board[idx]
        if (v == 0) return 0
        val side = sideOf(v)
        val traps = if (side == RED) TRAP_BLUE else TRAP_RED
        // 站在对方的陷阱里 → 战力归零，任人宰割
        return if (idx in traps) 0 else rankOf(v)
    }

    fun isTrapIdx(idx: Int): Boolean = idx in TRAP_RED || idx in TRAP_BLUE

    fun isDenOf(idx: Int): Int =
        when (idx) {
            DEN_RED -> RED
            DEN_BLUE -> BLUE
            else -> 0
        }

    /** 所有合法着法，编码成 `from * 63 + to`。 */
    fun legalMoves(): IntArray {
        if (isOver) return IntArray(0)
        val out = ArrayList<Int>(64)
        for (i in board.indices) {
            val v = board[i]
            if (v == 0 || sideOf(v) != turn) continue
            val r = i / COLS
            val c = i % COLS
            for (dir in 0 until 4) {
                val nr = r + DR[dir]
                val nc = c + DC[dir]
                if (nr !in 0 until ROWS || nc !in 0 until COLS) continue
                val t = nr * COLS + nc
                if (canMoveTo(i, t)) out.add(i * 63 + t)
            }
            // 虎狮跳河
            val rank = rankOf(v)
            if (rank == TIGER || rank == LION) {
                for (dir in 0 until 4) {
                    val t = jumpTarget(i, dir)
                    if (t >= 0) out.add(i * 63 + t)
                }
            }
        }
        return out.toIntArray()
    }

    private val DR = intArrayOf(-1, 1, 0, 0)
    private val DC = intArrayOf(0, 0, -1, 1)

    /**
     * 虎/狮沿某个方向跳河。只有**整段是水**才成立。
     *
     * 返回落点下标，不能跳返回 -1。
     */
    private fun jumpTarget(from: Int, dir: Int): Int {
        var r = from / COLS + DR[dir]
        var c = from % COLS + DC[dir]
        var sawWater = false
        // 河里有鼠就不能跳 —— 鼠在水里是"活的障碍"，虎狮不敢过。
        // 这条规则漏掉的症状是：玩家把鼠放河里堵路，AI 直接从它头上跳过去。
        var blockedByRat = false
        while (r in 0 until ROWS && c in 0 until COLS) {
            if (!isWater(r, c)) {
                // 出了水面，这就是落点
                if (!sawWater) return -1     // 一步就出水 = 普通移动，这里不管
                if (blockedByRat) return -1
                val t = r * COLS + c
                return if (canLandOn(from, t)) t else -1
            }
            sawWater = true
            if (rankOf(board[r * COLS + c]) == RAT) blockedByRat = true
            r += DR[dir]
            c += DC[dir]
        }
        return -1
    }

    /** 相邻一步能不能走（不考虑跳河）。 */
    private fun canMoveTo(from: Int, to: Int): Boolean {
        val v = board[from]
        if (v == 0) return false
        val side = sideOf(v)
        val rank = rankOf(v)

        // 进自己的穴是禁手
        if (isDenOf(to) == side) return false

        // 只有鼠能下水；水里的鼠只能回陆地或继续在水里
        if (isWaterIdx(to) && rank != RAT) return false

        return canLandOn(from, to)
    }

    /** 落点是否可落（空 or 可吃）。 */
    private fun canLandOn(from: Int, to: Int): Boolean {
        val v = board[from]
        if (v == 0) return false
        val side = sideOf(v)
        if (isDenOf(to) == side) return false
        if (isWaterIdx(to) && rankOf(v) != RAT) return false

        val target = board[to]
        if (target == 0) return true
        if (sideOf(target) == side) return false

        return canCapture(from, to)
    }

    /**
     * 能不能吃。**这几条是斗兽棋的全部特殊性所在**。
     */
    private fun canCapture(from: Int, to: Int): Boolean {
        val a = board[from]
        val d = board[to]
        val aRank = rankOf(a)
        val dRank = rankOf(d)
        val aWater = isWaterIdx(from)
        val dWater = isWaterIdx(to)

        // 水陆不相犯：一边在水里、一边在岸上，谁也吃不了谁
        if (aWater != dWater) return false

        // 站在对方陷阱里 → 战力 0，谁都能吃
        if (effectiveRank(to) == 0) return true

        // 鼠吃象
        if (aRank == RAT && dRank == ELEPHANT) return true
        // 象不能吃鼠
        if (aRank == ELEPHANT && dRank == RAT) return false

        return aRank >= dRank
    }

    /** 走一步。不合法返回 false。 */
    fun move(from: Int, to: Int): Boolean {
        if (isOver) return false
        if (from !in board.indices || to !in board.indices) return false
        val moves = legalMoves()
        if (moves.none { it == from * 63 + to }) return false

        val v = board[from]
        val side = sideOf(v)
        board[from] = EMPTY
        board[to] = v
        plies++
        if (side == RED) redMoves++ else blueMoves++

        // 进对方兽穴 = 直接赢
        if (isDenOf(to) == -side) {
            winner = side
            return true
        }

        // 对方没子可动也算赢（困毙）
        turn = -side
        if (legalMoves().isEmpty()) {
            winner = side
            turn = -side
            return true
        }
        return true
    }

    /** 红蓝各剩多少战力（用来判断局面）。 */
    fun material(side: Int): Int {
        var s = 0
        for (v in board) {
            if (v != 0 && sideOf(v) == side) s += rankOf(v)
        }
        return s
    }

    fun pieceCount(side: Int): Int {
        var n = 0
        for (v in board) if (v != 0 && sideOf(v) == side) n++
        return n
    }

    // ---------- AI ----------

    /**
     * @param level 0 简单 / 1 普通 / 2 困难
     * @return 着法编码 `from * 63 + to`；没得走返回 -1
     */
    fun aiMove(level: Int, side: Int = turn): Int {
        if (isOver) return -1
        val moves = legalMoves()
        if (moves.isEmpty()) return -1

        // 能做的一步赢就做（三档共同）
        for (m in moves) {
            val to = m % 63
            if (isDenOf(to) == -side) return m
        }

        return when (level) {
            0 -> moves[rng.nextInt(moves.size)]
            1 -> pickSearch(moves, side, depth = 2)
            else -> pickSearch(moves, side, depth = 4)
        }
    }

    private fun pickSearch(moves: IntArray, side: Int, depth: Int): Int {
        budget = NODE_BUDGET
        val ordered = moves.sortedByDescending { moveScore(it, side) }
        var best = ordered[0]
        var bestScore = Int.MIN_VALUE
        var alpha = Int.MIN_VALUE + 1
        for (m in ordered) {
            val cap = doMove(m)
            val s = if (winner == side) 1_000_000
            else if (winner != 0) -1_000_000
            else search(depth - 1, alpha, Int.MAX_VALUE, -side, side)
            undoMove(m, cap)

            if (s > bestScore) {
                bestScore = s
                best = m
            }
            if (s > alpha) alpha = s
        }
        return best
    }

    /**
     * 搜索时落子。**不复制整个棋盘** —— 只记下被吃的那颗，走完再放回去。
     *
     * 早期版本每个节点都 `board.copyOf()`，深度 4 要复制十几万次 63 元素数组，
     * 手机上直接卡成幻灯片。增删式撤销是搜索的标准做法。
     *
     * @return 被吃掉的棋子（0 表示空位）
     */
    private fun doMove(m: Int): Int {
        val from = m / 63
        val to = m % 63
        val v = board[from]
        val side = sideOf(v)
        val cap = board[to]
        board[from] = EMPTY
        board[to] = v
        plies++
        if (isDenOf(to) == -side) {
            winner = side
            turn = -side
            return cap
        }
        turn = -side
        if (legalMoves().isEmpty()) winner = side
        return cap
    }

    /** [doMove] 的逆操作。`winner` 一律回到 0 —— 有赢家的局面根本不会进搜索。 */
    private fun undoMove(m: Int, cap: Int) {
        val from = m / 63
        val to = m % 63
        val v = board[to]
        board[to] = cap
        board[from] = v
        plies--
        winner = 0
        turn = sideOf(v)
    }

    private var budget = 0

    private fun search(depth: Int, alpha0: Int, beta0: Int, side: Int, me: Int): Int {
        if (budget <= 0) return evaluate(me)
        budget--
        if (depth <= 0) return evaluate(me)
        val moves = legalMoves()
        if (moves.isEmpty()) return if (side == me) -900_000 else 900_000

        val ordered = moves.sortedByDescending { moveScore(it, side) }
        var alpha = alpha0
        var beta = beta0

        if (side == me) {
            var value = Int.MIN_VALUE + 1
            for (m in ordered) {
                val cap = doMove(m)
                val child = if (winner == side) 900_000
                else if (winner != 0) -900_000
                else search(depth - 1, alpha, beta, -side, me)
                undoMove(m, cap)
                if (child > value) value = child
                if (value > alpha) alpha = value
                if (alpha >= beta) break
            }
            return value
        } else {
            var value = Int.MAX_VALUE
            for (m in ordered) {
                val cap = doMove(m)
                val child = if (winner == side) 900_000
                else if (winner != 0) -900_000
                else search(depth - 1, alpha, beta, -side, me)
                undoMove(m, cap)
                if (child < value) value = child
                if (value < beta) beta = value
                if (alpha >= beta) break
            }
            return value
        }
    }

    /** 着法的"看着不错"程度，用来排序，让 α-β 剪得更早。 */
    private fun moveScore(m: Int, side: Int): Int {
        var s = 0
        val to = m % 63
        val cap = board[to]
        if (cap != 0 && sideOf(cap) != side) {
            s += 100 + rankOf(cap) * 10 + effectiveRank(to).let { if (it == 0) 500 else 0 }
        }
        if (isDenOf(to) == -side) s += 100_000
        // 靠近对方兽穴加分
        val den = if (side == RED) DEN_BLUE else DEN_RED
        val dr = (to / COLS) - (den / COLS)
        val dc = (to % COLS) - (den % COLS)
        s += 20 - (Math.abs(dr) + Math.abs(dc)) * 2
        return s
    }

    private fun evaluate(me: Int): Int {
        var s = 0
        for (i in board.indices) {
            val v = board[i]
            if (v == 0) continue
            val side = sideOf(v)
            val rank = rankOf(v)
            val w = rank * rank          // 大象比小猫值钱得多，用平方拉开差距
            s += if (side == me) w else -w
        }
        // 逼近对方兽穴
        val den = if (me == RED) DEN_BLUE else DEN_RED
        for (i in board.indices) {
            val v = board[i]
            if (v == 0 || sideOf(v) != me) continue
            val d = Math.abs(i / COLS - den / COLS) + Math.abs(i % COLS - den % COLS)
            s += (16 - d) * 2
        }
        return s
    }

    // ---------- 存档 ----------

    /** `turn|winner|plies|red|blue|63 位数字（0 空 / 正红 / 负蓝用 a~h 表示）` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(winner).append('|')
        sb.append(plies).append('|').append(redMoves).append('|').append(blueMoves).append('|')
        for (v in board) {
            when {
                v == 0 -> sb.append('0')
                v > 0 -> sb.append(('a' + v - 1))
                else -> sb.append(('A' + (-v) - 1))
            }
        }
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 6) return false
        val t = p[0].toIntOrNull() ?: return false
        val w = p[1].toIntOrNull() ?: return false
        val pl = p[2].toIntOrNull() ?: return false
        val rm = p[3].toIntOrNull() ?: return false
        val bm = p[4].toIntOrNull() ?: return false
        if (t != RED && t != BLUE) return false
        if (w != 0 && w != RED && w != BLUE) return false
        if (pl < 0 || rm < 0 || bm < 0) return false

        val cells = p[5]
        if (cells.length != COLS * ROWS) return false
        val parsed = IntArray(COLS * ROWS)
        var nr = 0
        var nb = 0
        for ((i, ch) in cells.withIndex()) {
            val v = when {
                ch == '0' -> EMPTY
                ch in 'a'..'h' -> ch - 'a' + 1
                ch in 'A'..'H' -> -(ch - 'A' + 1)
                else -> return false
            }
            parsed[i] = v
            if (v > 0) nr++ else if (v < 0) nb++
        }
        // 双方开局各 8 颗，少掉的是被吃的。
        // 注意 redMoves / blueMoves 是**走了多少步**，不是剩几颗 ——
        // 一局下到一半步数早超过 8 了，拿它跟子数比会永远读档失败。
        //
        // **不能要求「红子数 >= 蓝子数」**：红先手只保证红多走了几步，
        // 挡不住蓝方连续吃掉红子。红剩 5 颗、蓝剩 8 颗是完全正常的残局，
        // 加上那条约束会让正常存档读不回来。
        if (nr !in 1..8 || nb !in 1..8) return false

        parsed.copyInto(board)
        turn = t
        winner = w
        plies = pl
        redMoves = rm
        blueMoves = bm
        return true
    }
}
