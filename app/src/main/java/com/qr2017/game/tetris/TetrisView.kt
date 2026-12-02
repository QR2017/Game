package com.qr2017.game.tetris

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.min

/**
 * 自绘俄罗斯方块棋盘。
 *
 * 每 tick 整块重画。10×20 = 200 格，一次 draw 比维护 200 个 View 便宜得多，
 * 方块每走一格也不会引起任何布局计算。
 */
class TetrisView(ctx: Context) : View(ctx) {

    companion object {
        private const val BG = "#1B1A20"

        /** 同贪吃蛇：原 `#26242C` 在 `#1B1A20` 上只有 1.13:1，网格等于没画。 */
        val GRID: String get() = if (Palette.dark) "#7A7490" else "#8F88A6"
    }

    var game: Tetris? = null
        set(value) {
            field = value
            invalidate()
        }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val g = game
        // 棋盘是 cols:rows 的长方形（默认 1:2），按比例算，别硬套正方形。
        // 高度不够时以高度为准反推宽度 —— 只看宽度的话竖屏一定溢出。
        val side = if (g == null || MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            w
        } else {
            // 按宽算出来的高度
            val byWidth = w * g.rows.toFloat() / g.cols
            if (byWidth <= h) w else (h * g.cols.toFloat() / g.rows).toInt()
        }
        val outH = if (g == null) side else (side * g.rows.toFloat() / g.cols).toInt()
        setMeasuredDimension(side, outH)
    }

    private fun layoutGrid() {
        val g = game ?: return
        cell = min(width.toFloat() / g.cols, height.toFloat() / g.rows)
        originX = (width - cell * g.cols) / 2f
        originY = (height - cell * g.rows) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        if (cell <= 0f) return

        p.style = Paint.Style.FILL
        p.color = Palette.p(BG)
        canvas.drawRect(
            originX, originY,
            originX + cell * g.cols, originY + cell * g.rows, p
        )

        // 网格线压得很暗：这是参考线，抢戏就看不清方块了
        p.color = Palette.p(GRID)
        p.strokeWidth = 1f
        for (c in 1 until g.cols) {
            val x = originX + c * cell
            canvas.drawLine(x, originY, x, originY + cell * g.rows, p)
        }
        for (r in 1 until g.rows) {
            val y = originY + r * cell
            canvas.drawLine(originX, y, originX + cell * g.cols, y, p)
        }

        // 已固定的方块
        for (r in 0 until g.rows) {
            for (c in 0 until g.cols) {
                val v = g.cellAt(r, c)
                if (v > 0) drawCell(canvas, r, c, PieceArt.COLORS[(v - 1).coerceIn(0, 6)], 255)
            }
        }

        // 幽灵：硬降会落在哪。没有它的话，高等级下根本来不及判断，
        // 这不是"简单模式"，是"能不能玩"的区别。
        if (!g.over) {
            val ghostR = g.ghostRow()
            for ((r, c) in PieceArt.cells(g.cur, g.rot)) {
                val rr = ghostR + r
                val cc = g.curC + c
                if (rr >= 0 && rr < g.rows) {
                    drawCell(canvas, rr, cc, PieceArt.color(g.cur), 55)
                }
            }

            // 当前方块
            for ((r, c) in PieceArt.cells(g.cur, g.rot)) {
                val rr = g.curR + r
                val cc = g.curC + c
                if (rr >= 0 && rr < g.rows) {
                    drawCell(canvas, rr, cc, PieceArt.color(g.cur), 255)
                }
            }
        }
    }

    /** 画一格。带一点内缩和顶部高光，让方块有块状感而不是色块。 */
    private fun drawCell(canvas: Canvas, r: Int, c: Int, color: Int, alpha: Int) {
        val inset = cell * 0.05f
        val x = originX + c * cell
        val y = originY + r * cell
        val box = RectF(x + inset, y + inset, x + cell - inset, y + cell - inset)

        p.style = Paint.Style.FILL
        p.color = color
        p.alpha = alpha
        canvas.drawRoundRect(box, cell * 0.14f, cell * 0.14f, p)

        // 顶部亮边：只在实心块上画，幽灵块加高光会显得"有实体"
        if (alpha > 200) {
            p.color = Color.WHITE
            p.alpha = 40
            canvas.drawRoundRect(
                RectF(box.left, box.top, box.right, box.top + cell * 0.18f),
                cell * 0.14f, cell * 0.14f, p
            )
        }
        p.alpha = 255
    }
}