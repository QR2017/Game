package com.qr2017.game.mergefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.qr2017.game.core.NumberLabel
import com.qr2017.game.core.Palette
import kotlin.math.min

/**
 * 「爱合成」的棋盘：**5 列 × 9 行**。
 *
 * ## 为什么不画行线
 *
 * 用户原话：「9 行的线不需要画，只要显示 5 列格子」。
 * 所以每一列画成**一条连续的竖条**，格位之间只有很细的缝，没有横线格网。
 * 数字从上往下堆叠，玩家看到的是 5 条竖直的柱子 —— 这才和原版对得上。
 *
 * ## 坐标
 *
 * 第 0 行是**最上面**，第 8 行是**最下面**（数字进来的那一头），
 * 和 [MergeFall] 的坐标一致。数字从底部推进来，整列往上顶。
 *
 * ## 为什么格子不是正方形
 *
 * 5 列铺满屏宽、9 行铺满可用高度时，格子必然是**宽大于高**的扁矩形。
 * 硬要正方形就只能牺牲宽度（两边留白），那样 5 列会缩在屏幕中间一小块，
 * 手指点不准。所以按「宽度均分 5 列、高度均分 9 行」拉满，
 * 上限是 `cellH <= cellW`（再高就不像格子了）。
 */
class MergeFallView(ctx: Context) : View(ctx) {

    private companion object {
        private const val POP_MS = 150L

        /**
         * 数字配色，按 2 的幂一档一档往上走，从蓝到紫。
         * 玩家余光扫一眼就能靠颜色判断哪些数在同一个档。
         *
         * 用 [Palette.solid]：这是方块自己的颜色，浅色模式下不该被翻掉。
         * 白字压在上面，所有色都按 ≥ 4.5:1 挑过。
         */
        private fun colorOf(v: Long): Int {
            val e = v.countTrailingZeroBits()
            return when {
                e <= 1 -> 0xFF4A6FA5.toInt()   // 2 / 4
                e == 2 -> 0xFF3F7CAC.toInt()   // 8
                e == 3 -> 0xFF2E8B7B.toInt()   // 16
                e == 4 -> 0xFF4E8A3F.toInt()   // 32
                e == 5 -> 0xFF8A7A22.toInt()   // 64
                e == 6 -> 0xFFB06A1E.toInt()   // 128
                e == 7 -> 0xFFB4502A.toInt()   // 256
                e == 8 -> 0xFFA83E52.toInt()   // 512
                e == 9 -> 0xFF8E3E86.toInt()   // 1K
                e == 10 -> 0xFF6E44A8.toInt()  // 2K
                e == 11 -> 0xFF4B52B5.toInt()  // 4K
                else -> 0xFF35308A.toInt()     // 8K 及以上
            }
        }
    }

    var game: MergeFall? = null
        set(value) {
            field = value
            invalidate()
        }

    /** 落子之后告诉上层：这一手有没有合并、拿了多少分。 */
    var onChanged: ((merged: Boolean, gain: Long) -> Unit)? = null

    /** 死局。上层负责弹「再来一局」。 */
    var onOver: (() -> Unit)? = null

    /** 敲掉一颗之后通知上层（刷新锤子数、可能解除了死局）。 */
    var onSmashed: ((used: Boolean) -> Unit)? = null

    /**
     * 锤子模式。
     *
     * 开着的时候**点格子**是敲掉那颗，不是往那一列推数字 ——
     * 两种操作都以「点」为入口，所以必须靠这个开关区分，
     * 否则玩家想敲棋子会变成落子、想落子会变成敲棋子。
     *
     * 开着的时候整块盘压一层淡色遮罩 + 可敲的格子描边，
     * 让玩家一眼看出「现在点下去是敲不是放」。
     */
    var hammerMode: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val pTile = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    /** 格子宽 / 格位高。两者不等 —— 见类注释「为什么格子不是正方形」。 */
    private var cellW = 0f
    private var cellH = 0f
    private var gap = 0f
    private var originX = 0f
    private var originY = 0f

    /** 这一手"变大"的格子（推入的那颗 + 合成出的结果），画的时候弹一下。 */
    private val pop = HashSet<Int>()
    private var animT = 1f
    private var animating = false
    private var animator: ValueAnimator? = null

    private val colsX: Int get() = game?.cols ?: MergeFall.COLS
    private val rowsY: Int get() = game?.rows ?: MergeFall.ROWS

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val cols = colsX
        val rows = rowsY
        val g0 = w * 0.012f
        val cw = (w - g0 * (cols + 1)) / cols
        // 先按正方形算总高；放不下就把格位压低，绝不因此缩窄棋盘
        val wantH = cw * rows + g0 * (rows + 1)
        val avail = MeasureSpec.getSize(heightMeasureSpec)
        val h = if (avail in 1 until wantH.toInt()) {
            avail
        } else {
            wantH.toInt()
        }
        setMeasuredDimension(w, h)
    }

    private fun layoutGrid() {
        val g = game ?: return
        gap = width * 0.012f
        cellW = (width - gap * (g.cols + 1)) / g.cols
        // 格位高按实际拿到的高度均分 —— 父容器可能没给够正方形所需的高度
        cellH = (height - gap * (g.rows + 1)) / g.rows
        cellH = min(cellH, cellW)
        // 压过之后总高会变小，重新居中
        val usedH = cellH * g.rows + gap * (g.rows + 1)
        originY = (height - usedH) / 2f + gap
        originX = gap
    }

    private fun cellX(c: Int) = originX + c * (cellW + gap)
    private fun cellY(r: Int) = originY + r * (cellH + gap)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (cellW == 0f || cellH == 0f) layoutGrid()

        val radius = min(cellW, cellH) * 0.18f
        val boardTop = originY - gap
        val boardBottom = originY + g.rows * (cellH + gap)

        // 底板
        pTile.color = Palette.i(0xFF241F2B.toInt())
        canvas.drawRoundRect(
            RectF(0f, boardTop, width.toFloat(), boardBottom),
            radius, radius, pTile
        )

        // 5 条竖列：每条是一块**连续的**底，中间不画横线 ——
        // 用户明确说 9 行的线不要画，只显示 5 列
        pTile.color = Palette.i(0xFF2C2A33.toInt())
        for (c in 0 until g.cols) {
            canvas.drawRoundRect(
                RectF(cellX(c), boardTop + gap, cellX(c) + cellW, boardBottom - gap),
                radius, radius, pTile
            )
        }

        // 锤子模式：整块盘压一层淡色 + 每颗棋描边。
        // 玩家一眼能看出「现在点下去是敲，不是放」——
        // 两种操作同样都是"点"，没有这个视觉区分一定误触。
        if (hammerMode) {
            pTile.color = 0x55FF7A45
            canvas.drawRoundRect(
                RectF(0f, boardTop, width.toFloat(), boardBottom), radius, radius, pTile
            )
            pStroke.color = 0xFFFF9A6A.toInt()
            pStroke.style = Paint.Style.STROKE
            pStroke.strokeWidth = min(cellW, cellH) * 0.05f
            for (c in 0 until g.cols) {
                for (r in 0 until g.rows) {
                    if (g.at(c, r) == MergeFall.EMPTY) continue
                    val cx = cellX(c) + cellW / 2f
                    val cy = cellY(r) + cellH / 2f
                    val hw = cellW / 2f - min(cellW, cellH) * 0.02f
                    val hh = cellH / 2f - min(cellW, cellH) * 0.045f
                    canvas.drawRoundRect(
                        RectF(cx - hw, cy - hh, cx + hw, cy + hh),
                        min(cellW, cellH) * 0.16f, min(cellW, cellH) * 0.16f, pStroke
                    )
                }
            }
            pStroke.style = Paint.Style.FILL
        }

        // 数字
        for (c in 0 until g.cols) {
            for (r in 0 until g.rows) {
                val v = g.at(c, r)
                if (v == MergeFall.EMPTY) continue
                val key = r * g.cols + c
                val scale = if (key in pop && animating) 0.80f + 0.20f * animT else 1f
                drawTile(canvas, v, c, r, scale)
            }
        }
    }

    private fun drawTile(canvas: Canvas, v: Long, c: Int, r: Int, scale: Float) {
        val cx = cellX(c) + cellW / 2f
        val cy = cellY(r) + cellH / 2f
        // 只有很细的缝，不是格子线：让上下两颗读得出是两块，但整列仍是完整一条
        val innerX = min(cellW, cellH) * 0.02f
        val innerY = min(cellW, cellH) * 0.045f
        val halfW = (cellW / 2f - innerX) * scale
        val halfH = (cellH / 2f - innerY) * scale
        val rr = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        val radius = min(cellW, cellH) * 0.16f

        pTile.color = Palette.solid(colorOf(v))
        canvas.drawRoundRect(rr, radius, radius, pTile)

        // 数字是缩写（2048 → 2K），最多 5 个字符，按字符数分三档字号
        val s = NumberLabel.short(v)
        val base = min(cellW, cellH)
        pText.textSize = when {
            s.length <= 2 -> base * 0.62f
            s.length == 3 -> base * 0.50f
            else -> base * 0.40f
        }
        // 方块是实体色，深浅主题下都压白字 —— 走 i()/p() 会把白字翻成深色，压在深蓝块上看不见
        pText.color = Palette.white
        val fm = pText.fontMetrics
        canvas.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, pText)
    }

    // ---------- 手势 ----------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (animating) return true
        if (hammerMode) {
            val hit = tileAt(event.x, event.y)
            if (hit != null) smashAt(hit.first, hit.second)
            return true
        }
        val c = columnAt(event.x, event.y)
        if (c < 0) return true
        place(c)
        return true
    }

    /** 点到了哪颗棋（列, 行）。空格子返回 null —— 敲空气不消耗锤子。 */
    private fun tileAt(x: Float, y: Float): Pair<Int, Int>? {
        val g = game ?: return null
        for (c in 0 until g.cols) {
            if (x < cellX(c) - gap / 2f || x > cellX(c) + cellW + gap / 2f) continue
            for (r in 0 until g.rows) {
                if (y < cellY(r) - gap / 2f || y > cellY(r) + cellH + gap / 2f) continue
                return if (g.at(c, r) == MergeFall.EMPTY) null else c to r
            }
        }
        return null
    }

    /** 敲掉一颗：真的敲掉了才回上层，避免"锤子没少但界面闪一下"。 */
    private fun smashAt(c: Int, r: Int) {
        val g = game ?: return
        if (!g.smash(c, r)) return
        pop.clear()
        invalidate()
        onSmashed?.invoke(true)
        if (g.over) onOver?.invoke()
    }

    /** 点在这一列的竖条范围内就算点了这列 —— 包括列内的空白，别让玩家非点准格子。 */
    fun columnAt(x: Float, y: Float): Int {
        val g = game ?: return -1
        val top = originY - gap
        val bottom = originY + g.rows * (cellH + gap)
        if (y < top || y > bottom) return -1
        for (c in 0 until g.cols) {
            if (x >= cellX(c) - gap / 2f && x <= cellX(c) + cellW + gap / 2f) return c
        }
        return -1
    }

    /**
     * 往第 [col] 列推一颗。
     *
     * 动画只做「变大过的格子弹一下」：整列上移那 100ms 需要记住旧盘面逐个插值，
     * 而合并之后行号会重排，插值很容易错位 —— 错位的动画比没有动画更难受。
     */
    fun place(col: Int) {
        val g = game ?: return
        if (g.over || animating) return

        val before = LongArray(g.cols * g.rows)
        for (c in 0 until g.cols) for (r in 0 until g.rows) before[r * g.cols + c] = g.at(c, r)
        val scoreBefore = g.score

        if (!g.place(col)) return

        pop.clear()
        for (c in 0 until g.cols) {
            for (r in 0 until g.rows) {
                // 只有「变大了」的格子才弹：推入的新数和合成出的结果。
                // 重排造成的位移不算 —— 45 格一起闪看着像报错。
                if (g.at(c, r) > before[r * g.cols + c]) pop.add(r * g.cols + c)
            }
        }
        startPop()
        onChanged?.invoke(g.score > scoreBefore, g.score - scoreBefore)
        if (g.over) onOver?.invoke()
    }

    private fun startPop() {
        animator?.cancel()
        animT = 0f
        animating = true
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = POP_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                animT = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    animating = false
                    animT = 1f
                    pop.clear()
                    invalidate()
                }
            })
            start()
        }
    }

    /** 换局/读档后把动画和布局状态清干净。 */
    fun resetAnim() {
        animator?.cancel()
        animating = false
        animT = 1f
        pop.clear()
        cellW = 0f
        cellH = 0f
        invalidate()
    }
}
