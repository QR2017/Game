package com.qr2017.game.connect4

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
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 四子棋。玩家执红先手，AI 执黄。
 *
 * 成绩记**红棋步数**，越少越好；输了不记（记了会鼓励乱冲换小步数）。
 * 三档 AI 各一个榜。
 */
class Connect4Activity : AppCompatActivity() {

    private companion object {
        const val GAME_ID = "connect4"
    }

    private val levelNames = listOf("简单", "普通", "困难")

    private var levelIndex = 1
    private lateinit var game: Connect4
    private lateinit var view: Connect4View
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("connect4", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 1).coerceIn(0, levelNames.size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#16151A"))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(6))
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvStatus = TextView(this).apply {
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        head.addView(tvStatus, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(textBtn("重开") { confirmNew() })
        root.addView(head)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), 0, dp(14), dp(6))
        }
        for ((i, name) in levelNames.withIndex()) {
            val c = chip(name) { setLevel(i) }
            chips.add(c)
            row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(row)

        tvMoves = TextView(this).apply {
            setTextColor(Color.parseColor("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        root.addView(tvMoves)

        tvBest = TextView(this).apply {
            setTextColor(Color.parseColor("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(6))
        }
        root.addView(tvBest)

        view = Connect4View(this)
        view.onPick = { c -> onPick(c) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "你执红先行 · 点一列落子，连成四个即胜"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(10))
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, b.top, 0, b.bottom)
            insets
        }
        setContentView(root)

        restoreOrNew()
        refreshChips()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        if (!finished && !game.isOver) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
            sp.edit().putInt("last_r", view.lastR).putInt("last_c", view.lastC).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        if (::fx.isInitialized) fx.release()
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val g = Connect4()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.markLast(sp.getInt("last_r", -1), sp.getInt("last_c", -1))
            refreshLabels()
            if (game.turn == Connect4.YELLOW) aiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Connect4()
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        view.game = game
        view.clearLast()
        view.interactive = true
        refreshLabels()
    }

    private fun onPick(c: Int) {
        if (finished || game.isOver || game.turn != Connect4.RED) return
        if (game.columnFull(c)) {
            tvStatus.text = "这一列满了"
            fx.buzz(15)
            return
        }
        val r = game.landingRow(c)
        game.place(c)
        view.markLast(r, c)
        fx.buzz(8)
        refreshLabels()
        if (settle()) return
        aiTurn()
    }

    private fun aiTurn() {
        if (game.isOver || finished) return
        view.interactive = false
        tvStatus.text = "AI 思考中…"
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val c = game.aiMove(levelIndex, Connect4.YELLOW)
            if (c >= 0) {
                val r = game.landingRow(c)
                game.place(c)
                view.markLast(r, c)
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            settle()
        }, 60)
    }

    private fun settle(): Boolean {
        if (game.draw) {
            finished = true
            view.invalidate()
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("平局")
                .setMessage("棋盘下满了，谁也没连成四个。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }
        val w = game.winner
        if (w == 0) return false

        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        if (w == Connect4.RED) {
            fx.beep(Fx.Kind.SCORE)
            val steps = game.movesOfRed
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$steps 手连成四个" +
                        if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
                )
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else {
            fx.beep(Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle("AI 赢了")
                .setMessage("这局不算成绩。再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        }
        return true
    }

    private fun refreshLabels() {
        tvStatus.text = when {
            game.winner == Connect4.RED -> "你赢了"
            game.winner == Connect4.YELLOW -> "AI 赢了"
            game.draw -> "平局"
            game.turn == Connect4.RED -> "轮到你"
            else -> "AI 思考中…"
        }
        tvMoves.text = "你 ${game.movesOfRed} 手 · AI ${game.plies - game.movesOfRed} 手"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 手"}"
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!finished && !game.isOver) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.AI_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Color.parseColor(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Color.parseColor("#332C2A33") else Color.TRANSPARENT
            )
        }
    }

    private fun confirmNew() {
        if (game.plies == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新开局？")
            .setMessage("当前进度会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重开") { _, _ -> newGame() }
            .show()
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(0, dp(6), 0, dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor("#9A98A6"))
        textSize = 14f
        setPadding(dp(8), dp(6), dp(8), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
