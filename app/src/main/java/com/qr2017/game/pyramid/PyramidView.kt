package com.qr2017.game.pyramid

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
 * 金字塔纸牌牌桌。
 *
 * 上排：**牌堆（左）+ 废牌堆（右）**；下面是 7 行三角（第 r 行 r+1 张）。
 *
 * 台面只给每张牌留出顶部一条（[stepY] 高）显示点数，下层牌盖住上层牌 ——
 * 与规则层 `isCovered`（下面两张压住上面那张）一致。触摸按**最后画上去的那张**命中，
 * 所以重叠区点到的永远是实际能动的下层牌。
 *
 * 点击回调 [onTap]：`(区域, 下标)` —— 0 台面 / 1 牌堆 / 2 废牌堆。
 */
class PyramidView(ctx: Context) : View(ctx) {

    var game: Pyramid? = null
        set(v) {
            field = v
            invalidate()
        }

    var sel = -1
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
    private var pyrTopY = 0f
    private var stepX = 0f
    private var stepY = 0f
    private var midX = 0f

    private val rect = RectF()

    fun setSelection(pos: Int) { sel = pos; invalidate() }
    fun clearSelection() { sel = -1; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutCards() {
        val w = width.toFloat()
        gap = w * 0.012f
        // 三角最宽一行 7 张，再留一侧余量给错位
        cardW = (w - gap * 8f) / 7f
        cardH = cardW * 1.42f

        // 上排两个位子居中
        midX = w / 2f

        // 三角：每行右移半张
        stepX = cardW * 0.55f
        // 纵向露出的高度必须够看清点数：不能低于牌高的 22%
        stepY = max(cardH * 0.24f, min(cardH * 0.34f, (height - gap * 3f - cardH * 2.2f) / (Pyramid.ROWS + 1f)))

        topY = gap
        pyrTopY = topY + cardH + gap * 2.5f
    }

    private fun cardX(r: Int, c: Int): Float =
        (width / 2f) - (r + 1) * stepX / 2f + c * stepX + (cardW - stepX) / 2f

    private fun cardY(r: Int): Float = pyrTopY + r * stepY

    private fun slotX(i: Int): Float = midX - cardW - gap + i * (cardW + gap) * 1.6f

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg2 = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutCards()

        bg.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

        // 上排：牌堆、废牌堆
        slot(canvas, slotX(0), topY)
        if (g.dealsLeft() > 0) drawBack(canvas, slotX(0), topY)
        else {
            text.color = SLOT_TEXT
            text.textSize = cardW * 0.30f
            canvas.drawText("↺", slotX(0) + cardW / 2f, topY + cardH * 0.60f, text)
        }

        slot(canvas, slotX(1), topY)
        g.waste.lastOrNull()?.let { drawFace(canvas, it, slotX(1), topY) }

        // 三角：**从塔尖往下画**。规则层是「下面两张压住上面那张」（isCovered），
        // 所以下面那行必须后画、盖在上面 —— 顺序反了就成了塔尖压着底下，玩家看到的
        // 「能动的牌」和实际能动的那张正好相反（0.2.31 修的就是这个）。
        for (pos in Pyramid.paintOrder()) {
            val rc = g.rowCol(pos)
            val r = rc.first
            val c = rc.second
            val card = g.pyr[pos]
            val x = cardX(r, c)
            val y = cardY(r)
            if (card < 0) {
                // 消掉的洞只留淡影，让「还剩几层」看得出来
                bg2.color = HOLE
                rect.set(x, y, x + cardW, y + cardH)
                canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, bg2)
                continue
            }
            // 底行没人压着，整张牌都露着 —— 画完整牌面；上面各行只露顶上一条。
            val strip = if (r < Pyramid.ROWS - 1) stepY else 0f
            drawFace(canvas, card, x, y, strip = strip, dim = g.isCovered(r, c))
        }

        // 选中高亮（最上层画，免得被别的牌盖住）
        if (sel in 0 until Pyramid.PYR && game!!.pyr[sel] >= 0) {
            val rc = game!!.rowCol(sel)
            rect.set(
                cardX(rc.first, rc.second), cardY(rc.first),
                cardX(rc.first, rc.second) + cardW, cardY(rc.first) + cardH
            )
            stroke.color = Palette.p("#EDC22E")
            stroke.strokeWidth = max(2.5f, cardW * 0.08f)
            canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke)
        }
    }

    private fun slot(canvas: Canvas, x: Float, y: Float) {
        rect.set(x, y, x + cardW, y + cardH)
        stroke.color = SLOT_EDGE
        stroke.strokeWidth = max(1f, cardW * 0.02f)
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

    /**
     * 画一张明牌。
     *
     * [strip] > 0 时表示这张牌只露出顶部这么高（金字塔塔身），点数就画在这条里 ——
     * 照原来的位置画（牌高 20%）会被下一行整条盖住，等于看不见。[strip] = 0 表示整张可见。
     */
    private fun drawFace(
        canvas: Canvas,
        card: Int,
        x: Float,
        y: Float,
        strip: Float = 0f,
        dim: Boolean = false,
    ) {
        rect.set(x, y, x + cardW, y + cardH)
        val r = cardW * 0.10f
        fill.color = FACE
        canvas.drawRoundRect(rect, r, r, fill)
        // 被压住的牌压暗一点，一眼看出哪张能动
        if (dim) {
            bg2.color = DIM
            canvas.drawRoundRect(rect, r, r, bg2)
        }
        stroke.color = FACE_EDGE
        stroke.strokeWidth = max(1f, cardW * 0.02f)
        canvas.drawRoundRect(rect, r, r, stroke)

        text.color = if (Cards.isRed(card)) RED else BLACK
        if (strip > 0f) {
            // 这一局只比点数（和为 13），花色无关 —— 一条窄缝里只放点数，最好认。
            text.textSize = min(strip * 0.70f, cardW * 0.44f)
            canvas.drawText(Cards.name(card), x + cardW / 2f, y + strip * 0.82f, text)
            return
        }
        text.textSize = cardW * 0.40f
        canvas.drawText(Cards.name(card), x + cardW * 0.20f, y + cardH * 0.20f, text)
        text.textSize = cardW * 0.26f
        canvas.drawText("♠♥♣♦"[Cards.suit(card)].toString(), x + cardW * 0.20f, y + cardH * 0.34f, text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        if (cardW <= 0f) return true

        // 上排
        if (event.y in topY..(topY + cardH)) {
            val x0 = slotX(0)
            val x1 = slotX(1)
            if (event.x in x0..(x0 + cardW)) { onTap?.invoke(1, 0); return true }
            if (event.x in x1..(x1 + cardW)) { onTap?.invoke(2, 0); return true }
            return true
        }

        // 三角：从最下层往上找（上层的牌压在下层上）
        for (r in Pyramid.ROWS - 1 downTo 0) {
            val y = cardY(r)
            if (event.y < y || event.y > y + cardH) continue
            for (c in 0..r) {
                val x = cardX(r, c)
                if (event.x < x || event.x > x + cardW) continue
                val pos = Pyramid.idx(r, c)
                if (g.pyr[pos] < 0) continue
                onTap?.invoke(0, pos)
                return true
            }
        }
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

        /** 消掉的位置：比桌面绿再深一档，浅色模式下也看得见。 */
        val HOLE: Int get() = if (Palette.dark) 0x33000000 else 0x22000000

        /** 被压住的牌：盖一层淡黑，与 [HOLE] 同口径（半透明，不进 LIGHT 表）。 */
        val DIM: Int get() = if (Palette.dark) 0x33000000 else 0x22000000
        val SLOT_EDGE: Int get() = if (Palette.dark) 0x66FFFFFF else 0x55000000
        val SLOT_TEXT: Int get() = if (Palette.dark) 0x55FFFFFF else 0x44000000
    }
}