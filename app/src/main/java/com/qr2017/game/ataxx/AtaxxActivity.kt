package com.qr2017.game.ataxx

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
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.ThemedActivity

/**
 * 同化棋（Ataxx）。三档 AI + 双人同屏，先手/后手可选。
 *
 * **先手/后手可选**（所有对弈类游戏的统一规则，见 `skills/game/SKILL.md`）：
 * 玩家永远执 [Ataxx.P1] 的红子，但可以选自己先走还是 AI 先走。
 *
 * 成绩记玩家自己的步数（越少越好），**只在赢的时候记**。
 * 同化棋的先手优势很大，所以「后手赢」更容易刷低步数 —— 这没问题，
 * 榜单本来就只记赢的局，步数少说明赢得干净利落。
 */
class AtaxxActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "ataxx"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true

    private lateinit var game: Ataxx
    private lateinit var view: AtaxxView
    private lateinit var tvStatus: TextView
    private lateinit var tvCount: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private lateinit var firstRow: LinearLayout
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("ataxx", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /**
     * 这一局是否已经「开始」。
     *
     * 为什么需要这个开关：选了「后手」时 AI 要立刻先走一手 —— 如果开局就自动跑，
     * 玩家还没看清盘面，AI 已经落子，而且输掉之后点「再来」又是同一个循环，
     * 看起来就像「卡在后手、切不回来」。
     *
     * 所以棋局**先摆好但不开始**：玩家调好先后手/难度，按「开始」才真正开打。
     * 这也顺带解决了「一进来 AI 就动」的惊吓感。
     */
    private var started = false
    private lateinit var btnStart: TextView

    // 双人同屏时两边都可能在走；单人时 playerSide 是玩家
    private val playerSide get() = if (playerFirst) Ataxx.P1 else Ataxx.P2
    private val aiSide get() = Ataxx.other(playerSide)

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

        tvCount = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        root.addView(tvCount)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(tvBest)

        view = AtaxxView(this)
        view.onMove = { f, t -> onMove(f, t) }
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
        // 没按「开始」就不存盘：存下去会变成一个"残局"，
        // 下次进来直接从中间恢复、跳过开始按钮
        if (started && !finished && !game.isOver) {
            sp.edit().putString("board_v2_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_v2_$levelIndex").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        if (::fx.isInitialized) fx.release()
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val g = Ataxx()
        val saved = sp.getString("board_v2_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.playerSide = if (twoPlayer) game.turn else playerSide
            // 恢复的残局已经在下，不需要再按开始
            started = true
            view.interactive = true
            refreshLabels()
            refreshStartButton()
            maybeAiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Ataxx()
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_v2_$levelIndex").apply()
        view.game = game
        view.playerSide = if (twoPlayer) Ataxx.P1 else playerSide
        // 新局先摆好、**不开始**：等玩家调完先后手/难度按「开始」。
        started = false
        view.interactive = false
        refreshLabels()
        refreshStartButton()
    }

    /** 按下「开始」：此后才允许走子，后手时 AI 才动第一步。 */
    private fun startGame() {
        if (started) return
        started = true
        view.interactive = !game.isOver
        refreshLabels()
        refreshStartButton()
        maybeAiTurn()
    }

    private fun refreshStartButton() {
        if (!this::btnStart.isInitialized) return
        btnStart.visibility = if (started) View.GONE else View.VISIBLE
        if (!started) {
            btnStart.text = if (twoPlayer) {
                "开始对局"
            } else {
                "开始（${if (playerFirst) "你执红先手" else "你执蓝后手 · AI 先走"}）"
            }
        }
    }

    /** 单人模式下，该 AI 走就走（含开局玩家选后手）。 */
    private fun maybeAiTurn() {
        if (!started) return
        if (twoPlayer || finished || game.isOver) return
        // 换手后 game.turn 可能本来就是 AI —— 一开局选后手就是这种情况
        if (game.turn == aiSide) aiTurn()
    }

    private fun onMove(from: Int, to: Int) {
        if (!started || finished || game.isOver) return
        if (!twoPlayer) {
            if (game.turn != playerSide) return
        }
        val flipped = game.move(from, to)
        if (flipped < 0) {
            fx.buzz(3)
            return
        }
        fx.buzz(if (flipped > 0) 12 else 8)
        view.invalidate()
        refreshLabels()
        if (settle()) return
        if (!twoPlayer) {
            // 双人模式这里 playerSide 不变，单人模式要把操作权交回给玩家
            maybeAiTurn()
        } else {
            view.playerSide = game.turn
            view.clearSelection()
        }
    }

    private fun aiTurn() {
        if (game.isOver || finished) return
        view.interactive = false
        tvStatus.text = "AI 思考中…"
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val mv = game.aiMove(levelIndex, game.turn)
            if (mv != null) {
                game.move(mv[0], mv[1])
                fx.buzz(5)
            }
            view.interactive = true
            view.invalidate()
            refreshLabels()
            if (!settle()) {
                if (!game.isOver && game.turn == aiSide) aiTurn()
            }
        }, 60)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        view.invalidate()
        sp.edit().remove("board_v2_$levelIndex").apply()
        val w = game.winner
        val a = game.count(Ataxx.P1)
        val b = game.count(Ataxx.P2)

        if (twoPlayer) {
            val title = when (w) {
                Ataxx.P1 -> "红方获胜"
                Ataxx.P2 -> "蓝方获胜"
                else -> "平局"
            }
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage("红 $a · 蓝 $b\n双人同屏 · 不计成绩")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (w == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val steps = if (playerSide == Ataxx.P1) game.moves1 else game.moves2
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "你 $a 子 · AI $b 子\n$steps 手拿下" +
                        if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
                )
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else if (w == 0) {
            fx.beep(Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle("平局")
                .setMessage("各 $a 子。这局不算成绩。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else {
            fx.beep(Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle("AI 赢了")
                .setMessage("你 $a 子 · AI $b 子\n这局不算成绩。换个思路再来？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        }
        return true
    }

    private fun refreshLabels() {
        val a = game.count(Ataxx.P1)
        val b = game.count(Ataxx.P2)
        if (!started && !finished && !game.isOver) {
            // 还没按「开始」：盘面摆好了，但别显示"轮到你" ——
            // 那样玩家以为已经在下，点了却没反应（interactive 还是 false）
            tvStatus.text = "准备开局"
            tvCount.text = if (twoPlayer) "红 $a · 蓝 $b" else "你 $a · AI $b"
            tvBest.text = if (twoPlayer) "双人同屏 · 不计成绩" else {
                val best = prefs.best(boardKey(), lowerIsBetter = true)
                "最好 ${if (best == Int.MAX_VALUE || best <= 0) "—" else "$best 手"}"
            }
            return
        }
        if (twoPlayer) {
            tvStatus.text = when {
                game.isOver -> "结束"
                game.turn == Ataxx.P1 -> "轮到红方"
                else -> "轮到蓝方"
            }
            tvCount.text = "红 $a · 蓝 $b"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            val mine = game.count(playerSide)
            val theirs = game.count(aiSide)
            tvStatus.text = when {
                game.isOver && game.winner == playerSide -> "你赢了"
                game.isOver && game.winner == aiSide -> "AI 赢了"
                game.isOver -> "平局"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            tvCount.text = "你 $mine · AI $theirs"
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best == Int.MAX_VALUE || best <= 0) "—" else "$best 手"}"
        }
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (started && !finished && !game.isOver) {
            sp.edit().putString("board_v2_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        refreshHint()
        restoreOrNew()
        refreshChips()
        refreshStartButton()
    }

    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        newGame()
        refreshChips()
        refreshHint()
        refreshStartButton()
    }

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "轮流走 · 落点周围的敌子全变你的 · 对方无路可走即终局，子多者胜"
        } else {
            val side = if (playerFirst) "你先手" else "你后手"
            "$side · 点自己的子选中，再点绿点落子 · 落点周围敌子全变你的"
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
        firstRow.visibility = if (twoPlayer) View.GONE else View.VISIBLE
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
