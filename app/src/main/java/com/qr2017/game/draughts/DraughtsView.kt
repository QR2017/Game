package com.qr2017.game.draughts

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

import com.qr2017.game.net.BoardFlip

/**
 * 西洋跳棋棋盘。8×8，只画深色格。
 *
 * **必须画出合法落点提示**：跳棋"吃子是强制"的，玩家点一颗子发现走不动时
 * 会以为是 bug，其实是别的子有吃子机会。标出能动的子和能去的位置，
 * 规则就从"猜"变成"看"。
 */
class DraughtsView(context: Context) : View(context) {

    var game: Draughts? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int, Int) -> Unit)? = null

    var interactive = true

    /** 联机后手视角：整盘 180° 旋转（升王方向、己方后半场都在自己这侧）。 */
    var flip = false
        set(v) { if (field != v) { field = v; selected = -1; invalidate() } }

    /** 当前选中的棋子下标，-1 表示没选。 */
    var selected = -1
        private set

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val crown = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    var lastFrom = -1
        private set
    var lastTo = -1
        private set

    fun markLast(from: Int, to: Int) {
        lastFrom = from
        lastTo = to
        invalidate()
    }

    fun clearLast() {
        lastFrom = -1
        lastTo = -1
        invalidate()
    }

    fun select(idx: Int) {
        selected = idx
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
        cell = min(width.toFloat(), height.toFloat()) / Draughts.N
        originX = (width - cell * Draughts.N) / 2f
        originY = (height - cell * Draughts.N) / 2f
    }

    private fun px(c: Int) = originX + BoardFlip.col(c, Draughts.N, flip) * cell
    private fun py(r: Int) = originY + BoardFlip.row(r, Draughts.N, flip) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        val n = Draughts.N

        fill.color = BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 棋盘格：浅格实心，深格留底色
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (g.playable(r, c)) continue
                fill.color = LIGHT_SQ
                canvas.drawRect(
                    px(c), py(r),
                    px(c) + cell, py(r) + cell, fill
                )
            }
        }

        // 可动的棋子加淡圈，选中加金圈
        val movable = if (g.isOver) IntArray(0) else g.movableFrom()
        val targets = if (selected >= 0) g.targetsFrom(selected) else IntArray(0)

        val radius = cell * 0.36f

        for (r in 0 until n) {
            for (c in 0 until n) {
                val idx = r * n + c
                if (!g.playable(r, c)) continue
                val v = g.at(idx)
                val cx = px(c) + cell / 2f
                val cy = py(r) + cell / 2f

                // 目标点：空的小圆点，可吃的画成红圈
                if (targets.any { it == idx }) {
                    fill.color = TARGET
                    canvas.drawCircle(cx, cy, cell * 0.12f, fill)
                }

                if (v == 0) continue

                val red = v > 0
                fill.color = if (red) RED_MAN else BLUE_MAN
                canvas.drawCircle(cx, cy, radius, fill)

                stroke.color = if (red) EDGE_RED else EDGE_BLUE
                stroke.strokeWidth = kotlin.math.max(1.5f, cell * 0.03f)
                canvas.drawCircle(cx, cy, radius, stroke)

                // 王：中间一个圆环 + 一撇，不用 emoji
                if (g.isKing(v)) {
                    crown.color = CROWN
                    crown.strokeWidth = kotlin.math.max(2f, cell * 0.05f)
                    canvas.drawCircle(cx, cy, radius * 0.52f, crown)
                    val p = Path()
                    p.moveTo(cx - radius * 0.3f, cy)
                    p.lineTo(cx, cy - radius * 0.42f)
                    p.lineTo(cx + radius * 0.3f, cy)
                    canvas.drawPath(p, crown)
                }

                // 能动的子：外圈虚线感的浅环
                if (movable.any { it == idx }) {
                    stroke.color = MOVABLE
                    stroke.strokeWidth = kotlin.math.max(1.5f, cell * 0.028f)
                    canvas.drawCircle(cx, cy, radius + cell * 0.06f, stroke)
                }

                if (idx == selected) {
                    stroke.color = SELECT
                    stroke.strokeWidth = kotlin.math.max(2.5f, cell * 0.06f)
                    canvas.drawCircle(cx, cy, radius + cell * 0.08f, stroke)
                }
            }
        }

        drawMark(canvas, lastFrom)
        drawMark(canvas, lastTo)
    }

    private fun drawMark(canvas: Canvas, idx: Int) {
        if (idx < 0 || idx >= Draughts.N * Draughts.N) return
        val r = idx / Draughts.N
        val c = idx % Draughts.N
        stroke.color = LAST
        stroke.strokeWidth = kotlin.math.max(2f, cell * 0.05f)
        val pad = cell * 0.07f
        canvas.drawRect(
            px(c) + pad, py(r) + pad,
            px(c) + cell - pad, py(r) + cell - pad, stroke
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until Draughts.N || c !in 0 until Draughts.N) return true
        val lr = BoardFlip.row(r, Draughts.N, flip)
        val lc = BoardFlip.col(c, Draughts.N, flip)
        onTap?.invoke(lr, lc)
        return true
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF241F2B.toInt())
        // 深色格靠背景色区分，浅色格如果跟背景太近，整盘棋子看上去"悬在半空"。
        // 原来 1.67:1，用户报斗兽棋看不清后全量审计发现。
        val LIGHT_SQ: Int get() = if (Palette.dark) 0xFF78698A.toInt() else 0xFF87779C.toInt()
        val RED_MAN: Int get() = if (Palette.dark) 0xFFCC3D2E.toInt() else 0xFFE34333.toInt()
        val BLUE_MAN: Int get() = Palette.i(0xFF2E86AB.toInt())
        val EDGE_RED = 0x66FFD9D2
        val EDGE_BLUE = 0x66D2ECFF
        val CROWN: Int get() = Palette.p("#EDC22E")
        val MOVABLE = 0x55FFFFFF
        val SELECT: Int get() = Palette.p("#EDC22E")
        val TARGET = 0x66FFFFFF
        // 最后一手标记。原来 #E23B3B 跟红子 #CC3D2E 只差 1.27:1 ——
        // 红框套红子，分不清“这是子”还是“这是标记”。换成青绿，两种子都拉开。
        val LAST: Int get() = if (Palette.dark) 0xFF2ED3A0.toInt() else 0xFF0A7A5C.toInt()
    }
}
