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
 * 2. 0.2.42 改成中国规则（四色跑道 + 跳 4 + 飞 12），但**画法**仍是错的：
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
     * 四角基地：**一整块饱和纯色方块 + 四个白色圆位**。
     *
     * 实测图里基地是满色块（sat≈240），不是浅色 —— 之前用 `blend(色, 白, 0.34)`
     * 得到的是淡粉色，跟白底板糊成一片，用户才说「棋盘被挤成十字」。
     * 真图就是四个实心大色块，占棋盘 1/3 强，这是**正常且必须**的。
     */
    private fun drawBases(canvas: Canvas) {
        for (k in 0 until Ludo.PLAYERS) {
            val org = Ludo.BASE_ORIGIN[k]
            val x0 = ox + org[1] * cell
            val y0 = oy + org[0] * cell
            val x1 = x0 + 6 * cell
            val y1 = y0 + 6 * cell

            rect.set(x0 + cell * 0.06f, y0 + cell * 0.06f, x1 - cell * 0.06f, y1 - cell * 0.06f)
            fill.color = SEAT[k]
            canvas.drawRoundRect(rect, cell * 0.30f, cell * 0.30f, fill)
            // 内圈一道更浅的色，让基地有层次，不至于一整片死色
            rect.set(x0 + cell * 0.46f, y0 + cell * 0.46f, x1 - cell * 0.46f, y1 - cell * 0.46f)
            fill.color = blend(SEAT[k], PLATE, 0.30f)
            canvas.drawRoundRect(rect, cell * 0.24f, cell * 0.24f, fill)

            // 四个白色停机位，落在 6×6 的四个象限
            for (s in Ludo.baseSlots(k)) {
                val sx = cx(Ludo.row(s), Ludo.col(s))
                val sy = cy(Ludo.row(s), Ludo.col(s))
                fill.color = PLATE
                canvas.drawCircle(sx, sy, cell * 0.50f, fill)
                stroke.color = blend(SEAT[k], BLACK, 0.30f)
                stroke.strokeWidth = maxOf(1.5f, cell * 0.06f)
                canvas.drawCircle(sx, sy, cell * 0.50f, stroke)
            }
        }
    }

    // ---------- 环形跑道 ----------

    /**
     * 52 格跑道：**32 格白底 + 20 格饱和彩块**。
     *
     * 这是用户给的真实棋盘图量出来的 —— 我前几版按 `i % 4` 把每一格都上了色，
     * 整圈变成一条彩色环，真图根本不是那样：跑道主体是白格，
     * 只在每个玩家自己的 5 个关键格（起点/跳跃/飞行起落点）上着了色。
     */
    private fun drawRing(canvas: Canvas) {
        for (i in 0 until Ludo.RING) {
            val p = Ludo.PATH[i]
            val l = ox + Ludo.col(p) * cell
            val t = oy + Ludo.row(p) * cell
            rect.set(l, t, l + cell, t + cell)
            val seat = Ludo.cellColor(i)
            if (seat >= 0) {
                fill.color = RING[seat]
                canvas.drawRect(rect, fill)
                // 彩色格上画一个浅色小圆，和图上的格内标记一致
                fill.color = RING_DOT[seat]
                canvas.drawCircle(l + cell / 2f, t + cell / 2f, cell * 0.17f, fill)
            } else {
                fill.color = RING_EMPTY
                canvas.drawRect(rect, fill)
            }
            stroke.color = RING_LINE
            stroke.strokeWidth = maxOf(1f, cell * 0.045f)
            canvas.drawRect(rect, stroke)
        }

        // 起点：外圈套一道自家色的粗边，一眼看出从哪起飞
        for (k in 0 until Ludo.PLAYERS) {
            val p = Ludo.PATH[Ludo.STARTS[k]]
            val l = ox + Ludo.col(p) * cell
            val t = oy + Ludo.row(p) * cell
            rect.set(l, t, l + cell, t + cell)
            stroke.color = SEAT[k]
            stroke.strokeWidth = maxOf(2f, cell * 0.12f)
            canvas.drawRect(rect, stroke)
        }
    }

    // ---------- 飞行虚线 ----------

    private fun drawFlights(canvas: Canvas) {
        stroke.strokeWidth = maxOf(1.5f, cell * 0.08f)
        stroke.pathEffect = DashPathEffect(floatArrayOf(cell * 0.30f, cell * 0.26f), 0f)

        for (k in 0 until Ludo.PLAYERS) {
            val a = Ludo.PATH[(Ludo.STARTS[k] + Ludo.FLY_FROM) % Ludo.RING]
            val b = Ludo.PATH[(Ludo.STARTS[k] + Ludo.FLY_TO) % Ludo.RING]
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

    /**
     * 四条归家道**整条同色**（实测：左臂全黄、上臂全蓝、右臂全红、下臂全绿），
     * 不是越往里越浓的渐变 —— 图上五格颜色一模一样。
     */
    private fun drawHomes(canvas: Canvas) {
        for (k in 0 until Ludo.PLAYERS) {
            val h = Ludo.HOMES[k]
            for (p in h) {
                val l = ox + Ludo.col(p) * cell
                val t = oy + Ludo.row(p) * cell
                rect.set(l, t, l + cell, t + cell)
                fill.color = RING[k]
                canvas.drawRect(rect, fill)
                fill.color = RING_DOT[k]
                canvas.drawCircle(l + cell / 2f, t + cell / 2f, cell * 0.17f, fill)
                stroke.color = RING_LINE
                stroke.strokeWidth = maxOf(1f, cell * 0.045f)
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
        // 三角朝向必须与「哪条归家道通向它」一致：上=蓝、右=红、下=绿、左=黄
        tri(canvas, mx, my, x0, y0, x1, y0, SEAT[2])
        tri(canvas, mx, my, x1, y0, x1, y1, SEAT[0])
        tri(canvas, mx, my, x1, y1, x0, y1, SEAT[3])
        tri(canvas, mx, my, x0, y1, x0, y0, SEAT[1])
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
         * 跑道/归家道的四个色：**饱和**（实测图 sat 120~240），顺序 0 红 1 黄 2 蓝 3 绿。
         * 别再用 `blend(色, 白, 0.6)` 那种淡淡的做法，出来是白的一片。
         */
        val RING: IntArray
            get() = if (Palette.dark) {
                intArrayOf(0xFFB03A30.toInt(), 0xFFB89020.toInt(), 0xFF2C6BA8.toInt(), 0xFF2F7A3A.toInt())
            } else {
                intArrayOf(0xFFE00B1A.toInt(), 0xFFF2D500.toInt(), 0xFF0A7BC6.toInt(), 0xFF49AF36.toInt())
            }

        /** 彩色格里的浅色小圆（图上每格中间那个点）。 */
        val RING_DOT: IntArray
            get() = if (Palette.dark) {
                intArrayOf(0x55FFFFFF, 0x55000000, 0x55FFFFFF, 0x55000000)
            } else {
                intArrayOf(0xAAFFFFFF.toInt(), 0x88FFFFFF.toInt(), 0xAAFFFFFF.toInt(), 0x88FFFFFF.toInt())
            }

        /** 白底跑道格。 */
        val RING_EMPTY: Int get() = if (Palette.dark) 0xFF23222C.toInt() else 0xFFFFFFFF.toInt()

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
