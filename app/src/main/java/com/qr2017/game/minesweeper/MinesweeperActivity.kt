package com.qr2017.game.minesweeper

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

import android.content.Context
import android.content.res.Configuration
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
class MinesweeperActivity : ThemedActivity() {

    private companion object {
        const val KEY_MINES = "minesweeper"
        const val GAME_ID = "minesweeper"
    }

    /** 一档难度。 */
    private class Level(val name: String, val rows: Int, val cols: Int, val mines: Int)

    private val levels = listOf(
        Level("初级", 9, 9, 10),
        Level("中级", 16, 16, 40),
        // 高级用**竖版** 20 行 × 16 列，不是横版 16×20。
        // 格子数是方的（320），雷数不变，但竖屏下宽度才是短板：
        // 横版被 20 列平分，格子只能到 ~16dp；竖版只要分 16 列，能到 ~21dp。
        // 同一块屏幕，换个方向摆就能大一圈。
        Level("高级", 20, 16, 99)
    )

    private var levelIndex = 0
    private lateinit var game: Minesweeper
    private lateinit var view: MinesweeperView
    private lateinit var tvMines: TextView
    private lateinit var tvTime: TextView

    /**
     * 当前盘面**属于哪一档**（不是"当前选中的是哪一档"）。
     *
     * 存盘时必须用它，不能用 levelIndex：setLevel() 先把 levelIndex 改成新的，
     * 再 recreate() 才触发 onPause —— 那时拿 levelIndex 去存，
     * 就把旧难度的盘面存成了新难度的 key。老代码注释里就提过这个坑，
     * 只是当时不存档才没炸。
     */
    private var boardLevel = 0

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
            setBackgroundColor(Palette.p("#16151A"))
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
                b.setTextColor(Palette.p("#EDC22E"))
                b.setBackgroundColor(Palette.p("#332C2A33"))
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
            setTextColor(Palette.p("#6E6C7A"))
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

        // 有没打完的局就接着打，没有就开新的。
        //
        // 0.1.18 曾一律开新局，0.1.19 用户要求「没失败就保留进度」。
        // 差别在**失败局不存档** —— 踩了雷的盘面再打开只会让人莫名其妙。
        restoreOrNew()
        // 必须在 restoreOrNew 之后：否则会把刚读出来的存档又转一次。
        // 也不能只在 onConfigurationChanged 里转：**横屏直接打开这个页面时**
        // 根本不会走 onConfigurationChanged（没发生转屏），
        // 用户看到的就是 20 行 × 16 列在横屏下被高度卡死。
        syncBoardOrientation()
    }

    /**
     * 按当前方向把棋盘摆成「长边对应长边」。
     *
     * 格子必须方形，所以格子大小由「行/列里更长的那个」卡住：
     * - 竖长盘（20×16）适合竖屏（宽度是短板，列少每列才宽）
     * - 横长盘（16×20）适合横屏（高度是短板，行少每行才高）
     *
     * 扫雷旋转 90 度仍是同一道题，转置是等价变换，进度一点不丢。
     * 正方形盘（9×9 / 16×16）转置等于没转，不碰。
     */
    private fun syncBoardOrientation() {
        if (!this::game.isInitialized) return
        val landscape =
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val needTranspose = if (landscape) game.rows > game.cols else game.cols > game.rows
        if (!needTranspose) return
        game = game.transposed()
        view.newGame(game)
        view.invalidate()
        tvMines.text = fmt(game.minesLeft)
    }

    /**
     * 读档。存档是 `秒数|盘面`，盘面自己 serialize() 里已经带了游戏状态。
     * 只恢复 **PLAYING** 的（赢了输了都没意义），也顺手把计时接着算。
     */
    private fun restoreOrNew() {
        boardLevel = levelIndex
        val saved = sp.getString("board_$boardLevel", null)
        if (saved != null) {
            val bar = saved.indexOf('|')
            if (bar > 0) {
                val sec = saved.substring(0, bar).toIntOrNull()
                val body = saved.substring(bar + 1)
                val lv = levels[boardLevel]
                // 盘面可能被转置过（横屏存档是 16×20，而档位定义是 20×16）。
                // 两种行列都试一次，否则读档失败会默默丢掉整个进度。
                for ((rr, cc) in listOf(lv.rows to lv.cols, lv.cols to lv.rows)) {
                    val g = Minesweeper(rr, cc, lv.mines)
                    if (sec != null && g.deserialize(body) && g.gameState == GameState.PLAYING) {
                        game = g
                        view.newGame(g)
                        tvMines.text = fmt(g.minesLeft)
                        seconds = sec
                        tvTime.text = fmt(seconds)
                        // 已经动过手、正在打的局，回来就该继续计时
                        if (g.minesPlaced) startTimerIfNeeded()
                        return
                    }
                }
            }
        }
        newGame()
    }

    // ---------- 计时 ----------

    private fun startTimerIfNeeded() {
        // 闸门关着不计时：扫雷的用时是成绩
        if (!startGateOpen) return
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
        boardLevel = levelIndex
        game = Minesweeper(lv.rows, lv.cols, lv.mines)
        // 档位定义永远是竖长（20×16），横屏下必须转成 16×20，
        // 否则「重开」会把刚转好的棋盘又摆回被高度卡死的方向。
        // syncBoardOrientation 只在形状不对时动，重复调不会转回去。
        syncBoardOrientation()
        view.newGame(game)
        tvMines.text = fmt(game.minesLeft)
        // 新局把这一档的旧存档清掉，否则"重开"后退出又恢复出刚才那盘
        sp.edit().remove("board_$boardLevel").apply()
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
        // **只在还没结末时存盘**。赢了/输了都不存 ——
        // 赢了下次该重开，输了的盘面再打开只会莫名其妙。
        //
        // 键用 boardLevel（盘面归属的档）而不是 levelIndex：
        // 换难度时 setLevel() 先改 levelIndex 再 recreate()，
        // 用 levelIndex 会把 A 档的盘存成 B 档。
        if (game.minesPlaced && game.gameState == GameState.PLAYING) {
            val body = game.serialize()
            if (body.isNotEmpty()) {
                sp.edit().putString("board_$boardLevel", "$seconds|$body").apply()
            }
        } else {
            sp.edit().remove("board_$boardLevel").apply()
        }
        // 顺手清掉那两个从宽度估算出来的历史遗留键（0.1.18 之前的写法）
    }

    /**
     * 转屏时就地转置棋盘。
     *
     * 真正的判断在 [syncBoardOrientation] —— 这里和 onCreate 都调它，
     * 因为**横屏直接打开页面时不会走这个方法**（没发生转屏）。
     * 只在 onConfigurationChanged 里转，等于只修了「先竖后横」的一半情形。
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncBoardOrientation()
    }

    // ---------- 控件 ----------

    private fun restartBtn(): TextView = TextView(this).apply {
        text = "🙂"
        textSize = 22f
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(6), dp(18), dp(6))
        setBackgroundColor(Palette.p("#2C2A33"))
        isClickable = true
        setOnClickListener { newGame() }
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 18f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.p("#2C2A33"))
        setPadding(dp(10), dp(6), dp(10), dp(6))
    }

    private fun chip(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Palette.p("#9A98A6"))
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