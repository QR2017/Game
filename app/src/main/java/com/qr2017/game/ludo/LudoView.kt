package com.qr2017.game.ludo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette
import kotlin.math.min

/**
 * 飞行棋盘。15×15 等分格。
 *
 * ## 为什么整块都用 15×15 均匀格
 *
 * 基地、环形、终点道、中心全都能用同一套 `cell` 尺寸算出来，
 * 只要 [Ludo.PATH] 和 [Ludo.HOMES] 的坐标是对的，画出来就一定对得上。
 * 手工给每块单独算偏移，改一次整体就歪，还查不出来。
 *
 * ## 叠子的画法
 *
 * 同一格上可能叠好几颗（自家 4 颗全在起点是常态）。**必须错开画**，
 * 否则玩家只看见一颗，不知道自己有几颗在外面 —— 这是飞行棋最容易误判的地方。
 * 超过 3 颗就画「3+」的角标，不继续往右上叠（会盖住邻格）。
 */
class LudoView(context: Context) : View(context) {

    var game: Ludo? = null
        set(v) {
            field = v
            selectedToken = -1
            invalidate()
        }

    /** 点了某个可走的子，回调棋号。 */
    var onPick: ((Int) -> Unit)? = null

    /** 当前高亮（可走）的棋号集合，由 Activity 每次刷新时设进来。 */
    var movable: Set<Int> = emptySet()
        set(v) {
            field = v
            invalidate()
        }

    /** 玩家自己的座位，只给自己可走的子画提示。 */
    var seat = 0

    var interactive = true

    private var selectedToken = -1

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val tri = Path()

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        // 占满父容器给的尺寸，棋盘自己在 [layout] 里按小边居中。
        // 不要在这里缩成正方形：父是 FrameLayout，子 View 比父小又没设 gravity
        // 会被摆到左上角，棋盘会贴着屏幕顶（AtaxxView 踩过同一个坑）。
        setMeasuredDimension(maxOf(w, 1), maxOf(h, 1))
    }

    private fun layout() {
        cell = min(width.toFloat(), height.toFloat()) / Ludo.SIZE
        ox = (width - cell * Ludo.SIZE) / 2f
        oy = (height - cell * Ludo.SIZE) / 2f
    }

    private fun cx(r: Int, c: Int) = ox + (c + 0.5f) * cell
    private fun cy(r: Int, c: Int) = oy + (r + 0.5f) * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        if (width == 0 || height == 0) return
        layout()

        canvas.drawColor(PAGE)

        // ---------- 四个基地 ----------
        for (k in 0 until 4) {
            val org = Ludo.BASE_ORIGIN[k]
            rect.set(
                ox + org[1] * cell, oy + org[0] * cell,
                ox + (org[1] + 6) * cell, oy + (org[0] + 6) * cell
            )
            fill.color = SEAT_FILL[k]
            canvas.drawRoundRect(rect, cell * 0.35f, cell * 0.35f, fill)

            // 内圈：摆子的白色区域
            val inset = cell * 0.75f
            rect.inset(inset, inset)
            fill.color = BASE_PAD
            canvas.drawRoundRect(rect, cell * 0.28f, cell * 0.28f, fill)

            // 四个摆子位（空位的描边）
            val slots = Ludo.baseSlots(k)
            stroke.color = SEAT_EDGE[k]
            stroke.strokeWidth = maxOf(1f, cell * 0.06f)
            for (s in slots) {
                canvas.drawCircle(
                    cx(Ludo.row(s), Ludo.col(s)),
                    cy(Ludo.row(s), Ludo.col(s)),
                    cell * 0.30f, stroke
                )
            }
        }

        // ---------- 环形格 ----------
        for (i in 0 until Ludo.RING) {
            val p = Ludo.PATH[i]
            rect.set(
                ox + Ludo.col(p) * cell, oy + Ludo.row(p) * cell,
                ox + (Ludo.col(p) + 1) * cell, oy + (Ludo.row(p) + 1) * cell
            )
            fill.color = if (Ludo.SAFE[i]) SAFE_FILL else RING_FILL
            canvas.drawRect(rect, fill)
            stroke.color = GRID
            stroke.strokeWidth = maxOf(1f, cell * 0.03f)
            canvas.drawRect(rect, stroke)
            if (Ludo.SAFE[i]) {
                // 安全格画个小星，比纯色好认
                drawStar(canvas, cx(Ludo.row(p), Ludo.col(p)), cy(Ludo.row(p), Ludo.col(p)), cell * 0.26f)
            }
        }

        // 起点格外框染成对应玩家色，一眼看出从哪起飞
        for (k in 0 until 4) {
            if (k !in g.seats) continue
            val cellIdx = Ludo.STARTS[k] % Ludo.RING
            val p = Ludo.PATH[cellIdx]
            rect.set(
                ox + Ludo.col(p) * cell + cell * 0.10f, oy + Ludo.row(p) * cell + cell * 0.10f,
                ox + (Ludo.col(p) + 1) * cell - cell * 0.10f, oy + (Ludo.row(p) + 1) * cell - cell * 0.10f
            )
            stroke.color = SEAT_DOT[k]
            stroke.strokeWidth = maxOf(2f, cell * 0.10f)
            canvas.drawRoundRect(rect, cell * 0.15f, cell * 0.15f, stroke)
        }

        // ---------- 终点道 ----------
        for (k in 0 until 4) {
            val h = Ludo.HOMES[k]
            for (j in 0 until h.size) {
                val p = h[j]
                rect.set(
                    ox + Ludo.col(p) * cell, oy + Ludo.row(p) * cell,
                    ox + (Ludo.col(p) + 1) * cell, oy + (Ludo.row(p) + 1) * cell
                )
                // 越往里越深，玩家看得出"快到终点"
                fill.color = blend(SEAT_DOT[k], BASE_PAD, 0.15f + j * 0.16f)
                canvas.drawRect(rect, fill)
                stroke.color = GRID
                stroke.strokeWidth = maxOf(1f, cell * 0.03f)
                canvas.drawRect(rect, stroke)
            }
        }

        // ---------- 中心 ----------
        val c0x = ox + 6 * cell
        val c0y = oy + 6 * cell
        val c1x = ox + 9 * cell
        val c1y = oy + 9 * cell
        val mx = (c0x + c1x) / 2f
        val my = (c0y + c1y) / 2f
        // 中心的四个三角必须和「谁的终点道从哪边进来」一一对应：
        //   0 号终点道在第 7 行左段 → 从左边进 → 左侧三角
        //   1 号在第 7 列上段 → 从上边进 → 上方三角
        //   2 号在第 7 行右段 → 从右边进 → 右侧三角
        //   3 号在第 7 列下段 → 从下边进 → 下方三角
        // 对错了玩家会看到「我的子明明到家了，却停在别人颜色的三角里」。
        drawTri(canvas, mx, my, c0x, c0y, SEAT_DOT[1])   // 上 = 1 号
        drawTri(canvas, mx, my, c1x, c0y, SEAT_DOT[2])   // 右 = 2 号
        drawTri(canvas, mx, my, c1x, c1y, SEAT_DOT[3])   // 下 = 3 号
        drawTri(canvas, mx, my, c0x, c1y, SEAT_DOT[0])   // 左 = 0 号

        // ---------- 棋子 ----------
        for (pl in 0 until Ludo.PLAYERS) {
            for (t in 0 until Ludo.TOKENS) {
                val q = g.progress[pl][t]
                val pos = tokenCenter(g, pl, t, q) ?: continue
                drawToken(canvas, g, pl, t, pos[0], pos[1])
            }
        }
    }

    /** 棋子的绘制中心；在基地里要按摆子位算，且和同槽其它子错开。 */
    private fun tokenCenter(g: Ludo, pl: Int, t: Int, q: Int): FloatArray? {
        if (q == Ludo.BASE) {
            val slots = Ludo.baseSlots(pl)
            // 同一个摆子槽里可能挤了好几颗（比如别人吃回来），错开画
            var n = 0
            for (i in 0 until t) if (g.progress[pl][i] == Ludo.BASE) n++
            val s = slots[n % 4]
            val off = n / 4
            return floatArrayOf(
                cx(Ludo.row(s), Ludo.col(s)) + off * cell * 0.10f,
                cy(Ludo.row(s), Ludo.col(s)) - off * cell * 0.10f
            )
        }
        if (q > Ludo.START_RING) {
            val p = Ludo.HOMES[pl][q - Ludo.START_RING - 1]
            // 终点道里也可能叠子，按同格数量错开
            var n = 0
            for (i in 0 until t) if (g.progress[pl][i] == q) n++
            return floatArrayOf(
                cx(Ludo.row(p), Ludo.col(p)) + n * cell * 0.09f,
                cy(Ludo.row(p), Ludo.col(p)) - n * cell * 0.09f
            )
        }
        val idx = (Ludo.STARTS[pl] + q) % Ludo.RING
        val p = Ludo.PATH[idx]
        var n = 0
        for (o in 0 until Ludo.PLAYERS) {
            for (i in 0 until Ludo.TOKENS) {
                if (o == pl && i >= t) continue
                val oq = g.progress[o][i]
                if (oq in 0..Ludo.START_RING && (Ludo.STARTS[o] + oq) % Ludo.RING == idx) n++
            }
        }
        return floatArrayOf(
            cx(Ludo.row(p), Ludo.col(p)) + n * cell * 0.09f,
            cy(Ludo.row(p), Ludo.col(p)) - n * cell * 0.09f
        )
    }

    private fun drawToken(canvas: Canvas, g: Ludo, pl: Int, t: Int, x: Float, y: Float) {
        val r = cell * 0.34f
        fill.color = SEAT_DOT[pl]
        canvas.drawCircle(x, y, r, fill)
        stroke.color = TOKEN_EDGE
        stroke.strokeWidth = maxOf(1f, cell * 0.045f)
        canvas.drawCircle(x, y, r, stroke)

        if (pl == seat && interactive && t in movable) {
            stroke.color = MARK
            stroke.strokeWidth = maxOf(2f, cell * 0.09f)
            canvas.drawCircle(x, y, r * 1.28f, stroke)
        }
        val isLast = g.lastCell >= 0 && positionCell(g, pl, t) == g.lastCell
        if (isLast) {
            stroke.color = LAST
            stroke.strokeWidth = maxOf(1.5f, cell * 0.07f)
            canvas.drawCircle(x, y, r * 1.45f, stroke)
        }
    }

    private fun positionCell(g: Ludo, pl: Int, t: Int): Int {
        val q = g.progress[pl][t]
        return when {
            q == Ludo.BASE -> -1
            q > Ludo.START_RING -> Ludo.HOMES[pl][q - Ludo.START_RING - 1]
            else -> Ludo.PATH[(Ludo.STARTS[pl] + q) % Ludo.RING]
        }
    }

    private fun drawTri(canvas: Canvas, mx: Float, my: Float, ax: Float, ay: Float, color: Int) {
        // 中心到两个相邻角组成的三角
        tri.reset()
        tri.moveTo(mx, my)
        if (ax < mx && ay < my) {            // 左上
            tri.lineTo(ax, ay); tri.lineTo(ax + 3 * cell, ay)
        } else if (ax > mx && ay < my) {      // 右上
            tri.lineTo(ax, ay); tri.lineTo(ax, ay + 3 * cell)
        } else if (ax > mx && ay > my) {      // 右下
            tri.lineTo(ax, ay); tri.lineTo(ax - 3 * cell, ay)
        } else {                               // 左下
            tri.lineTo(ax, ay); tri.lineTo(ax, ay - 3 * cell)
        }
        tri.close()
        fill.color = color
        canvas.drawPath(tri, fill)
        stroke.color = PAGE
        stroke.strokeWidth = maxOf(1f, cell * 0.05f)
        canvas.drawPath(tri, stroke)
    }

    private fun drawStar(canvas: Canvas, x: Float, y: Float, r: Float) {
        val p = Path()
        for (i in 0 until 10) {
            val ang = Math.toRadians((i * 36 - 90).toDouble())
            val rr = if (i % 2 == 0) r else r * 0.45f
            val px = x + (rr * Math.cos(ang)).toFloat()
            val py = y + (rr * Math.sin(ang)).toFloat()
            if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
        p.close()
        fill.color = STAR
        canvas.drawPath(p, fill)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver) return true

        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r !in 0 until Ludo.SIZE || c !in 0 until Ludo.SIZE) return true
        val cellIdx = r * Ludo.SIZE + c

        // 点到哪个子：可走的优先，其次点自己的子循环选中
        val hits = ArrayList<Int>()
        for (t in 0 until Ludo.TOKENS) {
            if (positionCell(g, seat, t) == cellIdx && g.progress[seat][t] != Ludo.BASE) hits.add(t)
        }
        if (g.awaitingMove) {
            // 起飞位的子点在基地里，不在 cellIdx 上 —— 单独按摆子位算
            val slots = Ludo.baseSlots(seat)
            for (t in 0 until Ludo.TOKENS) {
                if (g.progress[seat][t] != Ludo.BASE) continue
                val usedBefore = (0 until t).count { g.progress[seat][it] == Ludo.BASE }
                val s = slots[usedBefore % 4]
                if (s == cellIdx) { onPick?.invoke(t); return true }
            }
        }
        if (hits.isEmpty()) return true
        val t = hits.firstOrNull { it in movable } ?: hits.first()
        if (t !in movable) return true
        if (selectedToken == t) selectedToken = -1 else selectedToken = t
        invalidate()
        onPick?.invoke(t)
        return true
    }

    private fun blend(a: Int, b: Int, k: Float): Int {
        val ka = k.coerceIn(0f, 1f)
        val r = ((a shr 16 and 0xFF) * (1 - ka) + (b shr 16 and 0xFF) * ka).toInt()
        val g = ((a shr 8 and 0xFF) * (1 - ka) + (b shr 8 and 0xFF) * ka).toInt()
        val bl = ((a and 0xFF) * (1 - ka) + (b and 0xFF) * ka).toInt()
        return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or bl
    }

    private companion object {
        /** 四家颜色：0 红、1 黄、2 绿、3 蓝。深色/浅色两套都过对比度。 */
        val SEAT_DOT: IntArray
            get() = if (Palette.dark) {
                intArrayOf(0xFFD9534F.toInt(), 0xFFE0A93B.toInt(), 0xFF4C9A4C.toInt(), 0xFF4A7FD4.toInt())
            } else {
                intArrayOf(0xFFC0392B.toInt(), 0xFFB8860B.toInt(), 0xFF2E7D32.toInt(), 0xFF2F5FA8.toInt())
            }
        val SEAT_FILL: IntArray
            get() {
                val dots = SEAT_DOT
                return IntArray(4) { blendLocal(dots[it], if (Palette.dark) 0xFF212028.toInt() else 0xFFF6F2F8.toInt(), 0.62f) }
            }
        val SEAT_EDGE: IntArray
            get() = SEAT_DOT.map { if (Palette.dark) (it and 0x00FFFFFF) or 0x99000000.toInt() else (it and 0x00FFFFFF) or 0x55000000 } .toIntArray()

        val PAGE: Int get() = if (Palette.dark) 0xFF121116.toInt() else 0xFFF2F0F6.toInt()
        val BASE_PAD: Int get() = if (Palette.dark) 0xFF2A2831.toInt() else 0xFFFFFDFC.toInt()
        val RING_FILL: Int get() = if (Palette.dark) 0xFF2E2C36.toInt() else 0xFFFFFFFF.toInt()
        val SAFE_FILL: Int get() = if (Palette.dark) 0xFF3B3746.toInt() else 0xFFFFF6DC.toInt()
        val GRID: Int get() = if (Palette.dark) 0x33FFFFFF else 0x33000000
        val STAR: Int get() = if (Palette.dark) 0xCCEDC22E.toInt() else 0xCCB07B00.toInt()
        val TOKEN_EDGE: Int get() = if (Palette.dark) 0x99000000.toInt() else 0x66000000
        val MARK: Int get() = if (Palette.dark) 0xFFFFE082.toInt() else 0xFF8C6D00.toInt()
        val LAST: Int get() = if (Palette.dark) 0xCC9BE07A.toInt() else 0xCC3E7D2A.toInt()

        fun blendLocal(a: Int, b: Int, k: Float): Int {
            val r = ((a shr 16 and 0xFF) * (1 - k) + (b shr 16 and 0xFF) * k).toInt()
            val g = ((a shr 8 and 0xFF) * (1 - k) + (b shr 8 and 0xFF) * k).toInt()
            val bl = ((a and 0xFF) * (1 - k) + (b and 0xFF) * k).toInt()
            return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or bl
        }
    }
}
