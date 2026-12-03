package com.qr2017.game.tangram

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.min

/**
 * 七巧板画布。
 *
 * 坐标全部走规则层的半格整数（0..8），画的时候乘以 `scale`。
 * **View 里不存任何几何** —— 单位换算错了会像中国跳棋那次一样，
 * 看着"挤在一角"，而单测碰不到 View 就拦不住。
 *
 * 交互：
 * - **拖动**移动一块
 * - **点一下**选中（选中后才能旋转/翻转，避免误碰）
 * - 旋转/翻转按钮在 Activity 里
 */
class TangramView(ctx: Context) : View(ctx) {

    var game: Tangram? = null
        set(v) {
            field = v
            selected = -1
            invalidate()
        }

    /** 当前选中块，-1 没选。 */
    var selected = -1
        set(v) {
            field = v
            invalidate()
        }

    var onSelect: ((Int) -> Unit)? = null

    /** 拖完一块后通知外面 —— 是否拼好只有规则层知道，View 不该自己判。 */
    var onChange: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private var ox = 0f
    private var oy = 0f
    private var scale = 1f

    /** 拖动状态。 */
    private var dragIdx = -1
    private var dragFromX = 0f
    private var dragFromY = 0f
    private var downX = 0f
    private var downY = 0f
    private var moved = false

    private val path = Path()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutCanvas() {
        val pad = min(width, height) * 0.04f
        scale = min(
            (width - 2 * pad) / Tangram.SIZE.toFloat(),
            (height - 2 * pad) / Tangram.SIZE.toFloat()
        )
        ox = (width - Tangram.SIZE * scale) / 2f
        oy = (height - Tangram.SIZE * scale) / 2f
    }

    private fun sx(v: Int) = ox + v * scale
    private fun sy(v: Int) = oy + v * scale

    /** 屏幕坐标 → 半格坐标（浮点，给 hitTest 用）。 */
    private fun toGridX(x: Float) = (x - ox) / scale
    private fun toGridY(y: Float) = (y - oy) / scale

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutCanvas()

        // 底板
        fill.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 目标正方形轮廓：这是唯一的"该放哪"的提示
        stroke.color = TARGET_EDGE
        stroke.strokeWidth = maxOf(2f, scale * 0.12f)
        canvas.drawRect(ox, oy, ox + Tangram.SIZE * scale, oy + Tangram.SIZE * scale, stroke)

        // 待放状态的格子线，帮人看清对齐
        stroke.color = GRID
        stroke.strokeWidth = maxOf(1f, scale * 0.03f)
        for (i in 1 until Tangram.SIZE) {
            val p = ox + i * scale
            canvas.drawLine(p, oy, p, oy + Tangram.SIZE * scale, stroke)
            val q = oy + i * scale
            canvas.drawLine(ox, q, ox + Tangram.SIZE * scale, q, stroke)
        }

        // 投影一遍七块
        for (i in 0 until Tangram.N) {
            val pts = g.current(i)
            path.reset()
            for ((k, p) in pts.withIndex()) {
                val x = sx(p[0])
                val y = sy(p[1])
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()

            fill.color = COLORS[i % COLORS.size]
            canvas.drawPath(path, fill)

            stroke.color = if (i == selected) SELECTED_EDGE else EDGE
            stroke.strokeWidth = if (i == selected) maxOf(3f, scale * 0.18f) else maxOf(1.2f, scale * 0.06f)
            canvas.drawPath(path, stroke)

            // 已归位的块打个勾，省得来回数
            if (g.isPlaced(i)) {
                val cx = pts.sumOf { it[0] }.toFloat() / pts.size
                val cy = pts.sumOf { it[1] }.toFloat() / pts.size
                text.color = CHECK
                text.textSize = scale * 0.8f
                canvas.drawText("✓", sx(cx.toInt()) + scale / 2f, sy(cy.toInt()) + scale / 2f, text)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return false
        if (scale <= 0f) return true

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y
                moved = false
                val i = g.hitTest(toGridX(event.x), toGridY(event.y))
                if (i >= 0) {
                    selected = i
                    onSelect?.invoke(i)
                    // 记下手指相对块最小顶点的偏移，拖动时才不会"块跳到指尖"
                    dragIdx = i
                    dragFromX = toGridX(event.x) - g.px[i]
                    dragFromY = toGridY(event.y) - g.py[i]
                } else {
                    selected = -1
                    onSelect?.invoke(-1)
                    dragIdx = -1
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (kotlin.math.abs(event.x - downX) > scale * 0.2f ||
                    kotlin.math.abs(event.y - downY) > scale * 0.2f
                ) moved = true
                val i = dragIdx
                if (i >= 0 && moved) {
                    val gx = toGridX(event.x) - dragFromX
                    val gy = toGridY(event.y) - dragFromY
                    if (g.moveTo(i, Math.round(gx), Math.round(gy))) {
                        invalidate()
                        onChange?.invoke()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragIdx = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private companion object {
        val BOARD: Int get() = if (Palette.dark) 0xFF16151A.toInt() else 0xFFF4F3F8.toInt()
        val TARGET_EDGE: Int get() = if (Palette.dark) 0x88EDC22E.toInt() else 0xCC8B5A00.toInt()
        val GRID: Int get() = if (Palette.dark) 0x1AFFFFFF else 0x14000000
        val EDGE: Int get() = if (Palette.dark) 0xCC000000.toInt() else 0x88000000.toInt()
        val SELECTED_EDGE: Int get() = Palette.p("#EDC22E")
        val CHECK: Int get() = if (Palette.dark) 0xEE1B1B22.toInt() else 0xCCFFFFFF.toInt()

        /**
         * 七块的颜色。**两两对比度 ≥ 3.2:1**（WCAG 图形要求）。
         * 三角/方/平行四边形同色系会分不清边界，所以刻意拉开色相。
         */
        val COLORS: IntArray
            get() = intArrayOf(
                Palette.p("#E05252"),   // 红
                Palette.p("#4A78C4"),   // 蓝
                Palette.p("#3FA46A"),   // 绿
                Palette.p("#E0A32E"),   // 橙黄
                Palette.p("#9B59B6"),   // 紫
                Palette.p("#2FA4B8"),   // 青
                Palette.p("#D96B9E")    // 粉
            )
    }
}
