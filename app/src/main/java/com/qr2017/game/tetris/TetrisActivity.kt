package com.qr2017.game.tetris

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
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 俄罗斯方块界面。
 *
 * 按键布局跟扫雷/贪吃蛇不同：这里的左手要能连点，所以左右下三个键横排在底部，
 * 旋转和硬降放到右侧竖排 —— 恰好对应拇指的活动范围。
 */
class TetrisActivity : AppCompatActivity() {

    private companion object {
        const val GAME_ID = "tetris"
    }

    private lateinit var game: Tetris
    private lateinit var view: TetrisView
    private lateinit var tvScore: TextView
    private lateinit var tvLines: TextView
    private lateinit var tvLevel: TextView
    private lateinit var tvNext: TextView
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
            setBackgroundColor(Color.parseColor("#16151A"))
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
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
        })
        tvNext = TextView(this).apply {
            setTextColor(Color.parseColor("#EDC22E"))
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#232229"))
            setPadding(dp(8), dp(10), dp(8), dp(10))
            text = "T"
        }
        side.addView(tvNext, LinearLayout.LayoutParams(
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
        row2.addView(bigBtn("◀") { doMove(-1) }, weight())
        row2.addView(hgap())
        row2.addView(bigBtn("▼") { doMove(0) }, weight())
        row2.addView(hgap())
        row2.addView(bigBtn("▶") { doMove(1) }, weight())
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

    private fun restoreOrNew() {
        // 中途存档跟成绩分开存：成绩要在「排行榜」页跨页面读，
        // 中途盘面只有这个游戏自己用得上。
        val sp = getSharedPreferences("tetris", Context.MODE_PRIVATE)
        val saved = sp.getString("board", null)
        val g = Tetris()
        if (saved != null && g.deserialize(saved) && !g.over) {
            game = g
            view.game = g
            paused = true
            btnPause.text = "继续"
            refreshLabels()
            return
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
    }

    private fun refreshLabels() {
        tvScore.text = game.score.toString()
        tvLines.text = game.lines.toString()
        tvLevel.text = game.level.toString()
        tvNext.text = game.next.name
    }

    private fun startRun() {
        paused = false
        btnPause.text = "暂停"
        if (!running) {
            running = true
            ticker.postDelayed(tick, game.dropDelay())
        }
    }

    private fun togglePause() {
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

    private fun doMove(dx: Int) {
        if (paused) return
        val ok = if (dx < 0) game.moveLeft() else if (dx > 0) game.moveRight() else game.moveDown()
        if (ok && dx == 0) {
            // 手动下移给一点分，跟官方一致（鼓励主动操作）
            refreshLabels()
        }
        view.invalidate()
    }

    private fun doRotate() {
        if (paused) return
        if (game.rotate(Spin.CW)) {
            fx.buzz(8)
            view.invalidate()
        }
    }

    private fun doHardDrop() {
        if (paused) return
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
        val sp = getSharedPreferences("tetris", Context.MODE_PRIVATE)
        // 只存没结束的局；结束的留着会让下次进来复活一具尸体
        if (::game.isInitialized && !game.over) {
            sp.edit().putString("board", game.serialize()).apply()
        } else if (::game.isInitialized) {
            sp.edit().remove("board").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        fx.release()
    }

    // ---------- 控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Color.parseColor("#F2F1F5"))
        textSize = 15f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setBackgroundColor(Color.parseColor("#2C2A33"))
        setPadding(dp(8), dp(7), dp(8), dp(7))
    }

    /** 按键做得比 2048 更大：这里手要连点，小按钮按不准。 */
    private fun bigBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor("#EDC22E"))
        textSize = 19f
        gravity = Gravity.CENTER
        setBackgroundColor(Color.parseColor("#2C2A33"))
        isClickable = true
        setPadding(0, dp(16), 0, dp(16))
        setOnClickListener { onClick() }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun hgap() = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(8), 1)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}