package com.qr2017.game.quoridor

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

import android.content.Context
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
 * 步步围（Quoridor）。
 *
 * 界面要点：**走子 / 放墙是两个模式**，靠底部的切换按钮。
 * 不做「点格子就落墙」的隐式分界 —— 一面墙就是一手，误触代价太大。
 */
class QuoridorActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "quoridor"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true
    private var wallMode = false

    private lateinit var game: Quoridor
    private lateinit var view: QuoridorView
    private lateinit var tvStatus: TextView
    private lateinit var tvWalls: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private lateinit var btnMove: TextView
    private lateinit var btnWall: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("quoridor", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    private val playerSeat get() = if (playerFirst) Quoridor.P0 else Quoridor.P1
    private val aiSeat get() = 1 - playerSeat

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
        for ((i, label) in listOf("蓝（先手）", "橙（后手）").withIndex()) {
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

        tvWalls = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        root.addView(tvWalls)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(6))
        }
        root.addView(tvBest)

        view = QuoridorView(this)
        view.onMove = { to -> onMove(to) }
        view.onWall = { h, r, c -> onWall(h, r, c) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(6), dp(14), dp(4))
        }
        btnMove = modeChip("走子") { setWallMode(false) }
        btnWall = modeChip("放墙") { setWallMode(true) }
        modeRow.addView(btnMove, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        modeRow.addView(btnWall, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(modeRow)

        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(4), dp(14), dp(10))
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
        val g = Quoridor()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
        } else {
            game = Quoridor()
            finished = false
            roundAt = System.currentTimeMillis()
            sp.edit().remove("board_$levelIndex").apply()
        }
        bindGame()
    }

    private fun newGame() {
        game = Quoridor()
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        bindGame()
    }

    private fun bindGame() {
        view.game = game
        view.mySeat = playerSeat
        // 后手执橙时把棋盘转 180°，让自己永远在下方
        view.flip = !playerFirst
        view.activeSeat = game.turn
        syncTargets()
        refreshLabels()
        maybeAiTurn()
    }

    /** 只在轮到自己时画落点。 */
    private fun syncTargets() {
        val mine = if (twoPlayer) true else game.turn == playerSeat
        if (mine && !game.isOver) {
            view.setTargets(game.pawnTargets(game.turn))
            view.interactive = true
        } else {
            view.clearTargets()
            view.interactive = false
        }
        view.wallMode = wallMode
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
        if (game.turn == aiSeat) aiTurn()
    }

    private fun onMove(to: Int) {
        if (finished || game.isOver || !view.interactive) return
        if (!twoPlayer && game.turn != playerSeat) return
        if (!game.movePawn(to)) return
        fx.buzz(6)
        afterAction()
    }

    private fun onWall(horizontal: Boolean, r: Int, c: Int) {
        if (finished || game.isOver || !view.interactive) return
        if (!twoPlayer && game.turn != playerSeat) return
        if (!game.placeWall(horizontal, r, c)) {
            // 放不下时给一个短提示，不再弹窗（弹窗太吵）
            tvHint.text = "这里放不下：要么重叠，要么会把某一方封死"
            return
        }
        fx.buzz(8)
        afterAction()
    }

    private fun afterAction() {
        view.activeSeat = game.turn
        syncTargets()
        refreshLabels()
        if (settle()) return
        if (!twoPlayer) maybeAiTurn()
    }

    private fun aiTurn() {
        if (game.isOver || finished) return
        view.interactive = false
        tvStatus.text = "AI 思考中…"
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val token = game.aiMove(levelIndex, aiSeat)
            if (token != null) game.play(token)
            fx.buzz(5)
            view.activeSeat = game.turn
            syncTargets()
            refreshLabels()
            settle()
        }, 300)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        sp.edit().remove("board_$levelIndex").apply()
        view.invalidate()

        val w = game.winner
        if (twoPlayer) {
            fx.beep(if (w == playerSeat) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == Quoridor.P0) "蓝方赢" else "橙方赢")
                .setMessage("再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (w == playerSeat) {
            fx.beep(Fx.Kind.SCORE)
            val steps = game.plies
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$steps 手到达对边" +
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
        // 双人同屏：状态栏按当前行棋方染色 —— 两人共用一块屏，
        // 一行小字「轮到 X」太容易看漏（用户 2026-12-15 报的问题）。
        // 颜色一翻就知道换人了，比读文字快。单人档传 null 清掉染色。
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Quoridor.P0 else null)

        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Quoridor.P0 -> "蓝方赢"
                game.winner == Quoridor.P1 -> "橙方赢"
                game.turn == Quoridor.P0 -> "轮到蓝方"
                else -> "轮到橙方"
            }
            tvWalls.text = "蓝墙 ${game.wallsLeft[0]} · 橙墙 ${game.wallsLeft[1]}"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.winner == playerSeat -> "你赢了"
                game.winner == aiSeat -> "AI 赢了"
                game.turn == playerSeat -> "轮到你"
                else -> "AI 思考中…"
            }
            tvWalls.text = "你的墙 ${game.wallsLeft[playerSeat]} · AI 的墙 ${game.wallsLeft[aiSeat]}"
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best <= 0) "—" else "$best 手"}"
        }
        // 墙用完了就不能切到放墙模式
        val wallsNow = game.wallsLeft[if (twoPlayer) game.turn else playerSeat]
        if (wallsNow <= 0 && wallMode) wallMode = false
        btnWall.alpha = if (wallsNow <= 0) 0.4f else 1f
        view.wallMode = wallMode
        paintModeChips()
    }

    private fun setWallMode(on: Boolean) {
        if (on) {
            val wallsNow = game.wallsLeft[if (twoPlayer) game.turn else playerSeat]
            if (wallsNow <= 0) {
                tvHint.text = "墙已经用完了"
                return
            }
        }
        wallMode = on
        view.wallMode = on
        paintModeChips()
    }

    private fun paintModeChips() {
        btnMove.setTextColor(Palette.p(if (!wallMode) "#EDC22E" else "#9A98A6"))
        btnMove.setBackgroundColor(if (!wallMode) Palette.p("#332C2A33") else android.graphics.Color.TRANSPARENT)
        btnWall.setTextColor(Palette.p(if (wallMode) "#EDC22E" else "#9A98A6"))
        btnWall.setBackgroundColor(if (wallMode) Palette.p("#332C2A33") else android.graphics.Color.TRANSPARENT)
        tvHint.text = if (wallMode) {
            "放墙模式：点格子之间的线，横竖看离哪条近"
        } else {
            "走子模式：点高亮的落点。跳过对方时可以用斜走"
        }
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!finished && !game.isOver) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        wallMode = false
        restoreOrNew()
        refreshChips()
    }

    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        for (i in levelNames.indices) sp.edit().remove("board_$i").apply()
        wallMode = false
        newGame()
        refreshChips()
    }

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else android.graphics.Color.TRANSPARENT
            )
        }
        firstRow.visibility = if (twoPlayer) View.GONE else View.VISIBLE
        for ((i, c) in firstChips.withIndex()) {
            val on = (i == 0) == playerFirst
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else android.graphics.Color.TRANSPARENT)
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

    private fun modeChip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(0, dp(9), 0, dp(9))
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