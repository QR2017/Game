package com.qr2017.game.go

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
 * 迷你围棋。9 路 / 13 路 / 19 路三档 + 双人同屏。
 *
 * **先手/后手可选**：玩家执黑可选先手（黑先）或后手（让 AI 执黑）。
 * 执白时贴目归玩家 —— 这在计分里已经算好，界面只要如实显示。
 *
 * 成绩记**提子数**（越多越好）：围棋没有「步数少就好」的概念，
 * 提子数是唯一直观的实力指标。只在赢的时候记。
 */
class GoActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "go"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("9 路", "13 路", "19 路", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 0
    private var playerFirst = true
    private var aiLevel = 1

    private lateinit var game: Go
    private lateinit var view: GoView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private val aiChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout
    private lateinit var aiRow: LinearLayout

    private val sp by lazy { getSharedPreferences("go", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /**
     * 档位→盘面。**双人同屏固定 9 路**：两个人轮着下 19 路一盘要很久，
     * 同屏对战的价值是随手来一盘。
     */
    private val size get() = when (levelIndex) {
        1 -> 13
        2 -> 19
        else -> 9
    }
    private val playerSide get() = if (playerFirst) Go.BLACK else Go.WHITE
    private val aiSide get() = Go.other(playerSide)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, levelNames.size - 1)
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
        head.addView(textBtn("虚手") { doPass() })
        head.addView(textBtn("认输") { confirmResign() })
        head.addView(textBtn("重开") { confirmNew() })
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        // 棋盘尺寸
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

        // 先手/后手
        firstRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), dp(2))
        }
        firstRow.addView(TextView(this).apply {
            text = "我执："
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
        })
        for ((i, label) in listOf("黑（先手）", "白（后手）").withIndex()) {
            val c = chip(label) { setFirst(i == 0) }
            firstChips.add(c)
            firstRow.addView(c, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(4); rightMargin = dp(4) })
        }
        root.addView(firstRow)

        // AI 强度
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
            setPadding(0, dp(2), 0, dp(2))
        }
        root.addView(tvBest)

        view = GoView(this)
        view.onTap = { r, c -> humanPlay(r, c) }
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
        val g = Go(size)
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.clearLast()
            refreshLabels()
            maybeAiTurn()
        } else newGame()
    }

    /**
     * 重开一局。
     *
     * 「认输」也能走到新局，但那条路要先判自己输 —— 想中途换个开局不该被迫认输。
     * 已经落过子就先问一句。
     */
    private fun confirmNew() {
        if (game.moves == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重开一局？")
            .setMessage("当前这局的 ${game.moves} 手会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重开") { _, _ -> newGame() }
            .show()
    }

    private fun newGame() {
        game = Go(size)
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        view.game = game
        view.clearLast()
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

    private fun humanPlay(r: Int, c: Int) {
        if (finished || game.isOver) return
        if (!twoPlayer && game.turn != playerSide) return
        if (!game.play(r, c)) {
            fx.buzz(3)
            return
        }
        fx.buzz(8)
        view.markLast(r, c)
        refreshLabels()
        if (settle()) return
        if (!twoPlayer) aiTurn()
    }

    private fun doPass() {
        if (finished || game.isOver) return
        if (!twoPlayer && game.turn != playerSide) return
        game.pass()
        view.clearLast()
        refreshLabels()
        if (settle()) return
        if (!twoPlayer) aiTurn()
    }

    private fun aiTurn() {
        if (game.isOver || finished) return
        view.interactive = false
        tvStatus.text = "AI 思考中…"
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val idx = game.aiMove(aiLevel, aiSide)
            if (idx < 0) {
                game.pass()
                view.clearLast()
            } else {
                val r = idx / game.size
                val c = idx % game.size
                game.play(r, c)
                view.markLast(r, c)
            }
            fx.buzz(5)
            view.interactive = true
            refreshLabels()
            settle()
        }, 80)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        val (b, w) = game.score()
        val detail = "黑 ${b.toInt()} · 白 ${w.toInt()}（含贴目 ${Go.komi(size)}）"

        if (twoPlayer) {
            val title = when {
                game.winner == Go.BLACK -> "黑棋胜"
                game.winner == Go.WHITE -> "白棋胜"
                else -> "和棋"
            }
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage("$detail\n双人同屏 · 不计成绩")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (game.winner == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val caps = if (playerSide == Go.BLACK) game.capturedByBlack else game.capturedByWhite
            val rank = prefs.addRecord(boardKey(), caps, roundAt, lowerIsBetter = false)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$detail\n提子 $caps 颗" +
                        if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
                )
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else {
            fx.beep(Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (game.winner == -1) "和棋" else "AI 赢了")
                .setMessage("$detail\n这局不算成绩。")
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
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Go.BLACK else null)

        if (twoPlayer) {
            tvStatus.text = when {
                game.isOver -> "本局结束"
                game.turn == Go.BLACK -> "轮到黑棋"
                else -> "轮到白棋"
            }
            tvMoves.text = "黑 ${game.capturedByBlack} 提 · 白 ${game.capturedByWhite} 提 · 第 ${game.moves} 手"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.isOver && game.winner == playerSide -> "你赢了"
                game.isOver && game.winner != 0 -> "AI 赢了"
                game.isOver -> "和棋"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            val mine = if (playerSide == Go.BLACK) game.capturedByBlack else game.capturedByWhite
            val theirs = if (playerSide == Go.BLACK) game.capturedByWhite else game.capturedByBlack
            tvMoves.text = "你提 $mine 颗 · AI 提 $theirs 颗 · 第 ${game.moves} 手"
            val best = prefs.best(boardKey(), lowerIsBetter = false)
            tvBest.text = "最好 ${if (best == Int.MAX_VALUE || best < 0) "—" else "提 $best 颗"}"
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

    private fun setAi(i: Int) {
        if (i == aiLevel) return
        aiLevel = i
        sp.edit().putInt("ai", i).apply()
        refreshChips()
    }

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流落子 · 双方虚手即终局 · 数子法定胜负"
        } else {
            val side = if (playerFirst) "你执黑先行" else "你执白后行"
            "$side · 双方虚手即终局 · 数子法（白贴 ${Go.komi(size)} 目）"
        }
    }

    /**
     * 局面存档键。
     *
     * 旧版本只有三档（9 / 13 / 双人），`board_2` 存的是 9 路双人局；
     * 现在 `board_2` 改为 19 路 —— `Go.deserialize` 会校验 `p[7].length == size*size`，
     * 旧 81 格局面读不进 361 格的新盘，会自然落到 `newGame()`，不会错位。
     */
    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.GO_BOARDS[levelIndex])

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

    private fun confirmResign() {
        AlertDialog.Builder(this)
            .setTitle("认输？")
            .setMessage("这局不计成绩。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("认输") { _, _ ->
                if (!game.isOver) {
                    game.resign(if (twoPlayer) game.turn else playerSide)
                    settle()
                }
            }
            .show()
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(5), dp(10), dp(5))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 14f
        setPadding(dp(7), dp(6), dp(7), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
