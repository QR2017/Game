package com.qr2017.game.akari

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 数方（Akari）画面。
 *
 * ## 配色要点（这个游戏最容易看不清）
 *
 * 三类格子必须一眼分得开：**黑格（有数字）**、**被照亮**、**没照亮**。
 * 在深底上，「被照亮」画成暖黄高亮，「没照亮」画成冷灰暗块 ——
 * 靠**明度差**区分而不是只靠色相，色弱玩家也能看出哪里还没点亮。
 *
 * 数字不满足的黑格描红边，是给玩家的即时反馈：改了灯，边框颜色立刻变。
 */
class AkariView(ctx: Context) : View(ctx) {

    var game: Akari? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        fill.color = BG
        canvas.drawRect(0f, 0f, w, h, fill)

        // 正方形棋盘居中
        val cell = minOf(w / g.cols, h / g.rows)
        val ox = (w - cell * g.cols) / 2f
        val oy = (h - cell * g.rows) / 2f

        val bad = g.badClues().toHashSet()

        text.textSize = cell * 0.46f
        stroke.strokeWidth = cell * 0.07f

        for (r in 0 until g.rows) {
            for (c in 0 until g.cols) {
                val i = g.idx(r, c)
                val left = ox + c * cell
                val top = oy + r * cell
                rect.set(left + 1, top + 1, left + cell - 1, top + cell - 1)

                if (g.wall[i]) {
                    fill.color = WALL
                    canvas.drawRoundRect(rect, cell * 0.10f, cell * 0.10f, fill)
                    if (i in bad) {
                        stroke.color = BAD
                        canvas.drawRoundRect(rect, cell * 0.10f, cell * 0.10f, stroke)
                    }
                    text.color = if (g.clue[i] == 0) CLUE_ZERO else CLUE
                    val cy = (rect.top + rect.bottom) / 2f -
                        (text.descent() + text.ascent()) / 2f
                    canvas.drawText("${g.clue[i]}", rect.centerX(), cy, text)
                } else {
                    val lit = g.isLitBy(g.lights, i)
                    fill.color = if (lit) LIT else DARK
                    canvas.drawRoundRect(rect, cell * 0.10f, cell * 0.10f, fill)

                    if (g.lights[i]) {
                        // 灯：实心圆 + 外面一圈光晕
                        fill.color = LIGHT
                        canvas.drawCircle(rect.centerX(), rect.centerY(), cell * 0.24f, fill)
                        stroke.color = LIGHT_GLOW
                        stroke.strokeWidth = cell * 0.045f
                        canvas.drawCircle(rect.centerX(), rect.centerY(), cell * 0.33f, stroke)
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
        if (r in 0 until g.rows && c in 0 until g.cols) onTap?.invoke(g.idx(r, c))
        return true
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF14161C.toInt())

        /** 黑格：比背景再深一点，能看出是「另一种材料」。 */
        val WALL: Int get() = Palette.i(0xFF2C2A33.toInt())

        /** 没照亮：冷灰，明显暗。 */
        val DARK: Int get() = Palette.i(0xFF35323D.toInt())

        /** 照亮：暖黄底，明度远高于 DARK。 */
        val LIT: Int get() = Palette.i(0xFF4A3F22.toInt())

        val LIGHT: Int get() = Palette.i(0xFFFFD54F.toInt())
        val LIGHT_GLOW: Int get() = Palette.i(0x66FFD54F)

        val CLUE: Int get() = Palette.i(0xFFEDEAF2.toInt())
        val CLUE_ZERO: Int get() = Palette.i(0xFF6E6C7A.toInt())
        val BAD: Int get() = Palette.i(0xFFEF5350.toInt())
    }
}
