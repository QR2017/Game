package com.qr2017.game.net

import android.content.Intent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.qr2017.game.ataxx.AtaxxLanActivity
import com.qr2017.game.connect4.Connect4LanActivity
import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity
import com.qr2017.game.gomoku.GomokuLanActivity
import com.qr2017.game.othello.OthelloLanActivity

/**
 * 局域网联机的**游戏选择页**。
 *
 * ## 为什么这页必须存在
 *
 * 0.2.13 时只有一个游戏，首页横幅点进去就是五子棋，没毛病。
 * 现在有四个，横幅直连五子棋就等于「另外三个做好了但没入口」——
 * 这正是 0.2.13 踩过的坑（当时把联机塞进分类列表的末尾，
 * 14 个游戏默认只露 2 个，等于没做入口）。
 *
 * 所以横幅 → 这一页 → 具体游戏。多一次点击，但四个游戏都看得见。
 *
 * ## 为什么不复用 Games.all 的卡片样式
 *
 * 那边一张卡片是一个「游戏」（带未读数、最近玩过、分类），
 * 这里一个条目是「同一种对局的四分之一」。硬塞进去要把 4 个新 id
 * 全部注册成游戏，会连带进排行榜、最近玩、搜索 —— 全是不该有的。
 * 这里自己的样式简单得多，也就三十行。
 */
class LanPickerActivity : ThemedActivity() {

    /** 一条可选的对局。顺序就是屏幕上的顺序。 */
    private data class Item(
        val name: String,
        val desc: String,
        val emoji: String,
        val launch: Class<*>
    )

    private val items = listOf(
        Item("五子棋", "15×15，先连五子者胜", "⚫", GomokuLanActivity::class.java),
        Item("黑白棋", "翻子占地盘，子多者胜", "◐", OthelloLanActivity::class.java),
        Item("四子棋", "七列落子，先连四子者胜", "🔴", Connect4LanActivity::class.java),
        Item("同化棋", "跳过去把周围敌子变成自己的", "🟣", AtaxxLanActivity::class.java)
    )

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(6))
        }
        val back = TextView(this).apply {
            text = "‹ 返回"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 14f
            setPadding(dp(8), dp(6), dp(8), dp(6))
            isClickable = true
            setOnClickListener { finish() }
        }
        head.addView(back)
        head.addView(TextView(this).apply {
            text = "局域网对战"
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(head)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(24))
        }

        body.addView(TextView(this).apply {
            text = "两台手机连同一个 Wi-Fi。选一个对局，一台开房、一台加入。"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            setPadding(0, 0, 0, dp(16))
        })

        for (it in items) body.addView(card(it))

        val ips = LanDiscovery.localAddresses()
        body.addView(TextView(this).apply {
            text = if (ips.isEmpty()) "本机 IP 读取失败，请到系统设置里查看"
            else "本机 IP：${ips.joinToString(" / ")}"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })

        root.addView(ScrollView(this).apply { addView(body) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, b.top, 0, b.bottom)
            insets
        }
        setContentView(root)
    }

    private fun card(item: Item): TextView = TextView(this).apply {
        text = "${item.emoji}  ${item.name}\n${item.desc}"
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 15f
        setLineSpacing(dp(4).toFloat(), 1f)
        setPadding(dp(16), dp(16), dp(16), dp(16))
        isClickable = true
        setOnClickListener {
            startActivity(Intent(this@LanPickerActivity, item.launch))
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
