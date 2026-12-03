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
