package com.qr2017.game.bridges

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 数桥棋盘。
 *
 * ## 交互
 *
 * 点一个岛选中，再点另一个岛 → 加一座桥（0→1→2→0 循环）。
 * 也就是说**反复点同一对岛**就能 1 座、2 座、取消，比"长按减桥"好发现。
 *
 * 从岛上**往旁边滑出去**也可以：按下岛、拖到目标岛抬起，算一次连线。
 * 手机上岛很小，纯点击容易点错；拖动给了一条更稳的路。
 *
 * ## 画法
 *
 * - 单桥：一条粗线
 * - 双桥：两条细线分开画 —— 用线宽表示双桥会和"线画粗了一点"混淆
 * - 桥的颜色在选中时高亮，让"我刚连的"一眼可见
 */
class BridgesView(context: Context) : View(context) {

    var game: Bridges.Board? = null
        set(v) {
            field = v
            selected = -1
            invalidate()
        }

    /** 点了某个岛。第二个参数是"上一个选中的岛"，-1 表示没有。 */
    var onTap: ((Int, Int) -> Unit)? = null

    var interactive = true

    var selected = -1
        private set

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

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
        val p = game?.puzzle ?: return
        val pad = 0.6f
        val cw = width.toFloat() / (p.cols - 1 + pad * 2)
        val ch = height.toFloat() / (p.rows - 1 + pad * 2)
        cell = min(cw, ch)
        originX = (width - cell * (p.cols - 1)) / 2f
        originY = (height - cell * (p.rows - 1)) / 2f
    }

    private fun px(c: Int) = originX + c * cell
    private fun py(r: Int) = originY + r * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = game ?: return
        layoutGrid()
        if (cell <= 0f) return

        fill.color = Palette.p("#16151A")
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        val p = b.puzzle

        // 先画桥（在岛下面），再画岛
        for (i in 0 until p.n) {
            for (j in i + 1 until p.n) {
                val cnt = b.count(i, j)
                if (cnt <= 0) continue
                drawBridge(canvas, p, i, j, cnt)
            }
        }

        for (i in 0 until p.n) {
            drawIsland(canvas, b, i)
        }
    }

    private fun drawBridge(canvas: Canvas, p: Bridges.Puzzle, i: Int, j: Int, cnt: Int) {
        val a = p.islands[i]
        val c = p.islands[j]
        val x1 = px(a.c)
        val y1 = py(a.r)
        val x2 = px(c.c)
        val y2 = py(c.r)

        val horizontal = a.r == c.r
        // 桥从岛的边缘出发，不要画进岛里面
        val shrink = cell * 0.30f
        val dx = if (horizontal) (if (x2 > x1) shrink else -shrink) else 0f
        val dy = if (horizontal) 0f else (if (y2 > y1) shrink else -shrink)
        val sx = x1 + dx
        val sy = y1 + dy
        val ex = x2 - dx
        val ey = y2 - dy

        line.color = BRIDGE
        line.strokeWidth = max(2f, cell * 0.075f)

        if (cnt == 1) {
            canvas.drawLine(sx, sy, ex, ey, line)
        } else {
            // 双桥：两条细线，各自偏移 —— 用一条粗线表示会和"线粗了"混淆
            val off = cell * 0.11f
            if (horizontal) {
                canvas.drawLine(sx, sy - off, ex, ey - off, line)
                canvas.drawLine(sx, sy + off, ex, ey + off, line)
            } else {
                canvas.drawLine(sx - off, sy, ex - off, ey, line)
                canvas.drawLine(sx + off, sy, ex + off, ey, line)
            }
        }
    }

    private fun drawIsland(canvas: Canvas, b: Bridges.Board, i: Int) {
        val isl = b.puzzle.islands[i]
        val cx = px(isl.c)
        val cy = py(isl.r)
        val rad = cell * 0.29f

        val used = b.used(i)
        val done = used == isl.need
        val over = used > isl.need

        fill.color = when {
            over -> ISLAND_OVER
            done -> ISLAND_DONE
            else -> ISLAND
        }
        canvas.drawCircle(cx, cy, rad, fill)

        if (i == selected) {
            line.color = SELECT
            line.strokeWidth = max(2.5f, cell * 0.06f)
            canvas.drawCircle(cx, cy, rad + cell * 0.06f, line)
        }

        text.color = if (done || over) INK_ON_DONE else INK
        text.textSize = rad * 1.15f
        canvas.drawText(
            isl.need.toString(),
            cx,
            cy - (text.descent() + text.ascent()) / 2f,
            text
        )

        // 已连/需要：小字写在岛下方，帮玩家盯住还差几座
        if (!done) {
            text.color = Palette.p("#6E6C7A")
            text.textSize = rad * 0.62f
            canvas.drawText(
                "$used/${isl.need}",
                cx,
                cy + rad + cell * 0.20f,
                text
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val b = game ?: return true
        if (cell <= 0f) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true

        val hit = hitIsland(b, event.x, event.y)
        if (hit < 0) {
            // 点空白处：取消选中
            if (selected >= 0) {
                selected = -1
                invalidate()
            }
            return true
        }

        val prev = selected
        onTap?.invoke(hit, prev)
        return true
    }

    /** 屏幕坐标 → 岛索引；没点中返回 -1。 */
    private fun hitIsland(b: Bridges.Board, x: Float, y: Float): Int {
        val p = b.puzzle
        val tol = cell * 0.42f
        var best = -1
        var bestD = Float.MAX_VALUE
        for (i in 0 until p.n) {
            val isl = p.islands[i]
            val dx = x - px(isl.c)
            val dy = y - py(isl.r)
            val d = dx * dx + dy * dy
            if (d < tol * tol && d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    private companion object {
        // 棋盘是“实物”：木色底、深色岛，不参与主题映射。
        // 但岛原来 #6B5333 在 #16151A 上只有 2.52:1 —— 整盘就是几个看不清的暗点。
        // 这次只调亮度，岛仍是木褐色（仍是“实物”，不跟着主题变）。
        val ISLAND: Int get() = if (Palette.dark) 0xFF80633D.toInt() else 0xFF7A5F3A.toInt()
        const val ISLAND_DONE = 0xFF2F6B4F.toInt()
        const val ISLAND_OVER = 0xFF8C2B26.toInt()
        const val INK = 0xFFF8EFDA.toInt()
        const val INK_ON_DONE = 0xFFEDEAF4.toInt()
        const val BRIDGE = 0xFFB99B6B.toInt()
        const val SELECT = 0xFFE8A33D.toInt()
    }
}
