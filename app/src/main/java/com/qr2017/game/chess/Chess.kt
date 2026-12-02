package com.qr2017.game.chess

import kotlin.random.Random

/**
 * 国际象棋规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 8×8，`board[r * 8 + c]`，**r = 0 是最上面一行（黑方底线）**。
 * 白方在下（r = 7），往上走（r 减小）。
 *
 * 棋子带符号编码：正数白、负数黑，绝对值是兵种。换边取负。
 *
 * ## 跟中国象棋最容易混淆的三条（都相反）
 *
 * 1. **没有"逼和"这回事，正好反过来**：轮到你走却无子可走 = **和棋**（stalemate）。
 *    中国象棋里同样的情况是**输**。这两条写反了不会有任何报错，只会让人觉得"AI 傻了"。
 * 2. **兵可以升变**，走到对方底线变成后/车/马/象。
 * 3. **长将判和**：同一局面出现三次就是和棋，不是谁输。
 *
 * ## 三条特殊着法
 *
 * - **王车易位**：王横走两格，车跳到王的另一侧。需要权利还在、中间无子、且**王不经过被攻击的格子**。
 *   这条最容易漏的是"王走过的两格都不能被攻击"（不只是终点）。
 * - **吃过路兵**：对方的兵刚走两格停在你的兵旁边，你可以吃掉它 —— 吃的是它**路过的**那一格。
 *   只有**紧接着的这一步**能这么吃，过一手就失效。
 * - **升变**：兵到底线必须变，默认变后（AI 和玩家都是），因为变后几乎总是最优。
 */
class Chess(private val rng: Random = Random.Default) {

    companion object {
        const val COLS = 8
        const val ROWS = 8
        const val CELLS = 64

        const val EMPTY = 0

        /** 白方（下方）。黑方是相反数。 */
        const val WHITE = 1
        const val BLACK = -1

        // 兵种
        const val PAWN = 1
        const val KNIGHT = 2
        const val BISHOP = 3
        const val ROOK = 4
        const val QUEEN = 5
        const val KING = 6

        // 易位权利位
        private const val CR_WK = 1
        private const val CR_WQ = 2
        private const val CR_BK = 4
        private const val CR_BQ = 8

        /** 一次思考最多展开多少节点。 */
        private const val NODE_BUDGET = 20_000

        /** 50 回合（100 步）没有吃子也没有兵动，判和。 */
        private const val DRAW_PLIES = 100

        /** 同一局面出现这么多次判和。 */
        private const val REPEAT_LIMIT = 3

        private const val MATE = 1_000_000

        private val DR = intArrayOf(-1, 1, 0, 0)
        private val DC = intArrayOf(0, 0, -1, 1)

        private val DIAG_R = intArrayOf(-1, -1, 1, 1)
        private val DIAG_C = intArrayOf(-1, 1, -1, 1)

        private val HORSE_R = intArrayOf(1, 1, -1, -1, 2, 2, -2, -2)
        private val HORSE_C = intArrayOf(2, -2, 2, -2, 1, -1, 1, -1)

        /** 兵种价值。**后值 900，别写成 9** —— 和别的子放在一个量纲上估值才准。 */
        private val VAL = intArrayOf(0, 100, 320, 330, 500, 900, 20_000)

        /** 汉字。**不要叫 nameOf** —— 会和成员函数撞名递归（斗兽棋踩过）。 */
        private fun charOf(t: Int, white: Boolean): String = when (t) {
            PAWN -> if (white) "兵" else "卒"
            KNIGHT -> "马"
            BISHOP -> if (white) "象" else "相"
            ROOK -> "车"
            QUEEN -> if (white) "后" else "皇"
            KING -> if (white) "王" else "帥"
            else -> ""
        }
    }

    val board = IntArray(CELLS)

    var turn = WHITE

    /** 0 未结束；否则是赢的一方（和棋时保持 0 且 [draw] 为 true）。 */
    var winner = 0
        private set

    var draw = false
        private set

    var plies = 0
        private set

    /** 易位权利位。动了王或对应的车就清掉。 */
    private var castling = 0

    /** 吃过路兵的目标格（那一格是空的，但可以按兵的吃法打过去）。-1 表示没有。 */
    private var epSquare = -1

    /** 距上次吃子或兵动过了多少步，用来判 50 回合和棋。 */
    private var halfmove = 0

    /** 出现过的局面，用来判重复。只在真实对局里记，搜索里不记。 */
    private val history = ArrayList<String>(64)

    val isOver: Boolean get() = winner != 0 || draw

    init {
        reset()
    }

    fun reset() {
        board.fill(EMPTY)
        val back = intArrayOf(ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK)
        for (c in 0 until COLS) {
            board[0 * COLS + c] = back[c] * BLACK
            board[1 * COLS + c] = PAWN * BLACK
            board[6 * COLS + c] = PAWN * WHITE
            board[7 * COLS + c] = back[c] * WHITE
        }
        turn = WHITE
        winner = 0
        draw = false
        plies = 0
        castling = CR_WK or CR_WQ or CR_BK or CR_BQ
        epSquare = -1
        halfmove = 0
        history.clear()
        history.add(positionKey())
    }

    // ---------- 基础查询 ----------

    fun inBoard(r: Int, c: Int): Boolean = r in 0 until ROWS && c in 0 until COLS

    fun at(idx: Int): Int = if (idx in board.indices) board[idx] else 0

    fun at(r: Int, c: Int): Int = if (inBoard(r, c)) board[r * COLS + c] else 0

    fun sideOf(v: Int): Int = if (v > 0) WHITE else if (v < 0) BLACK else 0

    fun typeOf(v: Int): Int = if (v < 0) -v else v

    fun nameOf(v: Int): String = if (v == 0) "" else charOf(typeOf(v), v > 0)

    fun findKing(side: Int): Int {
        val target = KING * side
        for (i in board.indices) if (board[i] == target) return i
        return -1
    }

    private fun canLand(idx: Int, side: Int): Boolean {
        val v = board[idx]
        return v == EMPTY || sideOf(v) != side
    }

    // ---------- 着法编码 ----------

    /*
     * 一个 Int 装下 from、to 和升变兵种：
     * `from * 4096 + to * 16 + promo`，promo 是 0 或兵种编号。
     * 用 16 而不是 8 对齐，是因为兵种编号最大 6，8 也够但 16 让位运算好读。
     */
    fun encode(from: Int, to: Int, promo: Int = 0): Int = from * 4096 + to * 16 + promo
    fun fromOf(m: Int): Int = m / 4096
    fun toOf(m: Int): Int = (m / 16) % 64
    fun promoOf(m: Int): Int = m % 16

    // ---------- 着法 ----------

    /** 当前行的所有**合法**着法（已滤掉送将）。 */
    fun legalMoves(): IntArray {
        if (isOver) return IntArray(0)
        val pseudo = ArrayList<Int>(64)
        for (i in board.indices) {
            val v = board[i]
            if (v == 0 || sideOf(v) != turn) continue
            genPseudo(i, pseudo)
        }
        if (pseudo.isEmpty()) return IntArray(0)

        val out = ArrayList<Int>(pseudo.size)
        for (m in pseudo) {
            // **必须成对**：试走之后一定要撤回。
            // 第一版只写了一半 —— 没有 undo，棋盘被逐条着法污染，
            // 后面每一条合法性判断都基于一个已经被改坏的盘面。
            //
            // 还要注意 `makeForSearch` 会把 turn 翻给对手：
            // 要判的是“**刚走的那一方**有没有把自己送将”，
            // 翻完之后的 `-turn` 才是刚走的一方。写成 `turn` 就变成
            // “对手是不是被我将军”，结果是所有将军着的着法全被判非法。
            val cap = makeForSearch(m)
            val safe = !isInCheck(-turn)
            undoForSearch(m, cap)
            if (safe) out.add(m)
        }
        return out.toIntArray()
    }

    /** 某个位置的子能去哪儿（已滤合法性）。UI 靠它显示落点。 */
    fun targetsFrom(idx: Int): IntArray {
        if (isOver || idx !in board.indices) return IntArray(0)
        val v = board[idx]
        if (v == 0 || sideOf(v) != turn) return IntArray(0)

        val pseudo = ArrayList<Int>(24)
        genPseudo(idx, pseudo)

        val out = ArrayList<Int>(pseudo.size)
        for (m in pseudo) {
            if (fromOf(m) != idx) continue
            // 同上：`makeForSearch` 翻过 turn，刚走的一方是 `-turn`。
            val cap = makeForSearch(m)
            val safe = !isInCheck(-turn)
            undoForSearch(m, cap)
            if (safe) out.add(toOf(m))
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
            PAWN -> genPawn(from, side, r, c, out)

            KNIGHT -> {
                for (k in 0 until 8) {
                    val nr = r + HORSE_R[k]
                    val nc = c + HORSE_C[k]
                    if (!inBoard(nr, nc)) continue
                    val to = nr * COLS + nc
                    if (canLand(to, side)) out.add(encode(from, to))
                }
            }

            BISHOP -> for (k in 0 until 4) slide(from, side, DIAG_R[k], DIAG_C[k], out)
            ROOK -> for (d in 0 until 4) slide(from, side, DR[d], DC[d], out)

            QUEEN -> {
                for (d in 0 until 4) slide(from, side, DR[d], DC[d], out)
                for (k in 0 until 4) slide(from, side, DIAG_R[k], DIAG_C[k], out)
            }

            KING -> {
                for (d in 0 until 4) {
                    val nr = r + DR[d]
                    val nc = c + DC[d]
                    if (!inBoard(nr, nc)) continue
                    val to = nr * COLS + nc
                    if (canLand(to, side)) out.add(encode(from, to))
                }
                for (k in 0 until 4) {
                    val nr = r + DIAG_R[k]
                    val nc = c + DIAG_C[k]
                    if (!inBoard(nr, nc)) continue
                    val to = nr * COLS + nc
                    if (canLand(to, side)) out.add(encode(from, to))
                }
                genCastling(side, r, c, out)
            }
        }
    }

    private fun slide(from: Int, side: Int, dr: Int, dc: Int, out: MutableList<Int>) {
        var r = from / COLS + dr
        var c = from % COLS + dc
        while (inBoard(r, c)) {
            val to = r * COLS + c
            val t = board[to]
            if (t == EMPTY) {
                out.add(encode(from, to))
            } else {
                if (sideOf(t) != side) out.add(encode(from, to))
                break
            }
            r += dr
            c += dc
        }
    }

    private fun genPawn(from: Int, side: Int, r: Int, c: Int, out: MutableList<Int>) {
        val fwd = if (side == WHITE) -1 else 1
        val startRow = if (side == WHITE) 6 else 1
        val promoRow = if (side == WHITE) 0 else 7

        // 直走一格
        val r1 = r + fwd
        if (inBoard(r1, c) && board[r1 * COLS + c] == EMPTY) {
            addPawnMove(from, r1 * COLS + c, promoRow, out)
            // 直走两格：必须起点行、且中间那格也空
            if (r == startRow) {
                val r2 = r + fwd * 2
                if (inBoard(r2, c) && board[r2 * COLS + c] == EMPTY) {
                    out.add(encode(from, r2 * COLS + c))
                }
            }
        }

        // 斜吃
        for (dc in intArrayOf(-1, 1)) {
            val nc = c + dc
            if (!inBoard(r1, nc)) continue
            val to = r1 * COLS + nc
            val t = board[to]
            if (t != EMPTY && sideOf(t) != side) {
                addPawnMove(from, to, promoRow, out)
            } else if (t == EMPTY && to == epSquare && !inSearch) {
                // 吃过路兵：目标格是空的，吃的是它旁边那颗子（在 make 里处理）。
                // **搜索里不生成**：`epSquare` 在递归中不会被逐层更新，
                // 带一层台阶的快照又很容易漏，干脆在搜索里放弃这步棋。
                // 真实对局走 `move()` → `applyMove()`，那里的吃过路兵是完整实现的。
                out.add(encode(from, to))
            }
        }
    }

    private fun addPawnMove(from: Int, to: Int, promoRow: Int, out: MutableList<Int>) {
        if (to / COLS == promoRow) {
            // 升变：四种可选，都生成（AI 会自己挑，通常选后）
            for (p in intArrayOf(QUEEN, ROOK, BISHOP, KNIGHT)) {
                out.add(encode(from, to, p))
            }
        } else {
            out.add(encode(from, to))
        }
    }

    /**
     * 王车易位。
     *
     * 三个条件必须**同时**满足，漏一个就会走出"穿墙易位"：
     * 1. 权利还在（王和那个车都没动过）
     * 2. 王和车之间一个子都没有
     * 3. **王不能在被将状态，也不能经过或落到被攻击的格子** ——
     *    很多人只检查了终点，于是王能从将军里"易位逃跑"。
     */
    private fun genCastling(side: Int, r: Int, c: Int, out: MutableList<Int>) {
        // 搜索里不生成易位：易位权利需要随每次落子更新，
        // 而搜索为省开销从不维护它 → 王走开又走回来还能"易位"，
        // 而那个位置的车早就没了。宁少不多。
        if (inSearch) return
        val homeRow = if (side == WHITE) 7 else 0
        if (r != homeRow || c != 4) return
        if (isInCheck(side)) return

        val kSide = if (side == WHITE) CR_WK else CR_BK
        val qSide = if (side == WHITE) CR_WQ else CR_BQ

        // 王翼：f、g 两格必须空，且王要经过 f
        if (castling and kSide != 0) {
            if (board[homeRow * COLS + 5] == EMPTY && board[homeRow * COLS + 6] == EMPTY) {
                if (board[homeRow * COLS + 7] == ROOK * side) {
                    if (!isAttacked(homeRow, 5, -side)) {
                        out.add(encode(r * COLS + c, homeRow * COLS + 6))
                    }
                }
            }
        }

        // 后翼：b、c、d 三格必须空，且王要经过 d
        if (castling and qSide != 0) {
            if (board[homeRow * COLS + 1] == EMPTY &&
                board[homeRow * COLS + 2] == EMPTY &&
                board[homeRow * COLS + 3] == EMPTY
            ) {
                if (board[homeRow * COLS + 0] == ROOK * side) {
                    if (!isAttacked(homeRow, 3, -side)) {
                        out.add(encode(r * COLS + c, homeRow * COLS + 2))
                    }
                }
            }
        }
    }

    // ---------- 将军判定 ----------

    fun isInCheck(side: Int): Boolean {
        val k = findKing(side)
        if (k < 0) return true
        return isAttacked(k / COLS, k % COLS, -side)
    }

    /** (r,c) 是否被 [by] 攻击。 */
    private fun isAttacked(r: Int, c: Int, by: Int): Boolean {
        // 兵：白兵向上吃，所以白兵在下面一格
        val pawnRow = if (by == WHITE) r + 1 else r - 1
        if (pawnRow in 0 until ROWS) {
            for (dc in intArrayOf(-1, 1)) {
                val nc = c + dc
                if (nc !in 0 until COLS) continue
                if (board[pawnRow * COLS + nc] == PAWN * by) return true
            }
        }

        // 马
        for (k in 0 until 8) {
            val nr = r + HORSE_R[k]
            val nc = c + HORSE_C[k]
            if (!inBoard(nr, nc)) continue
            if (board[nr * COLS + nc] == KNIGHT * by) return true
        }

        // 王（贴身一格，含斜角）
        for (d in 0 until 4) {
            val nr = r + DR[d]
            val nc = c + DC[d]
            if (inBoard(nr, nc) && board[nr * COLS + nc] == KING * by) return true
        }
        for (k in 0 until 4) {
            val nr = r + DIAG_R[k]
            val nc = c + DIAG_C[k]
            if (inBoard(nr, nc) && board[nr * COLS + nc] == KING * by) return true
        }

        // 车/后：直线
        for (d in 0 until 4) {
            var nr = r + DR[d]
            var nc = c + DC[d]
            while (inBoard(nr, nc)) {
                val v = board[nr * COLS + nc]
                if (v != 0) {
                    if (sideOf(v) == by) {
                        val t = typeOf(v)
                        if (t == ROOK || t == QUEEN) return true
                    }
                    break
                }
                nr += DR[d]
                nc += DC[d]
            }
        }

        // 象/后：斜线
        for (k in 0 until 4) {
            var nr = r + DIAG_R[k]
            var nc = c + DIAG_C[k]
            while (inBoard(nr, nc)) {
                val v = board[nr * COLS + nc]
                if (v != 0) {
                    if (sideOf(v) == by) {
                        val t = typeOf(v)
                        if (t == BISHOP || t == QUEEN) return true
                    }
                    break
                }
                nr += DIAG_R[k]
                nc += DIAG_C[k]
            }
        }

        return false
    }

    // ---------- 走棋 ----------

    /** 走一步。不合法返回 false。 */
    fun move(from: Int, to: Int, promo: Int = QUEEN): Boolean {
        if (isOver) return false
        if (from !in board.indices || to !in board.indices) return false
        val v = board[from]
        if (v == 0 || sideOf(v) != turn) return false

        val allowed = legalMoves()
        // 升变时 promo 要匹配：UI 只传默认的 QUEEN，其余由 legalMoves 里的同 to 着法兜底
        val hit = allowed.firstOrNull {
            fromOf(it) == from && toOf(it) == to && (promoOf(it) == 0 || promoOf(it) == promo)
        } ?: return false

        applyMove(hit)
        plies++
        settlement()
        return true
    }

    /** 内部落子。**不检查合法性**，调用方负责。 */
    private fun applyMove(m: Int) {
        val from = fromOf(m)
        val to = toOf(m)
        val promo = promoOf(m)
        val moving = board[from]
        val side = sideOf(moving)
        val t = typeOf(moving)
        val captured = board[to]

        // 吃过路兵：目标是空格，但旁边那颗兵要被吃掉
        if (t == PAWN && to == epSquare && captured == EMPTY) {
            val capIdx = (if (side == WHITE) to + COLS else to - COLS)
            board[capIdx] = EMPTY
        }

        board[to] = moving
        board[from] = EMPTY

        // 升变
        if (t == PAWN && promo != 0) {
            board[to] = promo * side
        }

        // 易位：王横走两格时把车也挪过去
        if (t == KING) {
            val dc = (to % COLS) - (from % COLS)
            if (dc == 2) {
                // 王翼：车从 h 到 f
                val row = from / COLS
                board[row * COLS + 5] = board[row * COLS + 7]
                board[row * COLS + 7] = EMPTY
            } else if (dc == -2) {
                // 后翼：车从 a 到 d
                val row = from / COLS
                board[row * COLS + 3] = board[row * COLS + 0]
                board[row * COLS + 0] = EMPTY
            }
        }

        // 更新易位权利
        when {
            t == KING -> {
                castling = castling and
                    (if (side == WHITE) (CR_WK or CR_WQ).inv() else (CR_BK or CR_BQ).inv())
            }
            t == ROOK -> clearRookRight(from)
        }
        // 车被吃掉了，对应的易位权利也没了
        if (captured != EMPTY && typeOf(captured) == ROOK) clearRookRight(to)

        // 吃过路兵的目标格
        epSquare = if (t == PAWN && Math.abs((to / COLS) - (from / COLS)) == 2) {
            (from + to) / 2
        } else {
            -1
        }

        halfmove = if (captured != EMPTY || t == PAWN) 0 else halfmove + 1
        turn = -side
        history.add(positionKey())
        if (history.size > 100) history.removeAt(0)
    }

    private fun clearRookRight(idx: Int) {
        when (idx) {
            63 -> castling = castling and CR_WK.inv()   // h1
            56 -> castling = castling and CR_WQ.inv()   // a1
            7 -> castling = castling and CR_BK.inv()    // h8
            0 -> castling = castling and CR_BQ.inv()    // a8
        }
    }

    /**
     * 终局判定。**注意无子可走是不同结果**：
     * 被将军 → 将死（输）；没被将军 → 逼和（和棋）。
     */
    private fun settlement() {
        if (legalMoves().isEmpty()) {
            if (isInCheck(turn)) winner = -turn else draw = true
            return
        }
        if (halfmove >= DRAW_PLIES) {
            draw = true
            return
        }
        if (insufficientMaterial() || repeated()) draw = true
    }

    /** 子力不足以将死：只剩王、王+单马、王+单象。 */
    private fun insufficientMaterial(): Boolean {
        var minors = 0
        for (v in board) {
            when (typeOf(v)) {
                EMPTY, KING -> Unit
                KNIGHT, BISHOP -> minors++
                // 只要有兵/车/后，理论上都能将死，不算子力不足
                else -> return false
            }
        }
        return minors <= 1
    }

    private fun repeated(): Boolean {
        val last = history.lastOrNull() ?: return false
        var n = 0
        for (k in history) if (k == last) n++
        return n >= REPEAT_LIMIT
    }

    private fun positionKey(): String {
        val sb = StringBuilder(CELLS + 8)
        sb.append(if (turn == WHITE) 'w' else 'b')
        sb.append(castling)
        sb.append(',')
        sb.append(epSquare).append('|')
        for (v in board) {
            if (v == EMPTY) {
                sb.append('0')
            } else {
                sb.append(('A' + typeOf(v) - 1))
                if (v < 0) sb.setCharAt(sb.length - 1, ('a' + typeOf(v) - 1))
            }
        }
        return sb.toString()
    }

    fun count(side: Int): Int {
        var n = 0
        for (v in board) if (v != 0 && sideOf(v) == side) n++
        return n
    }

    // ---------- 测试钩子 ----------

    /*
     * 易位权利和吃过路兵的目标格都是**内部状态**，正常只能靠走棋产生。
     * 但测这两条规则时，想从某个具体局面直接测，靠"真的走几步摆出来"
     * 又长又脆（中途会触发别的规则）。
     * 所以开两个只给测试用的写入口 —— 比把字段改成 public 干净。
     */

    fun setCastlingForTest(rights: Int) {
        castling = rights
    }

    fun castlingForTest(): Int = castling

    fun setEpForTest(square: Int) {
        epSquare = square
    }

    fun epForTest(): Int = epSquare

    // ---------- AI ----------

    private var budget = 0

    /**
     * @param level 0 简单 / 1 普通 / 2 困难
     * @return 着法编码；无着可走返回 -1
     */
    fun aiMove(level: Int, side: Int = turn): Int {
        if (isOver) return -1
        val saved = turn
        turn = side
        val moves = legalMoves()
        turn = saved
        if (moves.isEmpty()) return -1

        return when (level) {
            0 -> pickEasy(moves, side)
            1 -> pickSearch(moves, 2, side)
            else -> pickSearch(moves, 3, side)
        }
    }

    /** 简单档：只往前看一步，在接近最好的几个里随机挑。 */
    private fun pickEasy(moves: IntArray, side: Int): Int {
        val saved = turn
        turn = side
        val scored = ArrayList<Pair<Int, Int>>(moves.size)
        for (m in moves) {
            val cap = makeForSearch(m)
            val s = -evaluate(turn)
            undoForSearch(m, cap)
            scored.add(m to s)
        }
        turn = saved

        val best = scored.maxOf { it.second }
        val pool = scored.filter { it.second >= best - 60 }
        return pool[rng.nextInt(pool.size)].first
    }

    private fun pickSearch(moves: IntArray, depth: Int, side: Int): Int {
        budget = NODE_BUDGET
        val saved = turn
        val savedSearch = inSearch
        turn = side
        inSearch = true

        val ordered = orderMoves(moves)
        var best = ordered[0]
        var alpha = Int.MIN_VALUE + 1
        for (m in ordered) {
            val cap = makeForSearch(m)
            val s = -search(depth - 1, Int.MIN_VALUE + 1, -alpha)
            undoForSearch(m, cap)
            if (s > alpha) {
                alpha = s
                best = m
            }
        }
        turn = saved
        inSearch = savedSearch
        return best
    }

    /** 搜索模式下跳过吃过路兵和易位（两者都需要逐层维护额外状态）。 */
    private var inSearch = false

    /** 搜索用的落子，**返回被吃的子**（含被吃过路兵时旁边那颗）。 */
    private fun makeForSearch(m: Int): Int {
        val from = fromOf(m)
        val to = toOf(m)
        val promo = promoOf(m)
        val moving = board[from]
        val cap = board[to]

        // 吃过路兵：被吃的那颗不在 to 上。
        // 注意 **不动 `epSquare`** —— 这一层测的就是当前这一着是否合法，
        // 位置自带的 epSquare 正是对的；搜索里又根本不生成这步棋。
        if (typeOf(moving) == PAWN && to == epSquare && cap == EMPTY && !inSearch) {
            val capIdx = if (sideOf(moving) == WHITE) to + COLS else to - COLS
            epCapForSearch = capIdx
            board[capIdx] = EMPTY
        } else {
            epCapForSearch = -1
        }

        board[to] = moving
        board[from] = EMPTY
        if (typeOf(moving) == PAWN && promo != 0) board[to] = promo * sideOf(moving)

        // 易位要挪车
        if (typeOf(moving) == KING) {
            val dc = (to % COLS) - (from % COLS)
            val row = from / COLS
            if (dc == 2) {
                board[row * COLS + 5] = board[row * COLS + 7]
                board[row * COLS + 7] = EMPTY
            } else if (dc == -2) {
                board[row * COLS + 3] = board[row * COLS + 0]
                board[row * COLS + 0] = EMPTY
            }
        }

        turn = -turn
        return cap
    }

    private var epCapForSearch = -1

    private fun undoForSearch(m: Int, cap: Int) {
        val from = fromOf(m)
        val to = toOf(m)
        val promo = promoOf(m)
        val moved = board[to]

        // 升变过的要还原成兵
        board[from] = if (promo != 0) PAWN * sideOf(moved) else moved
        board[to] = cap

        if (epCapForSearch >= 0) {
            // 被吃的是兵，颜色与刚走的这颗相反
            board[epCapForSearch] = PAWN * -sideOf(moved)
            epCapForSearch = -1
        }

        if (typeOf(moved) == KING) {
            val dc = (to % COLS) - (from % COLS)
            val row = from / COLS
            if (dc == 2) {
                board[row * COLS + 7] = board[row * COLS + 5]
                board[row * COLS + 5] = EMPTY
            } else if (dc == -2) {
                board[row * COLS + 0] = board[row * COLS + 3]
                board[row * COLS + 3] = EMPTY
            }
        }

        turn = -turn
    }

    /**
     * 负极大值搜索。
     *
     * 无子可走时**必须区分将军和逼和**：被将死是巨负，逼和是 0。
     * 两者都当"输了"处理的话，AI 会在劣势下主动选择逼和（本该是和棋），
     * 或者反过来在有优势时被逼和却以为是赢。
     */
    private fun search(depth: Int, alpha0: Int, beta0: Int): Int {
        if (budget-- <= 0) return evaluate(turn)

        val moves = legalMoves()
        if (moves.isEmpty()) {
            return if (isInCheck(turn)) -MATE + depth else 0
        }
        if (depth <= 0) return evaluate(turn)

        val ordered = orderMoves(moves)
        var alpha = alpha0
        for (m in ordered) {
            val cap = makeForSearch(m)
            val s = -search(depth - 1, -beta0, -alpha)
            undoForSearch(m, cap)
            if (s > alpha) alpha = s
            if (alpha >= beta0) break
        }
        return alpha
    }

    private fun orderMoves(moves: IntArray): IntArray {
        // 吃子优先搜，吃大子更优先 —— 剪枝率能差好几倍
        return moves.sortedByDescending {
            val v = board[toOf(it)]
            if (v == 0) 0 else VAL[typeOf(v)]
        }.toIntArray()
    }

    /** 局面估值，以 [side] 视角。 */
    private fun evaluate(side: Int): Int {
        var s = 0
        for (i in board.indices) {
            val v = board[i]
            if (v == 0) continue
            s += if (v > 0) VAL[typeOf(v)] else -VAL[typeOf(v)]
        }
        return if (side == WHITE) s else -s
    }

    // ---------- 存档 ----------

    /** `turn|winner|draw|plies|castling|ep|halfmove|64 位棋子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(winner).append('|')
        sb.append(if (draw) 1 else 0).append('|').append(plies).append('|')
        sb.append(castling).append('|').append(epSquare).append('|')
        sb.append(halfmove).append('|')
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
        if (p.size != 8) return false
        val t = p[0].toIntOrNull() ?: return false
        val w = p[1].toIntOrNull() ?: return false
        val d = p[2] == "1"
        val pl = p[3].toIntOrNull() ?: return false
        val cr = p[4].toIntOrNull() ?: return false
        val ep = p[5].toIntOrNull() ?: return false
        val hm = p[6].toIntOrNull() ?: return false
        if (t != WHITE && t != BLACK) return false
        if (w != 0 && w != WHITE && w != BLACK) return false
        if (pl < 0 || hm < 0) return false
        if (cr !in 0..15) return false
        if (ep < -1 || ep >= CELLS) return false

        val cells = p[7]
        if (cells.length != CELLS) return false
        val parsed = IntArray(CELLS)
        for ((i, ch) in cells.withIndex()) {
            parsed[i] = when {
                ch == '0' -> EMPTY
                ch in 'A'..'F' -> ch - 'A' + 1
                ch in 'a'..'f' -> -(ch - 'a' + 1)
                else -> return false
            }
        }
        // 两个王必须都在。**不要额外要求"白子数 >= 黑子数"** ——
        // 斗兽棋踩过这个坑：白方先走只保证多走几步，挡不住黑方连吃白子，
        // 正常的残局会被判成坏档读不回来。
        var wk = 0
        var bk = 0
        for (v in parsed) {
            if (v == KING) wk++
            if (v == -KING) bk++
        }
        if (wk != 1 || bk != 1) return false

        parsed.copyInto(board)
        turn = t
        winner = w
        draw = d
        plies = pl
        castling = cr
        epSquare = ep
        halfmove = hm
        history.clear()
        history.add(positionKey())
        return true
    }
}
