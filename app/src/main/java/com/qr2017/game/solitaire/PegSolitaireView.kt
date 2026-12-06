package com.qr2017.game.solitaire

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.max
import kotlin.math.min

/**
 * 独立钻石棋盘。
 *
 * 只画 [PegSolitaire.HOLES] 为 true 的 33 个孔，四角那 16 格是空的 ——
 * 画成「深色方块」会让人以为那里也能落子，所以直接不画，留背景色。
 */
class PegSolitaireView(ctx: Context) : View(ctx) {

    var game: PegSolitaire? = null
        set(value) {
            field = value
            invalidate()
        }

    /** 当前选中的子，-1 表示没选。 */
    var selected: Int = -1
        set(value) {
            field = value
            invalidate()
        }

    /** 点回调：`onTap(格子下标)`。 */
    var onTap: ((Int) -> Unit)? = null

    var interactive = true

    /**
     * 提示：要动的起点和落点。-1 表示没有提示。
     *
     * 和 [selected] 分开：selected 是玩家自己点的，提示是算出来的，
     * 两者可能同时存在（玩家选中 A，提示要动 B），颜色必须能区分。
     */
    var hintFrom: Int = -1
    var hintTo: Int = -1

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else it
        }
        val side = min(w, h)
        setMeasuredDimension(side, side)
    }

    private fun layoutGrid() {
        cell = min(width.toFloat(), height.toFloat()) / PegSolitaire.SIZE
        originX = (width - cell * PegSolitaire.SIZE) / 2f
        originY = (height - cell * PegSolitaire.SIZE) / 2f
    }

    private fun cx(c: Int) = originX + c * cell + cell / 2f
    private fun cy(r: Int) = originY + r * cell + cell / 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()

        // 底盘
        fill.color = BOARD_BG
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        val radius = cell * 0.36f
        val holeRadius = cell * 0.40f

        // 先画所有孔（凹陷感）+ 可落点提示
        val targets = if (selected >= 0) g.targetsFrom(selected) else emptyList()

        for (idx in 0 until PegSolitaire.SIZE * PegSolitaire.SIZE) {
            if (!g.isHole(idx)) continue
            val r = idx / PegSolitaire.SIZE
            val c = idx % PegSolitaire.SIZE
            val px = cx(c)
            val py = cy(r)

            if (!g.at(idx)) {
                // 空孔：始终画一个浅孔，让玩家知道「这里是能落子的位置」
                fill.color = HOLE
                canvas.drawCircle(px, py, holeRadius, fill)
            }

            if (idx in targets) {
                // 可落点：金色描边 + 淡淡填充，比只描边更容易看见
                glow.color = TARGET_FILL
                canvas.drawCircle(px, py, holeRadius, glow)
                stroke.color = Palette.p("#EDC22E")
                stroke.strokeWidth = max(2f, cell * 0.05f)
                canvas.drawCircle(px, py, holeRadius, stroke)
            }
        }

        // 再画棋子，盖在孔上面
        for (idx in 0 until PegSolitaire.SIZE * PegSolitaire.SIZE) {
            if (!g.isHole(idx) || !g.at(idx)) continue
            val r = idx / PegSolitaire.SIZE
            val c = idx % PegSolitaire.SIZE
            val px = cx(c)
            val py = cy(r)

            fill.color = PEG
            canvas.drawCircle(px, py, radius, fill)

            // 描边：木褐色底上再深一点，让棋子有立体的边
            stroke.color = PEG_EDGE
            stroke.strokeWidth = max(1.5f, cell * 0.025f)
            canvas.drawCircle(px, py, radius, stroke)

            if (idx == selected) {
                stroke.color = Palette.p("#EDC22E")
                stroke.strokeWidth = max(2.5f, cell * 0.06f)
                canvas.drawCircle(px, py, radius + cell * 0.03f, stroke)
            }
        }

        // 最后一手的起点和终点
        if (g.lastFrom >= 0) drawMark(canvas, g.lastFrom, LAST_FROM)
        if (g.lastTo >= 0) drawMark(canvas, g.lastTo, LAST_TO)

        // 提示：起点画实心圈、落点画呼吸圈，和「最后一手」的红绿方框区分开
        if (hintFrom >= 0 && hintFrom < PegSolitaire.SIZE * PegSolitaire.SIZE) {
            drawHintRing(canvas, hintFrom, HINT_FROM)
        }
        if (hintTo >= 0 && hintTo < PegSolitaire.SIZE * PegSolitaire.SIZE) {
            drawHintRing(canvas, hintTo, HINT_TO)
        }
    }

    /**
     * 提示用的圈。
     *
     * 画在棋子**外沿**而不是中心：棋子本身是木褐色实心圆，
     * 圈画在里面会被完全盖住 —— 那就等于没提示。
     */
    private fun drawHintRing(canvas: Canvas, idx: Int, color: Int) {
        val r = idx / PegSolitaire.SIZE
        val c = idx % PegSolitaire.SIZE
        stroke.color = color
        stroke.strokeWidth = max(2.5f, cell * 0.07f)
        canvas.drawCircle(cx(c), cy(r), cell * 0.46f, stroke)
    }

    private fun drawMark(canvas: Canvas, idx: Int, color: Int) {
        if (idx !in 0 until PegSolitaire.SIZE * PegSolitaire.SIZE) return
        val r = idx / PegSolitaire.SIZE
        val c = idx % PegSolitaire.SIZE
        stroke.color = color
        stroke.strokeWidth = max(2f, cell * 0.05f)
        val pad = cell * 0.08f
        canvas.drawRect(
            originX + c * cell + pad, originY + r * cell + pad,
            originX + (c + 1) * cell - pad, originY + (r + 1) * cell - pad, stroke
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f) return true

        val c = ((event.x - originX) / cell).toInt()
        val r = ((event.y - originY) / cell).toInt()
        if (r !in 0 until PegSolitaire.SIZE || c !in 0 until PegSolitaire.SIZE) return true
        onTap?.invoke(r * PegSolitaire.SIZE + c)
        return true
    }

    private companion object {
        val BOARD_BG: Int get() = Palette.i(0xFF241F2B.toInt())

        /** 空孔的浅色底。比底盘亮，暗示「凹下去的一格」。 */
        val HOLE: Int get() = if (Palette.dark) 0x33FFFFFF else 0x22000000

        /** 棋子本体：木褐色。跟斗兽棋棋盘一个色系，但更亮一点。 */
        val PEG: Int get() = Palette.i(0xFFC8A06A.toInt())
        val PEG_EDGE: Int get() = Palette.i(0xFF6B5333.toInt())

        val TARGET_FILL: Int get() = if (Palette.dark) 0x3321A05A else 0x2521A05A

        /** 最后一手：起点红、终点绿。 */
        val LAST_FROM: Int get() = Palette.i(0xFFE23B3B.toInt())
        val LAST_TO: Int get() = Palette.i(0xFF4CAF50.toInt())

        /**
         * 提示色：起点橙、落点青。
         *
         * 特意避开「最后一手」的红绿 —— 两套标记同时出现在盘上时，
         * 玩家得能一眼分清「我刚走的」和「提示让我走的」。
         */
        val HINT_FROM: Int get() = Palette.i(0xFFFF8C1A.toInt())
        val HINT_TO: Int get() = Palette.i(0xFF00C2D1.toInt())
    }
}
