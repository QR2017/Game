package com.qr2017.game.nonogram

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.min

/**
 * 数织棋盘。
 *
 * 布局是「上方列线索 + 左侧行线索 + 中间盘面」：
 *
 * ```
 *    ┌───────┬────────────┐
 *    │       │ 1  2  1 ...│  ← 列线索（竖排）
 *    ├───────┼────────────┤
 *    │ 3 1 1 │ □ □ ■ □    │  ← 行线索（右对齐）
 *    │ 2     │ ■ ■ □ □    │
 *    └───────┴────────────┘
 * ```
 *
 * 线索区宽度按「最长的那一条线索」算，而不是写死 ——
 * 15×15 有一行 5 个数字，写死宽度会把它挤出屏幕。
 *
 * 交互：**点一下**循环切（空 → 涂黑 → 打叉），**横拖**按起点那格的状态刷一片。
 * 数织最常见动作就是"给一整行打叉"，一格一格点会疯。
 */
class NonogramView(context: Context) : View(context) {

    var game: Nonogram? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 有格子变了。 */
    var onChanged: (() -> Unit)? = null

    /** 涂满了。 */
    var onSolved: (() -> Unit)? = null


    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    /** 拖动时统一的笔刷状态：-1 表示这次拖动是"逐格切换"而不是"刷同一个值"。 */
    private var dragState = -1
    private var dragging = false
    private var lastR = -1
    private var lastC = -1

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        setMeasuredDimension(w, h)
    }

    /**
     * 算格子大小与原点。
     *
     * 关键是**先扣掉线索区再分格**：先按宽度分格、再硬塞线索，
     * 会在大盘面上把线索挤出画布（15×15 尤其明显）。
     */
    private fun layoutGrid() {
        val g = game ?: return
        val n = maxOf(g.width, g.height)
        val rowClueGap = clueStripWidth(rowClues = true)
        val colClueGap = clueStripWidth(rowClues = false)

        val availW = width - rowClueGap
        val availH = height - colClueGap
        // 格子取正方形，用两向里更紧的那个
        cell = min(availW / n, availH / n)

        val boardW = cell * g.width
        val boardH = cell * g.height
        // 盘面在剩余区域里居中，线索区紧贴盘面
        originX = rowClueGap + (availW - boardW) / 2f
        originY = colClueGap + (availH - boardH) / 2f
    }

    /** 线索区占多少像素。按最长线索条数算，行线索多了要更宽。 */
    private fun clueStripWidth(rowClues: Boolean): Float {
        val g = game ?: return 0f
        var most = 1
        if (rowClues) {
            for (line in g.puzzle.rows) most = maxOf(most, line.size)
        } else {
            for (line in g.puzzle.cols) most = maxOf(most, line.size)
        }
        val boardSize = min(width.toFloat(), height.toFloat())
        // 线索字号约为格子的 0.42，横向占位比纵向略宽
        val unit = boardSize / (maxOf(g.width, g.height) + most + 1.2f)
        return unit * most * if (rowClues) 0.62f else 0.62f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        if (cell <= 0f) return

        drawClues(canvas, g)
        drawBoard(canvas, g)
    }

    private fun drawClues(canvas: Canvas, g: Nonogram) {
        val clueSize = cell * 0.42f
        textPaint.textSize = clueSize

        // 列线索：贴着盘面上方，从下往上排（最靠近盘面的那条在最下面）
        for (c in 0 until g.width) {
            val line = g.puzzle.cols[c]
            val cx = originX + (c + 0.5f) * cell
            for ((k, v) in line.withIndex()) {
                val dy = originY - (line.size - k - 0.5f) * clueSize * 1.02f
                textPaint.color = if (g.colClueDone(c, k)) Palette.textGhost else Palette.textDim
                canvas.drawText(v.toString(), cx, dy, textPaint)
            }
        }

        // 行线索：贴盘面左侧，右对齐排（最靠近盘面的那条在最右）
        for (r in 0 until g.height) {
            val line = g.puzzle.rows[r]
            val cy = originY + (r + 0.5f) * cell + clueSize * 0.36f
            for ((k, v) in line.withIndex()) {
                val dx = originX - (line.size - k - 0.5f) * clueSize * 1.15f
                textPaint.color = if (g.rowClueDone(r, k)) Palette.textGhost else Palette.textDim
                textPaint.textAlign = Paint.Align.CENTER
                canvas.drawText(v.toString(), dx, cy, textPaint)
            }
        }
        textPaint.textAlign = Paint.Align.CENTER
    }

    private fun drawBoard(canvas: Canvas, g: Nonogram) {
        // 底
        cellPaint.color = Palette.bg
        canvas.drawRect(originX, originY, originX + cell * g.width, originY + cell * g.height, cellPaint)

        for (r in 0 until g.height) {
            for (c in 0 until g.width) {
                val left = originX + c * cell
                val top = originY + r * cell
                rect.set(left, top, left + cell, top + cell)
                when (g.at(r, c)) {
                    Nonogram.FILLED -> {
                        cellPaint.color = Palette.accent
                        canvas.drawRect(rect, cellPaint)
                    }
                    Nonogram.MARKED -> {
                        // 打叉：用 × 而不是涂色，视觉上"我知道这里空"，
                        // 跟"还不知道"能一眼分开
                        markPaint.color = Palette.textDim
                        markPaint.strokeWidth = maxOf(cell * 0.09f, 1.5f)
                        val pad = cell * 0.3f
                        canvas.drawLine(left + pad, top + pad, left + cell - pad, top + cell - pad, markPaint)
                        canvas.drawLine(left + cell - pad, top + pad, left + pad, top + cell - pad, markPaint)
                    }
                }
            }
        }

        // 网格线：每 5 格加粗（数织的通用习惯，方便数格子）
        for (c in 0..g.width) {
            val x = originX + c * cell
            val thick = c % 5 == 0 || c == g.width
            gridPaint.color = if (thick) Palette.gridStrong else Palette.grid
            gridPaint.strokeWidth = if (thick) maxOf(cell * 0.05f, 1.8f) else 1f
            canvas.drawLine(x, originY, x, originY + cell * g.height, gridPaint)
        }
        for (r in 0..g.height) {
            val y = originY + r * cell
            val thick = r % 5 == 0 || r == g.height
            gridPaint.color = if (thick) Palette.gridStrong else Palette.grid
            gridPaint.strokeWidth = if (thick) maxOf(cell * 0.05f, 1.8f) else 1f
            canvas.drawLine(originX, y, originX + cell * g.width, y, gridPaint)
        }

        // 涂多了的行/列标红边框 —— 数织最怕"错在哪不知道"
        gridPaint.strokeWidth = maxOf(cell * 0.14f, 3f)
        gridPaint.color = Palette.danger
        for (r in 0 until g.height) {
            if (g.rowOverfull(r)) {
                canvas.drawRect(
                    originX, originY + r * cell, originX + cell * g.width, originY + (r + 1) * cell,
                    gridPaint
                )
            }
        }
        for (c in 0 until g.width) {
            if (g.colOverfull(c)) {
                canvas.drawRect(
                    originX + c * cell, originY, originX + (c + 1) * cell, originY + cell * g.height,
                    gridPaint
                )
            }
        }
    }

    /** 屏幕坐标 -> 格子；不在盘面内返回 -1。 */
    private fun cellAt(x: Float, y: Float): Int {
        val g = game ?: return -1
        if (cell <= 0f) return -1
        val c = ((x - originX) / cell).toInt()
        val r = ((y - originY) / cell).toInt()
        if (r !in 0 until g.height || c !in 0 until g.width) return -1
        return r * g.width + c
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val i = cellAt(event.x, event.y)
                if (i < 0) {
                    dragging = false
                    return true
                }
                dragging = true
                val r = i / g.width
                val c = i % g.width
                lastR = r
                lastC = c
                // 点一下：循环切换，并记住这次要刷成什么，后面拖动就刷同一个值
                g.cycle(r, c)
                dragState = g.at(r, c)
                afterChange(g)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                val i = cellAt(event.x, event.y)
                if (i < 0) return true
                val r = i / g.width
                val c = i % g.width
                if (r == lastR && c == lastC) return true
                // 沿着手指经过的格子刷 —— 只刷经过的，不做整段插值：
                // 快速拖动会跳格，插值反而会刷到手指没碰过的地方
                if (dragState >= 0) {
                    g.set(r, c, dragState)
                } else {
                    g.cycle(r, c)
                }
                lastR = r
                lastC = c
                afterChange(g)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                dragState = -1
                lastR = -1
                lastC = -1
                return true
            }
        }
        return true
    }

    private fun afterChange(g: Nonogram) {
        invalidate()
        onChanged?.invoke()
        if (g.isSolved()) onSolved?.invoke()
    }
}
