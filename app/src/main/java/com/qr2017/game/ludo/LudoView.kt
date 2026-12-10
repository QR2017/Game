package com.qr2017.game.ludo

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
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
 * ## 一眼要能看出是「中国式飞行棋」
 *
 * 用户第一版反馈：基地太大、跑道不是四色循环、看不见飞行。这三条都是**画法**问题，
 * 几何本来就是对的（52 环 + 4×5 终点道 + 4×36 基地 + 3×3 中心 = 225）。
 *
 * 1. **跑道四色循环**：第 i 格颜色 = `i % 4`，红→黄→蓝→绿 无限循环。
 *    四家起点 0/13/26/39 正好各落在一种颜色上，于是「自己的颜色格」就是隔 3 格一个。
 * 2. **飞机格**：自己颜色的进度 16 那格画一个 ✈，虚线直连到进度 28 的落点 ——
 *    这条虚线就是「飞行」的全部视觉依据，没有它玩家不知道能飞。
 * 3. **基地缩小**：仍占 6×6 的地盘（否则面积凑不满 225），但**只画内缩 1 格的圆角色块**，
 *    视觉上让给跑道。原来整块 6×6 涂满色，屏幕上看就是四大块色斑压着棋盘。
 *
 * ## 叠子必须错开画
 *
 * 同色 4 颗全在基地是常态；落在一格也允许叠。不错开就只看见一颗，
 * 玩家会以为自己只剩一颗在外面。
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

    /** 当前可走的棋号集合。 */
    var movable: Set<Int> = emptySet()
        set(v) {
            field = v
            invalidate()
        }

    /** 玩家的座位，只给自己可走的子画提示。 */
    var seat = 0

    var interactive = true

    private var selectedToken = -1

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val path = Path()

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        // 占满父容器，棋盘在 layout() 里按小边居中。
        // 不要在这里缩成正方形：父是 FrameLayout，子 View 比父小又没设 gravity
        // 会被摆到左上角，棋盘贴着屏幕顶（AtaxxView 踩过同一个坑）。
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

        drawBases(canvas)
        drawRing(canvas, g)
        drawFlights(canvas)
        drawHomes(canvas)
        drawCenter(canvas)
        drawTokens(canvas, g)
    }

    // ---------- 基地 ----------

    private fun drawBases(canvas: Canvas) {
        for (k in 0 until Ludo.PLAYERS) {
            val org = Ludo.BASE_ORIGIN[k]
            // 地盘是 6×6，但只画内缩 1 格的色块：视觉上基地变小，跑道变主角。
            rect.set(
                ox + (org[1] + 0.9f) * cell, oy + (org[0] + 0.9f) * cell,
                ox + (org[1] + 5.1f) * cell, oy + (org[0] + 5.1f) * cell
            )
            fill.color = blend(SEAT[k], PAGE, 0.80f)
            canvas.drawRoundRect(rect, cell * 0.55f, cell * 0.55f, fill)
            stroke.color = blend(SEAT[k], PAGE, 0.45f)
            stroke.strokeWidth = maxOf(1.5f, cell * 0.07f)
            canvas.drawRoundRect(rect, cell * 0.55f, cell * 0.55f, stroke)

            // 四个摆子位
            stroke.color = SEAT[k]
            stroke.strokeWidth = maxOf(1f, cell * 0.07f)
            for (s in Ludo.baseSlots(k)) {
                canvas.drawCircle(
                    cx(Ludo.row(s), Ludo.col(s)),
                    cy(Ludo.row(s), Ludo.col(s)),
                    cell * 0.36f, stroke
                )
            }
        }
    }

    // ---------- 环形跑道 ----------

    private fun drawRing(canvas: Canvas, g: Ludo) {
        for (i in 0 until Ludo.RING) {
            val p = Ludo.PATH[i]
            val l = ox + Ludo.col(p) * cell
            val t = oy + Ludo.row(p) * cell
            rect.set(l, t, l + cell, t + cell)

            // 四色循环：i % 4 → 红/黄/蓝/绿
            fill.color = RING[Ludo.cellColor(i)]
            canvas.drawRect(rect, fill)
            stroke.color = GRID
            stroke.strokeWidth = maxOf(1f, cell * 0.035f)
            canvas.drawRect(rect, stroke)

            // 当前行动方的「自己颜色格」加一圈细边 —— 跳跃落点一眼可辨。
            val who = g.turn
            if (who in g.seats && Ludo.isOwnColor(who, qOfRing(who, i))) {
                rect.set(l + cell * 0.13f, t + cell * 0.13f, l + cell * 0.87f, t + cell * 0.87f)
                stroke.color = blend(SEAT[who], RING[Ludo.cellColor(i)], 0.25f)
                stroke.strokeWidth = maxOf(1f, cell * 0.075f)
                canvas.drawRoundRect(rect, cell * 0.16f, cell * 0.16f, stroke)
            }
        }

        // 起点格：画一个实心小圆点，标出每家从哪起飞
        for (k in 0 until Ludo.PLAYERS) {
            val idx = Ludo.STARTS[k]
            val p = Ludo.PATH[idx]
            fill.color = SEAT[k]
            canvas.drawCircle(cx(Ludo.row(p), Ludo.col(p)), cy(Ludo.row(p), Ludo.col(p)), cell * 0.22f, fill)
            stroke.color = PAGE
            stroke.strokeWidth = maxOf(1f, cell * 0.05f)
            canvas.drawCircle(cx(Ludo.row(p), Ludo.col(p)), cy(Ludo.row(p), Ludo.col(p)), cell * 0.22f, stroke)
        }
    }

    /** 环格 `ring` 对某家来说的进度（可能是负数，取模回 0..51）。 */
    private fun qOfRing(who: Int, ring: Int): Int =
        Math.floorMod(ring - Ludo.STARTS[who], Ludo.RING)

    // ---------- 飞行虚线 + 飞机图标 ----------

    private fun drawFlights(canvas: Canvas) {
        stroke.color = FLIGHT
        stroke.strokeWidth = maxOf(1.5f, cell * 0.09f)
        stroke.pathEffect = DashPathEffect(floatArrayOf(cell * 0.34f, cell * 0.30f), 0f)

        for (k in 0 until Ludo.PLAYERS) {
            val fromRing = (Ludo.STARTS[k] + Ludo.PLANE_FROM) % Ludo.RING
            val toRing = (Ludo.STARTS[k] + Ludo.PLANE_TO) % Ludo.RING
            val a = Ludo.PATH[fromRing]
            val b = Ludo.PATH[toRing]
            path.reset()
            path.moveTo(cx(Ludo.row(a), Ludo.col(a)), cy(Ludo.row(a), Ludo.col(a)))
            path.lineTo(cx(Ludo.row(b), Ludo.col(b)), cy(Ludo.row(b), Ludo.col(b)))
            canvas.drawPath(path, stroke)

            // 落点画个小箭头感（三角），指向飞行方向
            val ang = Math.atan2(
                (cy(Ludo.row(b), Ludo.col(b)) - cy(Ludo.row(a), Ludo.col(a))).toDouble(),
                (cx(Ludo.row(b), Ludo.col(b)) - cx(Ludo.row(a), Ludo.col(a))).toDouble()
            )
            drawPlaneArrow(canvas, cx(Ludo.row(b), Ludo.col(b)), cy(Ludo.row(b), Ludo.col(b)), ang, k)
            // 起点画飞机图标
            drawPlaneIcon(canvas, cx(Ludo.row(a), Ludo.col(a)), cy(Ludo.row(a), Ludo.col(a)), ang, k)
        }
        stroke.pathEffect = null
    }

    private fun drawPlaneIcon(canvas: Canvas, x: Float, y: Float, ang: Double, k: Int) {
        val s = cell * 0.30f
        path.reset()
        // 朝 ang 方向的简笔飞机：机身三角 + 两翼
        fun pt(dx: Float, dy: Float): FloatArray {
            val rx = (dx * Math.cos(ang) - dy * Math.sin(ang)).toFloat()
            val ry = (dx * Math.sin(ang) + dy * Math.cos(ang)).toFloat()
            return floatArrayOf(x + rx, y + ry)
        }
        val nose = pt(s, 0f)
        val lw = pt(-s * 0.5f, s * 0.62f)
        val tail = pt(-s * 0.18f, 0f)
        val rw = pt(-s * 0.5f, -s * 0.62f)
        path.moveTo(nose[0], nose[1])
        path.lineTo(lw[0], lw[1])
        path.lineTo(tail[0], tail[1])
        path.lineTo(rw[0], rw[1])
        path.close()
        fill.color = SEAT[k]
        canvas.drawPath(path, fill)
        stroke.color = PAGE
        stroke.strokeWidth = maxOf(1f, cell * 0.05f)
        canvas.drawPath(path, stroke)
    }

    private fun drawPlaneArrow(canvas: Canvas, x: Float, y: Float, ang: Double, k: Int) {
        val s = cell * 0.22f
        val rx = (Math.cos(ang) * s).toFloat()
        val ry = (Math.sin(ang) * s).toFloat()
        val px = (-Math.sin(ang) * s * 0.7f).toFloat()
        val py = (Math.cos(ang) * s * 0.7f).toFloat()
        path.reset()
        path.moveTo(x + rx, y + ry)
        path.lineTo(x - rx + px, y - ry + py)
        path.lineTo(x - rx - px, y - ry - py)
        path.close()
        fill.color = blend(SEAT[k], PAGE, 0.35f)
        canvas.drawPath(path, fill)
    }

    // ---------- 终点道 ----------

    private fun drawHomes(canvas: Canvas) {
        for (k in 0 until Ludo.PLAYERS) {
            val h = Ludo.HOMES[k]
            for (j in 0 until h.size) {
                val p = h[j]
                val l = ox + Ludo.col(p) * cell
                val t = oy + Ludo.row(p) * cell
                rect.set(l, t, l + cell, t + cell)
                // 越往里越接近玩家色，看得出「快到终点」
                fill.color = blend(SEAT[k], PAGE, 0.72f - j * 0.13f)
                canvas.drawRect(rect, fill)
                stroke.color = blend(SEAT[k], PAGE, 0.30f)
                stroke.strokeWidth = maxOf(1f, cell * 0.035f)
                canvas.drawRect(rect, stroke)
            }
        }
    }

    // ---------- 中心 ----------

    private fun drawCenter(canvas: Canvas) {
        val x0 = ox + 6 * cell
        val y0 = oy + 6 * cell
        val x1 = ox + 9 * cell
        val y1 = oy + 9 * cell
        val mx = (x0 + x1) / 2f
        val my = (y0 + y1) / 2f
        // 三角与终点道入口一一对应：0 左、1 上、2 右、3 下
        tri(canvas, mx, my, x0, y0, x1, y0, SEAT[1])
        tri(canvas, mx, my, x1, y0, x1, y1, SEAT[2])
        tri(canvas, mx, my, x1, y1, x0, y1, SEAT[3])
        tri(canvas, mx, my, x0, y1, x0, y0, SEAT[0])
    }

    private fun tri(
        canvas: Canvas, mx: Float, my: Float,
        ax: Float, ay: Float, bx: Float, by: Float, color: Int
    ) {
        path.reset()
        path.moveTo(mx, my)
        path.lineTo(ax, ay)
        path.lineTo(bx, by)
        path.close()
        fill.color = blend(color, PAGE, 0.45f)
        canvas.drawPath(path, fill)
        stroke.color = PAGE
        stroke.strokeWidth = maxOf(1f, cell * 0.06f)
        canvas.drawPath(path, stroke)
    }

    // ---------- 棋子 ----------

    private fun drawTokens(canvas: Canvas, g: Ludo) {
        // 先画在基地/终点道的，再画环形上的，最后画刚落的子（压在最上面）
        for (pass in 0..1) {
            for (pl in 0 until Ludo.PLAYERS) {
                for (t in 0 until Ludo.TOKENS) {
                    val q = g.progress[pl][t]
                    val onRing = q in 0..Ludo.START_RING
                    if ((pass == 0) == onRing) continue
                    val pos = tokenCenter(g, pl, t, q) ?: continue
                    drawToken(canvas, g, pl, t, pos[0], pos[1])
                }
            }
        }
    }

    private fun tokenCenter(g: Ludo, pl: Int, t: Int, q: Int): FloatArray {
        if (q == Ludo.BASE) {
            val slots = Ludo.baseSlots(pl)
            var n = 0
            for (i in 0 until t) if (g.progress[pl][i] == Ludo.BASE) n++
            val s = slots[n % 4]
            val off = n / 4
            return floatArrayOf(
                cx(Ludo.row(s), Ludo.col(s)) + off * cell * 0.11f,
                cy(Ludo.row(s), Ludo.col(s)) - off * cell * 0.11f
            )
        }
        if (q > Ludo.START_RING) {
            val p = Ludo.HOMES[pl][q - Ludo.START_RING - 1]
            var n = 0
            for (i in 0 until t) if (g.progress[pl][i] == q) n++
            return floatArrayOf(
                cx(Ludo.row(p), Ludo.col(p)) + n * cell * 0.10f,
                cy(Ludo.row(p), Ludo.col(p)) - n * cell * 0.10f
            )
        }
        val idx = (Ludo.STARTS[pl] + q) % Ludo.RING
        val p = Ludo.PATH[idx]
        // 同格所有子（含对手）依次错开，保证谁都看得见
        var n = 0
        for (o in 0 until Ludo.PLAYERS) {
            for (i in 0 until Ludo.TOKENS) {
                if (o == pl && i == t) continue
                val oq = g.progress[o][i]
                if (oq !in 0..Ludo.START_RING) continue
                if ((Ludo.STARTS[o] + oq) % Ludo.RING != idx) continue
                // 只数排在自己前面的，避免位置抖动
                if (o < pl || (o == pl && i < t)) n++
            }
        }
        if (n > 0) n = 1   // 最多偏一格，多了会压到邻格
        return floatArrayOf(
            cx(Ludo.row(p), Ludo.col(p)) + n * cell * 0.16f,
            cy(Ludo.row(p), Ludo.col(p)) - n * cell * 0.16f
        )
    }

    private fun drawToken(canvas: Canvas, g: Ludo, pl: Int, t: Int, x: Float, y: Float) {
        val r = cell * 0.33f
        fill.color = SEAT[pl]
        canvas.drawCircle(x, y, r, fill)
        stroke.color = TOKEN_EDGE
        stroke.strokeWidth = maxOf(1f, cell * 0.05f)
        canvas.drawCircle(x, y, r, stroke)

        if (pl == seat && interactive && g.awaitingMove && t in movable) {
            stroke.color = MARK
            stroke.strokeWidth = maxOf(2f, cell * 0.10f)
            canvas.drawCircle(x, y, r * 1.30f, stroke)
        }
        if (selectedToken == t && pl == seat) {
            stroke.color = MARK
            stroke.strokeWidth = maxOf(2f, cell * 0.10f)
            canvas.drawCircle(x, y, r * 1.55f, stroke)
        }
    }

    // ---------- 触摸 ----------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver || !g.awaitingMove) return true

        val c = ((event.x - ox) / cell).toInt()
        val r = ((event.y - oy) / cell).toInt()
        if (r !in 0 until Ludo.SIZE || c !in 0 until Ludo.SIZE) return true
        val cellIdx = r * Ludo.SIZE + c

        // 基地里的子：按摆子位算（它们的 q == BASE，不在环形坐标上）
        val slots = Ludo.baseSlots(seat)
        for (t in 0 until Ludo.TOKENS) {
            if (g.progress[seat][t] != Ludo.BASE) continue
            var n = 0
            for (i in 0 until t) if (g.progress[seat][i] == Ludo.BASE) n++
            if (slots[n % 4] == cellIdx && t in movable) {
                selectedToken = t
                invalidate()
                onPick?.invoke(t)
                return true
            }
        }

        // 环形/终点道上的子
        for (t in 0 until Ludo.TOKENS) {
            val q = g.progress[seat][t]
            if (q == Ludo.BASE) continue
            val at = when {
                q > Ludo.START_RING -> Ludo.HOMES[seat][q - Ludo.START_RING - 1]
                else -> Ludo.PATH[(Ludo.STARTS[seat] + q) % Ludo.RING]
            }
            if (at == cellIdx && t in movable) {
                selectedToken = t
                invalidate()
                onPick?.invoke(t)
                return true
            }
        }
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
        /** 四家颜色，必须与跑道 `i % 4` 的循环顺序一致：0 红 1 黄 2 蓝 3 绿。 */
        val SEAT: IntArray
            get() = if (Palette.dark) {
                intArrayOf(0xFFE05B52.toInt(), 0xFFE3AE3C.toInt(), 0xFF5B8DE0.toInt(), 0xFF57AE58.toInt())
            } else {
                intArrayOf(0xFFC0392B.toInt(), 0xFFAF7C06.toInt(), 0xFF2F5FA8.toInt(), 0xFF2E7D32.toInt())
            }

        /** 跑道四色（浅色版，棋盘不刺眼）。 */
        val RING: IntArray
            get() = if (Palette.dark) {
                intArrayOf(0xFF4A2F32.toInt(), 0xFF4A3F26.toInt(), 0xFF2C3A4E.toInt(), 0xFF2C3F2D.toInt())
            } else {
                intArrayOf(0xFFFBE3E1.toInt(), 0xFFFCF2D6.toInt(), 0xFFE2EAF8.toInt(), 0xFFE3F3E1.toInt())
            }

        val PAGE: Int get() = if (Palette.dark) 0xFF121116.toInt() else 0xFFF2F0F6.toInt()
        val GRID: Int get() = if (Palette.dark) 0x33FFFFFF else 0x33000000
        val FLIGHT: Int get() = if (Palette.dark) 0x99FFFFFF.toInt() else 0x99000000.toInt()
        val TOKEN_EDGE: Int get() = if (Palette.dark) 0x99000000.toInt() else 0x66000000
        val MARK: Int get() = if (Palette.dark) 0xFFFFE082.toInt() else 0xFF7A5C00.toInt()
    }
}