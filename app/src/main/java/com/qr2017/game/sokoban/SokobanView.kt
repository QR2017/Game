package com.qr2017.game.sokoban

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * 推箱子画布。
 *
 * 操作方式：**滑动**。相对于虚拟方向键，滑动更符合手机习惯，
 * 而且不用在窄小的屏幕里挤一排按键。
 * 一次滑动只走一步 —— 走多步的话，一步推错箱子就可能进死角。
 */
class SokobanView(context: Context) : View(context) {

    var game: Sokoban? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 走了一步（推没推动都算）。 */
    var onStep: (() -> Unit)? = null
    /** 某一关通关。 */
    var onSolved: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f
    private var downX = 0f
    private var downY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED)
            w else MeasureSpec.getSize(heightMeasureSpec)
        val g = game ?: run { setMeasuredDimension(w, w); return }

        // 每关的长宽比不一样，宽高各算一次取小的（扫雷踩过的坑）
        val byW = w.toFloat() / g.cols
        val byH = h.toFloat() / g.rows
        val c = min(byW, byH)
        setMeasuredDimension(
            (c * g.cols).toInt().coerceAtMost(w),
            (c * g.rows).toInt().coerceAtMost(h)
        )
    }

    private fun layoutGrid() {
        val g = game ?: return
        cell = min(width.toFloat() / g.cols, height.toFloat() / g.rows)
        originX = (width - cell * g.cols) / 2f
        originY = (height - cell * g.rows) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        val radius = cell * 0.1f
        val inset = cell * 0.05f

        for (r in 0 until g.rows) {
            for (c in 0 until g.cols) {
                val i = r * g.cols + c
                val left = originX + c * cell
                val top = originY + r * cell
                rect.set(left + inset, top + inset, left + cell - inset, top + cell - inset)

                if (g.isWall(i)) {
                    fill.color = WALL
                    canvas.drawRoundRect(rect, radius, radius, fill)
                    continue
                }

                // 地板
                fill.color = FLOOR
                canvas.drawRoundRect(rect, radius, radius, fill)

                // 目标点：画一个小圆点，不画满格 —— 满格会盖住箱子和地面的层次
                if (g.isGoal(i)) {
                    fill.color = GOAL
                    canvas.drawCircle(
                        rect.centerX(), rect.centerY(), cell * 0.13f, fill
                    )
                }

                // 箱子。已在目标点上换成绿色 —— 这是唯一能让玩家一眼看出进度的信号
                if (g.hasBox(i)) {
                    fill.color = if (g.isGoal(i)) BOX_DONE else BOX
                    val bInset = cell * 0.1f
                    rect.set(
                        left + bInset, top + bInset,
                        left + cell - bInset, top + cell - bInset
                    )
                    canvas.drawRoundRect(rect, radius * 1.2f, radius * 1.2f, fill)
                    // 打两道对角线当木箱纹路，纯色方块太素
                    stroke.color = BOX_LINE
                    stroke.strokeWidth = cell * 0.03f
                    canvas.drawLine(rect.left, rect.top, rect.right, rect.bottom, stroke)
                    canvas.drawLine(rect.right, rect.top, rect.left, rect.bottom, stroke)
                }

                // 玩家
                if (g.player == i) {
                    fill.color = PLAYER
                    canvas.drawCircle(
                        left + cell / 2f, top + cell / 2f, cell * 0.26f, fill
                    )
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                // 门槛设成 8dp 而不是格子尺寸：格子可能很小，
                // 按格子算的话轻轻一划都不动，手指会觉得没反应
                val threshold = cell * 0.3f
                if (abs(dx) < threshold && abs(dy) < threshold) return true

                // 只认主轴。"斜着划"要判成往主方向走一步，
                // 不能当成"先右后下"走两步 —— 推箱子一步错就可能进死角
                val ok = if (abs(dx) > abs(dy)) {
                    g.step(0, if (dx > 0) 1 else -1)
                } else {
                    g.step(if (dy > 0) 1 else -1, 0)
                }
                if (ok) {
                    invalidate()
                    onStep?.invoke()
                    if (g.isSolved()) onSolved?.invoke()
                }
                return true
            }
        }
        return true
    }

    private companion object {
        // 墙和地面原来只差 1.44:1 —— 推箱子里「挡住」这件事全靠墙面看出来，
        // 墙跟地一样，玩家会以为这格能走进去（用户 2026-12-02 报棋盘看不清后全量审计发现）。
        val WALL: Int get() = if (Palette.dark) 0xFF72668A.toInt() else 0xFF9888B8.toInt()
        val FLOOR: Int get() = Palette.i(0xFF1C1A22.toInt())
        // 目标点是另一个关键地形（箱子该推哪去），原来 1.88:1。
        val GOAL: Int get() = if (Palette.dark) 0xFF766685.toInt() else 0xFF9C88B0.toInt()
        val BOX: Int get() = Palette.i(0xFFB07A3C.toInt())
        val BOX_DONE: Int get() = Palette.i(0xFF4CAF50.toInt())
        const val BOX_LINE = 0x55000000
        val PLAYER: Int get() = Palette.i(0xFF7EC8E3.toInt())
    }
}
