package com.qr2017.game.core

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * 放不下就自动换行的横排容器。
 *
 * ## 为什么需要它
 *
 * 陆战棋布阵时要显示 12 个兵种按钮（旗/雷/炸/司/军/师/旅/团/营/连/排/工）。
 * 原来塞在 [android.widget.HorizontalScrollView] 里横向滚 —— 竖屏要滑，
 * 横屏更是被挤进只有 42% 宽的左栏，只能露出一小截。而**下面明明有空白**。
 *
 * 横滚的问题在于：内容「有多少」永远看不见，玩家得先知道右边还有东西才会去滑。
 * 换行则把全部选项平铺在眼前，代价只是多占几行高度 —— 布阵阶段正是高度富余的时候。
 *
 * ## 分行算法在 [WrapLayout] 里
 *
 * 纯整数函数的版本放在那个 object 中，因为 `ViewGroup` 在 JVM 单测里会抛
 * 「未 mock 的方法」异常（本项目的 [LandscapeReflow] 当初就是为此独立成件）。
 * 这里只负责量、摆。
 */
class WrapRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    /** 同一行里两个子项之间的间距。 */
    var gapX: Int = 0

    /** 两行之间的间距。 */
    var gapY: Int = 0

    /** 取每个子项的占位宽/高（含 margin，GONE 记 0）。 */
    private fun slotSizes(): Pair<IntArray, IntArray> {
        val n = childCount
        val widths = IntArray(n)
        val heights = IntArray(n)
        for (i in 0 until n) {
            val c = getChildAt(i)
            if (c.visibility == GONE) continue
            val lp = c.layoutParams as MarginLayoutParams
            widths[i] = c.measuredWidth + lp.leftMargin + lp.rightMargin
            heights[i] = c.measuredHeight + lp.topMargin + lp.bottomMargin
        }
        return widths to heights
    }

    /**
     * 只把**可见**子项交给分行算法。
     *
     * 为什么要先过滤：GONE 的子项占位宽是 0，若直接参与分行，
     * 它会被当成一个「宽度 0 的项」，行内间距照样算一次 ——
     * 一行里藏三个 GONE 就白吃三个 gap，看起来就是右边莫名空一块。
     */
    private fun visibleIndices(): IntArray {
        val out = ArrayList<Int>(childCount)
        for (i in 0 until childCount) {
            if (getChildAt(i).visibility != GONE) out.add(i)
        }
        return out.toIntArray()
    }

    /** 可见子项的分行结果，下标已映射回真实 child 下标。 */
    private fun rowRanges(visible: IntArray, widths: IntArray, limit: Int): List<IntArray> {
        if (visible.isEmpty()) return emptyList()
        val w = IntArray(visible.size) { widths[visible[it]] }
        return WrapLayout.lines(w, limit, gapX).map { r ->
            // r 是「可见序列」的下标，映射回真实 child 下标形成的 [起, 止)
            intArrayOf(visible[r[0]], visible[r[1] - 1] + 1)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val wSize = MeasureSpec.getSize(widthMeasureSpec)
        // UNSPECIFIED 时不能拿 0 当上限 —— 那会让每个子项各占一行。
        // 用一个够大的值，效果等于「全部排一行」。
        val limit = if (wMode == MeasureSpec.UNSPECIFIED) {
            Int.MAX_VALUE / 4
        } else {
            (wSize - paddingLeft - paddingRight).coerceAtLeast(0)
        }

        // 子项必须按「自身想要多宽」量（UNSPECIFIED），不能用 limit 做 AT_MOST：
        // 用 AT_MOST 时按钮会被压到可用宽度以内，「放不下」这件事永远量不出来，
        // 换行就退化成永远不换行、内容溢出被裁掉。
        val unspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == GONE) continue
            measureChildWithMargins(c, unspec, 0, heightMeasureSpec, 0)
        }

        val (widths, heights) = slotSizes()
        val visible = visibleIndices()
        val rows = rowRanges(visible, widths, limit)

        var totalH = 0
        var maxW = 0
        for ((k, row) in rows.withIndex()) {
            var rh = 0
            for (i in row[0] until row[1]) {
                if (heights[i] > rh) rh = heights[i]
            }
            val rw = WrapLayout.rowWidth(widths, row, gapX)
            if (rw > maxW) maxW = rw
            totalH += rh + (if (k > 0) gapY else 0)
        }

        // 父容器在量「自然宽」时按最宽那一行报，否则吃满给定宽
        val finalW = if (wMode == MeasureSpec.UNSPECIFIED) maxW else wSize
        setMeasuredDimension(
            finalW + paddingLeft + paddingRight,
            resolveSize(totalH + paddingTop + paddingBottom, heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val limit = (r - l - paddingLeft - paddingRight).coerceAtLeast(0)
        val (widths, heights) = slotSizes()
        val visible = visibleIndices()
        val rows = rowRanges(visible, widths, limit)

        var y = paddingTop
        for ((k, row) in rows.withIndex()) {
            var x = paddingLeft
            var rh = 0
            for (i in row[0] until row[1]) {
                val c = getChildAt(i)
                if (c.visibility == GONE) continue
                if (i > row[0]) x += gapX
                val lp = c.layoutParams as MarginLayoutParams
                c.layout(
                    x + lp.leftMargin,
                    y + lp.topMargin,
                    x + lp.leftMargin + c.measuredWidth,
                    y + lp.topMargin + c.measuredHeight
                )
                x += widths[i]
                if (heights[i] > rh) rh = heights[i]
            }
            y += rh + (if (k < rows.size - 1) gapY else 0)
        }
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    override fun generateLayoutParams(p: LayoutParams?): LayoutParams = MarginLayoutParams(p)

    override fun generateLayoutParams(attrs: AttributeSet?): LayoutParams =
        MarginLayoutParams(context, attrs)

    override fun checkLayoutParams(p: LayoutParams?): Boolean = p is MarginLayoutParams

    override fun shouldDelayChildPressedState(): Boolean = false
}
