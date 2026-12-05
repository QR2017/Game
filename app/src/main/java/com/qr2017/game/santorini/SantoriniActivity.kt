package com.qr2017.game.santorini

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
 * 圣托里尼。
 *
 * 一回合两段（移动 → 建造），界面按 [SantoriniView.Phase] 推进。
 * 玩家点工人 → 点亮着的落点 → 点亮着的建造格，一气呵成。
 * 中途点空白格可以取消重选。
 */
class SantoriniActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "santorini"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true

    private lateinit var game: Santorini
    private lateinit var view: SantoriniView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    /** 本回合已选的移动起点/终点，等建造完成才算一手。 */
    private var moveFrom = -1
    private var moveTo = -1

    private val sp by lazy { getSharedPreferences("santorini", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 这一局是否已经按过「开始」（理由见 AtaxxActivity 的同名字段）。 */
    private var started = false
    private lateinit var btnStart: TextView

    private val playerSeat get() = if (playerFirst) Santorini.P0 else Santorini.P1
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

        btnStart = TextView(this).apply {
            text = "开始"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
            setTextColor(Palette.p("#16151A"))
            setBackgroundColor(Palette.p("#EDC22E"))
            isClickable = true
            setOnClickListener { startGame() }
        }
        root.addView(btnStart)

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

        view = SantoriniView(this)
        view.onPick = { cell -> onPick(cell) }
        view.onMove = { cell -> onMoveTo(cell) }
        view.onBuild = { cell -> onBuild(cell) }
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
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        // 没按「开始」就不存盘 —— 否则下次进来直接从中途恢复、跳过开始按钮
        if (started && !finished && !game.isOver) {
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
        val g = Santorini()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            started = true   // 恢复的残局已经在下，不需要再按开始
        } else {
            game = Santorini()
            finished = false
            // 关键：这里必须重置 started。
            // 否则从"已开打的难度"切到一个没有存档的难度时，started 还是 true，
            // 新局会**跳过「开始」直接开打** —— 玩家选的先手/后手根本没机会生效。
            started = false
            roundAt = System.currentTimeMillis()
            sp.edit().remove("board_$levelIndex").apply()
        }
        bindGame()
    }

    private fun newGame() {
        game = Santorini()
        finished = false
        started = false   // 新局先摆好，等玩家调完先后手/难度再按「开始」
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        bindGame()
    }

    /** 按下「开始」。此后才允许落子，选后手时 AI 才走第一步。 */
    private fun startGame() {
        if (started) return
        started = true
        bindGame()
    }

    private fun refreshStartButton() {
        if (!this::btnStart.isInitialized) return
        btnStart.visibility = if (started) View.GONE else View.VISIBLE
        if (!started) {
            btnStart.text = if (twoPlayer) {
                "开始对局"
            } else {
                "开始（${if (playerFirst) "你先手" else "你后手 · AI 先走"}）"
            }
        }
    }

    private fun bindGame() {
        moveFrom = -1
        moveTo = -1
        view.game = game
        view.mySeat = playerSeat
        view.flip = !playerFirst
        view.selected = -1
        view.phase = SantoriniView.Phase.PICK
        view.interactive = started && !game.isOver && (twoPlayer || game.turn == playerSeat)
        view.setHighlights(emptyList())
        refreshLabels()
        refreshStartButton()
        maybeAiTurn()
    }

    private fun maybeAiTurn() {
        if (!started) return
        if (twoPlayer || finished || game.isOver) return
        if (game.turn == aiSeat) aiTurn()
    }

    /** 当前操作方（双人时看 game.turn）。 */
    private fun actor() = if (twoPlayer) game.turn else playerSeat

    private fun onPick(cell: Int) {
        if (finished || game.isOver || !view.interactive) return
        if (game.turn != actor()) return
        // -1 = 点自己已选中的工人，取消选择
        if (cell < 0) {
            view.selected = -1
            view.phase = SantoriniView.Phase.PICK
            view.setHighlights(emptyList())
            moveFrom = -1
            tvHint.text = "点自己的工人开始这一回合"
            return
        }
        // 只允许选自己的工人
        val w = game.worker[cell]
        if (w < 0 || game.seatOf(w) != game.turn) return
        val targets = game.moveTargets(cell)
        if (targets.isEmpty()) {
            tvHint.text = "这名工人走不动了，换一个"
            return
        }
        // 这里允许**随时换选**：MOVE 阶段再点另一个自己的工人，会走到这条路，
        // 直接覆盖 selected / highlights 即可。不需要先取消 ——
        // 原来的交互只能选一次，想换就得先去点空格（而空格无反应）。
        view.selected = cell
        view.phase = SantoriniView.Phase.MOVE
        view.setHighlights(targets)
        moveFrom = cell
        fx.buzz(5)
        tvHint.text = "点高亮的格子移动（高度最多升一层）"
    }

    private fun onMoveTo(cell: Int) {
        if (!started || finished || game.isOver) return
        moveTo = cell
        val saves = game.height[cell]
        val wins = saves == Santorini.WIN_LEVEL
        if (wins) {
            // 直接登顶：这一手就是移动，不用建造
            commit(moveFrom, cell, -1)
            return
        }
        // 临时把工人挪过去看能造哪 —— 规则层的 buildTargets 只看格子，不看工人位置，
        // 所以这里直接算，不需要动状态
        val builds = game.buildTargets(cell)
        if (builds.isEmpty()) {
            // 没有可建造点：退回去重选
            tvHint.text = "这格周围无处可建，换个落点"
            view.phase = SantoriniView.Phase.MOVE
            view.setHighlights(game.moveTargets(moveFrom))
            moveTo = -1
            return
        }
        view.phase = SantoriniView.Phase.BUILD
        view.setHighlights(builds)
        tvHint.text = "点一格建造（旁边升一层）"
    }

    private fun onBuild(cell: Int) {
        if (!started || finished || game.isOver) return
        if (moveFrom < 0 || moveTo < 0) return
        commit(moveFrom, moveTo, cell)
    }

    private fun commit(from: Int, to: Int, buildAt: Int) {
        if (!game.play(from, to, buildAt)) {
            tvHint.text = "这手走不了"
            return
        }
        fx.buzz(8)
        moveFrom = -1
        moveTo = -1
        view.selected = -1
        view.phase = SantoriniView.Phase.PICK
        view.setHighlights(emptyList())
        view.invalidate()
        refreshLabels()
        if (settle()) return
        // 双人模式下 mySeat 必须跟着轮次走 —— 否则轮到另一方时，
        // View 里 `seatOf(worker) == mySeat` 一直判给上一个人，
        // 对方点自己的工人毫无反应（看着就像"棋子点不动"）。
        view.mySeat = if (twoPlayer) game.turn else playerSeat
        view.interactive = !game.isOver && (twoPlayer || game.turn == playerSeat)
        maybeAiTurn()
    }

    private fun aiTurn() {
        if (game.isOver || finished) return
        view.interactive = false
        tvStatus.text = "AI 思考中…"
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val mv = game.aiMove(levelIndex, aiSeat)
            if (mv != null) game.play(mv[0], mv[1], mv[2])
            fx.buzz(5)
            view.selected = -1
            view.phase = SantoriniView.Phase.PICK
            view.setHighlights(emptyList())
            view.mySeat = playerSeat
            view.invalidate()
            refreshLabels()
            if (settle()) return@postDelayed
            view.interactive = !game.isOver
        }, 320)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        sp.edit().remove("board_$levelIndex").apply()
        view.interactive = false
        view.invalidate()

        val w = game.winner
        if (twoPlayer) {
            fx.beep(if (w == playerSeat) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == Santorini.P0) "蓝方赢" else "橙方赢")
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
                    "$steps 回合登顶" +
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
        if (!started && !finished && !game.isOver) {
            // 还没按「开始」：盘面摆好了，但别显示"轮到你" ——
            // 那样玩家以为已经在下，点了却没反应
            tvStatus.text = "准备开局"
            tvMoves.text = if (twoPlayer) {
                "蓝 ${game.workerCells(Santorini.P0).size} 人 · 橙 ${game.workerCells(Santorini.P1).size} 人"
            } else {
                "$levelNames[levelIndex.coerceIn(0, 2)] AI"
            }
            tvBest.text = if (twoPlayer) "双人同屏 · 不计成绩" else {
                val best = prefs.best(boardKey(), lowerIsBetter = true)
                "最好 ${if (best <= 0) "—" else "$best 回合"}"
            }
            tvHint.text = "调好先手和难度后，点上方「开始」"
            return
        }
        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Santorini.P0 -> "蓝方赢"
                game.winner == Santorini.P1 -> "橙方赢"
                game.turn == Santorini.P0 -> "轮到蓝方"
                else -> "轮到橙方"
            }
            tvMoves.text = "蓝 ${game.workerCells(Santorini.P0).size} 人 · 橙 ${game.workerCells(Santorini.P1).size} 人"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.winner == playerSeat -> "你赢了"
                game.winner == aiSeat -> "AI 赢了"
                game.turn == playerSeat -> "轮到你"
                else -> "AI 思考中…"
            }
            tvMoves.text = "$levelNames[levelIndex.coerceIn(0, 2)] AI"
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best <= 0) "—" else "$best 回合"}"
        }
        tvHint.text = if (view.phase == SantoriniView.Phase.PICK) {
            "点自己的工人开始这一回合"
        } else tvHint.text
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (started && !finished && !game.isOver) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
        refreshStartButton()
    }

    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        for (i in levelNames.indices) sp.edit().remove("board_$i").apply()
        newGame()
        refreshChips()
        refreshStartButton()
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
