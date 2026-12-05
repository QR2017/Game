package com.qr2017.game.whackamole

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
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
import com.qr2017.game.Games
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.ThemedActivity

/**
 * 打地鼠。三档（3×3 60 秒 / 4×4 50 秒 / 5×5 45 秒），各一榜，成绩记打中数（越多越好）。
 *
 * ## 时间怎么推进
 *
 * 界面用 Handler 每 **50ms** 调一次 `game.tick(50)`，逻辑层内部再切成 20ms 的小步，
 * 所以地鼠的冒出/缩回节奏和帧率无关 —— 真机上掉帧不会让地鼠多停一会儿。
 *
 * 用 50ms 而不是 16ms：打地鼠根本不是需要 60fps 的游戏，
 * 20 次/秒的刷新足够顺，还能省电。动画类的（打砖块）才需要 16ms。
 */
class WhackAMoleActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "whackamole"
        const val FRAME_MS = 50
    }

    private class Level(val name: String, val rows: Int, val cols: Int, val secs: Int)

    private val levels = listOf(
        Level("3×3", 3, 3, 60),
        Level("4×4", 4, 4, 50),
        Level("5×5", 5, 5, 45)
    )

    private var levelIndex = 0
    private lateinit var game: WhackAMole
    private lateinit var view: WhackAMoleView
    private lateinit var tvScore: TextView
    private lateinit var tvTime: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("whackamole", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            val spawned = game.tick(FRAME_MS)
            if (spawned.isNotEmpty()) fx.buzz(3)
            view.invalidate()
            refreshLabels()
            if (game.over) {
                running = false
                onRoundOver()
            } else {
                handler.postDelayed(this, FRAME_MS.toLong())
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, levels.size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvScore = stat("0 只")
        tvTime = stat("60s")
        head.addView(tvScore, weight(true))
        head.addView(tvTime, weight(true))
        head.addView(textBtn("重开") { startRound() })
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(6))
        }
        for ((i, lv) in levels.withIndex()) {
            val c = chip(lv.name) { setLevel(i) }
            chips.add(c)
            row.addView(c, weight(i < levels.size - 1))
        }
        root.addView(row)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        root.addView(tvBest)

        view = WhackAMoleView(this)
        view.onHit = { i -> onHit(i) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "看到地鼠就点 · 点空地算漏"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(14), dp(12) + bars.top, dp(14), dp(14) + bars.bottom)
            insets
        }
        setContentView(root)

        refreshChips()
        startRound()
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(ticker)
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    override fun onPause() {
        super.onPause()
        // 打地鼠不做半局续玩：几十秒一局，退出就弃，比留个「暂停中」干净
        running = false
        handler.removeCallbacks(ticker)
    }

    private fun startRound() {
        running = false
        handler.removeCallbacks(ticker)
        val lv = levels[levelIndex]
        game = WhackAMole(
            lv.rows, lv.cols,
            seed = (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
            durationMs = lv.secs * 1000
        )
        view.game = game
        view.invalidate()
        refreshLabels()
        // 闸门关着就别起跑 —— 打地鼠是有倒计时的，偷跑等于偷玩家时间
        if (!startGateOpen) return
        running = true
        handler.postDelayed(ticker, FRAME_MS.toLong())
    }

    /** 闸门开合。打地鼠倒计时从 startRound 那刻开始算，所以必须晚到开始之后。 */
    override fun onStartGateChanged(started: Boolean) {
        if (!this::game.isInitialized) return
        if (started) {
            if (!running) {
                // 玩家调档位时可能已经换过盘，直接按当前盘重开一局最稳
                startRound()
            }
        } else {
            running = false
            handler.removeCallbacks(ticker)
        }
    }

    private fun refreshLabels() {
        if (!this::game.isInitialized) return
        tvScore.text = "${game.score} 只"
        tvTime.text = "${game.remainSec()}s"
        val best = prefs.best(boardKey(), lowerIsBetter = false)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 只"}"
    }

    private fun onHit(i: Int) {
        if (!running) return
        val hit = game.hit(i)
        view.invalidate()
        refreshLabels()
        if (hit) fx.buzz(12) else fx.buzz(25)
    }

    private fun onRoundOver() {
        view.invalidate()
        refreshLabels()
        fx.beep(Fx.Kind.SCORE)
        val rank = prefs.addRecord(boardKey(), game.score, System.currentTimeMillis(), lowerIsBetter = false)
        AlertDialog.Builder(this)
            .setTitle("时间到")
            .setMessage(
                "打中 ${game.score} 只，漏点 ${game.misses} 次" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> startRound() }
            .show()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        refreshChips()
        startRound()
    }

    private fun boardKey(): String = Games.key(GAME_ID, Games.WHACK_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT
            )
        }
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(8))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 14f
        setPadding(dp(8), dp(6), dp(8), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight(gapRight: Boolean = false, gapPx: Int = dp(8)) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (gapRight) rightMargin = gapPx
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
