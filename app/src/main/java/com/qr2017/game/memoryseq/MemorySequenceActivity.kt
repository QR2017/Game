package com.qr2017.game.memoryseq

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
 * 记忆序列。两档（4 块 / 6 块），各一榜，成绩记撑到的序列长度（越多越好）。
 *
 * 播放阶段用 25ms 一帧推进（闪的切换粒度够用），
 * 等玩家点的时候不再轮询 —— 省电，也让「点了没反应」不会发生。
 */
class MemorySequenceActivity : ThemedActivity() {

    companion object {
        private const val GAME_ID = "memoryseq"
        private const val FRAME_MS = 25
    }

    private class Level(val name: String, val pads: Int)

    private val levels = listOf(
        Level("4 块", 4),
        Level("6 块", 6)
    )

    private var levelIndex = 0
    private lateinit var game: MemorySequence
    private lateinit var view: MemorySequenceView
    private lateinit var tvLen: TextView
    private lateinit var tvState: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("memoryseq", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private val handler = Handler(Looper.getMainLooper())
    private var playing = false

    private val ticker = object : Runnable {
        override fun run() {
            if (!playing) return
            val flash = game.tick(FRAME_MS)
            if (flash && game.litPad >= 0) {
                // 不同踏板给不同音高：靠听也能记住
                fx.beep(Fx.Kind.EAT)
            }
            view.invalidate()
            refreshLabels()
            if (game.state == MemorySequence.SHOW) {
                handler.postDelayed(this, FRAME_MS.toLong())
            } else {
                playing = false
                view.invalidate()
                refreshLabels()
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
        tvLen = stat("长度 1")
        head.addView(tvLen, weight(true))
        head.addView(textBtn("重来") { startGame() })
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

        tvState = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(tvState)

        view = MemorySequenceView(this)
        view.onPad = { i -> onPad(i) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "看它闪的顺序，照着点回去 · 每过一轮多一位"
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
        startGame()
    }

    override fun onDestroy() {
        playing = false
        handler.removeCallbacks(ticker)
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    override fun onPause() {
        super.onPause()
        // 播放中退到后台就停 —— 回来继续播放会漏掉前半段，那还不如重开
        playing = false
        handler.removeCallbacks(ticker)
    }

    private fun startGame() {
        playing = false
        handler.removeCallbacks(ticker)
        game = MemorySequence(
            levels[levelIndex].pads,
            (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        )
        view.game = game
        view.invalidate()
        refreshLabels()
        beginShow()
    }

    /** 开始一轮播放（给刚加的这位留出「准备」的时间感）。 */
    private fun beginShow() {
        playing = true
        handler.postDelayed(ticker, 320L)
    }

    /** 闸门开合。记忆序列一进页面就开始播放，必须先挡住，否则玩家看不清开头。 */
    override fun onStartGateChanged(started: Boolean) {
        if (!this::game.isInitialized) return
        if (started) {
            if (!playing) beginShow()
        } else {
            playing = false
            handler.removeCallbacks(ticker)
        }
    }

    private fun refreshLabels() {
        if (!this::game.isInitialized) return
        tvLen.text = "长度 ${game.sequence.size}"
        tvState.text = when (game.state) {
            MemorySequence.SHOW -> "看…"
            MemorySequence.WAIT -> "轮到你了（${game.inputPos}/${game.sequence.size}）"
            else -> "结束了"
        }
        val best = prefs.best(boardKey(), lowerIsBetter = false)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 位"}"
    }

    private fun onPad(i: Int) {
        if (game.state != MemorySequence.WAIT) return
        val r = game.tap(i)
        view.invalidate()
        refreshLabels()
        when (r) {
            1 -> {
                fx.beep(Fx.Kind.SCORE)
                // 这轮过了：刷新一帧再开始下一轮播放
                handler.postDelayed({ if (!isFinishing) beginShow() }, 260L)
            }
            -1 -> {
                fx.beep(Fx.Kind.OVER)
                onGameOver()
            }
            else -> fx.buzz(5)
        }
    }

    private fun onGameOver() {
        playing = false
        handler.removeCallbacks(ticker)
        val best = game.best
        // 一位都没过就别往榜上塞 0，那只是噪音
        val rank = if (best > 0)
            prefs.addRecord(boardKey(), best, System.currentTimeMillis(), lowerIsBetter = false)
        else 0
        AlertDialog.Builder(this)
            .setTitle("记错了")
            .setMessage(
                "撑到 $best 位" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> startGame() }
            .show()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        refreshChips()
        startGame()
    }

    private fun boardKey(): String = Games.key(GAME_ID, Games.MEMORYSEQ_BOARDS[levelIndex])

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
