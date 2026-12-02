package com.qr2017.game.connect4

import kotlin.random.Random

/**
 * 四子棋（Connect Four）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 7 列 × 6 行，棋子从上方落下、**堆到该列最底下**，横竖斜任意方向连成 4 个即胜。
 * 玩家执红先手，AI 执黄。
 *
 * ## 为什么用 heights 而不是逐格找空位
 *
 * [heights] 记每列已经堆了几颗，落子位置就是 `rows - 1 - heights[c]`，
 * 撤销就是 `heights[c]--` 再把那格清空。
 * AI 搜索要展开几万个节点，每次从头扫一列找空位会明显变慢。
 *
 * ## AI 三档
 *
 * - **简单**：只在一层里挑"眼下最赚"的，带随机，会漏掉三步后的陷阱。
 * - **普通**：α-β 深度 3，能看出"我这一步会不会让对方连四"。
 * - **困难**：α-β 深度 5 + 节点预算，会主动做双头威胁。
 *
 * 三档都先做「能赢就赢、对手要赢就堵」，否则简单档会赢得太假。
 */
class Connect4(
    val cols: Int = 7,
    val rows: Int = 6,
    private val rng: Random = Random.Default
) {

    companion object {
        const val EMPTY = 0
        const val RED = 1
        const val YELLOW = 2

        /** 连几个算赢。 */
        const val WIN = 4

        /** 一次 AI 思考最多展开多少节点，整次思考共享。 */
        private const val NODE_BUDGET = 20_000

        private val DIRS = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
    }

    init {
        require(cols in 4..12) { "列数 $cols 不在 4~12 之间" }
        require(rows in 4..12) { "行数 $rows 不在 4~12 之间" }
    }

    /** 按行展开，`board[r * cols + c]`，r = 0 是最上面一行。 */
    val board = IntArray(cols * rows)

    /** 每列堆了几颗（从底部往上数）。 */
    private val heights = IntArray(cols)

    var turn = RED
        private set

    var winner = 0
        private set

    var draw = false
        private set

    var plies = 0
        private set

    private var redMoves = 0
    private var yellowMoves = 0
    val movesOfRed: Int get() = redMoves

    val isOver: Boolean get() = winner != 0 || draw

    fun at(r: Int, c: Int): Int =
        if (r in 0 until rows && c in 0 until cols) board[r * cols + c] else -1

    fun columnFull(c: Int): Boolean = c !in 0 until cols || heights[c] >= rows

    fun reset() {
        board.fill(EMPTY)
        heights.fill(0)
        turn = RED
        winner = 0
        draw = false
        plies = 0
        redMoves = 0
        yellowMoves = 0
    }

    /** 这一列落子会落在第几行；列满返回 -1。 */
    fun landingRow(c: Int): Int =
        if (columnFull(c)) -1 else rows - 1 - heights[c]

    /** 落子。列满/越界/已结束都返回 false。 */
    fun place(c: Int): Boolean {
        if (isOver) return false
        val r = landingRow(c)
        if (r < 0) return false

        val who = turn
        board[r * cols + c] = who
        heights[c]++
        plies++
        if (who == RED) redMoves++ else yellowMoves++

        if (countRun(r, c, who) >= WIN) {
            winner = who
            return true
        }
        if (plies >= cols * rows) draw = true
        turn = if (who == RED) YELLOW else RED
        return true
    }

    /** 撤销某列最上面那颗（只给搜索用，不改 turn/winner）。 */
    private fun pop(c: Int) {
        if (heights[c] <= 0) return
        heights[c]--
        board[(rows - 1 - heights[c]) * cols + c] = EMPTY
    }

    private fun push(c: Int, who: Int) {
        val r = rows - 1 - heights[c]
        board[r * cols + c] = who
        heights[c]++
    }

    /** 包含 (r,c) 这一格的最大连子数（四个方向取最大）。 */
    fun countRun(r: Int, c: Int, who: Int): Int {
        if (at(r, c) != who) return 0
        var best = 1
        for ((dr, dc) in DIRS) {
            var n = 1
            var rr = r + dr
            var cc = c + dc
            while (at(rr, cc) == who) {
                n++
                rr += dr
                cc += dc
            }
            rr = r - dr
            cc = c - dc
            while (at(rr, cc) == who) {
                n++
                rr -= dr
                cc -= dc
            }
            if (n > best) best = n
        }
        return best
    }

    fun legalColumns(): List<Int> = (0 until cols).filter { heights[it] < rows }

    // ---------- AI ----------

    /**
     * @param level 0 简单 / 1 普通 / 2 困难
     * @param who   谁在下
     * @return 列号；无处可下返回 -1
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        val colsFree = legalColumns()
        if (colsFree.isEmpty()) return -1

        // 三档共同的第一原则：能赢就赢，对手下一步要赢就堵
        winningMove(colsFree, who)?.let { return it }
        winningMove(colsFree, other(who))?.let { return it }

        return when (level) {
            0 -> pickEasy(colsFree, who)
            1 -> pickSearch(colsFree, who, depth = 3)
            else -> pickSearch(colsFree, who, depth = 5)
        }
    }

    private fun other(who: Int) = if (who == RED) YELLOW else RED

    /** 有没有一列放了就能立刻连四。 */
    private fun winningMove(cands: List<Int>, who: Int): Int? {
        for (c in cands) {
            val r = landingRow(c)
            if (r < 0) continue
            push(c, who)
            val win = countRun(r, c, who) >= WIN
            pop(c)
            if (win) return c
        }
        return null
    }

    /**
     * 简单档：只看自己这一手能连几个，带随机。
     *
     * 不看对手 —— 所以会漏掉"我下这里，对方下一手连四"的情况。
     * 玩家做个双威胁就能赢，这正是简单档该有的样子。
     */
    private fun pickEasy(cands: List<Int>, who: Int): Int {
        var bestScore = Int.MIN_VALUE
        val best = ArrayList<Int>()
        for (c in cands) {
            val r = landingRow(c)
            push(c, who)
            val s = countRun(r, c, who)
            pop(c)
            if (s > bestScore) {
                bestScore = s
                best.clear()
                best.add(c)
            } else if (s == bestScore) {
                best.add(c)
            }
        }
        // 同分随机，免得每局开局都走同一列，一眼看穿是程序
        return best[rng.nextInt(best.size)]
    }

    private fun pickSearch(cands: List<Int>, who: Int, depth: Int): Int {
        // 中间的列更值钱，先搜能更快剪枝
        val ordered = cands.sortedByDescending { absCenterScore(it) }
        budget = NODE_BUDGET
        var best = ordered.first()
        var bestScore = Int.MIN_VALUE
        var alpha = Int.MIN_VALUE + 1

        for (c in ordered) {
            push(c, who)
            val full = heights.all { it >= rows }
            val s = if (full) 0 else search(depth - 1, alpha, Int.MAX_VALUE, other(who), who)
            pop(c)
            if (s > bestScore) {
                bestScore = s
                best = c
            }
            if (s > alpha) alpha = s
        }
        return best
    }

    private fun absCenterScore(c: Int) = -(Math.abs(c - (cols - 1) / 2.0)).toInt()

    private var budget = 0

    /**
     * α-β 搜索。返回站在 [me] 角度的分数。
     *
     * 每层都先判"对方刚才那手是不是已经连四了" —— 不在落子后立刻判，
     * 而是靠 [evaluate] 里的四连权重，会让搜索慢一整层。
     */
    private fun search(depth: Int, alpha0: Int, beta0: Int, turn: Int, me: Int): Int {
        if (budget <= 0) return evaluate(me)
        budget--

        val free = legalColumns()
        if (free.isEmpty()) return 0
        if (depth <= 0) return evaluate(me)

        // 该谁走就轮谁；这里用 turn 而不是 this.turn，
        // 因为搜索过程中 this.turn 一直没动（push/pop 不碰它）
        val ordered = free.sortedByDescending { absCenterScore(it) }

        var alpha = alpha0
        var beta = beta0

        if (turn == me) {
            var value = Int.MIN_VALUE + 1
            for (c in ordered) {
                val r = rows - 1 - heights[c]
                push(c, turn)
                val win = countRun(r, c, turn) >= WIN
                val child = if (win) 1_000_000 else search(depth - 1, alpha, beta, other(turn), me)
                pop(c)
                if (child > value) value = child
                if (value > alpha) alpha = value
                if (alpha >= beta) break
            }
            return value
        } else {
            var value = Int.MAX_VALUE
            for (c in ordered) {
                val r = rows - 1 - heights[c]
                push(c, turn)
                val win = countRun(r, c, turn) >= WIN
                val child = if (win) -1_000_000 else search(depth - 1, alpha, beta, other(turn), me)
                pop(c)
                if (child < value) value = child
                if (value < beta) beta = value
                if (alpha >= beta) break
            }
            return value
        }
    }

    /**
     * 局面估值：扫描所有 4 连窗口打分。
     *
     * 「自己三颗 + 一个空」比「自己两颗 + 两个空」危险得多，
     * 所以分数按 3 次方递减。窗口里同时有黑白两色就是废窗口，直接跳过。
     */
    private fun evaluate(me: Int): Int {
        var s = 0
        val foe = other(me)

        // 横
        for (r in 0 until rows) {
            for (c in 0..cols - 4) {
                s += windowScore(
                    at(r, c), at(r, c + 1), at(r, c + 2), at(r, c + 3), me, foe
                )
            }
        }
        // 竖
        for (c in 0 until cols) {
            for (r in 0..rows - 4) {
                s += windowScore(
                    at(r, c), at(r + 1, c), at(r + 2, c), at(r + 3, c), me, foe
                )
            }
        }
        // 撇
        for (r in 0..rows - 4) {
            for (c in 0..cols - 4) {
                s += windowScore(
                    at(r, c), at(r + 1, c + 1), at(r + 2, c + 2), at(r + 3, c + 3), me, foe
                )
            }
        }
        // 捺
        for (r in 0..rows - 4) {
            for (c in 3 until cols) {
                s += windowScore(
                    at(r, c), at(r + 1, c - 1), at(r + 2, c - 2), at(r + 3, c - 3), me, foe
                )
            }
        }

        // 中间列的价值：站在中间能往两边发展，这是四子棋公认的常识
        for (r in 0 until rows) {
            val mid = cols / 2
            when (at(r, mid)) {
                me -> s += 3
                foe -> s -= 3
            }
        }
        return s
    }

    private fun windowScore(a: Int, b: Int, c: Int, d: Int, me: Int, foe: Int): Int {
        var mine = 0
        var theirs = 0
        for (v in intArrayOf(a, b, c, d)) {
            when (v) {
                me -> mine++
                foe -> theirs++
            }
        }
        // 混色窗口谁也连不成，没有价值
        if (mine > 0 && theirs > 0) return 0
        return when {
            mine == 4 -> 100_000
            mine == 3 -> 100
            mine == 2 -> 10
            mine == 1 -> 1
            theirs == 4 -> -100_000
            theirs == 3 -> -120   // 略高于自己活三：宁可先堵
            theirs == 2 -> -10
            theirs == 1 -> -1
            else -> 0
        }
    }

    // ---------- 存档 ----------

    /** `cols|rows|turn|winner|draw|plies|red|yellow|格子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(cols).append('|').append(rows).append('|')
        sb.append(turn).append('|').append(winner).append('|')
        sb.append(if (draw) 1 else 0).append('|').append(plies).append('|')
        sb.append(redMoves).append('|').append(yellowMoves).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 9) return false
        if (p[0].toIntOrNull() != cols) return false
        if (p[1].toIntOrNull() != rows) return false
        val t = p[2].toIntOrNull() ?: return false
        val w = p[3].toIntOrNull() ?: return false
        val d = p[4] == "1"
        val pl = p[5].toIntOrNull() ?: return false
        val rm = p[6].toIntOrNull() ?: return false
        val ym = p[7].toIntOrNull() ?: return false
        if (t != RED && t != YELLOW) return false
        if (w != 0 && w != RED && w != YELLOW) return false
        if (pl < 0 || rm < 0 || ym < 0) return false

        val cells = p[8]
        if (cells.length != cols * rows) return false
        val parsed = IntArray(cols * rows)
        val hs = IntArray(cols)
        var nr = 0
        var ny = 0
        for ((i, ch) in cells.withIndex()) {
            val v = when (ch) {
                '0' -> EMPTY
                '1' -> RED
                '2' -> YELLOW
                else -> return false
            }
            parsed[i] = v
            if (v == RED) nr++
            if (v == YELLOW) ny++
            if (v != EMPTY) hs[i % cols]++
        }
        if (nr != rm || ny != ym) return false
        // 红先手，红不能比黄少；差也不能超过 1
        if (nr < ny || nr - ny > 1) return false
        // 每列必须是「从底部连续堆上来」—— 中间有空洞就是坏档（棋子不可能悬空）。
        // 必须从底往上走：board 里 r=0 是最上面一行，从上往下扫会把每一列的正常堆叠
        // 都当成空洞（先见空、后见子）。这个方向写反过一次，症状是读档永远失败。
        for (c in 0 until cols) {
            var seenEmpty = false
            for (r in rows - 1 downTo 0) {
                val v = parsed[r * cols + c]
                if (v == EMPTY) seenEmpty = true
                else if (seenEmpty) return false
            }
        }

        parsed.copyInto(board)
        hs.copyInto(heights)
        turn = t
        winner = w
        draw = d
        plies = pl
        redMoves = rm
        yellowMoves = ym
        return true
    }
}
