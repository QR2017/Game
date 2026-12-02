package com.qr2017.game.star

import com.qr2017.game.core.Palette

/**
 * 星之战棋盘视图。
 *
 * 两件事必须画清楚，否则这游戏没法玩：
 * 1. **区域边界** —— 相邻格子如果不同区，接缝要粗且深；
 *    同区之间只有浅网格线。这条做不好，玩家分不清两个区从哪分界。
 * 2. **冲突高亮** —— 放重了（同行/同列/同区/相邻）要立刻标红。
 *    纯靠心算记不住，不给反馈就只能重头查。
 */
class StarView(ctx: android.content.Context) : android.view.View(ctx) {

    var game: StarBattle? = null
        set(value) {
            field = value
            invalidate()
        }

    /** 长按标记用的回调；由 Activity 决定是否震动。 */
    var onMark: (() -> Unit)? = null

    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val border = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /**
     * 每区一种颜色，按编号取。
     *
     * 这组色用 Lab 色彩空间量过两两距离，最小间距 31（<10 基本分不出）。
     * 原来手搝的 12 个全是低饱和深色（#2E3B4E 这类），色相不同但看着都是
     * "深灰蓝"，10×10 小格子上根本分不清 —— 用户真机反馈过。
     *
     * 三条约束（选色脚本里都验了）：
     * 1. **只要 10 色**：最大盘 10×10 就 10 个区，多的色只会摊溥间距
     * 2. 离星的亮黄 #FFD54F 至少 42，否则星看不见
     * 3. 离冲突红 #EF5350 至少 38，否则冲突标不出来
     *
     * 亮度特意拉了层次（不是同一亮度换色相）——
     * 只靠色相区分在色弱和小屏上不可靠，亮度差是最后一道保险。
     */
    private val REGION_COLORS = intArrayOf(
        Palette.i(0xFF6C160D.toInt()), Palette.i(0xFF432D0F.toInt()), Palette.i(0xFF80872D.toInt()), Palette.i(0xFF24A327.toInt()), Palette.i(0xFF184E2D.toInt()),
        Palette.i(0xFF458790.toInt()), Palette.i(0xFF1F3157.toInt()), Palette.i(0xFF16109C.toInt()), Palette.i(0xFF6C1380.toInt()), Palette.i(0xFF5C133A.toInt())
    )

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    private var downX = 0f
    private var downY = 0f
    private var longFired = false

    /**
     * 滑动批量标记。用户反馈「能不能滑一下把经过的格子都标记」——
     * 10×10 一格一格点太累，排除法经常要连划一整行。
     *
     * 做法：手指移动超过一格才算"刷"，此时先给**起始格**种上同一目标状态，
     * 后面划过的每格都刷成那个状态。
     *
     * 为什么先种起始格：滑动必然先经过它，但 `ACTION_MOVE` 的第一个事件
     * 往往已经离开起始格了，不补这一下会漏掉开头。
     */
    private var brushing = false
    private var brushTarget = StarBattle.EMPTY
    private val brushedCells = HashSet<Int>()
    private val longRunnable = Runnable {
        longFired = true
        val g = game ?: return@Runnable
        val (r, c) = cellAt(downX, downY) ?: return@Runnable
        g.toggleCross(r, c)
        onMark?.invoke()
        invalidate()
    }

    init {
        text.textAlign = android.graphics.Paint.Align.CENTER
        isClickable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val side = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w
        else kotlin.math.min(w, h)
        setMeasuredDimension(side, side)
    }

    private fun layoutGrid() {
        val g = game ?: return
        cell = kotlin.math.min(width.toFloat() / g.n, height.toFloat() / g.n)
        originX = (width - cell * g.n) / 2f
        originY = (height - cell * g.n) / 2f
    }

    /** 触摸点落在哪一格，越界返回 null。 */
    private fun cellAt(x: Float, y: Float): Pair<Int, Int>? {
        val g = game ?: return null
        val c = ((x - originX) / cell).toInt()
        val r = ((y - originY) / cell).toInt()
        if (r !in 0 until g.n || c !in 0 until g.n) return null
        return r to c
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutGrid()
        if (cell <= 0f) return

        // 底色
        p.style = android.graphics.Paint.Style.FILL
        for (r in 0 until g.n) {
            for (c in 0 until g.n) {
                p.color = REGION_COLORS[g.regionAt(r, c) % REGION_COLORS.size]
                val x = originX + c * cell
                val y = originY + r * cell
                canvas.drawRect(x, y, x + cell, y + cell, p)
            }
        }

        // 同区之间的浅网格
        p.style = android.graphics.Paint.Style.STROKE
        p.strokeWidth = 1f
        p.color = 0x22FFFFFF
        for (i in 1 until g.n) {
            val x = originX + i * cell
            canvas.drawLine(x, originY, x, originY + cell * g.n, p)
            val y = originY + i * cell
            canvas.drawLine(originX, y, originX + cell * g.n, y, p)
        }

        // 区域分界：粗线。这是能不能玩的关键 ——
        // 只靠底色深浅，在小屏上根本分不清两个区从哪分开。
        border.style = android.graphics.Paint.Style.STROKE
        border.strokeWidth = kotlin.math.max(2f, cell * 0.06f)
        border.color = 0x66FFFFFF
        for (r in 0 until g.n) {
            for (c in 0 until g.n) {
                val me = g.regionAt(r, c)
                val x = originX + c * cell
                val y = originY + r * cell
                if (c == 0 || g.regionAt(r, c - 1) != me) canvas.drawLine(x, y, x, y + cell, border)
                if (r == 0 || g.regionAt(r - 1, c) != me) canvas.drawLine(x, y, x + cell, y, border)
                if (c == g.n - 1 || g.regionAt(r, c + 1) != me) {
                    canvas.drawLine(x + cell, y, x + cell, y + cell, border)
                }
                if (r == g.n - 1 || g.regionAt(r + 1, c) != me) {
                    canvas.drawLine(x, y + cell, x + cell, y + cell, border)
                }
            }
        }

        // 外框
        border.strokeWidth = kotlin.math.max(2.5f, cell * 0.07f)
        // 0x99FFFFFF 超过 Int.MAX_VALUE，Kotlin 会把它推断成 Long，
        // 直接赋给 Paint.color 是编译错误，必须显式转 Int。
        border.color = Palette.i(0x99FFFFFF.toInt())
        canvas.drawRect(originX, originY, originX + cell * g.n, originY + cell * g.n, border)

        // 标记
        val bad = g.conflicts()
        for (r in 0 until g.n) {
            for (c in 0 until g.n) {
                val m = g.markAt(r, c)
                if (m == StarBattle.EMPTY) continue
                val cx = originX + c * cell + cell / 2f
                val cy = originY + r * cell + cell / 2f
                val isBad = (r * g.n + c) in bad

                if (m == StarBattle.STAR) drawStar(canvas, cx, cy, isBad)
                else drawCross(canvas, cx, cy)
            }
        }
    }

    /** 五角星。用路径画，不用 emoji —— emoji 在不同机型上差异太大。 */
    private fun drawStar(canvas: android.graphics.Canvas, cx: Float, cy: Float, bad: Boolean) {
        val outer = cell * 0.34f
        val inner = outer * 0.42f
        val path = android.graphics.Path()
        for (i in 0 until 10) {
            val angle = (-90 + i * 36) * Math.PI / 180
            val rad = if (i % 2 == 0) outer else inner
            val x = cx + (rad * Math.cos(angle)).toFloat()
            val y = cy + (rad * Math.sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        p.style = android.graphics.Paint.Style.FILL
        p.color = if (bad) Palette.i(0xFFEF5350.toInt()) else Palette.i(0xFFFFD54F.toInt())
        canvas.drawPath(path, p)

        // 深色描边，浅色底上也能看清
        p.style = android.graphics.Paint.Style.STROKE
        p.strokeWidth = kotlin.math.max(1.5f, cell * 0.03f)
        p.color = if (bad) Palette.i(0xFF8B1A1A.toInt()) else Palette.i(0xFF8A6D1F.toInt())
        canvas.drawPath(path, p)
    }

    /** 叉。两道对角线，比画字符稳定。 */
    private fun drawCross(canvas: android.graphics.Canvas, cx: Float, cy: Float) {
        val r = cell * 0.22f
        p.style = android.graphics.Paint.Style.STROKE
        p.strokeWidth = kotlin.math.max(2f, cell * 0.045f)
        p.color = Palette.i(0x8898A0B0.toInt())
        canvas.drawLine(cx - r, cy - r, cx + r, cy + r, p)
        canvas.drawLine(cx + r, cy - r, cx - r, cy + r, p)
    }

    // ---------- 触摸 ----------

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                longFired = false
                brushing = false
                brushedCells.clear()
                // 350ms：比系统的 500ms 跟手，又不会把"点一下"误判成长按
                postDelayed(longRunnable, 350)
                return true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                // 手指移出原格就取消长按
                val moved = kotlin.math.abs(e.x - downX) > cell * 0.5f ||
                    kotlin.math.abs(e.y - downY) > cell * 0.5f
                if (moved) removeCallbacks(longRunnable)

                if (!moved || longFired) return true

                if (!brushing) {
                    // 进入滑动模式：目标状态由**起始格**决定。
                    // 空格 → 刷成叉（排除法最常见）；已有标记 → 刷回空（撤销）。
                    // 不做成"刷成星"：星是要推理的，不能顺手划出来，会白白失误。
                    val (r0, c0) = cellAt(downX, downY) ?: return true
                    val g0 = game ?: return true
                    brushTarget =
                        if (g0.markAt(r0, c0) == StarBattle.EMPTY) StarBattle.CROSS
                        else StarBattle.EMPTY
                    brushing = true
                    applyBrush(r0, c0)
                }
                val (r, c) = cellAt(e.x, e.y) ?: return true
                applyBrush(r, c)
                return true
            }
            android.view.MotionEvent.ACTION_UP -> {
                removeCallbacks(longRunnable)
                if (brushing) {
                    // 滑动结束：整个手势算一次标记，不是每格一次
                    brushedCells.clear()
                    brushing = false
                    return true
                }
                if (!longFired) {
                    val (r, c) = cellAt(e.x, e.y) ?: return true
                    game?.cycle(r, c)
                    onMark?.invoke()
                    invalidate()
                }
                return true
            }
            android.view.MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longRunnable)
                brushedCells.clear()
                brushing = false
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    /**
     * 把一格刷成 brushTarget。
     *
     * `brushedCells` 保证同一格在一次滑动里只处理一次 ——
     * 手指在格里抖动会反复触发 MOVE，不记已处理的格就会反复改。
     * `onMark` 整个手势只在第一格触发一次，否则划一行会震二十下。
     */
    private fun applyBrush(r: Int, c: Int) {
        val g = game ?: return
        val idx = r * g.n + c
        if (!brushedCells.add(idx)) return
        g.setMark(r, c, brushTarget)
        val first = brushedCells.size == 1
        if (first) onMark?.invoke()
        invalidate()
    }
}
