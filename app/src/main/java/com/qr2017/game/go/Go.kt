package com.qr2017.game.go

import kotlin.random.Random

/**
 * 迷你围棋（9 路 / 13 路）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * ## 为什么不是 19 路
 *
 * 19 路棋盘 361 个点，随便一个中盘局面就是几百手，
 * 手机端 AI 连「不送死」都做不到，玩家会觉得对手是随机数发生器。
 * 9 路盘只有 81 点，规则一样、对局 10 分钟内能下完，
 * 是围棋入门和休闲对局的经典尺寸。
 *
 * ## 规则（中国规则简化版）
 *
 * - **气**：一颗子或一整块相连同色子，四周的空点。
 *   气的数量为 0 时要被提掉。
 * - **禁着点**：落子后自己这块没气、又没提掉对方子 → 非法（自杀）。
 * - **打劫**：提掉对方一颗子后，如果对方立刻在原点提回来会重现上一局面，
 *   这一手禁止（简化版：只禁「刚刚被提的那一个点」，够用）。
 * - **终局**：双方连续 pass。按**数子法**计分：自己活子和自己围住的空点，
 *   白棋加贴目。
 *
 * ## AI
 *
 * 三档都是启发式，不是神经网络：
 * - 简单：随机合法点（剔除自杀和填自己的眼）。
 * - 普通：优先「能提对方子」「能救自己被打吃的块」「能紧对方气」，否则随机。
 * - 困难：对每个候选点做一层评估，取分最高 —— 会主动吃子和逃跑。
 *
 * **它下不过人**，这是实话：9 路也要几百个合法点，纯启发式看不到「势」。
 * 但会吃子、会逃、不会自杀，作为入门对手是合格的。
 */
class Go(
    val size: Int = 9,
    private val rng: Random = Random.Default
) {

    companion object {
        const val EMPTY = 0
        const val BLACK = 1
        const val WHITE = 2

        /** 白棋贴目（9 路 5.5，13 路 6.5）。九路盘先行优势大，贴得多一点。 */
        fun komi(size: Int) = if (size <= 9) 5.5 else 6.5

        fun other(who: Int) = if (who == BLACK) WHITE else BLACK

        /** 四邻（提子、气、围空的遍历基础）。 */
        val DIRS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

        /** 四角（假眼判定）。 */
        val DIAG = listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
    }

    val board = IntArray(size * size)

    var turn = BLACK
        private set

    /** 打劫禁着点，-1 表示没有。 */
    var koPoint = -1
        private set

    /** 双方提子数。 */
    var capturedByBlack = 0
        private set
    var capturedByWhite = 0
        private set

    /** 连续 pass 次数。 */
    var passes = 0
        private set

    /** 0 未结束 / BLACK / WHITE / -1 表示和棋（极少见）。 */
    var winner = 0
        private set

    /** 已下几手（不含 pass）。 */
    var moves = 0
        private set

    val isOver: Boolean get() = winner != 0

    fun at(r: Int, c: Int): Int =
        if (r in 0 until size && c in 0 until size) board[r * size + c] else -1

    fun isEmpty(r: Int, c: Int) = at(r, c) == EMPTY

    fun reset() {
        board.fill(EMPTY)
        turn = BLACK
        koPoint = -1
        capturedByBlack = 0
        capturedByWhite = 0
        passes = 0
        winner = 0
        moves = 0
    }

    // ---------- 气的计算 ----------

    /**
     * 求 (r,c) 所在整块的**气**（相邻空点集合，去重）。
     * 返回点数；同时把这块的所有同色点写进 out，供提子用。
     */
    private fun group(r: Int, c: Int, out: MutableList<Int>? = null): Int {
        val who = at(r, c)
        if (who == EMPTY || who == -1) return 0
        val seen = BooleanArray(size * size)
        val stack = ArrayDeque<Int>()
        val libs = HashSet<Int>()
        val start = r * size + c
        stack.addLast(start)
        seen[start] = true
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (out != null) out.add(i)
            val rr = i / size
            val cc = i % size
            for ((dr, dc) in DIRS) {
                val nr = rr + dr
                val nc = cc + dc
                if (nr !in 0 until size || nc !in 0 until size) continue
                val j = nr * size + nc
                when (board[j]) {
                    EMPTY -> libs.add(j)
                    who -> if (!seen[j]) { seen[j] = true; stack.addLast(j) }
                }
            }
        }
        return libs.size
    }

    /** 这块有几口气（不收集点）。 */
    fun liberties(r: Int, c: Int): Int = group(r, c, null)

    // ---------- 落子 ----------

    /** 这个点能不能落子（不做实际改动）。 */
    fun canPlay(r: Int, c: Int): Boolean = simulate(r, c) != null

    /**
     * 试下这一手，返回被提的对方子数；非法返回 null。
     *
     * 不改变棋盘：为了判定会临时写入，最后按 undo 还原。
     * **这是唯一一处「假下」，必须还原干净**，否则后续状态全错。
     */
    private fun simulate(r: Int, c: Int): Int? {
        if (r !in 0 until size || c !in 0 until size) return null
        val i = r * size + c
        if (board[i] != EMPTY) return null
        if (i == koPoint) return null

        val mine = turn
        board[i] = mine
        var captured = 0
        val removed = ArrayList<Int>()
        for ((dr, dc) in DIRS) {
            val nr = r + dr
            val nc = c + dc
            if (nr !in 0 until size || nc !in 0 until size) continue
            if (board[nr * size + nc] != other(mine)) continue
            if (liberties(nr, nc) == 0) {
                val stones = ArrayList<Int>()
                group(nr, nc, stones)
                for (s in stones) { board[s] = EMPTY; removed.add(s) }
                captured += stones.size
            }
        }
        // 自己这块没气了 = 自杀（提子之后仍无气才算）
        val ok = captured > 0 || liberties(r, c) > 0
        // 还原
        board[i] = EMPTY
        for (s in removed) board[s] = other(mine)
        return if (ok) captured else null
    }

    /**
     * 落子。非法返回 false。
     *
     * 处理顺序：提子 → 判自杀 → 设打劫点。
     */
    fun play(r: Int, c: Int): Boolean {
        if (isOver) return false
        if (r !in 0 until size || c !in 0 until size) return false
        val i = r * size + c
        if (board[i] != EMPTY) return false
        if (i == koPoint) return false

        val mine = turn
        board[i] = mine
        var captured = 0
        var capturedAt = -1
        for ((dr, dc) in DIRS) {
            val nr = r + dr
            val nc = c + dc
            if (nr !in 0 until size || nc !in 0 until size) continue
            if (board[nr * size + nc] != other(mine)) continue
            if (liberties(nr, nc) == 0) {
                val stones = ArrayList<Int>()
                group(nr, nc, stones)
                for (s in stones) { board[s] = EMPTY }
                captured += stones.size
                if (stones.size == 1) capturedAt = stones[0]
            }
        }
        // 自杀
        if (captured == 0 && liberties(r, c) == 0) {
            board[i] = EMPTY
            return false
        }

        if (mine == BLACK) capturedByBlack += captured else capturedByWhite += captured
        moves++
        passes = 0

        // 打劫：只提了一颗子，且自己这块也只有一颗 → 对方不能立刻在原点提回
        koPoint = if (captured == 1 && groupSizeAt(r, c) == 1) capturedAt else -1
        turn = other(turn)
        return true
    }

    private fun groupSizeAt(r: Int, c: Int): Int {
        val l = ArrayList<Int>()
        group(r, c, l)
        return l.size
    }

    /** 虚手。两次连续 pass 结束对局。 */
    fun pass(): Boolean {
        if (isOver) return false
        passes++
        koPoint = -1
        turn = other(turn)
        if (passes >= 2) finish()
        return true
    }

    /** 认输。 */
    fun resign(who: Int) {
        if (isOver) return
        winner = other(who)
    }

    // ---------- 计分 ----------

    /**
     * 数子法：黑 = 黑子数 + 黑围空，白 = 白子数 + 白围空 + 贴目。
     * 返回 Pair(黑分, 白分)，都是 Double（贴目是 .5）。
     */
    fun score(): Pair<Double, Double> {
        var b = 0
        var w = 0
        for (v in board) {
            if (v == BLACK) b++
            if (v == WHITE) w++
        }
        // 找所有空区，看被谁围住
        val seen = BooleanArray(size * size)
        for (i in 0 until size * size) {
            if (board[i] != EMPTY || seen[i]) continue
            val region = ArrayList<Int>()
            val border = HashSet<Int>()
            val stack = ArrayDeque<Int>()
            stack.addLast(i)
            seen[i] = true
            while (stack.isNotEmpty()) {
                val p = stack.removeLast()
                region.add(p)
                val rr = p / size
                val cc = p % size
                for ((dr, dc) in DIRS) {
                    val nr = rr + dr
                    val nc = cc + dc
                    if (nr !in 0 until size || nc !in 0 until size) continue
                    val j = nr * size + nc
                    when (board[j]) {
                        EMPTY -> if (!seen[j]) { seen[j] = true; stack.addLast(j) }
                        else -> border.add(board[j])
                    }
                }
            }
            // 只被一方围住才算那一方的地
            if (border.size == 1) {
                if (border.first() == BLACK) b += region.size else w += region.size
            }
        }
        return b.toDouble() to (w + komi(size))
    }

    private fun finish() {
        val (b, w) = score()
        winner = when {
            b > w -> BLACK
            w > b -> WHITE
            else -> -1
        }
    }

    // ---------- AI ----------

    /** 当前行动方所有合法落子点。 */
    fun legalPoints(who: Int = turn): List<Int> {
        val save = turn
        turn = who
        val out = ArrayList<Int>()
        for (i in 0 until size * size) {
            if (board[i] != EMPTY) continue
            val r = i / size
            val c = i % size
            if (simulate(r, c) != null) out.add(i)
        }
        turn = save
        return out
    }

    /** 这个空点是不是自己的眼（填了等于自毁，AI 不该填）。 */
    private fun isOwnEye(r: Int, c: Int, who: Int): Boolean {
        if (board[r * size + c] != EMPTY) return false
        // 四个邻点必须全是自己的子
        for ((dr, dc) in DIRS) {
            val nr = r + dr
            val nc = c + dc
            if (nr !in 0 until size || nc !in 0 until size) return false
            if (board[nr * size + nc] != who) return false
        }
        // 斜角上不能有对方的子（否则是假眼）
        for ((dr, dc) in DIAG) {
            val nr = r + dr
            val nc = c + dc
            if (nr in 0 until size && nc in 0 until size) {
                if (board[nr * size + nc] == other(who)) return false
            }
        }
        return true
    }

    /**
     * AI 落子。返回点下标，或 -1 表示 pass。
     *
     * @param level 0 简单 / 1 普通 / 2 困难
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        val cands = legalPoints(who).filter { i ->
            !isOwnEye(i / size, i % size, who)
        }.ifEmpty { legalPoints(who) }
        if (cands.isEmpty()) return -1

        if (level == 0) return cands[rng.nextInt(cands.size)]

        // 评估每个点
        var best = -1
        var bestScore = Int.MIN_VALUE
        for (i in cands) {
            val s = evaluatePoint(i / size, i % size, who, level)
            if (s > bestScore) { bestScore = s; best = i }
        }
        // 全都很差（都是自找死路）就 pass
        if (bestScore <= -1000) return -1
        return best
    }

    /**
     * 给一个点打分（不改盘面）。
     *
     * 评估思路很朴素：
     * - 能提子：每提一子 +40
     * - 自己这块气多：+气数
     * - 邻近对方气短的块：+（紧气收益）
     * - 靠近已有棋子（不太分散）小加分，避免乱下角
     */
    private fun evaluatePoint(r: Int, c: Int, who: Int, level: Int): Int {
        val i = r * size + c
        val save = board[i]
        val saveTurn = turn
        turn = who
        board[i] = who
        var s = 0
        val foe = other(who)

        // 提子
        var captured = 0
        for ((dr, dc) in DIRS) {
            val nr = r + dr
            val nc = c + dc
            if (nr !in 0 until size || nc !in 0 until size) continue
            if (board[nr * size + nc] == foe && liberties(nr, nc) == 0) {
                val l = ArrayList<Int>()
                group(nr, nc, l)
                captured += l.size
            }
        }
        s += captured * 40

        // 自己的气
        val myLib = liberties(r, c)
        if (myLib == 0 && captured == 0) {
            s -= 2000  // 自杀
        }
        s += minOf(myLib, 6)

        // 紧对方气（对方块只剩 1 气 = 打吃，价值高）
        for ((dr, dc) in DIRS) {
            val nr = r + dr
            val nc = c + dc
            if (nr !in 0 until size || nc !in 0 until size) continue
            if (board[nr * size + nc] == foe) {
                val lb = liberties(nr, nc)
                if (lb == 1) s += 25   // 打吃
                else if (lb == 2) s += 6
            }
        }
        // 救自己被打吃的块
        for ((dr, dc) in DIRS) {
            val nr = r + dr
            val nc = c + dc
            if (nr !in 0 until size || nc !in 0 until size) continue
            if (board[nr * size + nc] == who) {
                val lb = liberties(nr, nc)
                if (lb == 1) s += 20
            }
        }

        // 靠中心一点更好（9 路盘，3~6 线是主流），边缘少下
        val center = size / 2
        val dist = kotlin.math.abs(r - center) + kotlin.math.abs(c - center)
        s += (size - dist) / 2

        // 困难档：再看一层对手最好的应手（近似）
        if (level >= 2) {
            // 落这一手后，对方能提我多少子
            var worst = 0
            for ((dr, dc) in DIRS) {
                val nr = r + dr
                val nc = c + dc
                if (nr !in 0 until size || nc !in 0 until size) continue
                if (board[nr * size + nc] == who && liberties(nr, nc) == 1) worst += 15
            }
            s -= worst
        }

        board[i] = save
        turn = saveTurn
        return s
    }

    // ---------- 存档 ----------

    /** `turn|ko|cb|cw|passes|winner|moves|盘面` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(koPoint).append('|')
        sb.append(capturedByBlack).append('|').append(capturedByWhite).append('|')
        sb.append(passes).append('|').append(winner).append('|').append(moves).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 8) return false
        val t = p[0].toIntOrNull() ?: return false
        val ko = p[1].toIntOrNull() ?: return false
        val cb = p[2].toIntOrNull() ?: return false
        val cw = p[3].toIntOrNull() ?: return false
        val ps = p[4].toIntOrNull() ?: return false
        val w = p[5].toIntOrNull() ?: return false
        val mv = p[6].toIntOrNull() ?: return false
        if (t != BLACK && t != WHITE) return false
        if (ko < -1 || ko >= size * size) return false
        if (cb < 0 || cw < 0 || ps < 0 || mv < 0) return false
        if (w != 0 && w != BLACK && w != WHITE && w != -1) return false
        if (p[7].length != size * size) return false

        val parsed = IntArray(size * size)
        for ((i, ch) in p[7].withIndex()) {
            parsed[i] = when (ch) { '0' -> EMPTY; '1' -> BLACK; '2' -> WHITE; else -> return false }
        }
        parsed.copyInto(board)
        turn = t; koPoint = ko; capturedByBlack = cb; capturedByWhite = cw
        passes = ps; winner = w; moves = mv
        return true
    }
}
