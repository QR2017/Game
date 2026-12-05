package com.qr2017.game.snake

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 贪吃蛇界面。
 *
 * 速度不按"每步固定毫秒"，而是随长度递进：
 * 一开始 5 格/秒，够慢能看清；吃到 30 节左右到顶点，再快就没法玩了。
 * 原则上限 8 格/秒 —— 手机触屏的转向延迟大约 100ms，
 * 再快的话玩家反应过来手指也来不及，那不是难，是不公平。
 */
class SnakeActivity : ThemedActivity() {

    private companion object {
        const val KEY_SNAKE = "snake"
        const val GAME_ID = "snake"
        /**
         * 起始 260ms（约 3.8 格/秒）。原来是 200ms，实际玩下来前几格太赶，
         * 一进游戏就来不及看清。
         */
        const val START_DELAY = 260L
        /** 每吃一个快 5ms。渐变够细，不会出现"吃到某个数突然变难"。 */
        const val DELAY_STEP = 5L
        const val MIN_DELAY = 110L
        /** 吃到这个数量之后速度不再变。 */
        const val FULL_SPEED_LENGTH = 40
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
    /** 本局开始时间，排行榜同分排序用。 */
    private var roundAt = System.currentTimeMillis()

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val before = snake.length
            snake.step()
            // 长度变了就是吃到了。放在这里判而不是让 View 回调：
            // 一次 tick 只该有一处知道"刚发生了什么"。
            if (snake.length > before) {
                fx.beep(Fx.Kind.EAT)
                fx.buzz(10)
            }
            view.invalidate()
            tvScore.text = snake.score.toString()
            // 必须无条件检查：step() 因为撞死而返回 false 时，
            // 状态已经变了，漏掉这一步就会变成"蛇死了但弹窗永远不出现"。
            checkState()
            if (running) ticker.postDelayed(this, delayNow())
        }
    }

    private val sp by lazy { getSharedPreferences(KEY_SNAKE, Context.MODE_PRIVATE) }

    /** 成绩统一存这里，「排行榜」页才读得到。 */
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        fx = Fx(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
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
        pauseRow.addView(btnPause.also { it.textSize = 17f; it.setPadding(0, dp(16), 0, dp(16)) }, weight())
        pauseRow.addView(space(dp(8)))
        pauseRow.addView(
            dirBtn("重开") { confirmRestart() }.also { it.textSize = 17f; it.setPadding(0, dp(16), 0, dp(16)) },
            weight()
        )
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

    /**
     * 有没打完的局就接着玩，没有或存档坏了就开新局。
     *
     * 0.1.18 曾改成"一律新局"，0.1.19 用户要求「没失败就保留进度」。
     * 关键是**失败局不存档**：撞死之后存下来，下次打开就是一条死蛇。
     * 恢复后**保持暂停**，玩家点"开始"才走 —— 一进来就开跑，人还没准备好就撞了。
     */
    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val s = Snake()
            if (s.deserialize(saved) && s.state == SnakeState.PLAYING) {
                snake = s
                view.snake = s
                paused = true
                btnPause.text = "开始"
                tvState.text = "继续上局"
                tvScore.text = s.score.toString()
                view.invalidate()
                return
            }
        }
        newGame()
    }

    /**
     * 闸门开合。贪吃蛇一进页面是暂停的（`paused=true`），
     * 但"暂停"是玩家自己的按钮，和"还没开局"是两回事 ——
     * 这里只负责在按下开始后真正跑起来。
     */
    override fun onStartGateChanged(started: Boolean) {
        if (started) {
            if (snake.state == SnakeState.PLAYING) startGame()
        } else {
            running = false
            ticker.removeCallbacks(tick)
        }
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
        if (!startGateOpen) return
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
        roundAt = System.currentTimeMillis()
        snake = Snake()
        view.snake = snake
        view.invalidate()
        tvScore.text = "0"
        tvBest.text = bestLabel(best())
        tvState.text = "准备"
        btnPause.text = "开始"
        // 新局清掉旧存档，否则点"再来一局"退出后又恢复出上一局
        sp.edit().remove("board").apply()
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
                fx.beep(Fx.Kind.OVER)
                val rank = recordScore()
                showResult("撞到了", "本局 ${snake.length - 3} 个", rank)
            }

            SnakeState.WON -> {
                running = false
                ticker.removeCallbacks(tick)
                tvState.text = "通关"
                fx.beep(Fx.Kind.SCORE)
                val rank = recordScore()
                showResult("盘面塞满了", "本局 ${snake.length - 3} 个", rank)
            }

            SnakeState.PLAYING -> Unit
        }
    }

    private fun showResult(title: String, detail: String, rank: Int) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(
                "$detail" +
                    when {
                        rank == 1 -> "\n\n新纪录！"
                        rank > 0 -> "\n\n排行榜第 $rank 名"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNeutralButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    // ---------- 存档 ----------

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    override fun onPause() {
        super.onPause()
        running = false
        ticker.removeCallbacks(tick)
        // **只存还活着的局**。撞死、通关都不存 ——
        // 存了下次打开就是一条死蛇/已通关的盘面，玩家会以为游戏坏了。
        if (snake.state == SnakeState.PLAYING) {
            sp.edit().putString("board", snake.serialize()).apply()
        } else {
            sp.edit().remove("board").apply()
        }
    }

    /**
     * 记一条成绩。
     *
     * 分数就是吃到的个数。这里不再自己存 best ——
     * 统一走 [Prefs]，排行榜页才能读到同一份数据。
     */
    private fun recordScore(): Int {
        if (roundRecorded) return 0
        roundRecorded = true
        val got = snake.length - 3
        if (got <= 0) {
            tvBest.text = bestLabel(best())
            return 0
        }
        val rank = prefs.addRecord(GAME_ID, got, roundAt, lowerIsBetter = false)
        tvBest.text = bestLabel(best())
        return rank
    }

    private fun best(): Int = prefs.best(GAME_ID, lowerIsBetter = false)

    // ---------- 控件 ----------

    private fun bestLabel(v: Int) = "最高 $v"

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 14f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.p("#2C2A33"))
        setPadding(dp(8), dp(7), dp(8), dp(7))
    }

    /**
     * 方向键。
     *
     * 做得比 2048 的按钮大一圈：这里手要连续按，小按钮按不准。
     * dp(22) 的上下内边距 + 26sp 字号，实际高度约 76dp，
     * 明显超过 Material 建议的 48dp 最小可点区。
     */
    private fun dirBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#EDC22E"))
        textSize = 26f
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.p("#2C2A33"))
        isClickable = true
        setPadding(0, dp(22), 0, dp(22))
        setOnClickListener { onClick() }
    }

    /**
     * 按下方向。
     *
     * 暂停/未开始时按方向键 = 开始跑。这不是花活：玩家摆好方向
     * 再点"开始"要两个动作，而按下方向就能出发的话只有一个。
     */
    private fun press(d: Dir) {
        // 方向键在盘面下面，遮罩盖不到 —— 没按开始之前按方向一律无效，
        // 否则"按方向就出发"会绕开闸门（那正是用户抱怨的"没开始就动"）
        if (!startGateOpen) return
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