package com.qr2017.game.amazons

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

import android.content.Context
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 亚马逊棋。
 *
 * 一回合两段（走子 → 射箭），由 [AmazonsView] 内部的 Phase 推进。
 * 这里只负责「第二段结束、拿到完整三元组之后」的事：
 * 落子、换手、判负、存档。
 *
 * 成绩记**总手数**（越少越好，也就是赢得越干脆）。
 */
class AmazonsActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "amazons"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true

    private lateinit var game: Amazons
    private lateinit var view: AmazonsView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("amazons", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    private val playerSide get() = if (playerFirst) Amazons.A else Amazons.B
    private val aiSide get() = if (playerFirst) Amazons.B else Amazons.A

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 1).coerceIn(0, levelNames.size - 1)
        playerFirst = sp.getBoolean("first", true)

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
            setPadding(dp(14), 0, dp(14), dp(6))
        }
        for ((i, name) in levelNames.withIndex()) {
            val c = chip(name) { setLevel(i) }
            chips.add(c)
            row.addView(
                c,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i == TWO_PLAYER - 1) rightMargin = dp(10)
                }
            )
        }
        root.addView(row)

        firstRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), dp(6))
        }
        firstRow.addView(TextView(this).apply {
            text = "我执："
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
        })
        for ((i, label) in listOf("白（先手）", "黑（后手）").withIndex()) {
            val c = chip(label) { setFirst(i == 0) }
            c.setPadding(dp(12), dp(6), dp(12), dp(6))
            firstChips.add(c)
            firstRow.addView(
                c,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(6) }
            )
        }
        root.addView(firstRow)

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
            setPadding(0, dp(4), 0, dp(6))
        }
        root.addView(tvBest)

        view = AmazonsView(this)
        view.onStep = { f, t, a -> onStep(f, t, a) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(6), dp(14), dp(10))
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
        if (!finished && game.winner == 0) {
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
        val g = Amazons()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && g.winner == 0) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            bindGame()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Amazons()
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        bindGame()
    }

    private fun bindGame() {
        view.game = game
        view.mySide = playerSide
        view.resetPick()
        view.interactive = true
        refreshLabels()
        maybeAiTurn()
    }

    override fun onStartGateChanged(started: Boolean) {
        if (!started) return
        if (!this::game.isInitialized) return
        maybeAiTurn()
    }

    private fun maybeAiTurn() {
        if (!startGateOpen) return
        if (twoPlayer || finished || game.winner != 0) return
        if (game.turn == aiSide) aiTurn()
    }

    private fun onStep(from: Int, to: Int, arrow: Int) {
        if (finished || game.winner != 0) return
        if (!twoPlayer && game.turn != playerSide) return
        if (!game.play(from, to, arrow)) {
            fx.buzz(12)
            return
        }
        fx.buzz(8)
        refreshLabels()
        if (settle()) return
        if (!twoPlayer) maybeAiTurn()
    }

    private fun aiTurn() {
        if (game.winner != 0 || finished) return
        view.interactive = false
        tvStatus.text = "AI 思考中…"
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val m = game.aiMove(levelIndex, aiSide)
            if (m != null) {
                game.play(m[0], m[1], m[2])
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            if (settle()) return@postDelayed
            if (m != null) maybeAiTurn()
        }, 260)
    }

    private fun settle(): Boolean {
        if (game.winner == 0) return false
        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        val w = game.winner
        if (twoPlayer) {
            fx.beep(if (w == Amazons.A) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == Amazons.A) "白方赢" else "黑方赢")
                .setMessage("对手已无路可走。再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (w == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val steps = game.plies
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "第 $steps 手把对手困死" +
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
                .setMessage("你的亚马逊已无路可走。这局不算成绩。")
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
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Amazons.A else null)

        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Amazons.A -> "白方赢"
                game.winner == Amazons.B -> "黑方赢"
                game.turn == Amazons.A -> "轮到白方"
                else -> "轮到黑方"
            }
            tvMoves.text = "共 ${game.plies} 手"
            tvBest.text = "双人同屏 · 不计成绩"
            return
        }
        tvStatus.text = when {
            game.winner == playerSide -> "你赢了"
            game.winner == aiSide -> "AI 赢了"
            game.turn == playerSide -> "轮到你"
            else -> "AI 思考中…"
        }
        tvMoves.text = "共 ${game.plies} 手 · 你 ${game.mobility(playerSide)} 步 · AI ${game.mobility(aiSide)} 步"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 手"}"
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!finished && game.winner == 0) {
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
        for (i in levelNames.indices) sp.edit().remove("board_$i").apply()
        newGame()
        refreshChips()
        refreshHint()
    }

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else android.graphics.Color.TRANSPARENT
            )
        }
        firstRow.visibility = if (twoPlayer) android.view.View.GONE else android.view.View.VISIBLE
        for ((i, c) in firstChips.withIndex()) {
            val on = (i == 0) == playerFirst
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else android.graphics.Color.TRANSPARENT)
        }
    }

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流 · 先走一格再射一箭 · 先无路可走者输"
        } else {
            "点自己的亚马逊 → 点落点 → 点射箭位置"
        }
    }

    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.AI_BOARDS[levelIndex])

    private fun confirmNew() {
        if (game.plies == 0) {
            newGame(); return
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
        setTextColor(Palette.p("#9A98A6"))
        textSize = 14f
        setPadding(dp(8), dp(6), dp(8), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
