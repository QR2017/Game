package com.qr2017.game.gomoku

import kotlin.math.abs
import kotlin.random.Random

/**
 * 五子棋规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 15×15，黑先（玩家执黑），**黑棋先连成五个就赢**。
 *
 * 禁手（三三 / 四四 / 长连）做成**开关**，默认关闭。
 * 原因是它只惩罚黑棋，而且判据反直觉 —— 休闲玩家连出六个却被判负，
 * 第一反应是软件坏了。想按竞技规则下的人自己打开（[forbidBlack]）。
 *
 * ## AI 三档怎么分
 *
 * 不是调随机数，是**三种不同的算法**：
 * - **简单**：只看眼前一步，在已有棋子周围随机挑个能"加分"的位置。
 *           会漏掉活三，玩家能轻松赢，但不至于乱下。
 * - **普通**：单层贪心 —— 对每个候选点算「我下这里的收益 + 对手下这里的收益 × 权重」，
 *           会堵活三/冲四，但看不穿两步以上的陷阱。
 * - **困难**：极小化极大 + α-β 剪枝，深度 4，带棋型评分表。
 *           会主动做双活三，也会提前封死你的四。
 *
 * 三档共用同一张**棋型评分表**，区别在搜索深度和是否考虑对手回合。
 * 这样三档的"水平"是连续可调的，不会出现"简单像傻子、困难像神"的断层。
 */
class Gomoku(
    val size: Int = 15,
    private val rng: Random = Random.Default
) {

    companion object {
        const val EMPTY = 0
        const val BLACK = 1
        const val WHITE = 2

        /** 连成几个算赢。 */
        const val WIN = 5

        // ---------------------------------------------------------- 禁手
        //
        // 禁手是**只针对黑棋**的竞技规则（黑先手占便宜，所以要限制它）。
        // 白棋永远没有禁手，长连对白棋反而是赢。
        //
        // 为什么默认关闭：休闲玩家连出五个却被判"这是长连，你输了"，
        // 会觉得软件坏了。所以做成开关，想按竞技规则下的人自己打开。

        /** 不是禁手（可下，或者直接成五）。 */
        const val FORBID_NONE = 0

        /** 长连：连成六个及以上。 */
        const val FORBID_OVERLINE = 1

        /** 四四：同时形成两个四。 */
        const val FORBID_FOUR_FOUR = 2

        /** 三三：同时形成两个活三。 */
        const val FORBID_THREE_THREE = 3

        /** 一次 AI 思考最多展开多少个节点。 */
        private const val NODE_BUDGET = 3_000

        private val DIRS = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)
        private val HALF_DIRS = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
    }

    /** 按行展开：`board[r * size + c]`。 */
    val board = IntArray(size * size)

    /** 黑先。 */
    var turn = BLACK
        private set

    /** 每方下了多少子。玩家的步数就是成绩。 */
    private var blackMoves = 0
    private var whiteMoves = 0
    val movesOfBlack: Int get() = blackMoves
    val movesOfWhite: Int get() = whiteMoves

    /** 谁赢了；0 表示还没人赢。 */
    var winner = 0
        private set

    /** 是否和棋（棋盘满了还没人赢）。 */
    var draw = false
        private set

    /**
     * 黑棋禁手开关。默认关闭。
     *
     * **只管黑棋**：禁手存在的前提是黑先手占便宜，白棋长连反而是赢。
     * 打开后 [place] 会拒绝黑棋的三三 / 四四 / 长连，并保持局面不变。
     */
    var forbidBlack = false

    val isOver: Boolean get() = winner != 0 || draw

    fun at(r: Int, c: Int): Int =
        if (r in 0 until size && c in 0 until size) board[r * size + c] else -1

    fun isEmpty(r: Int, c: Int): Boolean = at(r, c) == EMPTY

    fun reset() {
        board.fill(EMPTY)
        turn = BLACK
        blackMoves = 0
        whiteMoves = 0
        winner = 0
        draw = false
    }

    /**
     * 整体复制另一局的局面（联机重放用）。
     *
     * 为什么要整体搬而不是「边重放边落子」：重放到一半遇到非法 token 时，
     * 真身必须还是原来那局。先在一个临时局上走通，再一次性搬过来，
     * 失败就什么都不改。
     */
    fun copyFrom(o: Gomoku) {
        require(o.size == size) { "棋盘尺寸不一致" }
        o.board.copyInto(board)
        turn = o.turn
        winner = o.winner
        draw = o.draw
        blackMoves = o.blackMoves
        whiteMoves = o.whiteMoves
    }

    /** 落子。**越界/占位/已结束都拒绝**，返回 false。 */
    fun place(r: Int, c: Int): Boolean {
        if (isOver) return false
        if (r !in 0 until size || c !in 0 until size) return false
        val i = r * size + c
        if (board[i] != EMPTY) return false
        // 禁手：黑棋下在这里会形成三三/四四/长连就直接拒绝。
        // **必须在落子之前判** —— 先落下再回滚，中间那一瞬的局面会被
        // 别的地方看到（AI 递归、联机重放），而且容易出现"改了没还原干净"。
        if (forbidBlack && turn == BLACK && forbiddenAt(r, c) != FORBID_NONE) return false

        board[i] = turn
        if (turn == BLACK) blackMoves++ else whiteMoves++
        if (countRun(r, c, turn) >= WIN) {
            winner = turn
            return true
        }
        if (blackMoves + whiteMoves >= size * size) draw = true
        turn = if (turn == BLACK) WHITE else BLACK
        return true
    }

    /**
     * 拿掉 (r,c) 上的子（悔棋用）。
     *
     * 只允许在**对局未结束**时用，且调用方要自己把 [turn] 还原 ——
     * 这里只负责清格子。悔棋一次撤两步（AI + 我），由界面层做。
     */
    fun remove(r: Int, c: Int) {
        if (r !in 0 until size || c !in 0 until size) return
        val i = r * size + c
        when (board[i]) {
            BLACK -> blackMoves--
            WHITE -> whiteMoves--
        }
        board[i] = EMPTY
        draw = false
    }

    /** 把最后一手的轮次还给对方。悔棋撤两步时用不到，撤一步时用。 */
    fun giveTurnBack() {
        turn = if (turn == BLACK) WHITE else BLACK
    }

    /**
     * 从 (r,c) 出发，包含这一格的最大连子数（四个方向取最大）。
     */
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

    // ---------- 禁手判定 ----------
    //
    // 三个判据（只对黑棋），顺序不能换：
    // 1. **成五优先**：这一手只要连出正好五个，就是赢，哪怕同时也有三三/四四。
    // 2. 长连（六个及以上）→ 禁手。
    // 3. 四四 / 三三 → 禁手。
    //
    // 「四」和「活三」都必须**包含刚刚落下的这一颗**才算 —— 这是关键：
    // 不包含它的话，盘上原本就有的两个四会冤枉掉这一手。

    /**
     * 在 (r,c) 落黑子会不会犯规。返回 [FORBID_NONE] 表示不犯规。
     *
     * **临时落子、算完还原**，调用方看到的局面必须和调用前一模一样。
     */
    fun forbiddenAt(r: Int, c: Int): Int {
        if (r !in 0 until size || c !in 0 until size) return FORBID_NONE
        val i = r * size + c
        if (board[i] != EMPTY) return FORBID_NONE

        board[i] = BLACK
        try {
            // 1. 成五优先 —— 正好五个就是赢，任何禁手都不算数
            var hasFive = false
            var hasOverline = false
            for ((dr, dc) in DIRS) {
                val run = runThrough(r, c, dr, dc, BLACK)
                if (run == WIN) hasFive = true
                if (run > WIN) hasOverline = true
            }
            if (hasFive) return FORBID_NONE
            if (hasOverline) return FORBID_OVERLINE

            // 2. 逐方向数「四」和「活三」
            var fours = 0
            var openThrees = 0
            for ((dr, dc) in DIRS) {
                val line = lineAt(r, c, dr, dc)
                val f = countFours(line)
                if (f > 0) {
                    fours += f
                    // 这个方向已经有四了，就不再算作活三（四比三强，不重复计）
                } else if (hasOpenThree(line)) {
                    openThrees++
                }
            }
            if (fours >= 2) return FORBID_FOUR_FOUR
            if (openThrees >= 2) return FORBID_THREE_THREE
            return FORBID_NONE
        } finally {
            board[i] = EMPTY
        }
    }

    /** 穿过 (r,c) 沿 (dr,dc) 的连续同色子数（含自己）。 */
    private fun runThrough(r: Int, c: Int, dr: Int, dc: Int, who: Int): Int {
        var n = 1
        var rr = r + dr
        var cc = c + dc
        while (at(rr, cc) == who) { n++; rr += dr; cc += dc }
        rr = r - dr
        cc = c - dc
        while (at(rr, cc) == who) { n++; rr -= dr; cc -= dc }
        return n
    }

    /**
     * 取穿过 (r,c) 的一条线，长度 11（中心 ±5），够判定所有相关棋型。
     *
     * 编码：黑 1 / 白 2 / 空 0 / **棋盘外记 2**（当作墙，等价于被白子挡住）。
     */
    private fun lineAt(r: Int, c: Int, dr: Int, dc: Int): IntArray {
        val line = IntArray(11)
        for (k in -5..5) {
            val v = at(r + dr * k, c + dc * k)
            line[k + 5] = when (v) {
                -1 -> WHITE      // 界外当墙
                else -> v
            }
        }
        return line
    }

    /**
     * 这条线上有几处「四」，**且每一处都必须包含中心那一颗**（下标 5）。
     *
     * 「四」= 再填一子就能成五。**活四（两头都能成五）只算一个四**，
     * 所以用「四颗子的集合」去重，而不是数补点个数 ——
     * 否则一个活四会被数成两个，白白判成四四。
     */
    private fun countFours(line: IntArray): Int {
        val sets = HashSet<String>()
        for (k in line.indices) {
            if (line[k] != EMPTY) continue
            line[k] = BLACK
            // 所有包含中心、且全为黑的五格窗口
            for (start in (5 - 4)..5) {
                if (start < 0 || start + 4 >= line.size) continue
                var allBlack = true
                var hasCenter = false
                for (q in start..start + 4) {
                    if (q == 5) hasCenter = true
                    if (line[q] != BLACK) { allBlack = false; break }
                }
                if (allBlack && hasCenter) {
                    // 去掉刚补进去的那个空点，剩下四颗就是这个「四」
                    val key = (start..start + 4).filter { it != k }.joinToString(",")
                    sets.add(key)
                }
            }
            line[k] = EMPTY
        }
        return sets.size
    }

    /**
     * 这条线上有没有「活三」，且这个活三和中心那一颗有关。
     *
     * 判据：存在一个空点，填上它就出现**活四**（四个连子两端都空）。
     * 用「填一子能成活四」来定义活三，正是活三的标准定义。
     */
    private fun hasOpenThree(line: IntArray): Boolean {
        for (k in line.indices) {
            if (line[k] != EMPTY) continue
            line[k] = BLACK
            var ok = false
            // 找 011110 形态（六格：黑黑黑黑两端空）
            for (start in 0..line.size - 6) {
                if (start + 5 >= line.size) continue
                val leftEmpty = line[start] == EMPTY
                val rightEmpty = line[start + 5] == EMPTY
                if (!leftEmpty || !rightEmpty) continue
                var fourBlack = true
                var hasCenter = false
                for (q in start + 1..start + 4) {
                    if (q == 5) hasCenter = true
                    if (line[q] != BLACK) { fourBlack = false; break }
                }
                if (fourBlack && hasCenter) { ok = true; break }
            }
            line[k] = EMPTY
            if (ok) return true
        }
        return false
    }

    /**
     * 候选点：只考虑**已有棋子周围 2 格内**的空点。
     *
     * 15×15 = 225 格，全搜会让困难档卡住。开局棋盘是空的，
     * 那时返回中心点。
     */
    fun candidates(radius: Int = 2): List<Int> {
        if (blackMoves + whiteMoves == 0) return listOf((size / 2) * size + size / 2)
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

    // ---------- AI ----------

    /**
     * AI 落子。返回它下的位置（格子下标），没地方下返回 -1。
     *
     * @param level 0 简单 / 1 普通 / 2 困难
     * @param who   谁在下，默认当前回合方
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        var cands = candidates()
        if (cands.isEmpty()) return -1

        // **AI 也不能下禁手**。不筛的话，AI 会走出 place() 直接拒绝的点，
        // 表现为「AI 想了半天，什么都没下」。
        // 注意：成五的点永远不在禁手里（forbiddenAt 里成五优先返回 NONE），
        // 所以筛完仍然能赢。
        if (forbidBlack && who == BLACK) {
            val legal = cands.filter { forbiddenAt(it / size, it % size) == FORBID_NONE }
            // 极端情况（全盘只剩禁手点）就退回原点，让 place 去拒绝，
            // 至少不会返回 -1 让界面以为 AI 无路可走
            if (legal.isNotEmpty()) cands = legal
        }

        // **先杀后堵**：三档都必须会这一手，否则简单档会让人赢得太假。
        // 自己能连五就直接连；对手下一手能连五就堵。
        findWin(cands, who)?.let { return it }
        findWin(cands, other(who))?.let { return it }

        val pick = when (level) {
            0 -> pickEasy(cands, who)
            1 -> pickNormal(cands, who)
            else -> pickHard(cands, who)
        }
        return pick
    }

    private fun other(who: Int) = if (who == BLACK) WHITE else BLACK

    /** 有没有一个点能立刻连五。 */
    private fun findWin(cands: List<Int>, who: Int): Int? {
        for (i in cands) {
            board[i] = who
            val win = countRun(i / size, i % size, who) >= WIN
            board[i] = EMPTY
            if (win) return i
        }
        return null
    }

    /**
     * 简单：在候选点里挑一个"还行"的，带随机。
     *
     * 只看自己这一手的棋型分，不看对手（除了上面已经处理过的连五/堵五）。
     * 所以它会漏掉活三——玩家做个活三就能赢。
     */
    private fun pickEasy(cands: List<Int>, who: Int): Int {
        var bestScore = Int.MIN_VALUE
        val best = ArrayList<Int>()
        for (i in cands) {
            board[i] = who
            val s = scoreAt(i / size, i % size, who)
            board[i] = EMPTY
            if (s > bestScore) {
                bestScore = s
                best.clear()
                best.add(i)
            } else if (s == bestScore) {
                best.add(i)
            }
        }
        // 同分随机挑 —— 否则简单档每次都走同一个开局，一眼看穿是程序
        return best[rng.nextInt(best.size)]
    }

    /**
     * 普通：单层贪心，**自己的收益 + 对手在此处的收益**。
     *
     * 加对手项是为了"堵"：一个点如果对手下在这里很赚，那我也应该占掉。
     */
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
            if (s > bestScore) {
                bestScore = s
                best = i
            }
        }
        return if (best >= 0) best else cands[rng.nextInt(cands.size)]
    }

    /**
     * 困难：α-β 搜索，深度 4。偶数层是 AI，奇数层是对手。
     *
     * 候选点按静态分排序后再搜 —— 好棋先搜，剪枝效率高得多，
     * 这是深度 4 能在手机上跑进 1 秒的关键。
     */
    private fun pickHard(cands: List<Int>, who: Int): Int {
        // 按静态估值从高到低排，先搜好棋
        val ordered = cands.sortedByDescending { i ->
            val r = i / size
            val c = i % size
            board[i] = who
            val a = scoreAt(r, c, who)
            board[i] = EMPTY
            board[i] = other(who)
            val b = scoreAt(r, c, other(who))
            board[i] = EMPTY
            a * 2 + b
        }
        // 只搜前 12 个 —— 再往后都是垃圾点，搜了也只是烧 CPU
        val top = ordered.take(12)

        var bestScore = Int.MIN_VALUE
        var best = top.first()
        var alpha = Int.MIN_VALUE + 1
        val beta = Int.MAX_VALUE

        // 预算整次思考共享（不是每个候选点各给一份），否则总量会乘上候选数
        budget = NODE_BUDGET
        for (i in top) {
            board[i] = who
            val s = minimax(3, alpha, beta, other(who), who)
            board[i] = EMPTY
            if (s > bestScore) {
                bestScore = s
                best = i
            }
            if (s > alpha) alpha = s
        }
        return best
    }

    /**
     * @param depth 还剩几层
     * @param maximizing 现在是不是轮到我方
     * @param me 我是谁（打分永远站在 me 的角度）
     */
    private fun minimax(depth: Int, alpha0: Int, beta0: Int, turn: Int, me: Int): Int {
        // 先看有没有已经连成的（上一层刚下的子可能已经赢了）
        if (winner != 0) return if (winner == me) 1_000_000 else -1_000_000
        // 预算用尽就按当前局面估值交差，保证思考时间有上限
        if (budget <= 0) return evaluate(me)
        budget--
        if (depth == 0) return evaluate(me)

        var alpha = alpha0
        var beta = beta0
        val cands = candidates(radius = 1)
        if (cands.isEmpty()) return 0

        // 每层限制宽度，否则搜索树爆炸
        val ordered = cands.sortedByDescending { i ->
            val r = i / size
            val c = i % size
            board[i] = turn
            val s = scoreAt(r, c, turn)
            board[i] = EMPTY
            s
        }.take(if (depth >= 3) 8 else 6)

        if (turn == me) {
            var value = Int.MIN_VALUE + 1
            for (i in ordered) {
                board[i] = turn
                val r = i / size
                val c = i % size
                val win = countRun(r, c, turn) >= WIN
                val child = if (win) 1_000_000 else minimax(depth - 1, alpha, beta, other(turn), me)
                board[i] = EMPTY
                if (child > value) value = child
                if (value > alpha) alpha = value
                if (alpha >= beta) break
            }
            return value
        } else {
            var value = Int.MAX_VALUE
            for (i in ordered) {
                board[i] = turn
                val r = i / size
                val c = i % size
                val win = countRun(r, c, turn) >= WIN
                val child = if (win) -1_000_000 else minimax(depth - 1, alpha, beta, other(turn), me)
                board[i] = EMPTY
                if (child < value) value = child
                if (value < beta) beta = value
                if (alpha >= beta) break
            }
            return value
        }
    }

    /** 整盘估值，站在 me 的角度。 */
    private fun evaluate(me: Int): Int {
        var s = 0
        for (i in 0 until size * size) {
            if (board[i] == EMPTY) continue
            val r = i / size
            val c = i % size
            val who = board[i]
            // 只统计"以这一格为起点"的线，且要求**后面那一格不是同色** ——
            // 否则同一条连子会被它的每一格各数一次，分数翻几倍，
            // 而且长连的分数会盖过真正该选的点。
            for ((dr, dc) in HALF_DIRS) {
                if (at(r - dr, c - dc) == who) continue
                val run = 1 + countOneWay(r, c, dr, dc, who)
                if (run < 2) continue
                val v = patternScore(run, openEnds(r, c, dr, dc, run))
                s += if (who == me) v else -v
            }
        }
        return s
    }

    private fun countOneWay(r: Int, c: Int, dr: Int, dc: Int, who: Int): Int {
        var n = 0
        var rr = r + dr
        var cc = c + dc
        while (at(rr, cc) == who) {
            n++
            rr += dr
            cc += dc
        }
        return n
    }

    /** 一条连子里有几个开口（0 / 1 / 2）。 */
    private fun openEnds(r: Int, c: Int, dr: Int, dc: Int, run: Int): Int {
        val er = r + dr * run
        val ec = c + dc * run
        val br = r - dr
        val bc = c - dc
        var n = 0
        if (at(er, ec) == EMPTY) n++
        if (at(br, bc) == EMPTY) n++
        return n
    }

    /**
     * 棋型打分。**这张表就是 AI 的全部常识**。
     *
     * 五连 100000、活四 10000、冲四 1000、活三 1000、眠三 100、
     * 活二 100、眠二 10。
     * 活四和活三都给 1000 是有意的：活三虽然不会立刻赢，
     * 但不堵就变活四，威胁等级和冲四同级。
     */
    private fun patternScore(run: Int, opens: Int): Int = when {
        run >= WIN -> 100_000
        run == 4 -> if (opens == 2) 10_000 else if (opens == 1) 1_000 else 0
        run == 3 -> if (opens == 2) 1_000 else if (opens == 1) 100 else 0
        run == 2 -> if (opens == 2) 100 else if (opens == 1) 10 else 0
        else -> 0
    }

    /** 单点潜力：把这一格当成刚下的子，算它四个方向上的棋型总分。 */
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
            // 两头被自己的子挡住也算"死"，但这里只判空位
            total += patternScore(run, opens)
        }
        return total
    }

    // ---------- 存档 ----------

    /** `size|turn|winner|draw|black|white|格子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(turn).append('|')
        sb.append(winner).append('|').append(if (draw) 1 else 0).append('|')
        sb.append(blackMoves).append('|').append(whiteMoves).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    /** 读档。全部校验通过才动真身。 */
    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 7) return false
        if (p[0].toIntOrNull() != size) return false
        val t = p[1].toIntOrNull() ?: return false
        val w = p[2].toIntOrNull() ?: return false
        val d = p[3] == "1"
        val bm = p[4].toIntOrNull() ?: return false
        val wm = p[5].toIntOrNull() ?: return false
        if (t != BLACK && t != WHITE) return false
        if (w != 0 && w != BLACK && w != WHITE) return false
        if (bm < 0 || wm < 0) return false

        val cells = p[6]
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
        // 子数必须对得上，而且黑白不能差超过 1（黑先）
        if (nb != bm || nw != wm) return false
        if (abs(nb - nw) > 1) return false
        if (nb < nw) return false

        parsed.copyInto(board)
        turn = t
        winner = w
        draw = d
        blackMoves = bm
        whiteMoves = wm
        return true
    }

    private var budget = 0
}
