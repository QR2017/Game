package com.qr2017.game.xiangqi

import kotlin.random.Random

/**
 * 中国象棋规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 9 列 × 10 行，`board[r * 9 + c]`，**r = 0 是最上面一行（黑方底线）**。
 * 红方在下（r = 9），往上走（r 减小）。
 *
 * 棋子带符号编码：正数红、负数黑，绝对值是兵种。换边只要取负。
 *
 * ## 六个兵种的特殊规则（每条都写过测试）
 *
 * 1. **帅/将**：一步直走，只能在九宫内（列 3~5，红 r 7~9 / 黑 r 0~2）。
 * 2. **仕/士**：一步斜走，只能在九宫内。
 * 3. **相/象**：两步斜走，**不能过河**，且"塞象眼"（中间点有子）走不了。
 * 4. **马**：直一斜一，**蹩马腿**（直一那格有子）走不了。
 * 5. **车**：直线任意距离。
 * 6. **炮**：走同车；**吃子必须隔一个"炮架"**，且只隔一个。
 * 7. **兵/卒**：只能向前一步；**过河后可以横走**，永不后退。
 *
 * ## 飞将
 *
 * 两帅同列且中间无子 = 双方"见面"，规则上等于被对方帅攻击。
 * 所以把它并进 [isInCheck]：走成"见面"的着法就是非法着法，
 * 不用在别处单独处理。
 *
 * ## 困毙也是输
 *
 * 中国象棋没有"逼和"：轮到走棋却无子可走，就是输（不管是不是被将军）。
 * 这和国际象棋相反，是**最容易写错**的一条。
 */
class Xiangqi(private val rng: Random = Random.Default) {

    companion object {
        const val COLS = 9
        const val ROWS = 10
        const val CELLS = COLS * ROWS

        const val EMPTY = 0

        /** 红方（下方）。黑方就是它的相反数。 */
        const val RED = 1
        const val BLACK = -1

        // 兵种
        const val KING = 1
        const val ADVISOR = 2
        const val ELEPHANT = 3
        const val HORSE = 4
        const val CHARIOT = 5
        const val CANNON = 6
        const val PAWN = 7

        /** 一次思考最多展开多少节点，整次思考共享。 */
        private const val NODE_BUDGET = 15_000

        /** 连续这么久没有吃子就判和，防止无意义磨棋。 */
        private const val DRAW_PLIES = 120

        /** 同一局面出现这么多次判和。 */
        private const val REPEAT_LIMIT = 3

        private const val MATE = 1_000_000

        private val DR = intArrayOf(-1, 1, 0, 0)
        private val DC = intArrayOf(0, 0, -1, 1)

        private val DIAG_R = intArrayOf(-1, -1, 1, 1)
        private val DIAG_C = intArrayOf(-1, 1, -1, 1)

        private val HORSE_R = intArrayOf(1, 1, -1, -1, 2, 2, -2, -2)
        private val HORSE_C = intArrayOf(2, -2, 2, -2, 1, -1, 1, -1)

        /** 兵种价值。AI 估值和着法排序都用这张表。 */
        private val VAL = intArrayOf(0, 10_000, 200, 200, 400, 900, 450, 100)

        /** 战力对应汉字。**不要叫 nameOf** —— 会和成员函数撞名递归。 */
        private fun charOf(t: Int, red: Boolean): String = when (t) {
            KING -> if (red) "帅" else "将"
            ADVISOR -> if (red) "仕" else "士"
            ELEPHANT -> if (red) "相" else "象"
            HORSE -> "马"
            CHARIOT -> "车"
            CANNON -> if (red) "炮" else "砲"
            PAWN -> if (red) "兵" else "卒"
            else -> ""
        }
    }

    val board = IntArray(CELLS)

    var turn = RED

    /** 0 未结束，否则是赢的一方。 */
    var winner = 0
        private set

    /**
     * 「自由走子」：不检查送将/对脸。
     *
     * ## 为什么要有这个开关
     *
     * 正式规则里走着必须解将、两帅不能对脸。但**两人同屏**是朋友之间随手下一盘，
     * 玩家要的是「我想走哪就走哪，走坏了自己承担」—— 用户 2026-12-15 报的就是
     * 「被将军时强制走解将，没有自主性」。
     *
     * 所以给一个显式开关，而**不是**直接把规则改松：单人对 AI 必须严格
     * （否则 AI 会走出送将的棋，玩家会认为 AI 坏了），默认也保持严格。
     * 打开后吃将即胜（[move] 里的王被吃判定），不会出现「将没了棋还在下」。
     */
    var freeMove = false

    var draw = false
        private set

    var plies = 0
        private set

    /** 距离上次吃子过了多少步，用来判和。 */
    private var quietPlies = 0
    val quiet: Int get() = quietPlies

    /** 出现过的局面，用来判重复。只在真实对局里记，搜索里不记。 */
    private val history = ArrayList<String>(64)

    val isOver: Boolean get() = winner != 0 || draw

    init {
        reset()
    }

    fun reset() {
        board.fill(EMPTY)
        // 黑方（上）：底线 r = 0
        setRow(0, BLACK)
        board[2 * COLS + 1] = BLACK * CANNON
        board[2 * COLS + 7] = BLACK * CANNON
        for (c in intArrayOf(0, 2, 4, 6, 8)) board[3 * COLS + c] = BLACK * PAWN

        // 红方（下）：底线 r = 9
        setRow(9, RED)
        board[7 * COLS + 1] = RED * CANNON
        board[7 * COLS + 7] = RED * CANNON
        for (c in intArrayOf(0, 2, 4, 6, 8)) board[6 * COLS + c] = RED * PAWN

        turn = RED
        winner = 0
        draw = false
        plies = 0
        quietPlies = 0
        history.clear()
        history.add(positionKey())
    }

    /** 底线一排：车马象士将士象马车。 */
    private fun setRow(r: Int, side: Int) {
        val back = intArrayOf(
            CHARIOT, HORSE, ELEPHANT, ADVISOR, KING, ADVISOR, ELEPHANT, HORSE, CHARIOT
        )
        for (c in 0 until COLS) board[r * COLS + c] = back[c] * side
    }

    // ---------- 基础查询 ----------

    fun inBoard(r: Int, c: Int): Boolean = r in 0 until ROWS && c in 0 until COLS

    fun at(r: Int, c: Int): Int = if (inBoard(r, c)) board[r * COLS + c] else 0

    fun at(idx: Int): Int = if (idx in board.indices) board[idx] else 0

    fun sideOf(v: Int): Int = if (v > 0) RED else if (v < 0) BLACK else 0

    fun typeOf(v: Int): Int = if (v < 0) -v else v

    fun nameOf(v: Int): String =
        if (v == 0) "" else charOf(typeOf(v), v > 0)

    fun findKing(side: Int): Int {
        val target = KING * side
        for (i in board.indices) if (board[i] == target) return i
        return -1
    }

    /** 九宫：列永远 3~5，行看阵营。 */
    fun inPalace(side: Int, r: Int, c: Int): Boolean {
        if (r !in 0 until ROWS || c !in 3..5) return false
        return if (side == RED) r in 7..9 else r in 0..2
    }

    /** 红方这边是 r >= 5。 */
    fun ownHalf(side: Int, r: Int): Boolean =
        if (side == RED) r >= 5 else r <= 4

    private fun canLand(side: Int, r: Int, c: Int): Boolean {
        if (!inBoard(r, c)) return false
        val v = board[r * COLS + c]
        return v == EMPTY || sideOf(v) != side
    }

    // ---------- 着法 ----------

    /** 当前行的所有**合法**着法（已滤掉送将、飞将）。编码 `from * 90 + to`。 */
    fun legalMoves(): IntArray {
        if (isOver) return IntArray(0)
        val pseudo = ArrayList<Int>(64)
        for (i in board.indices) {
            val v = board[i]
            if (v == 0 || sideOf(v) != turn) continue
            genPseudo(i, pseudo)
        }
        if (pseudo.isEmpty()) return IntArray(0)
        // 自由走子：几何合法即可，不再过滤送将/对脸
        if (freeMove) return pseudo.toIntArray()

        val out = ArrayList<Int>(pseudo.size)
        for (m in pseudo) {
            val from = m / CELLS
            val to = m % CELLS
            val moving = board[from]
            val cap = board[to]
            board[to] = moving
            board[from] = EMPTY
            val safe = !isInCheck(turn)
            board[from] = moving
            board[to] = cap
            if (safe) out.add(m)
        }
        return out.toIntArray()
    }

    /** 某个位置的棋子能去哪儿（已滤合法性）。UI 靠它显示落点。 */
    fun targetsFrom(idx: Int): IntArray {
        if (isOver) return IntArray(0)
        if (idx !in board.indices) return IntArray(0)
        val v = board[idx]
        if (v == 0 || sideOf(v) != turn) return IntArray(0)
        val pseudo = ArrayList<Int>(16)
        genPseudo(idx, pseudo)
        // **提前返回也要解编码**：`genPseudo` 装的是 `from * CELLS + to`，
        // 而本方法对外承诺的是**格子号**（UI 拿它去画落点）。
        // 第一版直接把 pseudo 返回，等于给 UI 一堆 5000 多的越界下标 ——
        // 界面一个落点都画不出来，看起来像"自由走子模式下点哪儿都没反应"。
        if (freeMove) return pseudo.map { it % CELLS }.toIntArray()
        val out = ArrayList<Int>(pseudo.size)
        for (m in pseudo) {
            val to = m % CELLS
            val cap = board[to]
            board[to] = v
            board[idx] = EMPTY
            val safe = !isInCheck(turn)
            board[idx] = v
            board[to] = cap
            if (safe) out.add(to)
        }
        return out.toIntArray()
    }

    private fun genPseudo(from: Int, out: MutableList<Int>) {
        val v = board[from]
        if (v == 0) return
        val side = sideOf(v)
        val r = from / COLS
        val c = from % COLS

        when (typeOf(v)) {
            KING -> {
                for (d in 0 until 4) {
                    val nr = r + DR[d]
                    val nc = c + DC[d]
                    if (!inPalace(side, nr, nc)) continue
                    if (!canLand(side, nr, nc)) continue
                    out.add(from * CELLS + nr * COLS + nc)
                }
            }

            ADVISOR -> {
                for (k in 0 until 4) {
                    val nr = r + DIAG_R[k]
                    val nc = c + DIAG_C[k]
                    if (!inPalace(side, nr, nc)) continue
                    if (!canLand(side, nr, nc)) continue
                    out.add(from * CELLS + nr * COLS + nc)
                }
            }

            ELEPHANT -> {
                for (k in 0 until 4) {
                    val nr = r + DIAG_R[k] * 2
                    val nc = c + DIAG_C[k] * 2
                    if (!inBoard(nr, nc)) continue
                    // 不能过河
                    if (!ownHalf(side, nr)) continue
                    // 塞象眼：中间那一格
                    if (board[(r + DIAG_R[k]) * COLS + (c + DIAG_C[k])] != EMPTY) continue
                    if (!canLand(side, nr, nc)) continue
                    out.add(from * CELLS + nr * COLS + nc)
                }
            }

            HORSE -> {
                for (k in 0 until 8) {
                    val nr = r + HORSE_R[k]
                    val nc = c + HORSE_C[k]
                    if (!inBoard(nr, nc)) continue
                    // 蹩马腿：直一那一格
                    val lr = r + (if (Math.abs(HORSE_R[k]) == 2) HORSE_R[k] / 2 else 0)
                    val lc = c + (if (Math.abs(HORSE_C[k]) == 2) HORSE_C[k] / 2 else 0)
                    if (board[lr * COLS + lc] != EMPTY) continue
                    if (!canLand(side, nr, nc)) continue
                    out.add(from * CELLS + nr * COLS + nc)
                }
            }

            CHARIOT -> {
                for (d in 0 until 4) {
                    var nr = r + DR[d]
                    var nc = c + DC[d]
                    while (inBoard(nr, nc)) {
                        val t = board[nr * COLS + nc]
                        if (t == EMPTY) {
                            out.add(from * CELLS + nr * COLS + nc)
                        } else {
                            if (sideOf(t) != side) out.add(from * CELLS + nr * COLS + nc)
                            break
                        }
                        nr += DR[d]
                        nc += DC[d]
                    }
                }
            }

            CANNON -> {
                for (d in 0 until 4) {
                    var nr = r + DR[d]
                    var nc = c + DC[d]
                    var screen = false
                    while (inBoard(nr, nc)) {
                        val t = board[nr * COLS + nc]
                        if (!screen) {
                            if (t == EMPTY) {
                                out.add(from * CELLS + nr * COLS + nc)
                            } else {
                                screen = true
                            }
                        } else if (t != EMPTY) {
                            // 炮架之后的第一个子：是敌子才能吃，然后本方向结束
                            if (sideOf(t) != side) out.add(from * CELLS + nr * COLS + nc)
                            break
                        }
                        nr += DR[d]
                        nc += DC[d]
                    }
                }
            }

            PAWN -> {
                val fwd = if (side == RED) -1 else 1
                val nr = r + fwd
                if (inBoard(nr, c) && canLand(side, nr, c)) {
                    out.add(from * CELLS + nr * COLS + c)
                }
                // 过河才能横走
                val crossed = if (side == RED) r <= 4 else r >= 5
                if (crossed) {
                    for (dc in intArrayOf(-1, 1)) {
                        val nc = c + dc
                        if (inBoard(r, nc) && canLand(side, r, nc)) {
                            out.add(from * CELLS + r * COLS + nc)
                        }
                    }
                }
            }
        }
    }

    // ---------- 将军判定 ----------

    /** 这一方是否被将军（含"两帅见面"）。 */
    fun isInCheck(side: Int): Boolean {
        val k = findKing(side)
        if (k < 0) return true
        if (isAttacked(k / COLS, k % COLS, -side)) return true
        return kingsFacing()
    }

    /** 两帅同列且中间无子。 */
    fun kingsFacing(): Boolean {
        val rk = findKing(RED)
        val bk = findKing(BLACK)
        if (rk < 0 || bk < 0) return false
        if (rk % COLS != bk % COLS) return false
        val file = rk % COLS
        val lo = minOf(rk / COLS, bk / COLS)
        val hi = maxOf(rk / COLS, bk / COLS)
        for (r in lo + 1 until hi) {
            if (board[r * COLS + file] != EMPTY) return false
        }
        return true
    }

    /**
     * (r,c) 是否被 [by] 攻击。**只用于判帅的安全**，所以不必处理仕、相
     * （它们永远够不到对方九宫里的帅 —— 仕出不了九宫，相过不了河）。
     */
    private fun isAttacked(r: Int, c: Int, by: Int): Boolean {
        // 车、帅：四方向射线
        for (d in 0 until 4) {
            var nr = r + DR[d]
            var nc = c + DC[d]
            var dist = 1
            while (inBoard(nr, nc)) {
                val v = board[nr * COLS + nc]
                if (v != 0) {
                    if (sideOf(v) == by) {
                        val t = typeOf(v)
                        if (t == CHARIOT) return true
                        // 帅贴身一格能吃
                        if (t == KING && dist == 1) return true
                    }
                    break
                }
                nr += DR[d]
                nc += DC[d]
                dist++
            }
        }

        // 炮：必须有且只有一个炮架
        for (d in 0 until 4) {
            var nr = r + DR[d]
            var nc = c + DC[d]
            var screen = false
            while (inBoard(nr, nc)) {
                val v = board[nr * COLS + nc]
                if (v != 0) {
                    if (!screen) {
                        screen = true
                    } else {
                        if (sideOf(v) == by && typeOf(v) == CANNON) return true
                        break
                    }
                }
                nr += DR[d]
                nc += DC[d]
            }
        }

        // 马：从马的位置反推马腿
        for (k in 0 until 8) {
            val hr = r + HORSE_R[k]
            val hc = c + HORSE_C[k]
            if (!inBoard(hr, hc)) continue
            val v = board[hr * COLS + hc]
            if (v == 0 || sideOf(v) != by || typeOf(v) != HORSE) continue
            val dr = r - hr
            val dc = c - hc
            val lr = hr + (if (Math.abs(dr) == 2) dr / 2 else 0)
            val lc = hc + (if (Math.abs(dc) == 2) dc / 2 else 0)
            if (board[lr * COLS + lc] == EMPTY) return true
        }

        // 兵/卒
        if (by == RED) {
            // 红兵向上吃，所以在下面一格
            if (r + 1 < ROWS && board[(r + 1) * COLS + c] == RED * PAWN) return true
            // 过河后横吃（红兵过河 = 所在行 <= 4）
            if (r <= 4) {
                for (dc in intArrayOf(-1, 1)) {
                    val nc = c + dc
                    if (!inBoard(r, nc)) continue
                    if (board[r * COLS + nc] == RED * PAWN) return true
                }
            }
        } else {
            if (r - 1 >= 0 && board[(r - 1) * COLS + c] == BLACK * PAWN) return true
            if (r >= 5) {
                for (dc in intArrayOf(-1, 1)) {
                    val nc = c + dc
                    if (!inBoard(r, nc)) continue
                    if (board[r * COLS + nc] == BLACK * PAWN) return true
                }
            }
        }

        return false
    }

    // ---------- 走棋 ----------

    /** 走一步。不合法返回 false。 */
    fun move(from: Int, to: Int): Boolean {
        if (isOver) return false
        if (from !in board.indices || to !in board.indices) return false
        val v = board[from]
        if (v == 0 || sideOf(v) != turn) return false
        val allowed = legalMoves()
        if (allowed.none { it == from * CELLS + to }) return false

        val cap = board[to]
        board[to] = v
        board[from] = EMPTY
        plies++
        if (cap != 0) quietPlies = 0 else quietPlies++

        // 自由走子模式下，吃掉对方的老将就是赢。
        //
        // 严格模式里这一步根本走不到 —— 送将的着法在 legalMoves() 就被滤掉了，
        // 帅永远不可能被吃。但放开之后必须在这里收口，否则会变成
        // 「帅被吃了棋还在继续下」，那比强制解将更让人困惑。
        if (freeMove && cap != 0 && typeOf(cap) == KING) {
            winner = sideOf(v)
            turn = -sideOf(v)
            return true
        }

        turn = -sideOf(v)

        history.add(positionKey())
        if (history.size > 60) history.removeAt(0)

        // 对方无子可走 = 输。**困毙也算输**，这是中国象棋和国际象棋的分歧点。
        if (legalMoves().isEmpty()) {
            winner = sideOf(v)
            return true
        }
        if (quietPlies >= DRAW_PLIES) {
            draw = true
            return true
        }
        if (repeated()) draw = true
        return true
    }

    private fun repeated(): Boolean {
        val last = history.lastOrNull() ?: return false
        var n = 0
        for (k in history) if (k == last) n++
        return n >= REPEAT_LIMIT
    }

    private fun positionKey(): String {
        val sb = StringBuilder(CELLS + 2)
        sb.append(if (turn == RED) 'r' else 'b')
        for (v in board) {
            sb.append(
                when {
                    v == EMPTY -> '0'
                    v > 0 -> ('A' + typeOf(v) - 1)
                    else -> ('a' + typeOf(v) - 1)
                }
            )
        }
        return sb.toString()
    }

    fun count(side: Int): Int {
        var n = 0
        for (v in board) if (v != 0 && sideOf(v) == side) n++
        return n
    }

    // ---------- AI ----------

    private var budget = 0

    /**
     * @param level 0 简单 / 1 普通 / 2 困难
     * @param side  谁在下
     * @return 着法编码；无着可走返回 -1
     */
    fun aiMove(level: Int, side: Int = turn): Int {
        if (isOver) return -1
        // legalMoves() 读的是 turn，先对齐
        val saved = turn
        turn = side
        val moves = legalMoves()
        turn = saved
        if (moves.isEmpty()) return -1

        return when (level) {
            0 -> pickEasy(moves, side)
            1 -> pickSearch(moves, 3, side)
            else -> pickSearch(moves, 4, side)
        }
    }

    /**
     * 简单档：每个着法只看一步，然后**在接近最好的几个里随机挑**。
     *
     * 不纯随机（那不像下棋），也不总挑最好（那就不简单了）。
     * 差距 40 分以内都算"差不多好"，这让简单档偶尔会看漏一个子。
     */
    private fun pickEasy(moves: IntArray, side: Int): Int {
        val saved = turn
        turn = side
        val scored = ArrayList<Pair<Int, Int>>(moves.size)
        for (m in moves) {
            val cap = makeMove(m)
            val s = -evaluate(turn)
            undoMove(m, cap)
            scored.add(m to s)
        }
        turn = saved

        val best = scored.maxOf { it.second }
        val pool = scored.filter { it.second >= best - 40 }
        return pool[rng.nextInt(pool.size)].first
    }

    private fun pickSearch(moves: IntArray, depth: Int, side: Int): Int {
        budget = NODE_BUDGET
        val saved = turn
        turn = side

        val ordered = orderMoves(moves)
        var best = ordered[0]
        var alpha = Int.MIN_VALUE + 1
        for (m in ordered) {
            val cap = makeMove(m)
            val s = -search(depth - 1, Int.MIN_VALUE + 1, -alpha)
            undoMove(m, cap)
            if (s > alpha) {
                alpha = s
                best = m
            }
        }
        turn = saved
        // best 必须是 side 的着法；若 turn 被搜索弄乱过，这里已经还原
        return best
    }

    /** 增删式落子。返回被吃的子（0 = 空位）。 */
    private fun makeMove(m: Int): Int {
        val from = m / CELLS
        val to = m % CELLS
        val cap = board[to]
        board[to] = board[from]
        board[from] = EMPTY
        turn = -turn
        return cap
    }

    private fun undoMove(m: Int, cap: Int) {
        val from = m / CELLS
        val to = m % CELLS
        board[from] = board[to]
        board[to] = cap
        turn = -turn
    }

    /**
     * 负极大值搜索。返回值以**当前行棋方**的视角计分。
     *
     * 无子可走直接返回"输"，且离得越近分数越接近 -MATE ——
     * 这样 AI 会优先选"三步将死"而不是"拖到十步"。
     */
    private fun search(depth: Int, alpha0: Int, beta0: Int): Int {
        if (budget-- <= 0) return evaluate(turn)

        val moves = legalMoves()
        // 无子可走 = 输。**剩余深度越大说明离根越近、将死越快**，
        // 所以用 `-MATE + depth`：深度 4 得 -999996，深度 1 得 -999999。
        // 写成 `-MATE + (8 - depth)` 会让"拖十步才将死"比"三步将死"分更高，
        // AI 就会故意磨棋。
        if (moves.isEmpty()) return -MATE + depth
        if (depth <= 0) return evaluate(turn)

        val ordered = orderMoves(moves)
        var alpha = alpha0
        for (m in ordered) {
            val cap = makeMove(m)
            val s = -search(depth - 1, -beta0, -alpha)
            undoMove(m, cap)
            if (s > alpha) alpha = s
            if (alpha >= beta0) break
        }
        return alpha
    }

    private fun orderMoves(moves: IntArray): IntArray {
        // 吃大子的先搜，能显著提高剪枝率
        return moves.sortedByDescending {
            val v = board[it % CELLS]
            if (v == 0) 0 else VAL[typeOf(v)]
        }.toIntArray()
    }

    /** 局面估值，以 [side] 视角。 */
    private fun evaluate(side: Int): Int {
        var s = 0
        for (i in board.indices) {
            val v = board[i]
            if (v == 0) continue
            val t = typeOf(v)
            var w = VAL[t]
            if (t == PAWN) {
                // 过河兵值钱得多：能横走、能威胁九宫
                val r = i / COLS
                val crossed = if (v > 0) r <= 4 else r >= 5
                if (crossed) w += 80
            }
            s += if (v > 0) w else -w
        }
        return if (side == RED) s else -s
    }

    // ---------- 存档 ----------

    /** `turn|winner|draw|plies|quiet|90 位棋子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(winner).append('|')
        sb.append(if (draw) 1 else 0).append('|').append(plies).append('|')
        sb.append(quietPlies).append('|')
        for (v in board) {
            sb.append(
                when {
                    v == EMPTY -> '0'
                    v > 0 -> ('A' + typeOf(v) - 1)
                    else -> ('a' + typeOf(v) - 1)
                }
            )
        }
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 6) return false
        val t = p[0].toIntOrNull() ?: return false
        val w = p[1].toIntOrNull() ?: return false
        val d = p[2] == "1"
        val pl = p[3].toIntOrNull() ?: return false
        val q = p[4].toIntOrNull() ?: return false
        if (t != RED && t != BLACK) return false
        if (w != 0 && w != RED && w != BLACK) return false
        if (pl < 0 || q < 0) return false

        val cells = p[5]
        if (cells.length != CELLS) return false
        val parsed = IntArray(CELLS)
        for ((i, ch) in cells.withIndex()) {
            parsed[i] = when {
                ch == '0' -> EMPTY
                ch in 'A'..'G' -> ch - 'A' + 1
                ch in 'a'..'g' -> -(ch - 'a' + 1)
                else -> return false
            }
        }
        // 两个帅必须都在，否则这盘已经结束了
        var rk = 0
        var bk = 0
        for (v in parsed) {
            if (v == KING) rk++
            if (v == -KING) bk++
        }
        if (rk != 1 || bk != 1) return false

        parsed.copyInto(board)
        turn = t
        winner = w
        draw = d
        plies = pl
        quietPlies = q
        history.clear()
        history.add(positionKey())
        return true
    }
}
