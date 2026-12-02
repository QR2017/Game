package com.qr2017.game.core

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        // 必须在 super.onCreate 之前把 Palette 摆正 ——
        // 子类在 onCreate 里就会开始解析颜色，晚一步就会拿到上一个主题的值
        ensureInitialized(this)
        super.onCreate(savedInstanceState)
        applySystemBars()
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
