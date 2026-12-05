package com.qr2017.game.tetris

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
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
 * 俄罗斯方块界面。
 *
 * 按键布局跟扫雷/贪吃蛇不同：这里的左手要能连点，所以左右下三个键横排在底部，
 * 旋转和硬降放到右侧竖排 —— 恰好对应拇指的活动范围。
 */
class TetrisActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "tetris"

        /** 按住多久之后开始连发。太短会把"挪一格"变成"冲出去三格"。 */
        const val DELAY_START = 220L

        /** 连发间隔。约 12 格/秒，比最高下落速度(80ms)略慢。 */
        const val DELAY_REPEAT = 80L
    }

    private lateinit var game: Tetris
    private lateinit var view: TetrisView
    private lateinit var tvScore: TextView
    private lateinit var tvLines: TextView
    private lateinit var tvLevel: TextView
    private lateinit var nextView: NextPieceView
    private lateinit var btnPause: TextView

    private val ticker = Handler(Looper.getMainLooper())
    private var paused = false
    private var running = false
    private var roundAt = 0L
    private var roundRecorded = false

    private lateinit var prefs: Prefs
    private lateinit var fx: Fx


    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val locked = game.tick()
            if (locked) {
                // 固定了才响，不是每格都响 —— 每格都响会吵得没法玩
                fx.beep(Fx.Kind.EAT)
                fx.buzz(12)
                refreshLabels()
            }
            view.invalidate()
            if (game.over) {
                finishRound()
                return
            }
            if (running) ticker.postDelayed(this, game.dropDelay())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        fx = Fx(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        // ---------- 顶栏：分数 / 行数 / 等级 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvScore = stat("0")
        tvLines = stat("0")
        tvLevel = stat("1")
        header.addView(tvScore, weight())
        header.addView(hgap())
        header.addView(tvLines, weight())
        header.addView(hgap())
        header.addView(tvLevel, weight())
        root.addView(header)

        // ---------- 棋盘 + 右侧信息条 ----------
        val mid = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }

        view = TetrisView(this)
        val holder = FrameLayout(this).apply { foregroundGravity = Gravity.CENTER }
        holder.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        // weight=1 的水平空间给棋盘，右侧信息条固定宽度
        mid.addView(
            holder,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )

        val side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        side.addView(TextView(this).apply {
            text = "下一个"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
        })
        // 真画方块，不是写字母 —— 拼速度时没人有空把 T 翻译成形状
        nextView = NextPieceView(this).apply {
            setBackgroundColor(Palette.p("#232229"))
        }
        side.addView(nextView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })

        mid.addView(side, LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(mid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---------- 按键 ----------
        // 第一行：旋转 / 硬降
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        row1.addView(bigBtn("↻ 旋转") { doRotate() }, weight())
        row1.addView(hgap())
        row1.addView(bigBtn("⤓ 直落") { doHardDrop() }, weight())
        root.addView(row1)

        // 第二行：左 / 下 / 右
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        row2.addView(repeatBtn("◀") { doMove(-1) }, weight())
        row2.addView(hgap())
        row2.addView(repeatBtn("▼") { doMove(0) }, weight())
        row2.addView(hgap())
        row2.addView(repeatBtn("▶") { doMove(1) }, weight())
        root.addView(row2)

        // 第三行：暂停 / 重开
        val row3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        btnPause = bigBtn("开始") { togglePause() }
        row3.addView(btnPause, weight())
        row3.addView(hgap())
        row3.addView(bigBtn("重开") { confirmRestart() }, weight())
        root.addView(row3)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(10) + bars.top, dp(12), dp(12) + bars.bottom)
            insets
        }

        setContentView(root)

        restoreOrNew()
    }

    // ---------- 局面 ----------

    /**
     * 有没打完的局就接着玩，没有或存档坏了就开新局。
     *
     * 0.1.18 曾一律新局，0.1.19 用户要求「没失败就保留进度」。
     * 堆到顶（over）的局不存，存了下次打开就是个死局。
     * 恢复后保持暂停，点"开始"才继续下落。
     */
    private fun restoreOrNew() {
        val saved = getSharedPreferences("tetris", Context.MODE_PRIVATE).getString("board", null)
        if (saved != null) {
            val g = Tetris()
            if (g.deserialize(saved) && !g.over) {
                ticker.removeCallbacks(tick)
                running = false
                paused = true
                roundRecorded = false
                roundAt = System.currentTimeMillis()
                game = g
                view.game = g
                view.invalidate()
                btnPause.text = "开始"
                refreshLabels()
                return
            }
        }
        startNew()
    }

    private fun startNew() {
        ticker.removeCallbacks(tick)
        running = false
        paused = true
        roundRecorded = false
        roundAt = System.currentTimeMillis()
        game = Tetris()
        view.game = game
        view.invalidate()
        btnPause.text = "开始"
        refreshLabels()
        // 新局清掉旧存档，否则"重开"后退出又恢复出上一局的盘
        sp().edit().remove("board").apply()
    }

    private fun sp() = getSharedPreferences("tetris", Context.MODE_PRIVATE)

    private fun refreshLabels() {
        tvScore.text = game.score.toString()
        tvLines.text = game.lines.toString()
        tvLevel.text = game.level.toString()
        nextView.piece = game.next
    }

    /** 闸门开合。方块开局也是暂停态，和贪吃蛇同理。 */
    override fun onStartGateChanged(started: Boolean) {
        if (started) {
            if (!game.over) startRun()
        } else {
            running = false
            ticker.removeCallbacks(tick)
        }
    }

    private fun startRun() {
        paused = false
        btnPause.text = "暂停"
        if (!running) {
            running = true
            ticker.postDelayed(tick, game.dropDelay())
        }
    }

    private fun doMove(dx: Int) {
        if (!startGateOpen) return
        if (paused) return
        val ok = if (dx < 0) game.moveLeft() else if (dx > 0) game.moveRight() else game.moveDown()
        if (ok && dx == 0) {
            // 手动下移给一点分，跟官方一致（鼓励主动操作）
            refreshLabels()
        }
        view.invalidate()
    }

    private fun togglePause() {
        if (!startGateOpen) return
        if (game.over) return
        if (paused) {
            // 还没开始过就记一下开局时间，排行榜要用
            if (roundAt == 0L) roundAt = System.currentTimeMillis()
            startRun()
        } else {
            paused = true
            running = false
            ticker.removeCallbacks(tick)
            btnPause.text = "继续"
        }
    }

    private fun doRotate() {
        if (!startGateOpen || paused) return
        if (game.rotate(Spin.CW)) {
            fx.buzz(8)
            view.invalidate()
        }
    }

    private fun doHardDrop() {
        if (!startGateOpen || paused) return
        game.hardDrop()
        fx.beep(Fx.Kind.SCORE)
        fx.buzz(18)
        refreshLabels()
        view.invalidate()
        if (game.over) finishRound()
    }

    private fun finishRound() {
        running = false
        ticker.removeCallbacks(tick)
        paused = true
        fx.beep(Fx.Kind.OVER)
        val rank = recordRound()
        AlertDialog.Builder(this)
            .setTitle("堆到顶了")
            .setMessage(
                "本局 ${game.score} 分 · 消了 ${game.lines} 行" +
                    when {
                        rank == 1 -> "\n\n新纪录！"
                        rank > 0 -> "\n\n排行榜第 $rank 名"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNeutralButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> startNew() }
            .show()
    }

    private fun recordRound(): Int {
        if (roundRecorded || game.score <= 0) return 0
        roundRecorded = true
        val at = if (roundAt == 0L) System.currentTimeMillis() else roundAt
        return prefs.addRecord(GAME_ID, game.score, at, lowerIsBetter = false)
    }

    private fun confirmRestart() {
        if (game.score <= 0) {
            startNew()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重开？")
            .setMessage("这一局 ${game.score} 分会进排行榜，然后重开。")
            .setNegativeButton("继续玩", null)
            .setPositiveButton("重开") { _, _ ->
                recordRound()
                startNew()
            }
            .show()
    }

    // ---------- 生命周期 ----------

    override fun onPause() {
        super.onPause()
        running = false
        ticker.removeCallbacks(tick)
        // **只存没堆到顶的局**。over 的盘面存下来就是死局，下次打开没法玩。
        // game 是 lateinit，onPause 可能早于 onCreate 里的赋值（极端情况），
        // 所以先判 isInitialized —— 直接拿它比 null 编不过。
        if (::game.isInitialized && !game.over) {
            sp().edit().putString("board", game.serialize()).apply()
        } else {
            sp().edit().remove("board").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        fx.release()
    }

    // ---------- 控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 15f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.p("#2C2A33"))
        setPadding(dp(8), dp(7), dp(8), dp(7))
    }

    /** 按键做得比 2048 更大：这里手要连点，小按钮按不准。 */
    private fun bigBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#EDC22E"))
        textSize = 19f
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.p("#2C2A33"))
        isClickable = true
        setPadding(0, dp(16), 0, dp(16))
        setOnClickListener { onClick() }
    }

    /**
     * 可长按连续触发的按键。
     *
     * 左/下/右三键原来只绑了 `setOnClickListener` —— 按住不动只走一格，
     * 想把方块挪到边上得连点七八次。这种"每格一次点击"的操作
     * 在高等级下根本来不及。
     *
     * 两段延迟：先等 [DELAY_START]，再按 [DELAY_REPEAT] 连发。
     * 一按就跑会让"想挪一格"变成"冲出去三格"，那是另一种难受。
     */
    private fun repeatBtn(label: String, action: () -> Unit): TextView {
        val h = Handler(Looper.getMainLooper())
        val fire = object : Runnable {
            override fun run() {
                action()
                h.postDelayed(this, DELAY_REPEAT)
            }
        }
        return bigBtn(label) { action() }.apply {
            // 这个 OnClick 是给无障碍服务（TalkBack）用的：它们直接调 performClick。
            // 手指操作走下面的 OnTouch，两条路各走各的，不重叠。
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        // 按下立刻走一格。等 220ms 再动的话，
                        // 玩家会以为没按到，然后松开重按 —— 那才是真的慢。
                        action()
                        h.postDelayed(fire, DELAY_START)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        h.removeCallbacks(fire)
                        v.isPressed = false
                        // 这里**不能**再调 performClick()：按下时已经走过一格了，
                        // 抬手再补一次就变成"点一下跑两格"。返回 true 表示这次手势
                        // 已经消费掉，系统不会再派发 click。
                        true
                    }
                    else -> false
                }
            }
        }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun hgap() = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(8), 1)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}