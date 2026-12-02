package com.qr2017.game.memory

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 记忆翻牌的画布。
 *
 * 全部自绘，不走 RecyclerView —— 只是 4×4 / 4×6 的网格，
 * 为了这个引一套列表控件不划算，而且自绘才能保证格子恒定是方的。
 */
class MatchView(context: Context) : View(context) {

    var game: MatchGame? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点了一格。参数是下标；界面负责调 game.flip 并处理动画。 */
    var onTap: ((Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED)
            w else MeasureSpec.getSize(heightMeasureSpec)
        val g = game ?: run { setMeasuredDimension(w, w); return }

        // 和扫雷同一个教训：宽高各算一次能放多大的格子，取小的那个。
        // 只按宽度算的话，横屏或矮屏会把下面的行切掉。
        val byW = w.toFloat() / g.cols
        val byH = h.toFloat() / g.rows
        val c = min(byW, byH)
        setMeasuredDimension(
            (c * g.cols).toInt().coerceAtMost(w),
            (c * g.rows).toInt().coerceAtMost(h)
        )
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
        val pad = cell * 0.06f
        val radius = cell * 0.14f
        text.textSize = cell * 0.46f

        for (i in 0 until g.size) {
            val r = i / g.cols
            val c = i % g.cols
            val left = originX + c * cell + pad
            val top = originY + r * cell + pad
            rect.set(left, top, left + cell - pad * 2, top + cell - pad * 2)

            val shown = g.isMatched(i) || g.isOpen(i)
            if (shown) {
                // 已配对用浅色（一眼看出"这对我收了"），只是翻开用正常色
                fill.color = if (g.isMatched(i)) FACE_DONE else FACE_OPEN
                canvas.drawRoundRect(rect, radius, radius, fill)
                // 配对完成是紫底 → 白字；翻开的卡面两种主题下都是浅色 → 深字。
                // 不能共用同一个"翻转色"：那玩意在浅色模式下会变成近白，
                // 白字画在浅卡面上直接看不见。
                text.color = if (g.isMatched(i)) Palette.white else WORD
                val face = FACE_CHARS[g.faceAt(i) % FACE_CHARS.size]
                // drawText 的 y 是基线，不校正的话字会整体偏下
                val cy = rect.centerY() - (text.descent() + text.ascent()) / 2f
                canvas.drawText(face, rect.centerX(), cy, text)
            } else {
                fill.color = BACK
                canvas.drawRoundRect(rect, radius, radius, fill)
                stroke.color = BACK_EDGE
                stroke.strokeWidth = cell * 0.03f
                canvas.drawRoundRect(rect, radius, radius, stroke)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        if (cell <= 0f) return true
        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (c !in 0 until g.cols || r !in 0 until g.rows) return true
        onTap?.invoke(r * g.cols + c)
        return true
    }

    private companion object {
        // 背面原来 #3A3140 在页底上 1.46:1，背面跟背景一样黑，
        // “哪些牌还没翻”直接看不出来（记忆翻牌靠这个判进度）。
        val BACK: Int get() = if (Palette.dark) 0xFF746280.toInt() else 0xFF8C8B91.toInt()
        val BACK_EDGE: Int get() = if (Palette.dark) 0xFF887699.toInt() else 0xFF5F5D66.toInt()
        val FACE_OPEN: Int get() = Palette.i(0xFFEDE7F6.toInt())
        val FACE_DONE: Int get() = Palette.i(0xFF6C5CE7.toInt())
        /** 浅色卡面上的字。卡面不跟主题走，所以字也不跟 —— 固定深色。 */
        val WORD: Int get() = 0xFF2A2833.toInt()

        /**
         * 花色用图形符号不用 emoji。
         * emoji 依赖系统字体，各家渲染差异大，有的还会画成方块；
         * 几何符号在所有 Android 上都长得一样。
         */
        val FACE_CHARS = arrayOf(
            "★", "●", "▲", "■", "◆", "✦", "❖", "◐",
            "☀", "☂", "♠", "♣", "♥", "♦", "♪", "⚑",
            "☘", "✈", "✂", "⚙", "☯", "✿", "❄", "⚡"
        )
    }
}
