package com.qr2017.game.golf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Cards
import com.qr2017.game.core.Palette
import kotlin.math.max
import kotlin.math.min

/**
 * 高尔夫纸牌牌桌。
 *
 * 上排：**牌堆（左）+ 废牌堆（右）**；下排 7 列，每列只露出顶牌。
 *
 * 点击回调 [onTap]：`(区域, 下标)` —— 0 列 / 1 牌堆 / 2 废牌堆。
 */
class GolfView(ctx: Context) : View(ctx) {

    var game: Golf? = null
        set(v) {
            field = v
            invalidate()
        }

    var selArea = -1
        private set
    var selCol = -1
        private set

    var onTap: ((Int, Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private var cardW = 0f
    private var cardH = 0f
    private var gap = 0f
    private var topY = 0f
    private var colTopY = 0f

    private val rect = RectF()

    /** 每列最多 5 张，顺序叠放；这里存每张牌的顶部 y。 */
    private val cardY = Array(Golf.COLS) { FloatArray(8) }

    fun setSelection(area: Int, col: Int) { selArea = area; selCol = col; invalidate() }
    fun clearSelection() { selArea = -1; selCol = -1; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutCards() {
        val w = width.toFloat()
        gap = w * 0.010f
        cardW = (w - gap * (Golf.COLS + 1)) / Golf.COLS
        cardH = cardW * 1.42f
        topY = gap
        colTopY = topY + cardH + gap * 2f
    }

    private fun colX(i: Int) = gap + i * (cardW + gap)

    private fun stepFor(g: Golf): Float {
        var deepest = 0
        for (i in 0 until Golf.COLS) deepest = max(deepest, g.cols[i].size)
        if (deepest <= 1) return cardH * 0.30f
        val avail = height - colTopY - cardH - gap * 2f
        return min(cardH * 0.30f, max(cardH * 0.12f, avail / deepest))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutCards()

        fill.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 上排：牌堆 + 废牌堆
        slot(canvas, colX(0), topY)
        if (g.dealsLeft() > 0) drawBack(canvas, colX(0), topY)
        else {
            text.color = SLOT_TEXT
            text.textSize = cardW * 0.30f
            canvas.drawText("—", colX(0) + cardW / 2f, topY + cardH * 0.60f, text)
        }

        slot(canvas, colX(1), topY)
        g.waste.lastOrNull()?.let { drawFace(canvas, it, colX(1), topY) }
        if (selArea == 2) outline(canvas, colX(1), topY)

        // 7 列
        val step = stepFor(g)
        for (i in 0 until Golf.COLS) {
            val col = g.cols[i]
            if (col.isEmpty()) {
                slot(canvas, colX(i), colTopY)
                continue
            }
            var y = colTopY
            for (k in col.indices) {
                if (k < 8) cardY[i][k] = y
                // 高尔夫只露顶牌：暗牌画背面但不叠高，只有最后一张明牌往前推
                if (k < g.faceDown[i]) drawBack(canvas, colX(i), y)
                else drawFace(canvas, col[k], colX(i), y)
                y += if (k < g.faceDown[i]) step * 0.5f else step
            }
            if (selArea == 0 && selCol == i) {
                val y0 = cardY[i][col.size - 1]
                rect.set(colX(i), y0, colX(i) + cardW, min(y0 + cardH, height.toFloat()))
                stroke.color = Palette.p("#EDC22E")
                stroke.strokeWidth = max(2.5f, cardW * 0.06f)
                canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke)
            }
        }
    }

    private fun slot(canvas: Canvas, x: Float, y: Float) {
        rect.set(x, y, x + cardW, y + cardH)
        stroke.color = SLOT_EDGE
        stroke.strokeWidth = max(1f, cardW * 0.02f)
        canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke)
    }

    private fun outline(canvas: Canvas, x: Float, y: Float) {
        rect.set(x, y, x + cardW, y + cardH)
        stroke.color = Palette.p("#EDC22E")
        stroke.strokeWidth = max(2.5f, cardW * 0.06f)
        canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke)
    }

    private fun drawBack(canvas: Canvas, x: Float, y: Float) {
        rect.set(x, y, x + cardW, y + cardH)
        val r = cardW * 0.10f
        fill.color = BACK
        canvas.drawRoundRect(rect, r, r, fill)
        stroke.color = BACK_EDGE
        stroke.strokeWidth = max(1f, cardW * 0.02f)
        canvas.drawRoundRect(rect, r, r, stroke)
    }

    private fun drawFace(canvas: Canvas, card: Int, x: Float, y: Float) {
        rect.set(x, y, x + cardW, y + cardH)
        val r = cardW * 0.10f
        fill.color = FACE
        canvas.drawRoundRect(rect, r, r, fill)
        stroke.color = FACE_EDGE
        stroke.strokeWidth = max(1f, cardW * 0.02f)
        canvas.drawRoundRect(rect, r, r, stroke)

        val red = Cards.isRed(card)
        text.color = if (red) RED else BLACK
        text.textSize = cardW * 0.40f
        canvas.drawText(Cards.name(card), x + cardW * 0.22f, y + cardH * 0.20f, text)
        text.textSize = cardW * 0.28f
        canvas.drawText("♠♥♣♦"[Cards.suit(card)].toString(), x + cardW * 0.22f, y + cardH * 0.34f, text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (game == null) return true
        if (cardW <= 0f) return true

        if (event.y in topY..(topY + cardH)) {
            val c = ((event.x - gap) / (cardW + gap)).toInt()
            if (c == 0) { onTap?.invoke(1, 0); return true }
            if (c == 1) { onTap?.invoke(2, 0); return true }
            return true
        }

        val c = ((event.x - gap) / (cardW + gap)).toInt()
        if (c !in 0 until Golf.COLS) return true
        onTap?.invoke(0, c)
        return true
    }

    private companion object {
        val BOARD: Int get() = Palette.i(0xFF1B3A2A.toInt())
        val FACE: Int get() = Palette.i(0xFFF6F4EE.toInt())
        val FACE_EDGE: Int get() = Palette.i(0xFF9A968C.toInt())
        val BLACK: Int get() = Palette.i(0xFF23212A.toInt())
        val RED: Int get() = Palette.i(0xFFC62828.toInt())
        val BACK: Int get() = Palette.i(0xFF2F5C8A.toInt())
        val BACK_EDGE: Int get() = Palette.i(0xFF1B3A5C.toInt())
        val SLOT_EDGE: Int get() = if (Palette.dark) 0x66FFFFFF else 0x55000000
        val SLOT_TEXT: Int get() = if (Palette.dark) 0x55FFFFFF else 0x44000000
    }
}
