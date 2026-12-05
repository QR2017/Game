package com.qr2017.game.tictactoe

import kotlin.random.Random

/**
 * 井字棋规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 3×3，X 先手。横竖斜任意一条连成三个就赢，九格下满还没连成就是和棋。
 *
 * ## 为什么「困难」档是完美棋手
 *
 * 井字棋只有 9 格，全搜索也不过 9! = 362880 个叶子 —— 手机上一瞬间算完。
 * 所以困难档**就是穷举 minimax，一分不差**，也就是「永不输」。
 *
 * 这件事必须写在界面上（见 `XxxActivity` 的「最好」一行），
 * 否则玩家会以为「怎么打都赢不了 = 程序坏了」。
 * 完美棋手在井字棋里的上限就是和棋，这是数学结论，不是难度没调好。
 *
 * 简单档是随机，普通档是「能赢就赢 → 对手要赢就堵 → 中间 → 角 → 边」，
 * 会漏掉双活二的陷阱，玩家能赢 —— 三档手感是分开的。
 */
class TicTacToe(private val rng: Random = Random.Default) {

    companion object {
        const val EMPTY = 0
        const val X = 1
        const val O = 2

        const val SIZE = 3
        const val CELLS = 9

        /** 八条连线，按格子下标。判胜和画高亮都用它。 */
        val LINES: Array<IntArray> = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
        )
    }

    /** 按行展开：`board[r * SIZE + c]`。 */
    val board = IntArray(CELLS)

    var turn = X
        private set

    /** 谁赢了；0 表示还没人赢。 */
    var winner = 0
        private set

    /** 九格下满没人赢。 */
    var draw = false
        private set

    var moves = 0
        private set

    /** 赢的那三格（给界面画高亮）；没赢是 null。 */
    var winCells: IntArray? = null
        private set

    val isOver: Boolean get() = winner != 0 || draw

    fun at(r: Int, c: Int): Int =
        if (r in 0 until SIZE && c in 0 until SIZE) board[r * SIZE + c] else -1

    fun isEmpty(r: Int, c: Int): Boolean = at(r, c) == EMPTY

    /** 某一方下了几个子（成绩要记玩家的步数）。 */
    fun countOf(who: Int): Int {
        var n = 0
        for (v in board) if (v == who) n++
        return n
    }

    fun reset() {
        board.fill(EMPTY)
        turn = X
        winner = 0
        draw = false
        moves = 0
        winCells = null
    }

    /** 整体搬局面（联机重放用：先在一份临时局上走通，再一次性搬过来）。 */
    fun copyFrom(o: TicTacToe) {
        o.board.copyInto(board)
        turn = o.turn
        winner = o.winner
        draw = o.draw
        moves = o.moves
        winCells = o.winCells?.copyOf()
    }

    /** 落子。越界 / 占位 / 已结束都拒绝，返回 false 且不留副作用。 */
    fun place(r: Int, c: Int): Boolean {
        if (isOver) return false
        if (r !in 0 until SIZE || c !in 0 until SIZE) return false
        val i = r * SIZE + c
        if (board[i] != EMPTY) return false

        board[i] = turn
        moves++

        val line = lineThrough(i, turn)
        if (line != null) {
            winner = turn
            winCells = line
            return true
        }
        if (moves == CELLS) draw = true
        turn = if (turn == X) O else X
        return true
    }

    /** 拿掉一个子（悔棋用）。调用方自己还原轮次与终局标志。 */
    fun remove(r: Int, c: Int) {
        if (r !in 0 until SIZE || c !in 0 until SIZE) return
        val i = r * SIZE + c
        if (board[i] == EMPTY) return
        board[i] = EMPTY
        moves--
        draw = false
    }

    /** 把轮次还给对方（悔棋撤一步时用）。 */
    fun giveTurnBack() {
        turn = if (turn == X) O else X
    }

    /**
     * 穿过下标 [i] 且三格全为 [who] 的那条线。
     *
     * 只查包含刚落这一格的线 —— 不包含它的线不可能因为这一手才刚成立。
     */
    private fun lineThrough(i: Int, who: Int): IntArray? {
        for (line in LINES) {
            if (i !in line) continue
            if (board[line[0]] == who && board[line[1]] == who && board[line[2]] == who) {
                return line
            }
        }
        return null
    }

    // ---------- AI ----------

    /**
     * AI 落子，返回格子下标；无处可下返回 -1。
     *
     * @param level 0 简单 / 1 普通 / 2 困难（完美）
     * @param who   谁在下
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        val empties = ArrayList<Int>(CELLS)
        for (i in 0 until CELLS) if (board[i] == EMPTY) empties.add(i)
        if (empties.isEmpty()) return -1

        return when (level) {
            0 -> empties[rng.nextInt(empties.size)]
            1 -> normalMove(who, empties)
            else -> perfectMove(who, empties)
        }
    }

    /**
     * 普通：能赢就赢 → 对手要赢就堵 → 中间 → 角 → 边。
     *
     * 这四条之外一律随机。它**看不到「对手下一步会做出双二」**，
     * 所以玩家用双活二能赢 —— 这正是普通档该有的水平。
     */
    private fun normalMove(who: Int, empties: List<Int>): Int {
        for (i in empties) {
            board[i] = who
            val win = lineThrough(i, who) != null
            board[i] = EMPTY
            if (win) return i
        }
        val foe = other(who)
        for (i in empties) {
            board[i] = foe
            val win = lineThrough(i, foe) != null
            board[i] = EMPTY
            if (win) return i
        }
        if (board[4] == EMPTY) return 4
        val corners = listOf(0, 2, 6, 8).filter { board[it] == EMPTY }
        if (corners.isNotEmpty()) return corners[rng.nextInt(corners.size)]
        return empties[rng.nextInt(empties.size)]
    }

    /**
     * 困难：穷举 minimax（带 α-β 剪枝），**永不输**。
     *
     * 并列最优时随机挑一个 —— 否则每局都走同一盘，玩家背下来就没意思了。
     * 这里随机**不影响强度**：同分意味着同样必胜/必和，随机只是换条路。
     */
    private fun perfectMove(who: Int, empties: List<Int>): Int {
        val b = board.copyOf()
        var bestScore = Int.MIN_VALUE
        val best = ArrayList<Int>()
        for (i in empties) {
            b[i] = who
            val score = -negamax(b, other(who), 1, -100, 100)
            b[i] = EMPTY
            if (score > bestScore) {
                bestScore = score
                best.clear()
                best.add(i)
            } else if (score == bestScore) {
                best.add(i)
            }
        }
        return if (best.isEmpty()) empties[0] else best[rng.nextInt(best.size)]
    }

    /**
     * 负极大值搜索。**返回值站在 [side] 自己的角度**：正数对 side 有利。
     *
     * ⚠ 这里曾经有一个写错跑得很安静的分值 bug：函数内部固定站在 `me`（调用方）
     * 的角度打分，调用方又对结果取负一次 —— 双重取负，等于「立刻就赢」的那一手
     * 算出来是负分，AI 会**主动避开所有获胜着法**。界面表现就是"困难档有时会
     * 莫名走臭棋"，而且随机测试要跑好几局才抓得到。
     *
     * 规矩：negamax 永远只认 `side`，调用方取负一次即可，不要再传 `me`。
     *
     * 分值用「10 - 深度」而不是常数：**越早赢越好**。
     * 用常数的后果是 AI 会拖着不赢（反正都是赢），看着像在放水。
     *
     * @param b     当前盘面（就地改、递归完还原）
     * @param side  这一层该谁走
     * @param depth 已经走了几层
     */
    private fun negamax(b: IntArray, side: Int, depth: Int, alpha0: Int, beta0: Int): Int {
        val w = winnerOf(b)
        if (w == side) return 10 - depth
        if (w == other(side)) return depth - 10
        var full = true
        for (v in b) if (v == EMPTY) { full = false; break }
        if (full) return 0

        var alpha = alpha0
        var beta = beta0
        var best = -100
        for (i in 0 until CELLS) {
            if (b[i] != EMPTY) continue
            b[i] = side
            val v = -negamax(b, other(side), depth + 1, -beta, -alpha)
            b[i] = EMPTY
            if (v > best) best = v
            if (best > alpha) alpha = best
            if (alpha >= beta) break
        }
        return best
    }

    /** 盘面上谁连成三个了；0 表示没有。 */
    private fun winnerOf(b: IntArray): Int {
        for (line in LINES) {
            val v = b[line[0]]
            if (v == EMPTY) continue
            if (b[line[1]] == v && b[line[2]] == v) return v
        }
        return 0
    }

    fun other(who: Int) = if (who == X) O else X

    // ---------- 存档 ----------

    /** `turn|winner|draw|moves|九格串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(winner).append('|')
        sb.append(if (draw) 1 else 0).append('|').append(moves).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    /** 读档。全部校验通过才动真身。 */
    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        val t = p[0].toIntOrNull() ?: return false
        val w = p[1].toIntOrNull() ?: return false
        val d = p[2] == "1"
        val m = p[3].toIntOrNull() ?: return false
        if (t != X && t != O) return false
        if (w != 0 && w != X && w != O) return false
        if (m !in 0..CELLS) return false

        val cells = p[4]
        if (cells.length != CELLS) return false
        val parsed = IntArray(CELLS)
        var nx = 0
        var no = 0
        for ((i, ch) in cells.withIndex()) {
            val v = when (ch) {
                '0' -> EMPTY
                '1' -> X
                '2' -> O
                else -> return false
            }
            parsed[i] = v
            if (v == X) nx++
            if (v == O) no++
        }
        if (nx + no != m) return false
        // X 先手，子数只可能相等或多一个
        if (nx != no && nx != no + 1) return false

        parsed.copyInto(board)
        turn = t
        winner = w
        draw = d
        moves = m
        winCells = if (w != 0) {
            LINES.firstOrNull { line ->
                parsed[line[0]] == w && parsed[line[1]] == w && parsed[line[2]] == w
            }
        } else null
        return true
    }
}
