package com.qr2017.game.santorini

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 圣托里尼棋盘。
 *
 * 层数用「立体的方块」画：每一层画一个略微缩进的方框，
 * 三层叠起来就是一眼能看出的高度差。穹顶画成实心白顶。
 *
 * 交互分三段，由界面用 [phase] 推进：
 *
 * 1. **选工人** → 点自己的工人；
 * 2. **移动** → 点高亮的落点；
 * 3. **建造** → 点高亮的可建格。
 *
 * 不做「一手画一条箭头再点两下」那种一次点三格的交互 ——
 * 中间一步点错了没法回退，不如分三段各自可看。
 */
class SantoriniView(context: Context) : View(context) {

    enum class Phase { PICK, MOVE, BUILD }

    var game: Santorini? = null
        set(v) { field = v; invalidate() }

    var onPick: ((Int) -> Unit)? = null
    var onMove: ((Int) -> Unit)? = null
    var onBuild: ((Int) -> Unit)? = null

    var interactive = true

    var phase = Phase.PICK
        set(v) { field = v; invalidate() }

    /** 已选中的工人格（-1 未选）。 */
    var selected = -1
        set(v) { field = v; invalidate() }

    /** 正在操作的座位，用于给工人上色。 */
    var mySeat = 0
        set(v) { field = v; invalidate() }

    var flip = false
        set(v) { field = v; invalidate() }

    private var highlights: List<Int> = emptyList()

    fun setHighlights(list: List<Int>) {
        highlights = list
        invalidate()
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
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
        cell = min(width.toFloat(), height.toFloat()) / 5.6f
        val span = cell * 5
        ox = (width - span) / 2f
        oy = (height - span) / 2f
    }

    private fun sx(c: Int): Float {
        val cc = if (flip) 4 - c else c
        return ox + cc * cell
    }

    private fun sy(r: Int): Float {
        val rr = if (flip) 4 - r else r
        return oy + rr * cell
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutBoard()

        bgPaint.color = BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // 棋盘底色
        for (r in 0 until 5) {
            for (c in 0 until 5) {
                rect.set(sx(c), sy(r), sx(c) + cell, sy(r) + cell)
                bgPaint.color = if ((r + c) % 2 == 0) CELL_A else CELL_B
                canvas.drawRect(rect, bgPaint)
            }
        }

        // 层数：每层画一个缩进的方框，越高越白
        for (i in 0 until Santorini.CELLS) {
            val h = g.height[i]
            if (h <= 0) continue
            val r = i / 5
            val c = i % 5
            drawTiers(canvas, r, c, h)
        }

        // 高亮
        if (highlights.isNotEmpty()) {
            fill.color = HL
            for (i in highlights) {
                val cx = sx(i % 5) + cell / 2f
                val cy = sy(i / 5) + cell / 2f
                canvas.drawCircle(cx, cy, cell * 0.16f, fill)
            }
        }

        // 工人
        for (i in 0 until Santorini.CELLS) {
            val w = g.worker[i]
            if (w < 0) continue
            val seat = g.seatOf(w)
            val cx = sx(i % 5) + cell / 2f
            val cy = sy(i / 5) + cell / 2f
            val rad = cell * 0.26f
            fill.color = if (seat == 0) PAWN_0 else PAWN_1
            canvas.drawCircle(cx, cy, rad, fill)
            stroke.color = if (i == selected) SEL_RING else PAWN_EDGE
            stroke.strokeWidth = if (i == selected) cell * 0.08f else cell * 0.04f
            canvas.drawCircle(cx, cy, rad, stroke)
            // 高处的工人描一圈白，避免和底色糊在一起
            if (g.height[i] >= 2) {
                stroke.color = 0xAAFFFFFF.toInt()
                stroke.strokeWidth = cell * 0.03f
                canvas.drawCircle(cx, cy, rad * 1.15f, stroke)
            }
        }
    }

    /** 从底往上叠 [h] 层。每层比下一层缩进一点，看着像台阶。 */
    private fun drawTiers(canvas: Canvas, r: Int, c: Int, h: Int) {
        val x = sx(c)
        val y = sy(r)
        for (t in 0 until h) {
            if (t >= Santorini.DOME) {
                // 穹顶：实心亮块
                val inset = cell * 0.2f
                rect.set(x + inset, y + inset, x + cell - inset, y + cell - inset)
                fill.color = DOME
                canvas.drawRoundRect(rect, cell * 0.07f, cell * 0.07f, fill)
                break
            }
            // 三层错开一点，看起来才有高度
            val inset = cell * 0.06f * t
            rect.set(x + inset, y + inset, x + cell - inset, y + cell - inset)
            fill.color = TIER[t]
            canvas.drawRoundRect(rect, cell * 0.05f, cell * 0.05f, fill)
            stroke.color = TIER_EDGE
            stroke.strokeWidth = maxOf(cell * 0.012f, 1f)
            canvas.drawRoundRect(rect, cell * 0.05f, cell * 0.05f, stroke)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver) return true

        val cc = Math.round((event.x - ox - cell / 2f) / cell)
        val rr = Math.round((event.y - oy - cell / 2f) / cell)
        if (rr !in 0 until 5 || cc !in 0 until 5) return true
        val c = if (flip) 4 - cc else cc
        val r = if (flip) 4 - rr else rr
        val i = Santorini.idx(r, c)

        when (phase) {
            Phase.PICK -> if (g.worker[i] >= 0 && g.seatOf(g.worker[i]) == mySeat) onPick?.invoke(i)
            Phase.MOVE -> if (highlights.contains(i)) onMove?.invoke(i)
            Phase.BUILD -> if (highlights.contains(i)) onBuild?.invoke(i)
        }
        return true
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF14131A.toInt())
        val CELL_A: Int get() = Palette.i(0xFF2A2C3E.toInt())
        val CELL_B: Int get() = Palette.i(0xFF232535.toInt())
        val TIER: IntArray get() = intArrayOf(
            Palette.i(0xFF4A5A8A.toInt()),
            Palette.i(0xFF6C82BC.toInt()),
            Palette.i(0xFF98AFE0.toInt())
        )
        val TIER_EDGE = 0x33000000
        val DOME = 0xFFF0F3FA.toInt()
        val PAWN_0 = 0xFF4FC3F7.toInt()
        val PAWN_1 = 0xFFFF8A65.toInt()
        val PAWN_EDGE = 0x66000000
        val SEL_RING = 0xFFFFE082.toInt()
        val HL = 0x88FFE082.toInt()
    }
}