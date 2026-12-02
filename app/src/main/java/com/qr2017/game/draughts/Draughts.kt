package com.qr2017.game.draughts

import kotlin.random.Random

/**
 * 西洋跳棋（English Draughts / 英式跳棋）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 8×8 棋盘，只用深色格（`(r + c) % 2 == 1`）。每方 12 颗，摆在各自下方三行。
 *
 * 棋子编码：`1` 红兵、`2` 红王、`-1` 蓝兵、`-2` 蓝王、`0` 空格。
 * 符号即阵营（正红负蓝），绝对值 2 表示王。
 *
 * ## 三条最容易写错的规则
 *
 * 1. **吃子是强制的**：只要有任何一步能吃，就必须吃，不能走别的子。
 *    漏掉这条，AI 会放着白送的子不吃，玩家一眼看出是程序。
 * 2. **连跳必须走完**：跳一次之后如果同一颗子还能再跳，必须继续跳，
 *    中途不能换子。所以用 [forcedFrom] 记住"这一步还没走完"。
 * 3. **兵到底线升王**，而且**升王后本次行动立即结束** ——
 *    不能升完王再往回连跳（这是英式跳棋和美式跳棋的分歧点，按英式来）。
 */
class Draughts(private val rng: Random = Random.Default) {

    companion object {
        const val N = 8

        const val EMPTY = 0
        const val RED_MAN = 1
        const val RED_KING = 2
        const val BLUE_MAN = -1
        const val BLUE_KING = -2

        const val RED = 1
        const val BLUE = -1

        /** 一步都没吃、也没有兵推进的回合数到 60 判和，防止无限磨。 */
        private const val DRAW_PLIES = 120

        /** 一次 AI 思考最多展开多少节点。 */
        private const val NODE_BUDGET = 15_000
    }

    /** `board[r * N + c]`，r = 0 是最上面一行。 */
    val board = IntArray(N * N)

    var turn = RED
        private set

    /** 0 未结束，否则是赢的一方。 */
    var winner = 0
        private set

    var draw = false
        private set

    var plies = 0
        private set

    /**
     * 连跳进行中：必须由这颗子继续跳。`-1` 表示没有连跳。
     *
     * 这个字段是"吃子强制 + 连跳必须走完"两条规则的落点 ——
     * UI 靠它把其他棋子都锁掉。
     */
    var forcedFrom = -1
        private set

    val isOver: Boolean get() = winner != 0 || draw

    init {
        reset()
    }

    fun reset() {
        board.fill(EMPTY)
        // 蓝方在上三行（r = 0..2），红方在下三行（r = 5..7），都只摆深色格
        for (r in 0 until 3) {
            for (c in 0 until N) {
                if (playable(r, c)) board[r * N + c] = BLUE_MAN
            }
        }
        for (r in 5 until N) {
            for (c in 0 until N) {
                if (playable(r, c)) board[r * N + c] = RED_MAN
            }
        }
        turn = RED
        winner = 0
        draw = false
        plies = 0
        forcedFrom = -1
    }

    fun playable(r: Int, c: Int): Boolean = (r + c) % 2 == 1

    fun at(r: Int, c: Int): Int =
        if (r in 0 until N && c in 0 until N) board[r * N + c] else 0

    fun at(idx: Int): Int = if (idx in board.indices) board[idx] else 0

    fun sideOf(v: Int): Int = if (v > 0) RED else if (v < 0) BLUE else 0

    fun isKing(v: Int): Boolean = v == RED_KING || v == BLUE_KING

    fun count(side: Int): Int {
        var n = 0
        for (v in board) if (sideOf(v) == side) n++
        return n
    }

    // ---------- 规则 ----------

    /** 某个棋子一步能去的地方（含吃子）。 */
    fun targetsFrom(from: Int): IntArray {
        val v = board[from]
        if (v == 0 || sideOf(v) != turn) return IntArray(0)
        // 连跳进行中，只有那颗子能动
        if (forcedFrom >= 0 && from != forcedFrom) return IntArray(0)

        val caps = capturesFrom(from)
        if (caps.isNotEmpty()) return caps

        // 有吃子可走时不许走空步 —— 吃子强制
        if (forcedFrom >= 0) return IntArray(0)
        if (anyCapture(turn)) return IntArray(0)

        return quietFrom(from)
    }

    /** 当前这一方可以动的棋子。 */
    fun movableFrom(): IntArray {
        val out = ArrayList<Int>(12)
        if (forcedFrom >= 0) {
            out.add(forcedFrom)
            return out.toIntArray()
        }
        val mustCapture = anyCapture(turn)
        for (i in board.indices) {
            val v = board[i]
            if (v == 0 || sideOf(v) != turn) continue
            val ok = if (mustCapture) capturesFrom(i).isNotEmpty() else true
            if (ok) out.add(i)
        }
        return out.toIntArray()
    }

    private fun dirsFor(v: Int): Array<IntArray> {
        // 兵只能往前走；王四个方向都行
        return if (isKing(v)) {
            arrayOf(
                intArrayOf(-1, -1), intArrayOf(-1, 1),
                intArrayOf(1, -1), intArrayOf(1, 1)
            )
        } else if (v > 0) {
            // 红方向上（r 减小）
            arrayOf(intArrayOf(-1, -1), intArrayOf(-1, 1))
        } else {
            arrayOf(intArrayOf(1, -1), intArrayOf(1, 1))
        }
    }

    private fun quietFrom(from: Int): IntArray {
        val v = board[from]
        val out = ArrayList<Int>(4)
        for (d in dirsFor(v)) {
            val r = from / N + d[0]
            val c = from % N + d[1]
            if (r !in 0 until N || c !in 0 until N) continue
            // 斜走一步 r+c 的奇偶不变，正常局面不会跨到浅色格。
            // 但读档可能灌进一个摆在浅色格的坏棋子，那时这里就是最后一道门。
            if (!playable(r, c)) continue
            if (board[r * N + c] == EMPTY) out.add(r * N + c)
        }
        return out.toIntArray()
    }

    private fun capturesFrom(from: Int): IntArray {
        val v = board[from]
        val side = sideOf(v)
        val out = ArrayList<Int>(4)
        for (d in dirsFor(v)) {
            val mr = from / N + d[0]
            val mc = from % N + d[1]
            val tr = from / N + d[0] * 2
            val tc = from % N + d[1] * 2
            if (tr !in 0 until N || tc !in 0 until N) continue
            if (!playable(tr, tc)) continue
            val mid = board[mr * N + mc]
            if (mid == 0 || sideOf(mid) == side) continue
            if (board[tr * N + tc] != EMPTY) continue
            out.add(tr * N + tc)
        }
        return out.toIntArray()
    }

    private fun anyCapture(side: Int): Boolean {
        for (i in board.indices) {
            val v = board[i]
            if (v == 0 || sideOf(v) != side) continue
            if (capturesFrom(i).isNotEmpty()) return true
        }
        return false
    }

    /**
     * 走一步。
     *
     * 吃完之后若同一颗子还能再吃，[forcedFrom] 保持不变（换到新位置），
     * 否则轮到对方。
     */
    fun move(from: Int, to: Int): Boolean {
        if (isOver) return false
        val allowed = targetsFrom(from)
        if (allowed.isEmpty() || allowed.none { it == to }) return false

        val v = board[from]
        val dr = to / N - from / N
        val dc = to % N - from % N
        val isJump = Math.abs(dr) == 2

        board[from] = EMPTY
        board[to] = v
        plies++

        if (isJump) {
            // 被吃的那颗在中间
            val mr = from / N + dr / 2
            val mc = from % N + dc / 2
            board[mr * N + mc] = EMPTY
        }
        // 升王
        var promoted = false
        val row = to / N
        if (v == RED_MAN && row == 0) {
            board[to] = RED_KING
            promoted = true
        } else if (v == BLUE_MAN && row == N - 1) {
            board[to] = BLUE_KING
            promoted = true
        }

        // 连跳：刚吃完、还没升王、同一颗子还能再吃 → 继续
        if (isJump && !promoted && capturesFrom(to).isNotEmpty()) {
            forcedFrom = to
            return true
        }

        forcedFrom = -1
        turn = -sideOf(v)

        // 对方无子可走 = 输
        if (movableFrom().isEmpty()) {
            winner = sideOf(v)
            return true
        }
        if (plies >= DRAW_PLIES) draw = true
        return true
    }

    /** 给 UI 用：这颗子（当前位置）是否可以继续跳。 */
    fun canContinueJump(idx: Int): Boolean =
        forcedFrom >= 0 && forcedFrom == idx && capturesFrom(idx).isNotEmpty()

    // ---------- AI ----------

    /**
     * 完整候选着法序列（`[from, to, to2, ...]`），AI 用。
     *
     * 用"整条序列"而不是"单步"，是因为连跳中途不能换子，
     * 单步枚举会让搜索以为中途可以停。
     */
    private fun allSequences(): List<IntArray> {
        val side = turn
        val out = ArrayList<IntArray>()
        val mustCapture = anyCapture(side)
        for (i in board.indices) {
            val v = board[i]
            if (v == 0 || sideOf(v) != side) continue
            val caps = capturesFrom(i)
            if (caps.isNotEmpty()) {
                for (t in caps) collectSequences(i, t, intArrayOf(i, t), out)
            } else if (!mustCapture) {
                for (t in quietFrom(i)) out.add(intArrayOf(i, t))
            }
        }
        return out
    }

    private fun collectSequences(
        from: Int,
        to: Int,
        path: IntArray,
        out: MutableList<IntArray>
    ) {
        val v = board[from]
        // 在副本上推演，避免污染真实棋盘
        val saved = board.copyOf()
        val row = to / N
        val promoted = (v == RED_MAN && row == 0) || (v == BLUE_MAN && row == N - 1)

        board[from] = EMPTY
        board[to] = v

        // **必须把被跳过的子拿掉。**
        //
        // 漏了这一步时，王会「跳过去再跳回来」反复吃同一颗子：
        // 每层递归都认为还能吃，递归没有终点，最后 StackOverflowError
        // 把整个 App 带走（用户看到的是「玩着玩着就退出了」）。
        // 兵不会暴露这个问题 —— 兵只能往前跳，回不了头，天然终止；
        // 所以这个 bug 只在**有王**的局里出现，而且往往要下到中盘才碰得上。
        val dr = to / N - from / N
        val dc = to % N - from % N
        if (Math.abs(dr) == 2) {
            board[(from / N + dr / 2) * N + (from % N + dc / 2)] = EMPTY
        }

        val next = capturesFrom(to)

        if (!promoted && next.isNotEmpty()) {
            for (t in next) {
                collectSequences(to, t, path + t, out)
            }
        } else {
            out.add(path)
        }
        saved.copyInto(board)
    }

    private fun applySeq(seq: IntArray) {
        val v = board[seq[0]]
        board[seq[0]] = EMPTY
        var cur = seq[0]
        for (k in 1 until seq.size) {
            val to = seq[k]
            val dr = to / N - cur / N
            val dc = to % N - cur % N
            if (Math.abs(dr) == 2) {
                board[(cur / N + dr / 2) * N + (cur % N + dc / 2)] = EMPTY
            }
            board[to] = v
            cur = to
        }
        val row = cur / N
        if (v == RED_MAN && row == 0) board[cur] = RED_KING
        else if (v == BLUE_MAN && row == N - 1) board[cur] = BLUE_KING
    }

    /**
     * @param level 0 简单 / 1 普通 / 2 困难
     * @return 着法序列；没得走返回空数组
     */
    fun aiMove(level: Int, side: Int = turn): IntArray {
        if (isOver) return IntArray(0)
        // allSequences() 读的是 turn 字段，不是参数 ——
        // 先把两者对齐，否则一旦调用方传了别的阵营，AI 会替对手想棋。
        turn = side
        val seqs = allSequences()
        if (seqs.isEmpty()) return IntArray(0)

        if (level == 0) {
            // 简单档：优先吃子，其次随机 —— 会漏掉两步后的反击
            val caps = seqs.filter { it.size > 2 || isJumpSeq(it) }
            val pool = if (caps.isNotEmpty()) caps else seqs
            return pool[rng.nextInt(pool.size)]
        }

        val depth = if (level == 1) 3 else 5
        budget = NODE_BUDGET
        var best = seqs[0]
        var bestScore = Int.MIN_VALUE
        var alpha = Int.MIN_VALUE + 1
        val ordered = seqs.sortedByDescending { captureValue(it) }
        val me = side

        for (s in ordered) {
            val saved = board.copyOf()
            applySeq(s)
            val score = search(depth - 1, alpha, Int.MAX_VALUE, -me, me)
            saved.copyInto(board)
            if (score > bestScore) {
                bestScore = score
                best = s
            }
            if (score > alpha) alpha = score
        }
        return best
    }

    private fun isJumpSeq(s: IntArray): Boolean {
        if (s.size < 2) return false
        return Math.abs(s[1] / N - s[0] / N) == 2
    }

    private fun captureValue(s: IntArray): Int {
        var n = 0
        for (k in 1 until s.size) {
            if (Math.abs(s[k] / N - s[k - 1] / N) == 2) n++
        }
        return n * 100
    }

    private var budget = 0

    private fun search(depth: Int, alpha0: Int, beta0: Int, side: Int, me: Int): Int {
        if (budget <= 0) return evaluate(me)
        budget--
        if (depth <= 0) return evaluate(me)

        // 搜索内部临时把 turn 当作 side 用
        val savedTurn = turn
        turn = side
        val seqs = allSequences()
        turn = savedTurn

        if (seqs.isEmpty()) return if (side == me) -500_000 else 500_000

        var alpha = alpha0
        var beta = beta0
        val ordered = seqs.sortedByDescending { captureValue(it) }

        if (side == me) {
            var value = Int.MIN_VALUE + 1
            for (s in ordered) {
                val saved = board.copyOf()
                applySeq(s)
                val child = search(depth - 1, alpha, beta, -side, me)
                saved.copyInto(board)
                if (child > value) value = child
                if (value > alpha) alpha = value
                if (alpha >= beta) break
            }
            return value
        } else {
            var value = Int.MAX_VALUE
            for (s in ordered) {
                val saved = board.copyOf()
                applySeq(s)
                val child = search(depth - 1, alpha, beta, -side, me)
                saved.copyInto(board)
                if (child < value) value = child
                if (value < beta) beta = value
                if (alpha >= beta) break
            }
            return value
        }
    }

    private fun evaluate(me: Int): Int {
        var s = 0
        for (v in board) {
            if (v == 0) continue
            val w = if (isKing(v)) 300 else 100
            s += if (sideOf(v) == me) w else -w
        }
        // 兵往前推有威胁，给一点推进分。
        // **必须相对于 me**：上面那圈棋子分是 me 视角的，
        // 这里如果写成"红方推进加分"的绝对口径，轮到蓝方估值时符号就反了 ——
        // 蓝方 AI 会把"自己往前推"当成坏事。
        for (i in board.indices) {
            val v = board[i]
            val advance = when (v) {
                RED_MAN -> N - 1 - i / N
                BLUE_MAN -> i / N
                else -> 0
            }
            if (advance == 0) continue
            s += if (sideOf(v) == me) advance * 2 else -advance * 2
        }
        return s
    }

    // ---------- 存档 ----------

    /** `turn|winner|draw|plies|forced|64 位数字` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(winner).append('|')
        sb.append(if (draw) 1 else 0).append('|').append(plies).append('|')
        sb.append(forcedFrom).append('|')
        for (v in board) sb.append(chOf(v))
        return sb.toString()
    }

    private fun chOf(v: Int): Char = when (v) {
        EMPTY -> '0'
        RED_MAN -> '1'
        RED_KING -> '2'
        BLUE_MAN -> '3'
        BLUE_KING -> '4'
        else -> '0'
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 6) return false
        val t = p[0].toIntOrNull() ?: return false
        val w = p[1].toIntOrNull() ?: return false
        val d = p[2] == "1"
        val pl = p[3].toIntOrNull() ?: return false
        val forced = p[4].toIntOrNull() ?: return false
        if (t != RED && t != BLUE) return false
        if (w != 0 && w != RED && w != BLUE) return false
        if (pl < 0) return false

        val cells = p[5]
        if (cells.length != N * N) return false
        val parsed = IntArray(N * N)
        for ((i, ch) in cells.withIndex()) {
            parsed[i] = when (ch) {
                '0' -> EMPTY
                '1' -> RED_MAN
                '2' -> RED_KING
                '3' -> BLUE_MAN
                '4' -> BLUE_KING
                else -> return false
            }
        }
        var nr = 0
        var nb = 0
        for (v in parsed) {
            if (v > 0) nr++ else if (v < 0) nb++
        }
        // 双方都还有子，否则就是已经结束的局面
        if (nr == 0 || nb == 0) return false

        parsed.copyInto(board)
        turn = t
        winner = w
        draw = d
        plies = pl
        forcedFrom = if (forced in board.indices) forced else -1
        return true
    }
}
