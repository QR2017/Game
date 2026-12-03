package com.qr2017.game.battleship

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 战舰棋盘。
 *
 * 四周留一圈边带放行/列数字，格子本体是方形格：
 * 空格画深色格 + 细边，船格画亮色实心块（圆角）。
 *
 * 靠**形状/明度**区分船与水，不靠色相 —— 深底上蓝灰和水色太接近，
 * 色弱玩家会看不出哪格标了。
 */
class BattleshipView(ctx: Context) : View(ctx) {

    var game: Battleship? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val clue = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()

    private fun centeredY(p: Paint, cy: Float) = cy - (p.descent() + p.ascent()) / 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val n = g.n
        val cell = minOf(w, h) / (n + 1.4f)
        val band = cell * 0.7f
        val side = cell * n
        val ox = (w - side) / 2f
        val oy = (h - side) / 2f

        val overR = g.overRows()
        val overC = g.overCols()

        clue.textSize = cell * 0.42f
        stroke.strokeWidth = maxOf(1.2f, cell * 0.035f)

        // 行 / 列数字
        for (i in 0 until n) {
            clue.color = if (i in overR) BAD else CLUE
            canvas.drawText(
                "${g.rowClue[i]}", ox - band * 0.5f,
                centeredY(clue, oy + (i + 0.5f) * cell), clue
            )
            clue.color = if (i in overC) BAD else CLUE
            canvas.drawText(
                "${g.colClue[i]}", ox + (i + 0.5f) * cell,
                centeredY(clue, oy - band * 0.5f), clue
            )
        }

        // 格子
        for (r in 0 until n) {
            for (c in 0 until n) {
                val i = r * n + c
                val left = ox + c * cell
                val top = oy + r * cell
                rect.set(left + 1.5f, top + 1.5f, left + cell - 1.5f, top + cell - 1.5f)
                if (g.grid[i] == Battleship.SHIP) {
                    fill.color = SHIP
                    canvas.drawRoundRect(rect, cell * 0.14f, cell * 0.14f, fill)
                } else {
                    fill.color = WATER
                    canvas.drawRoundRect(rect, cell * 0.14f, cell * 0.14f, fill)
                    stroke.color = WATER_EDGE
                    canvas.drawRoundRect(rect, cell * 0.14f, cell * 0.14f, stroke)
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
        val cell = minOf(w, h) / (n + 1.4f)
        val side = cell * n
        val ox = (w - side) / 2f
        val oy = (h - side) / 2f
        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r in 0 until n && c in 0 until n) onTap?.invoke(r * n + c)
        return true
    }

    private companion object {
        val WATER: Int get() = Palette.i(0xFF22252D.toInt())
        /**
         * 水格描边。
         *
         * 原来是 `#444A58`，和水的对比度只有 **1.73:1** —— 一格格水连成一片，
         * 玩家看不出格子在哪儿，点错更无从察觉。描边是「细线」，按 4:1 门槛取值。
         * `#949DB5` 对水格 5.65:1、对页面底色也够亮，深浅主题都能勾出格子轮廓。
         */
        val WATER_EDGE: Int get() = Palette.i(0xFF949DB5.toInt())
        val SHIP: Int get() = Palette.i(0xFFD9D2B4.toInt())
        val CLUE: Int get() = Palette.i(0xFF9A98A6.toInt())
        val BAD: Int get() = Palette.i(0xFFEF5350.toInt())
    }
}
