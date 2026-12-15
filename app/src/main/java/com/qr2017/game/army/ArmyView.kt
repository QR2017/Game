package com.qr2017.game.army

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

import com.qr2017.game.net.BoardFlip

/**
 * 军棋棋盘。12 行 × 5 列，棋子落在**格子里**（不是交叉点）。
 *
 * ## 隐藏信息
 *
 * [mySide] 之外的棋子默认画成背面（只有阵营色，没有字）；
 * 交手翻明过的（[Army.revealed]）才露出兵种。这是军棋的核心玩法，
 * 不是"没画完"。单机时 AI 的子就是背面。
 *
 * ## 颜色写死
 *
 * 和象棋一样：棋盘木头色、红蓝子是实物，不跟主题走。
 */
class ArmyView(context: Context) : View(context) {

    var game: Army? = null
        set(v) { field = v; invalidate() }

    /** 点了一个格子（逻辑坐标下标）。 */
    var onTap: ((Int) -> Unit)? = null

    var interactive = true

    /** 我这一方（[Army.RED] / [Army.BLUE]）。决定哪些子露字、哪些画背面。 */
    var mySide = Army.RED
        set(v) { if (field != v) { field = v; invalidate() } }

    /** 联机后手：整个棋盘转 180°，自己的半场在屏幕下方。 */
    var flip = false
        set(v) { if (field != v) { field = v; invalidate() } }

    var selected = -1
        private set

    /**
     * 双人同屏时把双方棋子全画成明的。
     *
     * 隐藏信息靠「各自一块屏幕、互相看不到」才成立；两个人盯着同一块屏幕时，
     * 背面对谁都没有意义，只会让人不知道自己刚吃掉了什么。
     */
    var revealAll = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 棋子文字各自朝本方：这个值指定**要转 180° 的那一家**（0 = 都不转）。
     *
     * 军棋是隔着棋盘打的，实物上各家的字对自己是正着的 —— 也就是说
     * 对面（AI）那半边的字本来就是倒的。所以人机档也要转，否则两边都正立，
     * 看着像把两张小棋盘拼在了一起。
     *
     * 要和 [revealAll] 分开判：全明只代表「看得见兵种」，不代表朝向。
     *
     * 联机各看自己的手机，两边都是正的，那边保持 0。
     */
    var awaySide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 双人同屏时「轮到哪一方」的边缘亮线。0 = 不画。
     *
     * 军棋布阵和走子都要看「现在该谁」，而顶部小字两人共用一块屏时极易漏看。
     */
    var turnSide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 布阵时玩家摆了一颗 / 收了一颗之后回调。
     *
     * 布阵抽屉上「还剩几颗」必须跟着变，而点棋盘这件事发生在 View 内部 ——
     * 没有这个回调，抽屉只能等下一次整页刷新才更新，看着像「点了没反应」。
     */
    var onSetupChanged: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    private var lastFrom = -1
    private var lastTo = -1

    fun markLast(from: Int, to: Int) {
        lastFrom = from; lastTo = to; invalidate()
    }

    fun clearLast() {
        lastFrom = -1; lastTo = -1; invalidate()
    }

    fun select(i: Int) {
        selected = i; invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutGrid() {
        val cw = width.toFloat() / Army.COLS
        val ch = height.toFloat() / Army.ROWS
        cell = min(cw, ch)
        originX = (width - cell * Army.COLS) / 2f
        originY = (height - cell * Army.ROWS) / 2f
    }

    private fun gx(c: Int) = originX + BoardFlip.col(c, Army.COLS, flip) * cell
    private fun gy(r: Int) = originY + BoardFlip.row(r, Army.ROWS, flip) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        layoutGrid()

        fill.color = Palette.p("#16151A")
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        val g = game

        // 棋盘底
        val pad = cell * 0.06f
        fill.color = WOOD
        canvas.drawRect(
            originX - pad, originY - pad,
            originX + cell * Army.COLS + pad, originY + cell * Army.ROWS + pad, fill
        )

        // 每格
        line.color = GRID
        line.strokeWidth = max(1f, cell * 0.02f)
        for (r in 0 until Army.ROWS) {
            for (c in 0 until Army.COLS) {
                val l = gx(c) + pad
                val t = gy(r) + pad
                val rr = RectF(l, t, l + cell - pad * 2, t + cell - pad * 2)
                fill.color = if (Army.isCamp(r, c)) CAMP_FILL else CELL_FILL
                canvas.drawRoundRect(rr, cell * 0.1f, cell * 0.1f, fill)
                canvas.drawRoundRect(rr, cell * 0.1f, cell * 0.1f, line)
                if (Army.isCamp(r, c)) {
                    // 行营画 X
                    canvas.drawLine(rr.left, rr.top, rr.right, rr.bottom, line)
                    canvas.drawLine(rr.right, rr.top, rr.left, rr.bottom, line)
                }
                if (Army.isHq(r, c)) {
                    // 大本营画内框
                    canvas.drawRoundRect(
                        RectF(rr.left + cell * 0.12f, rr.top + cell * 0.12f,
                            rr.right - cell * 0.12f, rr.bottom - cell * 0.12f),
                        cell * 0.08f, cell * 0.08f, line
                    )
                }
            }
        }

        drawRails(canvas)

        if (g == null) return

        val targets = if (selected >= 0 && !g.isOver && !g.inSetup) g.legalTargets(selected) else emptyList()

        for (r in 0 until Army.ROWS) {
            for (c in 0 until Army.COLS) {
                val idx = Army.idx(r, c)
                val v = g.at(idx)

                if (idx in targets) {
                    fill.color = if (v == 0) DOT_EMPTY else DOT_CAPTURE
                    canvas.drawCircle(gx(c) + cell / 2f, gy(r) + cell / 2f, cell * 0.13f, fill)
                }

                if (v == 0) continue
                drawPiece(canvas, g, idx, r, c, v)
            }
        }

        markCell(canvas, lastFrom)
        markCell(canvas, lastTo)
        drawTurnEdge(canvas)
    }

    private fun drawPiece(canvas: Canvas, g: Army, idx: Int, r: Int, c: Int, v: Int) {
        val side = Army.sideOf(v)
        val mine = side == mySide
        val known = mine || revealAll || idx in g.revealed

        val l = gx(c) + cell * 0.10f
        val t = gy(r) + cell * 0.10f
        val box = RectF(l, t, l + cell * 0.8f, t + cell * 0.8f)

        // 双人同屏：蓝方的字转 180°，朝向上方那位玩家。
        // 背面画的是圆点，圆点对称、转不转一样，所以只包字，不包底框。
        fill.color = if (side == Army.RED) RED_FILL else BLUE_FILL
        canvas.drawRoundRect(box, cell * 0.12f, cell * 0.12f, fill)

        line.color = if (side == Army.RED) RED_INK else BLUE_INK
        line.strokeWidth = max(1.4f, cell * 0.035f)
        canvas.drawRoundRect(box, cell * 0.12f, cell * 0.12f, line)

        text.color = if (side == Army.RED) RED_INK else BLUE_INK
        if (known) {
            val spin = awaySide != 0 && side == awaySide
            if (spin) {
                canvas.save()
                canvas.rotate(180f, box.centerX(), box.centerY())
            }
            text.textSize = cell * 0.46f
            val s = Army.shortNameOf(Army.typeOf(v))
            val cy = box.centerY() - (text.descent() + text.ascent()) / 2f
            canvas.drawText(s, box.centerX(), cy, text)
            if (spin) canvas.restore()
        } else {
            // 背面：一个阵营色的圆点，不透露任何兵种信息
            fill.color = if (side == Army.RED) RED_INK else BLUE_INK
            canvas.drawCircle(box.centerX(), box.centerY(), cell * 0.13f, fill)
        }

        if (idx == selected) {
            line.color = SELECT
            line.strokeWidth = max(2.5f, cell * 0.06f)
            canvas.drawRoundRect(
                RectF(box.left - cell * 0.06f, box.top - cell * 0.06f,
                    box.right + cell * 0.06f, box.bottom + cell * 0.06f),
                cell * 0.14f, cell * 0.14f, line
            )
        }
    }

    /** 当前行棋方的边缘亮线（双人同屏用）。 */
    private fun drawTurnEdge(canvas: Canvas) {
        if (turnSide == 0 || cell <= 0f) return
        val top = turnSide < 0
        line.color = TURN_EDGE
        line.strokeWidth = max(3f, cell * 0.07f)
        val onTop = if (flip) !top else top
        val y = if (onTop) originY - cell * 0.02f else originY + cell * Army.ROWS + cell * 0.02f
        canvas.drawLine(originX, y, originX + cell * Army.COLS, y, line)
    }

    /** 铁路：把相邻的铁路格用粗线连起来，一眼看出哪条线能长驱直入。 */
    private fun drawRails(canvas: Canvas) {
        line.color = RAIL
        line.strokeWidth = max(2.5f, cell * 0.09f)
        for (r in 0 until Army.ROWS) {
            for (c in 0 until Army.COLS) {
                if (!Army.isRail(r, c)) continue
                val cx = gx(c) + cell / 2f
                val cy = gy(r) + cell / 2f
                if (c + 1 < Army.COLS && Army.isRail(r, c + 1)) {
                    canvas.drawLine(cx, cy, gx(c + 1) + cell / 2f, cy, line)
                }
                if (r + 1 < Army.ROWS && Army.isRail(r + 1, c)) {
                    canvas.drawLine(cx, cy, cx, gy(r + 1) + cell / 2f, line)
                }
            }
        }
    }

    private fun markCell(canvas: Canvas, idx: Int) {
        if (idx < 0 || idx >= Army.CELLS) return
        val r = Army.row(idx); val c = Army.col(idx)
        line.color = LAST
        line.strokeWidth = max(2f, cell * 0.05f)
        val l = gx(c) + cell * 0.06f
        val t = gy(r) + cell * 0.06f
        canvas.drawRect(l, t, l + cell * 0.88f, t + cell * 0.88f, line)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until Army.ROWS || c !in 0 until Army.COLS) return true

        val lr = BoardFlip.row(r, Army.ROWS, flip)
        val lc = BoardFlip.col(c, Army.COLS, flip)
        onTap?.invoke(Army.idx(lr, lc))
        return true
    }

    private companion object {
        const val WOOD = 0xFFDCC49A.toInt()
        const val GRID = 0xFF7A6142.toInt()
        const val CELL_FILL = 0xFFF3E7CE.toInt()
        const val CAMP_FILL = 0xFFE6D4B0.toInt()
        const val RAIL = 0xFF8A6E48.toInt()
        const val RED_FILL = 0xFFF6DDD6.toInt()
        const val RED_INK = 0xFFAE2118.toInt()
        const val BLUE_FILL = 0xFFD9E2F2.toInt()
        const val BLUE_INK = 0xFF1D3E7A.toInt()
        const val SELECT = 0xFFE8A33D.toInt()
        const val DOT_EMPTY = 0x8C2E7D5B.toInt()
        const val DOT_CAPTURE = 0x8CAE2118.toInt()
        const val LAST = 0xFFD97706.toInt()
        /** 双人同屏「该谁动」的边缘亮线。 */
        const val TURN_EDGE = 0xFFE8A33D.toInt()
    }
}
