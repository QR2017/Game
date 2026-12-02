package com.qr2017.game.minesweeper

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Fx
import kotlin.math.min

/**
 * 自绘扫雷棋盘。
 *
 * 用自绘而不是 GridLayout 排一堆 Button：16×16 = 256 个 View，
 * 每次重开都要重建，低端机上能明显卡一下；一次 draw 全画完没有这个问题。
 * 而且长按插旗自己做手势判断比挂 256 个 OnLongClickListener 更可控。
 */
class MinesweeperView(ctx: Context) : View(ctx) {

    companion object {
        /** 经典数字配色。认不出数字颜色的人很多，这组配色是扫雷的通用语言。 */
        private fun numColor(n: Int): Int = when (n) {
            1 -> Palette.p("#1976D2")
            2 -> Palette.p("#388E3C")
            3 -> Palette.p("#D32F2F")
            4 -> Palette.p("#7B1FA2")
            5 -> Palette.p("#F57C00")
            6 -> Palette.p("#0097A7")
            7 -> Palette.p("#455A64")
            else -> Palette.p("#757575")
        }

        // 未翻开格：上亮下暗的渐变做“凸起”质感。
        // 原来 #4A4750/#3A3841 跟翻开格 #2A2830 只差 1.60:1 —— 扫雷最核心的
        // “这格翻没翻开”直接看不出来，等于看不到盘面。
        // 用 getter 不用 const，因为深浅两套必须各给一个值。
        val HIDDEN_TOP: String get() = if (Palette.dark) "#78748A" else "#847F8C"
        val HIDDEN_BOTTOM: String get() = if (Palette.dark) "#68647A" else "#767180"
        private const val OPEN_BG = "#2A2830"
        private const val FLAG_RED = "#E53935"
        private const val MINE_DARK = "#212026"
    }

    var game: Minesweeper = Minesweeper()
        set(value) {
            field = value
            invalidate()
        }

    /** 状态变化（翻开了、输了、赢了）时通知上层更新计数和计时。 */
    var onStateChanged: (() -> Unit)? = null

    /** 震动/音效。为 null 时退化成系统默认反馈。 */
    var fx: Fx? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val flagPath = Path()

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    /** 被踩中的那颗雷，画成红底，让用户看清自己点错了哪一格。 */
    private var boomR = -1
    private var boomC = -1

    // 长按判定
    private val handler = Handler(Looper.getMainLooper())
    private var longPressed = false
    private var downR = -1
    private var downC = -1
    private val longPressRunnable = Runnable {
        if (downR >= 0) {
            longPressed = true
            if (game.toggleFlag(downR, downC)) {
                feedback()
                invalidate()
                onStateChanged?.invoke()
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED)
            (w * game.rows / game.cols) else MeasureSpec.getSize(heightMeasureSpec)

        // 格子必须是方的（否则数字被拉扁），但**不能按正方形棋盘算**。
        // 旧写法边长取 min(w, h)，高级是 16 行 × 20 列的非方形盘，
        // 竖屏下宽度一卡，格子就按 20 列平分 —— 高度方向空出一大片没人用，
        // 玩家看到的就是"格子又小又挤，上下却留着白"。
        //
        // 正确做法：宽、高各算一次"能容纳的最大格子边长"，取小的那个。
        // 哪一边是短板就用哪一边铺满，另一边自然用完。
        val cellByW = w.toFloat() / game.cols
        val cellByH = h.toFloat() / game.rows
        val cellSize = min(cellByW, cellByH)
        setMeasuredDimension(
            (cellSize * game.cols).toInt().coerceAtMost(w),
            (cellSize * game.rows).toInt().coerceAtMost(h)
        )
    }

    private fun layoutGrid() {
        // 行列分别算，非方形盘面才不会把格子压扁
        cell = min(
            width.toFloat() / game.cols,
            height.toFloat() / game.rows
        )
        // 铺不满的那一维居中，空隙左右/上下对半分，看着不偏
        originX = (width - cell * game.cols) / 2f
        originY = (height - cell * game.rows) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        layoutGrid()
        val radius = cell * 0.12f
        val inset = cell * 0.04f

        for (r in 0 until game.rows) {
            for (c in 0 until game.cols) {
                val x = originX + c * cell
                val y = originY + r * cell
                val box = RectF(x + inset, y + inset, x + cell - inset, y + cell - inset)
                val st = game.cellState(r, c)
                val isBoom = (r == boomR && c == boomC)

                when (st) {
                    CellState.HIDDEN -> {
                        // 用上下渐变暗示"凸起"，翻开的用平色暗示"凹陷"。
                        // 扫雷的质感全靠这一点，不做的话看着像一堆色块。
                        p.shader = android.graphics.LinearGradient(
                            0f, box.top, 0f, box.bottom,
                            Palette.p(HIDDEN_TOP), Palette.p(HIDDEN_BOTTOM),
                            android.graphics.Shader.TileMode.CLAMP
                        )
                        canvas.drawRoundRect(box, radius, radius, p)
                        p.shader = null
                    }

                    CellState.FLAG -> {
                        p.shader = android.graphics.LinearGradient(
                            0f, box.top, 0f, box.bottom,
                            Palette.p(HIDDEN_TOP), Palette.p(HIDDEN_BOTTOM),
                            android.graphics.Shader.TileMode.CLAMP
                        )
                        canvas.drawRoundRect(box, radius, radius, p)
                        p.shader = null
                        drawFlag(canvas, box)
                    }

                    CellState.OPEN -> {
                        if (isBoom) {
                            p.color = Palette.p("#C62828")
                        } else {
                            p.color = Palette.p(OPEN_BG)
                        }
                        canvas.drawRoundRect(box, radius, radius, p)

                        if (game.mineAt(r, c)) {
                            drawMine(canvas, box)
                        } else {
                            val n = game.adjAt(r, c)
                            if (n > 0) {
                                pText.color = numColor(n)
                                pText.textSize = cell * 0.58f
                                val fm = pText.fontMetrics
                                canvas.drawText(
                                    n.toString(),
                                    box.centerX(),
                                    box.centerY() - (fm.ascent + fm.descent) / 2f,
                                    pText
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** 旗：一根杆 + 一个三角。纯几何画，不依赖 emoji（不同机型 emoji 差异很大）。 */
    private fun drawFlag(canvas: Canvas, box: RectF) {
        val w = box.width()
        val poleX = box.centerX() + w * 0.04f
        p.color = Palette.p("#BDBDBD")
        p.strokeWidth = w * 0.07f
        p.style = Paint.Style.STROKE
        canvas.drawLine(
            poleX, box.top + w * 0.18f,
            poleX, box.bottom - w * 0.16f, p
        )
        p.style = Paint.Style.FILL

        flagPath.reset()
        flagPath.moveTo(poleX, box.top + w * 0.18f)
        flagPath.lineTo(poleX, box.top + w * 0.50f)
        flagPath.lineTo(box.left + w * 0.22f, box.top + w * 0.34f)
        flagPath.close()
        p.color = Palette.p(FLAG_RED)
        canvas.drawPath(flagPath, p)

        // 底座
        p.color = Palette.p("#9E9E9E")
        canvas.drawRoundRect(
            RectF(box.left + w * 0.18f, box.bottom - w * 0.20f,
                box.right - w * 0.18f, box.bottom - w * 0.14f),
            w * 0.03f, w * 0.03f, p
        )
    }

    /** 雷：一个圆 + 八根刺 + 一点高光。 */
    private fun drawMine(canvas: Canvas, box: RectF) {
        val cx = box.centerX()
        val cy = box.centerY()
        val r = box.width() * 0.26f
        p.color = Palette.p(MINE_DARK)
        p.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, r, p)

        p.strokeWidth = r * 0.30f
        p.color = Palette.p(MINE_DARK)
        p.style = Paint.Style.STROKE
        for (i in 0 until 8) {
            val a = Math.PI * i / 4.0
            val x1 = cx + (r * 1.05f * Math.cos(a)).toFloat()
            val y1 = cy + (r * 1.05f * Math.sin(a)).toFloat()
            val x2 = cx + (r * 1.45f * Math.cos(a)).toFloat()
            val y2 = cy + (r * 1.45f * Math.sin(a)).toFloat()
            canvas.drawLine(x1, y1, x2, y2, p)
        }
        p.style = Paint.Style.FILL

        // 高光：没有它的话深色圆在深色背景上糊成一团
        p.color = Palette.p("#6E6C7A")
        canvas.drawCircle(cx - r * 0.3f, cy - r * 0.3f, r * 0.22f, p)
    }

    private fun cellAt(x: Float, y: Float): Pair<Int, Int>? {
        if (cell <= 0f) return null
        val c = ((x - originX) / cell).toInt()
        val r = ((y - originY) / cell).toInt()
        if (r !in 0 until game.rows || c !in 0 until game.cols) return null
        return r to c
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val at = cellAt(event.x, event.y) ?: return true
                downR = at.first
                downC = at.second
                longPressed = false
                // 长按 350ms 插旗。350 是"明显按住"和"手滑停顿"之间的分界，
                // 用系统的 500ms 会让人以为没反应而重复按。
                handler.postDelayed(longPressRunnable, 350)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                // 手指移出原格子就取消长按，避免想滑动却误插旗
                val at = cellAt(event.x, event.y)
                if (at == null || at.first != downR || at.second != downC) {
                    handler.removeCallbacks(longPressRunnable)
                    downR = -1
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                if (longPressed) {
                    downR = -1
                    return true
                }
                val at = cellAt(event.x, event.y)
                downR = -1
                if (at == null) return true
                val (r, c) = at
                val wasPlaying = game.gameState == GameState.PLAYING
                if (!game.open(r, c)) return true
                if (game.gameState == GameState.LOST) {
                    boomR = r
                    boomC = c
                    game.revealAllMines()
                }
                feedback()
                invalidate()
                if (wasPlaying) onStateChanged?.invoke()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                downR = -1
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** 每次有效操作给一下轻震动。没有反馈的扫雷玩起来很"闷"。 */
    private fun feedback() {
        val f = fx
        if (f != null) {
            f.buzz(12)
        } else {
            runCatching {
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            }
        }
    }

    fun newGame(g: Minesweeper) {
        handler.removeCallbacks(longPressRunnable)
        boomR = -1
        boomC = -1
        game = g
    }
}