package com.qr2017.game.maze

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
 * 迷宫画布。
 *
 * 两种操作：
 * - **点相邻格**：走过去（贴着玩家那格才认）
 * - **拖动**：沿着拖的方向连走（迷宫要一段一段点很烦，这是最常用的方式）
 *
 * 拖动的实现是「跟手」而不是「滑动一次走一格」：
 * 手指移过多少格就走多少格，撞墙就停。这样长直道一次能走完。
 */
class MazeView(context: Context) : View(context) {

    var game: Maze? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 走了一步。 */
    var onMoved: (() -> Unit)? = null
    var onReached: (() -> Unit)? = null

    private val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val goalPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val playerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    /** 拖动时记住上一次所在的格子，用来算走了几格。 */
    private var dragR = -1
    private var dragC = -1
    private var dragging = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        val side = min(w, h)
        setMeasuredDimension(side, side)
    }

    private fun layoutGrid() {
        val n = game?.size ?: 12
        cell = min(width.toFloat(), height.toFloat()) / n
        originX = (width - cell * n) / 2f
        originY = (height - cell * n) / 2f
    }

    /** 屏幕坐标 -> 格子。越界返回 -1。 */
    private fun cellAt(x: Float, y: Float): Int {
        val g = game ?: return -1
        val c = ((x - originX) / cell).toInt()
        val r = ((y - originY) / cell).toInt()
        if (r !in 0 until g.size || c !in 0 until g.size) return -1
        return r * g.size + c
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        val n = g.size

        bgPaint.color = BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // 足迹：走过的格子提亮一点，玩家才知道自己绕了多少圈
        trailPaint.color = TRAIL
        for (i in 0 until n * n) {
            if (!g.visited[i]) continue
            val r = i / n
            val c = i % n
            rect.set(
                originX + c * cell + cell * 0.18f,
                originY + r * cell + cell * 0.18f,
                originX + (c + 1) * cell - cell * 0.18f,
                originY + (r + 1) * cell - cell * 0.18f
            )
            canvas.drawRoundRect(rect, cell * 0.12f, cell * 0.12f, trailPaint)
        }

        // 终点
        goalPaint.color = GOAL
        canvas.drawCircle(
            originX + (g.endC + 0.5f) * cell,
            originY + (g.endR + 0.5f) * cell,
            cell * 0.26f, goalPaint
        )

        // 墙
        wallPaint.color = WALL
        wallPaint.strokeWidth = maxOf(cell * 0.13f, 2f)
        for (r in 0 until n) {
            for (c in 0 until n) {
                val i = r * n + c
                val x0 = originX + c * cell
                val y0 = originY + r * cell
                val x1 = x0 + cell
                val y1 = y0 + cell
                if (g.at(i, Maze.N)) canvas.drawLine(x0, y0, x1, y0, wallPaint)
                if (g.at(i, Maze.W)) canvas.drawLine(x0, y0, x0, y1, wallPaint)
                // 只画上和左，最右一列和最下一行补上
                if (r == n - 1 && g.at(i, Maze.S)) canvas.drawLine(x0, y1, x1, y1, wallPaint)
                if (c == n - 1 && g.at(i, Maze.E)) canvas.drawLine(x1, y0, x1, y1, wallPaint)
            }
        }

        // 玩家
        playerPaint.color = PLAYER
        canvas.drawCircle(
            originX + (g.playerC + 0.5f) * cell,
            originY + (g.playerR + 0.5f) * cell,
            cell * 0.3f, playerPaint
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        if (cell <= 0f) return true

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val i = cellAt(event.x, event.y)
                if (i < 0) return true
                dragR = i / g.size
                dragC = i % g.size
                dragging = true
                // 点相邻格：走一步（点自己那格不算）
                stepToward(g, dragR, dragC)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                val i = cellAt(event.x, event.y)
                if (i < 0) return true
                val r = i / g.size
                val c = i % g.size
                // 跟手：手指到了哪个格子就往那边走，撞墙自然走不动
                followTo(g, r, c)
                dragR = g.playerR
                dragC = g.playerC
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                dragR = -1
                dragC = -1
                return true
            }
        }
        return true
    }

    /** 点击：只有相邻才走（否则点一下就瞬移到远处了）。 */
    private fun stepToward(g: Maze, r: Int, c: Int) {
        val dr = r - g.playerR
        val dc = c - g.playerC
        if (abs(dr) + abs(dc) != 1) return
        if (g.move(dirOf(dr, dc))) {
            onMoved?.invoke()
            invalidate()
            if (g.atEnd) onReached?.invoke()
        }
    }

    /**
     * 跟手：每次朝目标格方向挪一格，直到走不动。
     *
     * 限制步数上限防死循环 —— 理论上每走一步曼哈顿距离就减 1，
     * 但墙的情况不保证单调，给个上限更稳。
     */
    private fun followTo(g: Maze, tr: Int, tc: Int) {
        var guard = 0
        while ((g.playerR != tr || g.playerC != tc) && guard < 200) {
            guard++
            val dr = tr - g.playerR
            val dc = tc - g.playerC
            // 先走差值大的那一轴，走不了再试另一个
            val order = if (abs(dr) >= abs(dc)) {
                listOf(dr to 0, 0 to dc).filter { it.first != 0 || it.second != 0 }
            } else {
                listOf(0 to dc, dr to 0).filter { it.first != 0 || it.second != 0 }
            }
            var moved = false
            for ((mr, mc) in order) {
                val d = dirOf(mr, mc)
                if (g.move(d)) {
                    moved = true
                    break
                }
            }
            if (!moved) break
            onMoved?.invoke()
            if (g.atEnd) {
                invalidate()
                onReached?.invoke()
                return
            }
        }
        invalidate()
    }

    private fun dirOf(dr: Int, dc: Int): Int = when {
        dr < 0 -> Maze.N
        dr > 0 -> Maze.S
        dc > 0 -> Maze.E
        else -> Maze.W
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF16151A.toInt())
        val WALL: Int get() = Palette.i(0xFF8FA3B8.toInt())
        val TRAIL = 0x22EDC22E
        val GOAL: Int get() = Palette.i(0xFF4FC3F7.toInt())
        val PLAYER: Int get() = Palette.i(0xFFEDC22E.toInt())
    }
}