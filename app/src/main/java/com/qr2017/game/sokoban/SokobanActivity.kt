package com.qr2017.game.sokoban

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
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
 * 推箱子。
 *
 * 10 关内置，成绩用「步数」。
 * 每关一个榜 —— 第 1 关 5 步和第 10 关 5 步没法比。
 */
class SokobanActivity : AppCompatActivity() {

    private companion object {
        const val GAME_ID = "sokoban"
    }

    private var levelIndex = 0
    private lateinit var game: Sokoban
    private lateinit var view: SokobanView
    private lateinit var tvMoves: TextView
    private lateinit var tvLevel: TextView

    private val sp by lazy { getSharedPreferences("sokoban", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var solved = false
    private var roundAt = System.currentTimeMillis()
    /** 死局提示只弹一次，否则每走一步都弹。 */
    private var deadlockWarned = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, SokobanLevels.total - 1)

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
        tvMoves = stat("步数 0")
        tvLevel = stat("")
        header.addView(tvMoves, weight())
        header.addView(restartBtn())
        header.addView(tvLevel, weight())
        root.addView(header)

        // ---------- 关卡选择 ----------
        // 10 关用一排会挤，直接做「上一关 / 下一关」两个按钮，
        // 比一堆小方块好点，也不占高度
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }
        nav.addView(navBtn("‹ 上一关") { switchLevel(-1) }, weightWithGap())
        nav.addView(navBtn("重来") { restartLevel() }, weightWithGap())
        nav.addView(navBtn("下一关 ›") { switchLevel(1) }, weightWithGap())
        root.addView(nav)

        // ---------- 棋盘 ----------
        view = SokobanView(this)
        view.onStep = { onStep() }
        view.onSolved = { onSolved() }
        val holder = FrameLayout(this).apply { foregroundGravity = Gravity.CENTER }
        // 撑满容器，高度才会真实下发（扫雷踩过的坑）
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
            text = "滑动屏幕挪人 · 走到箱子后面才能推动它"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(10) + bars.top, dp(12), dp(12) + bars.bottom)
            insets
        }
        setContentView(root)

        loadLevel()
    }

    override fun onDestroy() {
        super.onDestroy()
        fx.release()
    }

    // ---------- 逻辑 ----------

    private fun onStep() {
        tvMoves.text = "步数 ${game.moves}"
        // 箱子进目标点给个正反馈，别等全推完才有回应
        if (game.boxesOnGoal() > 0) fx.buzz(10)

        // 死局检测。只在第一次推到死角时提醒一句，
        // **不自动重开** —— 玩家可能只是想练手，或者觉得自己还能救
        if (!deadlockWarned && !game.isSolved() && game.isDeadlocked()) {
            deadlockWarned = true
            AlertDialog.Builder(this)
                .setTitle("推死了")
                .setMessage("有箱子被推进死角，这关过不去了。\n要重来吗？")
                .setNegativeButton("继续看", null)
                .setPositiveButton("重来") { _, _ -> restartLevel() }
                .show()
        }
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)

        // 每关一个榜：第 1 关 5 步和第 10 关 5 步不是一回事
        val rank = if (game.moves > 0)
            prefs.addRecord(
                "$GAME_ID/$levelIndex", game.moves, roundAt, lowerIsBetter = true
            ) else 0

        val isLast = levelIndex >= SokobanLevels.total - 1
        val msg = buildString {
            append("用了 ${game.moves} 步")
            if (rank == 1) append("\n新纪录！") else if (rank > 0) append("\n第 $rank 名")
        }
        AlertDialog.Builder(this)
            .setTitle("通关")
            .setMessage(msg)
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton(if (isLast) "再来一次" else "下一关") { _, _ ->
                if (isLast) restartLevel() else switchLevel(1)
            }
            .show()
    }

    private fun switchLevel(delta: Int) {
        val next = levelIndex + delta
        if (next < 0 || next >= SokobanLevels.total) {
            toast(if (delta > 0) "已经是最后一关" else "已经是第一关")
            return
        }
        levelIndex = next
        sp.edit().putInt("level", levelIndex).apply()
        loadLevel()
    }

    private fun restartLevel() {
        loadLevel()
    }

    private fun loadLevel() {
        solved = false
        deadlockWarned = false
        roundAt = System.currentTimeMillis()
        val lv = SokobanLevels.of(levelIndex)
        game = Sokoban(lv.map)
        view.game = game
        view.requestLayout()
        view.invalidate()
        tvMoves.text = "步数 0"
        val best = prefs.best("$GAME_ID/$levelIndex", lowerIsBetter = true)
        val bestText = if (best == Int.MAX_VALUE || best <= 0) "—" else "$best"
        tvLevel.text = "${lv.name} · 最好 $bestText"
    }

    // ---------- 小控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Color.parseColor("#F2F1F5"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun restartBtn(): TextView = TextView(this).apply {
        text = "重来"
        setTextColor(Color.parseColor("#EDC22E"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(4), dp(12), dp(4))
        isClickable = true
        setOnClickListener { restartLevel() }
    }

    private fun navBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        setTextColor(Color.parseColor("#9A98A6"))
        gravity = Gravity.CENTER
        setBackgroundColor(Color.parseColor("#241F2B"))
        setPadding(0, dp(9), 0, dp(9))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun weightWithGap() = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    ).apply { setMargins(dp(3), 0, dp(3), 0) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()
}
