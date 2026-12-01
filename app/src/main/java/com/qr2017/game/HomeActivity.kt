package com.qr2017.game

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.qr2017.game.game2048.GameActivity as Game2048Activity
import com.qr2017.game.minesweeper.MinesweeperActivity
import com.qr2017.game.snake.SnakeActivity

/**
 * 首页：游戏列表。
 *
 * 现在只有一个 2048，但结构按"以后会变多"来写 ——
 * 每加一个游戏只要在 `GAMES` 里加一行，界面自己长出来。
 */
class HomeActivity : AppCompatActivity() {

    /** 一个游戏条目。`ready = false` 的显示成灰色、点了提示"还在做"。 */
    private class Game(
        val name: String,
        val desc: String,
        val emoji: String,
        val ready: Boolean,
        val open: (() -> Unit)? = null
    )

    private val games = listOf(
        Game("2048", "滑动合并，凑出 2048", "🔢", true) {
            // 子包必须显式 import：Kotlin 不像 Java 那样把子包名当相对限定符解析，
            // 直接写 game2048.GameActivity 会被当成变量名而报「找不到引用」。
            startActivity(Intent(this@HomeActivity, Game2048Activity::class.java))
        },
        Game("俄罗斯方块", "消行得分，越往后越快", "🧱", false),
        Game("扫雷", "点开格子，避开地雷", "💣", true) {
            startActivity(Intent(this@HomeActivity, MinesweeperActivity::class.java))
        },
        Game("贪吃蛇", "越吃越长，别撞自己", "🐍", true) {
            startActivity(Intent(this@HomeActivity, SnakeActivity::class.java))
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#16151A"))
            setPadding(dp(20), dp(28), dp(20), dp(20))
        }

        val title = TextView(this).apply {
            text = "小游戏"
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title)

        val sub = TextView(this).apply {
            text = "不联网 · 没有广告 · 装完就能玩"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            setPadding(0, dp(4), 0, dp(20))
        }
        root.addView(sub)

        for (g in games) root.addView(card(g), bottomMargin(dp(10)))

        // 屏幕小时能滚，不会把最后一条挤出屏幕
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun card(g: Game): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232229"))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            alpha = if (g.ready) 1f else 0.42f
            setOnClickListener {
                if (g.ready) g.open?.invoke()
                else android.widget.Toast.makeText(
                    this@HomeActivity, "${g.name} 还在做", android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }

        val emoji = TextView(this).apply {
            text = g.emoji
            textSize = 26f
            setPadding(0, 0, dp(14), 0)
        }
        row.addView(emoji)

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = g.name
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
        })
        col.addView(TextView(this).apply {
            text = if (g.ready) g.desc else "还在做"
            setTextColor(Color.parseColor("#9A98A6"))
            textSize = 12f
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (g.ready) {
            row.addView(TextView(this).apply {
                text = "›"
                setTextColor(Color.parseColor("#EDC22E"))
                textSize = 22f
            })
        }
        return row
    }

    private fun bottomMargin(v: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = v }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
