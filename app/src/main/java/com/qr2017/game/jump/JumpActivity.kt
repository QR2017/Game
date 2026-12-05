package com.qr2017.game.jump

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
 * 跳一跳界面。
 *
 * 与打砖块一致：固定 16ms 定时器 + 逻辑层固定 dt。
 * 跳一跳不需要读档（一局最多几十秒），退出即结束 —— 但**最高分要留**。
 */
class JumpActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "jump"
        const val TICK_MS = 16L
        const val DT = 0.016f
    }

    private lateinit var game: Jump
    private lateinit var view: JumpView
    private lateinit var tvBest: TextView

    private val ticker = Handler(Looper.getMainLooper())
    private var running = false
    private var roundAt = System.currentTimeMillis()

    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val wasJumping = game.jumping
            game.step(DT)
            if (wasJumping && !game.jumping && !game.missed) {
                fx.buzz(6)
                fx.beep(Fx.Kind.EAT)
            }
            if (game.dead) {
                onOver()
                return
            }
            view.invalidate()
            ticker.postDelayed(this, TICK_MS)
        }
    }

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
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        head.addView(tvBest, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(textBtn("重来") { confirmReset() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        view = JumpView(this)
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        setContentView(root)

        newGame()
    }

    override fun onPause() {
        super.onPause()
        running = false
        ticker.removeCallbacks(tick)
    }

    override fun onResume() {
        super.onResume()
        if (startGateOpen && this::game.isInitialized && !game.dead) resumeTick()
    }

    override fun onDestroy() {
        super.onDestroy()
        running = false
        ticker.removeCallbacks(tick)
        if (::fx.isInitialized) fx.release()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.JUMP_BOARDS[0])

    private fun newGame() {
        // 每局换种子：不然每次重开都是同一条路，第二次就背下来了
        game = Jump(Random.nextInt(1, 1 shl 20))
        roundAt = System.currentTimeMillis()
        view.game = game
        refreshBest()
        view.invalidate()
        if (startGateOpen) resumeTick()
    }

    /** 闸门开合。跳一跳同样是实时下落，闸门关着不能跑。 */
    override fun onStartGateChanged(started: Boolean) {
        if (!this::game.isInitialized) return
        if (started) {
            if (!game.dead) resumeTick()
        } else {
            running = false
            ticker.removeCallbacks(tick)
        }
    }

    private fun resumeTick() {
        running = true
        ticker.removeCallbacks(tick)
        ticker.postDelayed(tick, TICK_MS)
    }

    private fun refreshBest() {
        val b = prefs.best(boardKey(), false)
        tvBest.text = "最高 ${if (b <= 0) "—" else "$b"}"
    }

    private fun onOver() {
        running = false
        ticker.removeCallbacks(tick)
        fx.beep(Fx.Kind.OVER)
        view.invalidate()
        val rank = prefs.addRecord(boardKey(), game.score, roundAt, lowerIsBetter = false)
        refreshBest()
        AlertDialog.Builder(this)
            .setTitle("掉下去了")
            .setMessage(
                "${game.score} 分 · 完美 ${game.perfect} 次" +
                    when {
                        rank == 1 -> "\n（新纪录！）"
                        rank > 0 -> "\n（第 $rank 名）"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来") { _, _ -> newGame() }
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前 ${game.score} 分会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ -> newGame() }
            .show()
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
