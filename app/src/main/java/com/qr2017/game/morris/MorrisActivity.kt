package com.qr2017.game.morris

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 米字棋（Nine Men's Morris）。三档 AI + 双人同屏。
 *
 * **先手/后手可选**：玩家永远执 [Morris.P1] 的棋子色（深蓝），
 * 但可以选择自己是不是先手。选「后手」时 AI 执先手方、开局先摆一子。
 * 这条规则适用于所有对弈类游戏，见 `skills/game/SKILL.md`。
 *
 * 成绩记玩家自己的步数（`moves1`），越少越好，且**只在赢的时候记**。
 */
class MorrisActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "morris"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1

    /** 玩家是不是先手。双人模式无意义。 */
    private var playerFirst = true

    private lateinit var game: Morris
    private lateinit var view: MorrisView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("morris", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 玩家执的那一方。 */
    private val playerSide get() = if (playerFirst) Morris.P1 else Morris.P2
    private val aiSide get() = Morris.other(playerSide)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 1).coerceIn(0, levelNames.size - 1)
        playerFirst = sp.getBoolean("first", true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
        }

        // 顶栏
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

        // 难度档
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

        view = MorrisView(this)
        view.onPlace = { p -> onPlace(p) }
        view.onMove = { f, t -> onMove(f, t) }
        view.onCapture = { p -> onCapture(p) }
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

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val g = Morris()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.clearSelection()
            refreshLabels()
            maybeAiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Morris()
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        view.game = game
        view.clearSelection()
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

    /** 该 AI 走就走（含开局后手）。 */
    private fun maybeAiTurn() {
        if (!startGateOpen) return
        if (twoPlayer || finished || game.isOver) return
        if (game.turn == aiSide || game.pending == aiSide) aiTurn()
    }

    private fun onPlace(p: Int) {
        if (finished || game.isOver) return
        if (!twoPlayer && game.turn != playerSide) return
        if (game.pending == playerSide) {
            // 有待吃子时点击是吃子，不是摆子
            onCapture(p)
            return
        }
        if (!game.place(p)) return
        fx.buzz(8)
        view.invalidate()
        refreshLabels()
        if (settle()) return
        if (!twoPlayer) aiTurn()
    }

    private fun onMove(from: Int, to: Int) {
        if (finished || game.isOver) return
        if (!twoPlayer && game.turn != playerSide) return
        if (!game.move(from, to)) return
        fx.buzz(8)
        view.invalidate()
        refreshLabels()
        if (settle()) return
        if (!twoPlayer) aiTurn()
    }

    private fun onCapture(p: Int) {
        if (finished || game.isOver) return
        if (!twoPlayer && game.pending != playerSide) return
        if (!game.capture(p)) return
        fx.buzz(12)
        view.invalidate()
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
            val mv = game.aiMove(levelIndex, aiSide)
            if (mv != null) {
                when (mv[0]) {
                    Morris.PLACE -> game.place(mv[1])
                    Morris.CAPTURE -> game.capture(mv[1])
                    else -> game.move(mv[0], mv[1])
                }
                fx.buzz(5)
            }
            view.interactive = true
            view.invalidate()
            refreshLabels()
            // AI 吃完子若还该它（不应发生，吃子后必换手），保险起见再判一次
            if (!settle()) {
                if (!game.isOver && (game.turn == aiSide || game.pending == aiSide)) aiTurn()
            }
        }, 60)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()
        val w = game.winner

        if (twoPlayer) {
            val name = if (w == Morris.P1) "深蓝方获胜" else "橙色方获胜"
            AlertDialog.Builder(this)
                .setTitle(name)
                .setMessage("双人同屏 · 不计成绩")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (w == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val steps = if (playerSide == Morris.P1) game.moves1 else game.moves2
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$steps 手取胜" +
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
        // 双人同屏：状态栏按当前行棋方染色 —— 两人共用一块屏，
        // 一行小字「轮到 X」太容易看漏（用户 2026-12-15 报的问题）。
        // 颜色一翻就知道换人了，比读文字快。单人档传 null 清掉染色。
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Morris.P1 else null)

        val pCount = game.count(playerSide)
        val aCount = game.count(aiSide)
        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Morris.P1 -> "深蓝方落子"
                game.winner == Morris.P2 -> "橙色方落子"
                game.pending != 0 -> "吃子中"
                game.turn == Morris.P1 -> "轮到深蓝"
                else -> "轮到橙色"
            }
            tvMoves.text = "深蓝 ${game.count(Morris.P1)} 子 · 橙色 ${game.count(Morris.P2)} 子"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.winner == playerSide -> "你赢了"
                game.winner == aiSide -> "AI 赢了"
                game.pending == playerSide -> "成三！选对方一颗子吃掉"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            tvMoves.text = "你 $pCount 子 · AI $aCount 子" +
                if (game.placing) "（摆子）" else if (game.canFly(playerSide) || game.canFly(aiSide)) "（飞子）" else ""
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best == Int.MAX_VALUE || best <= 0) "—" else "$best 手"}"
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

    /** 切先手/后手：换的是「我执哪一方」，所以要重开一局。 */
    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        // 换边后旧局面属于旧阵营，直接重开，避免出现「我执的那方已经死局」
        newGame()
        refreshChips()
        refreshHint()
    }

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流 · 三子连线即可吃子 · 吃掉对方 7 颗即胜"
        } else {
            val side = if (playerFirst) "你先手" else "你后手"
            "$side · 三子连线吃对方一子 · 吃光 7 颗即胜"
        }
    }

    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.AI_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
        // 双人同屏两方各执一色，没有「我的先手」可言，整行隐藏
        firstRow.visibility = if (twoPlayer) android.view.View.GONE else android.view.View.VISIBLE
        for ((i, c) in firstChips.withIndex()) {
            val on = (i == 0) == playerFirst
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
    }

    private fun confirmNew() {
        if (game.moves1 == 0 && game.moves2 == 0) { newGame(); return }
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
