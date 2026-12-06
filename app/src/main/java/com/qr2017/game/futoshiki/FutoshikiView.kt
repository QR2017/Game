package com.qr2017.game.futoshiki

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 不等式棋盘。
 *
 * ## 几何要点
 *
 * 相邻格之间要留出画 `<` `>` 的缝，所以格子不能紧贴。
 * 取 `gap = cell * 0.30`，格子本体 `cell - gap`，不等式画在缝中央。
 *
 * 不等号用**图形**画（两条线）而不是文字字符：
 * `<` 在等宽字体里上下不对称、大小也不好控，画两条线更稳，
 * 而且能精确控制笔画粗细和颜色。
 */
class FutoshikiView(ctx: Context) : View(ctx) {

    var game: Futoshiki? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int) -> Unit)? = null

    /**
     * 提示高亮的格子下标；-1 表示没有提示。
     *
     * 只标**一个**格子，不标整条解法 —— 给全解等于替玩家玩了。
     */
    var hintIdx: Int = -1
        set(v) {
            if (field == v) return
            field = v
            invalidate()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val digit = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val n = g.n
        val cell = minOf(w, h) / n
        val gap = cell * 0.30f
        val ox = (w - cell * n) / 2f
        val oy = (h - cell * n) / 2f

        val bad = g.badCells()
        val badCons = g.badConstraints()
        val offset = n * (n - 1)

        digit.textSize = cell * 0.40f
        stroke.strokeWidth = cell * 0.045f

        // 先画格子
        for (r in 0 until n) {
            for (c in 0 until n) {
                val i = r * n + c
                val left = ox + c * cell + gap / 2f
                val top = oy + r * cell + gap / 2f
                rect.set(left, top, left + cell - gap, top + cell - gap)
                fill.color = CELL
                canvas.drawRoundRect(rect, cell * 0.10f, cell * 0.10f, fill)
                if (i in bad) {
                    stroke.color = BAD
                    canvas.drawRoundRect(rect, cell * 0.10f, cell * 0.10f, stroke)
                }

                // 提示环：画在格子上，颜色和「填错的红」明显不同，
                // 免得玩家以为是报错。
                if (i == hintIdx) {
                    ring.color = HINT
                    ring.strokeWidth = cell * 0.09f
                    canvas.drawRoundRect(
                        rect.left + ring.strokeWidth, rect.top + ring.strokeWidth,
                        rect.right - ring.strokeWidth, rect.bottom - ring.strokeWidth,
                        cell * 0.10f, cell * 0.10f, ring
                    )
                }
                val v = g.grid[i]
                if (v != Futoshiki.EMPTY) {
                    digit.color = if (i in bad) BAD else NUM
                    val cy = rect.centerY() - (digit.descent() + digit.ascent()) / 2f
                    canvas.drawText("$v", rect.centerX(), cy, digit)
                }
            }
        }

        // 再画不等式（画在缝里，压在格子之上）
        for (r in 0 until n) {
            for (c in 0 until n - 1) {
                val rel = g.h[r * (n - 1) + c]
                if (rel == Futoshiki.NONE) continue
                val cx = ox + (c + 1) * cell
                val cy = oy + (r + 0.5f) * cell
                stroke.color = if (r * (n - 1) + c in badCons) BAD else SIGN
                drawSign(canvas, cx, cy, cell * 0.13f, rel == Futoshiki.LESS, horizontal = true)
            }
        }
        for (r in 0 until n - 1) {
            for (c in 0 until n) {
                val rel = g.v[r * n + c]
                if (rel == Futoshiki.NONE) continue
                val cx = ox + (c + 0.5f) * cell
                val cy = oy + (r + 1) * cell
                stroke.color = if (offset + r * n + c in badCons) BAD else SIGN
                drawSign(canvas, cx, cy, cell * 0.13f, rel == Futoshiki.LESS, horizontal = false)
            }
        }
    }

    /**
     * 画不等号。
     *
     * `aLess` 表示左边/上边那个格子更小，所以尖头指向左/上。
     */
    private fun drawSign(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        aLess: Boolean,
        horizontal: Boolean,
    ) {
        val path = android.graphics.Path()
        if (horizontal) {
            // 横向：尖头朝左（aLess）或朝右
            val dir = if (aLess) -1f else 1f
            path.moveTo(cx + dir * r, cy - r * 0.85f)
            path.lineTo(cx - dir * r, cy)
            path.lineTo(cx + dir * r, cy + r * 0.85f)
        } else {
            val dir = if (aLess) -1f else 1f
            path.moveTo(cx - r * 0.85f, cy + dir * r)
            path.lineTo(cx, cy - dir * r)
            path.lineTo(cx + r * 0.85f, cy + dir * r)
        }
        canvas.drawPath(path, stroke)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        val w = width.toFloat()
        val h = height.toFloat()
        val n = g.n
        val cell = minOf(w, h) / n
        val ox = (w - cell * n) / 2f
        val oy = (h - cell * n) / 2f
        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r in 0 until n && c in 0 until n) onTap?.invoke(r * n + c)
        return true
    }

    private companion object {
        val CELL: Int get() = Palette.i(0xFF2A2833.toInt())
        val NUM: Int get() = Palette.i(0xFFEDEAF2.toInt())
        val SIGN: Int get() = Palette.i(0xFFEDC22E.toInt())
        val BAD: Int get() = Palette.i(0xFFEF5350.toInt())
        /**
         * 提示环的颜色。沿用 0.2.39 华容道那一套青 `#00C2D1`——
         * 它已经在 `Palette.LIGHT` 里登记过浅色版（`#00646D`），
         * 不用再为浅色模式单独验一遍对比度。
         */
        val HINT: Int get() = Palette.i(0xFF00C2D1.toInt())
    }
}
