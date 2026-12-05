package com.qr2017.game.santorini

import kotlin.random.Random

/**
 * 圣托里尼（Santorini）基础版规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * ## 规则（基础版，不带神祇）
 *
 * 5×5 棋盘，双方各**两名工人**。每回合两步：
 *
 * 1. **移动**：把一个自己的工人走到相邻格（含斜向，共 8 个方向）。
 *    目标格必须空着，且高度**最多比当前格高 1 层** —— 这是全部的移动限制。
 * 2. **建造**：在**刚移动的那个工人**旁边（同样 8 个方向）选一格升高一层。
 *    可以升到第 4 层，第 4 层叫「穹顶」，封顶后谁也不能再站上去。
 *
 * **胜利**：某个工人从第 2 层走到**第 3 层**的那一刻直接赢。
 * **失败**：轮到你却两个工人都动不了。
 *
 * ## 为什么不加神祇
 *
 * 神祇是这个游戏的灵魂，但每张神都改写一条基础规则。
 * 二十多张神放进来，规则说明会突破界面上限，而且 AI 要为每张神单独写估值。
 * 先把基础版做扎实 —— 基础版本身就是个有深度的抽象棋。
 *
 * ## token（联机）
 *
 * 一手包含移动+建造两步，用 `from,to,build` 三个格子下标表示。
 * 胜利那手不需要建造，`build` 写 -1。
 */
class Santorini(
    private val rng: Random = Random.Default
) {

    companion object {
        const val SIZE = 5
        const val CELLS = SIZE * SIZE

        /** 高度上限：0..3 可站，4 是穹顶。 */
        const val DOME = 4

        /**
         * 穹顶之前有几档"台阶"颜色。
         *
         * 高度 0 是平地（不画），1/2/3 各是一档台阶，4 是穹顶（单独一种画法）。
         * 所以台阶档数 = [DOME] - 1。
         *
         * **这个常量存在的唯一理由是让测试能断言它与绘制层的调色板长度一致。**
         * 0.2.22 的崩溃就是这么来的：View 里 `TIER` 只有 3 个元素，
         * 但循环的边界判断写成了 `t >= DOME`（4），于是 height=4 时读到 `TIER[3]`，
         * `ArrayIndexOutOfBoundsException`，整个进程被杀 ——
         * 玩家看到的是「棋盘突然退回游戏页」。
         *
         * 穹顶在正常对局里**必然出现**：AI 会把威胁格封成穹顶来堵对手登顶。
         */
        const val STONE_TIERS = DOME - 1

        /** 站到这一层即胜。 */
        const val WIN_LEVEL = 3

        const val P0 = 0
        const val P1 = 1

        /** 8 个方向，含斜向。 */
        private val DIRS = listOf(
            -1 to -1, -1 to 0, -1 to 1,
            0 to -1, 0 to 1,
            1 to -1, 1 to 0, 1 to 1
        )

        /**
         * 初始摆法：四角内侧，两两斜对。
         *
         * 选这四个点是因为它离中心等距、且彼此不互相堵路。
         * 官方基础版就是这个摆法，换成别的会打破先手平衡。
         */
        fun startCells(): IntArray = intArrayOf(
            idx(1, 1), idx(3, 3),   // P0 的两个工人
            idx(1, 3), idx(3, 1)    // P1 的两个工人
        )

        /**
         * 高度 [h] 的格子该画哪几档台阶。
         *
         * 返回的每个下标都保证落在 `0 until STONE_TIERS` 里，
         * 绘制层拿去索引调色板**不可能越界**。
         *
         * 这个函数是为了修 0.2.22 那个崩溃才提到规则层的：当时逻辑写在 View 里，
         * 上界写成 `h`、判断写成 `t >= DOME`（DOME=4，而调色板只有 3 档），
         * 4 层的穹顶格子就会读到 `TIER[3]` → `ArrayIndexOutOfBoundsException` → 进程崩溃。
         * 写在规则层的好处是 JVM 单测能直接断言它，不需要实例化 View。
         *
         * **必须是 companion 成员**：它是纯函数，不依赖任何局面状态。
         * 0.2.23 第一版写成实例方法，View 里按 `Santorini.tierSlots(h)` 调用，
         * CI 直接 `Unresolved reference` —— 编译器帮我们抓住了。
         */
        fun tierSlots(h: Int): IntRange = 0 until minOf(h, STONE_TIERS)

        /** 这一格是不是穹顶（封顶，谁也不能再站上去）。 */
        fun isDome(h: Int) = h >= DOME

        fun idx(r: Int, c: Int) = r * SIZE + c
    }

    /** 每格的层数，0 表示平地。 */
    val height = IntArray(CELLS)

    /**
     * 每格站着哪个工人：-1 空；0/1 是 P0 的两个工人；2/3 是 P1 的两个工人。
     */
    val worker = IntArray(CELLS) { -1 }

    var turn = P0
        private set

    var winner = -1
        private set

    var plies = 0
        private set

    val isOver: Boolean get() = winner >= 0

    init {
        reset()
    }

    fun reset() {
        height.fill(0)
        worker.fill(-1)
        val s = startCells()
        for (i in 0..3) worker[s[i]] = i
        turn = P0
        winner = -1
        plies = 0
    }

    fun at(r: Int, c: Int): Int =
        if (r in 0 until SIZE && c in 0 until SIZE) height[r * SIZE + c] else -1

    fun occupant(r: Int, c: Int): Int =
        if (r in 0 until SIZE && c in 0 until SIZE) worker[r * SIZE + c] else -1

    fun seatOf(workerId: Int) = if (workerId < 2) P0 else P1

    val other get() = 1 - turn

    fun workerCells(seat: Int): List<Int> {
        val out = ArrayList<Int>(2)
        for (i in 0 until CELLS) {
            val w = worker[i]
            if (w >= 0 && seatOf(w) == seat) out.add(i)
        }
        return out
    }

    /** 某个工人能走到的格。 */
    fun moveTargets(workerCell: Int): List<Int> {
        if (isOver) return emptyList()
        val w = worker[workerCell]
        if (w < 0 || seatOf(w) != turn) return emptyList()
        val r = workerCell / SIZE
        val c = workerCell % SIZE
        val base = height[workerCell]
        val out = ArrayList<Int>(8)
        for ((dr, dc) in DIRS) {
            val rr = r + dr
            val cc = c + dc
            if (rr !in 0 until SIZE || cc !in 0 until SIZE) continue
            val i = rr * SIZE + cc
            if (worker[i] >= 0) continue
            if (height[i] > base + 1) continue
            if (height[i] >= DOME) continue
            out.add(i)
        }
        return out
    }

    /** 工人站在 [workerCell] 时，能从那里造哪些格。 */
    fun buildTargets(workerCell: Int): List<Int> {
        val r = workerCell / SIZE
        val c = workerCell % SIZE
        val out = ArrayList<Int>(8)
        for ((dr, dc) in DIRS) {
            val rr = r + dr
            val cc = c + dc
            if (rr !in 0 until SIZE || cc !in 0 until SIZE) continue
            val i = rr * SIZE + cc
            if (worker[i] >= 0) continue
            if (height[i] >= DOME) continue
            out.add(i)
        }
        return out
    }

    /**
     * 走完一手（移动 + 建造）。
     *
     * 移动落点在第 3 层 → 立刻赢，**不需要再建造**，此时 [buildAt] 传 -1 即可。
     * 其它情况下 [buildAt] 必须合法，否则整手作废（状态完全回滚）。
     */
    fun play(from: Int, to: Int, buildAt: Int): Boolean {
        if (isOver) return false
        if (from !in 0 until CELLS || to !in 0 until CELLS) return false
        val w = worker[from]
        if (w < 0 || seatOf(w) != turn) return false
        if (!moveTargets(from).contains(to)) return false

        // 非胜利手必须带合法建造点，先验完再动手 —— 不然要回滚两个字段
        val wins = height[to] == WIN_LEVEL
        if (!wins) {
            if (buildAt !in 0 until CELLS) return false
            if (!buildTargetsFor(from, to).contains(buildAt)) return false
        }

        worker[from] = -1
        worker[to] = w
        plies++

        if (wins) {
            winner = turn
            return true
        }

        height[buildAt]++

        // 换手；对手一步都走不了就直接输
        turn = 1 - turn
        if (!hasMove(turn)) winner = 1 - turn
        return true
    }

    /** 把工人临时假设在 [to]，看它能造哪些格（此时 from 已空出）。 */
    private fun buildTargetsFor(from: Int, to: Int): List<Int> {
        val saved = worker[from]
        worker[from] = -1
        val b = buildTargets(to)
        worker[from] = saved
        return b
    }

    /** 某一方有没有任何合法手。 */
    fun hasMove(seat: Int): Boolean {
        for (cell in workerCells(seat)) {
            if (moveTargetsFor(cell, seat).isNotEmpty()) return true
        }
        return false
    }

    /** 看某个工人能走哪 —— 不依赖 turn，AI 推演对手时要用。 */
    private fun moveTargetsFor(workerCell: Int, seat: Int): List<Int> {
        val w = worker[workerCell]
        if (w < 0 || seatOf(w) != seat) return emptyList()
        val r = workerCell / SIZE
        val c = workerCell % SIZE
        val base = height[workerCell]
        val out = ArrayList<Int>(8)
        for ((dr, dc) in DIRS) {
            val rr = r + dr
            val cc = c + dc
            if (rr !in 0 until SIZE || cc !in 0 until SIZE) continue
            val i = rr * SIZE + cc
            if (worker[i] >= 0) continue
            if (height[i] > base + 1) continue
            if (height[i] >= DOME) continue
            out.add(i)
        }
        return out
    }

    fun isMyTurnSeat(seat: Int) = !isOver && turn == seat

    // ---------- AI ----------

    /**
     * AI 选一手。返回 `[from, to, build]`，无着返回 null。
     *
     * 估值看三件事：**自己站得更高**、**离第 3 层更近**、**别让对手一步登顶**。
     * 基础版的关键威胁就是「对手工人站在第 2 层、旁边有第 3 层的路」，
     * 不堵这一手，下一回合就输了。
     */
    fun aiMove(level: Int, seat: Int = turn): IntArray? {
        if (isOver || turn != seat) return null
        val cands = ArrayList<IntArray>()   // [from, to, build, score]
        val scores = ArrayList<Int>()

        for (from in workerCells(seat)) {
            for (to in moveTargets(from)) {
                // 能一步登顶就直接选，不用估值
                if (height[to] == WIN_LEVEL) return intArrayOf(from, to, -1)
                for (b in buildTargetsFor(from, to)) {
                    cands.add(intArrayOf(from, to, b))
                    scores.add(score(seat, from, to, b))
                }
            }
        }
        if (cands.isEmpty()) return null

        return when (level) {
            0 -> cands[rng.nextInt(cands.size)]
            1 -> {
                val order = cands.indices.sortedByDescending { scores[it] }.take(5)
                cands[order[rng.nextInt(order.size)]]
            }
            else -> cands[scores.indices.maxByOrNull { scores[it] }!!]
        }
    }

    /** 给一手打分。会临时改动状态，算完必须还原。 */
    private fun score(seat: Int, from: Int, to: Int, buildAt: Int): Int {
        val w = worker[from]
        worker[from] = -1
        worker[to] = w

        val h0 = height[buildAt]
        height[buildAt] = h0 + 1

        var s = height[to] * 40

        // 我下一步能登顶吗
        if (height[to] == 2) {
            var can = false
            for (i in moveTargetsFor(to, seat)) if (height[i] == WIN_LEVEL) { can = true; break }
            if (can) s += 500
        }

        // 对手下一步能登顶吗
        var threat = false
        for (cell in workerCells(1 - seat)) {
            if (height[cell] != 2) continue
            for (i in moveTargetsFor(cell, 1 - seat)) {
                if (height[i] == WIN_LEVEL) { threat = true; break }
            }
            if (threat) break
        }
        if (threat) {
            // 我这一手如果把威胁格封成穹顶，就解除了；否则亏
            if (height[buildAt] >= DOME) s += 300 else s -= 150
        }

        // 把某格加高到第 3 层：既可能是我自己的路，也可能是堵对手
        if (height[buildAt] == WIN_LEVEL) s += 60

        // 别把自己困死
        if (buildTargets(to).isEmpty()) s -= 200

        height[buildAt] = h0
        worker[to] = -1
        worker[from] = w
        return s
    }

    // ---------- token ----------

    /** `from,to,build`。胜利时 build 为 -1。 */
    fun token(from: Int, to: Int, buildAt: Int) = "$from,$to,$buildAt"

    fun playToken(token: String): Boolean {
        val p = token.split(',')
        if (p.size != 3) return false
        val f = p[0].toIntOrNull() ?: return false
        val t = p[1].toIntOrNull() ?: return false
        val b = p[2].toIntOrNull() ?: return false
        return play(f, t, b)
    }

    // ---------- 存档 ----------

    /** `turn|winner|plies|高度串|工人串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(winner).append('|').append(plies).append('|')
        for (h in height) sb.append(h)
        sb.append('|')
        for (w in worker) sb.append(if (w < 0) '.' else ('0' + w))
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        val t = p[0].toIntOrNull() ?: return false
        val w = p[1].toIntOrNull() ?: return false
        val n = p[2].toIntOrNull() ?: return false
        if (t != P0 && t != P1) return false
        if (w < -1 || w > 1) return false
        if (n < 0) return false
        if (p[3].length != CELLS || p[4].length != CELLS) return false

        val nh = IntArray(CELLS)
        for (i in 0 until CELLS) {
            val v = p[3][i] - '0'
            if (v !in 0..DOME) return false
            nh[i] = v
        }
        val nw = IntArray(CELLS) { -1 }
        for (i in 0 until CELLS) {
            val ch = p[4][i]
            if (ch == '.') continue
            val v = ch - '0'
            if (v !in 0..3) return false
            nw[i] = v
        }
        // 每个工人必须恰好出现一次
        for (id in 0..3) if (nw.count { it == id } != 1) return false

        nh.copyInto(height)
        nw.copyInto(worker)
        turn = t
        winner = w
        plies = n
        return true
    }
}
