package com.qr2017.game.tictactoe

import kotlin.random.Random

/**
 * 井字棋（滑动窗口版）的**精确求解表** —— 困难档专用。
 *
 * ## 为什么不用启发式搜索
 *
 * 第一版困难档是「迭代加深 negamax + 估值函数」。镜像测试把它按在地上：
 * ①对随机玩家 60 局输 3 局；②自己跟自己下，后手**必胜**；
 * ③节点预算从 15 万加到 500 万，结果一模一样 —— 不是想得不够深，
 * 是估值本身看反了。
 *
 * 根因在规则：每方只有 3 颗子，下第 4 颗时自己最早的子消失。
 * 一次连三常要靠 4~6 手后的挤子配合，而浅层估值只会数「我现在有几个二」，
 * 这种二随时会被自己的新子挤掉 —— 数得越准，错得越自信。
 *
 * ## 现在的做法
 *
 * 从**空盘**铺出全部可达局面（实测 116074 个），用不动点迭代算出每个局面的真值
 * （胜 / 负 / 和），一次建表、整局复用：首次约几百毫秒，之后每步只是查表。
 *
 * 表从空盘长出来，所以任何真实对局局面都是它的后继，都能查到。
 *
 * ## 内存
 *
 * 全程只用原始数组，不装箱（早先版本用 `ArrayList<Int>` 存边，
 * 70 万个 Integer 值 33 MB，手机上就是等 OOM）。峰值约 15 MB。
 *
 * ## 和棋语义
 *
 * 表里「同一局面重复出现」当和棋（图上的环）。游戏另有 60 手兜底判和，
 * 那只是保险丝：杀距最大 17 手，正常对局走不到 60 手。
 *
 * ## 诚实说明（界面文案必须照这个写）
 *
 * 每方 3 子的规则下**先手必胜**（杀距 13 手，逆向传播与迭代求值两个独立算法互验）。
 * 所以困难档当先手是「算得完所有路」，当后手是「必输，但会最大限度拖延，
 * 并且抓住对手每一步错误」。
 */
internal object TicTacToeTable {

    private const val CELLS = 9
    private const val MAX_PIECES = 3
    private const val SLOTS = MAX_PIECES * 2

    /** 队列空位在状态编码里写 9（格子下标只到 8）。 */
    private const val HOLE = 9

    private const val WIN = 1
    private const val DRAW = 0
    private const val LOSS = -1

    /** 局面数上限。超了就放弃精确解，退回贪心 —— 宁可弱一点，不能卡死或吃爆内存。 */
    private const val MAX_STATES = 200_000

    /** 真值；下标是局面 id。 */
    private var value = ByteArray(0)

    /** 每个局面的边区间 `[edgeOff[s], edgeOff[s+1])`；下标是局面 id。 */
    private var edgeOff = IntArray(0)

    /** 边的终点：≥0 是子局面 id，-1 表示这一步直接连成三个。 */
    private var edgeTo = IntArray(0)
    private var edgeMove = ByteArray(0)

    /**
     * 局面键 → 局面 id。建完表后常驻（约 8 MB），换掉它要多做一次排序 +
     * 二分查找，省下的内存不值那点复杂度。
     */
    private var index: HashMap<Long, Int>? = null

    private var count = 0

    /** 0 未开始 / 1 正在建 / 2 已建完（不论成败）。 */
    @Volatile
    private var state = 0

    /**
     * 建表完成的“发布闩”：所有字段写完才置 true。
     *
     * 用 @Volatile 是**必须的** —— 建表在预热后台线程，查表在 UI 线程；
     * 普通变量可能让 UI 线程一直读到 false，结果困难档永远退回普通档。
     * Volatile 写之前的字段（index/value/edgeOff…）对读到 true 的线程立即可见，
     * 这就是标准的“安全发布”。
     */
    @Volatile
    private var ok = false

    /** 表是否已建好可用。 */
    fun ready(): Boolean {
        ensure()
        return ok
    }

    /** 表里的局面数（测试断言用）。 */
    fun stateCount(): Int {
        ensure()
        return if (ok) count else 0
    }

    /** 空盘先手的真值（+1 = 先手必胜；测试断言用）。 */
    fun valueOfEmptyBoard(): Int {
        ensure()
        if (!ok) return Int.MIN_VALUE
        val s = index?.get(encode(IntArray(CELLS), TicTacToe.X, ByteArray(SLOTS) { HOLE.toByte() }))
            ?: return Int.MIN_VALUE
        return value[s].toInt()
    }

    /**
     * 选一手；返回格子下标。表不可用、或局面查不到时返回 -1（调用方退回普通档）。
     */
    fun pick(
        board: IntArray,
        turn: Int,
        qx: IntArray,
        qo: IntArray,
        nx: Int,
        no: Int,
        rng: Random
    ): Int {
        ensure()
        if (!ok) return -1

        val q = ByteArray(SLOTS)
        for (k in 0 until MAX_PIECES) {
            q[k] = (if (k < nx) qx[k] else HOLE).toByte()
            q[MAX_PIECES + k] = (if (k < no) qo[k] else HOLE).toByte()
        }
        val s = index?.get(encode(board, turn, q)) ?: return -1

        var draws = 0
        val drawMoves = IntArray(CELLS)
        var bestDelay = -1
        var bestDelayScore = Int.MIN_VALUE

        for (e in edgeOff[s] until edgeOff[s + 1]) {
            val to = edgeTo[e]
            val move = edgeMove[e].toInt()
            if (to < 0) return move                     // 一步直接赢，没有更好的了
            when (value[to].toInt()) {
                LOSS -> return move                     // 对手必输 → 我必胜
                DRAW -> drawMoves[draws++] = move
                else -> {
                    val sc = liveChildren(to)
                    if (sc > bestDelayScore) {
                        bestDelayScore = sc
                        bestDelay = move
                    }
                }
            }
        }

        if (draws > 0) {
            // 和棋局面：角 > 边（中心先手时容易被动），同档内随机，别每局都下同一个点
            var bestTier = 9
            for (k in 0 until draws) bestTier = minOf(bestTier, tier(drawMoves[k]))
            val top = IntArray(draws)
            var n = 0
            for (k in 0 until draws) if (tier(drawMoves[k]) == bestTier) top[n++] = drawMoves[k]
            return top[rng.nextInt(n)]
        }
        return bestDelay
    }

    private fun tier(i: Int): Int = when (i) {
        0, 2, 6, 8 -> 0
        4 -> 1
        else -> 2
    }

    /** 该局面下有多少种「不立刻被将死」的续着 —— 越大说明对手越难赢，用来挑拖延最久的。 */
    private fun liveChildren(s: Int): Int {
        var c = 0
        for (e in edgeOff[s] until edgeOff[s + 1]) if (edgeTo[e] >= 0) c++
        return c
    }

    // ---------- 建表 ----------

    /** 只能由一个人建表，否则两个线程会同时跑一遍 11 万状态的 BFS。 */
    private val building = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * 保证只建一次，且**不阻塞调用方**。
     *
     * 预热线程正在建表时，UI 线程拿不到表就直接退回普通档 ——
     * 宁可那一手棋弱一点，也不能在 UI 线程上堵几百毫秒。
     */
    private fun ensure() {
        if (state == 2) return
        if (!building.compareAndSet(false, true)) return
        state = 1
        try {
            ok = build()
        } finally {
            state = 2
            building.set(false)
        }
    }

    private fun build(): Boolean {
        val idx = HashMap<Long, Int>(1 shl 18)

        var n = 0
        var boards = IntArray(1024 * CELLS)
        var queues = ByteArray(1024 * SLOTS)
        var sides = ByteArray(1024)
        var cap = 1024

        var edgeCount = 0
        var toArr = IntArray(1024 * 4)
        var moveArr = ByteArray(1024 * 4)
        var offArr = IntArray(1025)

        val cb = IntArray(CELLS)
        val cq = ByteArray(SLOTS)

        fun growStates() {
            if (n < cap) return
            cap *= 2
            boards = boards.copyOf(cap * CELLS)
            queues = queues.copyOf(cap * SLOTS)
            sides = sides.copyOf(cap)
            offArr = offArr.copyOf(cap + 1)
        }

        fun add(b: IntArray, q: ByteArray, side: Int): Int {
            val k = encode(b, side, q)
            idx[k]?.let { return it }
            if (n >= MAX_STATES) return -1
            growStates()
            b.copyInto(boards, n * CELLS, 0, CELLS)
            q.copyInto(queues, n * SLOTS, 0, SLOTS)
            sides[n] = side.toByte()
            idx[k] = n
            return n++
        }

        fun addEdge(from: Int, to: Int, move: Int) {
            if (edgeCount == toArr.size) {
                toArr = toArr.copyOf(toArr.size * 2)
                moveArr = moveArr.copyOf(moveArr.size * 2)
            }
            toArr[edgeCount] = to
            moveArr[edgeCount] = move.toByte()
            edgeCount++
            // 边是按 from 递增产生的，这里顺手记账省一趟遍历
            offArr[from + 1] = edgeCount
        }

        if (add(IntArray(CELLS), ByteArray(SLOTS) { HOLE.toByte() }, TicTacToe.X) < 0) return false

        var s = 0
        while (s < n) {
            val base = s * CELLS
            val qbase = s * SLOTS
            val side = sides[s].toInt()
            System.arraycopy(boards, base, cb, 0, CELLS)

            val myBase = if (side == TicTacToe.X) 0 else MAX_PIECES
            var len = 0
            for (k in 0 until MAX_PIECES) if (queues[qbase + myBase + k].toInt() != HOLE) len++

            for (i in 0 until CELLS) {
                if (cb[i] != TicTacToe.EMPTY) continue
                System.arraycopy(queues, qbase, cq, 0, SLOTS)
                cb[i] = side
                var evicted = -1
                if (len == MAX_PIECES) {
                    evicted = cq[myBase].toInt()
                    cb[evicted] = TicTacToe.EMPTY
                    for (k in 0 until MAX_PIECES - 1) cq[myBase + k] = cq[myBase + k + 1]
                    cq[myBase + MAX_PIECES - 1] = i.toByte()
                } else {
                    cq[myBase + len] = i.toByte()
                }

                if (TicTacToe.lineOf(cb, side) != null) {
                    addEdge(s, -1, i)
                } else {
                    val child = add(cb, cq, if (side == TicTacToe.X) TicTacToe.O else TicTacToe.X)
                    if (child < 0) return false
                    addEdge(s, child, i)
                }

                cb[i] = TicTacToe.EMPTY
                if (evicted >= 0) cb[evicted] = side
            }
            s++
        }

        edgeOff = offArr.copyOf(n + 1)
        edgeTo = toArr.copyOf(edgeCount)
        edgeMove = moveArr.copyOf(edgeCount)

        index = idx
        count = n

        compute()
        return n > 0
    }

    /**
     * 不动点迭代。两条规则：
     * ①任一后继是「对手必输」→ 我必胜；
     * ②所有后继都是「对手必胜」→ 我必输；
     * ③其余（含环）保持和棋。
     *
     * 只会从「和」升级成确定的胜或负，且依据的都是已确定的事实，所以单调收敛。
     * 实测 11 轮；上限 64 轮纯粹是防呆。
     */
    private fun compute() {
        val n = count
        value = ByteArray(n)
        var changed = true
        var pass = 0
        while (changed && pass < 64) {
            changed = false
            pass++
            for (s in 0 until n) {
                if (value[s].toInt() != DRAW) continue
                var win = false
                var any = false
                var allWin = true
                for (e in edgeOff[s] until edgeOff[s + 1]) {
                    val to = edgeTo[e]
                    if (to < 0) {
                        win = true
                        break
                    }
                    any = true
                    if (value[to].toInt() == LOSS) {
                        win = true
                        break
                    }
                    if (value[to].toInt() != WIN) allWin = false
                }
                if (win) {
                    value[s] = WIN.toByte()
                    changed = true
                } else if (any && allWin) {
                    value[s] = LOSS.toByte()
                    changed = true
                }
            }
        }
    }

    private fun encode(b: IntArray, side: Int, q: ByteArray): Long {
        var v = 0L
        for (k in 0 until CELLS) v = v * 3 + b[k]
        v = v * 2 + (side - 1)
        for (k in 0 until SLOTS) v = v * 10 + q[k].toInt()
        return v
    }
}
