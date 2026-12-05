package com.qr2017.game.pentago

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * Pentago 棋盘。
 *
 * ## 为什么四个象限之间要留缝
 *
 * 这个游戏的核心动作是"转象限"，如果棋盘画成一整块 6×6，
 * 玩家根本看不出哪儿是象限边界 —— 而边界正是规则。
 * 留 4dp 的缝 + 象限底色交替，转完之后一眼能看出"这块被转过"。
 *
 * ## 为什么选中格子不画棋子
 *
 * 落子和旋转是**一个回合的两段**，中间那个状态在规则上不存在。
 * 所以选中只画一个空心环，绝不先落一颗"半透明的子" ——
 * 那样玩家会以为已经落下了，然后旋转时发现子跑了。
 */
class PentagoView(context: Context) : View(context) {

    var game: Pentago? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 点中空格，参数 `r * size + c`。单机模式用（旋转由 Activity 的按钮负责）。 */
    var onPick: ((Int) -> Unit)? = null

    /**
     * 联机模式：一整个回合由 View 自己收齐，直接给 `r,c,quad,dir`。
     *
     * 房间页只挂一个棋盘，没有地方放 8 个旋转按钮 —— 而"放子+旋转"必须
     * 作为**一手**发出去（拆开就是两边都卡在半手棋上）。
     * 所以联机时棋盘自己画 8 个旋转区：选中格子后四个象限各分左右半，
     * 左半逆时针、右半顺时针。点哪儿转哪儿，视觉上就是围着那个象限转。
     */
    var onMove: ((Int, Int, Int, Int) -> Unit)? = null

    /** 为 true 时用 [onMove] 而不是 [onPick] + 外部按钮。 */
    var lanMode = false

    var interactive = true

    /** 已选中待落子的格子；-1 表示没选。 */
    var selected = -1
        private set

    private var lastIndex = -1

    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gapPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stonePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val winPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    fun select(index: Int) {
        selected = index
        invalidate()
    }

    fun clearSelect() {
        selected = -1
        invalidate()
    }

    fun markLast(index: Int) {
        lastIndex = index
        invalidate()
    }

    fun clearLast() {
        lastIndex = -1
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
        cell = min(width.toFloat() / g.size, height.toFloat() / g.size) * 0.98f
        originX = (width - cell * g.size) / 2f
        originY = (height - cell * g.size) / 2f
    }

    private fun cx(c: Int) = originX + c * cell + cell / 2f
    private fun cy(r: Int) = originY + r * cell + cell / 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        if (cell <= 0f) return

        // 棋盘底（缝的颜色）
        gapPaint.color = GAP
        rect.set(originX, originY, originX + cell * g.size, originY + cell * g.size)
        canvas.drawRoundRect(rect, cell * 0.06f, cell * 0.06f, gapPaint)

        val pad = cell * 0.035f
        for (r in 0 until g.size) {
            for (c in 0 until g.size) {
                // 象限底色交替 → 边界一眼可辨
                val quad = (if (r < Pentago.QUAD) 0 else 2) + (if (c < Pentago.QUAD) 0 else 1)
                facePaint.color = if (quad == 0 || quad == 3) FACE_A else FACE_B
                val x = originX + c * cell
                val y = originY + r * cell
                canvas.drawRect(x + pad, y + pad, x + cell - pad, y + cell - pad, facePaint)

                when (g.at(r, c)) {
                    Pentago.W -> {
                        stonePaint.color = STONE_W
                        canvas.drawCircle(cx(c), cy(r), cell * 0.34f, stonePaint)
                    }
                    Pentago.B -> {
                        stonePaint.color = STONE_B
                        canvas.drawCircle(cx(c), cy(r), cell * 0.34f, stonePaint)
                    }
                }
            }
        }

        // 选中待落子的格子：空心环
        if (selected >= 0 && selected < g.size * g.size) {
            val r = selected / g.size
            val c = selected % g.size
            ringPaint.color = RING
            ringPaint.style = Paint.Style.STROKE
            ringPaint.strokeWidth = cell * 0.08f
            canvas.drawCircle(cx(c), cy(r), cell * 0.36f, ringPaint)
            ringPaint.style = Paint.Style.FILL
        }

        // 联机模式的旋转提示：选中格子后，四个象限各画一个 ↻/↺ 标记
        if (lanMode && selected >= 0 && !g.isOver) {
            ringPaint.style = Paint.Style.FILL
            for (q in 0..3) {
                val qs = g.size / 2
                val r0 = (q / 2) * qs
                val c0 = (q % 2) * qs
                val midX = originX + (c0 + qs / 2f) * cell
                val midY = originY + (r0 + qs / 2f) * cell
                ringPaint.color = ROT_ZONE
                canvas.drawCircle(midX - cell * 0.75f, midY, cell * 0.42f, ringPaint)
                canvas.drawCircle(midX + cell * 0.75f, midY, cell * 0.42f, ringPaint)
                // ↺ 左 / ↻ 右
                winPaint.color = ROT_MARK
                winPaint.textSize = cell * 0.75f
                winPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("↺", midX - cell * 0.75f, midY + cell * 0.26f, winPaint)
                canvas.drawText("↻", midX + cell * 0.75f, midY + cell * 0.26f, winPaint)
                winPaint.textAlign = Paint.Align.LEFT
            }
        }

        // 上一回合落的那颗：右下角小点
        if (lastIndex >= 0 && lastIndex < g.size * g.size &&
            g.board[lastIndex] != Pentago.EMPTY
        ) {
            winPaint.color = LAST_DOT
            canvas.drawCircle(
                cx(lastIndex % g.size) + cell * 0.22f,
                cy(lastIndex / g.size) + cell * 0.22f,
                cell * 0.07f, winPaint
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return true
        if (cell <= 0f) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (!interactive || g.isOver) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until g.size || c !in 0 until g.size) return true
        val idx = r * g.size + c

        if (!lanMode) {
            if (!g.isEmpty(r, c)) return true
            onPick?.invoke(idx)
            return true
        }

        // 联机：已选格子时，点象限内的 ↺/↻ 区就是转；否则点空格是选
        if (selected >= 0) {
            val qs = g.size / 2
            val q = (if (r < qs) 0 else 2) + (if (c < qs) 0 else 1)
            val qr0 = (q / 2) * qs
            val qc0 = (q % 2) * qs
            val midX = originX + (qc0 + qs / 2f) * cell
            val midY = originY + (qr0 + qs / 2f) * cell
            val dx = event.x - midX
            val dy = event.y - midY
            // 只认两个圆点范围内，避免整块象限都变成热区
            if (Math.abs(dy) <= cell * 0.45f && Math.abs(dx) <= cell * 1.2f) {
                val dir = if (dx < 0) Pentago.CCW else Pentago.CW
                val sel = selected
                val sr = sel / g.size
                val sc = sel % g.size
                selected = -1
                invalidate()
                onMove?.invoke(sr, sc, q, dir)
                return true
            }
            // 点在别处：取消选择
            selected = -1
            invalidate()
            return true
        }

        if (!g.isEmpty(r, c)) return true
        selected = idx
        invalidate()
        return true
    }

    private companion object {
        val GAP: Int get() = Palette.i(0xFF14131A.toInt())
        val FACE_A: Int get() = Palette.i(0xFF2B2A33.toInt())
        val FACE_B: Int get() = Palette.i(0xFF32313B.toInt())

        // 白珠/黑珠是物体，不走主题映射（浅色下也得一眼分清）。
        val STONE_W: Int get() = if (Palette.dark) 0xFFF2F1F5.toInt() else 0xFFFFFFFF.toInt()
        val STONE_B: Int get() = if (Palette.dark) 0xFF1E1D24.toInt() else 0xFF232229.toInt()

        val RING: Int get() = if (Palette.dark) 0xCCEDC22E.toInt() else 0xCCA8790A.toInt()
        val ROT_ZONE: Int get() = if (Palette.dark) 0x3315181F else 0x22000000
        val ROT_MARK: Int get() = if (Palette.dark) 0xFFEDC22E.toInt() else 0xFF8A6A2F.toInt()
        val LAST_DOT: Int get() = if (Palette.dark) 0x88FFFFFF.toInt() else 0x88000000.toInt()
    }
}
