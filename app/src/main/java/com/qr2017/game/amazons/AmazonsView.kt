package com.qr2017.game.amazons

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 亚马逊棋棋盘。
 *
 * 一回合两段，所以这个 View 有**三个阶段**（见 [Phase]）：
 * 先点自己的亚马逊 → 点亮着的落点 → 点击箭落点。
 * 任何时候点空白处都能取消重选 —— 走错一格不必从头再点一遍。
 *
 * 可选落点画成半透明圆点，**箭的可落点用另一种颜色**：
 * 两者形状一样，不加区分的话第二段很容易点成"再走一步"。
 */
class AmazonsView(context: Context) : View(context) {

    enum class Phase { PICK, MOVE, SHOOT }

    var game: Amazons? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点击回调：`(from, to, arrow)`，未走完的一步传 -1。 */
    var onStep: ((Int, Int, Int) -> Unit)? = null

    var interactive = true

    /** 本地执哪一方。决定「哪些子能点」，规则层不参与。 */
    var mySide = Amazons.A

    var phase = Phase.PICK
        private set

    private var pickedFrom = -1
    private var pickedTo = -1
    private val targets = ArrayList<Int>()

    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stonePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    fun resetPick() {
        phase = Phase.PICK
        pickedFrom = -1
        pickedTo = -1
        targets.clear()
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
        val g = game ?: return
        cell = min(width.toFloat() / g.size, height.toFloat() / g.size)
        originX = (width - cell * g.size) / 2f
        originY = (height - cell * g.size) / 2f
    }

    private fun cx(c: Int) = originX + c * cell + cell / 2f
    private fun cy(r: Int) = originY + r * cell + cell / 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        if (cell <= 0f) return

        // 棋盘底
        cellPaint.color = BOARD
        rect.set(originX, originY, originX + cell * g.size, originY + cell * g.size)
        canvas.drawRoundRect(rect, cell * 0.1f, cell * 0.1f, cellPaint)

        // 棋盘格与棋子
        for (r in 0 until g.size) {
            for (c in 0 until g.size) {
                val x = originX + c * cell
                val y = originY + r * cell
                if ((r + c) % 2 == 1) {
                    cellPaint.color = DARKER
                    canvas.drawRect(x, y, x + cell, y + cell, cellPaint)
                }
                when (g.at(r, c)) {
                    Amazons.A -> {
                        stonePaint.color = SIDE_A
                        canvas.drawCircle(cx(c), cy(r), cell * 0.34f, stonePaint)
                    }
                    Amazons.B -> {
                        stonePaint.color = SIDE_B
                        canvas.drawCircle(cx(c), cy(r), cell * 0.34f, stonePaint)
                    }
                    Amazons.ARROW -> {
                        // 箭画成实心菱形 —— 和棋子（圆）一眼能分开
                        arrowPaint.color = ARROW_COLOR
                        val h = cell * 0.30f
                        val px = cx(c)
                        val py = cy(r)
                        val path = android.graphics.Path()
                        path.moveTo(px, py - h)
                        path.lineTo(px + h, py)
                        path.lineTo(px, py + h)
                        path.lineTo(px - h, py)
                        path.close()
                        canvas.drawPath(path, arrowPaint)
                    }
                }
            }
        }

        // 选中的起点
        if (pickedFrom >= 0) {
            ringPaint.color = PICK_RING
            ringPaint.style = Paint.Style.STROKE
            ringPaint.strokeWidth = cell * 0.08f
            canvas.drawCircle(
                cx(pickedFrom % g.size), cy(pickedFrom / g.size), cell * 0.42f, ringPaint
            )
            ringPaint.style = Paint.Style.FILL
        }

        // 可选落点：走子用白点，射箭用黄点
        dotPaint.color = if (phase == Phase.SHOOT) SHOT_DOT else MOVE_DOT
        for (i in targets) {
            canvas.drawCircle(cx(i % g.size), cy(i / g.size), cell * 0.16f, dotPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        if (cell <= 0f) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (!interactive || g.winner != 0) return true
        if (g.turn != mySide) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until g.size || c !in 0 until g.size) return true
        val idx = r * g.size + c
        val v = g.at(r, c)

        when (phase) {
            Phase.PICK -> {
                if (v == mySide) {
                    pickedFrom = idx
                    pickedTo = -1
                    targets.clear()
                    targets.addAll(g.movesFrom(idx))
                    phase = Phase.MOVE
                    invalidate()
                }
            }

            Phase.MOVE -> {
                if (idx in targets) {
                    pickedTo = idx
                    // 箭从"走完之后"的位置出发：把亚马逊临时搬过去算落点，
                    // 算完立刻还原 —— View 不拥有局面，改坏了规则层就分叉了。
                    g.board[pickedFrom] = Amazons.EMPTY
                    g.board[pickedTo] = mySide
                    targets.clear()
                    targets.addAll(g.shotsFrom(pickedTo))
                    g.board[pickedTo] = Amazons.EMPTY
                    g.board[pickedFrom] = mySide
                    phase = Phase.SHOOT
                    invalidate()
                } else if (v == mySide) {
                    // 改选另一只亚马逊
                    pickedFrom = idx
                    targets.clear()
                    targets.addAll(g.movesFrom(idx))
                    invalidate()
                } else if (v == Amazons.EMPTY) {
                    resetPick()
                }
            }

            Phase.SHOOT -> {
                if (idx in targets) {
                    onStep?.invoke(pickedFrom, pickedTo, idx)
                    // 落子权在 Activity/联机层，这里只清选择态
                    resetPick()
                } else if (v == mySide) {
                    pickedFrom = idx
                    pickedTo = -1
                    targets.clear()
                    targets.addAll(g.movesFrom(idx))
                    phase = Phase.MOVE
                    invalidate()
                } else if (v == Amazons.EMPTY) {
                    resetPick()
                }
            }
        }
        return true
    }

    private companion object {
        val BOARD: Int get() = Palette.i(0xFF232229.toInt())
        val DARKER: Int get() = Palette.i(0xFF2C2A33.toInt())

        // 双方亚马逊是"物体"，浅色下也要能分辨 → 直接给色值。
        val SIDE_A: Int get() = if (Palette.dark) 0xFFEBEBF5.toInt() else 0xFF2B2B33.toInt()
        val SIDE_B: Int get() = if (Palette.dark) 0xFF4A4A58.toInt() else 0xFF8A8AA0.toInt()

        /** 箭是障碍物，必须和棋子形成强对比 —— 用高饱和橙红。 */
        val ARROW_COLOR: Int get() = if (Palette.dark) 0xFFD9822B.toInt() else 0xFFB35F10.toInt()

        val PICK_RING: Int get() = if (Palette.dark) 0xCCEDC22E.toInt() else 0xCCA8790A.toInt()
        val MOVE_DOT: Int get() = if (Palette.dark) 0x88FFFFFF.toInt() else 0x88000000.toInt()
        val SHOT_DOT: Int get() = if (Palette.dark) 0xCCEDC22E.toInt() else 0xCCA8790A.toInt()
    }
}
