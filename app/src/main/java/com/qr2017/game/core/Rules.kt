package com.qr2017.game.core

import android.app.Activity
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * 玩法说明弹窗。
 *
 * 文案在 [RuleBook]，用 `Games.ruleBook(id)` 取。
 *
 * ## 这一版改了什么，为什么
 *
 * 用户的原话是「规则说明太简陋了，经常看不懂，希望能让没玩过的人看完规则也知道怎么玩」。
 *
 * 排查下来**不只是文案糙，是三件事叠在一起**：
 *
 * 1. **没有结构**：原来是一列平铺的短句，目标、操作、胜负条件、反直觉的点全混在一起，
 *    读的人不知道自己在读哪一部分。现在分「目标 / 怎么玩 / 怎么算赢 / 小贴士」四段，
 *    标题独立一行、加粗、带颜色。
 *
 * 2. **`**星号**` 直接上屏**：旧文案里写了 `**大子吃小子**` 想强调，但这里是用 `text = line`
 *    直接塞的，玩家看到的就是带星号的原文。现在真的解析成加粗 ——
 *    玩家是扫读的，反直觉的那句不加粗就等于没写。
 *
 * 3. **装不下**：旧约束每条 ≤44 字、最多 10 条，象棋和陆战棋用这点字数讲不清。
 *    现在文案上限放宽（见 `check_static.py`），并且弹窗**可以滚动**，
 *    长一点不会把「知道了」按钮挤到屏幕外。
 *
 * ## 为什么标题不用 `TextView.setTextAppearance`
 *
 * 主题里那几个样式在深浅色模式下对比度都是按单行标题调的，
 * 直接设 `setTextColor(Palette.p(...))` 更可控，也不受宿主主题影响。
 */
object Rules {

    /** 有没有玩法说明。没有就不显示入口按钮。 */
    fun has(id: String): Boolean = com.qr2017.game.Games.hasRules(id)

    fun show(activity: Activity, id: String) {
        val info = com.qr2017.game.Games.byId(id) ?: return
        val book = com.qr2017.game.Games.ruleBook(id)
        if (book.isEmpty()) return

        val d = activity.resources.displayMetrics.density

        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (20 * d).toInt(), (14 * d).toInt(),
                (20 * d).toInt(), (6 * d).toInt()
            )
        }

        for (section in book) {
            body.addView(TextView(activity).apply {
                text = section.title
                // 用 Palette.accent（已登记映射 #EDC22E → 浅色下 #A8790A）。
                // **别直接写新 hex**：Palette.i() 在深色下原样返回，
                // 未登记的颜色只会在浅色模式暴露成"深色字压在深色底上"。
                setTextColor(Palette.accent)
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.04f
                setPadding(0, (12 * d).toInt(), 0, (6 * d).toInt())
            })
            for (line in section.lines) {
                body.addView(TextView(activity).apply {
                    text = bold(line)
                    setTextColor(Palette.text)
                    textSize = 14f
                    setLineSpacing((4 * d), 1f)
                    setPadding((2 * d).toInt(), 0, 0, (4 * d).toInt())
                })
            }
        }

        // 成绩口径单独一段。玩家最常问的就是"这游戏怎么算分"。
        if (info.unit.isNotEmpty()) {
            body.addView(TextView(activity).apply {
                text = "成绩按「${info.unit}」记，" +
                    if (info.lowerIsBetter) "越少越好" else "越多越好"
                setTextColor(Palette.textDim)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.START
                setPadding(0, (14 * d).toInt(), 0, 0)
            })
        }

        // 象棋、陆战棋这类条目多，一屏放不下。
        //
        // **不要自己再套一层 ScrollView**：AlertDialog 内部已经把自定义视图
        // 放进它自己的滚动框里了（AlertController 的 customPanel），
        // 再套一层会变成「滚动里套滚动」，手势和测量都会出问题。
        // 这里只要把 body 交出去，超长时它自己就能滚。
        AlertDialog.Builder(activity)
            .setTitle("${info.name} · 玩法")
            .setView(body)
            .setPositiveButton("知道了", null)
            .show()
    }

    /**
     * 把一行文案切成「(文字, 是否加粗)」段。
     *
     * **纯函数，不碰任何 Android 类** —— 所以它能在 JVM 单测里直接断言。
     * 这不是洁癖：[bold] 里要用 `SpannableString`，那玩意儿在单测里实例化不了，
     * 而"星号有没有正确解析"恰恰是最需要被测住的地方 ——
     * 旧版直接把带 `**` 的原文 `text = line` 塞进 TextView，
     * 玩家看到的是 `**大子吃小子**` 这种印着星号的句子。
     *
     * 落单的 `**`（没有配对）按**普通文字原样保留**，不会把后半句吞掉 ——
     * 宁可少加粗一处，也不要让玩家看不到内容。
     */
    fun boldSegments(raw: String): List<Pair<String, Boolean>> {
        val out = ArrayList<Pair<String, Boolean>>()
        if (!raw.contains("**")) {
            out.add(raw to false)
            return out
        }
        var i = 0
        val plain = StringBuilder()
        while (i < raw.length) {
            if (raw.startsWith("**", i)) {
                val close = raw.indexOf("**", i + 2)
                if (close < 0) {
                    // 落单：剩下的整段当普通文字，一个字符都不丢
                    plain.append(raw, i, raw.length)
                    break
                }
                if (plain.isNotEmpty()) {
                    out.add(plain.toString() to false)
                    plain.setLength(0)
                }
                out.add(raw.substring(i + 2, close) to true)
                i = close + 2
            } else {
                plain.append(raw[i])
                i++
            }
        }
        if (plain.isNotEmpty()) out.add(plain.toString() to false)
        return out
    }

    /** 把 `**加粗**` 渲染成真的粗体。没有星号就原样返回，省一次对象分配。 */
    fun bold(raw: String): CharSequence {
        if (!raw.contains("**")) return raw

        val sb = StringBuilder()
        val spans = ArrayList<Pair<Int, Int>>()
        for ((text, strong) in boldSegments(raw)) {
            if (strong) {
                val start = sb.length
                sb.append(text)
                if (sb.length > start) spans.add(start to sb.length)
            } else {
                sb.append(text)
            }
        }

        val s = SpannableString(sb.toString())
        for ((a, b) in spans) {
            s.setSpan(StyleSpan(Typeface.BOLD), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return s
    }
}
