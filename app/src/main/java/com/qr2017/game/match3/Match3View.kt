package com.qr2017.game.match3

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 三消的自绘板。
 *
 * ## 交互用「点两个相邻格」而不是拖动
 *
 * 拖动要处理「从哪开始、拖到哪、松手时算不算」，在格子上容易误判
 * （手一抖就从 A 拖到 B 又滑回 A）。点两次更明确：第一次选中高亮，
 * 第二次点相邻格就交换；点非相邻格则改选。误操作率明显低。
 *
 * ## 消除动画
 *
 * 只做「被消掉的格子闪一下再消失」—— 真正的下落动画需要逐格插值，
 * 在 1 核机器上是每秒几十次全盘重绘，会卡。静态一帧 + 高亮已经足够看懂。
 */
class Match3View(context: Context) : View(context) {

    var game: Match3? = null

    /** 交换成功 / 无效时回调（Activity 用来说音效、弹提示）。 */
    var onSwap: ((Match3.SwapResult) -> Unit)? = null

    /** 回调「不能动」的次数，Activity 用来做「这个方向不行」的提示。 */
    var onInvalid: (() -> Unit)? = null

    /** 被选中的格子下标，-1 表示没选。 */
    private var sel = -1

    /** 刚消掉、还在闪的格子。 */
    private var flash: Set<Int> = emptySet()
    private var flashAlpha = 0f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    fun clearSelection() {
        sel = -1
        invalidate()
    }

    fun showFlash(cells: Set<Int>) {
        flash = cells
        flashAlpha = 1f
        invalidate()
        postDelayed({ flash = emptySet(); flashAlpha = 0f; invalidate() }, 180)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val g = game ?: return false
        if (e.actionMasked != MotionEvent.ACTION_DOWN) return true

        val (row, col) = hit(e.x, e.y) ?: run {
            sel = -1
            invalidate()
            return true
        }
        val i = row * g.cols + col

        if (sel < 0) {
            sel = i
            invalidate()
            return true
        }
        if (sel == i) {
            sel = -1
            invalidate()
            return true
        }

        val r1 = sel / g.cols
        val c1 = sel % g.cols
        if (!g.adjacent(r1, c1, row, col)) {
            // 点了个远格：改成选中它，比「什么都不做」更符合直觉
            sel = i
            invalidate()
            return true
        }

        sel = -1
        val res = g.swap(r1, c1, row, col)
        if (!res.ok) {
            onInvalid?.invoke()
            invalidate()
            return true
        }
        onSwap?.invoke(res)
        invalidate()
        return true
    }

    /** 屏幕坐标 → 格子（越界返回 null）。 */
    private fun hit(x: Float, y: Float): Pair<Int, Int>? {
        val g = game ?: return null
        val geo = geometry()
        val c = ((x - geo[0]) / geo[2]).toInt()
        val rw = ((y - geo[1]) / geo[2]).toInt()
        if (c !in 0 until g.cols || rw !in 0 until g.rows) return null
        return rw to c
    }

    /**
     * 棋盘几何：`[originX, originY, cell, 总边长]`。
     *
     * **格子必须是正方形**，否则玩家难以判断「是不是相邻」。
     * 取宽高里较小的一边定格，然后居中。
     */
    private fun geometry(): FloatArray {
        val g = game ?: return floatArrayOf(0f, 0f, 1f, 1f)
        val w = width.toFloat()
        val h = height.toFloat()
        val cell = minOf(w / g.cols, h / g.rows)
        val boardW = cell * g.cols
        val boardH = cell * g.rows
        return floatArrayOf((w - boardW) / 2f, (h - boardH) / 2f, cell, boardW)
    }

    override fun onDraw(canvas: Canvas) {
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(Palette.p("#16151A"))

        val geo = geometry()
        val ox = geo[0]
        val oy = geo[1]
        val cell = geo[2]

        for (row in 0 until g.rows) {
            for (col in 0 until g.cols) {
                val i = row * g.cols + col
                val v = g.board[i]
                if (v < 0) continue
                val l = ox + col * cell + cell * 0.06f
                val t = oy + row * cell + cell * 0.06f
                r.set(l, t, l + cell * 0.88f, t + cell * 0.88f)

                p.color = COLORS[v % COLORS.size]
                if (i in flash) {
                    // 闪光时叠一层白，避免「消失了但看不出是哪几颗」
                    p.color = blend(p.color, 0xFFFFFFFF.toInt(), flashAlpha * 0.7f)
                }
                canvas.drawRoundRect(r, cell * 0.22f, cell * 0.22f, p)

                // 选中：加一圈亮边
                if (i == sel) {
                    p.color = Palette.p("#F2F1F5")
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = cell * 0.07f
                    canvas.drawRoundRect(r, cell * 0.22f, cell * 0.22f, p)
                    p.style = Paint.Style.FILL
                }

                // 高光：一个不透明度低的白色小椭圆，让方块看着有体积
                p.color = 0x22FFFFFF
                canvas.drawRoundRect(
                    RectF(
                        r.left + cell * 0.10f, r.top + cell * 0.10f,
                        r.right - cell * 0.34f, r.top + cell * 0.30f
                    ),
                    cell * 0.08f, cell * 0.08f, p
                )
            }
        }
    }

    /** 简单线性混色（用于闪光）。 */
    private fun blend(base: Int, over: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val rr = (((base ushr 16 and 0xFF) * (1 - k)) + ((over ushr 16 and 0xFF) * k)).toInt()
        val gg = (((base ushr 8 and 0xFF) * (1 - k)) + ((over ushr 8 and 0xFF) * k)).toInt()
        val bb = ((base and 0xFF) * (1 - k) + (over and 0xFF) * k).toInt()
        return (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
    }

    private companion object {
        /**
         * 六种颜色。
         *
         * 挑的是**色相分散**的六种，且亮度接近 —— 三消要靠颜色区分，
         * 如果两种颜色只差亮度，色弱玩家（约 8% 男性）就分不出。
         * 深色底上一律用中高明度，避免「深蓝和黑分不清」。
         */
        val COLORS = intArrayOf(
            0xFFE0574F.toInt(), // 红
            0xFFEDC22E.toInt(), // 黄
            0xFF66C46A.toInt(), // 绿
            0xFF5B8DEF.toInt(), // 蓝
            0xFFB57BE0.toInt(), // 紫
            0xFFF08A3C.toInt(), // 橙
        )
    }
}
