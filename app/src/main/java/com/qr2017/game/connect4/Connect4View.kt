package com.qr2017.game.connect4

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 四子棋棋盘。
 *
 * 画成「蓝色底板 + 圆形镂空格子 + 棋子」，这是四子棋的标准样子 ——
 * 换成方格会让人以为是围棋或五子棋。
 *
 * 触摸先点列、再落子。**不做手势滑动**：7 列本来就很宽，
 * 精确点一列不困难，而"滑动落子"很容易误触到隔壁列。
 */
class Connect4View(context: Context) : View(context) {

    var game: Connect4? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点中某一列。 */
    var onPick: ((Int) -> Unit)? = null

    var interactive = true

    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val holePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    /** 手指悬停/按下所在的列，用来画"将要落在这里"的幽灵棋子。 */
    private var hoverCol = -1

    var lastR = -1
        private set
    var lastC = -1
        private set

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

    private fun layoutGrid() {
        val g = game ?: return
        // 底板按列宽算，整体居中
        cell = min(width.toFloat() / g.cols, height.toFloat() / (g.rows + 0.6f))
        originX = (width - cell * g.cols) / 2f
        originY = (height - cell * g.rows) / 2f
    }

    private fun cx(c: Int) = originX + c * cell + cell / 2f
    private fun cy(r: Int) = originY + r * cell + cell / 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()

        // 蓝色底板
        boardPaint.color = BOARD_BLUE
        rect.set(originX, originY, originX + cell * g.cols, originY + cell * g.rows)
        canvas.drawRoundRect(rect, cell * 0.18f, cell * 0.18f, boardPaint)

        val r = cell * 0.38f

        // 幽灵棋子：按下时就预览落点，避免"点了才发现下错列"
        if (interactive && hoverCol >= 0 && !g.columnFull(hoverCol) && !g.isOver) {
            val lr = g.landingRow(hoverCol)
            if (lr >= 0) {
                ghostPaint.color = if (g.turn == Connect4.RED) GHOST_RED else GHOST_YELLOW
                canvas.drawCircle(cx(hoverCol), cy(lr), r, ghostPaint)
            }
        }

        for (rr in 0 until g.rows) {
            for (cc in 0 until g.cols) {
                val v = g.at(rr, cc)
                holePaint.color = HOLE
                canvas.drawCircle(cx(cc), cy(rr), r, holePaint)
                if (v == Connect4.EMPTY) continue
                discPaint.color = if (v == Connect4.RED) DISC_RED else DISC_YELLOW
                canvas.drawCircle(cx(cc), cy(rr), r * 0.88f, discPaint)
            }
        }

        // 最后一手：中间一个白点
        if (lastR in 0 until g.rows && lastC in 0 until g.cols) {
            discPaint.color = LAST_DOT
            canvas.drawCircle(cx(lastC), cy(lastR), r * 0.22f, discPaint)
        }

        // 连四高亮
        if (g.winner != Connect4.EMPTY) {
            winLine(g, g.winner)?.let { cells ->
                path.reset()
                for ((i, pos) in cells.withIndex()) {
                    val (rr, cc) = pos
                    if (i == 0) path.moveTo(cx(cc), cy(rr)) else path.lineTo(cx(cc), cy(rr))
                }
                ghostPaint.color = WIN_LINE
                ghostPaint.style = Paint.Style.STROKE
                ghostPaint.strokeWidth = cell * 0.13f
                ghostPaint.strokeCap = Paint.Cap.ROUND
                canvas.drawPath(path, ghostPaint)
                ghostPaint.style = Paint.Style.FILL
            }
        }
    }

    /** 找出连上的那四个（只用于画高亮，胜负在规则层已经定了）。 */
    private fun winLine(g: Connect4, who: Int): List<Pair<Int, Int>>? {
        val dirs = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
        for (r in 0 until g.rows) {
            for (c in 0 until g.cols) {
                if (g.at(r, c) != who) continue
                for ((dr, dc) in dirs) {
                    if (g.at(r - dr, c - dc) == who) continue
                    val cells = ArrayList<Pair<Int, Int>>()
                    var rr = r
                    var cc = c
                    while (g.at(rr, cc) == who) {
                        cells.add(rr to cc)
                        rr += dr
                        cc += dc
                    }
                    if (cells.size >= Connect4.WIN) return cells
                }
            }
        }
        return null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        if (cell <= 0f) return true

        val c = ((event.x - originX) / cell).toInt()
        val inRange = c in 0 until g.cols

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!interactive || g.isOver) return true
                hoverCol = if (inRange) c else -1
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!interactive || g.isOver) return true
                // 手指拖动时跟着换预览列 —— 7 列够宽，划过去选列比抬手再点快
                val nc = if (inRange) c else -1
                if (nc != hoverCol) {
                    hoverCol = nc
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val had = hoverCol
                hoverCol = -1
                invalidate()
                if (!interactive || g.isOver || !inRange) return true
                // 抬手位置优先；抬手滑出去了就用按下时的列
                val target = if (had == c) c else if (had >= 0) c else -1
                if (target >= 0) onPick?.invoke(target)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                hoverCol = -1
                invalidate()
                return true
            }
        }
        return true
    }

    private companion object {
        // 蓝色底板。原来是 #1F4E79，和洞的 #14161C 只差 2.09:1 ——
        // 洞几乎看不出是洞，整块就是一片深蓝。提亮一档到 3.19:1。
        val BOARD_BLUE: Int get() = if (Palette.dark) 0xFF2A6BA0.toInt() else 0xFF7FB2D6.toInt()
        val HOLE: Int get() = Palette.i(0xFF14161C.toInt())

        // 红子原来 #E2453C 压在底盘上 2.12:1，偏暗。
        // 但子坐进洞后对着洞是 4.4:1，所以只需提亮一点应付「幽灵预览」和「棋子压盘」。
        val DISC_RED: Int get() = if (Palette.dark) 0xFFFF5A50.toInt() else 0xFFE2453C.toInt()
        val DISC_YELLOW: Int get() = Palette.i(0xFFF2C230.toInt())
        val GHOST_RED = 0x55E2453C
        val GHOST_YELLOW = 0x55F2C230
        val LAST_DOT: Int get() = Palette.i(0xCCFFFFFF.toInt())
        val WIN_LINE: Int get() = Palette.i(0xCCFFFFFF.toInt())
    }
}
