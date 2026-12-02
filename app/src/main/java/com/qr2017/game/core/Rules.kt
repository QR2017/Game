package com.qr2017.game.core

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * 玩法说明弹窗。
 *
 * 规则文案本身写在 [com.qr2017.game.Games.Info.rules] 里，和游戏注册表放在一起 ——
 * 加新游戏时"顺手把规则写了"变成一个动作，不会出现"游戏做完了但没人知道怎么玩"。
 *
 * 为什么要专门做这个：
 * 原来只有首页卡片一行 `desc`（12 个字）和游戏内一行 `tvHint`（写的是操作不是规则）。
 * 斗兽棋只说了"鼠能吃象"，没说"进对方兽穴即胜"；
 * 象棋最反直觉的"困毙也算输"在界面上一个字都没有。
 * 这类游戏的规则光靠试错推不出来，玩家会以为游戏坏了。
 */
object Rules {

    /** 没有规则文案时返回 false，调用方据此决定要不要显示入口。 */
    fun has(id: String): Boolean =
        (com.qr2017.game.Games.byId(id)?.rules?.isNotEmpty()) == true

    fun show(activity: Activity, id: String) {
        val info = com.qr2017.game.Games.byId(id) ?: return
        if (info.rules.isEmpty()) return

        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            // 弹窗内边距用 dp，和其余界面一致
            val d = activity.resources.displayMetrics.density
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (4 * d).toInt())
        }

        for ((i, line) in info.rules.withIndex()) {
            val d = activity.resources.displayMetrics.density
            body.addView(TextView(activity).apply {
                text = "${i + 1}. $line"
                setTextColor(Palette.p("#F2F1F5"))
                textSize = 14f
                setLineSpacing(0f, 1.35f)
                setPadding(0, 0, 0, (10 * d).toInt())
            })
        }

        // 成绩口径单独一段。玩家最常问的就是"这游戏怎么算分"。
        if (info.unit.isNotEmpty()) {
            val d = activity.resources.displayMetrics.density
            body.addView(TextView(activity).apply {
                text = "成绩按「${info.unit}」记，" +
                    if (info.lowerIsBetter) "越少越好" else "越多越好"
                setTextColor(Palette.p("#9A98A6"))
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.START
                setPadding(0, (2 * d).toInt(), 0, 0)
            })
        }

        AlertDialog.Builder(activity)
            .setTitle("${info.name} · 玩法")
            .setView(body)
            .setPositiveButton("知道了", null)
            .show()
    }
}
