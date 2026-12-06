package com.qr2017.game.go

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 围棋棋盘。交叉点落子，和五子棋同一套几何，但多两样东西：
 *
 * - **星位**按棋盘尺寸取（9 路是 5 个，13 路是 9 个）；
 * - **最后一手**用一个小三角/圆环标出来（围棋盘上棋子密，纯色块看不出刚下哪）。
 *
 * 不画「提子提示」，提子直接反映在盘面上。
 */
class GoView(context: Context) : View(context) {

    var game: Go? = null
        set(v) { field = v; invalidate() }

    /** 玩家点了某个交叉点。 */
    var onTap: ((Int, Int) -> Unit)? = null

    var interactive = true

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    /** 最后一手的位置，-1 表示没有。 */
    private var lastR = -1
    private var lastC = -1

    fun markLast(r: Int, c: Int) { lastR = r; lastC = c; invalidate() }
    fun clearLast() { lastR = -1; lastC = -1; invalidate() }

    private fun layout() {
        val n = game?.size ?: 9
        cell = min(width.toFloat(), height.toFloat()) / (n + 0.7f)
        val span = cell * (n - 1)
        ox = (width - span) / 2f
        oy = (height - span) / 2f
    }

    private fun cx(c: Int) = ox + c * cell
    private fun cy(r: Int) = oy + r * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layout()
        val n = g.size

        bg.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

        line.color = GRID
        line.strokeWidth = maxOf(1f, cell * 0.035f)
        for (i in 0 until n) {
            canvas.drawLine(cx(0), cy(i), cx(n - 1), cy(i), line)
            canvas.drawLine(cx(i), cy(0), cx(i), cy(n - 1), line)
        }

        // 星位
        disc.color = STAR
        for ((sr, sc) in stars(n)) {
            canvas.drawCircle(cx(sc), cy(sr), cell * 0.08f, disc)
        }

        // 棋子
        val r = cell * 0.46f
        for (row in 0 until n) {
            for (col in 0 until n) {
                val v = g.at(row, col)
                if (v == Go.EMPTY) continue
                disc.color = if (v == Go.BLACK) STONE_BLACK else Palette.white
                canvas.drawCircle(cx(col), cy(row), r, disc)
                line.color = if (v == Go.BLACK) 0x40FFFFFF else 0x66000000
                line.strokeWidth = maxOf(1.2f, cell * 0.03f)
                canvas.drawCircle(cx(col), cy(row), r, line)
            }
        }

        // 最后一手：小红圈
        if (lastR in 0 until n && lastC in 0 until n && g.at(lastR, lastC) != Go.EMPTY) {
            line.color = LAST
            line.strokeWidth = maxOf(1.8f, cell * 0.06f)
            canvas.drawCircle(cx(lastC), cy(lastR), r * 0.42f, line)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver) return true

        val c = Math.round((event.x - ox) / cell)
        val r = Math.round((event.y - oy) / cell)
        if (r !in 0 until g.size || c !in 0 until g.size) return true
        val dx = event.x - cx(c)
        val dy = event.y - cy(r)
        if (dx * dx + dy * dy > (cell * 0.5f) * (cell * 0.5f)) return true
        onTap?.invoke(r, c)
        return true
    }

    private fun stars(n: Int): List<Pair<Int, Int>> = when (n) {
        9 -> listOf(2 to 2, 2 to 6, 6 to 2, 6 to 6, 4 to 4)
        13 -> listOf(
            3 to 3, 3 to 9, 9 to 3, 9 to 9, 6 to 6,
            3 to 6, 6 to 3, 6 to 9, 9 to 6
        )
        // 19 路是标准盘，九颗星（三三、三九、三十五…）。
        // 不能落到 else 分支 —— 那个只画天元一颗，19 路盘看着像没星位。
        19 -> listOf(
            3 to 3, 3 to 9, 3 to 15, 9 to 3, 9 to 9, 9 to 15, 15 to 3, 15 to 9, 15 to 15
        )
        else -> listOf(n / 2 to n / 2)
    }

    private companion object {
        val BOARD: Int get() = Palette.i(0xFFE3BE86.toInt())
        val GRID = 0x77000000
        val STAR = 0xCC1A1A1E.toInt()
        // 实体黑：浅色模式下也得是黑子（0.2.22 误登记成棋盘底，黑子变页面底色）。
        val STONE_BLACK: Int get() = Palette.solid(0xFF141318.toInt())
        val LAST: Int get() = Palette.i(0xFFE23B3B.toInt())
    }
}
