package com.qr2017.game.star

/**
 * 星之战规则层。纯 Kotlin，不碰 Android —— 一行断言就能钉死行为。
 *
 * 规则（单星）：
 * - 棋盘 n×n，划分为 n 个连通区域，一区一色
 * - 每行、每列、每区域**恰好一颗星**
 * - 星与星不能八邻接（含斜角）
 *
 * 由"每行恰好一颗"可推总星数 = n，所以区域数也必须正好 n。
 */
class StarBattle(val n: Int, val regions: IntArray) {

    init {
        require(n in 4..12) { "尺寸必须在 4..12 之间" }
        require(regions.size == n * n) { "区域数组长度必须是 n²" }
        for (i in regions.indices) {
            require(regions[i] in 0 until n) { "区域编号必须在 0..${n - 1}" }
        }
    }

    companion object {
        const val EMPTY = 0
        const val STAR = 1
        const val CROSS = 2
    }

    private val marks = IntArray(n * n)

    fun markAt(r: Int, c: Int): Int = marks[r * n + c]

    fun regionAt(r: Int, c: Int): Int = regions[r * n + c]

    /**
     * 点一下循环：空 → 星 → 叉 → 空。
     *
     * 三态循环而不是"左键放星/右键打叉"：手机没有右键，
     * 而长按已经留给"快速打叉"了（见 [toggleCross]）。
     */
    fun cycle(r: Int, c: Int) {
        val i = r * n + c
        marks[i] = when (marks[i]) {
            EMPTY -> STAR
            STAR -> CROSS
            else -> EMPTY
        }
    }

    /** 直接置为叉（长按用）。已经是叉就清掉。 */
    fun toggleCross(r: Int, c: Int) {
        val i = r * n + c
        marks[i] = if (marks[i] == CROSS) EMPTY else CROSS
    }

    /**
     * 直接把一格设成指定状态（滑动批量标记用）。
     *
     * 不用 [cycle]：划过一格时不知道它现在是什么状态，
     * 循环一次可能是星→叉→空，结果取决于运气。批量标记必须是幂等的 ——
     * 划两遍和划一遍结果一样，否则手指顺着滑回去就全乱了。
     */
    fun setMark(r: Int, c: Int, state: Int) {
        marks[r * n + c] = state
    }

    fun clearMarks() {
        for (i in marks.indices) marks[i] = EMPTY
    }

    fun starCount(): Int = marks.count { it == STAR }

    fun stars(): List<Int> = marks.indices.filter { marks[it] == STAR }

    /**
     * 列出当前所有冲突的星格（行列重复、区域重复、互相邻接）。
     *
     * 界面上把这些格子标红 —— 玩家自己数到一半忘了放过哪些，
     * 不给视觉反馈就只能重头查，那是最劝退的体验。
     */
    fun conflicts(): Set<Int> {
        val s = stars()
        val bad = HashSet<Int>()
        val byRow = HashMap<Int, MutableList<Int>>()
        val byCol = HashMap<Int, MutableList<Int>>()
        val byReg = HashMap<Int, MutableList<Int>>()
        for (i in s) {
            byRow.getOrPut(i / n) { ArrayList() }.add(i)
            byCol.getOrPut(i % n) { ArrayList() }.add(i)
            byReg.getOrPut(regions[i]) { ArrayList() }.add(i)
        }
        for (g in listOf(byRow, byCol, byReg)) {
            for ((_, list) in g) if (list.size > 1) bad.addAll(list)
        }
        // 八邻接：只可能是相邻两行之间
        for (a in s) {
            for (b in s) {
                if (a >= b) continue
                val dr = kotlin.math.abs(a / n - b / n)
                val dc = kotlin.math.abs(a % n - b % n)
                if (dr <= 1 && dc <= 1) {
                    bad.add(a)
                    bad.add(b)
                }
            }
        }
        return bad
    }

    /** 是否已经完成（n 颗星，行列区各一颗，互不邻接）。 */
    fun isSolved(): Boolean {
        val s = stars()
        if (s.size != n) return false
        val rows = HashSet<Int>()
        val cols = HashSet<Int>()
        val regs = HashSet<Int>()
        for (i in s) {
            if (!rows.add(i / n)) return false
            if (!cols.add(i % n)) return false
            if (!regs.add(regions[i])) return false
        }
        for (a in s) {
            for (b in s) {
                if (a >= b) continue
                val dr = kotlin.math.abs(a / n - b / n)
                val dc = kotlin.math.abs(a % n - b % n)
                if (dr <= 1 && dc <= 1) return false
            }
        }
        return true
    }

    // ---------- 推理辅助 ----------

    /**
     * 某一列的"必然星"格：如果某列只剩一个候选，那格一定是星。
     *
     * 只做一层最简单的推理，够用于"提示"功能的第一步；
     * 完整求解器在 [StarSolver] 里。
     */
    fun rowFilled(r: Int): Boolean = stars().any { it / n == r }

    fun colFilled(c: Int): Boolean = stars().any { it % n == c }

    fun regionFilled(reg: Int): Boolean = stars().any { regions[it] == reg }
}
