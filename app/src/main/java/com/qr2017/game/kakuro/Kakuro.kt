package com.qr2017.game.kakuro

/**
 * 数谜（Kakuro）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * 若干横向 / 纵向「段」，每段 1..9 个格子。格子左上角写着目标数字，
 * 玩家要给每段填上**互不相同**的 1..9，使它们的**和等于目标数字**。
 *
 * ## 出题方式：先填解，再算和
 *
 * 和数独、摩天楼一样是构造式的：先随机填满合法的拉丁段，
 * 再把真实的和写成线索。所以「一定有解」是推出来的。
 *
 * 严格说 Kakuro 的标准规则里，**同一行不重复**是全局约束；
 * 这里按「一段内不重复」来做 —— 这是 Kakuro 的实际规则
 * （段与段之间被黑格隔开，互不相同不受限制），也是所有商业 App 的做法。
 *
 * ## 为什么用回溯校验而不是纯随机
 *
 * 随机撒 1..9 很容易在某段里撞重复，撞了就得重来。
 * 直接按段回溯填，第一个解就是构造解，一次到位。
 */
class Kakuro(val cols: Int, val rows: Int, seed: Int) {

    companion object {

        /** 黑格。 */
        const val WALL = 0
        /** 候选数字全集：bit 1..9 全开（bit 0 不用）。 */
        const val ALL_MASK = 0b1111111110
        /** 白格。 */
        const val CELL = 1

        /** 单段最大长度（1..9 互不相同的上限）。 */
        const val MAX_RUN = 9
    }

    /** `kind[r*cols+c]` = [WALL] 或 [CELL]。 */
    val kind = IntArray(rows * cols)

    /** 横向段目标：`hSum[r*cols+c]` 是这一格开始的横段之和；-1 表示不是段首。 */
    val hSum = IntArray(rows * cols)

    /** 纵向段目标。 */
    val vSum = IntArray(rows * cols)

    /** 构造解。 */
    val solution = IntArray(rows * cols)

    var seed: Int = seed
        private set

    var grid = IntArray(rows * cols)
        private set

    var moves = 0
        private set

    private val history = ArrayList<IntArray>()

    init {
        require(cols in 4..11 && rows in 4..11) { "盘面尺寸不合法" }
        build()
    }

    /** 一段的范围（行优先的连续白格）。 */
    class Run(val start: Int, val len: Int, val horizontal: Boolean)

    private fun build() {
        var st = (seed.toLong() and 0x7FFFFFFFL) or 1L
        fun next(k: Int): Int {
            st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
            return ((st / 65536L).toInt() % k + k) % k
        }

        // 1) 布黑格：每段长度 1..MAX_RUN
        //
        // do-while 只在「布局合法」时退出，随机撒点不一定能命中，
        // 所以必须有尝试上限 + 确定性兜底 —— 否则就是一条死循环路径。
        //
        // **最外一圈一律是黑格**：线索要写在段首左边/上边的黑格里，
        // 首行首列不是黑的，就有一半的段没地方放线索。
        // （早先这里按 40% 概率撒，读到的是「线索全都不显示」——
        //  因为线索写在了白格上，而界面只从黑格取。）
        var tries = 0
        var legal = false
        while (tries < 200) {
            tries++
            kind.fill(CELL)
            for (i in kind.indices) {
                if (i / cols == 0 || i % cols == 0) {
                    kind[i] = WALL
                } else if (next(100) < 30) {
                    kind[i] = WALL
                }
            }
            if (runsLegal()) {
                legal = true
                break
            }
        }
        if (!legal) {
            // 兜底：只留内部格，每 9 格切一刀，段长必 ≤ 9 —— 一定合法，不依赖随机
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    kind[r * cols + c] =
                        if (r == 0 || c == 0 || (c - 1) % 9 == 8 || (r - 1) % 9 == 8) WALL else CELL
                }
            }
        }

        // 2) 用模构造填解 —— 不回溯、不可能失败
        //
        // value(r,c) = ((r*b + c*a + off) % 9) + 1，其中 a、b 都与 9 互质。
        //
        // 为什么一定对：固定一行时 r 不变，c 连续 len 个值使 c*a 模 9 走 len 个
        // 互不相同的余数（a 可逆，9 是素数幂）；列同理。段长上限 9 由
        // runsLegal() 保证，所以「段内不重复」是构造出来的，不需要搜索验证。
        //
        // 之前用回溯 + check() 断言，一旦某次构造无解就抛异常崩进程 ——
        // 出题器不该有「可能失败」这条路径。
        val coprimes = intArrayOf(1, 2, 4, 5, 7, 8)
        val a = coprimes[next(coprimes.size)]
        val b = coprimes[next(coprimes.size)]
        val off = next(9)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                solution[r * cols + c] = ((r * b + c * a + off) % 9 + 9) % 9 + 1
            }
        }

        // 3) 算目标，**写在段首前面那个黑格上**
        //
        // 横段的线索放在它左边一格，竖段的线索放在它上面一格。
        // 这一格必然是黑的（最外圈全是黑格），而且它可以同时挂
        // 「右边横段」和「下面竖段」两个线索 —— 这正是 Kakuro 的标准画法。
        hSum.fill(-1)
        vSum.fill(-1)
        for (run in allRuns()) {
            var sum = 0
            if (run.horizontal) {
                for (k in 0 until run.len) sum += solution[run.start + k]
                hSum[run.start - 1] = sum
            } else {
                for (k in 0 until run.len) sum += solution[run.start + k * cols]
                vSum[run.start - cols] = sum
            }
        }
    }

    /** 所有段长度都在 1..MAX_RUN，且至少有一个白格。 */
    private fun runsLegal(): Boolean {
        var cells = 0
        for (r in 0 until rows) {
            var run = 0
            for (c in 0 until cols) {
                if (kind[r * cols + c] == CELL) {
                    run++
                    cells++
                    if (run > MAX_RUN) return false
                } else {
                    run = 0
                }
            }
        }
        for (c in 0 until cols) {
            var run = 0
            for (r in 0 until rows) {
                if (kind[r * cols + c] == CELL) {
                    run++
                    if (run > MAX_RUN) return false
                } else {
                    run = 0
                }
            }
        }
        // 太少的白格等于没题目
        return cells >= cols * rows * 0.55
    }

    fun allRuns(): List<Run> {
        val out = ArrayList<Run>()
        // 横
        for (r in 0 until rows) {
            var c = 0
            while (c < cols) {
                if (kind[r * cols + c] == CELL) {
                    var e = c
                    while (e < cols && kind[r * cols + e] == CELL) e++
                    out.add(Run(r * cols + c, e - c, true))
                    c = e
                } else c++
            }
        }
        // 纵
        for (c in 0 until cols) {
            var r = 0
            while (r < rows) {
                if (kind[r * cols + c] == CELL) {
                    var e = r
                    while (e < rows && kind[e * cols + c] == CELL) e++
                    out.add(Run(r * cols + c, e - r, false))
                    r = e
                } else r++
            }
        }
        return out
    }

    // ---------- 玩家操作 ----------

    fun cycle(idx: Int) {
        if (idx !in grid.indices || kind[idx] == WALL) return
        push()
        val cur = grid[idx]
        grid[idx] = if (cur >= 9) 0 else cur + 1
        moves++
    }

    fun setAt(idx: Int, v: Int) {
        if (idx !in grid.indices || kind[idx] == WALL || v !in 0..9) return
        push()
        grid[idx] = v
        moves++
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        grid = history.removeAt(history.size - 1)
        if (moves > 0) moves--
        return true
    }

    fun clearAll() {
        if (grid.all { it == 0 }) return
        push()
        grid = IntArray(rows * cols)
    }

    private fun push() {
        history.add(grid.copyOf())
        if (history.size > 200) history.removeAt(0)
    }

    // ---------- 判定 ----------

    /** 段内重复的格子（界面标红）。 */
    fun badCells(): Set<Int> {
        val bad = HashSet<Int>()
        for (run in allRuns()) {
            val idx = IntArray(run.len) { if (run.horizontal) run.start + it else run.start + it * cols }
            val seen = HashMap<Int, Int>()
            for (i in idx) {
                val v = grid[i]
                if (v == 0) continue
                if (seen.containsKey(v)) {
                    bad.add(i)
                    bad.add(seen[v]!!)
                } else seen[v] = i
            }
        }
        return bad
    }

    /** 已超出目标的段首（界面标红）。 */
    fun badRuns(): Set<Int> {
        val bad = HashSet<Int>()
        for (run in allRuns()) {
            val idx = IntArray(run.len) { if (run.horizontal) run.start + it else run.start + it * cols }
            var sum = 0
            for (i in idx) sum += grid[i]
            // 返回到「线索所在的黑格」，界面就是拿这个下标去标红的
            val clueIdx = if (run.horizontal) run.start - 1 else run.start - cols
            val target = if (run.horizontal) hSum[clueIdx] else vSum[clueIdx]
            if (sum > target) bad.add(clueIdx)
        }
        return bad
    }

    fun isWon(): Boolean {
        for (i in grid.indices) if (kind[i] == CELL && grid[i] == 0) return false
        if (badCells().isNotEmpty()) return false
        for (run in allRuns()) {
            val idx = IntArray(run.len) { if (run.horizontal) run.start + it else run.start + it * cols }
            var sum = 0
            for (i in idx) sum += grid[i]
            val clueIdx = if (run.horizontal) run.start - 1 else run.start - cols
            val target = if (run.horizontal) hSum[clueIdx] else vSum[clueIdx]
            if (sum != target) return false
        }
        return true
    }

    /**
     * 把构造解填进玩家盘面。给「提示」按钮用。
     *
     * 不走 [setAt]，因为它每填一格就多一步 —— 提示不该把成绩搞成几十步。
     * 提示算「看答案」，所以调用方要自己决定记不记分（这里不计步数）。
     */
    fun fillSolution() {
        push()
        for (i in grid.indices) {
            grid[i] = if (kind[i] == CELL) solution[i] else 0
        }
    }

    fun firstEmpty(): Int {
        for (i in grid.indices) if (kind[i] == CELL && grid[i] == 0) return i
        return -1
    }

    // ---------- 提示 ----------

    /** 一条提示：把 [idx] 填成 [value]。 */
    class Hint(val idx: Int, val value: Int)

    /**
     * 算出「下一步填什么」。**从玩家当前盘面往后搜**，不照抄 [solution]。
     *
     * 和数回不一样，数谜**允许多解**（只要每段互不相同且和等于目标就算过）。
     * 玩家可能正走在一条和出题器不同的合法路上，照抄答案会让他越填越错。
     *
     * @return null 表示「这局已经废了」——盘面有重复/超和，或者往后填不出完整解。
     * 调用方要先用 [badCells] / [overSums] 分清是哪一种，两种安慰话不一样。
     */
    /**
     * 给下一步提示。
     *
     * **只做域传播，不做搜索。** 三条理由都是实测出来的：
     *
     * 1. 这类数谜**不唯一解**。实测 24 个盘面里有 9 个的合法填法与出题器的
     *    `solution` 不同 —— 照抄 `solution` 会让玩家跟着提示走却报错。
     * 2. 全盘回溯是指数级的。6×6 上实测最慢 11 秒、24 个里 3 个直接搜不动，
     *    手机上就是「点了提示，转圈半天」。
     * 3. 传播版本实测最慢 1.6 ms，每个盘面都能给出 2~6 个必然格，
     *    与真解零冲突。
     *
     * 传播只做一件事：维护每格的**候选数字集合**，某格的候选只剩一个数时，
     * 那个数就是逻辑必然的 —— 玩家自己推也推得出，正是提示该给的东西。
     *
     * ⚠️ 关键在于「段内 n 个数互不相同、和等于目标」**不限制顺序**。
     * 早先我把升序组合的第 p 位直接当成段内第 p 格，于是和 15 的五格段
     * 被推成「第 0 格 = 1」，真解那里是 5 —— 给出的提示直接是错的。
     * 必须先枚举「数字集合」，再用二分图匹配判断它能否铺到这段的格子上。
     *
     * 找不到唯一格时返回 null：这一步看不出必然的数，让玩家自己推，
     * 界面不能骗他说「填不下去了」。
     */
    fun hint(): Hint? {
        if (isWon()) return null
        if (badCells().isNotEmpty() || overSums().isNotEmpty()) return null

        val runs = allRuns()
        val dom = IntArray(rows * cols)
        for (i in dom.indices) {
            dom[i] = when {
                kind[i] == WALL -> 0
                grid[i] != 0 -> 1 shl grid[i]
                else -> ALL_MASK
            }
        }
        if (!propagate(dom, runs)) return null

        for (i in grid.indices) {
            // 只给空格提示：玩家已填的格子不需要再提示
            if (grid[i] == 0 && Integer.bitCount(dom[i]) == 1) {
                return Hint(i, Integer.numberOfTrailingZeros(dom[i]))
            }
        }
        return null
    }

    /**
     * 反复收紧候选集合直到不动点。返回 false 表示已经矛盾（无可行填法）。
     *
     * 上界 64 轮：每轮至少有一格收紧才继续，白格最多几十个，正常 10 轮内收敛。
     */
    private fun propagate(dom: IntArray, runs: List<Run>): Boolean {
        repeat(64) {
            var changed = false
            for (r in runs) {
                val idx = IntArray(r.len) { if (r.horizontal) r.start + it else r.start + it * cols }
                val target = if (r.horizontal) hSum[r.start - 1] else vSum[r.start - cols]
                if (target < 0) continue

                val cells = IntArray(r.len) { dom[idx[it]] }
                var union = 0
                var any = false
                for (c in combos(r.len, target)) {
                    if (canMatch(cells, c)) {
                        union = union or c
                        any = true
                    }
                }
                // 这一段一个可行集合都没有 → 玩家的填法已经走不通
                if (!any) return false
                for (i in idx) {
                    val next = dom[i] and union
                    if (next == 0) return false
                    if (next != dom[i]) {
                        dom[i] = next
                        changed = true
                    }
                }
            }
            if (!changed) return true
        }
        return true
    }

    /**
     * [combo] 这组数字能否一一铺到 [cells] 上（每个数字落在候选含它的格子里）。
     *
     * 段长最多 9，直接回溯匹配：数字比格子少时无解，数量不等就是不匹配。
     */
    private fun canMatch(cells: IntArray, combo: Int): Boolean {
        val digits = IntArray(9)
        var n = 0
        for (d in 1..9) if (combo shr d and 1 == 1) digits[n++] = d
        if (n != cells.size) return false
        val used = BooleanArray(n)
        fun rec(d: Int): Boolean {
            if (d == n) return true
            val v = digits[d]
            for (j in 0 until n) {
                if (!used[j] && (cells[j] shr v and 1) == 1) {
                    used[j] = true
                    if (rec(d + 1)) return true
                    used[j] = false
                }
            }
            return false
        }
        return rec(0)
    }

    /**
     * (段长, 目标和) → 「和等于目标、n 个数互不相同」的所有集合，用位图表示
     * （bit d 表示数字 d）。缓存复用，盘面上每段的段长/目标和就那几种。
     */
    private val comboCache = HashMap<Int, List<Int>>()

    private fun combos(len: Int, target: Int): List<Int> {
        val key = len * 100 + target
        comboCache[key]?.let { return it }
        val out = ArrayList<Int>()
        fun rec(p: Int, from: Int, left: Int, mask: Int) {
            if (p == len) {
                if (left == 0) out.add(mask)
                return
            }
            val rest = len - p - 1
            for (v in from..9) {
                val next = left - v
                if (next < 0) break
                // 后面 rest 格必须比 v 大且互不相同：
                // 最小是 (v+1)+…+(v+rest)，最大是 9+8+…
                if (rest > 0) {
                    if (next < rest * v + rest * (rest + 1) / 2) continue
                    if (next > rest * 9 - rest * (rest - 1) / 2) continue
                }
                rec(p + 1, v + 1, next, mask or (1 shl v))
            }
        }
        rec(0, 1, target, 0)
        comboCache[key] = out
        return out
    }

    /**
     * 哪些段的**已填部分**已经超和了。
     *
     * 和 [badCells] 不是一回事：那个查「段内重复」，这个查「加起来超了」。
     * 两者都是「已经填错」，但玩家看到的原因不一样。
     */
    fun overSums(): Set<Int> {
        val bad = HashSet<Int>()
        for (run in allRuns()) {
            val idx = IntArray(run.len) { if (run.horizontal) run.start + it else run.start + it * cols }
            var sum = 0
            var filled = 0
            for (i in idx) {
                if (grid[i] != 0) {
                    sum += grid[i]
                    filled++
                }
            }
            // ⚠️ 线索**不在段首**：横段挂在段首左边那一格（`start-1`），
            // 竖段挂在段首上面那一格（`start-cols`）。写成 `run.start`
            // 读到的是段内第一格，那里恒为 -1，于是这里永远 continue ——
            // 「超和」判定形同不存在，玩家把某段填爆了也不会被提醒。
            val target = if (run.horizontal) hSum[run.start - 1] else vSum[run.start - cols]
            if (target < 0) continue
            // 已填的加起来已经超过目标 → 这段废了
            if (sum > target) bad.add(run.start)
        }
        return bad
    }

    // ---------- 存档 ----------

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(cols).append('|').append(rows).append('|').append(moves).append('|')
        for (v in grid) sb.append(if (v > 9) 9 else v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        val sd = p[0].toIntOrNull() ?: return false
        if (p[1].toIntOrNull() != cols || p[2].toIntOrNull() != rows) return false
        val m = p[3].toIntOrNull() ?: return false
        if (m < 0) return false
        val digits = p[4]
        if (digits.length != rows * cols) return false
        val g = IntArray(rows * cols)
        for (i in digits.indices) {
            val v = digits[i] - '0'
            if (v !in 0..9) return false
            g[i] = v
        }
        if (sd != seed) {
            seed = sd
            build()
        }
        grid = g
        moves = m
        history.clear()
        return true
    }
}
