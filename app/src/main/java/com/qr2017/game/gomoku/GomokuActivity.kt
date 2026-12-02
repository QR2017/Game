package com.qr2017.game.gomoku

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
 * 五子棋。玩家执黑先手，AI 执白。
 *
 * 三档 AI（`Gomoku.aiMove` 的 level）：简单只看自己一眼，普通会堵，
 * 困难是深度 4 的 α-β 搜索。**每档一个榜**，因为「10 步赢简单」和
 * 「60 步赢困难」不是一个含金量。
 *
 * 成绩记**黑棋步数**，越少越好：赢得越快越强。
 * 输了不记成绩（记了会鼓励"乱冲送人头换小步数"）。
 *
 * AI 跑在主线程 —— 困难档最坏约 0.3~0.8 秒，
 * 期间把 `view.interactive` 关掉防连点。不上线程是因为
 * 棋盘状态不是线程安全的，为 0.5 秒引一套同步机制不值。
 */
class GomokuActivity : AppCompatActivity() {

    private companion object {
        const val GAME_ID = "gomoku"
    }

    private val levelNames = listOf("简单", "普通", "困难")

    private var levelIndex = 1
    private lateinit var game: Gomoku
    private lateinit var view: GomokuView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("gomoku", Context.MODE_PRIVATE) }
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

        // 顶栏：返回 + 状态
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
        head.addView(
            tvStatus,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        head.addView(textBtn("重开") { confirmNew() })
        root.addView(head)

        // 难度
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
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(tvBest)

        view = GomokuView(this)
        view.onTap = { r, c -> onPlayerTap(r, c) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "你执黑先行 · 连成五个即胜"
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
        // 兜底：万一 onCreate 半路挂了，别在 onPause 里再崩一次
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
        val g = Gomoku()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.markLast(sp.getInt("last_r", -1), sp.getInt("last_c", -1))
            refreshLabels()
            // 存档时可能正好轮到 AI
            if (game.turn == Gomoku.WHITE) aiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Gomoku()
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        view.game = game
        view.clearLast()
        view.interactive = true
        refreshLabels()
    }

    private fun onPlayerTap(r: Int, c: Int) {
        if (finished || game.isOver || game.turn != Gomoku.BLACK) return
        if (!game.place(r, c)) return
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
        // 让"思考中"先画出来，再算 —— 否则直接算完，界面像卡了一下
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val idx = game.aiMove(levelIndex, Gomoku.WHITE)
            if (idx >= 0) {
                val r = idx / game.size
                val c = idx % game.size
                game.place(r, c)
                view.markLast(r, c)
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            settle()
        }, 60)
    }

    /** 处理终局。返回是否已经结束。 */
    private fun settle(): Boolean {
        if (game.draw) {
            finished = true
            view.invalidate()
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("和棋")
                .setMessage("棋盘满了，谁也没连成五个。")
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

        if (w == Gomoku.BLACK) {
            fx.beep(Fx.Kind.SCORE)
            val steps = game.movesOfBlack
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "${steps} 步取胜" +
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
                .setMessage("这局不算成绩。换个思路再来？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        }
        return true
    }

    private fun refreshLabels() {
        tvStatus.text = when {
            game.winner == Gomoku.BLACK -> "你赢了"
            game.winner == Gomoku.WHITE -> "AI 赢了"
            game.draw -> "和棋"
            game.turn == Gomoku.BLACK -> "轮到你"
            else -> "AI 思考中…"
        }
        tvMoves.text = "你 ${game.movesOfBlack} 步 · AI ${game.movesOfWhite} 步"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best == Int.MAX_VALUE || best <= 0) "—" else "$best 步"}"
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
        if (game.movesOfBlack == 0 && game.movesOfWhite == 0) {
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
