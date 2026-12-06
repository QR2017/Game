package com.qr2017.game.slither

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 数回棋盘。
 *
 * 点阵 `(h+1) × (w+1)` 个点，格线就是可点的边。
 * 点一条边的**中点**切换状态；判定「点到哪条边」用最近边 + 阈值。
 *
 * 为什么不用「点两个端点」：数回的边很短，端点还同时属于多条边，
 * 点端点必然歧义。点边中点没有这个问题。
 */
class SlitherlinkView(ctx: Context) : View(ctx) {

    var game: Slitherlink? = null
        set(value) {
            field = value
            invalidate()
        }

    /** `onEdge(边下标)` —— 点了一条边。 */
    var onEdge: ((Int) -> Unit)? = null

    /** 长按：`onMark(边下标)` —— 打叉。 */
    var onMark: ((Int) -> Unit)? = null

    var interactive = true

    /**
     * 提示要标的边下标；-1 表示没有提示。
     *
     * 数回的答案**唯一**（出题器每题都验过唯一解），所以可以直接拿答案对照。
     * 但对照出来有两种结果，画法必须不一样：
     * 「这条该画」和「这条你画错了」，玩家看到的第一眼就得能分开。
     */
    var hintEdge: Int = -1
        set(v) {
            if (field == v) return
            field = v
            invalidate()
        }

    /** 提示是「画错了」（true）还是「该画这条」（false）。 */
    var hintWrong: Boolean = false
        set(v) {
            if (field == v) return
            field = v
            invalidate()
        }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    private var downAt = 0L
    private var downEdge = -1

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutGrid() {
        val g = game ?: return
        // 给数字留出边距：9×9 时数字离格线太近会糊在一起
        val padX = width * 0.06f
        val padY = height * 0.06f
        cell = min(
            (width - padX * 2) / g.w,
            (height - padY * 2) / g.h
        )
        val boardW = cell * g.w
        val boardH = cell * g.h
        originX = (width - boardW) / 2f
        originY = (height - boardH) / 2f
    }

    private fun px(c: Int) = originX + c * cell
    private fun py(r: Int) = originY + r * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()

        fill.color = BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 格点
        fill.color = DOT
        val dotR = max(1.5f, cell * 0.035f)
        for (r in 0..g.h) for (c in 0..g.w) {
            canvas.drawCircle(px(c), py(r), dotR, fill)
        }

        // 线索数字
        text.color = CLUE
        text.textSize = cell * 0.52f
        text.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        for (r in 0 until g.h) for (c in 0 until g.w) {
            if (!g.hasClue(r, c)) continue
            val n = g.clueOf(r, c)
            val cx = px(c) + cell / 2f
            val cy = py(r) + cell / 2f - (text.ascent() + text.descent()) / 2f
            // 0 也画（0 是重要的约束），但不加粗很难看见
            text.color = if (g.clueViolated(r, c)) CLUE_BAD else CLUE
            canvas.drawText(n.toString(), cx, cy, text)
        }

        // 边
        val lineW = max(3f, cell * 0.13f)
        for (i in 0 until g.edgeCount) {
            val (a, b) = g.dots(i)
            val x1 = px(a.second)
            val y1 = py(a.first)
            val x2 = px(b.second)
            val y2 = py(b.first)
            when (g.edges[i]) {
                Slitherlink.LINE -> {
                    line.color = LINE
                    line.strokeWidth = lineW
                    line.strokeCap = Paint.Cap.ROUND
                    canvas.drawLine(x1, y1, x2, y2, line)
                }
                Slitherlink.CROSS -> {
                    // 叉画在边中点，短一点，别和线混
                    line.color = CROSS
                    line.strokeWidth = max(2f, cell * 0.07f)
                    val mx = (x1 + x2) / 2f
                    val my = (y1 + y2) / 2f
                    val d = cell * 0.16f
                    canvas.drawLine(mx - d, my - d, mx + d, my + d, line)
                    canvas.drawLine(mx - d, my + d, mx + d, my - d, line)
                }
            }
        }

        // 提示：把那条边整条高亮，并在中点画一个圈
        //
        // 为什么不只改线色：空白边本来就是空的，改色没东西可改。
        // 必须叠一条**半透明粗底 + 实心描边**，任何状态下都醒目。
        if (hintEdge in 0 until g.edgeCount) {
            val (a, b) = g.dots(hintEdge)
            val x1 = px(a.second)
            val y1 = py(a.first)
            val x2 = px(b.second)
            val y2 = py(b.first)

            line.color = if (hintWrong) HINT_BAD_AURA else HINT_AURA
            line.strokeWidth = lineW * 2.6f
            line.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(x1, y1, x2, y2, line)

            line.color = if (hintWrong) HINT_BAD else HINT
            line.strokeWidth = lineW * 0.9f
            line.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(x1, y1, x2, y2, line)

            fill.color = if (hintWrong) HINT_BAD else HINT
            canvas.drawCircle((x1 + x2) / 2f, (y1 + y2) / 2f, max(3f, cell * 0.10f), fill)
        }
    }

    // ---------- 命中 ----------

    /**
     * 屏幕坐标 → 边下标。
     *
     * 判据是「到边所在线段的距离」，而不是到边中点的距离 ——
     * 后者在长边上会误判：手指落在这条边靠端点的位置时，
     * 离它中点可能比离旁边那条边还远。
     */
    private fun edgeAt(x: Float, y: Float): Int {
        val g = game ?: return -1
        if (cell <= 0f) return -1
        var best = -1
        var bestDist = Float.MAX_VALUE
        val tol = cell * 0.38f

        for (i in 0 until g.edgeCount) {
            val (a, b) = g.dots(i)
            val x1 = px(a.second)
            val y1 = py(a.first)
            val x2 = px(b.second)
            val y2 = py(b.first)

            // 点到线段距离
            val dx = x2 - x1
            val dy = y2 - y1
            val len2 = dx * dx + dy * dy
            var t = if (len2 == 0f) 0f else ((x - x1) * dx + (y - y1) * dy) / len2
            t = t.coerceIn(0f, 1f)
            val cx = x1 + t * dx
            val cy = y1 + t * dy
            val d = kotlin.math.hypot((x - cx).toDouble(), (y - cy).toDouble()).toFloat()

            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return if (bestDist <= tol) best else -1
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downEdge = edgeAt(event.x, event.y)
                downAt = System.currentTimeMillis()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val up = edgeAt(event.x, event.y)
                val held = System.currentTimeMillis() - downAt
                val e = if (up >= 0) up else downEdge
                if (e >= 0) {
                    if (held >= 350L) onMark?.invoke(e) else onEdge?.invoke(e)
                }
                downEdge = -1
                return true
            }
        }
        return true
    }

    private companion object {
        val BG: Int get() = Palette.board

        /** 格点。深色底上要够亮才看得见。 */
        val DOT: Int get() = if (Palette.dark) 0x66FFFFFF else 0x55000000

        /** 线索数字。 */
        val CLUE: Int get() = Palette.i(0xFFF2F1F5.toInt())

        /** 违反线索的格，数字变红。 */
        val CLUE_BAD: Int get() = Palette.p("#FF5A50")

        /** 玩家画的线：强调金色，和别处呼应。 */
        val LINE: Int get() = Palette.accent

        /** 叉：暗一点，不抢线的视觉。 */
        // 0x88…… 高位是 1，Kotlin 会当 Long 字面量 —— 必须 .toInt()，
        // 和别处的 0xFFxxxxxx.toInt() 同理。
        val CROSS: Int get() = if (Palette.dark) 0x88B9B4C7.toInt() else 0x88656070.toInt()

        /** 提示：该画这条。青，同 0.2.39 华容道（浅色版已在 Palette.LIGHT 登记）。 */
        val HINT: Int get() = Palette.p("#00C2D1")

        /** 提示的底晕，半透明，让高亮压得住已有的线。 */
        val HINT_AURA: Int get() = if (Palette.dark) 0x5500C2D1 else 0x5500646D

        /** 提示：这条画错了。橙，和「该画」区分开。 */
        val HINT_BAD: Int get() = Palette.p("#FF8C1A")
        val HINT_BAD_AURA: Int get() = if (Palette.dark) 0x55FF8C1A else 0x559C4E00
    }
}
