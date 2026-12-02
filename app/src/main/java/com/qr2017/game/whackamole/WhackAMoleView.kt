package com.qr2017.game.whackamole

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 打地鼠棋盘。
 *
 * 每个洞画成一个圆角坑；地鼠冒头时在坑里画一个圆形脑袋（暖棕），
 * 刚被打过的 180ms 内画一圈亮环，让玩家知道这一下算数了。
 *
 * 坑和地鼠用**形状差异**区分（坑是暗方块、地鼠是亮圆），不只靠颜色 ——
 * 低亮度屏上纯色差容易糊。
 */
class WhackAMoleView(ctx: Context) : View(ctx) {

    var game: WhackAMole? = null
        set(v) {
            field = v
            invalidate()
        }

    var onHit: ((Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        cell = minOf(w / g.cols, h / g.rows)
        ox = (w - cell * g.cols) / 2f
        oy = (h - cell * g.rows) / 2f

        val pad = cell * 0.06f
        val radius = cell * 0.18f

        for (r in 0 until g.rows) {
            for (c in 0 until g.cols) {
                val i = g.idx(r, c)
                val left = ox + c * cell + pad
                val top = oy + r * cell + pad
                rect.set(left, top, left + cell - pad * 2, top + cell - pad * 2)

                // 坑
                fill.color = HOLE
                canvas.drawRoundRect(rect, radius, radius, fill)

                val up = g.isUp(i)
                val flash = g.isFlashing(i)

                if (up || flash) {
                    // 地鼠脑袋：圆 + 两只耳朵
                    val cx = rect.centerX()
                    val cy = rect.centerY()
                    val rad = cell * 0.24f
                    fill.color = if (flash) HIT else MOLE
                    canvas.drawCircle(cx, cy, rad, fill)
                    canvas.drawCircle(cx - rad * 0.72f, cy - rad * 0.72f, rad * 0.34f, fill)
                    canvas.drawCircle(cx + rad * 0.72f, cy - rad * 0.72f, rad * 0.34f, fill)
                    // 眼睛：用底色挖，不额外上色
                    fill.color = HOLE
                    canvas.drawCircle(cx - rad * 0.30f, cy - rad * 0.12f, rad * 0.13f, fill)
                    canvas.drawCircle(cx + rad * 0.30f, cy - rad * 0.12f, rad * 0.13f, fill)
                }

                if (flash) {
                    stroke.color = HIT_RING
                    stroke.strokeWidth = cell * 0.045f
                    canvas.drawCircle(rect.centerX(), rect.centerY(), cell * 0.34f, stroke)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
        val g = game ?: return true
        if (cell <= 0f) return true
        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r in 0 until g.rows && c in 0 until g.cols) {
            onHit?.invoke(g.idx(r, c))
            invalidate()
        }
        return true
    }

    private companion object {
        val HOLE: Int get() = Palette.i(0xFF2A2833.toInt())
        val MOLE: Int get() = Palette.i(0xFFB9885B.toInt())
        val HIT: Int get() = Palette.i(0xFFFFD54F.toInt())
        val HIT_RING: Int get() = Palette.i(0x99FFD54F.toInt())
    }
}
