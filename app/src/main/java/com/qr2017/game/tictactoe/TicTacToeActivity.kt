package com.qr2017.game.tictactoe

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
 * 井字棋。
 *
 * ## 为什么「困难」档要专门写一句提示
 *
 * 困难档是穷举 minimax，也就是**数学上不可战胜** —— 玩家最好的结果是和棋。
 * 不说清楚的话，成年人下十盘全和，第一反应是「这游戏卡住了吧」。
 * 所以「最好」那一行在困难档换成一句「困难档不可战胜，和棋即是最好结果」。
 *
 * 成绩记**赢棋时自己走了几手**（越少越好）。输棋不记，和棋也不记 ——
 * 和棋记进去会把榜单填满无意义的 5 手。
 */
class TicTacToeActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "tictactoe"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true

    private lateinit var game: TicTacToe
    private lateinit var view: TicTacToeView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("tictactoe", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    private val playerSide get() = if (playerFirst) TicTacToe.X else TicTacToe.O

    /**
     * AI 执另一方。
     *
     * 原来写死成 X，玩家选后手时两边都成了 X —— 玩家点哪儿都是自己的子，
     * AI 反过来没得下。这类错**静态检查看不出来**（类型都对），只能靠这条注释提醒。
     */
    private val aiSide get() = if (playerFirst) TicTacToe.O else TicTacToe.X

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
        for ((i, label) in listOf("叉（先手）", "圈（后手）").withIndex()) {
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

        view = TicTacToeView(this)
        view.onPick = { i -> onPick(i) }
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
        if (!finished && !game.isOver) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
            sp.edit().putInt("last_i", lastIndex).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        if (::fx.isInitialized) fx.release()
    }

    /** 最后一手的下标。View 里是私有状态，存档要跟着一起存。 */
    private var lastIndex = -1

    private fun restoreOrNew() {
        val g = TicTacToe()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            lastIndex = sp.getInt("last_i", -1)
            bindGame()
            if (lastIndex >= 0) view.markLast(lastIndex)
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = TicTacToe()
        finished = false
        roundAt = System.currentTimeMillis()
        lastIndex = -1
        sp.edit().remove("board_$levelIndex").apply()
        bindGame()
    }

    private fun bindGame() {
        view.game = game
        view.clearLast()
        view.interactive = true
        refreshLabels()
        maybeAiTurn()
    }

    /** 玩家按下「开始」后补一手 —— 玩家选了后手时开局本来就轮到 AI。 */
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

    private fun onPick(index: Int) {
        if (finished || game.isOver || !view.interactive) return
        if (!twoPlayer && game.turn != playerSide) return
        val r = index / TicTacToe.SIZE
        val c = index % TicTacToe.SIZE
        if (!game.place(r, c)) {
            fx.buzz(12)
            return
        }
        lastIndex = index
        view.markLast(index)
        fx.buzz(6)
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
            val m = game.aiMove(levelIndex, aiSide)
            if (m >= 0) {
                game.place(m / TicTacToe.SIZE, m % TicTacToe.SIZE)
                lastIndex = m
                view.markLast(m)
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            if (settle()) return@postDelayed
            if (m >= 0) maybeAiTurn()
        }, 220)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        val w = game.winner
        if (twoPlayer) {
            fx.beep(if (w == TicTacToe.X) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(
                    when (w) {
                        TicTacToe.X -> "叉赢"
                        TicTacToe.O -> "圈赢"
                        else -> "和棋"
                    }
                )
                .setMessage("再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (settleDraw()) return true

        if (w == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val steps = game.countOf(playerSide)
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$steps 手连成三个" +
                        if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
                )
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else {
            fx.beep(Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (game.draw) "和棋" else "AI 赢了")
                .setMessage("这局不算成绩。再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        }
        return true
    }

    /** 和棋：九格下满谁也没连成。单独一条，因为文案要说清「困难档和棋已经很好」。 */
    private fun settleDraw(): Boolean {
        if (game.winner != 0 || !game.draw) return false
        fx.beep(Fx.Kind.OVER)
        AlertDialog.Builder(this)
            .setTitle("和棋")
            .setMessage(
                if (levelIndex == 2) "九格下满，谁也没连成。困难档不会输，和棋就是最好结果。"
                else "九格下满，谁也没连成。再来一局？"
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来") { _, _ -> newGame() }
            .show()
        return true
    }

    private fun refreshLabels() {
        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == TicTacToe.X -> "叉赢"
                game.winner == TicTacToe.O -> "圈赢"
                game.draw -> "和棋"
                game.turn == TicTacToe.X -> "轮到叉"
                else -> "轮到圈"
            }
            tvMoves.text =
                "叉 ${game.countOf(TicTacToe.X)} 手 · 圈 ${game.countOf(TicTacToe.O)} 手"
            tvBest.text = "双人同屏 · 不计成绩"
            return
        }
        tvStatus.text = when {
            game.winner == playerSide -> "你赢了"
            game.winner == aiSide -> "AI 赢了"
            game.draw -> "和棋"
            game.turn == playerSide -> "轮到你"
            else -> "AI 思考中…"
        }
        tvMoves.text =
            "你 ${game.countOf(playerSide)} 手 · AI ${game.countOf(aiSide)} 手"
        // 困难档不显示「最好」，改成一句实话 —— 那一栏永远是空的会让人以为没存上
        tvBest.text = if (levelIndex == 2) {
            "困难档穷举最优，不可战胜 · 和棋即最好"
        } else {
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            "最好 ${if (best <= 0) "—" else "$best 手"}"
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
        // 旧存档属于旧阵营，换边后一律清掉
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
            "两人轮流 · 叉先圈后 · 横竖斜连成三个即胜"
        } else if (playerFirst) {
            "你执叉先行 · 横竖斜连成三个即胜"
        } else {
            "你执圈后行 · 横竖斜连成三个即胜"
        }
    }

    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.AI_BOARDS[levelIndex])

    private fun confirmNew() {
        if (game.moves == 0) {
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
