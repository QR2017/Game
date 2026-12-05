package com.qr2017.game.hex

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 六角棋棋盘。
 *
 * 每格画成真正的六边形（不是方块）—— 方块会让人以为是围棋盘，
 * 而且六边形的"六个邻居"必须靠形状本身讲清楚，不然玩家看不懂斜着也能连。
 *
 * 两侧的边用底色标出：**上下两条边是座位 0 的目标，左右两条边是座位 1 的目标**。
 * 不标这两条边的话，新玩家第一眼完全不知道自己在往哪个方向连。
 */
class HexView(context: Context) : View(context) {

    var game: Hex? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int, Int) -> Unit)? = null
    var interactive = true

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stonePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lastPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    private var lastR = -1
    private var lastC = -1

    fun markLast(r: Int, c: Int) {
        lastR = r
        lastC = c
        invalidate()
    }

    fun clearLast() {
        lastR = -1
        lastC = -1
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        setMeasuredDimension(w, h)
    }

    /** 六边形的外接圆半径（中心到顶点）。 */
    private fun layoutGrid() {
        val g = game ?: return
        val n = g.size
        // 菱形整体宽度 = n * 1.5 * r + 0.5 * r，高度 = n * sqrt(3) * r
        // 平顶六边形平铺：宽 = (1.5n + 0.5)R，高 = sqrt(3) * (1.5(n-1) + 1)R
        // 高度那一项原来写成 n*sqrt(3)，只算了 n 行没算列偏移，整盘会溢出屏幕
        val wNeed = (n * 1.5f + 0.5f)
        val hNeed = 1.732f * ((n - 1) * 1.5f + 1f)
        cell = min(width * 0.94f / wNeed, height * 0.94f / hNeed)
        val totalW = wNeed * cell
        val totalH = hNeed * cell
        originX = (width - totalW) / 2f + cell
        originY = (height - totalH) / 2f + cell * 0.866f
    }

    private fun cx(r: Int, c: Int) = originX + c * cell * 1.5f
    private fun cy(r: Int, c: Int) = originY + (r * 1.732f + c * 0.866f) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        if (cell <= 0f) return

        val rr = cell * 0.95f

        // 目标边：上下（蓝）与左右（红），画成两条粗边
        for (r in 0 until g.size) {
            for (c in 0 until g.size) {
                val x = cx(r, c)
                val y = cy(r, c)
                // 格子本体
                fillPaint.color = FACE
                hexPath(x, y, rr)
                canvas.drawPath(path, fillPaint)

                // 边标记
                when {
                    r == 0 || r == g.size - 1 -> {
                        edgePaint.color = SOUTH_EDGE
                        hexPath(x, y, rr)
                        edgePaint.style = Paint.Style.STROKE
                        edgePaint.strokeWidth = cell * 0.10f
                        canvas.drawPath(path, edgePaint)
                        edgePaint.style = Paint.Style.FILL
                    }
                    c == 0 || c == g.size - 1 -> {
                        edgePaint.color = EAST_EDGE
                        hexPath(x, y, rr)
                        edgePaint.style = Paint.Style.STROKE
                        edgePaint.strokeWidth = cell * 0.10f
                        canvas.drawPath(path, edgePaint)
                        edgePaint.style = Paint.Style.FILL
                    }
                }
            }
        }

        // 棋子
        for (r in 0 until g.size) {
            for (c in 0 until g.size) {
                val v = g.board[r * g.size + c]
                if (v == Hex.EMPTY) continue
                stonePaint.color = if (v == Hex.SOUTH) SOUTH_STONE else EAST_STONE
                canvas.drawCircle(cx(r, c), cy(r, c), cell * 0.62f, stonePaint)
            }
        }

        if (lastR in 0 until g.size && lastC in 0 until g.size) {
            lastPaint.color = LAST_DOT
            canvas.drawCircle(cx(lastR, lastC), cy(lastR, lastC), cell * 0.16f, lastPaint)
        }
    }

    /** 以 (x,y) 为中心、(radius) 为外接圆半径的尖顶六边形。 */
    private fun hexPath(x: Float, y: Float, radius: Float) {
        path.reset()
        for (k in 0 until 6) {
            // 平顶六边形：顶点在 0°/60°/…/300°（左右各一个尖角，上下是平边）。
            // 原来写成 60k-90（尖顶），和 cx/cy 的平顶间距**对不上** ——
            // 画出来格子互相叠、边缘出豁口，而静态检查完全看不出来。
            val a = Math.toRadians(60.0 * k)
            val px = x + (radius * Math.cos(a)).toFloat()
            val py = y + (radius * Math.sin(a)).toFloat()
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        if (cell <= 0f) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (!interactive || g.isOver) return true

        // 六边形棋盘不能用「整除格宽」反推 —— 菱形是斜的，
        // 只能找最近的格子中心。121 个点的最近距离，开销可以忽略。
        var bestR = -1
        var bestC = -1
        var bestD = Float.MAX_VALUE
        for (r in 0 until g.size) {
            for (c in 0 until g.size) {
                val dx = event.x - cx(r, c)
                val dy = event.y - cy(r, c)
                val d = dx * dx + dy * dy
                if (d < bestD) {
                    bestD = d
                    bestR = r
                    bestC = c
                }
            }
        }
        // 超过一格半径就不算点中（避免点空白处也落子）
        if (bestR >= 0 && bestD <= cell * cell) onTap?.invoke(bestR, bestC)
        return true
    }

    private companion object {
        val FACE: Int get() = Palette.i(0xFF232229.toInt())
        val SOUTH_EDGE: Int get() = if (Palette.dark) 0xFF5B8FD6.toInt() else 0xFF3D6FA8.toInt()
        val EAST_EDGE: Int get() = if (Palette.dark) 0xFFD6705B.toInt() else 0xFFA8503D.toInt()
        val SOUTH_STONE: Int get() = if (Palette.dark) 0xFF4C8FE0.toInt() else 0xFF2F6BB0.toInt()
        val EAST_STONE: Int get() = if (Palette.dark) 0xFFE0704C.toInt() else 0xFFB0502F.toInt()
        val LAST_DOT: Int get() = Palette.i(0xCCFFFFFF.toInt())
    }
}
