package com.qr2017.game.mancala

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
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.ThemedActivity

/**
 * 播棋。
 *
 * 三档 AI + 双人同屏，和其余棋类一致。
 *
 * 成绩记**净胜子数**（自己的大坑减对手的），越多越好 ——
 * 播棋没有"步数越少越好"这回事：故意多绕几手把对方的子搬空是正常打法，
 * 比步数会鼓励"赶紧把棋下完"。
 */
class MancalaActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "mancala"

        /** 双人同屏在 `levelNames` 里的下标。 */
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")

    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true

    private lateinit var game: Mancala
    private lateinit var view: MancalaView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("mancala", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var finished = false
    private var roundAt = System.currentTimeMillis()

    /** 玩家执的那一方。 */
    private val playerSide get() = if (playerFirst) Mancala.P1 else Mancala.P2
    private val aiSide get() = if (playerFirst) Mancala.P2 else Mancala.P1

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
        head.addView(
            tvStatus,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        head.addView(textBtn("悔棋") { undo() })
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
            text = "我下："
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
        })
        for ((i, label) in listOf("先手", "后手").withIndex()) {
            val c = chip(label) { setFirst(i == 0) }
            c.setPadding(dp(12), dp(6), dp(12), dp(6))
            firstChips.add(c)
            firstRow.addView(
                c,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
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
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(tvBest)

        view = MancalaView(this)
        view.onTap = { pit -> onTap(pit) }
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
        val g = Mancala()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            refreshLabels()
            maybeAiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Mancala()
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        view.game = game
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

    private fun onTap(pit: Int) {
        if (finished || game.isOver) return
        if (!twoPlayer && game.turn != playerSide) return
        doSow(pit)
        if (game.isOver) { settle(); return }
        if (!twoPlayer) maybeAiTurn()
    }

    /** 执行一手并处理额外回合的提示。 */
    private fun doSow(pit: Int) {
        val r = game.sow(pit)
        if (r < 0) { fx.buzz(3); return }
        view.invalidate()
        when (r) {
            Mancala.EXTRA -> fx.buzz(12)
            Mancala.CAPTURE -> fx.buzz(20)
            else -> fx.buzz(6)
        }
        refreshLabels()
    }

    private fun aiTurn() {
        if (game.isOver || finished) return
        tvStatus.text = "AI 思考中…"
        // 让"思考中"先画出来再算
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            var guard = 0
            var acted = false
            // AI 可能连走（额外回合），但每手都要重算
            while (!game.isOver && game.turn == aiSide && guard++ < 20) {
                val pit = game.aiMove(levelIndex, aiSide)
                // 拿不到着法就停。**这里必须 break 而不是继续递归** ——
                // 递归版本会在"AI 回合却无着可走"时无限调用自己。
                if (pit < 0) break
                game.sow(pit)
                acted = true
                view.invalidate()
                fx.buzz(6)
            }
            refreshLabels()
            if (game.isOver) { settle(); return@postDelayed }
            // 只有这一轮真的落过子、且仍是 AI 回合，才继续
            if (acted && game.turn == aiSide && !game.isOver) aiTurn()
        }, 120)
    }

    private fun settle() {
        if (finished) return
        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        val s1 = game.seedsIn(Mancala.P1)
        val s2 = game.seedsIn(Mancala.P2)
        val w = game.winner

        if (twoPlayer) {
            fx.beep(Fx.Kind.SCORE)
            AlertDialog.Builder(this)
                .setTitle(
                    when (w) {
                        Mancala.P1 -> "先手（$s1 : $s2）赢"
                        Mancala.P2 -> "后手（$s2 : $s1）赢"
                        else -> "平局 $s1 : $s2"
                    }
                )
                .setMessage("双人同屏 · 不计成绩。再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return
        }

        val mine = game.seedsIn(playerSide)
        val theirs = game.seedsIn(aiSide)
        if (w == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val margin = mine - theirs
            val rank = prefs.addRecord(boardKey(), margin, roundAt, lowerIsBetter = false)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$mine : $theirs，净胜 $margin 子" +
                        if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
                )
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else {
            fx.beep(Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == 0) "平局" else "AI 赢了")
                .setMessage("$mine : $theirs，这局不算成绩。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        }
    }

    private fun undo() {
        if (finished) return
        // 悔棋要退回到"轮到我"。AI 连走几手时，退一步可能还在 AI 回合，
        // 所以一路退到轮到自己为止（最多退 20 步兜底）。
        if (twoPlayer) {
            if (game.undo()) { fx.buzz(5); view.invalidate(); refreshLabels() }
            else fx.buzz(4)
            return
        }
        var guard = 0
        var moved = false
        while (guard++ < 20) {
            if (!game.undo()) break
            moved = true
            if (game.turn == playerSide) break
        }
        if (!moved) { fx.buzz(4); return }
        fx.buzz(5)
        view.invalidate()
        refreshLabels()
    }

    private fun refreshLabels() {
        // 双人同屏：状态栏按当前行棋方染色 —— 两人共用一块屏，
        // 一行小字「轮到 X」太容易看漏（用户 2026-12-15 报的问题）。
        // 颜色一翻就知道换人了，比读文字快。单人档传 null 清掉染色。
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Mancala.P1 else null)

        val s1 = game.seedsIn(Mancala.P1)
        val s2 = game.seedsIn(Mancala.P2)
        if (twoPlayer) {
            tvStatus.text = when {
                game.isOver && game.winner == Mancala.P1 -> "先手赢"
                game.isOver && game.winner == Mancala.P2 -> "后手赢"
                game.isOver -> "平局"
                game.turn == Mancala.P1 -> "轮到先手"
                else -> "轮到后手"
            }
            tvMoves.text = "$s1 : $s2"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.isOver && game.winner == playerSide -> "你赢了"
                game.isOver && game.winner == aiSide -> "AI 赢了"
                game.isOver -> "平局"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            val mine = game.seedsIn(playerSide)
            val theirs = game.seedsIn(aiSide)
            tvMoves.text = "你 $mine · AI $theirs"
            val best = prefs.best(boardKey(), lowerIsBetter = false)
            // 空榜返回 0；净胜 0（平局）不入榜（见 Records.qualifies），所以 <=0 就是没成绩
            tvBest.text = "最好 净胜 ${if (best <= 0) "—" else "$best 子"}"
        }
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

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流 · 抓一把撒一圈 · 大坑多的赢"
        } else if (playerFirst) {
            "你先手（下排）· 撒到自己大坑能再来一次"
        } else {
            "你后手（上排）· 撒到自己大坑能再来一次"
        }
    }

    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.AI_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT
            )
        }
        firstRow.visibility = if (twoPlayer) android.view.View.GONE else android.view.View.VISIBLE
        for ((i, c) in firstChips.withIndex()) {
            val on = (i == 0) == playerFirst
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
    }

    private fun confirmNew() {
        if (game.moves1 + game.moves2 == 0) { newGame(); return }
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
