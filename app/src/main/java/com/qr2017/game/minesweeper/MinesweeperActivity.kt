package com.qr2017.game.minesweeper

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.Games
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 扫雷界面。
 *
 * 三种难度对应三套经典参数（初级/中级/高级），沿用 Windows 扫雷的比例，
 * 玩过的人一看就知道。
 */
class MinesweeperActivity : AppCompatActivity() {

    private companion object {
        const val KEY_MINES = "minesweeper"
        const val GAME_ID = "minesweeper"
    }

    /** 一档难度。 */
    private class Level(val name: String, val rows: Int, val cols: Int, val mines: Int)

    private val levels = listOf(
        Level("初级", 9, 9, 10),
        Level("中级", 16, 16, 40),
        Level("高级", 16, 20, 99)
    )

    private var levelIndex = 0
    private lateinit var game: Minesweeper
    private lateinit var view: MinesweeperView
    private lateinit var tvMines: TextView
    private lateinit var tvTime: TextView

    /** 秒表。首点后才开始走 —— 一进页面就计时对玩家不公平。 */
    private var seconds = 0
    private var running = false
    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            seconds++
            tvTime.text = fmt(seconds)
            ticker.postDelayed(this, 1000)
        }
    }

    private val sp by lazy { getSharedPreferences(KEY_MINES, Context.MODE_PRIVATE) }

    /** 成绩统一存这里，「排行榜」页才读得到。 */
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        levelIndex = sp.getInt("level", 0).coerceIn(0, levels.size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#16151A"))
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        // ---------- 顶栏：雷数 / 表情（重开）/ 计时 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvMines = stat(fmt(levels[levelIndex].mines))
        tvTime = stat("000")
        header.addView(tvMines, weight())
        header.addView(restartBtn())
        header.addView(tvTime, weight())
        root.addView(header)

        // ---------- 难度 ----------
        val levelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        for ((i, lv) in levels.withIndex()) {
            val b = chip(lv.name) { setLevel(i) }
            if (i == levelIndex) {
                b.setTextColor(Color.parseColor("#EDC22E"))
                b.setBackgroundColor(Color.parseColor("#332C2A33"))
            }
            levelRow.addView(b, weight())
            if (i < levels.size - 1) levelRow.addView(hgap(dp(8)))
        }
        root.addView(levelRow)

        // ---------- 棋盘 ----------
        view = MinesweeperView(this)
        val holder = FrameLayout(this).apply { foregroundGravity = Gravity.CENTER }
        // 必须是 MATCH_PARENT 高度，不能用 WRAP_CONTENT。
        // 用 WRAP_CONTENT 时 FrameLayout 先量子 View、再拿子 View 的尺寸撑自己，
        // 传下去的是 AT_MOST —— 棋盘在测量时**根本不知道剩余高度是多少**，
        // 只能按宽度算格子，于是上下那片白永远用不上。
        // 改成撑满容器，高度才会被真实下发，棋盘才能按高宽两边取小的铺满。
        holder.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )
        // weight=1 + 居中：跟 2048 一样，避免内容全堆在屏幕上方
        root.addView(
            holder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // ---------- 提示 ----------
        root.addView(TextView(this).apply {
            text = "点一下翻开 · 按住不放插旗"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(14), dp(12) + bars.top, dp(14), dp(14) + bars.bottom)
            insets
        }

        setContentView(root)

        fx = Fx(this)
        view.fx = fx
        view.onStateChanged = { onBoardChanged() }

        // 优先读回上次没打完的盘面，没有才开新局。
        // 注意：只在**同难度**下成立（read 的是 board_$levelIndex），
        // 所以换难度不会把旧难度的盘面塞进新棋盘。
        if (!tryRestore()) newGame()
    }

    /**
     * 读回上次的盘面。读不成返回 false，由调用方开新局。
     *
     * 计时不恢复：关了三天回来发现计时还在跑，还不如重算。
     */
    private fun tryRestore(): Boolean {
        val lv = levels[levelIndex]
        val raw = sp.getString("board_$levelIndex", null) ?: return false
        val g = Minesweeper(lv.rows, lv.cols, lv.mines)
        if (!g.deserialize(raw)) return false
        // 已经结束的局不要恢复——否则一进来就卡在“扫完了”或“踩到雷”的状态
        if (g.gameState != GameState.PLAYING) return false
        game = g
        view.newGame(g)
        tvMines.text = fmt(g.minesLeft)
        tvTime.text = fmt(0)
        seconds = 0
        return true
    }

    // ---------- 计时 ----------

    private fun startTimerIfNeeded() {
        if (running || game.gameState != GameState.PLAYING) return
        running = true
        ticker.postDelayed(tick, 1000)
    }

    private fun stopTimer() {
        running = false
        ticker.removeCallbacks(tick)
    }

    private fun fmt(s: Int): String = s.toString().padStart(3, '0')

    // ---------- 局面 ----------

    private fun newGame() {
        stopTimer()
        seconds = 0
        tvTime.text = fmt(0)
        val lv = levels[levelIndex]
        game = Minesweeper(lv.rows, lv.cols, lv.mines)
        view.newGame(game)
        tvMines.text = fmt(game.minesLeft)
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        // 换难度必须重开：不同难度的行列数不一样，硬塞旧盘面会错位
        recreate()
    }

    private fun onBoardChanged() {
        // 第一次有效操作才开始计时
        if (game.minesPlaced && game.gameState == GameState.PLAYING) startTimerIfNeeded()
        tvMines.text = fmt(game.minesLeft)

        when (game.gameState) {
            GameState.WON -> {
                stopTimer()
                view.invalidate()
                showResult(true)
            }
            GameState.LOST -> {
                stopTimer()
                view.invalidate()
                showResult(false)
            }
            GameState.PLAYING -> Unit
        }
    }

    private fun showResult(won: Boolean) {
        // 三档难度各记各的。混在一起排的话，初级 10 秒会把高级 40 秒挤下去 ——
        // 那两件事没法比，榜就没有意义了。
        val boardKey = Games.key(GAME_ID, Games.MINE_BOARDS[levelIndex])
        // 只有赢了才记成绩。输掉的一局用时再短也没意义 ——
        // 记进去会让榜上出现"3 秒"这种根本不可能的成绩。
        val best = if (won) prefs.best(boardKey, lowerIsBetter = true) else 0
        val isRecord = won && (best == 0 || seconds < best)
        if (won && seconds > 0) {
            prefs.addRecord(boardKey, seconds, System.currentTimeMillis(), lowerIsBetter = true)
        }

        // 赢了弹窗；输了只提示一句 —— 输的时候盘面本身就在展示"错在哪"，
        // 再弹个遮住全屏的对话框，反而看不到自己想看的那一格。
        if (!won) {
            fx.beep(Fx.Kind.OVER)
            toast("踩到雷了，用时 ${fmt(seconds)}")
            return
        }
        fx.beep(Fx.Kind.SCORE)
        AlertDialog.Builder(this)
            .setTitle("扫完了")
            .setMessage(
                "用时 ${fmt(seconds)} 秒" +
                    if (isRecord) "\n\n新纪录！（上次 ${if (best == 0) "无" else "${fmt(best)} 秒"}）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    override fun onPause() {
        super.onPause()
        stopTimer()
        // 退出即存。计时不存 —— 回来重算比"关了三天还在计时"合理。
        val s = game.serialize()
        if (s.isNotEmpty()) sp.edit().putString("board_$levelIndex", s).apply()
    }

    // ---------- 控件 ----------

    private fun restartBtn(): TextView = TextView(this).apply {
        text = "🙂"
        textSize = 22f
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(6), dp(18), dp(6))
        setBackgroundColor(Color.parseColor("#2C2A33"))
        isClickable = true
        setOnClickListener { newGame() }
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Color.parseColor("#F2F1F5"))
        textSize = 18f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setBackgroundColor(Color.parseColor("#2C2A33"))
        setPadding(dp(10), dp(6), dp(10), dp(6))
    }

    private fun chip(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#9A98A6"))
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(8))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun hgap(v: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(v, 1)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()
}