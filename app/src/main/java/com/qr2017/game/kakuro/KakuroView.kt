package com.qr2017.game.kakuro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 数谜棋盘。
 *
 * ## 黑格上的两个数字
 *
 * 标准 Kakuro 的黑格用一条**左上到右下的斜线**分成两半：
 * 右上角是这一行的和（横段），左下角是这一列的和（纵段）。
 * 只有「这一格右边有白格」才画横和，「下边有白格」才画纵和 ——
 * 全画上是错的，玩家会以为每格都双向受限。
 *
 * 数字字号要明显小于格子里的填数：线索是提示，填数才是内容。
 */
class KakuroView(ctx: Context) : View(ctx) {

    var game: Kakuro? = null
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
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val clue = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private val path = Path()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun centeredY(p: Paint, cy: Float) = cy - (p.descent() + p.ascent()) / 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cell = minOf(w / g.cols, h / g.rows)
        val ox = (w - cell * g.cols) / 2f
        val oy = (h - cell * g.rows) / 2f

        val bad = g.badCells()
        val badRuns = g.badRuns()

        num.textSize = cell * 0.42f
        clue.textSize = cell * 0.30f
        line.strokeWidth = maxOf(1.2f, cell * 0.03f)
        stroke.strokeWidth = maxOf(1.5f, cell * 0.035f)

        for (r in 0 until g.rows) {
            for (c in 0 until g.cols) {
                val i = r * g.cols + c
                val left = ox + c * cell
                val top = oy + r * cell
                rect.set(left, top, left + cell, top + cell)

                if (g.kind[i] == Kakuro.WALL) {
                    fill.color = WALL
                    canvas.drawRect(rect, fill)

                    // 斜线
                    line.color = WALL_LINE
                    path.reset()
                    path.moveTo(rect.left, rect.top)
                    path.lineTo(rect.right, rect.bottom)
                    canvas.drawLine(rect.left, rect.top, rect.right, rect.bottom, line)

                    // 右上：横段之和（右边有白格才画）
                    val hs = g.hSum[i]
                    if (hs > 0) {
                        clue.color = if (i in badRuns) BAD else CLUE_H
                        canvas.drawText(
                            "$hs",
                            rect.right - cell * 0.16f,
                            rect.top + cell * 0.30f,
                            clue
                        )
                    }
                    // 左下：纵段之和（下边有白格才画）
                    val vs = g.vSum[i]
                    if (vs > 0) {
                        clue.color = if (i in badRuns) BAD else CLUE_V
                        canvas.drawText(
                            "$vs",
                            rect.left + cell * 0.16f,
                            rect.bottom - cell * 0.10f,
                            clue
                        )
                    }
                } else {
                    fill.color = if (i in bad) BAD_BG else CELL
                    canvas.drawRect(rect, fill)
                    // 白格描轮廓：黑格与白格只差 1.84:1，光靠明暗色块划不开格子边界，
                    // 必须再加一道亮描边把每格框出来 —— 否则玩家数不清是第几格。
                    stroke.color = CELL_EDGE
                    canvas.drawRect(rect, stroke)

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
                    if (v > 0) {
                        num.color = if (i in bad) BAD else NUM
                        canvas.drawText(
                            "$v", rect.centerX(), centeredY(num, rect.centerY()), num
                        )
                    }
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        val w = width.toFloat()
        val h = height.toFloat()
        val cell = minOf(w / g.cols, h / g.rows)
        val ox = (w - cell * g.cols) / 2f
        val oy = (h - cell * g.rows) / 2f
        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r in 0 until g.rows && c in 0 until g.cols) onTap?.invoke(r * g.cols + c)
        return true
    }

    private companion object {
        /**
         * 黑格底色。
         *
         * 原来 `#1C1B22` 对白格 `#2A2833` 只有 **1.18:1** —— 等于没有边界，
         * 密密麻麻一张盘看不出哪格是黑格、哪格能填。现在黑格压到 `#0A0A0F`、
         * 白格提到 `#3E3C4C`，拉开到 1.84:1，再靠白格描边（[CELL_EDGE]）把格子框出来。
         */
        val WALL: Int get() = Palette.i(0xFF0A0A0F.toInt())
        /** 黑格里那条分割线（右上/左下）。作为细线按 4:1 取值，对黑格 4.65:1。 */
        val WALL_LINE: Int get() = Palette.i(0xFF7C7890.toInt())
        val CELL: Int get() = Palette.i(0xFF3E3C4C.toInt())
        /** 白格描边：对黑格 6.91:1、对白格 3.76:1，任何底色都能看见方格。 */
        val CELL_EDGE: Int get() = Palette.i(0xFF9A96AE.toInt())
        val BAD_BG: Int get() = Palette.i(0xFF3A2224.toInt())
        val NUM: Int get() = Palette.i(0xFFEDEAF2.toInt())
        val CLUE_H: Int get() = Palette.i(0xFF8FC7FF.toInt())
        val CLUE_V: Int get() = Palette.i(0xFFFFC46B.toInt())
        val BAD: Int get() = Palette.i(0xFFEF5350.toInt())
        /**
         * 提示环的颜色。沿用 0.2.39 华容道那一套青 `#00C2D1`——
         * 它已经在 `Palette.LIGHT` 里登记过浅色版（`#00646D`），
         * 不用再为浅色模式单独验一遍对比度。
         */
        val HINT: Int get() = Palette.i(0xFF00C2D1.toInt())
    }
}
