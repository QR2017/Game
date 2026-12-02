package com.qr2017.game.futoshiki

/**
 * 不等式（Futoshiki）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * n×n 盘面，每行每列 1..n 各一次（拉丁方）。
 * 相邻两格之间偶尔有个 `<` 或 `>`，表示这两格的**大小关系必须成立**。
 *
 * ## 出题方式：先排好解，再从解里取线索
 *
 * 和数方、摩天楼一致 —— 先回溯填一个合法拉丁方（那就是解），
 * 然后**只从解里挑选真实成立的不等式**当线索。
 *
 * 于是「这题一定有解」是构造出来的。多解允许：玩家只要满足
 * 「拉丁方 + 全部不等式」就过关。
 *
 * ## 为什么要限制线索条数
 *
 * 线索越多题越简单（甚至唯一解）。太少则多解到玩家晕。
 * 这里按 `n*3` 条左右取，且**跳过已经由拉丁方强制的那些**
 * （同行同列必然不同值，但它们之间没有直接不等式）。
 */
class Futoshiki(val n: Int, seed: Int) {

    companion object {
        const val EMPTY = 0

        /** 不等式的方向常量。 */
        const val NONE = 0
        const val LESS = 1
        const val GREATER = 2
    }

    /** 构造解。 */
    val solution = IntArray(n * n)

    /**
     * 横向不等式：`h[r * (n-1) + c]` 表示格 (r,c) 与 (r,c+1) 的关系，
     * 取值见 [LESS] / [GREATER] / [NONE]。
     */
    val h = IntArray(n * (n - 1))

    /** 纵向不等式：`v[r * n + c]` 表示 (r,c) 与 (r+1,c) 的关系。 */
    val v = IntArray((n - 1) * n)

    var seed: Int = seed
        private set

    var grid = IntArray(n * n)
        private set

    var moves = 0
        private set

    private val history = ArrayList<IntArray>()

    init {
        require(n in 4..6) { "边长只能是 4、5、6" }
        build()
    }

    private fun build() {
        solution.fill(0)
        var st = (seed.toLong() and 0x7FFFFFFFL) or 1L
        fun next(k: Int): Int {
            st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
            return ((st / 65536L).toInt() % k + k) % k
        }

        fun ok(idx: Int, value: Int): Boolean {
            val r = idx / n
            val c = idx % n
            for (i in 0 until n) {
                if (solution[r * n + i] == value) return false
                if (solution[i * n + c] == value) return false
            }
            return true
        }

        fun fill(idx: Int): Boolean {
            if (idx == n * n) return true
            val order = (1..n).toMutableList()
            for (i in order.indices.reversed()) {
                if (i == 0) break
                val j = next(i + 1)
                val t = order[i]; order[i] = order[j]; order[j] = t
            }
            for (value in order) {
                if (!ok(idx, value)) continue
                solution[idx] = value
                if (fill(idx + 1)) return true
                solution[idx] = 0
            }
            return false
        }
        fill(0)

        // 线索：从解里随机挑相邻对，只记录真实成立的关系
        h.fill(NONE)
        v.fill(NONE)
        val want = n * 3
        var placed = 0
        var guard = 0
        while (placed < want && guard < want * 40) {
            guard++
            if (next(2) == 0) {
                // 横向
                val r = next(n)
                val c = next(n - 1)
                val i = r * (n - 1) + c
                if (h[i] != NONE) continue
                val a = solution[r * n + c]
                val b = solution[r * n + c + 1]
                h[i] = if (a < b) LESS else GREATER
                placed++
            } else {
                // 纵向
                val r = next(n - 1)
                val c = next(n)
                val i = r * n + c
                if (v[i] != NONE) continue
                val a = solution[r * n + c]
                val b = solution[(r + 1) * n + c]
                v[i] = if (a < b) LESS else GREATER
                placed++
            }
        }
    }

    fun idx(r: Int, c: Int) = r * n + c

    /** 横向关系：格 (r,c) 与 (r,c+1)。 */
    fun hAt(r: Int, c: Int): Int = if (c >= n - 1) NONE else h[r * (n - 1) + c]

    /** 纵向关系：格 (r,c) 与 (r+1,c)。 */
    fun vAt(r: Int, c: Int): Int = if (r >= n - 1) NONE else v[r * n + c]

    // ---------- 玩家操作 ----------

    fun cycle(idx: Int) {
        if (idx !in grid.indices) return
        push()
        val cur = grid[idx]
        grid[idx] = if (cur >= n) EMPTY else cur + 1
        moves++
    }

    /** 直接设定某格的数字（0 表示清空）。 */
    fun setAt(idx: Int, value: Int) {
        if (idx !in grid.indices || value < 0 || value > n) return
        push()
        grid[idx] = value
        moves++
    }

    fun clearAt(idx: Int) {
        if (idx !in grid.indices || grid[idx] == EMPTY) return
        push()
        grid[idx] = EMPTY
        moves++
    }

    fun clearAll() {
        if (grid.all { it == EMPTY }) return
        push()
        grid = IntArray(n * n)
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        grid = history.removeAt(history.size - 1)
        if (moves > 0) moves--
        return true
    }

    private fun push() {
        history.add(grid.copyOf())
        if (history.size > 200) history.removeAt(0)
    }

    // ---------- 判定 ----------

    /** 同行/同列重复的格子。 */
    fun badCells(): Set<Int> {
        val bad = HashSet<Int>()
        for (r in 0 until n) {
            for (c in 0 until n) {
                val value = grid[r * n + c]
                if (value == EMPTY) continue
                for (k in 0 until n) {
                    if (k != c && grid[r * n + k] == value) bad.add(r * n + c)
                    if (k != r && grid[k * n + c] == value) bad.add(r * n + c)
                }
            }
        }
        return bad
    }

    /**
     * 被违反的不等式。
     *
     * 只在这两格**都填了**的时候才判 —— 一格空着谈不上违反。
     *
     * 返回的 key：横向是 `r*(n-1)+c`，纵向要加上 `n*(n-1)` 偏移，
     * 这样两类不冲突（界面按这个 key 找位置）。
     */
    fun badConstraints(): Set<Int> {
        val bad = HashSet<Int>()
        val offset = n * (n - 1)
        for (r in 0 until n) {
            for (c in 0 until n - 1) {
                val rel = h[r * (n - 1) + c]
                if (rel == NONE) continue
                val a = grid[r * n + c]
                val b = grid[r * n + c + 1]
                if (a == EMPTY || b == EMPTY) continue
                val ok = if (rel == LESS) a < b else a > b
                if (!ok) bad.add(r * (n - 1) + c)
            }
        }
        for (r in 0 until n - 1) {
            for (c in 0 until n) {
                val rel = v[r * n + c]
                if (rel == NONE) continue
                val a = grid[r * n + c]
                val b = grid[(r + 1) * n + c]
                if (a == EMPTY || b == EMPTY) continue
                val ok = if (rel == LESS) a < b else a > b
                if (!ok) bad.add(offset + r * n + c)
            }
        }
        return bad
    }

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
        return badConstraints().isEmpty()
    }

    fun firstEmpty(): Int = grid.indexOfFirst { it == EMPTY }

    // ---------- 存档 ----------

    /** `seed|n|moves|盘面数字`。线索可由 seed 复现。 */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(n).append('|').append(moves).append('|')
        for (value in grid) sb.append(value)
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
            val value = digits[i] - '0'
            if (value < 0 || value > n) return false
            g[i] = value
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
