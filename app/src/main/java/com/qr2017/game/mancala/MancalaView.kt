package com.qr2017.game.mancala

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 播棋棋盘。
 *
 * ```
 *        13                6
 *   ┌──┐ 12 11 10  9  8  7 ┌──┐
 *   │  │                    │  │
 *   │  │  0  1  2  3  4  5  │  │
 *   └──┘                    └──┘
 * ```
 *
 * 左端胶囊是 **13 号**（P2 大坑），右端是 **6 号**（P1 大坑）。
 * 顶排从右往左编号，所以 `12 - i` 正好是上下正对的两个坑 ——
 * 抢吃时要抓的就是正对的那个。
 */
class MancalaView(ctx: Context) : View(ctx) {

    var game: Mancala? = null
        set(v) {
            field = v
            invalidate()
        }

    var onTap: ((Int) -> Unit)? = null

    /**
     * 联机后手视角：整盘转 180° —— 自己的坑排到下方、自己的大坑到右手边。
     *
     * 坑里的数字/种子不跟着转（数字倒过来没法读），只翻位置；
     * 大坑上的「我 / 对手」按 [localIsP1] 决定，不按 P1/P2 写死。
     */
    var flip = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /** 本地玩家是不是 P1（先手）。只有画「我 / 对手」标签时用。 */
    var localIsP1 = true
        set(v) { if (field != v) { field = v; invalidate() } }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    private var pitR = 0f
    private var cellW = 0f
    private var pitLeft = 0f
    private var topCY = 0f
    private var botCY = 0f
    private var storeTop = 0f
    private var storeBot = 0f
    private var storeLW = 0f
    private var storeLX = 0f
    private var storeRX = 0f
    private var trayL = 0f
    private var trayT = 0f
    private var trayR = 0f
    private var trayB = 0f
    private var trayR2 = 0f

    private val rect = RectF()

    /**
     * 铺满容器。**托盘本身是居中的压缩块**（见 [layoutBoard]），
     * 多出来的高度就是上下留白 —— 不要再按屏高去撑大行距，
     * 那正是「两排隔半屏」的来源。
     *
     * 不用 wrap_content 定高：EXACTLY 的测量规格不能随便改小，
     * 改了父容器（LinearLayout 带 weight）会拿到与实际绘制不一致的高度。
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, maxOf(h, 1))
    }

    /**
     * 整块托盘按「格」排：**先定一格多大，所有尺寸都是格的倍数**。
     *
     * 旧写法是拿屏宽屏高各自乘百分比（大坑 14.5% 屏宽、两排各占 half 高），
     * 结果同一块板里三个东西各按各的比例长：大坑又宽又高（和 View 等高），
     * 小坑被挤成 44% 格，两排之间空了半屏。**比例不相干就是「布局奇怪」的根因。**
     *
     * 现在 [Mancala.STORE_W_CELLS] 等常量在规则层，这里只乘 scale + 居中，
     * 单测能直接验「大坑不超过小坑直径的 1.7 倍」这类关系。
     */
    private fun layoutBoard() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val spanX = Mancala.spanXCells()
        // ① 先按宽度定一格多大（棋盘是横条，宽度是真正的约束）
        var cell = w * 0.96f / spanX

        // ② 容器不够高就缩，够高就把**两排之间的空档**拉开，
        //    **但不拉无上限** —— 上限 MID_MAX_CELLS，否则又变回「隔半屏」。
        val spanYMin = Mancala.spanYCells(Mancala.MID_CELLS)
        if (cell * spanYMin > h * 0.96f) cell = h * 0.96f / spanYMin

        val midMaxFit = h * 0.96f / cell - 2f - 2f * Mancala.EDGE_CELLS
        val mid = midMaxFit.coerceIn(Mancala.MID_CELLS, Mancala.MID_MAX_CELLS)
        val spanY = Mancala.spanYCells(mid)

        trayL = (w - spanX * cell) / 2f
        trayT = (h - spanY * cell) / 2f
        trayR = trayL + spanX * cell
        trayB = trayT + spanY * cell

        val edge = Mancala.EDGE_CELLS * cell
        val gap = Mancala.STORE_GAP_CELLS * cell
        storeLW = Mancala.STORE_W_CELLS * cell
        trayR2 = cell * 0.30f

        storeLX = trayL + edge
        storeRX = trayR - edge - storeLW
        pitLeft = storeLX + storeLW + gap
        cellW = (storeRX - gap - pitLeft) / Mancala.PITS

        storeTop = trayT + edge
        storeBot = trayB - edge

        // 两排各占一格高，分居托盘上下留白之内，中间刚好剩下 mid
        topCY = trayT + edge + cell * 0.5f
        botCY = trayB - edge - cell * 0.5f
        pitR = min(Mancala.PIT_R_CELLS * cell, (botCY - topCY - mid) * 0.5f)
    }

    /** 坑的横坐标。0..5 从左到右，7..12 从右到左。 */
    fun pitX(i: Int): Float {
        val col = when {
            i in 0..5 -> i
            i in 7..12 -> 12 - i
            else -> return -1f
        }
        return if (flip) {
            pitLeft + (Mancala.PITS - 1 - col + 0.5f) * cellW
        } else {
            pitLeft + (col + 0.5f) * cellW
        }
    }

    fun pitY(i: Int): Float {
        val bottom = i in 0..5
        return when {
            flip && bottom -> topCY
            flip -> botCY
            bottom -> botCY
            else -> topCY
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layoutBoard()

        // 页面底色（浅色模式要跟着主题走，别留一块深棕）
        fill.color = Palette.bg
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // 托盘：棋盘的实体范围。pad 之外是页面底色，棋盘不再铺满全屏
        fill.color = TRAY
        rect.set(trayL, trayT, trayR, trayB)
        canvas.drawRoundRect(rect, trayR2, trayR2, fill)
        stroke.color = TRAY_EDGE
        stroke.strokeWidth = maxOf(1.5f, cellW * 0.03f)
        canvas.drawRoundRect(rect, trayR2, trayR2, stroke)

        // 两个大坑：左 13（P2）、右 6（P1）。倒置时左右互换。
        if (flip) {
            drawStore(canvas, storeLX, g.b[Mancala.STORE1], Mancala.P1)
            drawStore(canvas, storeRX, g.b[Mancala.STORE2], Mancala.P2)
        } else {
            drawStore(canvas, storeLX, g.b[Mancala.STORE2], Mancala.P2)
            drawStore(canvas, storeRX, g.b[Mancala.STORE1], Mancala.P1)
        }

        // 12 个小坑
        val legal = if (g.isOver) emptySet<Int>() else g.legal().toSet()
        for (i in 0 until Mancala.CELLS) {
            if (i == Mancala.STORE1 || i == Mancala.STORE2) continue
            val cx = pitX(i)
            val cy = pitY(i)

            // 坑底
            fill.color = PIT_FILL
            canvas.drawCircle(cx, cy, pitR, fill)
            stroke.color = if (i in legal) PIT_LEGAL else PIT_EDGE
            stroke.strokeWidth = if (i in legal) maxOf(2.5f, pitR * 0.09f) else maxOf(1.2f, pitR * 0.045f)
            canvas.drawCircle(cx, cy, pitR, stroke)

            // 最后一手的落点，加一圈虚线感的强调
            if (i == g.lastPit) {
                stroke.color = LAST_RING
                stroke.strokeWidth = maxOf(2f, pitR * 0.07f)
                canvas.drawCircle(cx, cy, pitR * 1.16f, stroke)
            }

            drawSeeds(canvas, cx, cy, g.b[i])
        }
    }

    private fun drawStore(canvas: Canvas, left: Float, count: Int, who: Int) {
        val r = storeLW / 2f
        rect.set(left, storeTop, left + storeLW, storeBot)
        fill.color = STORE_FILL
        canvas.drawRoundRect(rect, r, r, fill)
        stroke.color = STORE_EDGE
        stroke.strokeWidth = maxOf(1.5f, storeLW * 0.05f)
        canvas.drawRoundRect(rect, r, r, stroke)

        // 上方标一下这是谁的坑。**标签先占位，数字在剩下的空间里居中** ——
        // 两者都用 storeLW 乘系数、各自居中，一碰上就叠在一起。
        text.color = LABEL
        text.textSize = storeLW * 0.26f
        val labBase = storeTop + text.textSize * 1.25f
        val mine = (who == Mancala.P1) == localIsP1
        canvas.drawText(if (mine) "我" else "对手", left + storeLW / 2f, labBase, text)

        // 种子数：大坑可能装 24+ 颗，画成点会糊，直接写数字
        val numTop = labBase + text.textSize * 0.35f
        val numArea = storeBot - numTop
        text.color = TEXT
        text.textSize = min(storeLW * 0.52f, numArea * 0.52f)
        canvas.drawText(
            count.toString(),
            left + storeLW / 2f,
            numTop + numArea / 2f + text.textSize * 0.36f,
            text
        )
    }

    /**
     * 坑里的种子。
     *
     * 少的时候画成一颗颗圆点（一眼就能数出来，这是播棋的乐趣之一），
     * 多了就写数字 —— 十几颗点挤在一起既看不清也数不清。
     */
    private fun drawSeeds(canvas: Canvas, cx: Float, cy: Float, n: Int) {
        if (n <= 0) return
        if (n > 19) {
            text.color = TEXT
            text.textSize = pitR * 0.95f
            canvas.drawText(n.toString(), cx, cy + text.textSize * 0.36f, text)
            return
        }
        dot.color = SEED
        val rd = pitR * 0.115f
        val d1 = pitR * 0.36f
        val d2 = pitR * 0.68f
        var left = n
        // 中心
        canvas.drawCircle(cx, cy, rd, dot)
        left--
        // 第一圈 6 颗
        val ring1 = min(left, 6)
        for (k in 0 until ring1) {
            val a = -Math.PI / 2 + k * 2 * Math.PI / 6
            canvas.drawCircle(cx + (d1 * cos(a)).toFloat(), cy + (d1 * sin(a)).toFloat(), rd, dot)
        }
        left -= ring1
        // 第二圈 12 颗
        val ring2 = min(left, 12)
        for (k in 0 until ring2) {
            val a = -Math.PI / 2 + k * 2 * Math.PI / 12
            canvas.drawCircle(cx + (d2 * cos(a)).toFloat(), cy + (d2 * sin(a)).toFloat(), rd, dot)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (game == null || pitR <= 0f) return true
        for (i in 0 until Mancala.CELLS) {
            if (i == Mancala.STORE1 || i == Mancala.STORE2) continue
            val dx = event.x - pitX(i)
            val dy = event.y - pitY(i)
            // 判定放宽到 1.1 倍半径：手指比圆点粗。**不能再大** ——
            // 小坑直径 0.92 格，1.1 倍半径已经贴住相邻坑，再放宽就会点一个吃到隔壁。
            if (dx * dx + dy * dy <= pitR * pitR * 1.21f) {
                onTap?.invoke(i)
                return true
            }
        }
        return true
    }

    private companion object {
        val TRAY: Int get() = if (Palette.dark) 0xFF2E2418.toInt() else 0xFFFFF6E6.toInt()
        val TRAY_EDGE: Int get() = if (Palette.dark) 0xFFA8895F.toInt() else 0xFF8A6A3C.toInt()
        val PIT_FILL: Int get() = if (Palette.dark) 0xFF3A2E22.toInt() else 0xFFCFB894.toInt()
        val PIT_EDGE: Int get() = if (Palette.dark) 0xFFA8895F.toInt() else 0xFF7A6448.toInt()
        val PIT_LEGAL: Int get() = if (Palette.dark) 0xFFEDC22E.toInt() else 0xFF8B5A00.toInt()
        val LAST_RING: Int get() = if (Palette.dark) 0xCC9BE07A.toInt() else 0xCC2E7D32.toInt()
        val STORE_FILL: Int get() = if (Palette.dark) 0xFF2E2418.toInt() else 0xFFC9B389.toInt()
        val STORE_EDGE: Int get() = if (Palette.dark) 0xFFA8895F.toInt() else 0xFF7A6448.toInt()
        val SEED: Int get() = if (Palette.dark) 0xFFEDC22E.toInt() else 0xFF8B5A00.toInt()
        val TEXT: Int get() = if (Palette.dark) 0xFFF2F1F5.toInt() else 0xFF2A2018.toInt()
        val LABEL: Int get() = if (Palette.dark) 0x99FFFFFF.toInt() else 0x99000000.toInt()
    }
}
