package com.qr2017.game.link

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 连连看画布。
 *
 * 棋子用几何符号不用 emoji —— 各家系统字体渲染差异太大，
 * 16 种花色里只要有两种被画成同一个方块，这游戏就没法玩了。
 */
class LinkView(context: Context) : View(context) {

    var game: LinkGame? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 用户点了一格。参数是内部下标。 */
    var onPick: ((Int) -> Unit)? = null

    /**
     * 最近一次连线的路径（一串格子中心点），用来画连接线。
     * 空数组表示不画。界面在判定成功后设置，过一会儿清掉。
     */
    var linkPath: List<Pair<Int, Int>> = emptyList()
        set(v) {
            field = v
            invalidate()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val path = Path()
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED)
            w else MeasureSpec.getSize(heightMeasureSpec)
        val g = game ?: run { setMeasuredDimension(w, w); return }

        // 宽高各算一次取小的（扫雷踩过的坑）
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

    /** 内部下标 → 屏幕上格子中心的坐标。 */
    private fun centerOf(i: Int): Pair<Float, Float> {
        val g = game ?: return 0f to 0f
        val r = i / g.cols
        val c = i % g.cols
        return (originX + c * cell + cell / 2f) to (originY + r * cell + cell / 2f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        val radius = cell * 0.12f
        val inset = cell * 0.07f
        text.textSize = cell * 0.5f

        for (i in 0 until g.rows * g.cols) {
            val s = g.symbolAt(i)
            if (s == 0) continue
            val r = i / g.cols
            val c = i % g.cols
            val left = originX + c * cell + inset
            val top = originY + r * cell + inset
            rect.set(left, top, left + cell - inset * 2, top + cell - inset * 2)

            val selected = i == g.firstPick || i == g.secondPick
            fill.color = if (selected) TILE_SEL else TILE
            canvas.drawRoundRect(rect, radius, radius, fill)
            if (selected) {
                stroke.color = SEL_EDGE
                stroke.strokeWidth = cell * 0.05f
                canvas.drawRoundRect(rect, radius, radius, stroke)
            }

            text.color = symbolColor(s)
            val ch = SYMBOLS[(s - 1) % SYMBOLS.size]
            val cy = rect.centerY() - (text.descent() + text.ascent()) / 2f
            canvas.drawText(ch, rect.centerX(), cy, text)
        }

        // 连线：判定成功时把路径画出来，玩家才知道"哦是这么拐过去的"
        val lp = linkPath
        if (lp.size >= 2) {
            path.reset()
            // 路径里的坐标是格子中心；-1 表示"棋盘外拐点"，此时直接跳过绘制，
            // 用直线连接前后两点（视觉上就是绕出去又绕回来）
            var started = false
            for ((r, c) in lp) {
                if (r < 0 || c < 0) continue
                val x = originX + c * cell + cell / 2f
                val y = originY + r * cell + cell / 2f
                if (!started) {
                    path.moveTo(x, y)
                    started = true
                } else {
                    path.lineTo(x, y)
                }
            }
            stroke.color = LINK
            stroke.strokeWidth = cell * 0.09f
            stroke.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(path, stroke)
            stroke.strokeCap = Paint.Cap.BUTT
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        if (cell <= 0f) return true
        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (c !in 0 until g.cols || r !in 0 until g.rows) return true
        onPick?.invoke(r * g.cols + c)
        return true
    }

    /** 取两个格子的中心点，给界面拼连线路径用。 */
    fun centers(ids: List<Int>): List<Pair<Int, Int>> {
        val g = game ?: return emptyList()
        return ids.map { i -> (i / g.cols) to (i % g.cols) }
    }

    private fun symbolColor(s: Int): Int = PALETTE[(s - 1) % PALETTE.size]

    private companion object {
        // 瓦片原来是 #2C2A33，跟页底 #16151A 只差 1.29:1 —— 整屏看下去就是一片黑，
        // 分不出“哪里有块”。这是连连看最要命的一条：看不见块就无从下手。
        val TILE: Int get() = if (Palette.dark) 0xFF6A657A.toInt() else 0xFF8D8C91.toInt()

        // 选中态得比瓦片更突出。深色下用暗色（下沉）+ 金边，浅色下用暗色 + 金边。
        val TILE_SEL: Int get() = if (Palette.dark) 0xFF4A4459.toInt() else 0xFF3F3A4E.toInt()
        val SEL_EDGE: Int get() = Palette.i(0xFFEDC22E.toInt())
        val LINK: Int get() = Palette.i(0xFF7EC8E3.toInt())

        /**
         * 16 种花色。全部是几何符号，不依赖 emoji 字体。
         * 用不同字符而不是不同颜色区分 —— 色弱玩家也能玩。
         */
        val SYMBOLS = arrayOf(
            "●", "▲", "■", "◆", "★", "✦", "❖", "◐",
            "☀", "☂", "♠", "♣", "♥", "♦", "♪", "⚑"
        )

        /** 每个花色一个颜色，和符号一起双重区分。 */
        val PALETTE = intArrayOf(
            Palette.i(0xFFEF5350.toInt()), Palette.i(0xFF7EC8E3.toInt()), Palette.i(0xFF4CAF50.toInt()),
            Palette.i(0xFFEDC22E.toInt()), Palette.i(0xFFBA68C8.toInt()), Palette.i(0xFFFF8A65.toInt()),
            Palette.i(0xFF4DD0E1.toInt()), Palette.i(0xFFAED581.toInt()), Palette.i(0xFFF06292.toInt()),
            Palette.i(0xFF90A4AE.toInt()), Palette.i(0xFFDCE775.toInt()), Palette.i(0xFF9575CD.toInt()),
            Palette.i(0xFF4DB6AC.toInt()), Palette.i(0xFFFFB74D.toInt()), Palette.i(0xFF7986CB.toInt()),
            Palette.i(0xFFA1887F.toInt())
        )
    }
}
