package com.qr2017.game.spider

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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

    /** 点发牌堆。放在右下角，和「发牌」按钮同效，但不用抬头找按钮。 */
    var onStockTap: (() -> Unit)? = null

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

    /**
     * 底部留给发牌堆的高度。
     *
     * 10 列已经把横向占满，发牌堆只能放在最右列下方，而列深时牌会一直排到屏幕底
     * —— 直接叠上去会盖住牌、还会吃掉点击。所以在 `stepFor` 的可用高度里
     * 先扣掉这一条，牌永远排不到发牌堆上面。
     */
    private var stockH = 0f
    private val rect = RectF()
    private val path = Path()

    /** 花色符号，下标与 [SpiderDeck.suitOf] 一致。 */
    private val suits = arrayOf("\u2660", "\u2665", "\u2663", "\u2666")

    /** 发牌堆的屏幕矩形；为空表示已发完，点不到。 */
    private val stockRect = RectF()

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
        // 必须盖住发牌堆的整个高度（见 drawStock 的实测值），否则最深的列会压到它上面
        stockH = cardH * 0.70f + gapX * 2f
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
        // 牌堆发完后右下角那块空出来，让列把这段高度吃回去
        val reserve = if (g.dealsLeft() > 0) stockH else 0f
        // 预留一行（发牌后可能 +1）和底部空间
        val avail = height - topY - cardH - gapX * 2f - reserve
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
            // 空列画一个虚位框 —— 另外两个纸牌的空列都有槽位，
            // 蜘蛛原来是一片空白，玩家看不出「这一列是可以落子的」。
            if (g.cols[i].isEmpty()) drawEmptySlot(canvas, i)
            var y = topY
            val col = g.cols[i]
            for (k in col.indices) {
                if (k < 112) cardY[i][k] = y
                drawCard(canvas, g, i, k, y, step)
                // 暗牌压得紧一点，明牌留出点数可见的高度
                y += if (k < g.faceDown[i]) step * 0.55f else step
            }
        }

        // 发牌堆：右下角画一小叠牌背 + 剩余次数，不占列位（列只有 10 个）。
        drawStock(canvas, g)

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
            drawBack(canvas, x, y)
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

        // ## 一张牌只画一处角标，但必须是「点数 + 花色」两样
        //
        // 牌是竖着叠的，每张只露出顶上 `step` 这一条（最多牌高的 34%）。
        // 角标必须落在这条缝里 —— 画到牌中间会被下一张整片盖住。
        //
        // 另外两个纸牌（空当接龙/接龙）是「点数在上、花色在下」两行角标，
        // 但那是全明牌、每张几乎整个露出来的布局，照搬到这里放不下。
        // 这里改成**同一行：点数在左、花色在右**，单花色档位也画花色 ——
        // 原来只在多花色档位点一个小圆点，单花色看着就是一张只有字母的纸片，
        // 这正是「简陋」的来源。
        val band = max(step, cardH * 0.16f)
        drawCornerBadge(canvas, card, x, y, band)

        // 露出来的高度：每张牌只露出 step，但一列最后那张整张都在外面。
        val visH = if (k == g.cols[col].size - 1) cardH else step

        // 露出得多时右下角补一个大花色水印。
        // 单花色档位一整摞牌长得一模一样，靠它一眼分出「哪几张是连着的」；
        // 另外两个纸牌的牌面也都有花色，这里补齐才不显得空。
        if (visH >= cardH * 0.55f) {
            text.textSize = cardW * 0.44f
            val a = text.alpha
            text.alpha = 0x34
            canvas.drawText(suits[suit], x + cardW * 0.72f, y + visH - cardH * 0.14f, text)
            text.alpha = a
        }
    }

    /**
     * 角标：`A♠` 这样「点数 + 花色」横排，靠左上。
     *
     * 字号按 [band] 夹取，保证最深的列（band 压到 cardH*0.16）也放得下；
     * 360dp 宽 + 60 张深这种极端组合下会退到 8px 左右，仍是可读的，
     * 而实际蜘蛛一列很难到 60 张（10 列共 104 张）。
     */
    private fun drawCornerBadge(canvas: Canvas, card: Int, x: Float, y: Float, band: Float) {
        val rankTs = min(cardW * 0.42f, band * 0.78f)
        val suitTs = min(cardW * 0.30f, band * 0.55f)
        val padX = cardW * 0.10f
        val gap = cardW * 0.04f

        // 同一行的基线：用两者里较高的字定基线，保证都落在 band 中间
        val rowH = max(rankTs * 0.72f, suitTs * 0.70f)
        val baseline = y + band / 2f + rowH / 2f - suitTs * 0.04f

        text.textAlign = Paint.Align.LEFT
        text.textSize = rankTs
        val rankText = SpiderDeck.name(card)
        canvas.drawText(rankText, x + padX, baseline, text)
        // 花色紧跟在点数后面，用**实测宽度**而不是按单字符估算：
        // "10" 是两个字符，按 `rankTs * 0.62f` 算会被花色压到“0”上。
        val rankW = text.measureText(rankText)
        text.textSize = suitTs
        canvas.drawText(suits[SpiderDeck.suitOf(card)], x + padX + rankW + gap, baseline, text)
        text.textAlign = Paint.Align.CENTER
    }

    /** 牌背：底色 + 内框 + 斜纹，和另外两个纸牌一致的手感，但纹样更密。 */
    private fun drawBack(canvas: Canvas, x: Float, y: Float) {
        rect.set(x, y, x + cardW, y + cardH)
        val r = cardW * 0.10f
        fill.color = BACK
        canvas.drawRoundRect(rect, r, r, fill)
        stroke.color = BACK_EDGE
        stroke.strokeWidth = max(1f, cardW * 0.02f)
        canvas.drawRoundRect(rect, r, r, stroke)

        // 内框
        val inset = cardW * 0.14f
        stroke.color = BACK_INNER
        stroke.strokeWidth = max(1f, cardW * 0.016f)
        canvas.drawRoundRect(
            RectF(x + inset, y + inset, x + cardW - inset, y + cardH - inset),
            r * 0.55f, r * 0.55f, stroke
        )

        // 斜纹：只画露出来的顶部条带里那几道就够（深处被遮住也看不见）
        stroke.color = BACK_PATTERN
        stroke.strokeWidth = max(1f, cardW * 0.012f)
        val stepLine = cardW * 0.16f
        var d = inset + stepLine
        path.reset()
        while (d < cardW - inset) {
            path.moveTo(x + d, y + inset)
            path.lineTo(x + inset, y + d)
            d += stepLine
        }
        canvas.save()
        canvas.clipRect(
            x + inset, y + inset, x + cardW - inset, y + min(cardH * 0.34f, cardH)
        )
        canvas.drawPath(path, stroke)
        canvas.restore()
    }

    /** 空列虚位框。 */
    private fun drawEmptySlot(canvas: Canvas, col: Int) {
        val x = colX(col)
        rect.set(x, topY, x + cardW, topY + cardH)
        stroke.color = SLOT_EDGE
        stroke.strokeWidth = max(1.5f, cardW * 0.025f)
        canvas.drawRoundRect(rect, cardW * 0.10f, cardW * 0.10f, stroke)
    }

    /**
     * 发牌堆。
     *
     * 蜘蛛的 10 列已经把宽度占满，没有第 11 个位子放牌堆 —— 原来只能在标题栏
     * 写「剩 N 次发牌」，玩家点哪儿发牌全靠猜。这里在最右列下方叠两小张牌背，
     * 表示「这里还有牌」，点它就发。
     */
    private fun drawStock(canvas: Canvas, g: Spider) {
        val left = g.dealsLeft()
        if (left <= 0) {
            stockRect.setEmpty()
            return
        }
        val x = colX(Spider.COLS - 1)
        val bh = cardH * 0.44f
        val bw = bh / 1.42f
        val y = height - gapX - bh
        // 命中区做成「一小叠牌背」的外接矩形，略放大一点，矮屏也好点
        stockRect.set(x - gapX * 0.5f, y - bh * 0.28f, x + bw + cardW * 0.30f, height.toFloat())
        // 两张错位牌背，做出「一叠」的观感
        val off = bw * 0.10f
        for (i in 1 downTo 0) {
            val yy = y - off * i - gapX * i
            rect.set(x + off * i, yy, x + off * i + bw, yy + bh)
            fill.color = BACK
            canvas.drawRoundRect(rect, bw * 0.12f, bw * 0.12f, fill)
            stroke.color = BACK_EDGE
            stroke.strokeWidth = max(1f, cardW * 0.02f)
            canvas.drawRoundRect(rect, bw * 0.12f, bw * 0.12f, stroke)
        }
        text.textAlign = Paint.Align.CENTER
        text.color = STOCK_TEXT
        text.textSize = bh * 0.52f
        canvas.drawText("×$left", x + bw + cardW * 0.16f, y + bh * 0.78f, text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        if (cardW <= 0f) return true

        // 先判发牌堆：它在最右列的下方，和列区重叠，必须优先吃掉
        if (!stockRect.isEmpty && stockRect.contains(event.x, event.y)) {
            onStockTap?.invoke()
            return true
        }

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
        // 边线对牌面 4.00:1、对桌面更亮 —— 原来 #9A968C 只有 2.68:1，牌压深了就是一片糊
        val FACE_EDGE: Int get() = Palette.i(0xFF7C786E.toInt())
        val BLACK: Int get() = Palette.i(0xFF23212A.toInt())
        val RED: Int get() = Palette.i(0xFFC62828.toInt())

        val BACK: Int get() = Palette.i(0xFF2F5C8A.toInt())
        val BACK_EDGE: Int get() = Palette.i(0xFF1B3A5C.toInt())
        val BACK_INNER: Int get() = Palette.i(0xB3FFFFFF.toInt())
        val BACK_PATTERN: Int get() = Palette.i(0x3DFFFFFF.toInt())

        /**
         * 空列虚位框：白 35% 压桌绿，约 2.2:1 —— 只要“看得出有个位子”，不当图形用。
         *
         * 必须跟着主题走：另外两个纸牌都写了 `if (Palette.dark)` 分支，
         * 只给白色的话浅色主题下空列框就彻底看不见了。
         */
        val SLOT_EDGE: Int get() = if (Palette.dark) 0x59FFFFFF else 0x44000000

        val STOCK_TEXT: Int get() = Palette.i(0xFFEDE9DE.toInt())
    }
}
