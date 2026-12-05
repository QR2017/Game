package com.qr2017.game.link

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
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
import com.qr2017.game.core.Prefs
import kotlin.random.Random

/**
 * 连连看。
 *
 * 四档难度，成绩用**用时**（秒，越小越好）—— 连连看比的是眼力和手速，
 * 用步数没有意义（每对固定两步）。
 */
class LinkActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "link"

        /** 难度：行 × 列 × 花色数。格子数必须是偶数。 */
        val ROWS = intArrayOf(6, 8, 8, 10)
        val COLS = intArrayOf(6, 10, 12, 12)
        val KINDS = intArrayOf(8, 12, 16, 16)
        val NAMES = arrayOf("简单 6×6", "中等 8×10", "较难 8×12", "困难 10×12")
    }

    private var levelIndex = 0
    private lateinit var game: LinkGame
    private lateinit var view: LinkView
    private lateinit var tvTime: TextView
    private lateinit var tvLeft: TextView
    private lateinit var chipRow: LinearLayout

    private val sp by lazy { getSharedPreferences("link", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val rng = Random(System.nanoTime())

    private var startAt = 0L
    private var finished = false
    private var timer: android.os.Handler? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, NAMES.size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
        }

        // ---------- 顶栏 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), 0)
        }
        tvTime = stat("用时 0s")
        tvLeft = stat("")
        header.addView(tvTime, weight())
        header.addView(restartBtn(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(10), 0, dp(10), 0) })
        header.addView(tvLeft, weight())
        root.addView(header)

        // ---------- 难度 ----------
        chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(9), dp(8), dp(9), dp(8))
        }
        root.addView(chipRow)

        // ---------- 棋盘 ----------
        view = LinkView(this)
        view.onPick = { onPick(it) }
        val holder = FrameLayout(this)
        holder.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )
        root.addView(
            holder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点两张相同的牌 · 连线最多拐两个弯"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(12))
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        setContentView(root)

        buildChips()
        newGame()
    }

    override fun onDestroy() {
        super.onDestroy()
        timer?.removeCallbacksAndMessages(null)
        fx.release()
    }

    // ---------- 游戏 ----------

    private fun newGame() {
        finished = false
        timer?.removeCallbacksAndMessages(null)
        game = LinkGame(ROWS[levelIndex], COLS[levelIndex], KINDS[levelIndex], rng)
        view.game = game
        view.linkPath = emptyList()
        view.requestLayout()
        view.invalidate()
        startAt = System.currentTimeMillis()
        tvTime.text = "用时 0s"
        tvLeft.text = "剩 ${game.remaining()} 张"
        // 闸门关着就别计时：连连看的用时是成绩，偷跑等于白送时间
        if (startGateOpen) startTimer()
    }

    /** 闸门开合。 */
    override fun onStartGateChanged(started: Boolean) {
        if (!this::game.isInitialized) return
        timer?.removeCallbacksAndMessages(null)
        if (started) {
            // 从头计时，别把"准备开局"那段算进成绩
            startAt = System.currentTimeMillis()
            startTimer()
        }
    }

    private fun startTimer() {
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        timer = h
        val tick = object : Runnable {
            override fun run() {
                if (finished) return
                val sec = (System.currentTimeMillis() - startAt) / 1000
                tvTime.text = "用时 ${sec}s"
                h.postDelayed(this, 500)
            }
        }
        h.postDelayed(tick, 500)
    }

    private fun onPick(i: Int) {
        if (finished) return
        when (game.pick(i)) {
            LinkGame.Result.SELECTED -> {
                fx.buzz(8)
                view.invalidate()
            }
            LinkGame.Result.DESELECTED -> view.invalidate()

            LinkGame.Result.MATCHED -> {
                fx.beep(Fx.Kind.EAT)
                // 把连线画出来给人看，260ms 后连同牌一起消失
                view.linkPath = pathOf(game.lastMatched)
                view.invalidate()
                tvLeft.text = "剩 ${game.remaining()} 张"
                view.postDelayed({
                    view.linkPath = emptyList()
                    view.invalidate()
                }, 260)
                if (game.isClearedAll()) onWin()
                // 消完之后可能就无路可走了，重排 —— 这不是玩家的问题
                // （留 300ms 让连线先画完，别一消就重排看着很乱）
                else if (!game.hasMove()) view.postDelayed({ reshuffle() }, 300)
            }

            LinkGame.Result.MISMATCH -> {
                fx.buzz(16)
                view.invalidate()
                view.postDelayed({
                    game.clearPicks()
                    view.invalidate()
                }, 420)
            }
            LinkGame.Result.IGNORED -> Unit
        }
    }

    /**
     * 把一对格子转成连线要画的坐标点。
     *
     * **只连两个端点**，不还原真实拐点。还原要拿到判定过程里的拐点集合，
     * 等于把 canLink 的三种情形在这里再写一遍 —— 两处逻辑迟早不一致，
     * 而这里只是视觉提示，画歪了也不影响玩法，不值得复制一份规则。
     */
    private fun pathOf(p: Pair<Int, Int>?): List<Pair<Int, Int>> {
        if (p == null) return emptyList()
        val (a, b) = p
        return listOf((a / game.cols) to (a % game.cols), (b / game.cols) to (b % game.cols))
    }

    private fun reshuffle() {
        if (finished) return
        game.shuffle(rng)
        game.ensurePlayable(rng)
        view.invalidate()
        toast("牌都堵死了，已重新排列")
    }

    private fun onWin() {
        finished = true
        timer?.removeCallbacksAndMessages(null)
        fx.beep(Fx.Kind.SCORE)
        val sec = ((System.currentTimeMillis() - startAt) / 1000).coerceAtLeast(1).toInt()
        tvTime.text = "用时 ${sec}s"

        val key = "$GAME_ID/$levelIndex"
        // 用时越短越好 → lowerIsBetter
        val rank = prefs.addRecord(key, sec, startAt, lowerIsBetter = true)
        val msg = buildString {
            append("用了 ${sec} 秒")
            if (rank == 1) append("\n新纪录！") else if (rank > 0) append("\n第 $rank 名")
        }
        AlertDialog.Builder(this)
            .setTitle("清盘")
            .setMessage(msg)
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    // ---------- 控件 ----------

    private fun buildChips() {
        chipRow.removeAllViews()
        for ((i, name) in NAMES.withIndex()) {
            val on = i == levelIndex
            chipRow.addView(TextView(this).apply {
                text = name
                textSize = 12f
                typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (on) Palette.p("#16151A") else Palette.p("#9A98A6"))
                setBackgroundColor(
                    if (on) Palette.p("#EDC22E") else Palette.p("#241F2B")
                )
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(5), dp(8), dp(5))
                isClickable = true
                setOnClickListener {
                    if (finished) return@setOnClickListener
                    levelIndex = i
                    sp.edit().putInt("level", levelIndex).apply()
                    buildChips()
                    newGame()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            })
        }
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun restartBtn(): TextView = TextView(this).apply {
        text = "重来"
        setTextColor(Palette.p("#EDC22E"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(10), dp(4), dp(10), dp(4))
        isClickable = true
        setOnClickListener { newGame() }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()
}
