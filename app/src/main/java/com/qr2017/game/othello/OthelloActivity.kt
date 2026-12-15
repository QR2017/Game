package com.qr2017.game.othello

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
 * 黑白棋。玩家执黑先手，AI 执白。
 *
 * 成绩记**最终子数差**（我 - AI），越高越好。注意和五子棋反过来：
 * 黑白棋一局总是下满（或双方都动不了），没有"几步赢"这个口径，
 * 比的是赢多少。输了（差值 <= 0）不记成绩。
 *
 * 跳子提示很重要：黑白棋经常出现一方无子可下，
 * 不提示的话玩家会盯着棋盘等 AI，以为卡住了。
 */
class OthelloActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "othello"

        /** 「双人」在第 4 档：电脑不参与，两个真人轮流下。 */
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")

    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1

    /** 玩家是不是先手。双人同屏无意义 —— 两人各执一色。 */
    private var playerFirst = true

    private lateinit var game: Othello
    private lateinit var view: OthelloView
    private lateinit var tvStatus: TextView
    private lateinit var tvScore: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("othello", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 玩家执的那一方；AI 执另一方。 */
    private val playerSide get() = if (playerFirst) Othello.BLACK else Othello.WHITE
    private val aiSide get() = if (playerFirst) Othello.WHITE else Othello.BLACK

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
        // 玩法说明入口。放在顶栏而不是塞进弹窗菜单：
        // 玩到一半想查「这条规则到底怎么算」是最常见的时候。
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
                    // 前三档是 AI 难度，最后一个换玩法 —— 留个空隙把它们分开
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

        // 比分条：黑白子数直观摆出来，比分数字更直观
        tvScore = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(tvScore)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(6))
        }
        root.addView(tvBest)

        view = OthelloView(this)
        view.onTap = { r, c -> onTap(r, c) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvHint = TextView(this).apply {
            text = "你执黑先行 · 夹住对方棋子才会翻面"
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
        // 兜底：万一 onCreate 半路挂了，别在 onPause 里再崩一次
        if (!this::game.isInitialized) return
        if (!finished && !game.isOver) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
            sp.edit().putInt("last_r", view.lastR).putInt("last_c", view.lastC).apply()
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
        val g = Othello()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.markLast(sp.getInt("last_r", -1), sp.getInt("last_c", -1))
            refreshLabels()
            maybeAiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Othello()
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

    /** 该 AI 走就走 —— 含玩家选后手时的开局第一手。 */
    private fun maybeAiTurn() {
        if (!startGateOpen) return
        if (twoPlayer || finished || game.isOver) return
        if (game.turn == aiSide) aiTurn()
    }

    private fun onTap(r: Int, c: Int) {
        if (finished || game.isOver) return
        // 单人模式只允许玩家自己那一方落子；双人模式轮到谁就谁点
        if (!twoPlayer && game.turn != playerSide) return
        val flips = game.flips(r, c, game.turn)
        if (flips.isEmpty()) {
            // 点了个不合法的位置：不惩罚，只是提示一下，不然像卡了
            tvStatus.text = "这里夹不住子，换个位置"
            fx.buzz(15)
            return
        }
        game.place(r, c)
        view.markLast(r, c)
        view.invalidate()
        fx.buzz(8)
        refreshLabels()
        if (settle()) return
        if (!twoPlayer) {
            // 轮到我之外的一方（或我无子可下、对方要连走）→ 交给统一入口
            maybeAiTurn()
        } else if (game.lastSkipped != 0 && !game.isOver) {
            // 双人模式下如果一方无子可下被跳过，得说清楚，否则像对方卡了
            tvStatus.text = if (game.lastSkipped == Othello.BLACK) {
                "黑方无子可下，白方接着下"
            } else {
                "白方无子可下，黑方接着下"
            }
        }
    }

    private fun aiTurn() {
        if (game.isOver || finished) return
        view.interactive = false
        tvStatus.text = "AI 思考中…"
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val idx = game.aiMove(levelIndex, aiSide)
            if (idx >= 0) {
                val r = idx / game.size
                val c = idx % game.size
                game.place(r, c)
                view.markLast(r, c)
                view.invalidate()
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            if (settle()) return@postDelayed
            // 只在这一手真的落下后才继续判 —— 否则 AI 无着可走时
            // 轮次还在它手里，会每 60ms 空转重试，停不下来
            if (idx >= 0) maybeAiTurn()
        }, 60)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false

        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()
        refreshLabels()

        val b = game.count(Othello.BLACK)
        val w = game.count(Othello.WHITE)
        val win = game.winner()

        // 双人模式：两个真人下完的棋，成绩记谁头上都说不清 —— 只报结果不记分
        if (twoPlayer) {
            fx.beep(Fx.Kind.SCORE)
            AlertDialog.Builder(this)
                .setTitle(
                    when (win) {
                        Othello.BLACK -> "黑棋赢"
                        Othello.WHITE -> "白棋赢"
                        else -> "平局"
                    }
                )
                .setMessage("$b : $w。再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (win == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val diff = if (playerSide == Othello.BLACK) b - w else w - b
            val rank = prefs.addRecord(boardKey(), diff, roundAt, lowerIsBetter = false)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "$b : $w，胜 $diff 子" +
                        if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
                )
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else {
            fx.beep(if (win == aiSide) Fx.Kind.OVER else Fx.Kind.SCORE)
            AlertDialog.Builder(this)
                .setTitle(if (win == 0) "平局" else "AI 赢了")
                .setMessage("$b : $w" + if (win == 0) "" else "，这局不算成绩。")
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
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Othello.BLACK else null)

        if (twoPlayer) {
            tvStatus.text = when {
                game.isOver && game.winner() == Othello.BLACK -> "黑棋赢"
                game.isOver && game.winner() == Othello.WHITE -> "白棋赢"
                game.isOver -> "平局"
                game.turn == Othello.BLACK -> "轮到黑棋"
                else -> "轮到白棋"
            }
            // 两个人共用一台手机，成绩记谁头上都说不清，干脆不记
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.isOver && game.winner() == playerSide -> "你赢了"
                game.isOver && game.winner() == aiSide -> "AI 赢了"
                game.isOver -> "平局"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            val best = prefs.best(boardKey(), lowerIsBetter = false)
            tvBest.text = "最好赢 ${if (best == Int.MIN_VALUE || best <= 0) "—" else "$best 子"}"
        }
        tvScore.text = "● ${game.count(Othello.BLACK)}   ○ ${game.count(Othello.WHITE)}"
    }

    /** 切先手/后手：换的是「我执哪一方」，旧局面属于旧阵营，直接重开。 */
    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        // 各档存档都是按旧阵营存的，一并清掉，免得读到「我的子被对方拿着」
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

    /**
     * 底部说明文字。
     *
     * 双人模式里"你执黑先行"是错的 —— 两个人各执一色，谁先走是规则不是身份。
     */
    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流 · 黑先白后 · 夹住对方棋子才会翻面"
        } else if (playerFirst) {
            "你执黑先行 · 夹住对方棋子才会翻面"
        } else {
            "你执白后行 · 夹住对方棋子才会翻面"
        }
    }

    /**
     * 成绩存储键。
     *
     * 双人模式没有榜，但存档路径仍会走到这里 ——
     * 给它一个独立的键，而不是让 `AI_BOARDS[3]` 越界崩溃。
     */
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
