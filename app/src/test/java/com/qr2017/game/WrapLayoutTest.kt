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
 */
class WrapLayoutTest {

    private fun rows(widths: IntArray, limit: Int, gap: Int = 0): List<List<Int>> =
        WrapLayout.lines(widths, limit, gap).map { it.toList() }.toList()

    @Test
    fun `全部放得下就是一行`() {
        // 4 个 20 + 3 个 6 间距 = 98 ≤ 100
        assertEquals(listOf(listOf(0, 4)), rows(intArrayOf(20, 20, 20, 20), 100, 6))
    }

    @Test
    fun `放不下就换行且不丢项`() {
        // 每行最多 2 个（20+6+20=46 > 40，所以其实一行只能放 1 个 + 间距）
        val r = rows(intArrayOf(20, 20, 20, 20), 40, 6)
        // 20+6+20 = 46 > 40 → 每行一个
        assertEquals(4, r.size)
        // 所有项都在，没有丢也没有重复
        val flat = r.flatten()
        assertEquals(listOf(0, 1, 2, 3), flat)
    }

    @Test
    fun `间距只在同一行里占位`() {
        // 两个 18 + 一个 6 = 42 ≤ 50，一行放下；若把行尾间距也算进去就到 48 仍然够，
        // 但关键在于 limit=41 时必须换行（18+6+18=42 > 41）
        assertEquals(listOf(listOf(0, 1), listOf(1, 2)), rows(intArrayOf(18, 18), 41, 6))
        assertEquals(listOf(listOf(0, 2)), rows(intArrayOf(18, 18), 42, 6))
    }

    @Test
    fun `单个子项比可用宽度还宽时独占一行`() {
        val r = rows(intArrayOf(10, 200, 10), 50, 0)
        // 超宽那个不能被裁掉，也不能吞掉别人
        val flat = r.flatten()
        assertEquals(listOf(0, 1, 2), flat)
        assertTrue("超宽项必须自成一行", r.any { it == listOf(1) })
    }

    @Test
    fun `空列表返回空`() {
        assertEquals(emptyList<List<Int>>(), rows(intArrayOf(), 100, 0))
    }

    @Test
    fun `零宽项可以挤在一行`() {
        // GONE 的项在调用方已被过滤，这里验证「宽度 0」本身不炸
        assertEquals(listOf(listOf(0, 3)), rows(intArrayOf(0, 0, 0), 100, 0))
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
     * 竖屏 360dp 时应排成 5 行左右；横屏左栏（约 340dp 的 42%≈143dp）时应更窄，
     * 但**无论如何每一项都必须出现且只出现一次** —— 这是「按钮会不会消失」的底线。
     */
    @Test
    fun `十二个兵种按钮在各种宽度下都完整保留`() {
        val widths = IntArray(12) { 56 }
        for (limit in listOf(143, 210, 360, 720, 1000)) {
            val r = rows(widths, limit, 6)
            val flat = r.flatten()
            assertEquals("limit=$limit 有项丢失: $r", (0 until 12).toList(), flat)
            // 每行实际占宽不得超过可用宽度（除非单项本身就超宽，这里 56 远小于各档宽度）
            for (row in r) {
                val w = WrapLayout.rowWidth(widths, row.toIntArray(), 6)
                assertTrue("limit=$limit 行 $row 占宽 $w 溢出", w <= limit)
            }
        }
    }

    /** 每行的项必须连续：不能出现「0,2 一行 / 1,3 一行」这种穿插。 */
    @Test
    fun `行内下标必须连续`() {
        val r = rows(IntArray(12) { 56 }, 200, 6)
        // 第一行必须从 0 开始
        assertEquals("第一行应从第 0 项开始: $r", 0, r.first().first())
        for (row in r) {
            val arr = row.toIntArray()
            for (i in 1 until arr.size) {
                assertEquals("行内下标应连续: $row", arr[i], arr[i - 1] + 1)
            }
        }
        // 拼起来必须正好是 0..11，一项不多一项不少
        assertEquals((0 until 12).toList(), r.flatten())
    }
}
