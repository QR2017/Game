package com.qr2017.game.dots

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 点格棋棋盘。
 *
 * 点阵 + 已画的线 + 已归属的格子（填色）。
 * 点击判定：找出离手指最近的「未画的边」的中点，距离够近就画它。
 *
 * **不能只按方格判断** —— 一条边两侧都可能被点到，
 * 按边中点最近是唯一不歧义的判定方式。
 */
class DotsView(context: Context) : View(context) {

    var game: Dots? = null
        set(v) { field = v; invalidate() }

    /** 画了一条横线。 */
    var onDrawH: ((Int, Int) -> Unit)? = null

    /** 画了一条竖线。 */
    var onDrawV: ((Int, Int) -> Unit)? = null

    var interactive = true

    private val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dotP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgP = Paint(Paint.ANTI_ALIAS_FLAG)

    private var gap = 0f
    private var ox = 0f
    private var oy = 0f

    private fun layout() {
        val g = game ?: return
        // 点阵是 (rows+1) × (cols+1)，四周留边给半径
        val padCells = 0.7f
        gap = min(
            width.toFloat() / (g.cols + padCells * 2),
            height.toFloat() / (g.rows + padCells * 2)
        )
        val spanX = gap * g.cols
        val spanY = gap * g.rows
        ox = (width - spanX) / 2f
        oy = (height - spanY) / 2f
    }

    private fun dx(c: Int) = ox + c * gap
    private fun dy(r: Int) = oy + r * gap

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layout()

        bgP.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgP)

        // 归属格填色
        for (r in 0 until g.rows) for (c in 0 until g.cols) {
            val who = g.box[r * g.cols + c]
            if (who == Dots.NONE) continue
            fillP.color = if (who == Dots.P1) P1_FILL else P2_FILL
            canvas.drawRect(
                dx(c) + gap * 0.10f, dy(r) + gap * 0.10f,
                dx(c + 1) - gap * 0.10f, dy(r + 1) - gap * 0.10f,
                fillP
            )
        }

        // 已画的线
        lineP.strokeWidth = maxOf(gap * 0.07f, 2f)
        for (r in 0..g.rows) for (c in 0 until g.cols) {
            if (!g.hAt(r, c)) continue
            val owner = ownerOfH(g, r, c)
            lineP.color = if (owner == Dots.P1) P1_COLOR else P2_COLOR
            canvas.drawLine(dx(c), dy(r), dx(c + 1), dy(r), lineP)
        }
        for (r in 0 until g.rows) for (c in 0..g.cols) {
            if (!g.vAt(r, c)) continue
            val owner = ownerOfV(g, r, c)
            lineP.color = if (owner == Dots.P1) P1_COLOR else P2_COLOR
            canvas.drawLine(dx(c), dy(r), dx(c), dy(r + 1), lineP)
        }

        // 点
        dotP.color = DOT
        for (r in 0..g.rows) for (c in 0..g.cols) {
            canvas.drawCircle(dx(c), dy(r), gap * 0.075f, dotP)
        }
    }

    /**
     * 这条线是谁画的。
     *
     * 线本身不记归属，用「两侧格子归谁」推断：
     * 有归属格就取第一个归属的；两侧都还没归属时，退回当前行动方的反色
     * （只是配色，不影响规则）。**这是画图用的，不参与判定**。
     */
    private fun ownerOfH(g: Dots, r: Int, c: Int): Int {
        if (r - 1 >= 0) {
            val b = g.box[(r - 1) * g.cols + c]
            if (b != Dots.NONE) return b
        }
        if (r < g.rows) {
            val b = g.box[r * g.cols + c]
            if (b != Dots.NONE) return b
        }
        return Dots.other(g.turn)
    }

    private fun ownerOfV(g: Dots, r: Int, c: Int): Int {
        if (c - 1 >= 0) {
            val b = g.box[r * g.cols + (c - 1)]
            if (b != Dots.NONE) return b
        }
        if (c < g.cols) {
            val b = g.box[r * g.cols + c]
            if (b != Dots.NONE) return b
        }
        return Dots.other(g.turn)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (gap <= 0f || g.isOver) return true

        // 找最近的未画边中点
        var bestIsH = false
        var bestR = -1
        var bestC = -1
        var bestD = Float.MAX_VALUE

        for (r in 0..g.rows) for (c in 0 until g.cols) {
            if (g.hAt(r, c)) continue
            val mx = (dx(c) + dx(c + 1)) / 2f
            val my = dy(r)
            val d = (event.x - mx) * (event.x - mx) + (event.y - my) * (event.y - my)
            if (d < bestD) { bestD = d; bestIsH = true; bestR = r; bestC = c }
        }
        for (r in 0 until g.rows) for (c in 0..g.cols) {
            if (g.vAt(r, c)) continue
            val mx = dx(c)
            val my = (dy(r) + dy(r + 1)) / 2f
            val d = (event.x - mx) * (event.x - mx) + (event.y - my) * (event.y - my)
            if (d < bestD) { bestD = d; bestIsH = false; bestR = r; bestC = c }
        }

        val lim = gap * 0.42f
        if (bestD > lim * lim) return true

        if (bestIsH) onDrawH?.invoke(bestR, bestC) else onDrawV?.invoke(bestR, bestC)
        return true
    }

    private companion object {
        val BOARD: Int get() = Palette.i(0xFFE8C48A.toInt())
        val DOT = 0xCC3A2F1A.toInt()

        val P1_COLOR: Int get() = Palette.i(0xFF2C5FA8.toInt())
        val P2_COLOR: Int get() = Palette.i(0xFFE07A2C.toInt())
        val P1_FILL: Int get() = Palette.i(0x552C5FA8.toInt())
        val P2_FILL: Int get() = Palette.i(0x55E07A2C.toInt())
    }
}
