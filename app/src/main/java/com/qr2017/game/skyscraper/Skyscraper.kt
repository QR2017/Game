package com.qr2017.game.skyscraper

/**
 * 摩天楼（Skyscrapers）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * n×n 的盘面，每行每列都要把 1..n 各放一次（拉丁方）。
 * 盘面外面四边的数字，表示**从那个方向看过去能看到几栋楼**：
 * 矮的被高的挡住，所以只有比前面所有楼都高的才看得见。
 *
 * ## 出题方式：先排好楼，再数线索
 *
 * 和数方同一套路 —— 先用回溯随机填出一个合法拉丁方（那本身就是解），
 * 再把它的四条边各自的可见数写成线索。
 *
 * 于是「这题一定有解」不是搜出来的，是**构造出来的**。
 * 多解是允许的：玩家只要满足「拉丁方 + 所有线索」就算过关，不要求和我这组解一致。
 */
class Skyscraper(val n: Int, seed: Int) {

    companion object {
        /**
         * 提示搜索的节点预算。
         *
         * 拉丁方回溯虽然剪枝很凶，但**玩家填错一个数字**就可能让整棵树变成
         * 「搜到穷尽也找不到解」。没有上限就是无限等，提示线程卡死，
         * 玩家看到的「算着呢…」永不消失。宁可说「搜不动」，不能卡住。
         */
        const val HINT_BUDGET = 1_000_000

        const val EMPTY = 0
    }

    /** 构造解：一个合法拉丁方。 */
    val solution = IntArray(n * n)

    /** 线索：0..n-1 上 / n..2n-1 下 / 2n..3n-1 左 / 3n..4n-1 右。 */
    val clues = IntArray(4 * n)

    var seed: Int = seed
        private set

    /** 玩家填的盘面，0 表示空。 */
    var grid = IntArray(n * n)
        private set

    var moves = 0
        private set

    private val history = ArrayList<IntArray>()

    init {
        require(n in 4..6) { "边长只能是 4、5、6" }
        build()
    }

    // ---------- 生成 ----------

    private fun build() {
        solution.fill(0)
        var st = (seed.toLong() and 0x7FFFFFFFL) or 1L
        fun next(k: Int): Int {
            st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
            return ((st / 65536L).toInt() % k + k) % k
        }

        fun ok(idx: Int, v: Int): Boolean {
            val r = idx / n
            val c = idx % n
            for (i in 0 until n) {
                if (solution[r * n + i] == v) return false
                if (solution[i * n + c] == v) return false
            }
            return true
        }

        fun fill(idx: Int): Boolean {
            if (idx == n * n) return true
            val order = (1..n).toMutableList()
            for (i in order.indices.reversed()) {
                if (i == 0) break
                val j = next(i + 1)
                val t = order[i]
                order[i] = order[j]
                order[j] = t
            }
            for (v in order) {
                if (!ok(idx, v)) continue
                solution[idx] = v
                if (fill(idx + 1)) return true
                solution[idx] = 0
            }
            return false
        }
        // n ≤ 6 时回溯很深但分支极少，实测毫秒级；即使失败也只会是空盘，测试会抓到
        fill(0)

        for (i in 0 until n) {
            clues[i] = visibleTop(i)
            clues[n + i] = visibleBottom(i)
            clues[2 * n + i] = visibleLeft(i)
            clues[3 * n + i] = visibleRight(i)
        }
    }

    /** 从上面往下看第 c 列。 */
    fun visibleTop(c: Int): Int {
        var max = 0
        var cnt = 0
        for (r in 0 until n) {
            val v = solution[r * n + c]
            if (v > max) {
                max = v
                cnt++
            }
        }
        return cnt
    }

    fun visibleBottom(c: Int): Int {
        var max = 0
        var cnt = 0
        for (r in n - 1 downTo 0) {
            val v = solution[r * n + c]
            if (v > max) {
                max = v
                cnt++
            }
        }
        return cnt
    }

    fun visibleLeft(r: Int): Int {
        var max = 0
        var cnt = 0
        for (c in 0 until n) {
            val v = solution[r * n + c]
            if (v > max) {
                max = v
                cnt++
            }
        }
        return cnt
    }

    fun visibleRight(r: Int): Int {
        var max = 0
        var cnt = 0
        for (c in n - 1 downTo 0) {
            val v = solution[r * n + c]
            if (v > max) {
                max = v
                cnt++
            }
        }
        return cnt
    }

    // ---------- 玩家操作 ----------

    /** 点一下：0 → 1 → … → n → 0 循环。 */
    fun cycle(idx: Int) {
        if (idx !in grid.indices) return
        push()
        val cur = grid[idx]
        grid[idx] = if (cur >= n) EMPTY else cur + 1
        moves++
    }

    fun setAt(idx: Int, v: Int) {
        if (idx !in grid.indices || v < 0 || v > n) return
        push()
        grid[idx] = v
        moves++
    }

    fun clearAt(idx: Int) {
        if (idx !in grid.indices || grid[idx] == EMPTY) return
        push()
        grid[idx] = EMPTY
        moves++
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        grid = history.removeAt(history.size - 1)
        if (moves > 0) moves--
        return true
    }

    fun clearAll() {
        if (grid.all { it == EMPTY }) return
        push()
        grid = IntArray(n * n)
    }

    private fun push() {
        history.add(grid.copyOf())
        if (history.size > 200) history.removeAt(0)
    }

    // ---------- 判定 ----------

    /** 行/列里重复的格子下标（界面标红用）。 */
    fun badCells(): Set<Int> {
        val bad = HashSet<Int>()
        for (r in 0 until n) {
            for (c in 0 until n) {
                val v = grid[r * n + c]
                if (v == EMPTY) continue
                var dup = false
                for (k in 0 until n) {
                    if (k != c && grid[r * n + k] == v) dup = true
                    if (k != r && grid[k * n + c] == v) dup = true
                }
                if (dup) bad.add(r * n + c)
            }
        }
        return bad
    }

    /**
     * 已经被违反的线索下标（0..4n-1）。
     *
     * 只在**整行/整列填满**时才判 —— 填一半的行必然「看不见那么多」，提前标红是噪音。
     */
    fun badClues(): Set<Int> {
        val bad = HashSet<Int>()
        for (c in 0 until n) {
            if (colFilled(c)) {
                if (countTop(c) != clues[c]) bad.add(c)
                if (countBottom(c) != clues[n + c]) bad.add(n + c)
            }
        }
        for (r in 0 until n) {
            if (rowFilled(r)) {
                if (countLeft(r) != clues[2 * n + r]) bad.add(2 * n + r)
                if (countRight(r) != clues[3 * n + r]) bad.add(3 * n + r)
            }
        }
        return bad
    }

    private fun rowFilled(r: Int): Boolean {
        for (c in 0 until n) if (grid[r * n + c] == EMPTY) return false
        return true
    }

    private fun colFilled(c: Int): Boolean {
        for (r in 0 until n) if (grid[r * n + c] == EMPTY) return false
        return true
    }

    private fun countTop(c: Int): Int {
        var max = 0
        var cnt = 0
        for (r in 0 until n) {
            val v = grid[r * n + c]
            if (v > max) {
                max = v
                cnt++
            }
        }
        return cnt
    }

    private fun countBottom(c: Int): Int {
        var max = 0
        var cnt = 0
        for (r in n - 1 downTo 0) {
            val v = grid[r * n + c]
            if (v > max) {
                max = v
                cnt++
            }
        }
        return cnt
    }

    private fun countLeft(r: Int): Int {
        var max = 0
        var cnt = 0
        for (c in 0 until n) {
            val v = grid[r * n + c]
            if (v > max) {
                max = v
                cnt++
            }
        }
        return cnt
    }

    private fun countRight(r: Int): Int {
        var max = 0
        var cnt = 0
        for (c in n - 1 downTo 0) {
            val v = grid[r * n + c]
            if (v > max) {
                max = v
                cnt++
            }
        }
        return cnt
    }

    /** 整盘合法（拉丁方 + 线索全对）。 */
    fun isWon(): Boolean {
        if (grid.any { it == EMPTY }) return false
        for (r in 0 until n) {
            val seen = HashSet<Int>()
            for (c in 0 until n) if (!seen.add(grid[r * n + c])) return false
        }
        for (c in 0 until n) {
            val seen = HashSet<Int>()
            for (r in 0 until n) if (!seen.add(grid[r * n + c])) return false
        }
        for (i in 0 until n) {
            if (countTop(i) != clues[i]) return false
            if (countBottom(i) != clues[n + i]) return false
            if (countLeft(i) != clues[2 * n + i]) return false
            if (countRight(i) != clues[3 * n + i]) return false
        }
        return true
    }

    /** 悬停提示：返回一个空格的下标（按行优先），没有就 -1。 */
    fun firstEmpty(): Int = grid.indexOfFirst { it == EMPTY }

    // ---------- 提示 ----------

    /** 一条提示：把 [idx] 填成 [value]。 */
    class Hint(val idx: Int, val value: Int)

    /**
     * 算出「下一步填什么」。**从玩家当前盘面往后搜**，不照抄 [solution]。
     *
     * 线索只约束「四条边看过去的可见数」，满足它的拉丁方通常不止一个，
     * 玩家完全可能正走在另一条合法解上。照抄出题器那组会让他越填越错。
     *
     * @return null 表示这局已经废了：盘面已违反拉丁方/线索，或往后填不出完整解。
     */
    /**
     * 上一次 [hint] 是否因为**预算耗尽**而放弃。
     * 界面要靠它区分「这局走不通」和「这局太难搜」。
     */
    var hintGaveUp = false
        private set

    fun hint(): Hint? {
        hintGaveUp = false
        if (isWon()) return null
        if (badClues().isNotEmpty()) return null
        // 拉丁方重复也算废：badClues 只看线索，重复得单独查
        if (hasLatinConflict()) return null

        val work = grid.copyOf()
        if (!fill(work, 0, intArrayOf(HINT_BUDGET))) {
            hintGaveUp = true
            return null
        }
        for (i in grid.indices) if (grid[i] != work[i]) return Hint(i, work[i])
        return null
    }

    /** 同行同列有没有重复的数字（只看已填的）。 */
    fun hasLatinConflict(): Boolean {
        for (r in 0 until n) {
            val seen = HashSet<Int>()
            for (c in 0 until n) {
                val v = grid[r * n + c]
                if (v != EMPTY && !seen.add(v)) return true
            }
        }
        for (c in 0 until n) {
            val seen = HashSet<Int>()
            for (r in 0 until n) {
                val v = grid[r * n + c]
                if (v != EMPTY && !seen.add(v)) return true
            }
        }
        return false
    }

    private fun fill(a: IntArray, from: Int, budget: IntArray): Boolean {
        if (--budget[0] < 0) return false
        var idx = from
        while (idx < n * n && a[idx] != EMPTY) idx++
        if (idx == n * n) return true

        val r = idx / n
        val c = idx % n
        for (v in 1..n) {
            var clash = false
            for (k in 0 until n) {
                if (a[r * n + k] == v || a[k * n + c] == v) {
                    clash = true
                    break
                }
            }
            if (clash) continue
            a[idx] = v
            // 这一格填完后，它所在的行/列可能刚好填满了 —— 那就立刻验线索。
            // 只在填满时验是关键：半行算出来的可见数没有意义，提前验会误杀。
            val rowFull = (0 until n).all { a[r * n + it] != EMPTY }
            val colFull = (0 until n).all { a[it * n + c] != EMPTY }
            val ok = (!rowFull || lineOk(a, r, true)) && (!colFull || lineOk(a, c, false))
            if (ok && fill(a, idx + 1, budget)) return true
            a[idx] = EMPTY
        }
        return false
    }

    /** 某一行/列的四个方向可见数是否都对得上线索。 */
    private fun lineOk(a: IntArray, k: Int, row: Boolean): Boolean {
        fun cells(): IntArray =
            IntArray(n) { if (row) a[k * n + it] else a[it * n + k] }

        val seq = cells()
        var max = 0
        var ltr = 0
        for (v in seq) if (v > max) {
            max = v
            ltr++
        }
        max = 0
        var rtl = 0
        for (i in n - 1 downTo 0) {
            val v = seq[i]
            if (v > max) {
                max = v
                rtl++
            }
        }
        return if (row) {
            ltr == clues[2 * n + k] && rtl == clues[3 * n + k]
        } else {
            ltr == clues[k] && rtl == clues[n + k]
        }
    }

    // ---------- 存档 ----------

    /** `seed|n|moves|盘面数字`（0 表示空）。线索可由 seed 复现，不必存。 */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(n).append('|').append(moves).append('|')
        for (v in grid) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 4) return false
        val sd = p[0].toIntOrNull() ?: return false
        if (p[1].toIntOrNull() != n) return false
        val m = p[2].toIntOrNull() ?: return false
        if (m < 0) return false
        val digits = p[3]
        if (digits.length != n * n) return false

        val g = IntArray(n * n)
        for (i in digits.indices) {
            val v = digits[i] - '0'
            if (v < 0 || v > n) return false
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
