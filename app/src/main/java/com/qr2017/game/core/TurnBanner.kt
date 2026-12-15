package com.qr2017.game.core

import android.graphics.drawable.GradientDrawable
import android.widget.TextView

/**
 * 双人同屏的「该谁动」提示条。
 *
 * ## 为什么要它
 *
 * 双人档里两边共用一块屏，顶部那行「轮到红方 / 轮到白方」是**纯文字**：
 * 一字之差，颜色一样，两个人轮流低头看手机时极易看漏，走错一步才发现。
 * 用户 2026-12-15 报的就是这个。
 *
 * 这里不新增控件 —— 只是把已有的状态栏按当前行棋方染色：
 * 先手方暖色、后手方冷色，颜色一翻就知道换人了。**看得见颜色比读得懂文字快。**
 *
 * 棋盘自带朝向的游戏（象棋、国际象棋、斗兽棋、陆战棋、暗棋）另有边缘亮线，
 * 那条更准（贴着自己那半场）；这里是给没有「我的半场」的棋类用的兜底。
 */
object TurnBanner {

    /** 先手方（棋盘上的 "P1" / 红 / 黑 / 深蓝…）的强调色。 */
    private const val FIRST = "#EDC22E"

    /** 后手方的强调色。 */
    private const val SECOND = "#5FB4F0"

    /**
     * 给状态栏上色。
     *
     * [firstSide] 为 null 表示**单人档**：清掉染色，恢复默认白字。
     * 必须能清 —— 同一块 View 会在切换档位时复用，不清理就会出现
     * 「切回单人档，状态栏还是双人档的颜色」。
     */
    fun paint(tv: TextView, firstSide: Boolean?) {
        if (firstSide == null) {
            tv.background = null
            tv.setTextColor(Palette.p("#F2F1F5"))
            return
        }
        val accent = if (firstSide) FIRST else SECOND
        tv.setTextColor(Palette.p(accent))
        tv.background = GradientDrawable().apply {
            cornerRadius = tv.resources.displayMetrics.density * 10f
            // 底色只用 18% 的强调色：够看出「现在是哪一方」，
            // 又不至于把整条状态栏糊成一块色板挡住文字
            setColor(Palette.p(if (firstSide) "#2EEDC22E" else "#2E5FB4F0"))
        }
    }
}
