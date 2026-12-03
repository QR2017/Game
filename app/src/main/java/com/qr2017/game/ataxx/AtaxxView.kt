package com.qr2017.game.ataxx

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.min

/**
 * 同化棋棋盘。7×7 方格。
 *
 * 交互：先点自己的子选中（画一圈），再点空格落子。
 * 可落点用小圆点标出来 —— 同化棋的「跳两格」不画出来，玩家看不出能跳哪。
 */
class AtaxxView(context: Context) : View(context) {

    var game: Ataxx? = null
        set(v) {
            field = v
            selected = -1
            invalidate()
        }

    var onMove: ((Int, Int) -> Unit)? = null

    /** 当前选中的己方子下标；-1 未选。 */
    var selected = -1
        set(v) {
            field = v
            invalidate()
        }

    /** 玩家执哪一方（决定能不能选子）。 */
    var playerSide = Ataxx.P1

    /** 是否允许点击（AI 思考时为 false）。 */
    var interactive = true

    private val board = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val hint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    fun clearSelection() {
        selected = -1
    }

    /**
     * 占满给它的空间，盘面自己用 [layoutBoard] 居中。
     *
     * 不改成正方形 measured：父容器 `FrameLayout{addView(view)}` 下，
     * 子 View 比父小且未设 gravity 会被摆到左上角，棋盘会贴着屏幕顶。
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(if (w > 0) w else 1, if (h > 0) h else w)
    }

    private fun layoutBoard() {
        cell = min(width.toFloat(), height.toFloat()) / Ataxx.SIZE
        ox = (width - cell * Ataxx.SIZE) / 2f
        oy = (height - cell * Ataxx.SIZE) / 2f
    }

    private fun cx(i: Int) = ox + (i % Ataxx.SIZE + 0.5f) * cell
    private fun cy(i: Int) = oy + (i / Ataxx.SIZE + 0.5f) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutBoard()

        board.color = BOARD
        rect.set(ox, oy, ox + cell * Ataxx.SIZE, oy + cell * Ataxx.SIZE)
        canvas.drawRoundRect(rect, cell * 0.22f, cell * 0.22f, board)

        // 网格线（棋子是圆盘，深底上靠正交网格做定位参考）
        line.color = GRID
        line.strokeWidth = maxOf(1f, cell * 0.02f)
        for (k in 1 until Ataxx.SIZE) {
            val x = ox + k * cell
            canvas.drawLine(x, oy + cell * 0.06f, x, oy + cell * (Ataxx.SIZE - 0.06f), line)
            val y = oy + k * cell
            canvas.drawLine(ox + cell * 0.06f, y, ox + cell * (Ataxx.SIZE - 0.06f), y, line)
        }

        // 选中子的所有可落点
        if (selected >= 0 && selected < Ataxx.CELLS && g.at[selected] == playerSide) {
            val targets = g.movesFor(playerSide).filter { it[0] == selected }
            hint.color = TARGET
            for (t in targets) {
                val idx = t[1]
                canvas.drawCircle(cx(idx), cy(idx), cell * 0.12f, hint)
            }
            // 落点若是「跳两格」，把落点圈一下，区别于走一格
            for (t in targets) {
                val fr = t[0] / Ataxx.SIZE; val fc = t[0] % Ataxx.SIZE
                val tr = t[1] / Ataxx.SIZE; val tc = t[1] % Ataxx.SIZE
                if (maxOf(kotlin.math.abs(tr - fr), kotlin.math.abs(tc - fc)) == 2) {
                    ring.color = TARGET_JUMP
                    ring.strokeWidth = maxOf(1.5f, cell * 0.03f)
                    canvas.drawCircle(cx(t[1]), cy(t[1]), cell * 0.20f, ring)
                }
            }
        }

        val r = cell * 0.40f
        for (i in 0 until Ataxx.CELLS) {
            val v = g.at[i]
            if (v == Ataxx.EMPTY) continue
            disc.color = if (v == Ataxx.P1) P1_COLOR else P2_COLOR
            canvas.drawCircle(cx(i), cy(i), r, disc)
            // 浅色模式或同色底上，靠描边把子勾出来
            ring.color = if (v == Ataxx.P1) P1_EDGE else P2_EDGE
            ring.strokeWidth = maxOf(1.2f, cell * 0.022f)
            canvas.drawCircle(cx(i), cy(i), r, ring)
            // 最近落点：加一圈高亮
            if (i == g.lastTo) {
                ring.color = LAST
                ring.strokeWidth = maxOf(2f, cell * 0.045f)
                canvas.drawCircle(cx(i), cy(i), r * 1.18f, ring)
            }
            // 选中环
            if (i == selected) {
                ring.color = SELECT
                ring.strokeWidth = maxOf(2.5f, cell * 0.055f)
                canvas.drawCircle(cx(i), cy(i), r * 1.30f, ring)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.ended) return true

        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r !in 0 until Ataxx.SIZE || c !in 0 until Ataxx.SIZE) return true
        val idx = r * Ataxx.SIZE + c
        val v = g.at[idx]

        if (v == playerSide) {
            // 点自己的子：选中/取消
            selected = if (selected == idx) -1 else idx
            invalidate()
            return true
        }
        if (v == Ataxx.EMPTY && selected >= 0) {
            // 点空格：发起走子（合法性交给 Activity 里的规则层判定）
            val from = selected
            selected = -1
            onMove?.invoke(from, idx)
            return true
        }
        // 点空空格或对方子：取消选择
        selected = -1
        invalidate()
        return true
    }

    private companion object {
        val BOARD: Int get() = if (Palette.dark) 0xFF1F1D24.toInt() else 0xFFEDE9F2.toInt()
        val GRID: Int get() = if (Palette.dark) 0x22FFFFFF else 0x22000000

        val P1_COLOR: Int get() = if (Palette.dark) 0xFFE05A4E.toInt() else 0xFFD1453A.toInt()
        val P2_COLOR: Int get() = if (Palette.dark) 0xFF3E7BD6.toInt() else 0xFF2F6BC0.toInt()
        val P1_EDGE: Int get() = 0x66FFFFFF
        val P2_EDGE: Int get() = 0x66000000

        val SELECT: Int get() = if (Palette.dark) 0xFFFFD54F.toInt() else 0xFFB07B00.toInt()
        val LAST: Int get() = 0xCC9BE07A.toInt()
        val TARGET: Int get() = if (Palette.dark) 0x999BE07A.toInt() else 0x993E7D2A.toInt()
        val TARGET_JUMP: Int get() = if (Palette.dark) 0x66FFD54F.toInt() else 0x66B07B00.toInt()
    }
}
