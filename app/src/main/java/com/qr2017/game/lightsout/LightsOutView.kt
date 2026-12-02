package com.qr2017.game.lightsout

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 关灯棋盘。
 *
 * 亮灯用暖黄 + 外发光，灭灯用深灰 —— 两种状态的**亮度差要足够大**，
 * 光靠颜色（比如蓝/紫）区分，在低亮度屏幕上会看不清。
 * 这是华容道卒子那次的教训。
 */
class LightsOutView(context: Context) : View(context) {

    var game: LightsOut? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int, Int) -> Unit)? = null
    var interactive = true

    private val tile = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        // 方形：竖屏下高度大，取短边，否则格子会被拉成长方形
        val side = min(w, h)
        setMeasuredDimension(side, side)
    }

    private fun layoutGrid() {
        val n = game?.size ?: 5
        cell = min(width.toFloat(), height.toFloat()) / n
        originX = (width - cell * n) / 2f
        originY = (height - cell * n) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        val n = g.size
        val gap = cell * 0.07f
        val radius = cell * 0.16f

        for (r in 0 until n) {
            for (c in 0 until n) {
                val on = g.lights[r * n + c]
                val left = originX + c * cell + gap
                val top = originY + r * cell + gap
                val right = left + cell - gap * 2
                val bottom = top + cell - gap * 2
                rect.set(left, top, right, bottom)

                if (on) {
                    // 外发光：先画一层半透明大圆角，再画本体
                    glow.color = GLOW
                    canvas.drawRoundRect(
                        left - gap, top - gap, right + gap, bottom + gap,
                        radius * 1.4f, radius * 1.4f, glow
                    )
                    tile.color = ON
                    canvas.drawRoundRect(rect, radius, radius, tile)
                } else {
                    // 灭灯：暗底 + 亮描边。只用底色的话 1.25:1 边界全溶，
                    // 玩家看不见“这里有一格”，也就没法判断点哪。
                    tile.color = OFF
                    canvas.drawRoundRect(rect, radius, radius, tile)
                    stroke.color = OFF_EDGE
                    stroke.strokeWidth = kotlin.math.max(1.5f, cell * 0.02f)
                    canvas.drawRoundRect(rect, radius, radius, stroke)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until g.size || c !in 0 until g.size) return true
        onTap?.invoke(r, c)
        return true
    }

    private companion object {
        val ON: Int get() = Palette.i(0xFFFFD54A.toInt())

        /**
         * 灭灯格。
         *
         * 关灯这个游戏的本质就是“亮/暗”二元状态，所以**不能为了对比度把灭灯格提亮**：
         * 灭灯格比页底亮 = 玩家分不清“这格是灭的”还是“这里是空隙”。
         *
         * 但原来 #2A2833 在 #16151A 上 1.25:1，边界完全溶掉了，灭灯格看不见形状。
         * 解法：**底色仍暗（保留状态语义），加一道亮描边**把格子轮廓勾出来。
         * 描边 #4E4A63 vs 灭灯底 1.71、vs 页底 2.15 —— 不靠对比度取胜，
         * 靠“亮线勾轮廓”这种图形手段，这才是暗底上画暗块的正解。
         */
        val OFF: Int get() = if (Palette.dark) 0xFF2A2833.toInt() else 0xFFD5D2E0.toInt()
        val OFF_EDGE: Int get() = if (Palette.dark) 0xFF4E4A63.toInt() else 0xFFA9A6B4.toInt()
        val GLOW = 0x33FFD54A
    }
}
