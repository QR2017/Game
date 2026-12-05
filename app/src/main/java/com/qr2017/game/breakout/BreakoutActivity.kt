package com.qr2017.game.breakout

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
 * 打砖块界面。
 *
 * ## 为什么用固定 16ms 定时器而不是按帧插值
 *
 * 逻辑层 `step(dt)` 是固定步长的纯函数，测试可以逐帧断言。界面每 16ms
 * 调一次 `step(0.016f)`，不管实际帧率 —— 掉帧时球会走得慢一点，
 * 但**不会跳过砖块**（逻辑层内部还分了 4 个子步）。
 *
 * 用真实 elapsed 当 dt 反而危险：一次卡 300ms 就等于一个大跳步，
 * 球直接穿墙而过。宁可慢，不可穿。
 */
class BreakoutActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "breakout"
        const val TICK_MS = 16L
        const val DT = 0.016f
    }

    private lateinit var game: Breakout
    private lateinit var view: BreakoutView
    private lateinit var tvScore: TextView
    private lateinit var tvLives: TextView
    private lateinit var tvLevel: TextView
    private lateinit var tvBest: TextView

    private val ticker = Handler(Looper.getMainLooper())
    private var running = false
    private var roundAt = System.currentTimeMillis()

    private val sp by lazy { getSharedPreferences("breakout", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val r = game.step(DT)
            if (r.brick) {
                fx.buzz(6)
                fx.beep(Fx.Kind.EAT)
            }
            if (r.paddle) fx.buzz(4)
            if (r.lost) {
                fx.beep(Fx.Kind.OVER)
                game.nextBall()
                if (game.gameOver) {
                    onOver()
                    return
                } else {
                    toast("还有 ${game.lives} 条命")
                }
            }
            if (game.won) {
                onLevelClear()
                return
            }
            refreshLabels()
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
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvScore = stat("0")
        tvLives = stat("♥ 3")
        tvLevel = stat("第 1 关")
        head.addView(tvScore, weight())
        head.addView(tvLives, weight())
        head.addView(tvLevel, weight())
        head.addView(textBtn("重来") { confirmReset() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(2))
        }
        root.addView(tvBest)

        view = BreakoutView(this)
        view.onPaddle = { x -> game.movePaddle(x) }
        view.onTap = { if (game.waiting) launchBall() }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "左右拖动挡板 · 点屏幕发球 · 打光所有砖进下一关"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(8) + bars.top, dp(12), dp(8) + bars.bottom)
            insets
        }
        setContentView(root)

        restoreOrNew()
    }

    override fun onPause() {
        super.onPause()
        running = false
        ticker.removeCallbacks(tick)
        if (!this::game.isInitialized || game.gameOver) return
        if (game.score > 0 && !game.won) {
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
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.BREAKOUT_BOARDS[0])

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val g = Breakout()
            // deserialize 末已 resetBall()：球贴回挡板、waiting=true，不扣命也不自跑，
            // 这正是从存档回来的正确状态，不要再调 nextBall()（那会白发一条命）
            if (g.deserialize(saved) && !g.gameOver) {
                game = g
                attach()
                return
            }
        }
        newGame()
    }

    private fun newGame() {
        game = Breakout()
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        refreshLabels()
        view.invalidate()
        // 闸门关着就别起跑：让"按下开始之前不动"这件事由一处决定
        if (startGateOpen) resumeTick()
    }

    /**
     * 闸门开合。打砖块是**真·实时**的：一进来 `resumeTick()` 就跑，
     * 只靠遮罩挡不住 —— 玩家还没按开始，球已经在飞、敌机已经在下降。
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

    private fun launchBall() {
        game.launch()
        fx.buzz(5)
        view.invalidate()
    }

    private fun refreshLabels() {
        tvScore.text = "${game.score}"
        tvLives.text = "♥ ${game.lives}"
        tvLevel.text = "第 ${game.level} 关"
        tvBest.text = "最高 ${prefs.best(boardKey(), false).let { if (it <= 0) "—" else "$it" }}"
    }

    private fun onOver() {
        running = false
        ticker.removeCallbacks(tick)
        sp.edit().remove("board").apply()
        refreshLabels()
        val rank = prefs.addRecord(boardKey(), game.score, roundAt, lowerIsBetter = false)
        AlertDialog.Builder(this)
            .setTitle("游戏结束")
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
            .setTitle("过关！")
            .setMessage("第 ${game.level} 关通过，当前 ${game.score} 分")
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("下一关") { _, _ ->
                game.nextLevel()
                refreshLabels()
                resumeTick()
            }
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前得分 ${game.score} 会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ -> newGame() }
            .show()
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 14f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 13f
        setPadding(dp(6), dp(6), dp(6), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight() =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
