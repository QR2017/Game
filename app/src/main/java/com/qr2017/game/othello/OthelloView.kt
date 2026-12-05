package com.qr2017.game.othello

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 黑白棋棋盘。8×8 方格，棋子在格子中间。
 *
 * 会画出**当前方的所有合法落点**（小圆点）—— 黑白棋的合法性
 * 不像五子棋那样"空着就能下"，不给提示的话新手会一直点不动，
 * 以为是卡了。
 */
class OthelloView(context: Context) : View(context) {

    var game: Othello? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点了某个格子（不保证合法，由 Activity 判）。 */
    var onTap: ((Int, Int) -> Unit)? = null

    var interactive = true

    /** 显示合法点提示。可以关掉（高手模式），默认开。 */
    var showHints = true

    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
    }
    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    var lastR = -1
        private set
    var lastC = -1
        private set

    fun markLast(r: Int, c: Int) {
        lastR = r
        lastC = c
        invalidate()
    }

    fun clearLast() {
        lastR = -1
        lastC = -1
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        // 高度没给定时按宽度推，避免出现 0 高度
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        // 不强行改成正方形：父容器给的区域可能又高又窄，
        // 硬改会让棋盘贴在顶上。方块在 onDraw 里自己居中。
        setMeasuredDimension(w, h)
    }

    private fun layoutGrid() {
        val n = game?.size ?: 8
        cell = min(width.toFloat(), height.toFloat()) / n
        originX = (width - cell * n) / 2f
        originY = (height - cell * n) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        val n = g.size

        cellPaint.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), cellPaint)

        edgePaint.color = GRID
        for (i in 0..n) {
            val x = originX + i * cell
            val y = originY + i * cell
            canvas.drawLine(x, originY, x, originY + cell * n, edgePaint)
            canvas.drawLine(originX, y, originX + cell * n, y, edgePaint)
        }

        val r = cell * 0.38f

        // 合法点提示先画，棋子盖在上面对也没关系（合法点必然是空的）
        if (showHints && !g.isOver) {
            hintPaint.color = HINT
            for (i in g.legalMoves(g.turn)) {
                val cc = i % n
                val rr = i / n
                canvas.drawCircle(
                    originX + cc * cell + cell / 2f,
                    originY + rr * cell + cell / 2f,
                    cell * 0.11f, hintPaint
                )
            }
        }

        for (rr in 0 until n) {
            for (cc in 0 until n) {
                val v = g.at(rr, cc)
                if (v == Othello.EMPTY) continue
                val cx = originX + cc * cell + cell / 2f
                val cy = originY + rr * cell + cell / 2f
                val black = v == Othello.BLACK
                discPaint.color = if (black) DISC_BLACK else DISC_WHITE
                canvas.drawCircle(cx, cy, r, discPaint)
                // 黑子在深绿棋盘上也需要描边，否则边缘糊成一圈黑影；
                // 白子用深边、黑子用浅边，两个方向都立得起来
                edgePaint.color = if (black) EDGE_ON_BLACK else EDGE_ON_WHITE
                canvas.drawCircle(cx, cy, r, edgePaint)
            }
        }

        // 最后一手：中间一个红点
        if (lastR in 0 until n && lastC in 0 until n) {
            hintPaint.color = LAST
            canvas.drawCircle(
                originX + lastC * cell + cell / 2f,
                originY + lastR * cell + cell / 2f,
                cell * 0.09f, hintPaint
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until g.size || c !in 0 until g.size) return true
        onTap?.invoke(r, c)
        return true
    }

    private companion object {
        val BOARD: Int get() = Palette.i(0xFF2E7D5B.toInt())
        // 网格线。原 0x99202830 叠在绿盘 #2E7D5B 上只有 1.96:1 —— 棋盘看上去没格子，
        // 黑白棋靠格子数算步，没格子等于没法落子。改成亮白半透明，叠出 3.33:1。
        // 注意：棋盘绿 #2E7D5B 不在 LIGHT 映射表里，浅色模式下**依然是绿盘**，
        // 所以浅色模式也得用白线（不能用半透明黑，那样在绿盘上只有 2.34:1）。
        val GRID: Int get() = 0xB3FFFFFF.toInt()
        // 实体黑：浅色模式下也得是黑子（0.2.22 误登记成棋盘底，黑子变页面底色）。
        val DISC_BLACK: Int get() = Palette.solid(0xFF101015.toInt())
        val DISC_WHITE: Int get() = Palette.white   // 实体白：浅色模式下也得是白子
        val EDGE_ON_BLACK = 0x55FFFFFF
        val EDGE_ON_WHITE = 0x77000000
        val HINT = 0x55000000
        val LAST: Int get() = Palette.i(0xFFE23B3B.toInt())
    }
}
