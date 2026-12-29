package com.qr2017.game.checkers

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

import com.qr2017.game.net.BoardFlip

/**
 * 中国跳棋星形棋盘。
 *
 * 用 [Checkers.HOLE] 的 `(x2, 行)` 坐标画：x2 是双倍横坐标，
 * 真实像素要除以 2 —— 这样六角网格的「行间距 = 0.866 × 列间距」
 * 在整数域里就成立，不会因为浮点误差把洞画歪。
 *
 * 命中判定用**最近的洞 + 半径门限**，不用「点在哪条边」那套 ——
 * 六角星没有整齐的行列，只有按圆心算距离才不歧义。
 */
class CheckersView(context: Context) : View(context) {

    var game: Checkers? = null
        set(v) { field = v; sel = -1; invalidate() }

    /** 玩家选了 (from, to)。 */
    var onMove: ((Int, Int) -> Unit)? = null

    var interactive = true

    /**
     * 联机后手视角：整盘 180° 旋转，自己的三角区靠近自己这一侧。
     *
     * 星形上下左右都对称，旋转不改任何几何关系；只把「洞 → 屏幕坐标」翻过来，
     * 命中判定仍走 [nearest]，所以点哪个洞得到的还是那个洞的原始编号 ——
     * 规则层和 token 完全不受影响。
     */
    var flip = false
        set(v) { if (field != v) { field = v; sel = -1; invalidate() } }

    private val holeP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pieceP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bgP = Paint(Paint.ANTI_ALIAS_FLAG)

    private var scale = 0f
    private var ox = 0f
    private var oy = 0f

    private var sel = -1

    /** 已选中的子可以去的落点，用来画提示圈。 */
    private var targets: Set<Int> = emptySet()

    fun clearSelection() { sel = -1; targets = emptySet(); invalidate() }

    private fun layout() {
        // 几何常量在 Checkers 里（那里是唯一真相，单测锁得住）：
        // SPAN_X 是横向跨度（x2 0..24，px 里除以 2 → 12 个单位），
        // ROW_STEP 是六角网格的行间距 / 列间距 = √3/2。
        scale = min(
            width / (Checkers.SPAN_X + 2f * PAD),
            height / (Checkers.SPAN_ROWS * Checkers.ROW_STEP + 2f * PAD)
        )
        // 只居中真实内容（不含四周留白），留白由 scale 自然摊到两侧
        ox = (width - Checkers.SPAN_X * scale) / 2f
        oy = (height - Checkers.SPAN_ROWS * Checkers.ROW_STEP * scale) / 2f
    }

    private fun px(h: Int) = ox +
        (BoardFlip.x2(game!!.x2(h), (Checkers.SPAN_X * 2).toInt(), flip) / 2f) * scale
    private fun py(h: Int) = oy +
        BoardFlip.row(game!!.row(h), Checkers.SPAN_ROWS.toInt(), flip) * scale * Checkers.ROW_STEP

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layout()

        bgP.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgP)

        // 目标三角淡色底：一眼看出往哪走
        bgP.color = GOAL_UP
        for (h in Checkers.TOP) canvas.drawCircle(px(h), py(h), scale * 0.46f, bgP)
        bgP.color = GOAL_DOWN
        for (h in Checkers.BOTTOM) canvas.drawCircle(px(h), py(h), scale * 0.46f, bgP)

        // 空洞
        holeP.color = HOLE
        val r = scale * 0.30f
        for (h in 0 until Checkers.HOLES) {
            canvas.drawCircle(px(h), py(h), r, holeP)
        }

        // 落点提示
        ringP.color = TARGET_RING
        ringP.strokeWidth = maxOf(1.6f, scale * 0.05f)
        for (t in targets) canvas.drawCircle(px(t), py(t), r * 1.25f, ringP)

        // 选中高亮
        if (sel in 0 until Checkers.HOLES) {
            ringP.color = SEL_RING
            ringP.strokeWidth = maxOf(2f, scale * 0.07f)
            canvas.drawCircle(px(sel), py(sel), r * 1.35f, ringP)
        }

        // 棋子
        val pr = scale * 0.38f
        for (h in 0 until Checkers.HOLES) {
            val v = g.at[h]
            if (v == Checkers.EMPTY) continue
            pieceP.color = if (v == Checkers.P1) P1_COLOR else P2_COLOR
            canvas.drawCircle(px(h), py(h), pr, pieceP)
            ringP.color = if (v == Checkers.P1) P1_EDGE else P2_EDGE
            ringP.strokeWidth = maxOf(1.4f, scale * 0.045f)
            canvas.drawCircle(px(h), py(h), pr, ringP)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (scale <= 0f || g.isOver) return true

        val h = nearest(event.x, event.y)
        if (h < 0) return true

        // 点自己的子 → 选中并显示落点
        if (g.at[h] == g.turn) {
            sel = h
            targets = g.destinations(h).keys
            invalidate()
            return true
        }
        // 点空点且已选中 → 走
        if (sel >= 0 && g.at[h] == Checkers.EMPTY && h in targets) {
            val from = sel
            clearSelection()
            onMove?.invoke(from, h)
            return true
        }
        // 点空处取消选择
        if (sel >= 0) { clearSelection(); return true }
        return true
    }

    private fun nearest(x: Float, y: Float): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        for (h in 0 until Checkers.HOLES) {
            val dx = x - px(h)
            val dy = y - py(h)
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = h }
        }
        val lim = scale * 0.52f
        return if (bestD <= lim * lim) best else -1
    }

    private companion object {
        /** 四周留白（单位与棋盘一致）：够放下棋子半径 0.38 与目标圈 0.46。 */
        const val PAD = 0.6f

        val BOARD: Int get() = Palette.i(0xFF2E7D5B.toInt())
        val HOLE = 0xFF16151A.toInt()
        val GOAL_UP = 0x33E07A2C
        val GOAL_DOWN = 0x332C5FA8

        val P1_COLOR: Int get() = Palette.i(0xFF2C5FA8.toInt())
        val P2_COLOR: Int get() = Palette.i(0xFFE07A2C.toInt())
        val P1_EDGE = 0x66FFFFFF
        val P2_EDGE = 0x66000000

        val SEL_RING = 0xFFFFD54F.toInt()
        val TARGET_RING = 0x99FFFFFF.toInt()
    }
}
