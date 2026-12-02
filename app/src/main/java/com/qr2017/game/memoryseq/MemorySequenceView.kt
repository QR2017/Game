package com.qr2017.game.memoryseq

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 记忆序列踏板。
 *
 * 4 块踏板按 2×2 摆，6 块按 2×3 摆 —— 都用**色相 + 位置**双重编码：
 * 只靠颜色的话，色弱玩家分不清第 2 块和第 3 块。
 * 亮起时除了变亮，还加一圈白色描边，位置感更明确。
 */
class MemorySequenceView(ctx: Context) : View(ctx) {

    var game: MemorySequence? = null
        set(v) {
            field = v
            invalidate()
        }

    var onPad: ((Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    /** 4 块用 2×2，5/6 块用 2×3（最后一格空着，或补一块）。 */
    private fun rowsOf(pads: Int) = 2
    private fun colsOf(pads: Int) = if (pads <= 4) 2 else 3

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val rows = rowsOf(g.pads)
        val cols = colsOf(g.pads)
        val cell = minOf(w / cols, h / rows)
        val ox = (w - cell * cols) / 2f
        val oy = (h - cell * rows) / 2f
        val gap = cell * 0.06f

        for (i in 0 until g.pads) {
            val r = i / cols
            val c = i % cols
            val left = ox + c * cell + gap
            val top = oy + r * cell + gap
            rect.set(left, top, left + cell - gap * 2, top + cell - gap * 2)

            val lit = g.litPad == i
            fill.color = if (lit) litColor(i) else dimColor(i)
            canvas.drawRoundRect(rect, cell * 0.12f, cell * 0.12f, fill)
            if (lit) {
                stroke.color = RING
                stroke.strokeWidth = cell * 0.04f
                canvas.drawRoundRect(rect, cell * 0.12f, cell * 0.12f, stroke)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
        val g = game ?: return true
        val w = width.toFloat()
        val h = height.toFloat()
        val rows = rowsOf(g.pads)
        val cols = colsOf(g.pads)
        val cell = minOf(w / cols, h / rows)
        val ox = (w - cell * cols) / 2f
        val oy = (h - cell * rows) / 2f
        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r !in 0 until rows || c !in 0 until cols) return true
        val i = r * cols + c
        if (i in 0 until g.pads) onPad?.invoke(i)
        return true
    }

    private companion object {
        /** 亮起色（高饱和）。用 getter，主题切换后立刻生效。 */
        val LIT: IntArray get() = intArrayOf(
            Palette.i(0xFFEF5350.toInt()), // 红
            Palette.i(0xFF42A5F5.toInt()), // 蓝
            Palette.i(0xFF66BB6A.toInt()), // 绿
            Palette.i(0xFFFFCA28.toInt()), // 黄
            Palette.i(0xFFAB47BC.toInt()), // 紫
            Palette.i(0xFF26C6DA.toInt())  // 青
        )

        /** 暗下色（同色相压暗，保留色感但明显不亮）。 */
        val DIM: IntArray get() = intArrayOf(
            Palette.i(0xFF5A2B2B.toInt()),
            Palette.i(0xFF1F3A56.toInt()),
            Palette.i(0xFF254528.toInt()),
            Palette.i(0xFF5A4A18.toInt()),
            Palette.i(0xFF3E2650.toInt()),
            Palette.i(0xFF1B4A52.toInt())
        )

        val RING = Palette.i(0xCCFFFFFF.toInt())

        fun litColor(i: Int): Int = LIT[i % LIT.size]
        fun dimColor(i: Int): Int = DIM[i % DIM.size]
    }
}
