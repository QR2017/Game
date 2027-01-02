package com.qr2017.game.mergefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.qr2017.game.core.NumberLabel
import com.qr2017.game.core.Palette
import kotlin.math.min

/**
 * 「爱合成」的棋盘。
 *
 * 9 列 × 5 行，**第 0 行在最上面**（和 [MergeFall] 的坐标一致）：
 * 数字从底部推进来，整列往上顶，顶出去的那颗消失。
 *
 * 为什么自绘而不用 45 个格子拼 View：一列推入时整列要一起移动，
 * 用容器做要么卡要么抖；而且 45 个格子 + 每次重排都要重新摆位置，
 * 摆 View 的开销比一次 draw 大一整圈。
 */
class MergeFallView(ctx: Context) : View(ctx) {

    private companion object {
        private const val POP_MS = 150L

        /**
         * 数字配色。按 2 的幂一档一档往上走，颜色从蓝到紫 —
         * 玩家余光扫一眼就能靠颜色判断盘面上哪些数在"一个档"。
         *
         * 用 [Palette.solid]：这是方块自己的颜色，浅色模式下不该被翻掉。
         * 白字压在上面，所有色都按 ≥ 4.5:1 挑过。
         */
        private fun colorOf(v: Long): Int {
            val e = java.lang.Long.numberOfTrailingZeros(v)
            return when {
                e <= 1 -> 0xFF4A6FA5.toInt()   // 2 / 4
                e == 2 -> 0xFF3F7CAC.toInt()   // 8
                e == 3 -> 0xFF2E8B7B.toInt()   // 16
                e == 4 -> 0xFF4E8A3F.toInt()   // 32
                e == 5 -> 0xFF8A7A22.toInt()   // 64
                e == 6 -> 0xFFB06A1E.toInt()   // 128
                e == 7 -> 0xFFB4502A.toInt()   // 256
                e == 8 -> 0xFFA83E52.toInt()   // 512
                e == 9 -> 0xFF8E3E86.toInt()   // 1K
                e == 10 -> 0xFF6E44A8.toInt()  // 2K
                e == 11 -> 0xFF4B52B5.toInt()  // 4K
                else -> 0xFF35308A.toInt()     // 8K 及以上
            }
        }
    }

    var game: MergeFall? = null
        set(value) {
            field = value
            invalidate()
        }

    /** 落子之后告诉上层：有没有合成、这一手拿了多少分。 */
    var onChanged: ((merged: Boolean, gain: Long) -> Unit)? = null

    /** 死局。上层负责弹「再来一局」。 */
    var onOver: (() -> Unit)? = null

    private val pTile = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private var cell = 0f
    private var gap = 0f
    private var originX = 0f
    private var originY = 0f

    /** 这一手"变大"的格子（推入的那颗 + 合成出的结果），画的时候弹一下。 */
    private val pop = HashSet<Int>()
    private var animT = 1f
    private var animating = false
    private var animator: ValueAnimator? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val g = game
        val cols = g?.cols ?: MergeFall.COLS
        val rows = g?.rows ?: MergeFall.ROWS
        // 格子是正方形：先按宽度定格子，再按格子算总高。
        // 9 列比 5 行宽得多，所以这里永远是被宽度夹住的那一侧，不需要再考虑高度上限。
        val g0 = w * 0.010f
        val c0 = (w - g0 * (cols + 1)) / cols
        val h = (c0 * rows + g0 * (rows + 1)).toInt()
        // 高度不够时才让步；UNSPECIFIED / 0 一律按算出来的 h
        val avail = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, if (avail in 1 until h) avail else h)
    }

    private fun layoutGrid() {
        val g = game ?: return
        gap = width * 0.010f
        cell = (width - gap * (g.cols + 1)) / g.cols
        originX = gap
        originY = gap
    }

    private fun cellX(c: Int) = originX + c * (cell + gap)
    private fun cellY(r: Int) = originY + r * (cell + gap)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (cell == 0f) layoutGrid()

        // 底板
        pTile.color = Palette.i(0xFF241F2B.toInt())
        val radius = cell * 0.18f
        canvas.drawRoundRect(
            RectF(0f, 0f, width.toFloat(), height.toFloat()), radius * 1.4f, radius * 1.4f, pTile
        )

        // 空格子
        pTile.color = Palette.i(0xFF2C2A33.toInt())
        for (r in 0 until g.rows) for (c in 0 until g.cols) {
            canvas.drawRoundRect(cellRect(c, r), radius, radius, pTile)
        }

        // 数字
        for (c in 0 until g.cols) {
            for (r in 0 until g.rows) {
                val v = g.at(c, r)
                if (v == MergeFall.EMPTY) continue
                val key = r * g.cols + c
                val scale = if (key in pop && animating) 0.78f + 0.22f * animT else 1f
                drawTile(canvas, v, c, r, scale)
            }
        }
    }

    private fun cellRect(c: Int, r: Int) =
        RectF(cellX(c), cellY(r), cellX(c) + cell, cellY(r) + cell)

    private fun drawTile(canvas: Canvas, v: Long, c: Int, r: Int, scale: Float) {
        val rect = cellRect(c, r)
        val cx = rect.centerX()
        val cy = rect.centerY()
        val half = cell * scale / 2f
        val rr = RectF(cx - half, cy - half, cx + half, cy + half)
        val radius = cell * 0.18f

        pTile.color = Palette.solid(colorOf(v))
        canvas.drawRoundRect(rr, radius, radius, pTile)

        // 数字用缩写（2048 显示成 2K），所以位数不会超过 5 个字符，
        // 只按字符数分两档就够了
        val s = NumberLabel.short(v)
        pText.textSize = when {
            s.length <= 2 -> cell * 0.46f
            s.length == 3 -> cell * 0.38f
            else -> cell * 0.32f
        }
        // 方块是实体色，不管深浅主题都压白字 —— 不能走 i()/p()，
        // 那两个在浅色模式下会把白字翻成深色，压在深蓝块上就看不见了
        pText.color = Palette.white
        val fm = pText.fontMetrics
        canvas.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, pText)
    }

    // ---------- 手势 ----------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        val c = columnAt(event.x, event.y)
        if (c < 0) return true
        place(c)
        return true
    }

    /** 只要点在这一列的竖条范围内就算点了这列 —— 上下留白也算，别让玩家非点准格子。 */
    fun columnAt(x: Float, y: Float): Int {
        val g = game ?: return -1
        if (y < 0 || y > height) return -1
        for (c in 0 until g.cols) {
            if (x >= cellX(c) - gap / 2f && x <= cellX(c) + cell + gap / 2f) return c
        }
        return -1
    }

    /**
     * 往第 [col] 列推一颗。
     *
     * 动画只做"变大的格子弹一下"：整列上移的那 100ms 需要记住旧盘面逐个插值，
     * 而合成之后行号会重排，插值很容易错位 —— 手感和错位的动画比起来，
     * 错位更难接受。
     */
    fun place(col: Int) {
        val g = game ?: return
        if (g.over || animating) return

        val before = LongArray(g.cols * g.rows)
        for (c in 0 until g.cols) for (r in 0 until g.rows) before[r * g.cols + c] = g.at(c, r)
        val scoreBefore = g.score

        if (!g.place(col)) return

        pop.clear()
        for (c in 0 until g.cols) {
            for (r in 0 until g.rows) {
                val now = g.at(c, r)
                // 只有"变大"的格子才弹：推入的新数和合成出的结果。
                // 重排导致的位移不算 —— 45 格一起闪看着像报错。
                if (now > before[r * g.cols + c]) pop.add(r * g.cols + c)
            }
        }
        startPop()
        onChanged?.invoke(g.score > scoreBefore, g.score - scoreBefore)
        if (g.over) onOver?.invoke()
    }

    private fun startPop() {
        animator?.cancel()
        animT = 0f
        animating = true
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = POP_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                animT = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    animating = false
                    animT = 1f
                    pop.clear()
                    invalidate()
                }
            })
            start()
        }
    }

    /** 换局/读档后把动画状态清干净，否则新盘面会带着上一局的弹跳。 */
    fun resetAnim() {
        animator?.cancel()
        animating = false
        animT = 1f
        pop.clear()
        cell = 0f
        invalidate()
    }
}
