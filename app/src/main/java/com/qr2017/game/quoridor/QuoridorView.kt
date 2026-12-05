package com.qr2017.game.quoridor

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * 步步围棋盘。
 *
 * 9×9 格 + 8×8 墙槽。触摸分成两区：
 *
 * - **格中心**附近 → 走子；
 * - **格线**附近 → 放墙（按点击位置离横线近还是竖线近决定方向）。
 *
 * 这个划分靠的是「格子大、格线窄」：格的触摸半径取 0.42 格，
 * 剩下约 0.16 格的环带留给墙。比做模式切换按钮省一次点击。
 */
class QuoridorView(context: Context) : View(context) {

    var game: Quoridor? = null
        set(v) { field = v; invalidate() }

    /** 走子回调。 */
    var onMove: ((Int) -> Unit)? = null

    /** 放墙回调。 */
    var onWall: ((Boolean, Int, Int) -> Unit)? = null

    /** 是否允许玩家操作（AI 回合 / 已结束时关掉）。 */
    var interactive = true

    /**
     * 放墙模式。
     *
     * **不做「按区域自动区分走子/放墙」**：墙一面就是一手，双方各只有 10 面，
     * 误触一次就少一面、还可能把自己的路堵掉。所以分开成两个显式模式，
     * 由界面上的「走子 / 放墙」按钮切换。
     */
    var wallMode = false
        set(v) { field = v; invalidate() }

    /**
     * 按「点的位置」自动区分走子与放墙。
     *
     * 单机版用显式模式（[wallMode]，界面有切换按钮）—— 误触一面墙的代价太大。
     * 但联机版房间页是共用布局，不能为单个棋类加按钮，所以那边打开这个开关：
     * 点格子中心走子、点格线放墙。两种动作都要能用，否则这个游戏在联机里没有墙。
     */
    var autoWall = false
        set(v) { field = v; invalidate() }

    /** 当前该谁操作（决定哪颗棋子高亮）。 */
    var activeSeat = 0

    /** 底部玩家是谁（用于倒置绘制）。 */
    var mySeat = 0
        set(v) { field = v; invalidate() }

    /** 翻转：让我方在下。 */
    var flip = false
        set(v) { field = v; invalidate() }

    /** 落点提示（走子目标格）。 */
    private var targets: List<Int> = emptyList()

    /** 墙槽提示（可放置的槽）。只画玩家悬停/选中的那个，不做全量。 */
    private var pendingWall: Triple<Boolean, Int, Int>? = null

    fun setTargets(list: List<Int>) {
        targets = list
        invalidate()
    }

    fun clearTargets() {
        targets = emptyList()
        invalidate()
    }

    private val board = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutBoard() {
        // 棋盘九格 + 四周留白（棋子圆心到边至少半个格）
        cell = min(width.toFloat(), height.toFloat()) / 9.8f
        val span = cell * 9
        ox = (width - span) / 2f
        oy = (height - span) / 2f
    }

    /** 逻辑坐标 → 屏幕坐标。flip 时整体 180°。 */
    private fun sx(c: Int): Float {
        val cc = if (flip) Quoridor.COLS - 1 - c else c
        return ox + cc * cell + cell / 2f
    }

    private fun sy(r: Int): Float {
        val rr = if (flip) Quoridor.ROWS - 1 - r else r
        return oy + rr * cell + cell / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutBoard()

        board.color = FRAME
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), board)

        // 格子底色，隔行略深 + 双方底线着色
        for (r in 0 until Quoridor.ROWS) {
            for (c in 0 until Quoridor.COLS) {
                val x = sx(c) - cell / 2f
                val y = sy(r) - cell / 2f
                rect.set(x, y, x + cell, y + cell)
                board.color = when (r) {
                    0 -> GOAL_P1
                    Quoridor.ROWS - 1 -> GOAL_P0
                    else -> if ((r + c) % 2 == 0) CELL_A else CELL_B
                }
                canvas.drawRect(rect, board)
            }
        }

        // 墙
        for (r in 0..7) {
            for (c in 0..7) {
                if (g.hWall[r * 8 + c]) drawHWall(canvas, r, c)
                if (g.vWall[r * 8 + c]) drawVWall(canvas, r, c)
            }
        }

        // 落点提示
        if (targets.isNotEmpty()) {
            fill.color = TARGET
            for (t in targets) {
                canvas.drawCircle(sx(Quoridor.colOf(t)), sy(Quoridor.rowOf(t)), cell * 0.28f, fill)
            }
        }

        // 棋子
        val rad = cell * 0.34f
        for (seat in 0..1) {
            val i = g.pawn[seat]
            val x = sx(Quoridor.colOf(i))
            val y = sy(Quoridor.rowOf(i))
            fill.color = if (seat == 0) PAWN_0 else PAWN_1
            canvas.drawCircle(x, y, rad, fill)
            line.color = if (seat == activeSeat && !g.isOver) ACTIVE_RING else PAWN_EDGE
            line.strokeWidth = if (seat == activeSeat && !g.isOver) cell * 0.09f else cell * 0.05f
            canvas.drawCircle(x, y, rad, line)
            line.color = 0x66FFFFFF
            line.strokeWidth = cell * 0.03f
            canvas.drawCircle(x, y, rad * 0.55f, line)
        }
    }

    /** 格线坐标（0..9），不是格心。墙必须按格线算，否则翻转时两格宽度会缩成一格。 */
    private fun xEdge(c: Int) = ox + c * cell
    private fun yEdge(r: Int) = oy + r * cell

    private fun drawHWall(canvas: Canvas, r: Int, c: Int) {
        // 横墙：r 与 r+1 行之间，跨 c、c+1 列（宽 2 格）
        val pr = if (flip) 7 - r else r
        val pc = if (flip) 7 - c else c
        val yy = yEdge(pr + 1)
        rect.set(xEdge(pc), yy - cell * 0.09f, xEdge(pc + 2), yy + cell * 0.09f)
        fill.color = WALL
        canvas.drawRoundRect(rect, cell * 0.06f, cell * 0.06f, fill)
    }

    private fun drawVWall(canvas: Canvas, r: Int, c: Int) {
        val pr = if (flip) 7 - r else r
        val pc = if (flip) 7 - c else c
        val xx = xEdge(pc + 1)
        rect.set(xx - cell * 0.09f, yEdge(pr), xx + cell * 0.09f, yEdge(pr + 2))
        fill.color = WALL
        canvas.drawRoundRect(rect, cell * 0.06f, cell * 0.06f, fill)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver) return true

        // 「连续格子坐标」fx/fy：0..9，整数就是格线
        val fx = (event.x - ox) / cell
        val fy = (event.y - oy) / cell

        // 「离格心多远」决定这是走子还是放墙。
        // 格心 0.5 起算，落在 0.34 格内就是走子，其余环带留给墙。
        val cc = Math.round(fx - 0.5f)
        val rr = Math.round(fy - 0.5f)
        val dx = fx - (cc + 0.5f)
        val dy = fy - (rr + 0.5f)
        val nearCenter = dx * dx + dy * dy <= 0.34f * 0.34f

        if (!wallMode && !(autoWall && !nearCenter)) {
            // 走子
            if (rr !in 0 until Quoridor.ROWS || cc !in 0 until Quoridor.COLS) return true
            val c = if (flip) Quoridor.COLS - 1 - cc else cc
            val r = if (flip) Quoridor.ROWS - 1 - rr else rr
            val idx = Quoridor.idxOf(r, c)
            if (targets.contains(idx)) onMove?.invoke(idx)
            return true
        }

        // 放墙：看离最近的竖线近还是横线近。墙槽中心永远是「格线 + 1」，
        // 所以槽号 = round(坐标) - 1。
        val bx = Math.round(fx)
        val by = Math.round(fy)
        if (abs(fx - bx) <= abs(fy - by)) {
            val pc = bx - 1
            val pr = Math.round(fy) - 1
            if (pr in 0..7 && pc in 0..7) {
                onWall?.invoke(false, if (flip) 7 - pr else pr, if (flip) 7 - pc else pc)
            }
        } else {
            val pr = by - 1
            val pc = Math.round(fx) - 1
            if (pr in 0..7 && pc in 0..7) {
                onWall?.invoke(true, if (flip) 7 - pr else pr, if (flip) 7 - pc else pc)
            }
        }
        return true
    }

    private companion object {
        val FRAME: Int get() = Palette.i(0xFF1F1D24.toInt())
        val CELL_A: Int get() = Palette.i(0xFF3A3446.toInt())
        val CELL_B: Int get() = Palette.i(0xFF332E3F.toInt())
        val GOAL_P0: Int get() = Palette.i(0xFF2E4A3E.toInt())
        val GOAL_P1: Int get() = Palette.i(0xFF4A3A2E.toInt())
        val WALL: Int get() = Palette.i(0xFFB98A4B.toInt())
        val PAWN_0 = 0xFF4FC3F7.toInt()
        val PAWN_1 = 0xFFFF8A65.toInt()
        val PAWN_EDGE = 0x55000000
        val ACTIVE_RING = 0xFFFFE082.toInt()
        val TARGET = 0x55FFFFFF
    }
}