package com.qr2017.game.klotski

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
 * 华容道画布。
 *
 * 一次拖动可以连续挪多格：手指每越过半格就挪一格。
 * 只在抬手时结算的话，拖两格会被当成挪一格 —— 玩起来很别扭。
 */
class KlotskiView(context: Context) : View(context) {

    var game: Klotski? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 挪动成功回调（用来计步刷新、震动）。 */
    var onMoved: (() -> Unit)? = null
    /** 解开回调。 */
    var onSolved: (() -> Unit)? = null

    /**
     * 提示：要挪哪一块、往哪挪。`hintId < 0` 表示没有提示。
     *
     * 只画「下一步」而不是把整条 117 步的路都标出来 ——
     * 一次给太多，玩家只会照着抄，那就不是提示而是代打了。
     */
    var hintId: Int = -1
    var hintDr: Int = 0
    var hintDc: Int = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    /** 正在拖的棋子 id，-1 表示没在拖。 */
    private var dragId = -1
    private var downX = 0f
    private var downY = 0f
    /** 拖动起点时，棋子的左上角坐标 —— 用来算"越过几格"。 */
    private var startR = 0
    private var startC = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED)
            w * Klotski.ROWS / Klotski.COLS else MeasureSpec.getSize(heightMeasureSpec)

        // 同样是「宽高各算一次取小的」：华容道固定 4×5，
        // 竖屏时宽度是短板，格子就该按宽度定，高度自然用不完。
        val byW = w.toFloat() / Klotski.COLS
        val byH = h.toFloat() / Klotski.ROWS
        val c = min(byW, byH)
        setMeasuredDimension(
            (c * Klotski.COLS).toInt().coerceAtMost(w),
            (c * Klotski.ROWS).toInt().coerceAtMost(h)
        )
    }

    private fun layoutGrid() {
        cell = min(
            width.toFloat() / Klotski.COLS,
            height.toFloat() / Klotski.ROWS
        )
        originX = (width - cell * Klotski.COLS) / 2f
        originY = (height - cell * Klotski.ROWS) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        val gap = cell * 0.045f
        val radius = cell * 0.12f

        // 底盘
        fill.color = BG
        rect.set(originX, originY, originX + cell * Klotski.COLS, originY + cell * Klotski.ROWS)
        canvas.drawRoundRect(rect, radius, radius, fill)

        // 出口标记：底边哪一格是曹操要走的地方，画一条高亮
        stroke.color = EXIT
        stroke.strokeWidth = cell * 0.06f
        val ey = originY + Klotski.ROWS * cell
        canvas.drawLine(
            originX + Klotski.EXIT_COL * cell + gap,
            ey - gap,
            originX + (Klotski.EXIT_COL + 2) * cell - gap,
            ey - gap,
            stroke
        )

        for (p in g.pieces) {
            val left = originX + p.c * cell + gap
            val top = originY + p.r * cell + gap
            rect.set(left, top, left + p.w * cell - gap * 2, top + p.h * cell - gap * 2)

            fill.color = colorOf(p)
            canvas.drawRoundRect(rect, radius, radius, fill)

            // 每块都描一道亮边。棋子底色和底盘都是深色，
            // 不描边的话 1×1 的卒看起来就是背景里的一块阴影 ——
            // 用户直接把它当成墙了（"我还以为是墙"）。
            stroke.color = EDGE
            stroke.strokeWidth = cell * 0.035f
            canvas.drawRoundRect(rect, radius, radius, stroke)

            // **所有棋子都画字**，包括 1×1 的卒。
            // 以前只给 2×2 和 2×1 画，卒是一块纯色方块，
            // 在深色底盘上完全没有"这是一块能拖的棋子"的暗示。
            text.textSize = cell * sizeOf(p)
            text.color = LABEL
            val cy = rect.centerY() - (text.descent() + text.ascent()) / 2f
            canvas.drawText(labelOf(p), rect.centerX(), cy, text)
        }

        // 提示：把该挪的那块框出来，再在它要去的方向画一个箭头。
        // 画在最后 = 盖在所有棋子上，不会被别的棋子挡住。
        if (hintId >= 0) {
            val p = g.piece(hintId)
            if (p != null) {
                val left = originX + p.c * cell + gap
                val top = originY + p.r * cell + gap
                rect.set(left, top, left + p.w * cell - gap * 2, top + p.h * cell - gap * 2)
                stroke.color = HINT_RING
                stroke.strokeWidth = cell * 0.09f
                canvas.drawRoundRect(rect, radius, radius, stroke)

                // 箭头从棋子中心指向目标格中心
                val fromX = rect.centerX()
                val fromY = rect.centerY()
                val toX = fromX + hintDc * cell
                val toY = fromY + hintDr * cell
                canvas.drawLine(fromX, fromY, toX, toY, stroke)
            }
        }
    }

    /**
     * 棋子上的字。
     *
     * 竖将的宽度只有 1 格，写「竖将」会溢出，所以只留一个「将」。
     * 卒写「卒」—— 两个字在 1×1 里挤不下。
     */
    private fun labelOf(p: Klotski.Piece): String = when {
        p.id == Klotski.CAO -> "曹操"
        p.w == 2 && p.h == 1 -> "关羽"
        p.h == 2 -> "将"
        else -> "卒"
    }

    /** 字号按棋子的**短板**算，否则竖将在 1 格宽里会超出边界。 */
    private fun sizeOf(p: Klotski.Piece): Float = when {
        p.id == Klotski.CAO -> 0.40f
        p.w == 2 && p.h == 1 -> 0.36f   // 关羽：两字横排
        p.h == 2 -> 0.46f               // 竖将：一字
        else -> 0.50f                   // 卒：一字，格子小，得给足
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        if (cell <= 0f) return true
        val col = ((event.x - originX) / cell).toInt()
        val row = ((event.y - originY) / cell).toInt()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val p = g.at(row, col) ?: return true
                dragId = p.id
                downX = event.x
                downY = event.y
                startR = p.r
                startC = p.c
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragId < 0) return true
                val p = g.piece(dragId) ?: return true
                val dx = event.x - downX
                val dy = event.y - downY

                // **半格就挪一格**（注释里的承诺，之前实现却是 `(dx/cell).toInt()`
                // 向零截断 = 必须拖满一整格）。格宽 80dp 时拖一格要 8mm，
                // 手指很难拖准，表现为「施不动」。
                // 四舍五入到最近的整数格，0.5 格就跨过去。
                // 同时给一个 1.2 格的上限：一次性拖太远不该连跳多格，
                // 那 2×2 的曹操会一飞而过。
                fun stepsOf(d: Float): Int {
                    val raw = d / cell
                    val n = if (raw >= 0) ((raw + 0.5f).toInt()) else -((-raw + 0.5f).toInt())
                    return n.coerceIn(-1, 1)
                }

                // 只认主轴方向：斜着拖时，谁走得远就往谁那条轴上挪。
                val stepsX = stepsOf(dx)
                val stepsY = stepsOf(dy)

                var moved = false
                if (abs(dx) >= abs(dy)) {
                    // 一格一格挪，中途撞墙就停
                    while (stepsX != 0 && p.c != startC + stepsX) {
                        val step = if (stepsX > 0) 1 else -1
                        if (!g.move(p.id, 0, step)) break
                        moved = true
                    }
                } else {
                    while (stepsY != 0 && p.r != startR + stepsY) {
                        val step = if (stepsY > 0) 1 else -1
                        if (!g.move(p.id, step, 0)) break
                        moved = true
                    }
                }

                if (moved) {
                    // 起点跟着挪，否则下一帧会重复计算已走过的距离
                    downX = event.x
                    downY = event.y
                    startR = p.r
                    startC = p.c
                    onMoved?.invoke()
                    invalidate()
                    if (g.isSolved()) onSolved?.invoke()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragId = -1
                return true
            }
        }
        return true
    }

    private fun colorOf(p: Klotski.Piece): Int = when {
        p.id == Klotski.CAO -> CAO
        p.w == 2 -> WIDE      // 关羽：横长条
        p.h == 2 -> TALL      // 四个竖将
        else -> PAWN          // 卒
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF241F2B.toInt())

        // 三个兵种的块在深底上只有 2.96~3.31:1（曹操/横/竖），
        // 棋盘看不清时首先分不清的是“这块能不能挪”。提到 3.2 以上。
        val CAO: Int get() = if (Palette.dark) 0xFFCC3D2E.toInt() else 0xFFE34333.toInt()
        val WIDE: Int get() = if (Palette.dark) 0xFF297899.toInt() else 0xFF2E86AB.toInt()
        val TALL: Int get() = if (Palette.dark) 0xFF6A5AE3.toInt() else 0xFF7766FF.toInt()

        /**
         * 卒的底色。
         *
         * 原来是 0xFF4E4458，和底盘 0xFF241F2B 只差一点点亮度 ——
         * 在手机上就是"背景里的一块暗影"，用户看成了墙。
         * 现改成暖褐灰：和四个阵营的冷色调区分开，又明显亮于底盘。
         */
        val PAWN: Int get() = Palette.i(0xFF9C8AA8.toInt())

        val LABEL: Int get() = Palette.white   // 深色块上的白字，但块本身不跟主题走

        /** 棋子描边。用半透明白，任何底色上都能浮起来，不需要为每种棋配一个边色。 */
        const val EDGE = 0x40FFFFFF
        val EXIT: Int get() = Palette.i(0xFFEDC22E.toInt())

        /** 提示框和箭头的颜色。避开曹操的红和黄，免得看成一体的。 */
        val HINT_RING: Int get() = Palette.i(0xFF00C2D1.toInt())
    }
}
