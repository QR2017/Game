package com.qr2017.game.chess

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

import com.qr2017.game.net.BoardFlip

/**
 * 国际象棋棋盘。8×8，棋子占格子（不是交叉点）。
 *
 * ## 颜色全部写死
 *
 * 浅格米色、深格褐色、白子白底黑字、黑子黑底白字 —— 都是**实物**。
 * 这是 0.1.28「白棋变黑」的教训：只有页面背景跟主题走，
 * 棋盘棋子本身不参与映射。
 *
 * ## 为什么用汉字不用 ♔♕♖
 *
 * Unicode 棋子符号在部分机型会被当成 emoji 渲染成彩色图标，
 * 大小和基线都不受控，深浅主题下也无法统一。
 * 汉字走系统字体，大小可控，而且和中国象棋那一版的观感一致。
 */
class ChessView(context: Context) : View(context) {

    var game: Chess? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点了一格。 */
    var onTap: ((Int, Int) -> Unit)? = null

    var interactive = true

    /** 联机后手视角：整盘 180° 旋转，白/黑底线都在自己这侧。棋子字仍正立。 */
    var flip = false
        set(v) { if (field != v) { field = v; selected = -1; invalidate() } }

    /**
     * 棋子文字各自朝本方：这个值指定**要转 180° 的那一家**（0 = 都不转）。
     *
     * 这不是「双人同屏才需要」的装饰，而是实物棋盘本来的样子 ——
     * 隔着一张桌子看过去，对面那排字就是倒的。所以人机档同样要转：
     * AI 那半边倒过来才对，两家字都正立反而像两张小盘拼在一起。
     *
     * 用「哪一家」而不是「屏幕上半边」表达：按行切的话，
     * 「对面那颗子跑到我这边」就会跟着变正，而实物上它仍然朝对面。
     *
     * 联机各看自己的手机，读对方棋子名是常态，倒过来只是增加负担，那边保持 0。
     */
    var awaySide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 双人同屏时高亮「轮到哪一方」：在本方那一侧的棋盘外沿画一条亮线。
     *
     * 两个人盯着一块屏幕，光看顶部的「轮到白方」很容易漏 ——
     * 尤其轮流低头看手机的时候。这条线贴着自己那半场，
     * 抬头就知道现在该谁动。
     */
    var turnSide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    var selected = -1
        private set

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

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
        // 棋盘是正方形：取能放下的最大边长
        cell = min(width.toFloat(), height.toFloat()) / Chess.COLS
        originX = (width - cell * Chess.COLS) / 2f
        originY = (height - cell * Chess.ROWS) / 2f
    }

    private fun px(c: Int) = originX + BoardFlip.col(c, Chess.COLS, flip) * cell
    private fun py(r: Int) = originY + BoardFlip.row(r, Chess.ROWS, flip) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()

        // 页面底色跟随主题
        fill.color = Palette.p("#16151A")
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 棋盘格 + 边框阴影
        fill.color = BORDER
        canvas.drawRect(
            originX - cell * 0.10f, originY - cell * 0.10f,
            originX + cell * Chess.COLS + cell * 0.10f,
            originY + cell * Chess.ROWS + cell * 0.10f,
            fill
        )

        for (r in 0 until Chess.ROWS) {
            for (c in 0 until Chess.COLS) {
                fill.color = if ((r + c) % 2 == 0) LIGHT_SQ else DARK_SQ
                canvas.drawRect(px(c), py(r), px(c) + cell, py(r) + cell, fill)
            }
        }

        // 可走落点
        val targets =
            if (selected >= 0 && !g.isOver) g.targetsFrom(selected).toSet() else emptySet<Int>()

        for (r in 0 until Chess.ROWS) {
            for (c in 0 until Chess.COLS) {
                val idx = r * Chess.COLS + c
                val v = g.at(idx)
                val cx = px(c) + cell / 2f
                val cy = py(r) + cell / 2f

                if (idx in targets) {
                    if (v == 0) {
                        // 空位画小圆点
                        fill.color = DOT_EMPTY
                        canvas.drawCircle(cx, cy, cell * 0.14f, fill)
                    } else {
                        // 能吃子画一圈红框
                        line.color = DOT_CAPTURE
                        line.strokeWidth = max(2.5f, cell * 0.06f)
                        canvas.drawRect(
                            px(c) + cell * 0.06f, py(r) + cell * 0.06f,
                            px(c) + cell * 0.94f, py(r) + cell * 0.94f,
                            line
                        )
                    }
                }

                if (idx == selected) {
                    line.color = SELECT
                    line.strokeWidth = max(2.5f, cell * 0.07f)
                    canvas.drawRect(
                        px(c) + cell * 0.04f, py(r) + cell * 0.04f,
                        px(c) + cell * 0.96f, py(r) + cell * 0.96f,
                        line
                    )
                }

                if (v == 0) continue

                // 棋子：白子白底、黑子黑底，都是为了在两种格子上都能看清
                val white = v > 0
                // 各自朝本方：坐在对面那一家的字倒过来。
                // 这里不能用 `Chess.sideOf(v)` —— 它是**实例方法**，
                // 只有 `Companion` 里的才能这样静态调用，否则编译期
                // `Unresolved reference`，本地静态检查看不出来。
                val spin = awaySide != 0 &&
                    (if (white) Chess.WHITE else Chess.BLACK) == awaySide
                if (spin) {
                    canvas.save()
                    canvas.rotate(180f, cx, cy)
                }
                val rad = cell * 0.38f
                fill.color = if (white) PIECE_WHITE else PIECE_BLACK
                canvas.drawCircle(cx, cy, rad, fill)
                line.color = if (white) WHITE_EDGE else BLACK_EDGE
                line.strokeWidth = max(1.2f, cell * 0.03f)
                canvas.drawCircle(cx, cy, rad, line)

                text.color = if (white) INK_ON_WHITE else INK_ON_BLACK
                text.textSize = rad * 1.28f
                canvas.drawText(
                    g.nameOf(v),
                    cx,
                    cy - (text.descent() + text.ascent()) / 2f,
                    text
                )
                if (spin) canvas.restore()
            }
        }

        // 上一步：起点终点各铺一层半透明，比画框更不挡子
        markCell(canvas, lastFrom)
        markCell(canvas, lastTo)
        drawTurnEdge(canvas)
    }

    /**
     * 当前行棋方的边缘亮线。
     *
     * 只画棋盘外侧一条 3dp 的线，不进棋盘内部 —— 棋盘里每一格都很宝贵，
     * 盖任何东西都会影响看清棋子。
     */
    private fun drawTurnEdge(canvas: Canvas) {
        if (turnSide == 0 || cell <= 0f) return
        val top = turnSide < 0
        line.color = TURN_EDGE
        line.strokeWidth = max(3f, cell * 0.07f)
        // 逻辑第 0 行在屏幕上方（flip 时为下方），据此决定贴哪一边
        val onTop = if (flip) !top else top
        val y = if (onTop) originY - cell * 0.16f else originY + cell * Chess.ROWS + cell * 0.16f
        canvas.drawLine(originX, y, originX + cell * Chess.COLS, y, line)
    }

    private fun markCell(canvas: Canvas, idx: Int) {
        if (idx < 0 || idx >= Chess.CELLS) return
        val r = idx / Chess.COLS
        val c = idx % Chess.COLS
        fill.color = LAST
        canvas.drawRect(px(c), py(r), px(c) + cell, py(r) + cell, fill)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until Chess.ROWS || c !in 0 until Chess.COLS) return true
        // 落在棋盘外那圈边距上也拒绝
        if (event.x < originX || event.y < originY) return true

        val lr = BoardFlip.row(r, Chess.ROWS, flip)
        val lc = BoardFlip.col(c, Chess.COLS, flip)
        onTap?.invoke(lr, lc)
        return true
    }

    private companion object {
        // 棋盘是"实物"，颜色写死，不过主题映射
        const val LIGHT_SQ = 0xFFE9DFC8.toInt()
        const val DARK_SQ = 0xFF9C7B52.toInt()
        const val BORDER = 0xFF5C4429.toInt()
        const val PIECE_WHITE = 0xFFFDFBF4.toInt()
        const val PIECE_BLACK = 0xFF2B2B2B.toInt()
        const val WHITE_EDGE = 0xFF8A7D63.toInt()
        const val BLACK_EDGE = 0xFF000000.toInt()
        const val INK_ON_WHITE = 0xFF1B1B1B.toInt()
        const val INK_ON_BLACK = 0xFFF6F2E8.toInt()
        const val SELECT = 0xFFE8A33D.toInt()
        const val DOT_EMPTY = 0x8C2E7D5B.toInt()
        const val DOT_CAPTURE = 0x8CAE2118.toInt()
        const val LAST = 0x33E8A33D
        /** 当前行棋方的指示线。金色，和「上一步」的标记区分开。 */
        const val TURN_EDGE = 0xFFE8A33D.toInt()
    }
}
