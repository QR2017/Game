package com.qr2017.game

import com.qr2017.game.core.WrapLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自动换行的分行算法。
 *
 * 这段逻辑决定了陆战棋布阵那 12 个兵种按钮会不会重叠或被裁掉。
 * 它只吃整数、不碰 Android 类型，所以能在这里直接跑（见 `WrapLayout` 的注释）。
 *
 * 边界三条各自钉死：**放不下就换行**、**单个超宽独占一行**、**间距只在并排时算**。
 *
 * ⚠️ [WrapLayout.lines] 返回的是 `[起, 止)` **区间**，不是下标列表。
 * 第一次写这个测试时我直接 flatten 了区间，四条用例全红 —— 算法没问题，
 * 是断言写错了。所以下面统一先过 [expand] 再比。
 */
class WrapLayoutTest {

    /** 区间 `[a,b)` → 实际下标列表。 */
    private fun expand(ranges: List<IntArray>): List<List<Int>> =
        ranges.map { r -> (r[0] until r[1]).toList() }

    private fun rows(widths: IntArray, limit: Int, gap: Int = 0): List<List<Int>> =
        expand(WrapLayout.lines(widths, limit, gap))

    /** 每行的实际占宽，用来验「不溢出」。 */
    private fun widthsOf(rows: List<List<Int>>, widths: IntArray, gap: Int): List<Int> =
        rows.map { row ->
            row.withIndex().sumOf { (k, i) -> widths[i] + (if (k > 0) gap else 0) }
        }

    @Test
    fun `全部放得下就是一行`() {
        // 4 个 20 + 3 个 6 间距 = 98 ≤ 100
        assertEquals(listOf(listOf(0, 1, 2, 3)), rows(intArrayOf(20, 20, 20, 20), 100, 6))
    }

    @Test
    fun `放不下就换行且不丢项`() {
        // 20+6+20 = 46 > 40 → 每行只能一个
        val r = rows(intArrayOf(20, 20, 20, 20), 40, 6)
        assertEquals(4, r.size)
        assertEquals(listOf(listOf(0), listOf(1), listOf(2), listOf(3)), r)
    }

    @Test
    fun `间距只在同一行里占位`() {
        // 18+6+18 = 42：limit=41 放不下要换行，limit=42 刚好放得下
        assertEquals(listOf(listOf(0), listOf(1)), rows(intArrayOf(18, 18), 41, 6))
        assertEquals(listOf(listOf(0, 1)), rows(intArrayOf(18, 18), 42, 6))
    }

    @Test
    fun `单个子项比可用宽度还宽时独占一行`() {
        val r = rows(intArrayOf(10, 200, 10), 50, 0)
        // 超宽那个不能被裁掉，也不能吞掉别人
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), r)
    }

    @Test
    fun `空列表返回空`() {
        assertEquals(emptyList<List<Int>>(), rows(intArrayOf(), 100, 0))
    }

    @Test
    fun `零宽项可以挤在一行`() {
        // GONE 的项在调用方已被过滤，这里验证「宽度 0」本身不炸
        assertEquals(listOf(listOf(0, 1, 2)), rows(intArrayOf(0, 0, 0), 100, 0))
    }

    @Test
    fun `一行占宽含行内间距`() {
        val w = intArrayOf(10, 20, 30)
        assertEquals(10, WrapLayout.rowWidth(w, intArrayOf(0, 1), 6))
        // 行区间是 [起, 止)，所以 [1,2) 只有第 1 项
        assertEquals(20, WrapLayout.rowWidth(w, intArrayOf(1, 2), 6))
        assertEquals(72, WrapLayout.rowWidth(w, intArrayOf(0, 3), 6)) // 10+6+20+6+30
    }

    /**
     * 兵种按钮的真实场景：12 项、每项约 56dp、间距 6dp。
     *
     * 竖屏 360dp 时排成 3 行；横屏左栏（约 143dp）会排成 6 行 —— 更窄但**不漏项**。
     * 无论如何每一项都必须出现且只出现一次，这是「按钮会不会消失」的底线。
     */
    @Test
    fun `十二个兵种按钮在各种宽度下都完整保留`() {
        val widths = IntArray(12) { 56 }
        for (limit in listOf(143, 210, 360, 720, 1000)) {
            val r = rows(widths, limit, 6)
            assertEquals("limit=$limit 有项丢失: $r", (0 until 12).toList(), r.flatten())
            // 每行实际占宽不得超过可用宽度（56 远小于各档宽度，不该出现溢出）
            for ((k, w) in widthsOf(r, widths, 6).withIndex()) {
                assertTrue("limit=$limit 第 $k 行占宽 $w 溢出", w <= limit)
            }
        }
    }

    /** 每行的项必须连续，且从头开始、拼起来正好覆盖全部。 */
    @Test
    fun `行内下标必须连续`() {
        val r = rows(IntArray(12) { 56 }, 200, 6)
        assertEquals("第一行应从第 0 项开始: $r", 0, r.first().first())
        for (row in r) {
            for (i in 1 until row.size) {
                assertEquals("行内下标应连续: $row", row[i], row[i - 1] + 1)
            }
        }
        assertEquals((0 until 12).toList(), r.flatten())
    }

    /** 行数必须随可用宽度单调不增：宽度变大，行数不能反而变多。 */
    @Test
    fun `可用宽度越大行数越少`() {
        val widths = IntArray(12) { 56 }
        var last = Int.MAX_VALUE
        for (limit in listOf(100, 143, 200, 300, 400, 800, 2000)) {
            val n = WrapLayout.lines(widths, limit, 6).size
            assertTrue("limit=$limit 行数 $n 多于更窄时的 $last", n <= last)
            last = n
        }
    }
}
