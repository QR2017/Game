package com.qr2017.game.breakout

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.max

/**
 * 打砖块画面。
 *
 * 逻辑层用 0..1 归一化坐标，这里只负责乘宽高。
 *
 * 每行的砖给一个颜色（从暖到冷），**同色但每行不同** —— 玩家一眼能看出
 * 「这一排在哪儿」，比全同色好读。耐久 2 的砖画两道内框。
 */
class BreakoutView(ctx: Context) : View(ctx) {

    var game: Breakout? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 触摸拖挡板回调：传归一化 x。 */
    var onPaddle: ((Float) -> Unit)? = null
    var onTap: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    private var dragging = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return

        fill.color = BG
        canvas.drawRect(0f, 0f, w, h, fill)

        // 砖
        val left = Breakout.WALL * w
        val brickW = (w - Breakout.WALL * 2 * w) / g.cols
        for (r in 0 until g.rows) {
            val y = (Breakout.BRICKS_TOP + r * (Breakout.BRICK_H + Breakout.BRICK_GAP)) * h
            val bh = Breakout.BRICK_H * h
            for (c in 0 until g.cols) {
                val hp = g.bricks[r * g.cols + c]
                if (hp <= 0) continue
                val x = left + c * brickW
                rect.set(x + 2, y + 2, x + brickW - 2, y + bh - 2)
                fill.color = rowColor(r, hp)
                canvas.drawRoundRect(rect, 6f, 6f, fill)
                if (hp >= 2) {
                    stroke.color = 0x66FFFFFF
                    stroke.strokeWidth = 3f
                    canvas.drawRoundRect(
                        RectF(rect.left + 5, rect.top + 5, rect.right - 5, rect.bottom - 5),
                        4f, 4f, stroke
                    )
                }
            }
        }

        // 挡板
        val ph = Breakout.PADDLE_H * h
        val pw = Breakout.PADDLE_HALF * 2 * w
        val px = g.paddleX * w - pw / 2
        val py = Breakout.PADDLE_Y * h - ph / 2
        rect.set(px, py, px + pw, py + ph)
        fill.color = PADDLE
        canvas.drawRoundRect(rect, ph * 0.5f, ph * 0.5f, fill)

        // 球
        val br = Breakout.BALL_R * w
        fill.color = BALL
        canvas.drawCircle(g.ballX * w, g.ballY * h, br, fill)
    }

    private fun rowColor(r: Int, hp: Int): Int {
        val base = ROW_COLORS[r % ROW_COLORS.size]
        return Palette.i(base)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        val w = width.toFloat()
        if (w == 0f) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                onPaddle?.invoke(event.x / w)
                if (g.waiting) onTap?.invoke()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) onPaddle?.invoke(event.x / w)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                return true
            }
        }
        return true
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF14161C.toInt())
        val PADDLE: Int get() = Palette.i(0xFFEDC22E.toInt())
        val BALL: Int get() = Palette.i(0xFFF2F1F5.toInt())

        /** 每行颜色。深底上都够亮（对比度 ≥ 3.2），不会出现"某一排看不见"。 */
        val ROW_COLORS = intArrayOf(
            0xFFEF5350.toInt(),
            0xFFFFA726.toInt(),
            0xFFFFEE58.toInt(),
            0xFF66BB6A.toInt(),
            0xFF42A5F5.toInt(),
            0xFFAB47BC.toInt(),
            0xFFEC407A.toInt(),
            0xFF26C6DA.toInt(),
            0xFF8D6E63.toInt(),
        )
    }
}
