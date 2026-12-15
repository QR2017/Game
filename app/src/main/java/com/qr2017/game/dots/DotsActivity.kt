package com.qr2017.game.dots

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
 * 点格棋。棋盘尺寸三档 + 双人同屏。
 *
 * **先手/后手可选**：玩家执 [Dots.P1]（深蓝），可选自己是否先手。
 * 选后手时 AI 先画一条线。
 *
 * 成绩记**玩家画了几条线**，越少越好：同样格数下用更少的线说明效率高。
 * 只在赢的时候记。
 */
class DotsActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "dots"
        const val TWO_PLAYER = 3
    }

    /** 棋盘尺寸三档；「双人」不占尺寸档，共用 5×5。 */
    private val sizes = listOf(
        Triple(3, 3, "3×3"),
        Triple(4, 4, "4×4"),
        Triple(5, 5, "5×5")
    )
    private val levelNames = listOf("3×3", "4×4", "5×5", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true

    /** AI 强度 0 简单 / 1 普通 / 2 困难。和棋盘尺寸是两条独立的轴。 */
    private var aiLevel = 1

    /** 当前尺寸档（「双人」用 5×5，不越界）。 */
    private val sizeIndex get() = levelIndex.coerceIn(0, sizes.size - 1)

    private lateinit var game: Dots
    private lateinit var view: DotsView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private val aiChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout
    private lateinit var aiRow: LinearLayout

    private val sp by lazy { getSharedPreferences("dots", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    private val playerSide get() = if (playerFirst) Dots.P1 else Dots.P2
    private val aiSide get() = Dots.other(playerSide)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 1).coerceIn(0, levelNames.size - 1)
        playerFirst = sp.getBoolean("first", true)
        aiLevel = sp.getInt("ai", 1).coerceIn(0, 2)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(6))
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvStatus = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        head.addView(tvStatus, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(textBtn("重开") { confirmNew() })
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), 0, dp(14), dp(4))
        }
        for ((i, name) in levelNames.withIndex()) {
            val c = chip(name) { setLevel(i) }
            chips.add(c)
            row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i == TWO_PLAYER - 1) rightMargin = dp(10)
            })
        }
        root.addView(row)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), dp(4))
        }
        firstRow = row2
        row2.addView(TextView(this).apply {
            text = "我下："
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
        })
        for ((i, label) in listOf("先手", "后手").withIndex()) {
            val c = chip(label) { setFirst(i == 0) }
            firstChips.add(c)
            row2.addView(c, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(4); rightMargin = dp(4) })
        }
        root.addView(row2)

        // AI 强度（双人时隐藏）
        aiRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), dp(4))
        }
        aiRow.addView(TextView(this).apply {
            text = "AI："
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
        })
        for ((i, label) in listOf("简单", "普通", "困难").withIndex()) {
            val c = chip(label) { setAi(i) }
            aiChips.add(c)
            aiRow.addView(c, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(4); rightMargin = dp(4) })
        }
        root.addView(aiRow)

        tvMoves = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        root.addView(tvMoves)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(tvBest)

        view = DotsView(this)
        view.onDrawH = { r, c -> humanDraw(1, r, c) }
        view.onDrawV = { r, c -> humanDraw(0, r, c) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(10))
        }
        root.addView(tvHint)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, b.top, 0, b.bottom)
            insets
        }
        setContentView(root)

        restoreOrNew()
        refreshChips()
        refreshHint()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        if (!finished && !game.isOver) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        if (::fx.isInitialized) fx.release()
    }

    private fun restoreOrNew() {
        val (r, c, _) = sizes[sizeIndex]
        val g = Dots(r, c)
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            refreshLabels()
            maybeAiTurn()
        } else newGame()
    }

    private fun newGame() {
        val (r, c, _) = sizes[sizeIndex]
        game = Dots(r, c)
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        view.game = game
        view.interactive = true
        refreshLabels()
        maybeAiTurn()
    }

    /**
     * 玩家按下「开始」。
     *
     * 这一层遮罩本身已经挡住了落子（它盖在盘面上且 isClickable），
     * 唯一还需要接的是「开局本来就轮到 AI」的情况 —— 比如玩家选了后手，
     * 不在这里推一把，AI 会一直等到玩家先动。
     */
    override fun onStartGateChanged(started: Boolean) {
        if (!started) return
        if (!this::game.isInitialized) return
        maybeAiTurn()
    }

    private fun maybeAiTurn() {
        if (!startGateOpen) return
        if (twoPlayer || finished || game.isOver) return
        if (game.turn == aiSide) aiTurn()
    }

    private fun humanDraw(isH: Int, r: Int, c: Int) {
        if (finished || game.isOver) return
        if (!twoPlayer && game.turn != playerSide) return
        val gained = if (isH == 1) game.drawH(r, c) else game.drawV(r, c)
        if (gained < 0) return
        fx.buzz(if (gained > 0) 12L else 6L)
        view.invalidate()
        refreshLabels()
        if (settle()) return
        if (twoPlayer) return
        // 吃到格子不换手，但那是 AI 的回合吗？只有没吃到才轮到 AI
        if (game.turn == aiSide) aiTurn()
    }

    private fun aiTurn() {
        if (game.isOver || finished) return
        view.interactive = false
        tvStatus.text = "AI 思考中…"
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            // AI 可能连续走多手（吃格不换手），所以这里用循环而不是递归
            var guard = 0
            while (!game.isOver && game.turn == aiSide && guard < 200) {
                val mv = game.aiMove(aiLevel, aiSide) ?: break
                if (mv[0] == 1) game.drawH(mv[1], mv[2]) else game.drawV(mv[1], mv[2])
                guard++
            }
            fx.buzz(5)
            view.interactive = true
            view.invalidate()
            refreshLabels()
            settle()
        }, 60)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        if (twoPlayer) {
            val title = when {
                game.winner == Dots.P1 -> "深蓝方获胜"
                game.winner == Dots.P2 -> "橙色方获胜"
                else -> "和棋"
            }
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage("深蓝 ${game.score1} 格 · 橙色 ${game.score2} 格（双人同屏不计成绩）")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        val mine = if (playerSide == Dots.P1) game.score1 else game.score2
        val theirs = if (playerSide == Dots.P1) game.score2 else game.score1
        if (game.winner == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val lines = if (playerSide == Dots.P1) game.lines1 else game.lines2
            val rank = prefs.addRecord(boardKey(), lines, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$mine : $theirs，用 $lines 条线" +
                        if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
                )
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else if (game.winner == 0) {
            AlertDialog.Builder(this)
                .setTitle("和棋")
                .setMessage("$mine : $theirs")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else {
            fx.beep(Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle("AI 赢了")
                .setMessage("$mine : $theirs，这局不算成绩。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        }
        return true
    }

    private fun refreshLabels() {
        // 双人同屏：状态栏按当前行棋方染色 —— 两人共用一块屏，
        // 一行小字「轮到 X」太容易看漏（用户 2026-12-15 报的问题）。
        // 颜色一翻就知道换人了，比读文字快。单人档传 null 清掉染色。
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Dots.P1 else null)

        if (twoPlayer) {
            tvStatus.text = when {
                game.isOver -> "本局结束"
                game.turn == Dots.P1 -> "轮到深蓝画线"
                else -> "轮到橙色画线"
            }
            tvMoves.text = "深蓝 ${game.score1} 格 · 橙色 ${game.score2} 格"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.isOver && game.winner == playerSide -> "你赢了"
                game.isOver && game.winner != 0 -> "AI 赢了"
                game.isOver -> "和棋"
                game.turn == playerSide -> "轮到你画线"
                else -> "AI 思考中…"
            }
            val mine = if (playerSide == Dots.P1) game.score1 else game.score2
            val theirs = if (playerSide == Dots.P1) game.score2 else game.score1
            tvMoves.text = "你 $mine 格 · AI $theirs 格"
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best == Int.MAX_VALUE || best <= 0) "—" else "$best 条线"}"
        }
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!finished && !game.isOver) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        refreshHint()
        restoreOrNew()
        refreshChips()
    }

    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        newGame()
        refreshChips()
        refreshHint()
    }

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流画线 · 围满一格得该格并继续画 · 格多者胜"
        } else {
            val side = if (playerFirst) "你先手" else "你后手"
            "$side · 围满一格得该格并继续画 · 格多者胜"
        }
        aiRow.visibility = if (twoPlayer) View.GONE else View.VISIBLE
    }

    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.DOTS_BOARDS[sizeIndex])

    private fun setAi(i: Int) {
        if (i == aiLevel) return
        aiLevel = i
        sp.edit().putInt("ai", i).apply()
        refreshChips()
    }

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
        val solo = if (twoPlayer) View.GONE else View.VISIBLE
        firstRow.visibility = solo
        aiRow.visibility = solo
        for ((i, c) in firstChips.withIndex()) {
            val on = (i == 0) == playerFirst
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
        for ((i, c) in aiChips.withIndex()) {
            val on = i == aiLevel
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
    }

    private fun confirmNew() {
        if (game.lines1 == 0 && game.lines2 == 0) { newGame(); return }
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
        setPadding(dp(12), dp(6), dp(12), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 14f
        setPadding(dp(8), dp(6), dp(8), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
