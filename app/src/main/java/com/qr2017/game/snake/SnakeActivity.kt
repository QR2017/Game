package com.qr2017.game.snake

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

/**
 * 贪吃蛇界面。
 *
 * 速度不按"每步固定毫秒"，而是随长度递进：
 * 一开始 5 格/秒，够慢能看清；吃到 30 节左右到顶点，再快就没法玩了。
 * 原则上限 8 格/秒 —— 手机触屏的转向延迟大约 100ms，
 * 再快的话玩家反应过来手指也来不及，那不是难，是不公平。
 */
class SnakeActivity : AppCompatActivity() {

    private companion object {
        const val KEY_SNAKE = "snake"
        const val START_DELAY = 200L
        const val MIN_DELAY = 125L
        const val DELAY_STEP = 6L
        /** 大约多少节之后速度到顶。 */
        const val FULL_SPEED_LENGTH = 30
    }

    private lateinit var snake: Snake
    private lateinit var view: SnakeView
    private lateinit var tvScore: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvState: TextView
    private lateinit var btnPause: TextView

    private val ticker = Handler(Looper.getMainLooper())
    private var paused = false
    private var running = false
    private var roundRecorded = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            snake.step()
            view.invalidate()
            tvScore.text = snake.score.toString()
            // 必须无条件检查：step() 因为撞死而返回 false 时，
            // 状态已经变了，漏掉这一步就会变成"蛇死了但弹窗永远不出现"。
            checkState()
            if (running) ticker.postDelayed(this, delayNow())
        }
    }

    private val sp by lazy { getSharedPreferences(KEY_SNAKE, Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#16151A"))
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        // ---------- 顶栏 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvScore = stat("0")
        tvBest = stat(bestLabel(best()))
        tvState = stat("准备")
        header.addView(tvScore, weight())
        header.addView(vgapView())
        header.addView(tvBest, weight())
        header.addView(vgapView())
        header.addView(tvState, weight())
        root.addView(header)

        // ---------- 棋盘 ----------
        view = SnakeView(this)
        val holder = FrameLayout(this)
        holder.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        // weight=1 + CENTER：跟 2048/扫雷一致，棋盘在可用区域垂直居中
        root.addView(
            holder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // ---------- 方向盘 + 暂停 ----------
        val pad = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        val left = dirBtn("◀") { press(Dir.LEFT) }
        val up = dirBtn("▲") { press(Dir.UP) }
        val down = dirBtn("▼") { press(Dir.DOWN) }
        val right = dirBtn("▶") { press(Dir.RIGHT) }
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        btnPause = dirBtn("开始") { togglePause() }
        mid.addView(up, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        mid.addView(down, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        pad.addView(left, weight())
        pad.addView(space(dp(8)))
        pad.addView(mid, weight())
        pad.addView(space(dp(8)))
        pad.addView(right, weight())
        // 暂停按钮单独一行，不跟方向键抢 —— 方向键要够大才好按
        root.addView(pad)
        val pauseRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        pauseRow.addView(btnPause.also { it.textSize = 15f }, weight())
        pauseRow.addView(space(dp(8)))
        pauseRow.addView(dirBtn("重开") { confirmRestart() }.also { it.textSize = 15f }, weight())
        root.addView(pauseRow)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(10) + bars.top, dp(12), dp(12) + bars.bottom)
            insets
        }

        setContentView(root)

        view.onSwipe = { d -> press(d) }

        restoreOrNew()
    }

    // ---------- 生命周期 ----------

    private fun restoreOrNew() {
        val raw = sp.getString("board", null)
        val g = Snake()
        if (raw != null && g.deserialize(raw) && g.state == SnakeState.PLAYING) {
            snake = g
            view.snake = g
            tvScore.text = g.score.toString()
            // 读回来的局是暂停状态，等玩家点一下再动 ——
            // 一进页面蛇就自己跑，用户还没看清就撞墙了
            paused = true
            btnPause.text = "继续"
            tvState.text = "继续"
            return
        }
        snake = Snake()
        view.snake = snake
        paused = true
        btnPause.text = "开始"
        tvState.text = "准备"
    }

    private fun startGame() {
        paused = false
        btnPause.text = "暂停"
        tvState.text = "进行中"
        if (!running) {
            running = true
            ticker.postDelayed(tick, delayNow())
        }
    }

    private fun togglePause() {
        if (snake.state != SnakeState.PLAYING) return
        if (paused) {
            startGame()
        } else {
            paused = true
            running = false
            ticker.removeCallbacks(tick)
            btnPause.text = "继续"
            tvState.text = "已暂停"
        }
    }

    private fun newGame() {
        ticker.removeCallbacks(tick)
        running = false
        paused = true
        roundRecorded = false
        snake = Snake()
        view.snake = snake
        view.invalidate()
        tvScore.text = "0"
        tvBest.text = bestLabel(best())
        tvState.text = "准备"
        btnPause.text = "开始"
    }

    /**
     * 当前每步间隔。蛇越长走得越快。
     * 用 125ms 兜底，别让它降到 0（那会每帧走好几步，肉眼看到的是一闪）。
     */
    private fun delayNow(): Long {
        val extra = (snake.length - 3).coerceAtMost(FULL_SPEED_LENGTH) * DELAY_STEP
        return (START_DELAY - extra).coerceAtLeast(MIN_DELAY)
    }

    private fun checkState() {
        when (snake.state) {
            SnakeState.LOST -> {
                running = false
                ticker.removeCallbacks(tick)
                tvState.text = "结束"
                recordScore()
                showResult("撞到了", "本局 ${snake.length - 3} 个")
            }

            SnakeState.WON -> {
                running = false
                ticker.removeCallbacks(tick)
                tvState.text = "通关"
                recordScore()
                showResult("盘面塞满了", "本局 ${snake.length - 3} 个")
            }

            SnakeState.PLAYING -> Unit
        }
    }

    private fun showResult(title: String, detail: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage("$detail\n\n得分 ${snake.length - 3}")
            .setCancelable(false)
            .setNeutralButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    // ---------- 存档 ----------

    override fun onPause() {
        super.onPause()
        running = false
        ticker.removeCallbacks(tick)
        // 存的是"暂停前"的盘面，回来时是暂停状态，玩家点一下才继续
        if (::snake.isInitialized && snake.state == SnakeState.PLAYING) {
            sp.edit().putString("board", snake.serialize()).apply()
        }
        // 局已结束就别留了，否则下次进来复活一具尸体
        if (::snake.isInitialized && snake.state != SnakeState.PLAYING) {
            sp.edit().remove("board").apply()
        }
    }

    private fun recordScore() {
        if (roundRecorded) return
        roundRecorded = true
        val got = snake.length - 3
        val bestNow = best()
        if (got > bestNow) sp.edit().putInt("best", got).apply()
        tvBest.text = bestLabel(maxOf(bestNow, got))
    }

    private fun best(): Int = sp.getInt("best", 0)

    // ---------- 控件 ----------

    private fun bestLabel(v: Int) = "最高 $v"

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Color.parseColor("#F2F1F5"))
        textSize = 14f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setBackgroundColor(Color.parseColor("#2C2A33"))
        setPadding(dp(8), dp(7), dp(8), dp(7))
    }

    private fun dirBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor("#EDC22E"))
        textSize = 20f
        gravity = Gravity.CENTER
        setBackgroundColor(Color.parseColor("#2C2A33"))
        isClickable = true
        setPadding(0, dp(12), 0, dp(12))
        setOnClickListener { onClick() }
    }

    /**
     * 按下方向。
     *
     * 暂停/未开始时按方向键 = 开始跑。这不是花活：玩家摆好方向
     * 再点"开始"要两个动作，而按下方向就能出发的话只有一个。
     */
    private fun press(d: Dir) {
        if (paused && snake.state == SnakeState.PLAYING) {
            snake.turn(d)
            startGame()
            return
        }
        snake.turn(d)
    }

    private fun confirmRestart() {
        val got = snake.length - 3
        if (got <= 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重开？")
            .setMessage("这一局已经吃到 $got 个，重开会丢掉。")
            .setNegativeButton("继续玩", null)
            .setPositiveButton("重开") { _, _ ->
                recordScore()
                newGame()
            }
            .show()
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun space(v: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(v, 1)
    }

    private fun vgapView() = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(6), 1)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}