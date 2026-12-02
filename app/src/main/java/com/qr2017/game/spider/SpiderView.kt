package com.qr2017.game.spider

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.max
import kotlin.math.min

/**
 * 蜘蛛纸牌牌桌。
 *
 * 布局：10 列等宽，牌面竖向叠放。叠压间距按点数动态收紧 ——
 * 一列最多可能堆 20 多张（全明牌且没接上），用固定间距会画出屏幕。
 *
 * ## 点击口径
 *
 * 蜘蛛纸牌是「先选后落」，但选择的对象不是一张牌，而是**一个可以整段搬走的串**。
 * 所以点一列时：
 * - 先算这一列末尾能整体搬多远（[Spider.movableLen]）；
 * - 如果点中的牌在可搬段里，选中它上面那一段（而不是单张）；
 * - 再点目标列就整段搬过去。
 *
 * 这样玩家点「4」就自动带上 3、2、A，不用一张一张点 —— 那在这种牌数下没法玩。
 */
class SpiderView(ctx: Context) : View(ctx) {

    var game: Spider? = null
        set(value) {
            field = value
            invalidate()
        }

    /** 选中的 `(列, 张数)`；张数 0 表示没选。 */
    var selCol: Int = -1
        private set
    var selCount: Int = 0
        private set

    /** 点回调：`onTap(列, 触点 y)` —— 传 y 是为了算出点中了第几张牌。 */
    var onTap: ((Int, Float) -> Unit)? = null
    var onInvalid: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private var cardW = 0f
    private var cardH = 0f
    private var gapX = 0f
    private var topY = 0f
    private val rect = RectF()

    /** 每列每张牌的 y 坐标，已算好；点击命中判定用它。 */
    private val cardY = Array(Spider.COLS) { FloatArray(112) }

    /** 选中某列末尾 count 张。 */
    fun setSelection(col: Int, count: Int) {
        selCol = col
        selCount = count
        invalidate()
    }

    fun clearSelection() {
        selCol = -1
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
        gapX = w * 0.012f
        cardW = (w - gapX * (Spider.COLS + 1)) / Spider.COLS
        cardH = cardW * 1.42f
        topY = gapX * 1.5f
    }

    private fun colX(i: Int) = gapX + i * (cardW + gapX)

    /**
     * 列的叠压步长：牌多时自动收紧，保证最长列也不出屏。
     *
     * 这个值同时是「每张牌露出来的高度」—— 点数必须画在这条缝里才看得见，
     * 所以下限不能压得太小，否则牌一多就全成了没字的纸片。
     */
    private fun stepFor(g: Spider): Float {
        var deepest = 0
        for (i in 0 until Spider.COLS) deepest = max(deepest, g.cols[i].size)
        if (deepest <= 1) return cardH * 0.34f
        // 预留一行（发牌后可能 +1）和底部空间
        val avail = height - topY - cardH - gapX * 2f
        val per = avail / (deepest + 1)
        return min(cardH * 0.34f, max(cardH * 0.12f, per))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutCards()

        fill.color = BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        val step = stepFor(g)

        for (i in 0 until Spider.COLS) {
            var y = topY
            val col = g.cols[i]
            for (k in col.indices) {
                if (k < 112) cardY[i][k] = y
                drawCard(canvas, g, i, k, y, step)
                // 暗牌压得紧一点，明牌留出点数可见的高度
                y += if (k < g.faceDown[i]) step * 0.55f else step
            }
        }

        // 选中高亮：整段描金边
        if (selCol >= 0 && selCount > 0) {
            val g2 = game ?: return
            val start = g2.cols[selCol].size - selCount
            if (start in g2.cols[selCol].indices) {
                val y0 = cardY[selCol][start]
                val y1 = cardY[selCol][g2.cols[selCol].size - 1] + cardH
                rect.set(colX(selCol), y0, colX(selCol) + cardW, min(y1, height.toFloat()))
                stroke.color = Palette.p("#EDC22E")
                stroke.strokeWidth = max(2.5f, cardW * 0.06f)
                canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke)
            }
        }
    }

    private fun drawCard(canvas: Canvas, g: Spider, col: Int, k: Int, y: Float, step: Float) {
        val x = colX(col)
        rect.set(x, y, x + cardW, y + cardH)
        val r = cardW * 0.10f

        val faceDown = k < g.faceDown[col]
        if (faceDown) {
            fill.color = BACK
            canvas.drawRoundRect(rect, r, r, fill)
            stroke.color = BACK_EDGE
            stroke.strokeWidth = max(1f, cardW * 0.02f)
            canvas.drawRoundRect(rect, r, r, stroke)
            // 背面网格：一眼看出是扣着的
            stroke.color = BACK_PATTERN
            stroke.strokeWidth = max(1f, cardW * 0.015f)
            val inset = cardW * 0.16f
            canvas.drawRoundRect(
                RectF(x + inset, y + inset, x + cardW - inset, y + cardH - inset),
                r * 0.6f, r * 0.6f, stroke
            )
            return
        }

        val card = g.cols[col][k]
        val suit = SpiderDeck.suitOf(card)
        fill.color = FACE
        canvas.drawRoundRect(rect, r, r, fill)
        stroke.color = FACE_EDGE
        stroke.strokeWidth = max(1f, cardW * 0.02f)
        canvas.drawRoundRect(rect, r, r, stroke)

        // 花色：单花色档位全是黑桃 0 → 红色只出现在 2/4 花色档
        val red = suit == 1 || suit == 3
        text.color = if (red) RED else BLACK

        // ## 点数画在哪，决定了这游戏能不能玩
        //
        // 牌是竖着叠的，每张只露出顶上 `step` 这一条（最多牌高的 34%）。
        // 早先点数画在牌高的 60% 处 —— 那是牌的**中间**，永远压在下一张底下，
        // 于是整列只看得到最底下那张有字，上面全是空白纸条。
        // 现在按露出高度来定字号并居中在缝里。
        val band = max(step, cardH * 0.16f)
        val ts = min(cardW * 0.50f, band * 0.70f)
        text.textSize = ts
        val baseline = y + (band + ts * 0.72f) / 2f
        canvas.drawText(SpiderDeck.name(card), x + cardW / 2f, baseline, text)

        // 左上角小花色点：四花色档位靠它区分，比只写字母快
        if (g.suits > 1) {
            fill.color = if (red) RED else BLACK
            canvas.drawCircle(x + cardW * 0.17f, y + band * 0.5f, cardW * 0.055f, fill)
        }

        // 每列最后一张是整张露着的，再在中间补一个大号点数，一眼看清是什么牌
        if (k == g.cols[col].size - 1) {
            text.textSize = cardW * 0.52f
            canvas.drawText(
                SpiderDeck.name(card),
                x + cardW / 2f,
                y + cardH * 0.66f,
                text
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        if (cardW <= 0f) return true

        // 先按 x 定列：10 列等宽，比按牌面矩形命中更稳
        val c = ((event.x - gapX) / (cardW + gapX)).toInt()
        if (c !in 0 until Spider.COLS) return true

        onTap?.invoke(c, event.y)
        return true
    }

    /**
     * 这一列里被点中的是哪一张。
     *
     * 从上往下找第一张「顶边不低于触点」的牌 —— 因为牌是叠着的，
     * 视觉上可见的永远是每张牌的**上半部分**，所以判据用顶边而不是中心。
     * 返回 0 表示点在了最底下那张的可见区域之外（当成点了整列）。
     */
    fun hitIndex(col: Int, y: Float): Int {
        val g = game ?: return -1
        val n = g.cols[col].size
        if (n == 0) return -1
        for (k in n - 1 downTo 0) {
            if (k >= 112) continue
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
    }
}
