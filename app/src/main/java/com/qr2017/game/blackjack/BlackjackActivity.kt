package com.qr2017.game.blackjack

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

/**
 * 21 点界面。
 *
 * ## 为什么按钮用 TextView 而不是自绘
 *
 * 「要牌 / 停牌 / 加注 / 减注」是文字按钮，自绘要自己算基线、做点击热区，
 * 还拿不到无障碍与按下反馈。原生 TextView + 背景色块最省事也最不容易点错。
 *
 * ## 成绩记什么
 *
 * 记「留在桌上的筹码」而不是「赢了几局」：筹码归零会被补到 100，
 * 所以筹码上限反映的是**你最多赚到过多少**，比「局数」更能区分水平。
 * 一局结算后立刻写一次成绩（不等到退出），否则赢了大钱没保存就亏了。
 */
class BlackjackActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "blackjack"
    }

    private lateinit var game: Blackjack
    private lateinit var view: BlackjackView
    private lateinit var tvChips: TextView
    private lateinit var tvMsg: TextView
    private lateinit var btnHit: TextView
    private lateinit var btnStand: TextView
    private lateinit var btnDeal: TextView
    private lateinit var btnBetDown: TextView
    private lateinit var btnBetUp: TextView
    private lateinit var btnNext: TextView

    private val sp by lazy { getSharedPreferences("blackjack", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private var roundAt = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(4))
        }
        head.addView(btn("‹ 返回") { finish() })
        tvChips = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 14f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        head.addView(tvChips, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(btn("重来") { confirmReset() })
        head.addView(btn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        view = BlackjackView(this)
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvMsg = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }
        root.addView(tvMsg)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(10))
        }
        btnBetDown = btn("− 注") { changeBet(-5) }
        btnDeal = btn("发牌") { doDeal() }
        btnBetUp = btn("注 +") { changeBet(5) }
        btnHit = btn("要牌") { doHit() }
        btnStand = btn("停牌") { doStand() }
        btnNext = btn("下一局") { nextRound() }
        bar.addView(btnBetDown, weight())
        bar.addView(btnDeal, weight())
        bar.addView(btnBetUp, weight())
        bar.addView(btnHit, weight())
        bar.addView(btnStand, weight())
        bar.addView(btnNext, weight())
        root.addView(bar)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        setContentView(root)

        restoreOrNew()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        sp.edit().putString("board", game.serialize()).apply()
        // 筹码落袋为安：退出前也写一次，免得只在结算时写
        prefs.addRecord(boardKey(), game.chips, roundAt, lowerIsBetter = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.BLACKJACK_BOARDS[0])

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val g = Blackjack()
            if (g.deserialize(saved)) {
                game = g
                // 存档时如果停在 PLAY，玩家回来可以接着要牌；DONE 则等下一局
                attach()
                return
            }
        }
        newGame()
    }

    private fun newGame() {
        game = Blackjack(kotlin.random.Random.nextInt(1, 1 shl 20))
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        refresh()
    }

    private fun changeBet(d: Int) {
        if (game.phase != Blackjack.Phase.BET) return
        game.changeBet(d)
        fx.buzz(3)
        refresh()
    }

    private fun doDeal() {
        if (game.phase != Blackjack.Phase.BET) return
        if (!game.deal()) {
            toast("筹码不够下注了")
            return
        }
        fx.buzz(6)
        fx.beep(Fx.Kind.EAT)
        if (game.phase == Blackjack.Phase.DONE) onSettled()
        refresh()
    }

    private fun doHit() {
        if (game.phase != Blackjack.Phase.PLAY) return
        val alive = game.hit()
        fx.buzz(5)
        if (!alive) {
            fx.beep(Fx.Kind.OVER)
            onSettled()
        } else if (game.phase == Blackjack.Phase.DONE) {
            onSettled()
        }
        refresh()
    }

    private fun doStand() {
        if (game.phase != Blackjack.Phase.PLAY) return
        game.stand()
        if (game.result == Blackjack.Result.WIN) fx.beep(Fx.Kind.SCORE)
        else if (game.result == Blackjack.Result.LOSE) fx.beep(Fx.Kind.OVER)
        else fx.beep(Fx.Kind.EAT)
        onSettled()
        refresh()
    }

    private fun nextRound() {
        game.nextRound()
        roundAt = System.currentTimeMillis()
        refresh()
    }

    /** 一局结算：写成绩、更新提示。**不弹对话框** —— 21 点是连续玩，弹框打断节奏。 */
    private fun onSettled() {
        prefs.addRecord(boardKey(), game.chips, roundAt, lowerIsBetter = false)
    }

    private fun refresh() {
        val g = game
        tvChips.text = "筹码 ${g.chips} · 注 ${if (g.phase == Blackjack.Phase.BET) "${g.bet}" else "—"}"
        tvMsg.text = when (g.result) {
            Blackjack.Result.BLACKJACK -> "黑杰克！赢得 ${(g.bet * Blackjack.BLACKJACK_PAY).toInt()} 筹码"
            Blackjack.Result.WIN -> "你赢了 +${g.bet}"
            Blackjack.Result.LOSE -> if (g.busted(g.player)) "爆牌了，-${g.bet}" else "输了 -${g.bet}"
            Blackjack.Result.PUSH -> "平局，退回 ${g.bet}"
            Blackjack.Result.NONE -> when (g.phase) {
                Blackjack.Phase.BET -> "下注 ${g.bet}，点「发牌」开始"
                Blackjack.Phase.PLAY -> {
                    val pv = g.total(g.player)
                    if (pv == 21) "21 点！点「停牌」收" else "你要牌还是要停牌？"
                }
                Blackjack.Phase.DONE -> ""
            }
        }
        // 按阶段显隐按钮：一次只给该做的事，避免点错
        val betPhase = g.phase == Blackjack.Phase.BET
        val playPhase = g.phase == Blackjack.Phase.PLAY
        val donePhase = g.phase == Blackjack.Phase.DONE
        btnBetDown.visibility = if (betPhase) android.view.View.VISIBLE else android.view.View.GONE
        btnBetUp.visibility = if (betPhase) android.view.View.VISIBLE else android.view.View.GONE
        btnDeal.visibility = if (betPhase) android.view.View.VISIBLE else android.view.View.GONE
        btnHit.visibility = if (playPhase) android.view.View.VISIBLE else android.view.View.GONE
        btnStand.visibility = if (playPhase) android.view.View.VISIBLE else android.view.View.GONE
        btnNext.visibility = if (donePhase) android.view.View.VISIBLE else android.view.View.GONE
        view.invalidate()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("筹码会回到 ${Blackjack.START_CHIPS}。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ -> newGame() }
            .show()
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun btn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(10), dp(6), dp(10))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight() =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
