package com.qr2017.game.core

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * 所有页面的基类。**唯一职责**：按用户设置把 [Palette.dark] 摆正，
 * 并让系统状态栏/导航栏跟着换色。
 *
 * ## 为什么需要一个基类
 *
 * [Palette] 是个全局单例，但它是"进程级"的：用户在「我的」里切成浅色后，
 * 已经创建的 Activity 不会自己知道。所以每个页面在 `onCreate` 之前
 * 都要重新读一次设置 —— 这一步交给基类，子类就不用各自记着了。
 *
 * ## 为什么不走 Android 原生的 DayNight 主题
 *
 * 那套要求所有颜色都写在 `res/values/colors.xml` 里、靠资源限定符切换。
 * 这个应用的颜色是散在 Kotlin 里的（168 处），改造成本远大于收益。
 * 用一个显式的布尔开关 + 取色映射，反而更好维护、也更好测。
 */
open class ThemedActivity : AppCompatActivity() {

    /** 平板上包出来的那一层（空白 + 内容 + 空白）。非平板时为 null。 */
    private var widthCap: LinearLayout? = null

    /** 被夹宽的内容本身，转屏时要改它的宽度。 */
    private var cappedContent: View? = null

    private var cappedLeft: View? = null
    private var cappedRight: View? = null

    /** 横屏重排：原始容器、盘面、以及「原样」的子 View 与其 LayoutParams。 */
    private var reflowRoot: LinearLayout? = null
    private var reflowBoard: View? = null
    private var reflowSaved: List<Pair<View, ViewGroup.LayoutParams>> = emptyList()

    /** 当前是不是处在「已重排」的分栏状态。 */
    private var reflowApplied = false

    /**
     * 被翻成竖排的原横排容器，以及它们的原样。
     *
     * [stackVertically] 会改掉子容器的 orientation/gravity 和每个子项的
     * LayoutParams。这些改动不在 [reflowSaved] 里（那里只存 root 的直接子项），
     * 所以转回竖屏时必须靠这份记录还原 —— 否则顶栏会永远是竖排。
     */
    private val reflowFlipped = ArrayList<FlipRecord>()

    /** 一个被翻转过的容器：原方向 + 每个子项的原 LayoutParams。 */
    private class FlipRecord(
        val view: LinearLayout,
        val orientation: Int,
        val gravity: Int,
        val children: List<Pair<View, LinearLayout.LayoutParams>>
    )

    /** 上次按棋盘需求分过宽度的容器尺寸，用来避免每帧重量。 */
    private var fittedWidth = -1
    private var fittedHeight = -1

    // ---------- 开局闸门 ----------

    /**
     * 这一页要不要「开始」闸门。
     *
     * 首页、联机房间不是「一局游戏」，盖一层开始按钮没有意义，子类关掉即可。
     */
    protected open val wantsStartGate: Boolean get() = true

    /**
     * 闸门是否已打开（玩家按过「开始」）。
     *
     * 子类靠它决定两件事：**该不该接受落子**（`view.interactive`）和
     * **该不该让 AI 先走**（`maybeAiTurn`）。少了这个判断，选后手时
     * AI 会在玩家还没按开始前就把第一步走掉。
     */
    protected var startGateOpen: Boolean = false
        private set

    private var gateVeil: View? = null

    /**
     * 闸门从关上的那一刻起，到现在有多久（毫秒）。
     *
     * 为什么需要它：牌类、数独、星战这些「用时就是成绩」的游戏，
     * 计时器在 `onCreate` 里就起跑了。加了闸门之后，玩家读规则、
     * 挑档位的那十几秒会被算进成绩 —— 那是我们的界面造成的，
     * 不该让玩家背。按下开始时把这笔等待**减掉**即可。
     */
    private var gateShownAt = 0L

    /** 刚刚打开的这一次闸门之前，关了多久。子类在 [onStartGateChanged] 里读它。 */
    protected var lastGateWaitMs: Long = 0L
        private set

    /**
     * 闸门开关时的回调。默认什么都不做。
     *
     * 实时类游戏（贪吃蛇、打砖块、打地鼠…）必须在这里停/开自己的计时器 ——
     * 只盖一层遮罩挡得住手指，挡不住后台的 `postDelayed`，
     * 否则玩家还没按开始，球已经飞出去、地鼠已经钻出来又缩回去了。
     */
    protected open fun onStartGateChanged(started: Boolean) {}

    /** 打开闸门：玩家按下「开始」。 */
    protected fun openStartGate() {
        if (startGateOpen) return
        // 先算等待时长再翻状态：翻完就取不到了
        lastGateWaitMs = if (gateShownAt > 0L) {
            (android.os.SystemClock.elapsedRealtime() - gateShownAt).coerceAtLeast(0L)
        } else 0L
        startGateOpen = true
        gateVeil?.visibility = View.GONE
        onStartGateChanged(true)
    }

    /**
     * 重新关上闸门（「再来一局」「重开」时用）。
     *
     * 为什么需要它：先手/后手是开局选项，打完一局想换边重来，
     * 如果闸门一直开着，新局会直接按上一局的设定开打 ——
     * 用户报过「重开还是后手、AI 又立刻赢」，根子就在这里。
     */
    protected fun closeStartGate() {
        gateShownAt = android.os.SystemClock.elapsedRealtime()
        startGateOpen = false
        gateVeil?.visibility = View.VISIBLE
        onStartGateChanged(false)
    }

    /**
     * 给整页套上「开始」闸门。
     *
     * ## 为什么放在基类
     *
     * 57 个游戏页面结构高度一致：顶栏 / 档位 / 标签 + **一块占满剩余高度的盘面**。
     * 每个页面各写一遍开始按钮，就是 57 处重复和 57 个漏掉的机会 ——
     * 这也是横屏重排当初放进基类的同一个理由。
     *
     * ## 怎么找盘面
     *
     * 复用横屏重排的判定：[LandscapeReflow.pickBoardIndex] 只认「有且只有一个
     * `height=0 && weight>0` 且不是 ScrollView」的子项。找不中就原样返回 ——
     * 宁可这一页没有闸门，也不能把控制区盖住（首页那个权重子项是游戏列表）。
     *
     * ## 为什么盖在盘面上而不是整页
     *
     * 难度、先手/后手这些档位在盘面**上面**，必须留着能点 ——
     * 玩家要先调好这些，才按开始。盖住整页就没法调了。
     */
    private fun wrapWithStartGate(content: View?): View? {
        if (content == null) return null
        if (!wantsStartGate) return content
        val root = content as? LinearLayout ?: return content
        if (root.orientation != LinearLayout.VERTICAL) return content

        val n = root.childCount
        val heights = IntArray(n)
        val weights = FloatArray(n)
        val scrolls = BooleanArray(n)
        for (i in 0 until n) {
            val c = root.getChildAt(i)
            val lp = c.layoutParams as? LinearLayout.LayoutParams ?: return content
            heights[i] = lp.height
            weights[i] = lp.weight
            scrolls[i] = c is ScrollView
        }
        val idx = LandscapeReflow.pickBoardIndex(heights, weights, scrolls)
        if (idx < 0) return content

        val board = root.getChildAt(idx)
        val lp = board.layoutParams
        root.removeViewAt(idx)

        val frame = FrameLayout(this)
        frame.addView(
            board,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val veil = buildStartVeil()
        frame.addView(
            veil,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        gateVeil = veil
        gateShownAt = android.os.SystemClock.elapsedRealtime()
        // 用盘面原来的 LayoutParams 放回去（height=0 + weight），
        // 横屏重排和"盘面吃满剩余高度"都还认得它
        root.addView(frame, idx, lp)
        // 子类的 onCreate 此刻还没跑完（游戏对象、计时器都还没建），
        // 所以不能直接回调 —— post 到下一个消息，等这一帧建完再通知它"先别动"。
        // 少了这一步，贪吃蛇/打砖块这类会在遮罩后面自己跑起来。
        veil.post { if (!startGateOpen) onStartGateChanged(false) }
        return content
    }

    /** 遮住盘面的那一层：底色 + 「准备开局」+ 开始按钮。 */
    private fun buildStartVeil(): View {
        val veil = FrameLayout(this)
        // 不透明的页面底色：半透明会让玩家看见棋盘，也就能看见 AI 在背后偷偷走子
        veil.setBackgroundColor(Palette.bg)
        // clickable 才能吃掉落在这一层的触摸，别让手指捅到下面的棋盘
        veil.isClickable = true

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpLocal(24), dpLocal(24), dpLocal(24), dpLocal(24))
        }
        col.addView(
            TextView(this).apply {
                text = "准备开局"
                setTextColor(Palette.textDim)
                textSize = 14f
                gravity = Gravity.CENTER
            }
        )
        col.addView(
            TextView(this).apply {
                text = "开始"
                textSize = 17f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dpLocal(52), dpLocal(13), dpLocal(52), dpLocal(13))
                setTextColor(Palette.onAccent)
                setBackgroundColor(Palette.accent)
                isClickable = true
                setOnClickListener { openStartGate() }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpLocal(14) }
        )
        col.addView(
            TextView(this).apply {
                text = "调好难度和先后手，再按开始"
                setTextColor(Palette.textGhost)
                textSize = 12f
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpLocal(12) }
        )
        veil.addView(
            col,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        return veil
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 必须在 super.onCreate 之前把 Palette 摆正 ——
        // 子类在 onCreate 里就会开始解析颜色，晚一步就会拿到上一个主题的值
        ensureInitialized(this)
        super.onCreate(savedInstanceState)
        applySystemBars()
    }

    /**
     * 平板适配：把整页内容夹到一个最大宽度里并居中。
     *
     * ## 为什么改在这里，而不是 26 个 Activity 各改一遍
     *
     * 这个应用所有页面都是 `setContentView(root)`，root 是手写的 LinearLayout，
     * 宽度一律 MATCH_PARENT。在 12.7 寸平板上（横屏约 1600dp 宽）
     * 结果就是：一行卡片拉成 1600dp 的横条，中间几个字，两头全空；
     * 正文一行排到 100 多个字，眼睛找不到下一行的开头。
     *
     * 26 个页面各加一次 maxWidth 是 26 处重复代码、26 个忘记的机会。
     * 在基类里包一层，新写的页面自动也是对的。
     *
     * ## 为什么是 900dp
     *
     * 手机横屏约 800dp、常见平板竖屏 800~1100dp。900dp 刚好是
     * 「平板竖屏基本不裁、横屏裁掉多余空白」的位置。棋盘类也走这条：
     * 900dp 的棋盘比手机的 360dp 大得多（格子更好点），又不会大到
     * `min(w,h)` 把高度吃满、左右留一臂宽的空。
     */
    override fun setContentView(view: View?) {
        // 顺序很关键：先给盘面套上开局闸门，再让横屏重排去认"盘面"。
        // 反过来的话，重排记下的是原来的盘面 View，套上闸门后它已换了父容器，
        // 重排再往 root 里加就会重复挂载（旧容器残留一个空壳）。
        val gated = wrapWithStartGate(view)
        prepareLandscapeReflow(gated)
        super.setContentView(wrapForWideScreen(gated))
    }

    override fun setContentView(view: View?, params: ViewGroup.LayoutParams?) {
        val gated = wrapWithStartGate(view)
        prepareLandscapeReflow(gated)
        super.setContentView(wrapForWideScreen(gated), params)
    }

    /**
     * 转屏时重算一次。
     *
     * 所有 Activity 都声明了 `configChanges="orientation|screenSize"`（转屏不重建、
     * 不丢棋局），所以这一层不会自己重新走 onCreate。不更新的话，
     * 竖屏(1068dp) → 横屏(1600dp) 之后内容还停在竖屏那个宽度，右边一片空。
     *
     * 注：`smallestScreenWidthDp` 转屏不变，所以「是不是平板」这件事不需要重判，
     * 只需要重算「该不该夹、夹多宽」。
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySystemBars()
        // 横屏重排也要跟着转。configChanges 声明了 orientation，
        // 系统不会重建 Activity，所以这一层必须自己重排一次。
        applyLandscapeReflow()
        if (widthCap == null) return
        layoutCap(newConfig)
    }

    // ---------- 横屏重排 ----------

    /**
     * 横屏时把控制区搬到左边、盘面搬到右边。
     *
     * ## 为什么需要这一步
     *
     * 这个应用从来没有锁过方向（Manifest 里一处 `screenOrientation` 都没有），
     * 但 49 个页面都是手写 `LinearLayout(VERTICAL)`：顶栏 + 档位行 + 几个标签
     * 上下堆在盘面之上。竖屏没问题，**横屏就是灾难** —— 高度只剩 320dp，
     * 顶栏和档位吃掉 150dp 左右，盘面缩到 130~180dp，比竖屏还小。
     * 用户说的「横屏更合理」实际体验成了「横屏更差」，根子就在这里。
     *
     * ## 只改基类、不改 49 个页面
     *
     * 49 个页面各写一遍横屏布局，就是 49 处重复和 49 个漏掉的机会。
     * 它们的结构其实高度一致：顶栏/档位/标签 + **一个占满剩余高度的盘面**。
     * 所以这里用结构特征识别：找一个 `height=0 && weight>0` 的子 View，
     * 它就是盘面；其余的统统进左栏。
     *
     * ## 识别不中就不动
     *
     * 盘面必须**有且只有一个**，且不能是 ScrollView（首页那个权重子项是
     * 游戏列表的滚动容器，不是盘面，把列表挤到右边会很难看）。
     * 识别不中就保持原样 —— 宁可维持现状，也不能乱重排。
     */
    private fun prepareLandscapeReflow(view: View?) {
        val root = view as? LinearLayout ?: return
        if (root.orientation != LinearLayout.VERTICAL) return

        val n = root.childCount
        val heights = IntArray(n)
        val weights = FloatArray(n)
        val scrolls = BooleanArray(n)
        for (i in 0 until n) {
            val child = root.getChildAt(i)
            val lp = child.layoutParams as? LinearLayout.LayoutParams ?: continue
            heights[i] = lp.height
            weights[i] = lp.weight
            scrolls[i] = child is ScrollView
        }
        val idx = LandscapeReflow.pickBoardIndex(heights, weights, scrolls)
        if (idx < 0) return

        val board = root.getChildAt(idx)
        val saved = ArrayList<Pair<View, ViewGroup.LayoutParams>>(n)
        for (i in 0 until n) {
            val child = root.getChildAt(i)
            saved.add(child to child.layoutParams)
        }
        reflowRoot = root
        reflowBoard = board
        reflowSaved = saved
        applyLandscapeReflow()
    }

    /** 按当前方向摆一次：横屏搬成分栏，竖屏还原成原来的单列。 */
    private fun applyLandscapeReflow() {
        val root = reflowRoot ?: return
        val board = reflowBoard ?: return
        val landscape =
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // 竖屏：只有之前确实重排过才需要复原。
        // 不能无条件 restore —— 那是「removeAllViews + 原样加回」，
        // 49 个页面每次竖屏建页都白跑一遍，还可能踢掉正在跑的动画。
        if (!landscape) {
            if (reflowApplied) {
                restoreReflowChildren()
                reflowApplied = false
            }
            return
        }
        if (reflowApplied) {
            restoreReflowChildren()
            reflowApplied = false
        }

        detachAllSaved()

        // 左栏：除盘面以外的一切（顶栏、档位、标签、按钮），一项一行竖向排
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dpLocal(6), 0)
        }
        for ((child, _) in reflowSaved) {
            if (child === board) continue
            // 原子项可能带着 weight（比如顶栏内部的），搬到一个新父容器后
            // 纵向 weight 没意义，统一换成 WRAP_CONTENT，否则会被拉成半屏高
            left.addView(child, wrapRow())
        }
        // 先都按原样（横排）摆进去；哪些容器窄到放不下、需要翻成上下，
        // 要等 fitColumns() 算出左栏真实宽度后再定。

        // 左栏套滚动：横屏高度低，档位行堆多了要能划到
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(
                left,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(
            scroll,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, WIDTH_LEFT)
        )
        // 先给一个保底比例，真实宽度在 fitColumns() 里按棋盘实际需要重算。
        // 这里是「第一帧之前」的临时值，免得头一帧闪一下。
        row.addView(
            board,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, WIDTH_BOARD)
        )
        root.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        reflowApplied = true
        fitColumns(row, scroll, left, board)
    }

    /**
     * 左栏按**内容需要**定宽，剩下的全给棋盘。
     *
     * ## 之前算反了
     *
     * 上一版是「让棋盘报出它需要的宽，剩下的全给左栏」。正方形棋盘（围棋/同化棋）
     * 受**高度**限制，横屏只报 336dp，于是左栏吃掉剩下的 464dp（占 58%）——
     * 用户看到的「横屏后左边占的位置更大了」就是这个。
     * **棋盘不需要的宽度，不应该自动变成左栏的宽度。**
     *
     * ## 现在
     *
     * 1. 量左栏不翻转时的自然宽（每行子项内容宽之和）
     * 2. 超过预算 [MAX_LEFT_RATIO] 就把放不下的行翻成上下排，翻完再量
     * 3. 左栏 = 量出来的宽（夹在 [MIN_LEFT_RATIO]/[MIN_LEFT_DP] 与 [MAX_LEFT_RATIO] 之间）
     * 4. 棋盘 weight=1 吃满剩下的 —— 它自己会在里面居中
     */
    private fun fitColumns(row: LinearLayout, left: View, leftColumn: LinearLayout, board: View) {
        row.post {
            if (!reflowApplied) return@post
            val w = row.width
            val h = row.height
            if (w <= 0 || h <= 0 || (w == fittedWidth && h == fittedHeight)) return@post

            val maxLeft = (w * MAX_LEFT_RATIO).toInt()
            val minLeft = maxOf((w * MIN_LEFT_RATIO).toInt(), dpLocal(MIN_LEFT_DP))

            // 先量「不翻」时的自然宽；超预算才翻（翻完左栏会窄很多）
            var need = naturalWidthOf(leftColumn)
            if (!LandscapeReflow.fitsOnOneLine(need, maxLeft, dpLocal(2))) {
                stackIfNeeded(leftColumn, maxLeft)
                need = naturalWidthOf(leftColumn)
            }
            // 给棋盘留至少 120dp，否则平板窄边横屏时棋盘会小到不能看
            var leftW = need.coerceIn(minLeft, maxLeft)
            if (leftW > w - dpLocal(120)) leftW = maxOf(minLeft, w - dpLocal(120))

            val blp = board.layoutParams as LinearLayout.LayoutParams
            val llp = left.layoutParams as LinearLayout.LayoutParams
            // 没变就别改动 layoutParams —— 每次赋值都会再触发一次 layout
            if (llp.width == leftW && llp.weight == 0f) return@post
            llp.width = leftW
            llp.weight = 0f
            blp.width = 0
            blp.weight = 1f
            left.layoutParams = llp
            board.layoutParams = blp
            fittedWidth = w
            fittedHeight = h
        }
    }

    /**
     * 左栏「不翻转时需要多宽」= 各子项自然宽的最大值。
     *
     * 横排容器要算子项之和（它是横向排的），其它控件量子项自己。
     * 不能直接 `column.measure(UNSPECIFIED)` 拿 measuredWidth：
     * 子项都是 `MATCH_PARENT` 宽，在 UNSPECIFIED 下量出来是 0 或错值。
     */
    private fun naturalWidthOf(column: LinearLayout): Int {
        val unspec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        var maxW = 0
        for (i in 0 until column.childCount) {
            val c = column.getChildAt(i)
            val w = if (c is LinearLayout && c.orientation == LinearLayout.HORIZONTAL) {
                horizontalNeed(c, unspec)
            } else {
                c.measure(unspec, unspec)
                c.measuredWidth
            }
            if (w > maxW) maxW = w
        }
        return maxW + column.paddingLeft + column.paddingRight
    }

    /** 一个横排容器的自然宽：子项内容宽之和（含子项 margin 和容器 padding）。 */
    private fun horizontalNeed(g: LinearLayout, unspec: Int): Int {
        var total = g.paddingLeft + g.paddingRight
        for (k in 0 until g.childCount) {
            val c = g.getChildAt(k)
            c.measure(unspec, unspec)
            val lp = c.layoutParams as? LinearLayout.LayoutParams
            total += c.measuredWidth + (lp?.leftMargin ?: 0) + (lp?.rightMargin ?: 0)
        }
        return total
    }

    /**
     * 把左栏里**放不下**的横排容器翻成上下排。
     *
     * ## 为什么不能见横排就翻
     *
     * 播棋左栏全部翻成上下，高度从 180dp 涨到 486dp，必须滚动才能看到档位 ——
     * 那是把一个毛病换成另一个。所以先量：把每个容器的子项按自身内容宽
     * 量一遍加起来（`UNSPECIFIED` 不约束，拿到的是“它想多宽”），
     * 超过可用宽度才翻。放得下的仍然并排。
     *
     * 量的是**子项自己的内容宽**，不是容器的 measuredWidth：
     * chip 那种 `width=0 + weight=1` 的子项，在 UNSPECIFIED 下量容器会得 0，
     * 量子项才能拿到文字实际需要多宽。
     */
    private fun stackIfNeeded(left: LinearLayout, availablePx: Int) {
        if (availablePx <= 0) return
        val unspec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        // 倒着遍历：stackVertically 会改子项布局，但不增删 left 的子项，
        // 下标不会错位；倒序只是为了避免自己踩自己
        for (i in left.childCount - 1 downTo 0) {
            val g = left.getChildAt(i) as? LinearLayout ?: continue
            if (g.orientation != LinearLayout.HORIZONTAL) continue
            if (g is ScrollView) continue
            if (g.childCount < 2) continue
            val intrinsic = horizontalNeed(g, unspec)
            // 留 2dp 余量：刚好卡满的容器在实际排版里常因取整而被截一点
            if (!LandscapeReflow.fitsOnOneLine(intrinsic, availablePx, dpLocal(2))) {
                stackVertically(g)
            }
        }
    }

    /**
     * 把左栏里的容器从横排翻成竖排：顶栏的「返回 / 标题 / 悔棋 / 重开 / ?」
     * 和档位行的一排 chip，原来都是为了竖屏的**整屏宽**排成一行。
     * 挤进 1/3 宽的左栏后，一行里放不下就只剩截断和挤压。
     *
     * 换行做不了（子项都得保留），那就改方向：纵向一项一行，
     * 每个子项吃满左栏宽，文字完整可见。
     *
     * 只动直接子层，不递归：里面若还有嵌套的横排（比如一个按钮内在排图标+字），
     * 那一层是控件自己的布局意图，拆了会坏。
     */
    private fun stackVertically(v: View): View {
        val g = v as? LinearLayout ?: return v
        if (g.orientation != LinearLayout.HORIZONTAL) return v
        // 带滚动的容器（少数页面有）不翻：翻完就没有横向滑动，内容会被挤死
        if (g is ScrollView) return v
        // 先把原样记下来：转回竖屏时要靠它还原
        val originals = ArrayList<Pair<View, LinearLayout.LayoutParams>>(g.childCount)
        for (i in 0 until g.childCount) {
            val c = g.getChildAt(i)
            val lp = c.layoutParams as? LinearLayout.LayoutParams ?: continue
            originals.add(c to LinearLayout.LayoutParams(lp))
        }
        reflowFlipped.add(FlipRecord(g, g.orientation, g.gravity, originals))

        g.orientation = LinearLayout.VERTICAL
        // 原横排靠 CENTER_VERTICAL 对齐，竖排后要换成靠左；
        // 否则每行都居中，长标题左右都不齐，很难读
        g.gravity = Gravity.START
        for (i in 0 until g.childCount) {
            val c = g.getChildAt(i)
            val lp = c.layoutParams as? LinearLayout.LayoutParams ?: continue
            // 横排里的 weight 是「分横向剩余空间」，竖排后变成「分高」—
            // 会把一行标题拉成半个屏高。统一换成自适应。
            lp.weight = 0f
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            c.layoutParams = lp
        }
        return g
    }

    /** 把翻转过的容器改回横排。必须在下一次 stackVertically 前调，否则记录会越积越多。 */
    private fun restoreFlipped() {
        if (reflowFlipped.isEmpty()) return
        for (rec in reflowFlipped) {
            rec.view.orientation = rec.orientation
            rec.view.gravity = rec.gravity
            for ((c, lp) in rec.children) c.layoutParams = lp
        }
        reflowFlipped.clear()
    }

    /**
     * 左栏里一行的 LayoutParams：横向吃满、纵向自适应。
     *
     * 原子项可能带着 weight（比如顶栏内部的），搬进新父容器后纵向 weight
     * 没意义 —— 不显式换掉就会被拉成半个屏高。
     */
    private fun wrapRow() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    /** 把重排过的子 View 按原始 LayoutParams 放回去。 */
    private fun restoreReflowChildren() {
        val root = reflowRoot ?: return
        // 先把被翻成竖排的容器改回横排，再放回 root ——
        // 顺序反了也一样，但先还原再入树能避免一次错误的测量
        restoreFlipped()
        detachAllSaved()
        for ((child, lp) in reflowSaved) root.addView(child, lp)
        fittedWidth = -1
        fittedHeight = -1
    }

    /**
     * 把所有「原包子 View」从**各自的现任父容器**上摘下来。
     *
     * ## 为什么不能只写 `root.removeAllViews()`
     *
     * 重排后 root 的唯一子项是 `row`，`board` 的父是 `row`、其余控件的父是
     * 左栏里的 `left`。`root.removeAllViews()` 只摘掉 `row` 这一层，
     * `board` 仍然挂在 `row` 上 —— 接着 `root.addView(board)` 会直接抛
     * `IllegalStateException: The specified child already has a parent`。
     * 所以必须逐个从现任父容器上摘。
     */
    private fun detachAllSaved() {
        val root = reflowRoot ?: return
        root.removeAllViews()
        for ((child, _) in reflowSaved) {
            (child.parent as? ViewGroup)?.removeView(child)
        }
    }

    private fun dpLocal(v: Int) =
        (v * resources.displayMetrics.density + 0.5f).toInt()

    /** 按当前屏幕宽度摆正「两侧空白 + 内容」的宽度。 */
    private fun layoutCap(cfg: Configuration) {
        val content = cappedContent ?: return
        val left = cappedLeft ?: return
        val right = cappedRight ?: return
        val target = cappedWidthPx(cfg)

        val clp = content.layoutParams as LinearLayout.LayoutParams
        val llp = left.layoutParams as LinearLayout.LayoutParams
        val rlp = right.layoutParams as LinearLayout.LayoutParams
        if (target <= 0) {
            // 屏幕没那么宽（平板竖屏的窄边）—— 内容自己撑满，两侧不留白。
            // 这里必须用 weight=1 + width=0，不能写 MATCH_PARENT：
            // 横向 LinearLayout 里 MATCH_PARENT 会和带 weight 的兄弟抢宽度。
            clp.width = 0
            clp.weight = 1f
            llp.width = 0; llp.weight = 0f
            rlp.width = 0; rlp.weight = 0f
        } else {
            clp.width = target
            clp.weight = 0f
            llp.width = 0; llp.weight = 1f
            rlp.width = 0; rlp.weight = 1f
        }
        content.layoutParams = clp
        left.layoutParams = llp
        right.layoutParams = rlp
    }

    /**
     * 需要夹宽时返回内容该有的像素宽；不需要时返回 0（表示「撑满」）。
     *
     * 直接比 dp，不绕到 px 再除回来：`screenWidthDp` 本来就是 dp，
     * 多乘一次 density 除了制造四舍五入的边界误差（刚好多 1px 就不夹了）没有好处。
     */
    private fun cappedWidthPx(cfg: Configuration): Int {
        if (cfg.screenWidthDp <= CONTENT_MAX_WIDTH_DP) return 0
        return (CONTENT_MAX_WIDTH_DP * resources.displayMetrics.density + 0.5f).toInt()
    }

    /**
     * 把内容放进「空白 + 内容 + 空白」的三段横排里，靠两侧空白挤到中间。
     *
     * 用两个 weight=1 的空 View 撑开，而不是给内容加 margin：
     * margin 是固定值，屏幕宽一点窄一点都差着；weight 会自己均分剩余宽度。
     *
     * **只要是平板就包**（哪怕竖屏不需要夹）—— 否则竖屏不包、横屏才包的设备，
     * 转屏时没有可复用的容器，只能整页重建（而重建就丢棋局）。
     */
    private fun wrapForWideScreen(content: View?): View? {
        if (content == null) return null
        // 不是平板（手机、小屏）就原样返回，一行代码也不多花
        if (resources.configuration.smallestScreenWidthDp < TABLET_MIN_WIDTH_DP) return content

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            // 两侧留白必须是页面底色，否则深色主题下会看到两条黑边
            setBackgroundColor(Palette.bg)
        }
        val left = View(this)
        val right = View(this)
        row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        row.addView(content, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        row.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))

        widthCap = row
        cappedContent = content
        cappedLeft = left
        cappedRight = right
        // 先按当前方向摆一次（平板竖屏常常不需要夹宽）
        layoutCap(resources.configuration)
        return row
    }

    override fun onResume() {
        super.onResume()
        // 从「我的」切完主题返回时，Palette 可能已经变了。
        // 这里只同步系统栏；页面内的控件是重新创建的（切主题会 recreate 栈顶之前的页面），
        // 不会出现"字是旧的、底色是新的"这种半新半旧状态。
        applySystemBars()
    }

    /** 浅色主题下状态栏图标要变深，否则白底白字看不见。 */
    private fun applySystemBars() {
        val dark = Palette.dark
        window.statusBarColor = Palette.bg
        window.navigationBarColor = Palette.bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            if (dark) {
                0
            } else {
                android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                    android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
    }

    companion object {
        const val KEY_DARK = "theme_dark"
        private const val PREF = "theme"

        /** 小于这个宽度（dp）就当手机处理，不做任何夹宽。 */
        const val TABLET_MIN_WIDTH_DP = 600

        /** 平板上内容区的最大宽度。超过就居中显示，两侧留白。 */
        const val CONTENT_MAX_WIDTH_DP = 900

        // 横屏分栏：左栏按内容定宽（夹在这两个比例之间），其余全归棋盘。
        // 真实宽度由 fitColumns() 重算，这两条只是下限/上限。
        const val WIDTH_LEFT = 0.34f
        const val WIDTH_BOARD = 1f
        const val MIN_LEFT_RATIO = 0.22f
        const val MIN_LEFT_DP = 140
        const val MAX_LEFT_RATIO = 0.42f
        fun themePrefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

        fun isDark(ctx: Context): Boolean = themePrefs(ctx).getBoolean(KEY_DARK, true)

        fun setDark(ctx: Context, dark: Boolean) {
            themePrefs(ctx).edit().putBoolean(KEY_DARK, dark).apply()
            Palette.dark = dark
        }

        /**
         * 首次启动的默认值：**无脑深色**。
         *
         * 不跟系统走。理由：这个应用一直是深色，老用户升级上来突然变成白的
         * 会当成 bug；而"跟系统"还要处理系统在夜间自动切换、切了之后
         * 我们的界面没跟着变（我们不是 DayNight 主题）这类不一致。
         * 想要浅色的人自己点一下开关，一次点击换来可预期的行为，值得。
         */
        fun ensureInitialized(ctx: Context) {
            val p = themePrefs(ctx)
            Palette.dark = p.getBoolean(KEY_DARK, true)
        }
    }
}
