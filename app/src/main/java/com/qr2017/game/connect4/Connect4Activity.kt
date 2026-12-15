package com.qr2017.game.connect4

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
 * 四子棋。玩家执红先手，AI 执黄。
 *
 * 成绩记**红棋步数**，越少越好；输了不记（记了会鼓励乱冲换小步数）。
 * 三档 AI 各一个榜。
 */
class Connect4Activity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "connect4"

        /** 「双人」在第 4 档：电脑不参与，两个真人轮流落子。 */
        const val TWO_PLAYER = 3
    }

    /** 棋盘尺寸。**顺序必须与 `Games.CONNECT4_BOARDS` 的尺寸分组一致**。 */
    private class Size(val cols: Int, val rows: Int, val name: String)

    private val sizes = listOf(
        Size(7, 6, "7×6"),
        Size(8, 7, "8×7"),
        Size(9, 7, "9×7")
    )

    /** 每个尺寸下有几个 AI 档（与 `CONNECT4_BOARDS` 的每组长度一致）。 */
    private val aiBoardCount = 3

    private var boardIndex = 0

    private val size get() = sizes[boardIndex.coerceIn(0, sizes.size - 1)]

    private val levelNames = listOf("简单", "普通", "困难", "双人")

    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1

    /** 玩家是不是先手。双人同屏无意义 —— 两人各执一色。 */
    private var playerFirst = true

    private lateinit var game: Connect4
    private lateinit var view: Connect4View
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout
    private val sizeChips = ArrayList<TextView>()
    private lateinit var sizeRow: LinearLayout

    private val sp by lazy { getSharedPreferences("connect4", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 玩家执的那一方；AI 执另一方。 */
    private val playerSide get() = if (playerFirst) Connect4.RED else Connect4.YELLOW
    private val aiSide get() = if (playerFirst) Connect4.YELLOW else Connect4.RED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 1).coerceIn(0, levelNames.size - 1)
        boardIndex = sp.getInt("board", 0).coerceIn(0, sizes.size - 1)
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
        // 玩法说明入口。放在顶栏而不是塞进弹窗菜单：
        // 玩到一半想查「这条规则到底怎么算」是最常见的时候。
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        // 棋盘尺寸：四子棋的胜负空间跟盘面大小强相关，7×6 先手优势很大，
        // 8×7 / 9×7 才会出现更多变化。尺寸和难度是两个独立维度，
        // 所以榜单按「尺寸 × 难度」分组（见 Games.CONNECT4_BOARDS）。
        sizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), dp(4))
        }
        sizeRow.addView(TextView(this).apply {
            text = "盘面："
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
        })
        for ((i, sz) in sizes.withIndex()) {
            val c = chip(sz.name) { setBoard(i) }
            c.setPadding(dp(12), dp(6), dp(12), dp(6))
            sizeChips.add(c)
            sizeRow.addView(
                c,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(4); rightMargin = dp(4) }
            )
        }
        root.addView(sizeRow)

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
                    // 前三档是 AI 难度，最后一个是换玩法 —— 留个空隙分开
                    if (i == TWO_PLAYER - 1) rightMargin = dp(10)
                }
            )
        }
        root.addView(row)

        // 先手/后手：单人模式下玩家可选执先手方还是后手方。
        // 双人同屏两人各执一色，「我下」没有意义 → 整行隐藏（见 refreshChips）。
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
            setPadding(0, dp(4), 0, dp(6))
        }
        root.addView(tvBest)

        view = Connect4View(this)
        view.onPick = { c -> onPick(c) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvHint = TextView(this).apply {
            text = "你执红先行 · 点一列落子，连成四个即胜"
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
            sp.edit().putString(saveKey(), game.serialize()).apply()
            sp.edit().putInt("last_r_$boardIndex", view.lastR)
                .putInt("last_c_$boardIndex", view.lastC).apply()
        } else {
            sp.edit().remove(saveKey()).apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        if (::fx.isInitialized) fx.release()
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val g = Connect4(size.cols, size.rows)
        val saved = sp.getString(saveKey(), null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.markLast(sp.getInt("last_r_$boardIndex", -1), sp.getInt("last_c_$boardIndex", -1))
            refreshLabels()
            maybeAiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Connect4(size.cols, size.rows)
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove(saveKey()).apply()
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

    /** 该 AI 走就走 —— 含玩家选后手时的开局第一手。 */
    private fun maybeAiTurn() {
        if (!startGateOpen) return
        if (twoPlayer || finished || game.isOver) return
        if (game.turn == aiSide) aiTurn()
    }

    private fun onPick(c: Int) {
        if (finished || game.isOver) return
        // 单人模式只允许玩家自己那一方落子；双人模式轮到谁就谁点
        if (!twoPlayer && game.turn != playerSide) return
        if (game.columnFull(c)) {
            tvStatus.text = "这一列满了"
            fx.buzz(15)
            return
        }
        val r = game.landingRow(c)
        game.place(c)
        view.markLast(r, c)
        fx.buzz(8)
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
            val c = game.aiMove(levelIndex, aiSide)
            if (c >= 0) {
                val r = game.landingRow(c)
                game.place(c)
                view.markLast(r, c)
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            if (settle()) return@postDelayed
            // 只在这一手真的落下后才继续判 —— 否则 AI 无着可走时
            // 轮次还在它手里，会每 60ms 空转重试，停不下来
            if (c >= 0) maybeAiTurn()
        }, 60)
    }

    private fun settle(): Boolean {
        if (game.draw) {
            finished = true
            view.invalidate()
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("平局")
                .setMessage("棋盘下满了，谁也没连成四个。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }
        val w = game.winner
        if (w == 0) return false

        finished = true
        view.invalidate()
        sp.edit().remove(saveKey()).apply()

        // 双人模式：两个真人下完的棋，成绩记谁头上都说不清 —— 只报结果不记分
        if (twoPlayer) {
            fx.beep(if (w == Connect4.RED) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == Connect4.RED) "红棋赢" else "黄棋赢")
                .setMessage("${game.plies} 手连成四个。再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (w == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val steps =
                if (playerSide == Connect4.RED) game.movesOfRed else game.plies - game.movesOfRed
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$steps 手连成四个" +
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
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Connect4.RED else null)

        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Connect4.RED -> "红棋赢"
                game.winner == Connect4.YELLOW -> "黄棋赢"
                game.draw -> "平局"
                game.turn == Connect4.RED -> "轮到红棋"
                else -> "轮到黄棋"
            }
            tvMoves.text =
                "红 ${game.movesOfRed} 手 · 黄 ${game.plies - game.movesOfRed} 手"
            // 两个人共用一台手机，成绩记谁头上都说不清，干脆不记
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.winner == playerSide -> "你赢了"
                game.winner == aiSide -> "AI 赢了"
                game.draw -> "平局"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            tvMoves.text = if (playerSide == Connect4.RED) {
                "你 ${game.movesOfRed} 手 · AI ${game.plies - game.movesOfRed} 手"
            } else {
                "你 ${game.plies - game.movesOfRed} 手 · AI ${game.movesOfRed} 手"
            }
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best <= 0) "—" else "$best 手"}"
        }
    }

    /** 切先手/后手：换的是「我执哪一方」，旧局面属于旧阵营，直接重开。 */
    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        // 所有（尺寸 × 难度）的存档都是按旧阵营存的，一并清掉，
        // 免得读到「我的子被对方拿着」
        clearAllSaves()
        newGame()
        refreshChips()
        refreshHint()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!finished && !game.isOver) {
            sp.edit().putString(saveKey(), game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        refreshHint()
        restoreOrNew()
        refreshChips()
    }

    /** 换盘面尺寸：盘不一样大，旧局面无法沿用，直接开新局。 */
    private fun setBoard(i: Int) {
        if (i == boardIndex) return
        if (!finished && !game.isOver) {
            sp.edit().putString(saveKey(), game.serialize()).apply()
        }
        boardIndex = i
        sp.edit().putInt("board", i).apply()
        refreshHint()
        restoreOrNew()
        refreshChips()
    }

    /**
     * 底部说明文字。
     *
     * 双人模式里"你执红先行"是错的 —— 两个人各执一色，谁先走是规则不是身份。
     */
    private fun refreshHint() {
        val board = size.name
        tvHint.text = if (twoPlayer) {
            "$board · 两人轮流 · 红先黄后 · 点一列落子，连成四个即胜"
        } else if (playerFirst) {
            "$board · 你执红先行 · 点一列落子，连成四个即胜"
        } else {
            "$board · 你执黄后行 · 点一列落子，连成四个即胜"
        }
    }

    /** 当前局面的存档键：尺寸和难度都不能少，否则换盘会读到上一张盘。 */
    private fun saveKey(): String = "board_${boardIndex}_$levelIndex"

    private fun clearAllSaves() {
        val e = sp.edit()
        for (b in sizes.indices) {
            for (l in levelNames.indices) e.remove("board_${b}_$l")
        }
        e.apply()
    }

    /**
     * 成绩存储键。
     *
     * 双人模式没有榜，但存档路径仍会走到这里 ——
     * 给它一个独立的键，而不是让 `CONNECT4_BOARDS` 越界崩溃。
     */
    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(
            GAME_ID,
            com.qr2017.game.Games.CONNECT4_BOARDS[boardIndex * aiBoardCount + levelIndex]
        )

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT
            )
        }
        for ((i, c) in sizeChips.withIndex()) {
            val on = i == boardIndex
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else Color.TRANSPARENT)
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
        if (game.plies == 0) {
            newGame()
            return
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
