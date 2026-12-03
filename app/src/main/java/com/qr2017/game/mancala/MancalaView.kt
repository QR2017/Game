package com.qr2017.game.mancala

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 播棋棋盘。
 *
 * ```
 *        13                6
 *   ┌──┐ 12 11 10  9  8  7 ┌──┐
 *   │  │                    │  │
 *   │  │  0  1  2  3  4  5  │  │
 *   └──┘                    └──┘
 * ```
 *
 * 左端胶囊是 **13 号**（P2 大坑），右端是 **6 号**（P1 大坑）。
 * 顶排从右往左编号，所以 `12 - i` 正好是上下正对的两个坑 ——
 * 抢吃时要抓的就是正对的那个。
 */
class MancalaView(ctx: Context) : View(ctx) {

    var game: Mancala? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    private var pitR = 0f
    private var cellW = 0f
    private var pitLeft = 0f
    private var topCY = 0f
    private var botCY = 0f
    private var storeTop = 0f
    private var storeBot = 0f
    private var storeLW = 0f
    private var storeLX = 0f
    private var storeRX = 0f

    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutBoard() {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = w * 0.03f
        storeLW = w * 0.145f
        pitLeft = pad + storeLW + pad * 1.3f
        val pitRight = w - pad - storeLW - pad * 1.3f
        cellW = (pitRight - pitLeft) / 6f

        val rowH = (h - 2 * pad) / 2f
        topCY = pad + rowH * 0.5f
        botCY = pad + rowH * 1.5f
        // 半径受两个方向同时限制：横向要装下 6 个坑，纵向要装下两排
        pitR = min(cellW * 0.44f, rowH * 0.40f)

        storeTop = pad
        storeBot = h - pad
        storeLX = pad
        storeRX = w - pad - storeLW
    }

    /** 坑的横坐标。0..5 从左到右，7..12 从右到左。 */
    fun pitX(i: Int): Float {
        val col = when {
            i in 0..5 -> i
            i in 7..12 -> 12 - i
            else -> return -1f
        }
        return pitLeft + (col + 0.5f) * cellW
    }

    fun pitY(i: Int): Float = if (i in 0..5) botCY else topCY

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutBoard()

        fill.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 两个大坑：左 13（P2）、右 6（P1）
        drawStore(canvas, storeLX, g.b[Mancala.STORE2], Mancala.P2)
        drawStore(canvas, storeRX, g.b[Mancala.STORE1], Mancala.P1)

        // 12 个小坑
        val legal = if (g.isOver) emptySet<Int>() else g.legal().toSet()
        for (i in 0 until Mancala.CELLS) {
            if (i == Mancala.STORE1 || i == Mancala.STORE2) continue
            val cx = pitX(i)
            val cy = pitY(i)

            // 坑底
            fill.color = PIT_FILL
            canvas.drawCircle(cx, cy, pitR, fill)
            stroke.color = if (i in legal) PIT_LEGAL else PIT_EDGE
            stroke.strokeWidth = if (i in legal) maxOf(2.5f, pitR * 0.09f) else maxOf(1.2f, pitR * 0.045f)
            canvas.drawCircle(cx, cy, pitR, stroke)

            // 最后一手的落点，加一圈虚线感的强调
            if (i == g.lastPit) {
                stroke.color = LAST_RING
                stroke.strokeWidth = maxOf(2f, pitR * 0.07f)
                canvas.drawCircle(cx, cy, pitR * 1.16f, stroke)
            }

            drawSeeds(canvas, cx, cy, g.b[i])
        }
    }

    private fun drawStore(canvas: Canvas, left: Float, count: Int, who: Int) {
        val r = storeLW / 2f
        rect.set(left, storeTop, left + storeLW, storeBot)
        fill.color = STORE_FILL
        canvas.drawRoundRect(rect, r, r, fill)
        stroke.color = STORE_EDGE
        stroke.strokeWidth = maxOf(1.5f, storeLW * 0.05f)
        canvas.drawRoundRect(rect, r, r, stroke)

        // 种子数：大坑可能装 24+ 颗，画成点会糊，直接写数字
        text.color = TEXT
        text.textSize = storeLW * 0.52f
        val cy = (storeTop + storeBot) / 2f
        canvas.drawText(count.toString(), left + storeLW / 2f, cy + text.textSize * 0.36f, text)

        // 上方标一下这是谁的坑
        text.color = LABEL
        text.textSize = storeLW * 0.28f
        canvas.drawText(
            if (who == Mancala.P1) "我" else "对手",
            left + storeLW / 2f,
            storeTop + storeLW * 0.5f,
            text
        )
    }

    /**
     * 坑里的种子。
     *
     * 少的时候画成一颗颗圆点（一眼就能数出来，这是播棋的乐趣之一），
     * 多了就写数字 —— 十几颗点挤在一起既看不清也数不清。
     */
    private fun drawSeeds(canvas: Canvas, cx: Float, cy: Float, n: Int) {
        if (n <= 0) return
        if (n > 19) {
            text.color = TEXT
            text.textSize = pitR * 0.95f
            canvas.drawText(n.toString(), cx, cy + text.textSize * 0.36f, text)
            return
        }
        dot.color = SEED
        val rd = pitR * 0.115f
        val d1 = pitR * 0.36f
        val d2 = pitR * 0.68f
        var left = n
        // 中心
        canvas.drawCircle(cx, cy, rd, dot)
        left--
        // 第一圈 6 颗
        val ring1 = min(left, 6)
        for (k in 0 until ring1) {
            val a = -Math.PI / 2 + k * 2 * Math.PI / 6
            canvas.drawCircle(cx + (d1 * cos(a)).toFloat(), cy + (d1 * sin(a)).toFloat(), rd, dot)
        }
        left -= ring1
        // 第二圈 12 颗
        val ring2 = min(left, 12)
        for (k in 0 until ring2) {
            val a = -Math.PI / 2 + k * 2 * Math.PI / 12
            canvas.drawCircle(cx + (d2 * cos(a)).toFloat(), cy + (d2 * sin(a)).toFloat(), rd, dot)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (game == null || pitR <= 0f) return true
        for (i in 0 until Mancala.CELLS) {
            if (i == Mancala.STORE1 || i == Mancala.STORE2) continue
            val dx = event.x - pitX(i)
            val dy = event.y - pitY(i)
            // 判定放宽到 1.15 倍半径：手指比圆点粗
            if (dx * dx + dy * dy <= pitR * pitR * 1.32f) {
                onTap?.invoke(i)
                return true
            }
        }
        return true
    }

    private companion object {
        val BOARD: Int get() = if (Palette.dark) 0xFF241C15.toInt() else 0xFFE8D8BE.toInt()
        val PIT_FILL: Int get() = if (Palette.dark) 0xFF3A2E22.toInt() else 0xFFD8C4A4.toInt()
        val PIT_EDGE: Int get() = if (Palette.dark) 0xFF8A7050.toInt() else 0xFF7A6448.toInt()
        val PIT_LEGAL: Int get() = if (Palette.dark) 0xFFEDC22E.toInt() else 0xFF8B5A00.toInt()
        val LAST_RING: Int get() = if (Palette.dark) 0xCC9BE07A.toInt() else 0xCC2E7D32.toInt()
        val STORE_FILL: Int get() = if (Palette.dark) 0xFF2E2418.toInt() else 0xFFDCCBA8.toInt()
        val STORE_EDGE: Int get() = if (Palette.dark) 0xFF8A7050.toInt() else 0xFF7A6448.toInt()
        val SEED: Int get() = if (Palette.dark) 0xFFEDC22E.toInt() else 0xFF8B5A00.toInt()
        val TEXT: Int get() = if (Palette.dark) 0xFFF2F1F5.toInt() else 0xFF2A2018.toInt()
        val LABEL: Int get() = if (Palette.dark) 0x99FFFFFF.toInt() else 0x99000000.toInt()
    }
}
