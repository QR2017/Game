package com.qr2017.game.banqi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import com.qr2017.game.net.BoardFlip
import kotlin.math.max
import kotlin.math.min

/**
 * 暗棋棋盘。4 行 × 8 列，棋子落在**格子里**（和军棋一样，不是交叉点）。
 *
 * ## 三态绘制
 *
 * - **暗子**：一块扣着的木牌，什么都没有 —— 连红黑都不透露。
 *   这一点和军棋不同：军棋的背面还有阵营色（那边阵地在哪是摆好的），
 *   暗棋连归属都是未知，画阵营色等于给提示。
 * - **明子**：红/黑字，木牌底色。
 * - **空格**：木纹棋盘底。
 *
 * ## 颜色写死
 *
 * 象棋/军棋都这么处理：棋盘和棋子在真实世界里是木头和石头，
 * 它们不该跟着 App 主题变。深色模式下棋盘仍然是木色的。
 */
class BanqiView(context: Context) : View(context) {

    var game: Banqi? = null
        set(v) { field = v; invalidate() }

    /** 点了一格（逻辑下标）。 */
    var onTap: ((Int) -> Unit)? = null

    var interactive = true

    /** 联机后手：整盘转 180°。暗棋双方没有各自半场，但翻过来更像面对面。 */
    var flip = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 棋子文字各自朝本方：这个值指定**要转 180° 的那一家**（0 = 都不转）。
     *
     * 暗棋虽然红黑混在一整张盘上，但归属是「红归一家、黑归另一家」，
     * 按颜色转正好对上「各家的子朝自己」这条实物棋常识 ——
     * 隔桌看过去，对面那家的字本来就是倒的。人机档同样如此。
     *
     * 联机各看自己的手机，两边都是正的，那边保持 0。
     */
    var awaySide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 双人同屏时「轮到哪一方」的边缘亮线。0 = 不画。
     *
     * 暗棋轮流翻子/走子，两人共用一块屏时最容易搞混该谁动 ——
     * 尤其一方刚翻出一颗子之后。
     */
    var turnSide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    var selected = -1
        private set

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

    /** 上一手标记。Activity 存档时要一起存，所以是公开的。 */
    var lastFrom = -1
    var lastTo = -1

    /** 刚翻开的那一格，闪一下让玩家注意到（翻子是这个游戏的高光时刻）。 */
    private var flashAt = -1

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

    fun select(i: Int) {
        selected = i
        invalidate()
    }

    fun flash(i: Int) {
        flashAt = i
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
        // 4×8 是扁的：按格子正方形来算，多余的空间留白
        val cw = width.toFloat() / Banqi.COLS
        val ch = height.toFloat() / Banqi.ROWS
        cell = min(cw, ch)
        originX = (width - cell * Banqi.COLS) / 2f
        originY = (height - cell * Banqi.ROWS) / 2f
    }

    private fun gx(c: Int) = originX + BoardFlip.col(c, Banqi.COLS, flip) * cell
    private fun gy(r: Int) = originY + BoardFlip.row(r, Banqi.ROWS, flip) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        layoutGrid()

        fill.color = Palette.p("#16151A")
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        val g = game

        val pad = cell * 0.05f
        fill.color = WOOD
        canvas.drawRect(
            originX - pad, originY - pad,
            originX + cell * Banqi.COLS + pad, originY + cell * Banqi.ROWS + pad, fill
        )

        line.color = GRID
        line.strokeWidth = max(1f, cell * 0.02f)
        for (r in 0 until Banqi.ROWS) {
            for (c in 0 until Banqi.COLS) {
                val rr = cellRect(r, c, pad)
                canvas.drawRoundRect(rr, cell * 0.08f, cell * 0.08f, line)
            }
        }

        if (g == null) return

        // 选中一颗子时，把它所有能去的格子点亮
        val targets = if (selected >= 0 && !g.isOver) targetsOf(g, selected) else emptySet()

        for (r in 0 until Banqi.ROWS) {
            for (c in 0 until Banqi.COLS) {
                val idx = Banqi.idx(r, c)
                if (idx in targets) {
                    val onPiece = g.at(idx) != 0
                    fill.color = if (onPiece) DOT_CAPTURE else DOT_EMPTY
                    canvas.drawCircle(
                        gx(c) + cell / 2f, gy(r) + cell / 2f, cell * 0.12f, fill
                    )
                }
                val v = g.at(idx)
                if (v == Banqi.EMPTY) continue
                drawPiece(canvas, g, idx, r, c, v)
            }
        }

        markCell(canvas, lastFrom)
        markCell(canvas, lastTo)
        drawTurnEdge(canvas)
    }

    /** 当前行棋方的边缘亮线（双人同屏用）。 */
    private fun drawTurnEdge(canvas: Canvas) {
        if (turnSide == 0 || cell <= 0f) return
        val top = turnSide < 0
        line.color = TURN_EDGE
        line.strokeWidth = max(3f, cell * 0.07f)
        val onTop = if (flip) !top else top
        val y = if (onTop) originY - cell * 0.07f else originY + cell * Banqi.ROWS + cell * 0.07f
        canvas.drawLine(originX, y, originX + cell * Banqi.COLS, y, line)
    }

    /** [from] 这颗子所有合法的落点。只用于画提示点，合法性仍以规则层为准。 */
    private fun targetsOf(g: Banqi, from: Int): Set<Int> {
        val out = HashSet<Int>()
        g.legalActions(g.turn).forEach { a ->
            if (!g.actionIsFlip(a) && g.fromOf(a) == from) out.add(g.toOf(a))
        }
        return out
    }

    private fun cellRect(r: Int, c: Int, pad: Float): RectF {
        val l = gx(c) + pad
        val t = gy(r) + pad
        return RectF(l, t, l + cell - pad * 2, t + cell - pad * 2)
    }

    private fun drawPiece(canvas: Canvas, g: Banqi, idx: Int, r: Int, c: Int, v: Int) {
        val box = cellRect(r, c, cell * 0.10f)
        val rad = cell * 0.10f

        if (g.isHidden(idx)) {
            // 扣着的牌：连红黑都不给看。统一一种木头背面。
            fill.color = BACK_FILL
            canvas.drawRoundRect(box, rad, rad, fill)
            line.color = BACK_INK
            line.strokeWidth = max(1.2f, cell * 0.028f)
            canvas.drawRoundRect(box, rad, rad, line)
            // 背面花纹：一个空心圈，够区分"有子"，又不透露任何信息
            line.color = BACK_MARK
            line.strokeWidth = max(1.2f, cell * 0.025f)
            canvas.drawCircle(
                box.centerX(), box.centerY(), cell * 0.20f, line
            )
            if (idx == flashAt) {
                line.color = FLASH
                line.strokeWidth = max(2f, cell * 0.05f)
                canvas.drawRoundRect(box, rad, rad, line)
            }
            return
        }

        val red = Banqi.colorOf(v) == Banqi.RED
        fill.color = if (red) RED_FILL else BLACK_FILL
        canvas.drawRoundRect(box, rad, rad, fill)
        line.color = if (red) RED_INK else BLACK_INK
        line.strokeWidth = max(1.2f, cell * 0.030f)
        canvas.drawRoundRect(box, rad, rad, line)

        text.color = if (red) RED_INK else BLACK_INK
        text.textSize = cell * 0.46f
        val s = Banqi.charOf(Banqi.rankOf(v), Banqi.colorOf(v))
        val cy = box.centerY() - (text.descent() + text.ascent()) / 2f
        // 各自朝本方：只转 awaySide 那一家的字。
        // 牌框和选中框是对称的，转不转一样，所以只包住字。
        val spin = awaySide != 0 && Banqi.colorOf(v) == awaySide
        if (spin) {
            canvas.save()
            canvas.rotate(180f, box.centerX(), box.centerY())
        }
        canvas.drawText(s, box.centerX(), cy, text)
        if (spin) canvas.restore()

        if (idx == selected) {
            line.color = SELECT
            line.strokeWidth = max(2.5f, cell * 0.06f)
            canvas.drawRoundRect(
                RectF(
                    box.left - cell * 0.05f, box.top - cell * 0.05f,
                    box.right + cell * 0.05f, box.bottom + cell * 0.05f
                ), cell * 0.12f, cell * 0.12f, line
            )
        }
    }

    private fun markCell(canvas: Canvas, idx: Int) {
        if (idx < 0 || idx >= Banqi.CELLS) return
        val r = Banqi.row(idx)
        val c = Banqi.col(idx)
        line.color = LAST
        line.strokeWidth = max(2f, cell * 0.045f)
        canvas.drawRect(cellRect(r, c, cell * 0.05f), line)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until Banqi.ROWS || c !in 0 until Banqi.COLS) return true

        val lr = BoardFlip.row(r, Banqi.ROWS, flip)
        val lc = BoardFlip.col(c, Banqi.COLS, flip)
        onTap?.invoke(Banqi.idx(lr, lc))
        return true
    }

    private companion object {
        /** 这些是"棋盘与棋子"，跟主题无关，所以不走 Palette。 */
        const val WOOD = 0xFFE3CFA8.toInt()
        const val GRID = 0xFFA98A5F.toInt()

        const val BACK_FILL = 0xFFB08850.toInt()
        const val BACK_INK = 0xFF7A5B32.toInt()
        const val BACK_MARK = 0xFF96723F.toInt()

        const val RED_FILL = 0xFFF6DDD6.toInt()
        const val RED_INK = 0xFFAE2118.toInt()
        const val BLACK_FILL = 0xFFE9E6E0.toInt()
        const val BLACK_INK = 0xFF23232A.toInt()

        const val SELECT = 0xFFE8A33D.toInt()
        const val FLASH = 0xFFEDC22E.toInt()
        const val DOT_EMPTY = 0x8C2E7D5B.toInt()
        const val DOT_CAPTURE = 0x8CAE2118.toInt()
        const val LAST = 0xFFD97706.toInt()
        /** 双人同屏「该谁动」的边缘亮线。 */
        const val TURN_EDGE = 0xFFE8A33D.toInt()
    }
}
