package com.qr2017.game.gomoku

import com.qr2017.game.core.Palette

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 五子棋棋盘。
 *
 * 画的是**棋盘线**（不是方格）—— 棋子落在交叉点上，这是五子棋的样子。
 * 落子点用一个小圆点标出来，不然空盘看不清该下在哪。
 *
 * 最后一手加一个黄色角标：人回头看"我刚才下哪儿了"是高频需求，
 * 尤其在想悔棋的时候。
 */
class GomokuView(context: Context) : View(context) {

    var game: Gomoku? = null
        set(v) {
            field = v
            invalidate()
        }

    /** 玩家点了某个空点。 */
    var onTap: ((Int, Int) -> Unit)? = null

    /** 输入是否接受（AI 思考时置 false）。 */
    var interactive = true

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    // 星位/角标都是线，必须是 STROKE —— 默认的 FILL 下 drawLine 只有 1px 幽灵线
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
    }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cell = 0f
    private var originX = 0f
    private var originY = 0f

    /** 最后一手，用来画角标。(-1,-1) 表示还没有。 */
    var lastR = -1
        private set
    var lastC = -1
        private set

    fun markLast(r: Int, c: Int) {
        lastR = r
        lastC = c
        invalidate()
    }

    fun clearLast() {
        lastR = -1
        lastC = -1
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        // 高度没给定时按宽度推，避免出现 0 高度
        val h = MeasureSpec.getSize(heightMeasureSpec).let {
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || it == 0) w else it
        }
        // 不强行改成正方形：父容器给的区域可能又高又窄，
        // 硬改会让棋盘贴在顶上。方块在 onDraw 里自己居中。
        setMeasuredDimension(w, h)
    }

    private fun layoutBoard() {
        val n = game?.size ?: 15
        // 格子间距：留出边缘给最外圈棋子
        cell = min(width.toFloat(), height.toFloat()) / (n + 0.6f)
        val span = cell * (n - 1)
        originX = (width - span) / 2f
        originY = (height - span) / 2f
    }

    private fun cx(c: Int) = originX + c * cell
    private fun cy(r: Int) = originY + r * cell

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = game ?: return
        layoutBoard()
        val n = g.size

        // 木色底
        bg.color = BOARD
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

        line.color = GRID
        line.strokeWidth = 1.2f
        for (i in 0 until n) {
            canvas.drawLine(cx(0), cy(i), cx(n - 1), cy(i), line)
            canvas.drawLine(cx(i), cy(0), cx(i), cy(n - 1), line)
        }

        // 星位（天元 + 四角），五子棋的定位点
        disc.color = STONE_DARK
        for ((sr, sc) in starPoints(n)) {
            canvas.drawCircle(cx(sc), cy(sr), cell * 0.075f, disc)
        }

        val radius = cell * 0.42f
        for (r in 0 until n) {
            for (c in 0 until n) {
                val v = g.at(r, c)
                if (v == Gomoku.EMPTY) continue
                val black = v == Gomoku.BLACK
                disc.color = if (black) STONE_BLACK else STONE_WHITE
                canvas.drawCircle(cx(c), cy(r), radius, disc)
                // 两种子都要描边：白子在木色底上会糊，黑子在深色主题下会糊。
                // 描边取反色方向，任何底色上都立得起来。
                line.color = if (black) EDGE_ON_BLACK else EDGE_ON_WHITE
                line.strokeWidth = maxOf(cell * 0.035f, 1.2f)
                canvas.drawCircle(cx(c), cy(r), radius, line)
            }
        }

        // 最后一手角标
        if (lastR in 0 until n && lastC in 0 until n) {
            mark.color = LAST_MARK
            mark.strokeWidth = cell * 0.05f
            val lx = cx(lastC)
            val ly = cy(lastR)
            val d = radius * 0.55f
            canvas.drawLine(lx - d, ly, lx + d, ly, mark)
            canvas.drawLine(lx, ly - d, lx, ly + d, mark)
        }

        // 连五之后把那条线标出来 —— "我明明连了五个"的争议一眼解决
        val w = g.winner
        if (w != Gomoku.EMPTY) {
            winLine(g, w)?.let { (r0, c0, r1, c1) ->
                mark.color = WIN_LINE
                mark.strokeWidth = cell * 0.14f
                canvas.drawLine(cx(c0), cy(r0), cx(c1), cy(r1), mark)
            }
        }
    }

    /**
     * 找出最长的那条五连，返回端点。
     *
     * 只用来画高亮，找错不影响胜负判定（胜负在规则层已经定了）。
     */
    private fun winLine(g: Gomoku, who: Int): IntArray? {
        val dirs = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)
        for (r in 0 until g.size) {
            for (c in 0 until g.size) {
                if (g.at(r, c) != who) continue
                for ((dr, dc) in dirs) {
                    // 只从起点算，避免重复
                    if (g.at(r - dr, c - dc) == who) continue
                    var run = 1
                    while (g.at(r + dr * run, c + dc * run) == who) run++
                    if (run >= Gomoku.WIN) {
                        return intArrayOf(
                            r, c,
                            r + dr * (run - 1), c + dc * (run - 1)
                        )
                    }
                }
            }
        }
        return null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return true
        val g = game ?: return true
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        if (cell <= 0f || g.isOver) return true

        val c = Math.round((event.x - originX) / cell)
        val r = Math.round((event.y - originY) / cell)
        if (r !in 0 until g.size || c !in 0 until g.size) return true

        // 点偏太远就不认 —— 交叉点附近 cell*0.5 之外算没点到
        val dx = event.x - cx(c)
        val dy = event.y - cy(r)
        if (dx * dx + dy * dy > (cell * 0.55f) * (cell * 0.55f)) return true
        if (!g.isEmpty(r, c)) return true

        onTap?.invoke(r, c)
        return true
    }

    private fun starPoints(n: Int): List<Pair<Int, Int>> = when (n) {
        15 -> listOf(3 to 3, 3 to 11, 11 to 3, 11 to 11, 7 to 7)
        19 -> listOf(3 to 3, 3 to 15, 15 to 3, 15 to 15, 9 to 9)
        else -> listOf(n / 2 to n / 2)
    }

    private companion object {
        val BOARD: Int get() = Palette.i(0xFFE8C48A.toInt())
        val GRID = 0x66000000

        /**
         * 黑子/白子。
         *
         * 原来是 0xFF1A1A1E —— 和底盘同色系，画在暖褐棋盘上对比度只有一点点，
         * 手机上就是"棋盘上一块看不太清的暗影"（用户 2026-12-02 报的）。
         * 现在黑子用接近纯黑、白子用接近纯白，两边都跟木色拉开。
         */
        // 实体黑：浅色模式下也得是黑子。
        // 0.2.22 这里走的是 Palette.i()，而 #141318 被误登记成"棋盘底"
        // 映射到页面底色 #F4F3F8 —— 浅色模式下黑子直接看不见（用户 2026-12-05 报）。
        val STONE_BLACK: Int get() = Palette.solid(0xFF141318.toInt())
        val STONE_DARK: Int get() = STONE_BLACK
        val STONE_WHITE: Int get() = Palette.white   // 实体白：浅色模式下也得是白子

        /**
         * 棋子描边。
         *
         * 白色棋子在浅木色上、黑色棋子在深色棋盘上，单靠填色都可能糊边。
         * 描边取"和棋子相反"的方向：黑子用浅边、白子用深边 ——
         * 所以这里拆成两个常量，而不是原来一个半透明黑。
         */
        val EDGE_ON_BLACK = 0x40FFFFFF
        val EDGE_ON_WHITE = 0x66000000
        val LAST_MARK: Int get() = Palette.i(0xFFE23B3B.toInt())
        val WIN_LINE: Int get() = Palette.i(0xAAE23B3B.toInt())
    }
}
