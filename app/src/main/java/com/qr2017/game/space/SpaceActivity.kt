package com.qr2017.game.space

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

/**
 * 太空侵略者界面。
 *
 * 与打砖块一致：固定 16ms 定时器 + 逻辑层固定 dt。
 * 存的是「这一关剩下的敌机 + 位置」，退出再进能接着打；
 * 但**敌机已经压到底线 / 命用完的那局不存**（见 onPause 的判据）。
 */
class SpaceActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "space"
        const val TICK_MS = 16L
        const val DT = 0.016f
    }

    private lateinit var game: Space
    private lateinit var view: SpaceView
    private lateinit var tvBest: TextView

    private val ticker = Handler(Looper.getMainLooper())
    private var running = false
    private var roundAt = System.currentTimeMillis()

    private val sp by lazy { getSharedPreferences("space", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val r = game.step(DT)
            if (r.killed > 0) {
                fx.buzz(5)
                fx.beep(Fx.Kind.EAT)
            }
            if (r.lost) {
                onOver()
                return
            }
            if (game.won) {
                onLevelClear()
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
            setBackgroundColor(Palette.p("#0E0D12"))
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

        view = SpaceView(this)
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "按住左半屏往左、右半屏往右，按住就是连发"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(8))
        })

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
        running = false
        ticker.removeCallbacks(tick)
        // 只有「还在打」的局才存：输了/过关了存下来会让下次一进来就弹框
        if (!this::game.isInitialized || game.gameOver || game.won) return
        if (game.score > 0) {
            sp.edit().putString("board", game.serialize()).apply()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!this::game.isInitialized) return
        if (startGateOpen && !game.gameOver && !game.won) resumeTick()
    }

    override fun onDestroy() {
        super.onDestroy()
        running = false
        ticker.removeCallbacks(tick)
        if (::fx.isInitialized) fx.release()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.SPACE_BOARDS[0])

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val g = Space()
            if (g.deserialize(saved) && !g.gameOver && !g.won && g.aliveCount() > 0) {
                game = g
                attach()
                return
            }
        }
        newGame()
    }

    private fun newGame() {
        game = Space()
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        refreshBest()
        view.invalidate()
        // 闸门关着就别起跑
        if (startGateOpen) resumeTick()
    }

    /**
     * 闸门开合。太空射击是**真·实时**的：一进来 `resumeTick()` 就跑，
     * 只靠遮罩挡不住 —— 玩家还没按开始，敌机已经在下降了。
     */
    override fun onStartGateChanged(started: Boolean) {
        if (!this::game.isInitialized) return
        if (started) {
            if (!game.gameOver && !game.won) resumeTick()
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
        tvBest.text = "第 ${game.level} 关 · 最高 ${if (b <= 0) "—" else "$b"}"
    }

    private fun onOver() {
        running = false
        ticker.removeCallbacks(tick)
        sp.edit().remove("board").apply()
        fx.beep(Fx.Kind.OVER)
        view.invalidate()
        val rank = prefs.addRecord(boardKey(), game.score, roundAt, lowerIsBetter = false)
        refreshBest()
        AlertDialog.Builder(this)
            .setTitle("被击落了")
            .setMessage(
                "第 ${game.level} 关 · ${game.score} 分" +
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

    private fun onLevelClear() {
        running = false
        ticker.removeCallbacks(tick)
        fx.beep(Fx.Kind.SCORE)
        AlertDialog.Builder(this)
            .setTitle("清空了！")
            .setMessage("第 ${game.level} 关通过，当前 ${game.score} 分")
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("下一关") { _, _ ->
                game.nextLevel()
                refreshBest()
                view.invalidate()
                resumeTick()
            }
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
