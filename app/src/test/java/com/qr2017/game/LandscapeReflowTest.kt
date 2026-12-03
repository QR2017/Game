package com.qr2017.game

import com.qr2017.game.core.LandscapeReflow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 横屏重排的判定规则。
 *
 * 这段逻辑决定 49 个页面转屏后是「左右分栏」还是「保持单列」，
 * 判断错了的表现是「某个页面横屏被切掉一半」—— 肉眼读 49 个页面看不出来，
 * 所以把它抽成纯函数放到这里机器验证。
 */
class LandscapeReflowTest {

    // 常量对齐 android.view.ViewGroup.LayoutParams
    private val MATCH = -1
    private val WRAP = -2

    @Test
    fun `典型页面 顶栏+档位+盘面 认出最后一个`() {
        // 顶栏(WRAP) · 档位行(WRAP) · 标签(WRAP) · 盘面(0dp, weight 1)
        val heights = intArrayOf(WRAP, WRAP, WRAP, 0)
        val weights = floatArrayOf(0f, 0f, 0f, 1f)
        val scrolls = booleanArrayOf(false, false, false, false)
        assertEquals(3, LandscapeReflow.pickBoardIndex(heights, weights, scrolls))
    }

    @Test
    fun `盘面在中间也能认出来`() {
        val heights = intArrayOf(WRAP, 0, WRAP)
        val weights = floatArrayOf(0f, 1f, 0f)
        val scrolls = booleanArrayOf(false, false, false)
        assertEquals(1, LandscapeReflow.pickBoardIndex(heights, weights, scrolls))
    }

    @Test
    fun `首页那种 列表权重子项 不重排`() {
        // 首页：标题(WRAP) · ScrollView(0dp, weight 1) · 底部导航(WRAP)
        // 权重子项是游戏列表的滚动容器，不是盘面 —— 把列表挤到右半边会很难看
        val heights = intArrayOf(WRAP, 0, WRAP)
        val weights = floatArrayOf(0f, 1f, 0f)
        val scrolls = booleanArrayOf(false, true, false)
        assertEquals(-1, LandscapeReflow.pickBoardIndex(heights, weights, scrolls))
    }

    @Test
    fun `两个权重子项不肯猜`() {
        // 两个都带权重，说明这页结构不是「一列 + 一块盘面」，
        // 猜错会把两块都拉到右边，比不分栏更糟
        val heights = intArrayOf(0, WRAP, 0)
        val weights = floatArrayOf(1f, 0f, 1f)
        val scrolls = booleanArrayOf(false, false, false)
        assertEquals(-1, LandscapeReflow.pickBoardIndex(heights, weights, scrolls))
    }

    @Test
    fun `没有权重子项就不重排`() {
        // 比如二十一点那种全靠 WRAP_CONTENT 的页面
        val heights = intArrayOf(WRAP, WRAP, WRAP)
        val weights = floatArrayOf(0f, 0f, 0f)
        val scrolls = booleanArrayOf(false, false, false)
        assertEquals(-1, LandscapeReflow.pickBoardIndex(heights, weights, scrolls))
    }

    @Test
    fun `height 为 0 但 weight 为 0 不算盘面`() {
        // 0dp 且没权重 = 压根看不见的子 View（有时用来占位），不是盘面
        val heights = intArrayOf(WRAP, 0, WRAP)
        val weights = floatArrayOf(0f, 0f, 0f)
        val scrolls = booleanArrayOf(false, false, false)
        assertEquals(-1, LandscapeReflow.pickBoardIndex(heights, weights, scrolls))
    }

    @Test
    fun `MATCH_PARENT 高度的盘面不认`() {
        // 有些页面盘面写的是 MATCH_PARENT 而不是 0dp+weight。
        // 这类不重排：没法判断它是不是撑满，贸然搬走可能切掉内容。
        val heights = intArrayOf(WRAP, MATCH)
        val weights = floatArrayOf(0f, 0f)
        val scrolls = booleanArrayOf(false, false)
        assertEquals(-1, LandscapeReflow.pickBoardIndex(heights, weights, scrolls))
    }

    @Test
    fun `三个数组长度不一致直接拒绝`() {
        assertEquals(
            -1,
            LandscapeReflow.pickBoardIndex(
                intArrayOf(WRAP, 0),
                floatArrayOf(0f),
                booleanArrayOf(false, false)
            )
        )
    }

    @Test
    fun `只有一块盘面时不重排`() {
        // 没有顶栏/档位/标签，左栏会是空的，白占 1/3 宽度
        assertEquals(
            -1,
            LandscapeReflow.pickBoardIndex(intArrayOf(0), floatArrayOf(1f), booleanArrayOf(false))
        )
    }

    @Test
    fun `空页面不崩`() {
        assertEquals(
            -1,
            LandscapeReflow.pickBoardIndex(intArrayOf(), floatArrayOf(), booleanArrayOf())
        )
    }

    // ---------- 横排放不放得下 ----------

    @Test
    fun `放得下就不翻`() {
        assertTrue(LandscapeReflow.fitsOnOneLine(intrinsic = 300, available = 480, slack = 6))
    }

    @Test
    fun `放不下就翻`() {
        // 播棋档位行：4 个 chip 加起来 486dp，左栏只有 180dp
        assertFalse(LandscapeReflow.fitsOnOneLine(intrinsic = 486, available = 180, slack = 6))
    }

    @Test
    fun `刚好卡满算放不下`() {
        // 相等时不留余量，实际排版取整后最后一个字会被切一半，所以判为放不下
        assertFalse(LandscapeReflow.fitsOnOneLine(intrinsic = 480, available = 480, slack = 6))
        // 差一点也不行
        assertFalse(LandscapeReflow.fitsOnOneLine(intrinsic = 476, available = 480, slack = 6))
        // 退到余量内就行
        assertTrue(LandscapeReflow.fitsOnOneLine(intrinsic = 474, available = 480, slack = 6))
    }
}
