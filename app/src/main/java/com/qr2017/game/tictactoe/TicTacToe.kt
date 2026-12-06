package com.qr2017.game.tictactoe

import kotlin.random.Random

/**
 * 井字棋规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 3×3，X 先手。横竖斜任意一条连成三个就赢。
 *
 * ## 为什么不是「九格下满就和棋」
 *
 * 原版九格下满必和，两个会下的人永远分不出胜负 —— 用户 2026-12-05 报的就是这个：
 * 「井字棋需要动态清除之前几步的棋，不然很快 9 个格子就满了，永远赢不了」。
 *
 * 改成**滑动窗口**：每方最多留 [MAX_PIECES] 颗子，下第 4 颗时自己**最早那颗**
 * 自动消失。三颗正好是能连成三子的最小值（只留两颗永远赢不了）。
 *
 * 顺序上有个必须守住的细节：**先挤掉最早的子，再判胜**。
 * 反过来（先判胜再挤）会变成「先手必胜」—— 用 6 万状态的博弈树验过：
 * 先判胜时先手值 = +1，先挤再判时双方都是 0（和棋）。少这一步，
 * 就回到「谁先手谁赢」的老问题上。
 *
 * 兜底：[MAX_MOVES] 手内没人连成判和。
 *
 * ## 难度
 *
 * 简单 = 随机；普通 = 能赢就赢 → 对手要赢就堵 → 中间 → 角 → 随机；
 * 困难 = **精确求解**（见 [TicTacToeTable]）：铺出全部可达局面、算出真值再选点。
 *
 * ⚠ 困难档的准确说法（界面文案必须跟着改，不能笼统写「不可战胜」）：
 * 每方 3 子的规则下**先手必胜**（杀距 13 手，两个独立算法互验）。
 * 所以困难档当先手是「不可战胜」，当后手是「必输，但会最大限度拖延，
 * 并且抓住对手每一步错误」。
 */
class TicTacToe(private val rng: Random = Random.Default) {

    companion object {
        const val EMPTY = 0
        const val X = 1
        const val O = 2

        const val SIZE = 3
        const val CELLS = 9

        /** 每方最多留在盘上的子数。3 是能连成三子的最小值。 */
        const val MAX_PIECES = 3

        /** 兜底判和的总手数（双方合计）。 */
        const val MAX_MOVES = 60

        /** 八条连线，按格子下标。判胜和画高亮都用它。 */
        val LINES: Array<IntArray> = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
        )

        /** [b] 里 [who] 是否连成三个；返回那条线，没有就是 null。 */
        fun lineOf(b: IntArray, who: Int): IntArray? {
            for (line in LINES) {
                if (b[line[0]] == who && b[line[1]] == who && b[line[2]] == who) return line
            }
            return null
        }
    }

    /** 按行展开：`board[r * SIZE + c]`。 */
    val board = IntArray(CELLS)

    var turn = X
        private set

    /** 谁赢了；0 表示还没人赢。 */
    var winner = 0
        private set

    /** 到 [MAX_MOVES] 手还没人连成。 */
    var draw = false
        private set

    /** 双方合计已走的手数。 */
    var moves = 0
        private set

    /** 赢的那三格（给界面画高亮）；没赢是 null。 */
    var winCells: IntArray? = null
        private set

    /**
     * 刚被挤掉的那颗子的格子下标；没有就是 -1。
     *
     * View 拿它画一个淡影 —— 用户必须**看得见**自己哪颗子没了，
     * 否则只会觉得「我的子莫名其妙不见了」（暗棋那次的同一个教训：
     * 数据对 ≠ 玩家看得见）。
     */
    var vanished = -1
        private set

    /** X / O 各自的三格队列，下标 0 是最早落的子（下一个被挤掉的就是它）。 */
    private val qx = IntArray(MAX_PIECES)
    private val qo = IntArray(MAX_PIECES)
    private var nx = 0
    private var no = 0

    /** 各自一共落过几手（含已被挤掉的）。成绩按它记，越少越好。 */
    private var placedX = 0
    private var placedO = 0

    val isOver: Boolean get() = winner != 0 || draw

    fun at(r: Int, c: Int): Int =
        if (r in 0 until SIZE && c in 0 until SIZE) board[r * SIZE + c] else -1

    fun isEmpty(r: Int, c: Int): Boolean = at(r, c) == EMPTY

    /** 盘上现在剩几颗（最多 [MAX_PIECES]）。 */
    fun countOf(who: Int): Int {
        var n = 0
        for (v in board) if (v == who) n++
        return n
    }

    /** 这方一共落过多少手（含已被挤掉的）。 */
    fun placedCount(who: Int): Int = if (who == X) placedX else placedO

    fun reset() {
        board.fill(EMPTY)
        turn = X
        winner = 0
        draw = false
        moves = 0
        winCells = null
        vanished = -1
        nx = 0
        no = 0
        placedX = 0
        placedO = 0
    }

    /** 整体搬局面（联机重放用：先在一份临时局上走通，再一次性搬过来）。 */
    fun copyFrom(o: TicTacToe) {
        o.board.copyInto(board)
        o.qx.copyInto(qx)
        o.qo.copyInto(qo)
        turn = o.turn
        winner = o.winner
        draw = o.draw
        moves = o.moves
        nx = o.nx
        no = o.no
        placedX = o.placedX
        placedO = o.placedO
        vanished = o.vanished
        winCells = o.winCells?.copyOf()
    }

    /**
     * 落子：放子 → （本方已满 3 颗则）挤掉最早那颗 → 判胜 → 判和 → 换手。
     *
     * 越界 / 占位 / 已结束都拒绝，返回 false 且不留任何副作用。
     */
    fun place(r: Int, c: Int): Boolean {
        if (isOver) return false
        if (r !in 0 until SIZE || c !in 0 until SIZE) return false
        val i = r * SIZE + c
        if (board[i] != EMPTY) return false

        val who = turn
        vanished = -1
        board[i] = who

        if (who == X) {
            if (nx == MAX_PIECES) {
                vanished = qx[0]
                board[qx[0]] = EMPTY
                shiftQueue(qx, i)
            } else {
                qx[nx++] = i
            }
            placedX++
        } else {
            if (no == MAX_PIECES) {
                vanished = qo[0]
                board[qo[0]] = EMPTY
                shiftQueue(qo, i)
            } else {
                qo[no++] = i
            }
            placedO++
        }
        moves++
        // 先换手再判终局 —— 这样「走完 m 手该谁下」永远等于 m 的奇偶，
        // 存档里的 turn 就不是冗余信息，读档可以拿它做一道校验。
        turn = if (who == X) O else X

        val line = lineOf(board, who)
        if (line != null) {
            winner = who
            winCells = line
            return true
        }
        if (moves >= MAX_MOVES) draw = true
        return true
    }

    /** 队列已满：丢掉队首（最早那颗），整体前移，新子进队尾。 */
    private fun shiftQueue(q: IntArray, i: Int) {
        for (k in 0 until MAX_PIECES - 1) q[k] = q[k + 1]
        q[MAX_PIECES - 1] = i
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

    // ---------- AI ----------

    /**
     * AI 落子，返回格子下标；无处可下返回 -1。
     *
     * @param level 0 简单 / 1 普通 / 2 困难
     * @param who   谁在下
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        val empties = ArrayList<Int>(CELLS)
        for (i in 0 until CELLS) if (board[i] == EMPTY) empties.add(i)
        if (empties.isEmpty()) return -1

        return when (level) {
            0 -> empties[rng.nextInt(empties.size)]
            1 -> quickMove(who, empties)
            else -> searchMove(empties)
        }
    }

    /** 在 [i] 落子后（含挤子）的盘面；不改真身。 */
    private fun boardAfter(side: Int, i: Int): IntArray {
        val b = board.copyOf()
        if (side == X) {
            if (nx == MAX_PIECES) b[qx[0]] = EMPTY
        } else {
            if (no == MAX_PIECES) b[qo[0]] = EMPTY
        }
        b[i] = side
        return b
    }

    private fun winsNow(side: Int, i: Int): Boolean = lineOf(boardAfter(side, i), side) != null

    /**
     * 普通：能赢就赢 → 对手要赢就堵 → 中间 → 角 → 随机。
     *
     * 它看不到「对手两步后会做出双二」，所以玩家能靠布局赢。
     */
    private fun quickMove(who: Int, empties: List<Int>): Int {
        for (i in empties) if (winsNow(who, i)) return i
        val foe = other(who)
        for (i in empties) if (winsNow(foe, i)) return i
        if (board[4] == EMPTY) return 4
        val corners = listOf(0, 2, 6, 8).filter { board[it] == EMPTY }
        if (corners.isNotEmpty()) return corners[rng.nextInt(corners.size)]
        return empties[rng.nextInt(empties.size)]
    }

    /**
     * 困难：**精确求解**（见 [TicTacToeTable]）。
     *
     * 为什么不用启发式搜索，写在 TicTacToeTable 的注释里。一句话：
     * 这套规则下一次连三常要 4~6 手配合，浅层估值会把必输的棋看成好棋 ——
     * 迭代加深跑到 12 层、预算加到 500 万节点都救不回来。
     */
    private fun searchMove(empties: List<Int>): Int {
        val r = TicTacToeTable.pick(board, turn, qx, qo, nx, no, rng)
        if (r in 0 until CELLS && board[r] == EMPTY) return r
        // 求解器放弃（局面数超上限）时退回普通档 —— 弱一点也不能卡死或下非法手
        return quickMove(turn, empties)
    }

    fun other(who: Int) = if (who == X) O else X

    // ---------- 存档 ----------

    /**
     * `turn|winner|draw|moves|placedX|placedO|qx|qo|九格串`
     *
     * 队列字段定长 [MAX_PIECES] 个字符，空位写 `.`，下标 0 是**最早**落的子。
     * 少存队列就重建不出「下一个该挤谁」，读回来玩家的子会消失错位 ——
     * 所以它和盘面一样是必须项，不是缓存。
     */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(winner).append('|')
        sb.append(if (draw) 1 else 0).append('|').append(moves).append('|')
        sb.append(placedX).append('|').append(placedO).append('|')
        appendQueue(sb, qx, nx)
        sb.append('|')
        appendQueue(sb, qo, no)
        sb.append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    private fun appendQueue(sb: StringBuilder, q: IntArray, n: Int) {
        for (k in 0 until MAX_PIECES) {
            if (k < n) sb.append(q[k]) else sb.append('.')
        }
    }

    /** 读档。全部校验通过才动真身。 */
    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 9) return false
        val t = p[0].toIntOrNull() ?: return false
        val w = p[1].toIntOrNull() ?: return false
        val d = p[2] == "1"
        val m = p[3].toIntOrNull() ?: return false
        val px = p[4].toIntOrNull() ?: return false
        val po = p[5].toIntOrNull() ?: return false
        if (t != X && t != O) return false
        if (w != 0 && w != X && w != O) return false
        if (m !in 0..MAX_MOVES) return false
        // 每手换人，没有跳过：走完 m 手该谁下是定死的（m 偶数轮到 X）
        if ((m % 2 == 0) != (t == X)) return false

        val cells = p[8]
        if (cells.length != CELLS) return false
        val parsed = IntArray(CELLS)
        var cellX = 0
        var cellO = 0
        for ((i, ch) in cells.withIndex()) {
            val v = when (ch) {
                '0' -> EMPTY
                '1' -> X
                '2' -> O
                else -> return false
            }
            parsed[i] = v
            if (v == X) cellX++
            if (v == O) cellO++
        }
        // 盘上子数 = min(该方落过的, 3)，两边加起来必然等于 min(总手数, 6)
        if (cellX != minOf(px, MAX_PIECES) || cellO != minOf(po, MAX_PIECES)) return false
        if (px + po != m) return false
        if (cellX + cellO != minOf(m, MAX_PIECES * 2)) return false

        val qx0 = IntArray(MAX_PIECES)
        val qo0 = IntArray(MAX_PIECES)
        val nx0 = parseQueue(p[6], qx0, X, parsed) ?: return false
        val no0 = parseQueue(p[7], qo0, O, parsed) ?: return false
        if (nx0 != cellX || no0 != cellO) return false

        parsed.copyInto(board)
        qx0.copyInto(qx)
        qo0.copyInto(qo)
        nx = nx0
        no = no0
        placedX = px
        placedO = po
        turn = t
        winner = w
        draw = d
        moves = m
        vanished = -1
        winCells = if (w != 0) lineOf(parsed, w) else null
        return true
    }

    /** 解析一个队列字段；返回有效长度，非法返回 null。 */
    private fun parseQueue(s: String, out: IntArray, who: Int, b: IntArray): Int? {
        if (s.length != MAX_PIECES) return null
        var n = 0
        for (k in 0 until MAX_PIECES) {
            val ch = s[k]
            if (ch == '.') {
                for (j in k until MAX_PIECES) if (s[j] != '.') return null
                break
            }
            val idx = ch - '0'
            if (idx !in 0 until CELLS) return null
            if (b[idx] != who) return null
            out[n++] = idx
        }
        return n
    }
}
