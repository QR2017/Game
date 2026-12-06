package com.qr2017.game.tictactoe

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 井字棋棋盘。
 *
 * 3×3 只有九个格子，一格比手指大好几倍，所以**不做「按下预览」** ——
 * 四子棋那种幽灵棋子在这里没有意义（误触几乎不可能），反而会让人以为
 * 「按下去就落了」。
 *
 * 画法刻意做成「纸上的井字格」：只有四条线 + 手写感的叉和圈，
 * 不加格子底色 —— 加了底色就不像井字棋，像九宫格拼图。
 */
class TicTacToeView(context: Context) : View(context) {

    var game: TicTacToe? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点中某一格，参数是 `r * 3 + c`。 */
    var onPick: ((Int) -> Unit)? = null

    var interactive = true

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val xiPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    private var lastIndex = -1

    fun markLast(index: Int) {
        lastIndex = index
        invalidate()
    }

    fun clearLast() {
        lastIndex = -1
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutGrid() {
        // 棋盘是正方形，取短边；四周留 8% 让格子不贴边
        val side = min(width, height) * 0.92f
        cell = side / TicTacToe.SIZE
        originX = (width - side) / 2f
        originY = (height - side) / 2f
    }

    private fun cx(c: Int) = originX + c * cell + cell / 2f
    private fun cy(r: Int) = originY + r * cell + cell / 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()

        // 井字四条线
        linePaint.color = if (Palette.dark) 0xFF55525F.toInt() else 0xFFB9B5C6.toInt()
        linePaint.strokeWidth = cell * 0.045f
        linePaint.strokeCap = Paint.Cap.ROUND
        for (k in 1 until TicTacToe.SIZE) {
            val x = originX + k * cell
            val y = originY + k * cell
            canvas.drawLine(x, originY + cell * 0.06f, x, originY + cell * 2.94f, linePaint)
            canvas.drawLine(originX + cell * 0.06f, y, originX + cell * 2.94f, y, linePaint)
        }

        for (r in 0 until TicTacToe.SIZE) {
            for (c in 0 until TicTacToe.SIZE) {
                val v = g.board[r * TicTacToe.SIZE + c]
                if (v == TicTacToe.EMPTY) continue
                if (v == TicTacToe.X) drawX(canvas, cx(c), cy(r)) else drawO(canvas, cx(c), cy(r))
            }
        }

        // 刚被挤掉的那颗子：画一个淡影再打一道斜杠。
        // 不画的话玩家只会觉得「我的子莫名其妙不见了」——
        // 数据对 ≠ 玩家看得见（暗棋那次的同一个教训）。
        val vi = g.vanished
        if (vi in 0 until TicTacToe.CELLS) {
            ghostPaint.color = if (Palette.dark) 0x44FFFFFF else 0x33000000
            ghostPaint.strokeWidth = cell * 0.055f
            ghostPaint.strokeCap = Paint.Cap.ROUND
            val gx = cx(vi % TicTacToe.SIZE)
            val gy = cy(vi / TicTacToe.SIZE)
            val h = cell * 0.22f
            canvas.drawLine(gx - h, gy + h, gx + h, gy - h, ghostPaint)
        }

        // 最后一手：右下角一个小点。井字棋只有九个位置，
        // 不标一下很容易忘了刚下哪儿（尤其是 AI 替你走完以后）。
        val li = lastIndex
        if (li in 0 until TicTacToe.CELLS) {
            dotPaint.color = if (Palette.dark) 0x88FFFFFF.toInt() else 0x88000000.toInt()
            val r0 = li / TicTacToe.SIZE
            val c0 = li % TicTacToe.SIZE
            canvas.drawCircle(
                cx(c0) + cell * 0.26f, cy(r0) + cell * 0.26f, cell * 0.055f, dotPaint
            )
        }

        // 赢的那条线：连一条粗线穿三子，比只改棋子颜色清楚得多
        g.winCells?.let { w ->
            val a = w[0]
            val b = w[2]
            linePaint.color = WIN_LINE
            linePaint.strokeWidth = cell * 0.10f
            canvas.drawLine(cx(a % 3), cy(a / 3), cx(b % 3), cy(b / 3), linePaint)
        }
    }

    private fun drawX(canvas: Canvas, x: Float, y: Float) {
        val h = cell * 0.28f
        xiPaint.color = X_COLOR
        xiPaint.strokeWidth = cell * 0.11f
        xiPaint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(x - h, y - h, x + h, y + h, xiPaint)
        canvas.drawLine(x + h, y - h, x - h, y + h, xiPaint)
    }

    private fun drawO(canvas: Canvas, x: Float, y: Float) {
        oPaint.color = O_COLOR
        oPaint.style = Paint.Style.STROKE
        oPaint.strokeWidth = cell * 0.10f
        canvas.drawCircle(x, y, cell * 0.27f, oPaint)
        oPaint.style = Paint.Style.FILL
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        if (cell <= 0f) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (!interactive || g.isOver) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until TicTacToe.SIZE || c !in 0 until TicTacToe.SIZE) return true
        onPick?.invoke(r * TicTacToe.SIZE + c)
        return true
    }

    private companion object {
        // 叉和圈是「物体」不是「角色区」：浅色模式下也该是红/蓝，
        // 不能跟着主题翻。所以走 solid 语义（直接写死）。
        val X_COLOR: Int get() = if (Palette.dark) 0xFFEF6C6C.toInt() else 0xFFD3453F.toInt()
        val O_COLOR: Int get() = if (Palette.dark) 0xFF6FA8DC.toInt() else 0xFF3C6FA8.toInt()
        val WIN_LINE: Int get() = if (Palette.dark) 0xAAEDC22E.toInt() else 0xAAA8790A.toInt()
    }
}
