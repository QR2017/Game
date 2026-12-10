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
 * ## 三次改版的原因（别再把这三条改回去）
 *
 * 1. 0.2.41 做成了西式 Ludo（安全格 + 路障 + 不能跳）→ 玩法整个错。
 * 2. 0.2.42 改成中国规则（四色跑道 + 跳 4 + 飞 24），但**画法**仍是错的：
 *    棋盘铺满整个视图、基地与跑道都贴着屏幕边，四周没有任何留白，
 *    跑道又用了很淡的粉/黄，结果「四个基地显得很大、整块挤在一起」。
 * 3. 本版（0.2.43）只动画法，几何一格没改：
 *    - **四周留 4.5% 边距**，棋盘像一块放在桌上的板子，不再顶到屏幕边；
 *    - **基地内缩 1 格**、外面套一圈饱和色边，里面才是浅色摆子区 ——
 *      真实飞行棋的基地是「彩色方框 + 浅色内圈」，不是一整块淡色斑；
 *    - **跑道饱和上色 + 白色细缝**，四色循环才看得成串珠；
 *    - 去掉「当前玩家每个同色格都描边」——13 个圈同时亮，纯噪点。
 *
 * ## 面积必须凑满 225
 *
 * 4 个 6×6 基地（144）+ 52 环 + 4×5 终点道（20）+ 中心 3×3（9）= 225。
 * 所以基地「地盘」不能缩小，只能在 6×6 里内缩着画 —— 这是本版唯一的手法。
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
        // 占满父容器，棋盘在 layout() 里按小边居中并留边距。
        // 不要在这里缩成正方形：父是 FrameLayout，子 View 比父小又没设 gravity
        // 会被摆到左上角，棋盘贴着屏幕顶（AtaxxView 踩过同一个坑）。
        setMeasuredDimension(maxOf(w, 1), maxOf(h, 1))
    }

    private fun layout() {
        val side = min(width.toFloat(), height.toFloat())
        // 四周留白：没有这圈，基地和跑道就顶在屏幕边上，观感「挤成一团」。
        val pad = side * 0.045f
        cell = (side - pad * 2f) / Ludo.SIZE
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

        drawBoardPlate(canvas)
        drawBases(canvas)
        drawRing(canvas)
        drawFlights(canvas)
        drawHomes(canvas)
        drawCenter(canvas)
        drawTokens(canvas, g)
    }

    // ---------- 棋盘底板 ----------

    private fun drawBoardPlate(canvas: Canvas) {
        rect.set(ox, oy, ox + cell * Ludo.SIZE, oy + cell * Ludo.SIZE)
        fill.color = PLATE
        canvas.drawRoundRect(rect, cell * 0.45f, cell * 0.45f, fill)
        stroke.color = PLATE_EDGE
        stroke.strokeWidth = maxOf(1f, cell * 0.05f)
        canvas.drawRoundRect(rect, cell * 0.45f, cell * 0.45f, stroke)
    }

    // ---------- 基地 ----------

    /**
     * 四角基地：**棋盘最外角的 2×2 实心块 + 四个白色停机位**（用户选的 B 方案）。
     *
     * 演进：满天 6×6（64%）→ 4.2 格居中（31%）→ 2.1 格居中（7.8%，但四周空一圈仍显大）
     * → **2×2 贴棋盘最外角**。四块彼此离得最远，中间跑道完全放开。
     */
    private fun drawBases(canvas: Canvas) {
        val pad = 0.34f            // 停机位圆半径
        for (k in 0 until Ludo.PLAYERS) {
            val slots = Ludo.baseSlots(k)
            // 2×2 停机位的格范围（四个格子的 row/col 最小最大值）
            val rows = slots.map { Ludo.row(it) }
            val cols = slots.map { Ludo.col(it) }
            val r0 = rows.min(); val r1 = rows.max() + 1
            val c0 = cols.min(); val c1 = cols.max() + 1

            // 基地就是这 2×2 格本人，不往外扩 —— 外扩会顶到相邻跑道格
            rect.set(ox + c0 * cell, oy + r0 * cell, ox + c1 * cell, oy + r1 * cell)
            fill.color = SEAT[k]
            canvas.drawRoundRect(rect, cell * 0.26f, cell * 0.26f, fill)
            stroke.color = blend(SEAT[k], BLACK, 0.30f)
            stroke.strokeWidth = maxOf(1.5f, cell * 0.05f)
            canvas.drawRoundRect(rect, cell * 0.26f, cell * 0.26f, stroke)

            for (s in slots) {
                val sx = cx(Ludo.row(s), Ludo.col(s))
                val sy = cy(Ludo.row(s), Ludo.col(s))
                fill.color = PLATE
                canvas.drawCircle(sx, sy, cell * pad, fill)
                stroke.color = blend(SEAT[k], BLACK, 0.34f)
                stroke.strokeWidth = maxOf(1f, cell * 0.04f)
                canvas.drawCircle(sx, sy, cell * pad, stroke)
            }
        }
    }

    // ---------- 环形跑道 ----------

    /**
     * 52 格跑道：**红黄蓝绿四格一循环，每格都有颜色**。
     *
     * 每格**向内缩 [CELL_GAP] 并倒圆角**，相邻格之间留一道底板色的缝 ——
     * 用户 2026-12-10：「把棋盘格子重画，不要都挤在一起」。紧贴成一片时
     * 整条跑道糊成一条色带，看不出「一格一格」。
     */
    private fun drawRing(canvas: Canvas) {
        for (i in 0 until Ludo.RING) {
            val p = Ludo.PATH[i]
            cellRect(Ludo.row(p), Ludo.col(p))
            fill.color = RING[Ludo.cellColor(i)]
            canvas.drawRoundRect(rect, cell * CELL_R, cell * CELL_R, fill)
            stroke.color = RING_LINE
            stroke.strokeWidth = maxOf(1f, cell * 0.035f)
            canvas.drawRoundRect(rect, cell * CELL_R, cell * CELL_R, stroke)
        }

        // 起点：外圈再套一道自家色的粗边
        for (k in 0 until Ludo.PLAYERS) {
            val p = Ludo.PATH[Ludo.STARTS[k]]
            cellRect(Ludo.row(p), Ludo.col(p), CELL_GAP * 0.45f)
            stroke.color = SEAT[k]
            stroke.strokeWidth = maxOf(2f, cell * 0.10f)
            canvas.drawRoundRect(rect, cell * CELL_R, cell * CELL_R, stroke)
        }
    }

    /** 格子矩形（相对格坐标内缩 [inset]，默认 [CELL_GAP]）。 */
    private fun cellRect(r: Int, c: Int, inset: Float = CELL_GAP) {
        val l = ox + (c + inset) * cell
        val t = oy + (r + inset) * cell
        rect.set(l, t, l + (1f - inset * 2f) * cell, t + (1f - inset * 2f) * cell)
    }

    // ---------- 飞行虚线 ----------

    private fun drawFlights(canvas: Canvas) {
        stroke.strokeWidth = maxOf(1.5f, cell * 0.08f)
        stroke.pathEffect = DashPathEffect(floatArrayOf(cell * 0.30f, cell * 0.26f), 0f)

        for (k in 0 until Ludo.PLAYERS) {
            val a = Ludo.PATH[(Ludo.STARTS[k] + Ludo.PLANE_FROM) % Ludo.RING]
            val b = Ludo.PATH[(Ludo.STARTS[k] + Ludo.PLANE_TO) % Ludo.RING]
            val ax = cx(Ludo.row(a), Ludo.col(a))
            val ay = cy(Ludo.row(a), Ludo.col(a))
            val bx = cx(Ludo.row(b), Ludo.col(b))
            val by = cy(Ludo.row(b), Ludo.col(b))

            stroke.color = blend(SEAT[k], PLATE, 0.25f)
            path.reset()
            path.moveTo(ax, ay)
            path.lineTo(bx, by)
            canvas.drawPath(path, stroke)

            // 飞机图标朝飞行方向
            val ang = Math.atan2((by - ay).toDouble(), (bx - ax).toDouble())
            drawPlane(canvas, ax, ay, ang, k)
        }
        stroke.pathEffect = null
    }

    /** 朝 ang 方向的简笔飞机：三角机身 + 两翼。 */
    private fun drawPlane(canvas: Canvas, x: Float, y: Float, ang: Double, k: Int) {
        val s = cell * 0.26f
        val cos = Math.cos(ang).toFloat()
        val sin = Math.sin(ang).toFloat()

        fun p(dx: Float, dy: Float) = floatArrayOf(x + dx * cos - dy * sin, y + dx * sin + dy * cos)

        val nose = p(s, 0f)
        val lw = p(-s * 0.55f, s * 0.70f)
        val tail = p(-s * 0.20f, 0f)
        val rw = p(-s * 0.55f, -s * 0.70f)

        path.reset()
        path.moveTo(nose[0], nose[1])
        path.lineTo(lw[0], lw[1])
        path.lineTo(tail[0], tail[1])
        path.lineTo(rw[0], rw[1])
        path.close()
        fill.color = SEAT[k]
        canvas.drawPath(path, fill)
        stroke.color = PLATE
        stroke.strokeWidth = maxOf(1f, cell * 0.055f)
        canvas.drawPath(path, stroke)
    }

    // ---------- 终点道 ----------

    /** 四条归家道整条同色（座位色），格子同样留缝、倒圆角。 */
    private fun drawHomes(canvas: Canvas) {
        for (k in 0 until Ludo.PLAYERS) {
            for (p in Ludo.HOMES[k]) {
                cellRect(Ludo.row(p), Ludo.col(p))
                fill.color = RING[k]
                canvas.drawRoundRect(rect, cell * CELL_R, cell * CELL_R, fill)
                stroke.color = RING_LINE
                stroke.strokeWidth = maxOf(1f, cell * 0.035f)
                canvas.drawRoundRect(rect, cell * CELL_R, cell * CELL_R, stroke)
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
        // 三角朝向必须与「哪条归家道通向它」一致：座位0左、1上、2右、3下
        tri(canvas, mx, my, x0, y0, x1, y0, SEAT[1])
        tri(canvas, mx, my, x1, y0, x1, y1, SEAT[2])
        tri(canvas, mx, my, x1, y1, x0, y1, SEAT[3])
        tri(canvas, mx, my, x0, y1, x0, y0, SEAT[0])
        // 中心圆盘压住四个三角的接缝
        fill.color = PLATE
        canvas.drawCircle(mx, my, cell * 0.42f, fill)
        stroke.color = PLATE_EDGE
        stroke.strokeWidth = maxOf(1f, cell * 0.05f)
        canvas.drawCircle(mx, my, cell * 0.42f, stroke)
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
        fill.color = blend(color, PLATE, 0.30f)
        canvas.drawPath(path, fill)
    }

    // ---------- 棋子 ----------

    private fun drawTokens(canvas: Canvas, g: Ludo) {
        // 先画在基地/终点道的，再画环形上的，最后画刚落的子压在最上面
        for (pass in 0..1) {
            for (pl in 0 until Ludo.PLAYERS) {
                for (t in 0 until Ludo.TOKENS) {
                    val q = g.progress[pl][t]
                    val onRing = q in 0..Ludo.START_RING
                    if ((pass == 0) == onRing) continue
                    val pos = tokenCenter(g, pl, t, q)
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
        // 同格有别人时错开一格，保证谁都看得见
        var off = false
        for (o in 0 until Ludo.PLAYERS) {
            if (o == pl) continue
            val oq = g.progress[o].any { it in 0..Ludo.START_RING && (Ludo.STARTS[o] + it) % Ludo.RING == idx }
            if (oq) { off = true; break }
        }
        return floatArrayOf(
            cx(Ludo.row(p), Ludo.col(p)) + if (off) cell * 0.16f else 0f,
            cy(Ludo.row(p), Ludo.col(p)) - if (off) cell * 0.16f else 0f
        )
    }

    private fun drawToken(canvas: Canvas, g: Ludo, pl: Int, t: Int, x: Float, y: Float) {
        val r = cell * 0.32f
        fill.color = SEAT[pl]
        canvas.drawCircle(x, y, r, fill)
        stroke.color = TOKEN_EDGE
        stroke.strokeWidth = maxOf(1.5f, cell * 0.05f)
        canvas.drawCircle(x, y, r, stroke)
        // 一个白点当高光，小尺寸下更容易认出是棋子
        fill.color = HILIGHT
        canvas.drawCircle(x - r * 0.28f, y - r * 0.30f, r * 0.30f, fill)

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

    private fun blend(a: Int, b: Int, k: Float): Int = mix(a, b, k)

    private companion object {
        /** 每格向内缩多少（格为单位）—— 相邻格之间就留出 2 倍这个值的缝。 */
        const val CELL_GAP = 0.085f
        /** 格子圆角半径（格为单位）。 */
        const val CELL_R = 0.22f

        /**
         * 四家颜色，顺序必须与跑道 `i % 4` 一致：0 红 1 黄 2 蓝 3 绿。
         * 四处（本处、Activity.seatName、seatShort、RuleBook 文案）必须同序。
         */
        val SEAT: IntArray
            get() = if (Palette.dark) {
                intArrayOf(0xFFD9584E.toInt(), 0xFFE0A93B.toInt(), 0xFF5286D6.toInt(), 0xFF5AA85B.toInt())
            } else {
                intArrayOf(0xFFC1392B.toInt(), 0xFFD79B06.toInt(), 0xFF1F5FA8.toInt(), 0xFF2C7A34.toInt())
            }

        /**
         * 跑道四色：**饱和**，四格一循环，顺序 0 黄 1 蓝 2 红 3 绿（与 SEAT 同序）。
         * 用饱和色让四色循环一眼可辨；别用 `blend(色, 白, 0.6)` 那种淡做法。
         */
        val RING: IntArray
            get() = if (Palette.dark) {
                intArrayOf(0xFFB89020.toInt(), 0xFF2C6BA8.toInt(), 0xFFB03A30.toInt(), 0xFF2F7A3A.toInt())
            } else {
                intArrayOf(0xFFE8B800.toInt(), 0xFF2F86CC.toInt(), 0xFFD8262B.toInt(), 0xFF43A047.toInt())
            }

        val PAGE: Int get() = if (Palette.dark) 0xFF121116.toInt() else 0xFFEDEAF2.toInt()
        val PLATE: Int get() = if (Palette.dark) 0xFF1E1D25.toInt() else 0xFFFFFFFF.toInt()
        val BLACK: Int get() = if (Palette.dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        val PLATE_EDGE: Int get() = if (Palette.dark) 0x33FFFFFF else 0x22000000
        /** 跑道格之间的细线：浅灰，只起分割作用，不能抢颜色的注意力。 */
        val RING_LINE: Int get() = if (Palette.dark) 0x33FFFFFF else 0x2E000000
        val TOKEN_EDGE: Int get() = if (Palette.dark) 0x99000000.toInt() else 0x66000000
        val HILIGHT: Int get() = if (Palette.dark) 0x55FFFFFF else 0x88FFFFFF.toInt()
        val MARK: Int get() = if (Palette.dark) 0xFFFFE082.toInt() else 0xFF6D5100.toInt()

        fun mix(a: Int, b: Int, k: Float): Int {
            val ka = k.coerceIn(0f, 1f)
            val r = ((a shr 16 and 0xFF) * (1 - ka) + (b shr 16 and 0xFF) * ka).toInt()
            val g = ((a shr 8 and 0xFF) * (1 - ka) + (b shr 8 and 0xFF) * ka).toInt()
            val bl = ((a and 0xFF) * (1 - ka) + (b and 0xFF) * ka).toInt()
            return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or bl
        }
    }
}
