package com.qr2017.game.game2048

import com.qr2017.game.core.Palette

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.max

/**
 * 自绘的 2048 棋盘。
 *
 * 为什么不用 RecyclerView/GridLayout 拼方块：滑动时每个方块要在**同一帧里
 * 从旧格子插值到新格子**，用布局容器做这事要么卡要么抖。
 * 一次 draw 把 16 个方块按插值位置画出来，比摆 View 简单也更顺。
 */
class BoardView(ctx: Context) : View(ctx) {

    companion object {
        private const val SLIDE_MS = 110L      // 滑动时长
        private const val POP_MS = 130L        // 新块出现时放大
        private const val MERGE_MS = 160L      // 合并后数字跳一下

        /** 方块配色，照官方。超过 2048 统一用深紫，不再区分。 */
        private fun colorOf(v: Int): Int = when (v) {
            2 -> Palette.p("#EEE4DA")
            4 -> Palette.p("#EDE0C8")
            8 -> Palette.p("#F2B179")
            16 -> Palette.p("#F59563")
            32 -> Palette.p("#F67C5F")
            64 -> Palette.p("#F65E3B")
            128 -> Palette.p("#EDCF72")
            256 -> Palette.p("#EDCC61")
            512 -> Palette.p("#EDC850")
            1024 -> Palette.p("#EDC53F")
            2048 -> Palette.p("#EDC22E")
            else -> Palette.p("#3C3A32")
        }

        /** 深色块上用白字，浅色块上用深字。对比度不够会看不清 2 和 4。 */
        private fun textColorOf(v: Int): Int =
            if (v <= 4) Palette.p("#776E65") else Palette.p("#F9F6F2")
    }

    var board: Board2048 = Board2048()
        set(value) {
            field = value
            invalidate()
        }

    /** 上层（Activity）要知道分数变化、游戏结束。 */
    var onStateChanged: (() -> Unit)? = null

    /**
     * 每次**有效的**移动之前触发，给上层抓撤销快照的机会。
     *
     * 必须是"之前"：onStateChanged 在 move 之后才发，那时盘面已经变了，
     * 抓下来的快照就是移动后的，撤销等于没撤。
     */
    var onBeforeMove: (() -> Unit)? = null
    var onWin: (() -> Unit)? = null
    var onOver: (() -> Unit)? = null

    /**
     * 一次有效移动的合成结果，给上层播音效/震动用。
     *
     * 合并数只能在这里算：合并是 move() 里发生的，Activity 看不到 slides。
     * 用 `vanish` 计数 —— 每次合并恰好一块被吃掉，等于合并次数。
     * [maxValue] 用于区分"只是挪动"和"合出新的大块"，声音给不同的轻重。
     */
    data class MoveFx(
        val merged: Int,
        val maxValue: Int,
        val prevMaxValue: Int,
        val won: Boolean,
        val over: Boolean
    )

    var onMoveFx: ((MoveFx) -> Unit)? = null

    // 动画状态
    private val slides = ArrayList<Slide>()
    private var animT = 1f                    // 0→1，当前滑动进度
    private var spawnId = -1                  // 刚生成的块，画的时候放大
    private var popId = -1                    // 刚合并出的块，画的时候跳一下
    private var animator: ValueAnimator? = null
    private var popAnimator: ValueAnimator? = null
    private var animating = false

    private val pTile = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private var cell = 0f
    private var gap = 0f
    private var originX = 0f
    private var originY = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        // 棋盘是正方形，取可用宽高中较小的那个。
        //
        // 只看宽度是不够的：横屏或小屏时高度不够，棋盘会溢出去盖住底部按钮。
        // 父容器给的是 AT_MOST（FrameLayout + WRAP_CONTENT），所以能拿到真实上限。
        val size = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            w
        } else {
            minOf(w, h)
        }
        setMeasuredDimension(size, size)
    }

    private fun layoutGrid() {
        val n = board.size
        gap = width * 0.022f
        val total = width - gap * (n + 1)
        cell = total / n
        originX = gap
        originY = gap
    }

    private fun cellX(c: Int) = originX + c * (cell + gap)
    private fun cellY(r: Int) = originY + r * (cell + gap)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cell == 0f) layoutGrid()
        val n = board.size

        // 底板
        pTile.color = Palette.p("#2C2A33")
        val radius = cell * 0.12f
        canvas.drawRoundRect(
            RectF(0f, 0f, width.toFloat(), height.toFloat()), radius * 2, radius * 2, pTile
        )

        // 空格子
        pTile.color = Palette.p("#3A3841")
        for (r in 0 until n) for (c in 0 until n) {
            canvas.drawRoundRect(
                RectF(cellX(c), cellY(r), cellX(c) + cell, cellY(r) + cell),
                radius, radius, pTile
            )
        }

        if (animating) drawAnimating(canvas) else drawStatic(canvas)
    }

    private fun drawStatic(canvas: Canvas) {
        for (t in board.tiles) {
            val scale = when (t.id) {
                spawnId -> 0.3f + 0.7f * animT      // 从 30% 长到 100%
                popId -> 1f + 0.12f * (1f - animT)  // 合并后缩回来
                else -> 1f
            }
            drawTile(canvas, t.value, t.r, t.c, scale)
        }
    }

    private fun drawAnimating(canvas: Canvas) {
        // 先把"活着的"按插值位置画
        val moved = HashSet<Int>()
        for (s in slides) {
            moved.add(s.id)
            if (s.vanish) {
                // 被吃掉的那块滑到目标格然后淡出。
                // 不淡出的话，它会硬生生消失在其他块落定的那一帧，看着很突兀。
                val x = lerp(s.fromC, s.toC)
                val y = lerp(s.fromR, s.toR)
                val a = (255 * (1f - animT)).toInt().coerceIn(0, 255)
                drawTileXY(canvas, s.value, x, y, 1f, a)
            } else {
                val x = lerp(s.fromC, s.toC)
                val y = lerp(s.fromR, s.toR)
                drawTileXY(canvas, s.value, x, y, 1f)
            }
        }
        // 没动过的原地画
        for (t in board.tiles) {
            if (t.id in moved) continue
            drawTile(canvas, t.value, t.r, t.c, 1f)
        }
    }

    private fun lerp(from: Int, to: Int) = from + (to - from) * animT

    private fun drawTile(canvas: Canvas, value: Int, r: Int, c: Int, scale: Float) =
        drawTileXY(canvas, value, c.toFloat(), r.toFloat(), scale)

    /**
     * alpha 必须单独传，不能用 pTile.alpha 设 ——
     * `pTile.color = colorOf(value)` 会把 alpha 重置回 255
     * （颜色值本身自带 alpha 位），被吃掉的那块就不会淡出，直接凭空消失。
     */
    private fun drawTileXY(
        canvas: Canvas, value: Int, col: Float, row: Float, scale: Float, alpha: Int = 255
    ) {
        val x = originX + col * (cell + gap)
        val y = originY + row * (cell + gap)
        val half = cell / 2f
        val cx = x + half
        val cy = y + half
        val w = cell * scale
        val rect = RectF(cx - w / 2f, cy - w / 2f, cx + w / 2f, cy + w / 2f)
        val radius = cell * 0.12f

        pTile.color = colorOf(value)
        pTile.alpha = alpha.coerceIn(0, 255)
        canvas.drawRoundRect(rect, radius, radius, pTile)

        // 字号随位数缩小，否则 1024/2048 会顶出格子
        val digits = value.toString().length
        val base = when (digits) {
            1, 2 -> cell * 0.48f
            3 -> cell * 0.40f
            4 -> cell * 0.32f
            else -> cell * 0.26f
        }
        pText.textSize = base
        // 文字颜色也要带同样的 alpha，否则方块淡出了数字还挂着
        val tc = textColorOf(value)
        pText.color = if (alpha >= 255) tc else Color.argb(alpha, Color.red(tc), Color.green(tc), Color.blue(tc))
        val fm = pText.fontMetrics
        canvas.drawText(
            value.toString(), cx, cy - (fm.ascent + fm.descent) / 2f, pText
        )
    }

    // ---------- 手势 ----------

    private var downX = 0f
    private var downY = 0f
    private var downT = 0L

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (animating) return true   // 动画期间不接受新输入，避免画面跳
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downT = System.currentTimeMillis()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                // 判"滑得够远"要用**主轴**位移（max），不能用 min。
                // 用 min 的话，往右猛滑 200px 同时手指抖了 8px，min 取到 8，
                // 就被当成"没滑动"——越干脆的滑动反而越容易被吞掉。
                if (max(abs(dx), abs(dy)) < width * 0.06f) return true
                val dir = if (abs(dx) > abs(dy)) {
                    if (dx > 0) Dir.RIGHT else Dir.LEFT
                } else {
                    if (dy > 0) Dir.DOWN else Dir.UP
                }
                performMove(dir)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** 执行一次移动并播动画。外部（键盘/按钮）也能调。 */
    fun performMove(dir: Dir) {
        if (animating) return
        // 先抓快照再洗手：move 一旦跑起来盘面就变了
        onBeforeMove?.invoke()
        // 滑之前记下场上最大块 —— 判断"这一下有没有合出史无前例的大块"要用它。
        // 不能等 move() 之后再读：那时 prev 已经是新的了，永远判不出涨价。
        val maxBefore = board.tiles.maxOfOrNull { it.value } ?: 0
        val result = board.move(dir)
        if (!result.changed) return

        slides.clear()
        slides.addAll(result.slides)
        spawnId = result.spawned?.id ?: -1
        popId = slides.lastOrNull { it.vanish }?.toId ?: -1

        animating = true
        animator?.cancel()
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
                    startPop()
                }
            })
            start()
        }
        onStateChanged?.invoke()
        onMoveFx?.invoke(
            MoveFx(
                merged = slides.count { it.vanish },
                maxValue = board.tiles.maxOfOrNull { it.value } ?: 0,
                prevMaxValue = maxBefore,
                won = result.won,
                over = result.over
            )
        )
        if (result.won) onWin?.invoke()
        if (result.over) onOver?.invoke()
    }

    private fun startPop() {
        if (spawnId < 0 && popId < 0) {
            invalidate()
            return
        }
        animT = 0f
        popAnimator?.cancel()
        popAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = POP_MS
            addUpdateListener {
                animT = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    spawnId = -1
                    popId = -1
                    animT = 1f
                    invalidate()
                }
            })
            start()
        }
    }

    /** 重开时把动画状态清干净，否则新盘面会带着上一局的 spawnId 缩放。 */
    fun resetAnimState() {
        animator?.cancel()
        popAnimator?.cancel()
        animating = false
        animT = 1f
        spawnId = -1
        popId = -1
        slides.clear()
        invalidate()
    }
}