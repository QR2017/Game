package com.qr2017.game.pipes

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.min

/**
 * 接水管棋盘。
 *
 * 画法：每格中心到各开口画一条粗线，线帽用圆头 —— 相邻两格的线在边界上
 * 自然接成一条连续的管子，不需要额外算接缝。
 *
 * **两层描边**：先画一道深色「管壳」，再画细一点的「管芯」。
 * 只画单色线的话，管子横穿深色网格会糊成一片（同关灯的教训）。
 */
class PipesView(context: Context) : View(context) {

    var game: Pipes? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int) -> Unit)? = null

    private val shell = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG)
    /** 接头用 FILL 画：用 STROKE 画圆会变成空心环，拼接处会露出底板。 */
    private val shellDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val coreDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    /**
     * 占满给它的空间，**内容自己居中**（见 [layoutBoard] 的 ox/oy）。
     *
     * 不把 measured 尺寸改小：父容器是 `FrameLayout{addView(view)}`，
     * 子 View 比父小又没设 gravity 时会被摆到左上角，盘面会偏一边。
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(
            if (w > 0) w else MeasureSpec.getSize(widthMeasureSpec),
            if (h > 0) h else w
        )
    }

    private fun layoutGrid() {
        val n = game?.size ?: 5
        cell = min(width.toFloat(), height.toFloat()) / n
        ox = (width - cell * n) / 2f
        oy = (height - cell * n) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutGrid()
        val n = g.size

        // 底板
        plate.color = BOARD
        rect.set(ox, oy, ox + cell * n, oy + cell * n)
        canvas.drawRoundRect(rect, cell * 0.20f, cell * 0.20f, plate)

        // 细网格：帮眼睛对齐，但不抢管子的视觉重量
        grid.color = GRID
        grid.strokeWidth = maxOf(1f, cell * 0.012f)
        for (k in 1 until n) {
            val x = ox + k * cell
            canvas.drawLine(x, oy, x, oy + n * cell, grid)
            val y = oy + k * cell
            canvas.drawLine(ox, y, ox + n * cell, y, grid)
        }

        shell.strokeWidth = cell * 0.30f
        core.strokeWidth = cell * 0.18f

        for (i in 0 until n * n) {
            val m = g.mask(i)
            if (m == 0) continue
            val r = g.rowOf(i)
            val c = g.colOf(i)
            val cx = ox + (c + 0.5f) * cell
            val cy = oy + (r + 0.5f) * cell
            val ok = cellConnected(g, i)

            shell.color = SHELL
            core.color = if (ok) PIPE_OK else PIPE_BAD

            for (d in Pipes.DIRS) {
                if (m and d == 0) continue
                val (ex, ey) = edgeOf(cx, cy, d)
                canvas.drawLine(cx, cy, ex, ey, shell)
                canvas.drawLine(cx, cy, ex, ey, core)
            }
            // 中心接头：让拐角处的两根管子连成一块，不留豁口
            shellDot.color = SHELL
            coreDot.color = if (ok) PIPE_OK else PIPE_BAD
            canvas.drawCircle(cx, cy, cell * 0.15f, shellDot)
            canvas.drawCircle(cx, cy, cell * 0.09f, coreDot)
        }
    }

    private fun edgeOf(cx: Float, cy: Float, d: Int): Pair<Float, Float> = when (d) {
        Pipes.N -> cx to cy - cell * 0.5f
        Pipes.S -> cx to cy + cell * 0.5f
        Pipes.W -> cx - cell * 0.5f to cy
        else -> cx + cell * 0.5f to cy
    }

    /** 这一格的每个开口都接上了。和 `Pipes.connectedCells` 同一口径。 */
    private fun cellConnected(g: Pipes, i: Int): Boolean {
        val m = g.mask(i)
        if (m == 0) return false
        for (d in Pipes.DIRS) {
            if (m and d == 0) continue
            val j = g.neighbor(i, d)
            if (j < 0) return false
            if (g.mask(j) and Pipes.opposite(d) == 0) return false
        }
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val g = game ?: return true
        if (cell <= 0f) return true
        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r !in 0 until g.size || c !in 0 until g.size) return true
        onTap?.invoke(g.index(r, c))
        return true
    }

    private companion object {
        val BOARD: Int get() = if (Palette.dark) 0xFF1E1B17.toInt() else 0xFFEDE6DA.toInt()
        val GRID: Int get() = if (Palette.dark) 0x22FFFFFF else 0x22000000
        /** 管壳：比底板更深，管子之间留得出缝。 */
        val SHELL: Int get() = if (Palette.dark) 0xFF0F0D0B.toInt() else 0xFFCFC3B2.toInt()
        /** 接通：暖金，和全库的强调色一致。 */
        val PIPE_OK: Int get() = if (Palette.dark) 0xFFEDC22E.toInt() else 0xFFB07B00.toInt()
        /** 未接通：冷灰蓝，一眼能和「通了」区分。 */
        val PIPE_BAD: Int get() = if (Palette.dark) 0xFF6C7B8C.toInt() else 0xFF8D9AA8.toInt()
    }
}
