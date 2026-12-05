package com.qr2017.game.connect6

import kotlin.math.abs
import kotlin.random.Random

/**
 * 六子棋（Connect6）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * ## 和五子棋差在哪
 *
 * 棋盘一样是交叉点，但**每回合落两子**：
 * 黑先落**一颗**，之后双方每回合落**两颗**，先连成**六子**者胜。
 *
 * 这条「一子换两子」的规则是整个游戏的关键：五子棋先手优势大到必须设禁手，
 * 而六子棋用「黑只下一子、其余各下两子」把先手优势压回到几乎持平，
 * 所以它不需要禁手，规则干净得多（这也是它被提出来的初衷）。
 *
 * ## 为什么 [stonesLeft] 是状态而不是常量
 *
 * 一回合可能落 1 颗（仅黑棋第一手）或 2 颗。把它做成字段，
 * 界面/联机层就不用各自记「这是第几手、该落几颗」——
 * 那种在两边各算一遍的逻辑，早晚有一边算错。
 *
 * ## token（联机用）
 *
 * `r,c`。因为是「一回合两子」，**轮次绝不能数着法奇偶** ——
 * 要问 [turn] 和 [stonesLeft]，见 [isMyTurnSeat]。
 */
class Connect6(
    val size: Int = 19,
    private val rng: Random = Random.Default
) {

    companion object {
        const val EMPTY = 0
        const val BLACK = 1
        const val WHITE = 2

        /** 连成几个算赢。 */
        const val WIN = 6

        /** 黑棋第一手只落一颗。 */
        const val FIRST_STONES = 1

        /** 之后每回合落两颗。 */
        const val NORMAL_STONES = 2

        private val DIRS = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)
        private val HALF_DIRS = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)

        /** 一次 AI 思考的节点预算。1 核机器上别调大。 */
        private const val NODE_BUDGET = 2_000
    }

    val board = IntArray(size * size)

    /** 轮到谁。 */
    var turn = BLACK
        private set

    /** 本回合还要落几颗。1 或 2。 */
    var stonesLeft = FIRST_STONES
        private set

    var winner = 0
        private set

    var draw = false
        private set

    val isOver: Boolean get() = winner != 0 || draw

    private var blackStones = 0
    private var whiteStones = 0

    /** 已落子总数。 */
    val placed: Int get() = blackStones + whiteStones

    fun at(r: Int, c: Int): Int =
        if (r in 0 until size && c in 0 until size) board[r * size + c] else -1

    fun isEmpty(r: Int, c: Int): Boolean = at(r, c) == EMPTY

    fun other(who: Int) = if (who == BLACK) WHITE else BLACK

    fun reset() {
        board.fill(EMPTY)
        turn = BLACK
        stonesLeft = FIRST_STONES
        winner = 0
        draw = false
        blackStones = 0
        whiteStones = 0
    }

    /**
     * 落子。越界/占位/已结束都拒绝。
     *
     * 落满本回合配额才换手 —— 换手时把配额重置为 [NORMAL_STONES]。
     */
    fun place(r: Int, c: Int): Boolean {
        if (isOver) return false
        if (r !in 0 until size || c !in 0 until size) return false
        val i = r * size + c
        if (board[i] != EMPTY) return false

        board[i] = turn
        if (turn == BLACK) blackStones++ else whiteStones++

        if (countRun(r, c, turn) >= WIN) {
            winner = turn
            stonesLeft = 0
            return true
        }
        if (blackStones + whiteStones >= size * size) {
            draw = true
            stonesLeft = 0
            return true
        }

        stonesLeft--
        if (stonesLeft <= 0) {
            turn = other(turn)
            stonesLeft = NORMAL_STONES
        }
        return true
    }

    /**
     * 按座位问「轮到这一方了吗」。
     *
     * **必须看 turn，不能数着法数**：本游戏每回合 2 子，奇偶判断会把
     * 合法的第二颗判成「还没轮到你」。
     */
    fun isMyTurnSeat(seat: Int): Boolean =
        !isOver && turn == (if (seat == 0) BLACK else WHITE)

    /** 从 (r,c) 出发，包含这一格的最大连子数。 */
    fun countRun(r: Int, c: Int, who: Int): Int {
        if (at(r, c) != who) return 0
        var best = 1
        for ((dr, dc) in DIRS) {
            var n = 1
            var rr = r + dr
            var cc = c + dc
            while (at(rr, cc) == who) {
                n++; rr += dr; cc += dc
            }
            rr = r - dr
            cc = c - dc
            while (at(rr, cc) == who) {
                n++; rr -= dr; cc -= dc
            }
            if (n > best) best = n
        }
        return best
    }

    // ---------- AI ----------

    /**
     * AI 落一颗。返回格子下标，无处可落返回 -1。
     *
     * 一回合要落两颗时，界面连续调用两次即可 —— [stonesLeft] 会管住换手。
     *
     * @param level 0 简单 / 1 普通 / 2 困难
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        val cands = candidates()
        if (cands.isEmpty()) return -1

        // 能直接成六就连；对手下一颗能成六就堵 —— 三档都必须会这一手
        findWin(cands, who)?.let { return it }
        findWin(cands, other(who))?.let { return it }

        return when (level) {
            0 -> pickEasy(cands, who)
            1 -> pickNormal(cands, who)
            else -> pickHard(cands, who)
        }
    }

    private fun findWin(cands: List<Int>, who: Int): Int? {
        for (i in cands) {
            board[i] = who
            val win = countRun(i / size, i % size, who) >= WIN
            board[i] = EMPTY
            if (win) return i
        }
        return null
    }

    /** 候选点：已有棋子周围 2 格内的空点；空盘给天元。 */
    fun candidates(radius: Int = 2): List<Int> {
        if (placed == 0) return listOf((size / 2) * size + size / 2)
        val out = HashSet<Int>()
        for (i in 0 until size * size) {
            if (board[i] == EMPTY) continue
            val r = i / size
            val c = i % size
            for (dr in -radius..radius) {
                for (dc in -radius..radius) {
                    val rr = r + dr
                    val cc = c + dc
                    if (rr !in 0 until size || cc !in 0 until size) continue
                    val j = rr * size + cc
                    if (board[j] == EMPTY) out.add(j)
                }
            }
        }
        return out.toList()
    }

    private fun pickEasy(cands: List<Int>, who: Int): Int {
        var bestScore = Int.MIN_VALUE
        val best = ArrayList<Int>()
        for (i in cands) {
            board[i] = who
            val s = scoreAt(i / size, i % size, who)
            board[i] = EMPTY
            if (s > bestScore) {
                bestScore = s; best.clear(); best.add(i)
            } else if (s == bestScore) best.add(i)
        }
        return best[rng.nextInt(best.size)]
    }

    private fun pickNormal(cands: List<Int>, who: Int): Int {
        var bestScore = Int.MIN_VALUE
        var best = -1
        for (i in cands) {
            val r = i / size
            val c = i % size
            board[i] = who
            val mine = scoreAt(r, c, who)
            board[i] = EMPTY
            board[i] = other(who)
            val theirs = scoreAt(r, c, other(who))
            board[i] = EMPTY
            val s = mine * 2 + theirs
            if (s > bestScore) { bestScore = s; best = i }
        }
        return if (best >= 0) best else cands[rng.nextInt(cands.size)]
    }

    /**
     * 困难：两层前瞻 + 静态排序。
     *
     * 六子棋一回合两颗，全宽 α-β 在 19×19 上跑不动。
     * 这里改成「先按静态分排序，取前 N 个做一层对手应手评估」——
     * 只回答「我下这里、对手最强回应之后，我还剩多少价值」。
     * 深度浅但对「对手冲六」这类威胁足够敏感。
     */
    private fun pickHard(cands: List<Int>, who: Int): Int {
        val opp = other(who)
        val ordered = cands.sortedByDescending { i ->
            val r = i / size
            val c = i % size
            board[i] = who
            val a = scoreAt(r, c, who)
            board[i] = EMPTY
            board[i] = opp
            val b = scoreAt(r, c, opp)
            board[i] = EMPTY
            a * 2 + b
        }
        val top = ordered.take(14)

        var bestScore = Int.MIN_VALUE
        var best = top.first()
        var budget = NODE_BUDGET
        for (i in top) {
            if (budget <= 0) break
            board[i] = who
            val mine = scoreAt(i / size, i % size, who)
            // 对手最强的一点：只挑前若干个估一下，不给它全搜
            var oppBest = 0
            var cnt = 0
            for (j in top) {
                if (j == i) continue
                if (board[j] != EMPTY) continue
                board[j] = opp
                val s = scoreAt(j / size, j % size, opp)
                board[j] = EMPTY
                if (s > oppBest) oppBest = s
                budget--
                if (++cnt >= 6) break
            }
            board[i] = EMPTY
            val v = mine * 2 - oppBest
            if (v > bestScore) { bestScore = v; best = i }
        }
        return best
    }

    /** 单点潜力：把这一格当成刚下的子，算四个方向的棋型总分。 */
    private fun scoreAt(r: Int, c: Int, who: Int): Int {
        var total = 0
        for ((dr, dc) in DIRS) {
            val fwd = countOneWay(r, c, dr, dc, who)
            val back = countOneWay(r, c, -dr, -dc, who)
            val run = 1 + fwd + back
            val er = r + dr * (fwd + 1)
            val ec = c + dc * (fwd + 1)
            val br = r - dr * (back + 1)
            val bc = c - dc * (back + 1)
            var opens = 0
            if (at(er, ec) == EMPTY) opens++
            if (at(br, bc) == EMPTY) opens++
            total += patternScore(run, opens)
        }
        return total
    }

    private fun countOneWay(r: Int, c: Int, dr: Int, dc: Int, who: Int): Int {
        var n = 0
        var rr = r + dr
        var cc = c + dc
        while (at(rr, cc) == who) {
            n++; rr += dr; cc += dc
        }
        return n
    }

    /**
     * 棋型评分。六子棋的「五连」是**一步就能成六**，威胁等级等同于五子棋的活四，
     * 所以给得比常规高一档 —— 不给高的话 AI 会先去抢小的，被对手直接连六。
     */
    private fun patternScore(run: Int, opens: Int): Int = when {
        run >= WIN -> 1_000_000
        run == 5 -> if (opens >= 1) 100_000 else 1_000
        run == 4 -> if (opens == 2) 10_000 else if (opens == 1) 2_000 else 0
        run == 3 -> if (opens == 2) 2_000 else if (opens == 1) 300 else 0
        run == 2 -> if (opens == 2) 200 else if (opens == 1) 30 else 0
        else -> if (run >= 1 && opens == 2) 10 else 0
    }

    // ---------- 存档 ----------

    /** `size|turn|stonesLeft|winner|draw|black|white|格子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(turn).append('|').append(stonesLeft).append('|')
        sb.append(winner).append('|').append(if (draw) 1 else 0).append('|')
        sb.append(blackStones).append('|').append(whiteStones).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 8) return false
        if (p[0].toIntOrNull() != size) return false
        val t = p[1].toIntOrNull() ?: return false
        val left = p[2].toIntOrNull() ?: return false
        val w = p[3].toIntOrNull() ?: return false
        val d = p[4] == "1"
        val bs = p[5].toIntOrNull() ?: return false
        val ws = p[6].toIntOrNull() ?: return false
        if (t != BLACK && t != WHITE) return false
        if (w != 0 && w != BLACK && w != WHITE) return false
        if (left !in 0..NORMAL_STONES) return false
        if (bs < 0 || ws < 0) return false

        val cells = p[7]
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
        if (nb != bs || nw != ws) return false
        // 黑先下一子，之后各两子：黑子数不会少于白子数，也不会多过 2
        if (abs(nb - nw) > 2) return false
        if (nb < nw) return false

        parsed.copyInto(board)
        turn = t
        stonesLeft = left
        winner = w
        draw = d
        blackStones = bs
        whiteStones = ws
        return true
    }
}
