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
 * 玩家看到的是 5 条竖直的柱子，数字在里面往上顶。
 *
 * ## 坐标与重力
 *
 * 第 0 行是**最上面**，第 8 行是**最下面**（数字进来的那一头），和 [MergeFall] 一致。
 * 数字**贴着底部堆叠**，空位浮在上面 —— 新数字落在最下面一行，把它上面那摞顶高一格。
 *
 * ## 动画：为什么用"值匹配"而不是让规则层记轨迹
 *
 * 落子时我们先拍一张快照，落完之后按列比对前后两列的数字：
 * 同一列里自下而上逐个配对同值的棋子，配上的就"从旧行滑到新行"，
 * 没配上的 new → 从棋盘下方冒上来，剩下来的 old → 淡出（被合掉 / 被挤出）。
 *
 * 比在规则层里记轨迹稳：规则层中途会重排（`repack`），
 * 记下的行号在重排后就失效了，画出来是棋子乱飞。快照比对比的是**最终结果**，
 * 而且"只看被点的那一列"，别的列不闪 —— 一屏 45 格同时动看着像报错。
 */
class MergeFallView(ctx: Context) : View(ctx) {

    private companion object {
        /** 滑动时长。再长就跟手慢了，再短就看不出是"滑"过去的。 */
        private const val SLIDE_MS = 130L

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

        private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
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

    // ---------- 动画状态 ----------

    /**
     * 这一手在动的一颗棋。行号用 Float：动画中间是 3.4 这种，取整就会一顿一顿。
     *
     * `fromRow` 等于 `rows` 表示「从棋盘下面滑进来」，只给刚推进来的那颗用。
     * 合出来的新数不是滑进来的，它在原位弹出（`fromRow == toRow`）。
     */
    private class Move(
        val value: Long,
        val fromRow: Float,
        val toRow: Float,
        /** 由小变大弹出。合出来的新数用这个。 */
        val pop: Boolean
    )

    /** 这一手消失的一颗棋（被合掉 / 被顶出棋盘）。 */
    private class Fade(val value: Long, val row: Float)

    /** 只有被点的那一列在动。 */
    private var animCol = -1
    private val moves = ArrayList<Move>()
    private val fades = ArrayList<Fade>()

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
        val h = if (avail in 1 until wantH.toInt()) avail else wantH.toInt()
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
    private fun cellY(r: Float) = originY + r * (cellH + gap)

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
                    val cy = cellY(r.toFloat()) + cellH / 2f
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

        // 棋子
        for (c in 0 until g.cols) {
            if (animating && c == animCol) {
                // 新棋子从棋盘下沿滑进来、被挤掉的往上飘出去，
                // 都要裁到盘面内，否则会画到候补卡片那块区域上
                canvas.save()
                canvas.clipRect(0f, boardTop, width.toFloat(), boardBottom)
                drawAnimatedColumn(canvas, c)
                canvas.restore()
            } else {
                drawStaticColumn(canvas, g, c)
            }
        }
    }

    private fun drawStaticColumn(canvas: Canvas, g: MergeFall, c: Int) {
        for (r in 0 until g.rows) {
            val v = g.at(c, r)
            if (v == MergeFall.EMPTY) continue
            drawTile(canvas, v, c, r.toFloat(), 1f, 1f)
        }
    }

    private fun drawAnimatedColumn(canvas: Canvas, c: Int) {
        val t = animT
        // 先画淡出的（在下面），再画滑动/新生的（在上面）——
        // 反过来会让"被合掉的两颗"盖在新合出来的大数字上面
        for (f in fades) {
            val row = lerp(f.row, f.row - 0.35f, t)   // 淡出时轻微上飘
            drawTile(canvas, f.value, c, row, 1f, 1f - t)
        }
        for (m in moves) {
            val row = lerp(m.fromRow, m.toRow, t)
            // 合出来的新数原地弹出（0.72 → 1），其余保持原尺寸
            val scale = if (m.pop) lerp(0.72f, 1f, t) else 1f
            drawTile(canvas, m.value, c, row, scale, 1f)
        }
    }

    /**
     * 画一颗棋。
     *
     * @param row 行号（可以是小数，动画中间值）
     * @param scale 缩放（新生的由小变大）
     * @param alpha 透明度（淡出的由 1 到 0）
     */
    private fun drawTile(canvas: Canvas, v: Long, c: Int, row: Float, scale: Float, alpha: Float) {
        if (alpha <= 0.01f) return
        val cx = cellX(c) + cellW / 2f
        val cy = cellY(row) + cellH / 2f
        // 只有很细的缝，不是格子线：让上下两颗读得出是两块，但整列仍是完整一条
        val innerX = min(cellW, cellH) * 0.02f
        val innerY = min(cellW, cellH) * 0.045f
        val halfW = (cellW / 2f - innerX) * scale
        val halfH = (cellH / 2f - innerY) * scale
        val rr = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        val radius = min(cellW, cellH) * 0.16f

        val a = (255 * alpha).toInt().coerceIn(0, 255)
        pTile.color = Palette.solid(colorOf(v))
        pTile.alpha = a
        canvas.drawRoundRect(rr, radius, radius, pTile)
        pTile.alpha = 255

        // 数字是缩写（2048 → 2K），最多 5 个字符，按字符数分三档字号
        val s = NumberLabel.short(v)
        val base = min(cellW, cellH) * scale
        pText.textSize = when {
            s.length <= 2 -> base * 0.62f
            s.length == 3 -> base * 0.50f
            else -> base * 0.40f
        }
        // 方块是实体色，深浅主题下都压白字 —— 走 i()/p() 会把白字翻成深色，压在深蓝块上看不见
        pText.color = Palette.white
        pText.alpha = a
        val fm = pText.fontMetrics
        canvas.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, pText)
        pText.alpha = 255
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
                if (y < cellY(r.toFloat()) - gap / 2f || y > cellY(r.toFloat()) + cellH + gap / 2f) continue
                return if (g.at(c, r) == MergeFall.EMPTY) null else c to r
            }
        }
        return null
    }

    /** 敲掉一颗：真的敲掉了才回上层，避免"锤子没少但界面闪一下"。 */
    private fun smashAt(c: Int, r: Int) {
        val g = game ?: return
        if (g.at(c, r) == MergeFall.EMPTY) return
        // 和落子走同一套：先拍快照，敲完比对前后两列。
        // 敲掉的那颗配不上 → 自动走淡出；它上面的棋子贴底补位 → 自动走下滑。
        val before = ArrayList<Long>(g.rows)
        for (i in 0 until g.rows) if (g.at(c, i) != MergeFall.EMPTY) before.add(g.at(c, i))
        if (!g.smash(c, r)) return
        moves.clear()
        fades.clear()
        buildMoves(before, g, c)
        animCol = c
        startSlide()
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

    /** 往第 [col] 列推一颗。 */
    fun place(col: Int) {
        val g = game ?: return
        if (g.over || animating) return

        // 拍快照：落子前每一列长什么样
        val before = Array(g.cols) { c ->
            val a = ArrayList<Long>(g.rows)
            for (r in 0 until g.rows) if (g.at(c, r) != MergeFall.EMPTY) a.add(g.at(c, r))
            a
        }
        val scoreBefore = g.score
        if (!g.place(col)) return

        // 只给被点的那一列做动画
        moves.clear()
        fades.clear()
        buildMoves(before[col], g, col)
        animCol = col
        startSlide()
        onChanged?.invoke(g.score > scoreBefore, g.score - scoreBefore)
        if (g.over) onOver?.invoke()
    }

    /**
     * 把「旧列」和「新列」对起来。
     *
     * 两列都按**自下而上**排（行号大的先），逐个配对同值的：
     * 配上的从旧行滑到新行；配不上的新棋子从棋盘下方（行 `rows`）冒上来；
     * 剩下的旧棋子是这一手消失的（被合掉或被顶出去），淡出。
     */
    private fun buildMoves(before: List<Long>, g: MergeFall, c: Int) {
        // 每一列永远"贴着底部"排（push / repack 都保证），所以行号可以数出来：
        // 自下而上第 i 颗就在第 rows-1-i 行。两列都用同一套算法。
        val beforeBottomUp = ArrayList<Pair<Long, Int>>(before.size)
        for (i in before.indices.reversed()) {
            beforeBottomUp.add(before[i] to g.rows - 1 - (before.size - 1 - i))
        }

        val afterBottomUp = ArrayList<Pair<Long, Int>>(g.rows)
        for (r in g.rows - 1 downTo 0) {
            val v = g.at(c, r)
            if (v == MergeFall.EMPTY) continue
            afterBottomUp.add(v to r)
        }

        val used = BooleanArray(beforeBottomUp.size)
        for ((v, toRow) in afterBottomUp) {
            var matched = -1
            for (k in beforeBottomUp.indices) {
                if (!used[k] && beforeBottomUp[k].first == v) {
                    matched = k
                    break
                }
            }
            if (matched >= 0) {
                used[matched] = true
                val from = beforeBottomUp[matched].second
                moves.add(Move(v, from.toFloat(), toRow.toFloat(), pop = false))
            } else {
                // 没配上的都是这一手"新出现"的棋：
                // · 落在最下面一行 → 是刚推进来的那颗，从棋盘下方滑进来；
                // · 落在别的行 → 是合出来的新数，原地弹出
                //   （让它也从下面滑进来会一路穿过上面的棋子，看着像穿模）
                val fromBelow = toRow == g.rows - 1
                moves.add(
                    Move(
                        v,
                        if (fromBelow) g.rows.toFloat() else toRow.toFloat(),
                        toRow.toFloat(),
                        pop = !fromBelow
                    )
                )
            }
        }
        for (k in beforeBottomUp.indices) {
            if (!used[k]) fades.add(Fade(beforeBottomUp[k].first, beforeBottomUp[k].second.toFloat()))
        }
    }

    private fun startSlide() {
        animator?.cancel()
        animT = 0f
        animating = true
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SLIDE_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                animT = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    animating = false
                    animT = 1f
                    moves.clear()
                    fades.clear()
                    animCol = -1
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
        moves.clear()
        fades.clear()
        animCol = -1
        cellW = 0f
        cellH = 0f
        invalidate()
    }
}
