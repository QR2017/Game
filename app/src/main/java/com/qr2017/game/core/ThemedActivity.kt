package com.qr2017.game.core

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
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
        prepareLandscapeReflow(view)
        super.setContentView(wrapForWideScreen(view))
    }

    override fun setContentView(view: View?, params: ViewGroup.LayoutParams?) {
        prepareLandscapeReflow(view)
        super.setContentView(wrapForWideScreen(view), params)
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

        // 左栏：除盘面以外的一切（顶栏、档位、标签、按钮）
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dpLocal(6), 0)
        }
        for ((child, _) in reflowSaved) {
            if (child === board) continue
            // 原子项可能带着 weight（比如顶栏内部的），搬到一个新父容器后
            // 纵向 weight 没意义，统一换成 WRAP_CONTENT，否则会被拉成半屏高
            left.addView(
                child,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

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
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        // 盘面占 2/3：手机竖屏 360dp、横屏约 800dp，左栏 267dp 够放档位和标签，
        // 盘面拿到 533dp×320dp 的有效区。比原来「800dp 宽但只有 136dp 高」好得多：
        // 正方形盘面吃的是 min(宽, 高)，原来的高度才是真正的卡子。
        row.addView(
            board,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2f)
        )
        root.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        reflowApplied = true
    }

    /** 把重排过的子 View 按原始 LayoutParams 放回去。 */
    private fun restoreReflowChildren() {
        val root = reflowRoot ?: return
        detachAllSaved()
        for ((child, lp) in reflowSaved) root.addView(child, lp)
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
