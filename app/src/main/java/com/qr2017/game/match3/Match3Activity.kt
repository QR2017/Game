package com.qr2017.game.match3

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ThemedActivity
import kotlin.random.Random

/**
 * 三消界面。
 *
 * ## 为什么没有「步数限制」
 *
 * 两种做法：限步（到步数结算）或无限（一直玩到不想玩）。
 * 用户前面反复抱怨「关卡太少」，限步会变成另一种「玩几下就结束」。
 * 所以做成**无限模式**：分数一直涨，退出即结束，成绩记最高分。
 *
 * ## 成绩什么时候写
 *
 * 每次交换成功后立刻写一次（`prefs.addRecord` 内部只保留前十），
 * 不等到退出 —— 中途被系统杀掉也不会丢最高分。
 */
class Match3Activity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "match3"
    }

    private lateinit var game: Match3
    private lateinit var view: Match3View
    private lateinit var tvScore: TextView
    private lateinit var tvBest: TextView

    private val sp by lazy { getSharedPreferences("match3", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private var roundAt = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvScore = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 15f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        head.addView(tvScore, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(textBtn("重来") { confirmReset() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(2))
        }
        root.addView(tvBest)

        view = Match3View(this)
        view.onSwap = { res ->
            fx.buzz(5)
            fx.beep(if (res.cascade >= 2) Fx.Kind.SCORE else Fx.Kind.EAT)
            if (res.reshuffled) {
                fx.beep(Fx.Kind.OVER)
                toast("没有可消的了，已自动重排")
            }
            prefs.addRecord(boardKey(), game.score, roundAt, lowerIsBetter = false)
            refresh()
        }
        view.onInvalid = { fx.buzz(3) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点一个方块，再点相邻的方块交换 · 三个以上同色连成一线就消"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(10), dp(6) + bars.top, dp(10), dp(6) + bars.bottom)
            insets
        }
        setContentView(root)

        restoreOrNew()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        sp.edit().putString("board", game.serialize()).apply()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.MATCH3_BOARDS[0])

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val g = Match3()
            if (g.deserialize(saved)) {
                game = g
                attach()
                return
            }
        }
        newGame()
    }

    private fun newGame() {
        // 换种子：否则每次重开都是同一盘
        game = Match3(seed = Random.nextInt(1, 1 shl 20))
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.clearSelection()
        refresh()
    }

    private fun refresh() {
        tvScore.text = "${game.score} 分"
        val b = prefs.best(boardKey(), false)
        tvBest.text = buildString {
            append("最高 ")
            append(if (b <= 0) "—" else "$b")
            append(" · 已走 ${game.moves} 步")
            if (game.bestCascade >= 2) append(" · 最长连锁 ${game.bestCascade}")
        }
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前 ${game.score} 分会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ -> newGame() }
            .show()
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 13f
        setPadding(dp(6), dp(6), dp(6), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
