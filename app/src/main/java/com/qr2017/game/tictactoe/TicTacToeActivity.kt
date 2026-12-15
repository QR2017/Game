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
 * 困难档算尽了这个规则下的**全部**走法（表里 116074 个局面，见 [TicTacToeTable]）。
 * 这套规则的准确结论是：**先手必胜，杀距 13 手**（逆向传播与迭代求值两个独立算法互验）。
 * 所以不能说「不可战胜」—— 那对后手是错的；也不说「和棋就是最好结果」——
 * 现在根本不会和棋，是 60 手兜底才判和。
 * 那一行照实写：「困难档算尽全部走法 · 先手必胜」。
 *
 * 成绩记**赢棋时自己落过几手**（越少越好，用 [TicTacToe.placedCount]，
 * 不能用盘上子数 —— 滑动规则下它永远 ≤ 3）。输棋不记，和棋也不记。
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

        // 困难档的表要从空盘铺 11 万多局面（首次约几百毫秒）。
        // 不能等玩家下完第一手才在 UI 线程上建 —— 那是肉眼可见的一卡。
        // 后台先热好，到时只是查表。
        if (!twoPlayer) prewarmTable()
    }

    private fun prewarmTable() {
        val t = Thread {
            try {
                TicTacToeTable.ready()
            } catch (e: Throwable) {
                // 热不起来就退回普通档，不崩
            }
        }
        t.isDaemon = true
        t.priority = Thread.MIN_PRIORITY
        t.start()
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
            val steps = game.placedCount(playerSide)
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

    /** 判和：60 手内谁也没连成（双方加起来最多 6 子，不会真的下满）。 */
    private fun settleDraw(): Boolean {
        if (game.winner != 0 || !game.draw) return false
        fx.beep(Fx.Kind.OVER)
        AlertDialog.Builder(this)
            .setTitle("和棋")
            .setMessage(
                if (levelIndex == 2) "六十手都没连成。困难档当先手不会输 —— 这说明你守得不错。"
                else "六十手都没连成。再来一局？"
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来") { _, _ -> newGame() }
            .show()
        return true
    }

    private fun refreshLabels() {
        // 双人同屏：状态栏按当前行棋方染色 —— 两人共用一块屏，
        // 一行小字「轮到 X」太容易看漏（用户 2026-12-15 报的问题）。
        // 颜色一翻就知道换人了，比读文字快。单人档传 null 清掉染色。
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == TicTacToe.X else null)

        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == TicTacToe.X -> "叉赢"
                game.winner == TicTacToe.O -> "圈赢"
                game.draw -> "和棋"
                game.turn == TicTacToe.X -> "轮到叉"
                else -> "轮到圈"
            }
            tvMoves.text =
                "叉 ${game.placedCount(TicTacToe.X)} 手 · 圈 ${game.placedCount(TicTacToe.O)} 手"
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
            "你 ${game.placedCount(playerSide)} 手 · AI ${game.placedCount(aiSide)} 手"
        // 困难档不显示「最好」——它算得完所有路，那个数字不是玩家的成绩
        tvBest.text = if (levelIndex == 2) {
            "困难档算尽全部走法 · 先手必胜"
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
            "两人轮流 · 叉先圈后 · 每人最多 3 子 · 落第 4 子挤掉最早的"
        } else if (playerFirst) {
            "你执叉先行 · 每人最多 3 子 · 连成三个即胜"
        } else {
            "你执圈后行 · 每人最多 3 子 · 连成三个即胜"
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
