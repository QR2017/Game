package com.qr2017.game.xiangqi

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
 * 中国象棋棋盘。9 列 × 10 行，棋子落在**交叉点**上。
 *
 * ## 颜色全部写死，不走主题映射
 *
 * 这是 0.1.28 那个"白棋变黑"的教训：
 * 棋盘是木色、棋子是米色、字是红/黑 —— 它们都是**实物**，
 * 不会因为界面换成浅色主题就变成别的颜色。
 * 走 [Palette.i] 反而会在浅色模式下把木色染成灰色，像块塑料。
 *
 * 只有页面背景、状态栏跟着主题走。
 *
 * ## 为什么棋子画圆圈不画方块
 *
 * 中国象棋就是圆子。方块会让人下意识以为是国际象棋。
 */
class XiangqiView(context: Context) : View(context) {

    var game: Xiangqi? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点了一个交叉点。 */
    var onTap: ((Int, Int) -> Unit)? = null

    var interactive = true

    /**
     * 联机时后手看的那一侧：整个棋盘转 180°，自己的子在自己这半边。
     *
     * **只改坐标映射，不改规则、不改 token** —— token 里永远是逻辑坐标
     * （红方在下那一套），这里在“画”和“点”两端各做一次镜像，规则层毫无感知。
     *
     * 文字（棋子字、楚河汉界）**不倒转**：无论哪方看，字都是正的。
     * 棋盘本身 180° 对称（横线贯通、九宫斜线对称、外框对称），只有
     * 楚河汉界两段文字要跟着换位，让它们落在自己方向的河两岸。
     */
    var flip = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 棋子文字各自朝本方：这个值指定**要转 180° 的那一家**（0 = 都不转）。
     *
     * 这不是「双人同屏才需要」的装饰，而是实物棋盘本来的样子 ——
     * 隔着一张桌子看过去，对面那排字就是倒的。所以人机档同样要转：
     * AI 那半边倒过来才对，两家字都正立反而像两张小盘拼在一起。
     *
     * 用「哪一家」而不是「屏幕上半边」表达：按行切的话，
     * 「对面那颗子过河跑到我这边」就会跟着变正，而实物上它仍然朝对面。
     *
     * 联机各看自己的手机，读对方棋子名是常态，倒过来只是增加负担，那边保持 0。
     */
    var awaySide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 双人同屏时「轮到哪一方」的边缘亮线。0 = 不画。
     *
     * 两人盯一块屏，顶部那行「轮到红方」很容易漏看 —— 尤其轮流低头看手机的时候。
     * 这条线贴着自己那半场的外沿，抬头就知道该谁动。
     */
    var turnSide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    /** 当前选中的棋子下标。 */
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
        // 9 列之间有 8 个格，10 行之间有 9 个格
        val cw = width.toFloat() / (Xiangqi.COLS - 1 + 1f)
        val ch = height.toFloat() / (Xiangqi.ROWS - 1 + 1f)
        cell = min(cw, ch)
        originX = (width - cell * (Xiangqi.COLS - 1)) / 2f
        originY = (height - cell * (Xiangqi.ROWS - 1)) / 2f
    }

    private fun px(c: Int) = originX + BoardFlip.col(c, Xiangqi.COLS, flip) * cell
    private fun py(r: Int) = originY + BoardFlip.row(r, Xiangqi.ROWS, flip) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()

        // 页面底色跟随主题（这一层不是"实物"）
        fill.color = Palette.p("#16151A")
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 棋盘木头底色 —— 写死
        val pad = cell * 0.45f
        fill.color = WOOD
        canvas.drawRect(
            originX - pad, originY - pad,
            originX + cell * (Xiangqi.COLS - 1) + pad,
            originY + cell * (Xiangqi.ROWS - 1) + pad,
            fill
        )

        drawGrid(canvas)
        drawRiver(canvas)

        // 可走落点提示（选中棋子后）
        val targets = if (selected >= 0 && !g.isOver) g.targetsFrom(selected) else IntArray(0)

        val radius = cell * 0.42f

        for (r in 0 until Xiangqi.ROWS) {
            for (c in 0 until Xiangqi.COLS) {
                val idx = r * Xiangqi.COLS + c
                val v = g.at(idx)

                if (targets.any { it == idx }) {
                    fill.color = if (v == 0) DOT_EMPTY else DOT_CAPTURE
                    canvas.drawCircle(px(c), py(r), cell * 0.12f, fill)
                }

                if (v == 0) continue

                val red = v > 0
                // 各自朝本方：坐在对面那一家的字倒过来。
                // 圆子本身对称，转了也看不出来，所以只包住文字那一段。
                // 这里不能用 `Xiangqi.sideOf(v)` —— 它是**实例方法**，
                // 只有 `Companion` 里的才能这样静态调用，否则编译期
                // `Unresolved reference`，本地静态检查看不出来。
                val spin = awaySide != 0 &&
                    (if (red) Xiangqi.RED else Xiangqi.BLACK) == awaySide
                if (spin) {
                    canvas.save()
                    canvas.rotate(180f, px(c), py(r))
                }

                // 棋子
                fill.color = PIECE_FILL
                canvas.drawCircle(px(c), py(r), radius, fill)

                line.color = if (red) RED_INK else BLACK_INK
                line.strokeWidth = max(1.5f, cell * 0.035f)
                canvas.drawCircle(px(c), py(r), radius, line)
                // 内圈，让棋子有厚度感
                canvas.drawCircle(px(c), py(r), radius * 0.84f, line)

                text.color = if (red) RED_INK else BLACK_INK
                text.textSize = radius * 1.15f
                canvas.drawText(
                    g.nameOf(v),
                    px(c),
                    py(r) - (text.descent() + text.ascent()) / 2f,
                    text
                )

                if (idx == selected) {
                    line.color = SELECT
                    line.strokeWidth = max(2.5f, cell * 0.06f)
                    canvas.drawCircle(px(c), py(r), radius + cell * 0.06f, line)
                }

                if (spin) canvas.restore()
            }
        }

        drawMark(canvas, lastFrom)
        drawMark(canvas, lastTo)
        drawTurnEdge(canvas)
    }

    /** 当前行棋方的边缘亮线（双人同屏用）。 */
    private fun drawTurnEdge(canvas: Canvas) {
        if (turnSide == 0 || cell <= 0f) return
        val top = turnSide < 0
        line.color = TURN_EDGE
        line.strokeWidth = max(3f, cell * 0.06f)
        val onTop = if (flip) !top else top
        val y = if (onTop) {
            originY - cell * 0.30f
        } else {
            originY + cell * (Xiangqi.ROWS - 1) + cell * 0.30f
        }
        canvas.drawLine(originX - cell * 0.30f, y, originX + cell * 8 + cell * 0.30f, y, line)
    }

    private fun drawGrid(canvas: Canvas) {
        line.color = GRID
        line.strokeWidth = max(1f, cell * 0.022f)

        // 横线：10 条，全宽
        for (r in 0 until Xiangqi.ROWS) {
            canvas.drawLine(px(0), py(r), px(8), py(r), line)
        }
        // 竖线：最左最右贯通，中间的留出楚河汉界
        for (c in 0 until Xiangqi.COLS) {
            if (c == 0 || c == 8) {
                canvas.drawLine(px(c), py(0), px(c), py(9), line)
            } else {
                canvas.drawLine(px(c), py(0), px(c), py(4), line)
                canvas.drawLine(px(c), py(5), px(c), py(9), line)
            }
        }

        // 九宫斜线
        canvas.drawLine(px(3), py(0), px(5), py(2), line)
        canvas.drawLine(px(5), py(0), px(3), py(2), line)
        canvas.drawLine(px(3), py(7), px(5), py(9), line)
        canvas.drawLine(px(5), py(7), px(3), py(9), line)

        // 外框加粗。**用未镜像的原点算矩形**：px(0)/py(0) 倒置后会跑到右下，
        // 而 Android 的 drawRect 不保证把 left>right 的矩形自动翻正，可能整块不画。
        line.strokeWidth = max(1.6f, cell * 0.04f)
        canvas.drawRect(
            originX, originY,
            originX + cell * (Xiangqi.COLS - 1),
            originY + cell * (Xiangqi.ROWS - 1),
            line
        )
    }

    private fun drawRiver(canvas: Canvas) {
        val cy = (py(4) + py(5)) / 2f
        text.color = GRID
        text.textSize = cell * 0.52f
        text.typeface = android.graphics.Typeface.DEFAULT
        // 楚河汉界两段文字：画在“逻辑”第 4/5 行之间那一带。
        // 倒置时 py 已经翻过，仍是同一条河，只是文字落在自己方向的上方/下方。
        val riverBase = (py(4) + py(5)) / 2f - (text.descent() + text.ascent()) / 2f
        canvas.drawText("楚　河", px(2), riverBase, text)
        canvas.drawText("漢　界", px(6), riverBase, text)
        text.typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private fun drawMark(canvas: Canvas, idx: Int) {
        if (idx < 0 || idx >= Xiangqi.CELLS) return
        val r = idx / Xiangqi.COLS
        val c = idx % Xiangqi.COLS
        line.color = LAST
        line.strokeWidth = max(2f, cell * 0.05f)
        val g = cell * 0.16f
        // 四个角的小折线，比整框更不像棋子
        canvas.drawLine(px(c) - g, py(r) - g, px(c) - g * 0.4f, py(r) - g, line)
        canvas.drawLine(px(c) - g, py(r) - g, px(c) - g, py(r) - g * 0.4f, line)
        canvas.drawLine(px(c) + g, py(r) - g, px(c) + g * 0.4f, py(r) - g, line)
        canvas.drawLine(px(c) + g, py(r) - g, px(c) + g, py(r) - g * 0.4f, line)
        canvas.drawLine(px(c) - g, py(r) + g, px(c) - g * 0.4f, py(r) + g, line)
        canvas.drawLine(px(c) - g, py(r) + g, px(c) - g, py(r) + g * 0.4f, line)
        canvas.drawLine(px(c) + g, py(r) + g, px(c) + g * 0.4f, py(r) + g, line)
        canvas.drawLine(px(c) + g, py(r) + g, px(c) + g, py(r) + g * 0.4f, line)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true

        // 落到最近的交叉点，容忍半个格子的误差 —— 交叉点比格子小得多，
        // 不给容差的话手指几乎点不中
        val c = Math.round((event.x - originX) / cell)
        val r = Math.round((event.y - originY) / cell)
        if (r !in 0 until Xiangqi.ROWS || c !in 0 until Xiangqi.COLS) return true

        // 点到的是“看起来”的格子，先确认落点够近（用同一套镜像坐标），
        // 再镜回逻辑坐标交给规则层。
        val dx = event.x - px(c)
        val dy = event.y - py(r)
        if (dx * dx + dy * dy > cell * cell * 0.3f) return true

        val lr = BoardFlip.row(r, Xiangqi.ROWS, flip)
        val lc = BoardFlip.col(c, Xiangqi.COLS, flip)
        onTap?.invoke(lr, lc)
        return true
    }

    private companion object {
        // 棋盘是"实物"，颜色一律写死，不过主题映射
        const val WOOD = 0xFFE3CB9C.toInt()
        const val GRID = 0xFF6B5333.toInt()
        const val PIECE_FILL = 0xFFF8EFDA.toInt()
        const val RED_INK = 0xFFAE2118.toInt()
        const val BLACK_INK = 0xFF1B1B1B.toInt()
        const val SELECT = 0xFFE8A33D.toInt()
        const val DOT_EMPTY = 0x8C2E7D5B.toInt()
        const val DOT_CAPTURE = 0x8CAE2118.toInt()
        const val LAST = 0xFFD97706.toInt()
        /** 双人同屏「该谁动」的边缘亮线。 */
        const val TURN_EDGE = 0xFFE8A33D.toInt()
    }
}
