package com.qr2017.game.star

/**
 * 星之战规则层。纯 Kotlin，不碰 Android —— 一行断言就能钉死行为。
 *
 * 规则：
 * - 棋盘 n×n，划分为 n 个连通区域，一区一色
 * - 每行、每列、每区域**恰好 [per]** 颗星（单星 per=1，双星 per=2）
 * - 星与星不能八邻接（含斜角）
 *
 * 总星数 = n × per，区域数始终是 n。
 *
 * 双星不是"把 1 改成 2"那么简单：每行有两个位置，组合数从 n 涨到
 * C(n,2)²，排除推理的难度是数量级上的差别。但规则层的判定逻辑是同一套，
 * 只是把"恰好一颗"换成"恰好 per 颗"，所以对外仍是一个类。
 */
class StarBattle(val n: Int, val regions: IntArray, val per: Int = 1) {

    init {
        require(per in 1..3) { "每行星数只能是 1、2 或 3" }
        // 双星要从 8 起：星不八邻接，棋盘最多 ⌈n/2⌉² 个星位，
        // 6×6 只有 9 个位置而双星要 12 颗 —— 数学上排不下。
        val minSize = if (per == 1) 4 else 6
        require(n in minSize..12) { "尺寸必须在 $minSize..12 之间" }
        require(regions.size == n * n) { "区域数组长度必须是 n²" }
        for (i in regions.indices) {
            require(regions[i] in 0 until n) { "区域编号必须在 0..${n - 1}" }
        }
        // 星位数上限：⌈n/2⌉²，因为星不能八邻接（相当于在 2×2 块里最多一个）
        val maxStars = ((n + 1) / 2) * ((n + 1) / 2)
        require(n * per <= maxStars) { "星数超出上限：${n * per} > $maxStars" }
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
        // 单星时超过 1 个就冲突，双星时超过 2 个才冲突
        for (g in listOf(byRow, byCol, byReg)) {
            for ((_, list) in g) if (list.size > per) bad.addAll(list)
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

    /** 是否已经完成（n×per 颗星，行列区各 per 颗，互不邻接）。 */
    fun isSolved(): Boolean {
        val s = stars()
        if (s.size != n * per) return false
        // 不能用 HashSet 去重判断了：双星时同一行允许两颗，
        // 改为计数，每行/列/区都必须正好 per 颗
        val rows = IntArray(n)
        val cols = IntArray(n)
        val regs = IntArray(n)
        for (i in s) {
            rows[i / n]++
            cols[i % n]++
            regs[regions[i]]++
        }
        if (rows.any { it != per }) return false
        if (cols.any { it != per }) return false
        if (regs.any { it != per }) return false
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
    fun rowFilled(r: Int): Boolean = stars().count { it / n == r } >= per

    fun colFilled(c: Int): Boolean = stars().count { it % n == c } >= per

    fun regionFilled(reg: Int): Boolean = stars().count { regions[it] == reg } >= per
}
