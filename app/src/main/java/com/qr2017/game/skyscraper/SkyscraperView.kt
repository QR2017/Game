package com.qr2017.game.skyscraper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 摩天楼棋盘。
 *
 * ## 几何要点
 *
 * 盘面外四边要放「看得见几栋」的线索数字，所以棋盘不能占满宽度：
 * 四周各留 0.8 个格子的边带。先按 `min(w,h) / (n + 1.6)` 算格子，
 * 再让整个「格阵 + 边带」居中。
 *
 * 线索比格子里的数字**小一号、颜色更淡** —— 它是提示不是内容，
 * 和玩家填的数字同样醒目的话，整块盘会糊成一片。
 */
class SkyscraperView(ctx: Context) : View(ctx) {

    var game: Skyscraper? = null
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
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val digit = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val clue = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun centeredY(p: Paint, cy: Float): Float =
        cy - (p.descent() + p.ascent()) / 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val n = g.n
        val cell = minOf(w, h) / (n + 1.6f)
        val band = cell * 0.8f
        val side = cell * n
        val ox = (w - side) / 2f
        val oy = (h - side) / 2f

        val bad = g.badCells()
        val badClue = g.badClues()

        digit.textSize = cell * 0.44f
        clue.textSize = cell * 0.36f
        stroke.strokeWidth = cell * 0.05f

        // 线索（四周）
        for (i in 0 until n) {
            clue.color = if (i in badClue) BAD else CLUE
            // 上
            canvas.drawText(
                "${g.clues[i]}", ox + (i + 0.5f) * cell,
                centeredY(clue, oy - band * 0.5f), clue
            )
            // 下
            clue.color = if (n + i in badClue) BAD else CLUE
            canvas.drawText(
                "${g.clues[n + i]}", ox + (i + 0.5f) * cell,
                centeredY(clue, oy + side + band * 0.5f), clue
            )
            // 左
            clue.color = if (2 * n + i in badClue) BAD else CLUE
            canvas.drawText(
                "${g.clues[2 * n + i]}", ox - band * 0.5f,
                centeredY(clue, oy + (i + 0.5f) * cell), clue
            )
            // 右
            clue.color = if (3 * n + i in badClue) BAD else CLUE
            canvas.drawText(
                "${g.clues[3 * n + i]}", ox + side + band * 0.5f,
                centeredY(clue, oy + (i + 0.5f) * cell), clue
            )
        }

        // 格子
        for (r in 0 until n) {
            for (c in 0 until n) {
                val i = r * n + c
                val left = ox + c * cell
                val top = oy + r * cell
                rect.set(left + 1, top + 1, left + cell - 1, top + cell - 1)
                fill.color = CELL
                canvas.drawRoundRect(rect, cell * 0.08f, cell * 0.08f, fill)
                if (i in bad) {
                    stroke.color = BAD
                    canvas.drawRoundRect(rect, cell * 0.08f, cell * 0.08f, stroke)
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
                if (v != Skyscraper.EMPTY) {
                    digit.color = if (i in bad) BAD else NUM
                    canvas.drawText(
                        "$v", rect.centerX(), centeredY(digit, rect.centerY()), digit
                    )
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        val w = width.toFloat()
        val h = height.toFloat()
        val n = g.n
        val cell = minOf(w, h) / (n + 1.6f)
        val side = cell * n
        val ox = (w - side) / 2f
        val oy = (h - side) / 2f
        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r in 0 until n && c in 0 until n) onTap?.invoke(r * n + c)
        return true
    }

    private companion object {
        val CELL: Int get() = Palette.i(0xFF2A2833.toInt())
        val NUM: Int get() = Palette.i(0xFFEDEAF2.toInt())
        val CLUE: Int get() = Palette.i(0xFF9A98A6.toInt())
        val BAD: Int get() = Palette.i(0xFFEF5350.toInt())
        /**
         * 提示环的颜色。沿用 0.2.39 华容道那一套青 `#00C2D1`——
         * 它已经在 `Palette.LIGHT` 里登记过浅色版（`#00646D`），
         * 不用再为浅色模式单独验一遍对比度。
         */
        val HINT: Int get() = Palette.i(0xFF00C2D1.toInt())
    }
}
