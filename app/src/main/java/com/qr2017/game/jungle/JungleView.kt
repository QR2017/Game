package com.qr2017.game.jungle

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

import com.qr2017.game.net.BoardFlip

/**
 * 斗兽棋棋盘。7 列 × 9 行。
 *
 * 棋盘上**必须画出三样地形**，否则新手完全不知道规则：
 * - 水域（蓝）：只有鼠能进
 * - 陷阱（暗红）：走进去就被秒
 * - 兽穴（金色）：进去就赢（对方那侧）
 *
 * 棋子用「字」画而不是 emoji：老鼠大象这些 emoji 在部分机型上是彩色方块，
 * 而且深色浅色主题下颜色不受控。
 */
class JungleView(context: Context) : View(context) {

    var game: Jungle? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点了一个格子。 */
    var onTap: ((Int, Int) -> Unit)? = null

    var interactive = true

    /** 联机后手视角：整盘 180° 旋转，自己的兽穴靠近自己这一侧。棋子字仍正立。 */
    var flip = false
        set(v) { if (field != v) { field = v; selected = -1; invalidate() } }

    /**
     * 棋子文字各自朝本方：这个值指定**要转 180° 的那一家**（0 = 都不转）。
     *
     * 两人隔桌下实物棋时，各家的字对自己都是正着的 —— 也就是说，
     * 屏幕对面那家的字本来就是倒的。人机档同样如此：AI 那半边倒过来，
     * 才像真的坐在对面跟人下。
     *
     * 用「哪一家」而不是「是不是双人档」表达，是因为同一个开关要覆盖
     * 人机的 AI 半边、双人同屏的上家、以及玩家换边之后的红方。
     *
     * 联机各看自己的手机，两边都是正的，那边保持 0。
     */
    var awaySide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * 双人同屏时「轮到哪一方」的边缘亮线。0 = 不画。
     *
     * 两人盯一块屏，顶部那行小字很容易漏看 —— 轮流低头看手机时尤其。
     * 这条线贴着自己那半场的外沿，抬头就知道该谁动。
     */
    var turnSide = 0
        set(v) { if (field != v) { field = v; invalidate() } }

    /** 当前选中的格子（-1 表示没选）。 */
    var selected = -1
        private set

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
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
        // 7 宽 9 高，按"哪个方向更紧"取格子大小，保证整盘都能看见
        val cw = width.toFloat() / Jungle.COLS
        val ch = height.toFloat() / Jungle.ROWS
        cell = min(cw, ch)
        originX = (width - cell * Jungle.COLS) / 2f
        originY = (height - cell * Jungle.ROWS) / 2f
    }

    private fun px(c: Int) = originX + BoardFlip.col(c, Jungle.COLS, flip) * cell
    private fun py(r: Int) = originY + BoardFlip.row(r, Jungle.ROWS, flip) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()

        // 底盘
        fill.color = BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        val boardW = cell * Jungle.COLS
        val boardH = cell * Jungle.ROWS

        // 地形：水域
        fill.color = WATER
        for (r in 0 until Jungle.ROWS) {
            for (c in 0 until Jungle.COLS) {
                val idx = r * Jungle.COLS + c
                if (!g.isWaterIdx(idx)) continue
                canvas.drawRect(
                    px(c), py(r),
                    px(c) + cell, py(r) + cell, fill
                )
            }
        }

        // 地形：陷阱
        fill.color = TRAP
        for (r in 0 until Jungle.ROWS) {
            for (c in 0 until Jungle.COLS) {
                val idx = r * Jungle.COLS + c
                if (!g.isTrapIdx(idx)) continue
                val pad = cell * 0.06f
                canvas.drawRect(
                    px(c) + pad, py(r) + pad,
                    px(c) + cell - pad, py(r) + cell - pad, fill
                )
            }
        }

        // 网格线
        stroke.color = GRID
        stroke.strokeWidth = kotlin.math.max(1f, cell * 0.012f)
        for (i in 0..Jungle.COLS) {
            val x = originX + i * cell
            canvas.drawLine(x, originY, x, originY + boardH, stroke)
        }
        for (i in 0..Jungle.ROWS) {
            val y = originY + i * cell
            canvas.drawLine(originX, y, originX + boardW, y, stroke)
        }

        // 兽穴：金色描边 + 一个「穴」字
        for (den in intArrayOf(Jungle.DEN_RED, Jungle.DEN_BLUE)) {
            val r = den / Jungle.COLS
            val c = den % Jungle.COLS
            stroke.color = DEN_EDGE
            stroke.strokeWidth = kotlin.math.max(2f, cell * 0.05f)
            val pad = cell * 0.1f
            canvas.drawRect(
                px(c) + pad, py(r) + pad,
                px(c) + cell - pad, py(r) + cell - pad, stroke
            )
            if (g.at(den) == 0) {
                text.color = DEN_EDGE
                text.textSize = cell * 0.38f
                val cy = py(r) + cell / 2f -
                    (text.descent() + text.ascent()) / 2f
                canvas.drawText("穴", px(c) + cell / 2f, cy, text)
            }
        }

        val radius = cell * 0.4f

        for (r in 0 until Jungle.ROWS) {
            for (c in 0 until Jungle.COLS) {
                val idx = r * Jungle.COLS + c
                val v = g.at(idx)
                if (v == 0) continue
                val cx = px(c) + cell / 2f
                val cy = py(r) + cell / 2f
                val red = v > 0
                // 各自朝本方：只转 awaySide 那一家的字
                val spin = awaySide != 0 &&
                    (if (red) Jungle.RED else Jungle.BLUE) == awaySide
                if (spin) {
                    canvas.save()
                    canvas.rotate(180f, cx, cy)
                }

                fill.color = if (red) RED_DISC else BLUE_DISC
                canvas.drawCircle(cx, cy, radius, fill)

                // 棋子上的字用实体白 —— 红蓝两块底色在两种主题下都够深
                text.color = Palette.white
                text.textSize = cell * 0.46f
                canvas.drawText(
                    g.nameOf(v), cx, cy - (text.descent() + text.ascent()) / 2f, text
                )

                // 选中的那格加个金圈
                if (idx == selected) {
                    stroke.color = Palette.p("#EDC22E")
                    stroke.strokeWidth = kotlin.math.max(2.5f, cell * 0.06f)
                    canvas.drawCircle(cx, cy, radius + cell * 0.04f, stroke)
                }
                if (spin) canvas.restore()
            }
        }

        // 最后一手的起点和目标
        drawMark(canvas, lastFrom)
        drawMark(canvas, lastTo)
        drawTurnEdge(canvas)
    }

    /** 当前行棋方的边缘亮线（双人同屏用）。 */
    private fun drawTurnEdge(canvas: Canvas) {
        if (turnSide == 0 || cell <= 0f) return
        val top = turnSide < 0
        stroke.color = TURN_EDGE
        stroke.strokeWidth = kotlin.math.max(3f, cell * 0.07f)
        val onTop = if (flip) !top else top
        val y = if (onTop) originY - cell * 0.16f else originY + cell * Jungle.ROWS + cell * 0.16f
        canvas.drawLine(originX, y, originX + cell * Jungle.COLS, y, stroke)
    }

    private fun drawMark(canvas: Canvas, idx: Int) {
        if (idx < 0 || idx >= Jungle.COLS * Jungle.ROWS) return
        val r = idx / Jungle.COLS
        val c = idx % Jungle.COLS
        stroke.color = LAST
        stroke.strokeWidth = kotlin.math.max(2f, cell * 0.05f)
        val pad = cell * 0.08f
        canvas.drawRect(
            px(c) + pad, py(r) + pad,
            px(c) + cell - pad, py(r) + cell - pad, stroke
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until Jungle.ROWS || c !in 0 until Jungle.COLS) return true
        val lr = BoardFlip.row(r, Jungle.ROWS, flip)
        val lc = BoardFlip.col(c, Jungle.COLS, flip)
        onTap?.invoke(lr, lc)
        return true
    }

    private companion object {
        val BG: Int get() = Palette.i(0xFF241F2B.toInt())

        /** 双人同屏「该谁动」的边缘亮线。金色，和「上一步」标记区分。 */
        const val TURN_EDGE = 0xFFE8A33D.toInt()

        /**
         * 网格线。
         *
         * 原来是 `Palette.i(0x66202830)` —— **40% 透明的深灰**。
         * 深色模式下 `BG` 是 `#241F2B`，把 `#202830` 半透明叠上去，
         * 混出来的颜色跟底盘差不到 1 个色阶，实测对比度 **1.03:1**，
         * 手机上就是"一整个色块看不出格子"（用户 2026-12-02 报的）。
         *
         * 深底上的网格线必须是**比底更亮**的，不是更暗的。
         * 这里直接用 `Palette.grid`（深色半透明白 / 浅色半透明黑），
         * 和贪吃蛇、扫雷那些棋盘用的是同一条规则。
         *
         * 但 `Palette.grid` 是 0x33 透明度，在 7×8 的密格子上偏淡，
         * 这里单独给 0x55 —— 斗兽棋格子少、线要看得清。
         */
        val GRID: Int get() = if (Palette.dark) 0x55FFFFFF else 0x75000000

        val WATER: Int get() = if (Palette.dark) 0xFF356F9E.toInt() else 0xFF4580B0.toInt()

        /**
         * 陷阱格的底。原色 `#5A2A2A` 在 `#241F2B` 上只有 1.4:1，
         * 等于"兽穴旁边的格子看上去跟普通格子一样"—— 而陷阱是规则里的关键地形
         * （斗兽棋进陷阱就掉级），看不见等于规则没提示。提亮到能一眼认出。
         */
        val TRAP: Int get() = if (Palette.dark) 0xFFA34444.toInt() else 0xFFB05656.toInt()

        val DEN_EDGE: Int get() = Palette.p("#EDC22E")
        val RED_DISC: Int get() = if (Palette.dark) 0xFFD2453A.toInt() else 0xFFC0392B.toInt()
        val BLUE_DISC: Int get() = Palette.i(0xFF2E86AB.toInt())

        /**
         * 最后一手的标记。
         *
         * `#E23B3B` 跟红方棋子的 `#C0392B` 只差 1.27:1 —— 红子旁边套一圈红框，
         * 分不清“这是红子”还是“这是标记”。
         * 两边分开取值：深色用亮青绿（vs 底 8.4:1），浅色用深绿（vs 底 4.2:1）。
         *
         * 颜色跟红/蓝子仍接近，但标记是**方框**、棋子是**圆**，
         * 形状本身就是区分 —— 颜色只需要“看得见”。
         */
        val LAST: Int get() = if (Palette.dark) 0xFF2ED3A0.toInt() else 0xFF0A7A5C.toInt()
    }
}
