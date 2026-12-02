package com.qr2017.game.snake

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * 自绘贪吃蛇棋盘。
 *
 * 每 tick 整块重画。20×20 = 400 格，一屏画完比维护 400 个 View 便宜得多，
 * 蛇每走一步也不会引起任何布局计算。
 */
class SnakeView(ctx: Context) : View(ctx) {

    companion object {
        private const val BG = "#1B1A20"

        /**
         * 网格线。原来是 `#26242C`，在 `#1B1A20` 上只有 1.13:1 —— 跟斗兽棋同一个毛病：
         * 40% 亮度的差在手机上完全看不出来，“一整个黑块”。
         * 改成 getter（不能用 const）才能按主题取两个值。
         */
        val GRID: String get() = if (Palette.dark) "#7A7490" else "#8F88A6"
        private const val HEAD = "#EDC22E"
        private const val BODY = "#C9A227"
        private const val BODY_ALT = "#B8931F"
        private const val FOOD = "#E53935"
    }

    var snake: Snake? = null
        set(value) {
            field = value
            invalidate()
        }

    var onSwipe: ((Dir) -> Unit)? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val foodPath = Path()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        // 跟 2048 一样取较小边：只看宽度的话，横屏时会溢出去盖住方向盘
        val size = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w
        else min(w, h)
        setMeasuredDimension(size, size)
    }

    private fun layoutGrid() {
        val s = snake ?: return
        // 格子边长取两个方向的较小值，保证格子是正方形；
        // 多出来的空间均分成左右/上下留白（非方形盘面时居中）
        cell = min(width.toFloat() / s.cols, height.toFloat() / s.rows)
        originX = (width - cell * s.cols) / 2f
        originY = (height - cell * s.rows) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = snake ?: return
        layoutGrid()
        if (cell <= 0f) return

        // 底板
        p.style = Paint.Style.FILL
        p.color = Palette.p(BG)
        canvas.drawRect(
            originX, originY,
            originX + cell * s.cols, originY + cell * s.rows, p
        )

        // 网格线。别画太亮 —— 这是背景参考线，抢戏就看不清蛇了
        p.color = Palette.p(GRID)
        p.strokeWidth = 1f
        for (c in 1 until s.cols) {
            val x = originX + c * cell
            canvas.drawLine(x, originY, x, originY + cell * s.rows, p)
        }
        for (r in 1 until s.rows) {
            val y = originY + r * cell
            canvas.drawLine(originX, y, originX + cell * s.cols, y, p)
        }

        // 食物：圆 + 一小段梗，比方块好认
        if (s.food >= 0) {
            val (fr, fc) = s.foodAt()
            val cx = originX + (fc + 0.5f) * cell
            val cy = originY + (fr + 0.5f) * cell
            p.color = Palette.p(FOOD)
            canvas.drawCircle(cx, cy, cell * 0.34f, p)
            p.color = Palette.p("#5D4037")
            p.strokeWidth = cell * 0.07f
            p.style = Paint.Style.STROKE
            canvas.drawLine(cx, cy - cell * 0.34f, cx + cell * 0.10f, cy - cell * 0.48f, p)
            p.style = Paint.Style.FILL
        }

        // 蛇：从尾往头画，头压在最上面
        val n = s.length
        for (i in n - 1 downTo 0) {
            val (r, c) = s.bodyAt(i)
            val left = originX + c * cell
            val top = originY + r * cell
            val inset = cell * 0.06f
            val box = RectF(left + inset, top + inset, left + cell - inset, top + cell - inset)

            // 头用亮金色，身体深浅交替 —— 交替能让高速移动时看清每一节，
            // 全同色的话整条蛇糊成一根棍子，看不出它在动。
            p.color = if (i == 0) Palette.p(HEAD)
            else Palette.p(if (i % 2 == 0) BODY else BODY_ALT)
            canvas.drawRoundRect(box, cell * 0.22f, cell * 0.22f, p)
        }

        // 眼睛画在头上，朝向行进方向 —— 这是"蛇在往哪走"最直观的线索
        if (n > 0) drawEyes(canvas, s)
    }

    private fun drawEyes(canvas: Canvas, s: Snake) {
        val (hr, hc) = s.bodyAt(0)
        val cx = originX + (hc + 0.5f) * cell
        val cy = originY + (hr + 0.5f) * cell
        val off = cell * 0.16f
        val eyeR = cell * 0.09f
        val (dx, dy) = when (s.dir) {
            Dir.UP -> 0f to -off
            Dir.DOWN -> 0f to off
            Dir.LEFT -> -off to 0f
            Dir.RIGHT -> off to 0f
        }
        // 两只眼睛垂直于前进方向分开
        val perpX = if (dy != 0f) off else 0f
        val perpY = if (dx != 0f) off else 0f

        p.color = Palette.p("#2B2A33")
        canvas.drawCircle(cx + dx + perpX, cy + dy + perpY, eyeR, p)
        canvas.drawCircle(cx + dx - perpX, cy + dy - perpY, eyeR, p)
    }

    // ---------- 手势：棋盘上直接滑也能转向 ----------

    private var downX = 0f
    private var downY = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                // 主轴判定用 max 不是 min：斜着划也要认，用 min 会吞掉干脆的滑动
                if (maxOf(abs(dx), abs(dy)) < width * 0.05f) return true
                val d = if (abs(dx) > abs(dy)) {
                    if (dx > 0) Dir.RIGHT else Dir.LEFT
                } else {
                    if (dy > 0) Dir.DOWN else Dir.UP
                }
                onSwipe?.invoke(d)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}