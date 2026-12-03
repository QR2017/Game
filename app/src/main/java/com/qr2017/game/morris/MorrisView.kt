package com.qr2017.game.morris

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * 米字棋棋盘。
 *
 * 用 [Morris.COORD] 的 7×7 网格坐标画：先把所有相邻点连成线，
 * 再在每个点画一个小圆，最后把棋子画在点上。
 *
 * **点的命中半径要比视觉半径大** —— 手指按不准 4px 的圆点，
 * 32dp 左右才舒服。所以先用视觉坐标画、再用更大的半径判定点击。
 */
class MorrisView(context: Context) : View(context) {

    var game: Morris? = null
        set(v) { field = v; invalidate() }

    /** 玩家点了某个空点（摆子阶段）。 */
    var onPlace: ((Int) -> Unit)? = null

    /** 玩家选了"从 A 走到 B"。 */
    var onMove: ((Int, Int) -> Unit)? = null

    /** 玩家点了要吃掉的对方子。 */
    var onCapture: ((Int) -> Unit)? = null

    var interactive = true

    /** 已选中的起点（走子阶段），-1 表示没选。 */
    private var sel = -1

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val piece = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    fun clearSelection() { sel = -1; invalidate() }

    private fun layout() {
        // 网格是 7×7（坐标 0..6），四周留半格给边缘棋子的半径
        cell = min(width.toFloat(), height.toFloat()) / 7.4f
        val span = cell * 6
        ox = (width - span) / 2f
        oy = (height - span) / 2f
    }

    private fun px(p: Int) = ox + Morris.COORD[p].first * cell
    private fun py(p: Int) = oy + Morris.COORD[p].second * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layout()

        bg.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

        // 连线：只画三点框的边，不画中点连线以外的多余线
        line.color = GRID
        line.strokeWidth = maxOf(cell * 0.055f, 1.5f)
        line.strokeCap = Paint.Cap.ROUND
        for (p in 0 until 24) {
            for (q in Morris.ADJ[p]) {
                if (q < p) continue  // 每条线画一次
                canvas.drawLine(px(p), py(p), px(q), py(q), line)
            }
        }

        // 点位小圆
        dot.color = DOT
        for (p in 0 until 24) {
            canvas.drawCircle(px(p), py(p), cell * 0.11f, dot)
        }

        // 选中起点高亮
        if (sel in 0 until 24) {
            dot.color = SEL
            canvas.drawCircle(px(sel), py(sel), cell * 0.34f, dot)
        }

        // 待吃子时把可吃目标圈出来 —— 不圈玩家会乱点
        val targets = g.captureTargets().toSet()
        for (p in targets) {
            dot.color = CAPTURE_RING
            canvas.drawCircle(px(p), py(p), cell * 0.40f, dot)
        }

        // 棋子
        val r = cell * 0.30f
        for (p in 0 until 24) {
            val v = g.at[p]
            if (v == Morris.EMPTY) continue
            piece.color = if (v == Morris.P1) P1_COLOR else P2_COLOR
            canvas.drawCircle(px(p), py(p), r, piece)
            // 描边保证深色主题下也看得清
            line.color = if (v == Morris.P1) P1_EDGE else P2_EDGE
            line.strokeWidth = maxOf(cell * 0.045f, 1.4f)
            canvas.drawCircle(px(p), py(p), r, line)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver) return true

        val p = nearest(event.x, event.y)
        if (p < 0) return true

        // 待吃子：点对方子即吃
        if (g.pending != 0) {
            if (g.at[p] == Morris.other(g.pending) && p in g.captureTargets()) {
                onCapture?.invoke(p)
            }
            return true
        }

        // 摆子阶段：点空点即摆
        if (g.placing) {
            if (g.at[p] == Morris.EMPTY) onPlace?.invoke(p)
            return true
        }

        // 走子阶段：先选自己的子，再点空点
        if (g.at[p] != Morris.EMPTY) {
            sel = if (g.at[p] == g.turn) p else -1
            invalidate()
            return true
        }
        if (sel >= 0) {
            val from = sel
            sel = -1
            invalidate()
            onMove?.invoke(from, p)
        }
        return true
    }

    /**
     * 找最近的点。**距离超过 cell*0.45 就当没点到**，
     * 否则棋盘中间的空白区也会误触到某个点。
     */
    private fun nearest(x: Float, y: Float): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        for (p in 0 until 24) {
            val dx = x - px(p)
            val dy = y - py(p)
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = p }
        }
        val lim = cell * 0.45f
        return if (bestD <= lim * lim) best else -1
    }

    /** 外部（AI 走完、重开）用来清选中态。 */
    fun resetSelection() { sel = -1; invalidate() }

    private companion object {
        val BOARD: Int get() = Palette.i(0xFFE8C48A.toInt())
        val GRID = 0x99000000.toInt()
        val DOT = 0xCC3A2F1A.toInt()

        /** 玩家 P1 用深蓝、AI P2 用暖橙 —— 色相对比强，色盲也能分。 */
        val P1_COLOR: Int get() = Palette.i(0xFF2C5FA8.toInt())
        val P2_COLOR: Int get() = Palette.i(0xFFE07A2C.toInt())
        val P1_EDGE = 0x66FFFFFF
        val P2_EDGE = 0x66000000

        val SEL = 0x77FFD54F.toInt()
        val CAPTURE_RING = 0x88E23B3B.toInt()
    }
}
