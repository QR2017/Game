package com.qr2017.game.connect6

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 六子棋棋盘。19×19 交叉点，和五子棋一样画线不画格。
 *
 * 和五子棋的唯一视觉差别：**最后一手可能有两颗**（一回合两子），
 * 所以角标要同时标住本回合刚下的那几颗，不能只记一颗 ——
 * 否则玩家会以为「我第二颗没下去」。
 */
class Connect6View(context: Context) : View(context) {

    var game: Connect6? = null
        set(v) { field = v; invalidate() }

    var onTap: ((Int, Int) -> Unit)? = null

    var interactive = true

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
    }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    /** 本回合刚下的几颗（最多 2）。 */
    private val lastCells = ArrayList<Int>()

    fun markLast(idx: Int) {
        lastCells.add(idx)
        while (lastCells.size > 2) lastCells.removeAt(0)
        invalidate()
    }

    fun clearLast() {
        lastCells.clear()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutBoard() {
        val n = game?.size ?: 19
        cell = min(width.toFloat(), height.toFloat()) / (n + 0.6f)
        val span = cell * (n - 1)
        originX = (width - span) / 2f
        originY = (height - span) / 2f
    }

    private fun cx(c: Int) = originX + c * cell
    private fun cy(r: Int) = originY + r * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutBoard()
        val n = g.size

        bg.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

        line.color = GRID
        line.strokeWidth = 1.2f
        for (i in 0 until n) {
            canvas.drawLine(cx(0), cy(i), cx(n - 1), cy(i), line)
            canvas.drawLine(cx(i), cy(0), cx(i), cy(n - 1), line)
        }

        // 星位：19 路用 9 个
        disc.color = STONE_DARK
        for ((sr, sc) in starPoints(n)) {
            canvas.drawCircle(cx(sc), cy(sr), cell * 0.07f, disc)
        }

        val radius = cell * 0.42f
        for (r in 0 until n) {
            for (c in 0 until n) {
                val v = g.at(r, c)
                if (v == Connect6.EMPTY) continue
                val black = v == Connect6.BLACK
                disc.color = if (black) STONE_BLACK else STONE_WHITE
                canvas.drawCircle(cx(c), cy(r), radius, disc)
                line.color = if (black) EDGE_ON_BLACK else EDGE_ON_WHITE
                line.strokeWidth = maxOf(cell * 0.035f, 1.2f)
                canvas.drawCircle(cx(c), cy(r), radius, line)
            }
        }

        // 本回合刚下的子：黄圈
        mark.color = LAST_MARK
        mark.strokeWidth = cell * 0.06f
        for (idx in lastCells) {
            if (idx !in 0 until n * n) continue
            val r = idx / n
            val c = idx % n
            if (g.at(r, c) == Connect6.EMPTY) continue
            canvas.drawCircle(cx(c), cy(r), radius * 0.72f, mark)
        }

        val w = g.winner
        if (w != Connect6.EMPTY) {
            winLine(g, w)?.let { (r0, c0, r1, c1) ->
                mark.color = WIN_LINE
                mark.strokeWidth = cell * 0.14f
                canvas.drawLine(cx(c0), cy(r0), cx(c1), cy(r1), mark)
            }
        }
    }

    /** 找出那条成六的线（只用于画高亮）。 */
    private fun winLine(g: Connect6, who: Int): IntArray? {
        val dirs = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)
        for (r in 0 until g.size) {
            for (c in 0 until g.size) {
                if (g.at(r, c) != who) continue
                for ((dr, dc) in dirs) {
                    if (g.at(r - dr, c - dc) == who) continue
                    var run = 1
                    while (g.at(r + dr * run, c + dc * run) == who) run++
                    if (run >= Connect6.WIN) {
                        return intArrayOf(r, c, r + dr * (run - 1), c + dc * (run - 1))
                    }
                }
            }
        }
        return null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver) return true

        val c = Math.round((event.x - originX) / cell)
        val r = Math.round((event.y - originY) / cell)
        if (r !in 0 until g.size || c !in 0 until g.size) return true

        val dx = event.x - cx(c)
        val dy = event.y - cy(r)
        if (dx * dx + dy * dy > (cell * 0.55f) * (cell * 0.55f)) return true
        if (!g.isEmpty(r, c)) return true

        onTap?.invoke(r, c)
        return true
    }

    private fun starPoints(n: Int): List<Pair<Int, Int>> = when (n) {
        19 -> listOf(
            3 to 3, 3 to 9, 3 to 15,
            9 to 3, 9 to 9, 9 to 15,
            15 to 3, 15 to 9, 15 to 15
        )
        15 -> listOf(3 to 3, 3 to 11, 11 to 3, 11 to 11, 7 to 7)
        else -> listOf(n / 2 to n / 2)
    }

    private companion object {
        val BOARD: Int get() = Palette.i(0xFFE8C48A.toInt())
        val GRID = 0x66000000
        val STONE_BLACK = 0xFF1A1A1E.toInt()
        val STONE_WHITE = 0xFFF7F7FA.toInt()
        val STONE_DARK = 0x66000000
        val EDGE_ON_BLACK = 0x40FFFFFF
        val EDGE_ON_WHITE = 0x33000000
        val LAST_MARK = 0xFFE8A33D.toInt()
        val WIN_LINE = 0x88E04A3F.toInt()
    }
}
