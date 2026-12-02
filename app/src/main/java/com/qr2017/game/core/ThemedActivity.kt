package com.qr2017.game.core

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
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
        super.setContentView(wrapForWideScreen(view))
    }

    override fun setContentView(view: View?, params: ViewGroup.LayoutParams?) {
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
        if (widthCap == null) return
        layoutCap(newConfig)
    }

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
