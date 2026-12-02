package com.qr2017.game.puzzle15

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * 数字华容道画布。
 *
 * 两种操作都支持，因为人分两类：
 * - **点**相邻的那块，它自己滑进空格
 * - **往空格方向拖**，空格对面那块被拉过来
 *
 * 拖动用「半格就触发」的阈值 —— 整格触发对手指太苛刻（华容道 0.1.19 踩过）。
 */
class Puzzle15View(context: Context) : View(context) {

    var game: Puzzle15? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 真的动了一步。 */
    var onMoved: (() -> Unit)? = null
    var onSolved: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    private var downX = 0f
    private var downY = 0f
    private var downIndex = -1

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
        val n = game?.size ?: 4
        cell = min(width.toFloat() / n, height.toFloat() / n)
        originX = (width - cell * n) / 2f
        originY = (height - cell * n) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        val n = g.size
        val gap = cell * 0.055f
        val radius = cell * 0.14f

        // 底盘
        fill.color = BG
        rect.set(originX, originY, originX + cell * n, originY + cell * n)
        canvas.drawRoundRect(rect, radius, radius, fill)

        for (r in 0 until n) {
            for (c in 0 until n) {
                val v = g.at(r, c)
                if (v == 0) continue

                val left = originX + c * cell + gap
                val top = originY + r * cell + gap
                val right = left + cell - gap * 2
                val bottom = top + cell - gap * 2
                rect.set(left, top, right, bottom)

                // 归位的块用绿色：一眼能看出"还差几块"，比数步数直观
                val inPlace = v == r * n + c + 1
                fill.color = if (inPlace) PLACED else TILE
                canvas.drawRoundRect(rect, radius, radius, fill)

                stroke.color = EDGE
                stroke.strokeWidth = cell * 0.03f
                canvas.drawRoundRect(rect, radius, radius, stroke)

                text.color = LABEL
                // 两位数要缩一号，否则 10~15 会顶到边上
                text.textSize = cell * (if (v >= 10) 0.34f else 0.40f)
                val cy = rect.centerY() - (text.descent() + text.ascent()) / 2f
                canvas.drawText(v.toString(), rect.centerX(), cy, text)
            }
        }

        // 空格用虚线框标出来 —— 不标的话，新手根本不知道"缺的那格"在哪
        val b = g.blank
        if (b >= 0) {
            val br = b / n
            val bc = b % n
            stroke.color = HOLE
            stroke.strokeWidth = cell * 0.035f
            rect.set(
                originX + bc * cell + gap,
                originY + br * cell + gap,
                originX + bc * cell + cell - gap,
                originY + br * cell + cell - gap
            )
            canvas.drawRoundRect(rect, radius, radius, stroke)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        if (cell <= 0f) return true

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                val c = ((event.x - originX) / cell).toInt()
                val r = ((event.y - originY) / cell).toInt()
                downIndex = if (r in 0 until g.size && c in 0 until g.size) r * g.size + c else -1
                return true
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val moved = abs(dx) > cell * 0.5f || abs(dy) > cell * 0.5f

                val acted = if (moved) {
                    // 拖：只认主轴，往哪边拖就往哪边推空格
                    if (abs(dx) > abs(dy)) {
                        g.moveByDir(0, if (dx > 0) -1 else 1)
                    } else {
                        g.moveByDir(if (dy > 0) -1 else 1, 0)
                    }
                } else {
                    // 点：戳到哪块就挪哪块（只有贴着空格的才动得了）
                    if (downIndex >= 0) g.move(downIndex) else false
                }

                if (acted) {
                    onMoved?.invoke()
                    invalidate()
                    if (g.isSolved()) onSolved?.invoke()
                }
                downIndex = -1
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                downIndex = -1
                return true
            }
        }
        return true
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF1E1D24.toInt())

        /** 还没归位的块。 */
        val TILE: Int get() = if (Palette.dark) 0xFF4B7196.toInt() else 0xFF45719B.toInt()

        /** 已经归位的块 —— 绿色，进度一眼可见。 */
        val PLACED: Int get() = Palette.i(0xFF2E7D5B.toInt())

        val LABEL: Int get() = Palette.white   // 深色块上的白字，但块本身不跟主题走
        val EDGE = 0x33FFFFFF
        val HOLE: Int get() = Palette.i(0xFF6E6C7A.toInt())
    }
}
