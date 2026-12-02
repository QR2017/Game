package com.qr2017.game.freecell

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
 * 空当接龙牌桌。
 *
 * 布局分两区：上面一行是 **4 个空闲单元（左）+ 4 个基础堆（右）**，
 * 下面 8 列。点牌选中、点目标落下 —— 因为空当接龙没有暗牌，
 * 不需要蜘蛛纸牌那种「自动选中整段」的猜测，选哪张就搬哪张起的整段。
 *
 * 点击回调统一走 [onTap]：`(区域, 下标, y)`。
 * 区域：0 = 列、1 = 空闲单元、2 = 基础堆。y 用来在列里定位点中了第几张。
 */
class FreeCellView(ctx: Context) : View(ctx) {

    var game: FreeCell? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 选中的东西：区域 + 下标（列里还带张数）。空表示没选。 */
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
    private var topY = 0f
    private var colTopY = 0f
    private val rect = RectF()

    /** 每列每张牌的 y，命中判定用。 */
    private val cardY = Array(FreeCell.COLS) { FloatArray(64) }

    fun setSelection(area: Int, index: Int, count: Int) {
        selArea = area
        selIndex = index
        selCount = count
        invalidate()
    }

    fun clearSelection() {
        selArea = -1
        selIndex = -1
        selCount = 0
        invalidate()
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
        gap = w * 0.010f
        cardW = (w - gap * (FreeCell.COLS + 1)) / FreeCell.COLS
        cardH = cardW * 1.42f
        topY = gap
        colTopY = topY + cardH + gap * 2f
    }

    private fun colX(i: Int) = gap + i * (cardW + gap)

    /** 上面一行：前 4 个位子是单元，后 4 个是基础堆，**同一套 x**。 */
    private fun slotX(i: Int) = colX(i)

    private fun stepFor(g: FreeCell): Float {
        var deepest = 0
        for (i in 0 until FreeCell.COLS) deepest = max(deepest, g.cols[i].size)
        if (deepest <= 1) return cardH * 0.34f
        val avail = height - colTopY - cardH - gap * 2f
        val per = avail / deepest.coerceAtLeast(1)
        return min(cardH * 0.34f, max(cardH * 0.14f, per))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutCards()

        fill.color = BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 上排：单元 + 基础堆
        for (i in 0 until 4) {
            val x = slotX(i)
            // 空闲单元
            rect.set(x, topY, x + cardW, topY + cardH)
            canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke.apply {
                color = SLOT_EDGE
                strokeWidth = max(1f, cardW * 0.02f)
            })
            val c = g.cells[i]
            if (c >= 0) drawFace(canvas, c, x, topY)
            if (selArea == 1 && selIndex == i) outline(canvas, x, topY)

            // 基础堆
            val fx = slotX(4 + i)
            rect.set(fx, topY, fx + cardW, topY + cardH)
            canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke.apply {
                color = SLOT_EDGE
                strokeWidth = max(1f, cardW * 0.02f)
            })
            val n = g.found[i]
            if (n > 0) drawFace(canvas, i * 13 + (n - 1), fx, topY)
            else {
                // 空基础堆画个淡淡的花色字，一眼看出这是哪一摞
                text.color = SLOT_TEXT
                text.textSize = cardW * 0.40f
                canvas.drawText("♠♥♣♦"[i].toString(), fx + cardW / 2f, topY + cardH * 0.62f, text)
            }
        }

        // 8 列
        val step = stepFor(g)
        for (i in 0 until FreeCell.COLS) {
            var y = colTopY
            val col = g.cols[i]
            if (col.isEmpty()) {
                rect.set(colX(i), y, colX(i) + cardW, y + cardH)
                canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke.apply {
                    color = SLOT_EDGE
                    strokeWidth = max(1f, cardW * 0.02f)
                })
            }
            for (k in col.indices) {
                if (k < 64) cardY[i][k] = y
                drawFace(canvas, col[k], colX(i), y)
                y += step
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

    private fun outline(canvas: Canvas, x: Float, y: Float) {
        rect.set(x, y, x + cardW, y + cardH)
        stroke.color = Palette.p("#EDC22E")
        stroke.strokeWidth = max(2.5f, cardW * 0.06f)
        canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke)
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
        // 角标：左上角，一行点数一行花色
        canvas.drawText(Cards.name(card), x + cardW * 0.22f, y + cardH * 0.20f, text)
        text.textSize = cardW * 0.28f
        canvas.drawText("♠♥♣♦"[Cards.suit(card)].toString(), x + cardW * 0.22f, y + cardH * 0.34f, text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        if (cardW <= 0f) return true

        // 上排？
        if (event.y >= topY && event.y <= topY + cardH) {
            val c = ((event.x - gap) / (cardW + gap)).toInt()
            if (c in 0 until FreeCell.COLS) {
                if (c < 4) onTap?.invoke(1, c, event.y) else onTap?.invoke(2, c - 4, event.y)
                return true
            }
            return true
        }

        // 下面 8 列
        val c = ((event.x - gap) / (cardW + gap)).toInt()
        if (c !in 0 until FreeCell.COLS) return true
        onTap?.invoke(0, c, event.y)
        return true
    }

    /** 这一列里点中的是第几张；空列返回 -1。 */
    fun hitIndex(col: Int, y: Float): Int {
        val g = game ?: return -1
        val n = g.cols[col].size
        if (n == 0) return -1
        for (k in n - 1 downTo 0) {
            if (k >= 64) continue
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
        val SLOT_EDGE: Int get() = if (Palette.dark) 0x66FFFFFF else 0x55000000
        val SLOT_TEXT: Int get() = if (Palette.dark) 0x55FFFFFF else 0x44000000
    }
}
