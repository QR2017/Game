package com.qr2017.game.tetris

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * 「下一个」预览。
 *
 * 之前这里只写了一个字母（`game.next.name`），玩家得自己把字母翻译成形状 ——
 * 拼速度的时候没人做这个心算。所以改成真画方块，
 * 形状和颜色都取 [PieceArt]，跟棋盘上是同一份数据。
 */
class NextPieceView(ctx: Context) : View(ctx) {

    var piece: Piece? = null
        set(value) {
            field = value
            invalidate()
        }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        // 正方形：预览区不必按棋盘比例，方块居中放在 4×4 的框里就行
        setMeasuredDimension(w, w)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pc = piece ?: return
        val cells = PieceArt.cells(pc, 0)
        if (cells.isEmpty()) return

        // 只用形状实际占的行列，别按 4×4 画 ——
        // 否则 I 只有一行高，会被挤在中间一点点大
        val rowsUsed = cells.maxOf { it.first } + 1
        val colsUsed = cells.maxOf { it.second } + 1
        val span = max(rowsUsed, colsUsed).coerceAtLeast(1)

        val cell = min(width, height).toFloat() / span
        val originX = (width - cell * colsUsed) / 2f
        val originY = (height - cell * rowsUsed) / 2f

        val color = PieceArt.color(pc)
        for ((r, c) in cells) {
            drawCell(canvas, originX + c * cell, originY + r * cell, cell, color)
        }
    }

    /** 跟棋盘同款画法：内缩 + 顶部高光，看起来是同一套方块。 */
    private fun drawCell(canvas: Canvas, x: Float, y: Float, cell: Float, color: Int) {
        val inset = cell * 0.06f
        val box = RectF(x + inset, y + inset, x + cell - inset, y + cell - inset)

        p.style = Paint.Style.FILL
        p.color = color
        p.alpha = 255
        canvas.drawRoundRect(box, cell * 0.14f, cell * 0.14f, p)

        p.color = android.graphics.Color.WHITE
        p.alpha = 44
        canvas.drawRoundRect(
            RectF(box.left, box.top, box.right, box.top + cell * 0.18f),
            cell * 0.14f, cell * 0.14f, p
        )
        p.alpha = 255
    }
}
