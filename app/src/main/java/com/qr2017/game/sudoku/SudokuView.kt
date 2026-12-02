package com.qr2017.game.sudoku

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 数独画布。
 *
 * 网格线分三级：宫界最粗、格线细、外框中等。
 * 这是数独能"看"的前提 —— 只有 9×9 方格的棋盘，人是分不出宫的。
 */
class SudokuView(context: Context) : View(context) {

    var game: Sudoku? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 当前选中的格子下标，-1 表示没选。 */
    var selected: Int = -1
        set(v) {
            field = v
            invalidate()
        }

    var onPick: ((Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }
    private val noteText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED)
            w else MeasureSpec.getSize(heightMeasureSpec)
        // 数独必须是正方形，取小的那边
        val side = min(w, h)
        setMeasuredDimension(side, side)
    }

    private fun layoutGrid() {
        cell = min(width.toFloat(), height.toFloat()) / Sudoku.N
        originX = (width - cell * Sudoku.N) / 2f
        originY = (height - cell * Sudoku.N) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()

        // ---------- 底色 ----------
        fill.color = BG
        canvas.drawRect(originX, originY, originX + cell * 9, originY + cell * 9, fill)

        // 选中格所在行/列/宫淡高亮：这是数独最实用的辅助，
        // 不用玩家自己用眼睛数"这一行还有哪些数"
        if (selected >= 0) {
            val sr = selected / 9
            val sc = selected % 9
            fill.color = HL_CROSS
            for (k in 0 until 9) {
                canvas.drawRect(originX + k * cell, originY + sr * cell,
                    originX + (k + 1) * cell, originY + (sr + 1) * cell, fill)
                canvas.drawRect(originX + sc * cell, originY + k * cell,
                    originX + (sc + 1) * cell, originY + (k + 1) * cell, fill)
            }
            val br = (sr / 3) * 3
            val bc = (sc / 3) * 3
            for (dr in 0 until 3) for (dc in 0 until 3) {
                val r = br + dr
                val c = bc + dc
                canvas.drawRect(originX + c * cell, originY + r * cell,
                    originX + (c + 1) * cell, originY + (r + 1) * cell, fill)
            }
            // 同数字高亮：选中的格子里有数时，把盘面上所有相同数字压暗一点，
            // 找"这个数还能放哪"时非常省事
            val sv = g.value(selected)
            if (sv != Sudoku.EMPTY) {
                fill.color = HL_SAME
                for (i in 0 until Sudoku.SIZE) {
                    if (g.value(i) == sv) {
                        val r = i / 9
                        val c = i % 9
                        canvas.drawRect(originX + c * cell, originY + r * cell,
                            originX + (c + 1) * cell, originY + (r + 1) * cell, fill)
                    }
                }
            }
            // 选中格本身最后画，保证它在最上面
            fill.color = HL_SELF
            canvas.drawRect(originX + sc * cell, originY + sr * cell,
                originX + (sc + 1) * cell, originY + (sr + 1) * cell, fill)
        }

        // ---------- 网格线 ----------
        // 先细后粗：细线整片铺，宫界画在它上面
        line.color = GRID
        line.strokeWidth = cell * 0.012f
        for (k in 1 until 9) {
            val x = originX + k * cell
            canvas.drawLine(x, originY, x, originY + cell * 9, line)
            val y = originY + k * cell
            canvas.drawLine(originX, y, originX + cell * 9, y, line)
        }
        line.color = BOX
        line.strokeWidth = cell * 0.04f
        for (k in 0..3) {
            val x = originX + k * 3 * cell
            canvas.drawLine(x, originY, x, originY + cell * 9, line)
            val y = originY + k * 3 * cell
            canvas.drawLine(originX, y, originX + cell * 9, y, line)
        }

        // ---------- 数字 ----------
        val bad = g.conflicts()
        text.textSize = cell * 0.56f
        noteText.textSize = cell * 0.24f

        for (i in 0 until Sudoku.SIZE) {
            val r = i / 9
            val c = i % 9
            val cx = originX + c * cell + cell / 2f
            val cy = originY + r * cell + cell / 2f

            val v = g.value(i)
            if (v != Sudoku.EMPTY) {
                text.color = when {
                    i in bad -> CONFLICT
                    g.isFixed(i) -> GIVEN
                    else -> PLAYER
                }
                text.typeface = if (g.isFixed(i)) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                val baseline = cy - (text.descent() + text.ascent()) / 2f
                canvas.drawText(v.toString(), cx, baseline, text)
            } else {
                // 候选标记：3×3 排布在格子里
                val ns = g.notesOf(i)
                if (ns.isNotEmpty()) {
                    noteText.color = NOTE
                    for (n in ns) {
                        val nr = (n - 1) / 3
                        val nc = (n - 1) % 3
                        val nx = originX + c * cell + (nc + 0.5f) * cell / 3f
                        val ny = originY + r * cell + (nr + 0.5f) * cell / 3f
                        val nb = ny - (noteText.descent() + noteText.ascent()) / 2f
                        canvas.drawText(n.toString(), nx, nb, noteText)
                    }
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true
        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (c !in 0 until 9 || r !in 0 until 9) return true
        onPick?.invoke(r * 9 + c)
        return true
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF1C1A22.toInt())
        // 宫线。原来是 #3A3446，在 #1C1A22 上只有 1.44:1 —— 数独的“宫”完全看不出来，
        // 而九宫格是判断重复的唯一线索（用户报斗兽棋看不清后全量审计发现）。
        val GRID: Int get() = if (Palette.dark) 0xFF81749C.toInt() else 0xFF94929C.toInt()
        // 粗宫线（每 3 格）要比细线更重，否则宫界不突出。
        val BOX: Int get() = if (Palette.dark) 0xFF9A97AB.toInt() else 0xFF9390A3.toInt()
        val GIVEN: Int get() = Palette.i(0xFFF2F1F5.toInt())
        val PLAYER: Int get() = Palette.i(0xFF7EC8E3.toInt())
        val CONFLICT: Int get() = Palette.i(0xFFEF5350.toInt())
        val NOTE: Int get() = Palette.i(0xFF8A8798.toInt())
        const val HL_CROSS = 0x14FFFFFF
        const val HL_SAME = 0x22EDC22E
        const val HL_SELF = 0x33EDC22E
    }
}
