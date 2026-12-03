package com.qr2017.game.doubleklondike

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
 * 双牌接龙牌桌。
 *
 * 上排两行：**第一行 牌堆 + 废牌堆 + 前 4 垛基础堆；第二行 后 4 垛基础堆**。
 * 下排 9 列。
 *
 * 点击回调 [onTap]：`(区域, 下标, y)` —— 0 列 / 1 牌堆 / 2 废牌堆 / 3 基础堆。
 */
class DoubleKlondikeView(ctx: Context) : View(ctx) {

    var game: DoubleKlondike? = null
        set(v) {
            field = v
            invalidate()
        }

    var selArea = -1
        private set
    var selIndex = -1
        private set
    var selCount = 0
        private set

    var onTap: ((Int, Int, Float) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private var cardW = 0f
    private var cardH = 0f
    private var gap = 0f
    private var row0Y = 0f
    private var row1Y = 0f
    private var colTopY = 0f

    private val rect = RectF()

    private val cardY = Array(DoubleKlondike.COLS) { FloatArray(80) }

    fun setSelection(area: Int, index: Int, count: Int) {
        selArea = area; selIndex = index; selCount = count; invalidate()
    }

    fun clearSelection() {
        selArea = -1; selIndex = -1; selCount = 0; invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutCards() {
        val w = width.toFloat()
        gap = w * 0.008f
        cardW = (w - gap * (DoubleKlondike.COLS + 1)) / DoubleKlondike.COLS
        cardH = cardW * 1.42f
        row0Y = gap
        row1Y = row0Y + cardH + gap
        colTopY = row1Y + cardH + gap * 2f
    }

    private fun colX(i: Int) = gap + i * (cardW + gap)

    /** 上排位子：0 牌堆、1 废牌堆、2..5 第一行基础堆、6..9 第二行基础堆。 */
    private fun slotX(slot: Int): Float = colX(slot % 6)

    private fun slotY(slot: Int): Float = if (slot < 6) row0Y else row1Y

    private fun stepFor(g: DoubleKlondike): Float {
        var deepest = 0
        for (i in 0 until DoubleKlondike.COLS) deepest = max(deepest, g.cols[i].size)
        if (deepest <= 1) return cardH * 0.30f
        val avail = height - colTopY - cardH - gap * 2f
        val per = avail / deepest.coerceAtLeast(1)
        return min(cardH * 0.30f, max(cardH * 0.10f, per))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutCards()

        fill.color = BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 牌堆
        slotFrame(canvas, 0)
        if (g.dealsLeft() > 0) {
            drawBack(canvas, slotX(0), row0Y)
        } else {
            text.color = SLOT_TEXT
            text.textSize = cardW * 0.30f
            canvas.drawText("↺", slotX(0) + cardW / 2f, row0Y + cardH * 0.60f, text)
        }

        // 废牌堆
        slotFrame(canvas, 1)
        g.waste.lastOrNull()?.let { drawFace(canvas, it, slotX(1), row0Y) }
        if (selArea == 2) outline(canvas, slotX(1), row0Y)

        // 8 垛基础堆
        for (i in 0 until DoubleKlondike.FOUND_PILES) {
            val slot = 2 + i
            val x = slotX(slot)
            val y = slotY(slot)
            slotFrame(canvas, slot)
            val n = g.found[i]
            if (n > 0) {
                drawFace(canvas, (i / 2) * 13 + (n - 1), x, y)
            } else {
                text.color = SLOT_TEXT
                text.textSize = cardW * 0.36f
                // 同花色两垛，用花色符号标出来就够区分
                canvas.drawText("♠♥♣♦"[i / 2].toString(), x + cardW / 2f, y + cardH * 0.60f, text)
            }
        }

        // 9 列
        val step = stepFor(g)
        for (i in 0 until DoubleKlondike.COLS) {
            var y = colTopY
            val col = g.cols[i]
            if (col.isEmpty()) slotFrameAt(canvas, colX(i), y)
            for (k in col.indices) {
                if (k < 80) cardY[i][k] = y
                if (k < g.faceDown[i]) drawBack(canvas, colX(i), y)
                else drawFace(canvas, col[k], colX(i), y)
                y += if (k < g.faceDown[i]) step * 0.55f else step
            }
            if (selArea == 0 && selIndex == i && selCount > 0) {
                val start = col.size - selCount
                if (start in col.indices) {
                    val y0 = cardY[i][start]
                    val y1 = min(cardY[i][col.size - 1] + cardH, height.toFloat())
                    rect.set(colX(i), y0, colX(i) + cardW, y1)
                    stroke.color = Palette.p("#EDC22E")
                    stroke.strokeWidth = max(2.5f, cardW * 0.06f)
                    canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke)
                }
            }
        }
    }

    private fun slotFrame(canvas: Canvas, slot: Int) =
        slotFrameAt(canvas, slotX(slot), slotY(slot))

    private fun slotFrameAt(canvas: Canvas, x: Float, y: Float) {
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
        stroke.color = BACK_PATTERN
        stroke.strokeWidth = max(1f, cardW * 0.015f)
        val inset = cardW * 0.16f
        canvas.drawRoundRect(
            RectF(x + inset, y + inset, x + cardW - inset, y + cardH - inset),
            r * 0.6f, r * 0.6f, stroke
        )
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
        text.textSize = cardW * 0.38f
        canvas.drawText(Cards.name(card), x + cardW * 0.22f, y + cardH * 0.20f, text)
        text.textSize = cardW * 0.26f
        canvas.drawText("♠♥♣♦"[Cards.suit(card)].toString(), x + cardW * 0.22f, y + cardH * 0.34f, text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (game == null) return true
        if (cardW <= 0f) return true

        // 上排两行
        for (slot in 0 until 10) {
            val y = slotY(slot)
            if (event.y < y || event.y > y + cardH) continue
            val x = slotX(slot)
            if (event.x < x || event.x > x + cardW) continue
            when (slot) {
                0 -> onTap?.invoke(1, 0, event.y)
                1 -> onTap?.invoke(2, 0, event.y)
                else -> onTap?.invoke(3, slot - 2, event.y)
            }
            return true
        }

        if (event.y < colTopY) return true
        val c = ((event.x - gap) / (cardW + gap)).toInt()
        if (c !in 0 until DoubleKlondike.COLS) return true
        onTap?.invoke(0, c, event.y)
        return true
    }

    fun hitIndex(col: Int, y: Float): Int {
        val g = game ?: return -1
        val n = g.cols[col].size
        if (n == 0) return -1
        for (k in n - 1 downTo 0) {
            if (k >= 80) continue
            if (y >= cardY[col][k]) return k
        }
        return 0
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF1B3A2A.toInt())
        val FACE: Int get() = Palette.i(0xFFF6F4EE.toInt())
        val FACE_EDGE: Int get() = Palette.i(0xFF9A968C.toInt())
        val BLACK: Int get() = Palette.i(0xFF23212A.toInt())
        val RED: Int get() = Palette.i(0xFFC62828.toInt())
        val BACK: Int get() = Palette.i(0xFF2F5C8A.toInt())
        val BACK_EDGE: Int get() = Palette.i(0xFF1B3A5C.toInt())
        val BACK_PATTERN: Int get() = Palette.i(0x66FFFFFF)
        val SLOT_EDGE: Int get() = if (Palette.dark) 0x66FFFFFF else 0x55000000
        val SLOT_TEXT: Int get() = if (Palette.dark) 0x55FFFFFF else 0x44000000
    }
}
