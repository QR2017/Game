package com.qr2017.game.draughts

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
 * 西洋跳棋。玩家执红（下方），先手。
 *
 * 交互两步点击。**连跳时只锁住那一颗子**，其他子点不动 ——
 * 因为规则就是那条子必须跳完，让玩家点别的等于骗他。
 */
class DraughtsActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "draughts"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")

    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1

    /** 玩家是不是先手。双人同屏无意义 —— 两人各执一色。 */
    private var playerFirst = true

    private lateinit var game: Draughts
    private lateinit var view: DraughtsView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("draughts", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 玩家执的那一方；AI 执另一方。 */
    private val playerSide get() = if (playerFirst) Draughts.RED else Draughts.BLUE
    private val aiSide get() = if (playerFirst) Draughts.BLUE else Draughts.RED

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

        view = DraughtsView(this)
        view.onTap = { r, c -> onTap(r, c) }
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
            sp.edit().putInt("last_from", view.lastFrom).putInt("last_to", view.lastTo).apply()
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
        val g = Draughts()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.markLast(sp.getInt("last_from", -1), sp.getInt("last_to", -1))
            refreshLabels()
            maybeAiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Draughts()
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        view.game = game
        view.clearLast()
        view.select(-1)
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
        if (finished || game.isOver || !view.interactive) return
        if (r !in 0 until Draughts.N || c !in 0 until Draughts.N) return
        if (!game.playable(r, c)) return     // 浅色格不是棋盘
        if (!twoPlayer && game.turn != playerSide) return

        val idx = r * Draughts.N + c
        val v = game.at(idx)
        val sel = view.selected

        // 点自己另一颗能动的子 → 换选
        if (v != 0 && game.sideOf(v) == game.turn) {
            val movable = game.movableFrom()
            if (movable.any { it == idx }) {
                view.select(idx)
                tvStatus.text = "已选，点目标格"
                fx.buzz(5)
            } else {
                // 点到一颗动不了的子：说清楚原因，否则像卡了
                tvStatus.text = if (game.forcedFrom >= 0) {
                    "要先把这一跳走完"
                } else {
                    "有子能吃，必须吃"
                }
                fx.buzz(15)
            }
            return
        }

        if (sel < 0) {
            tvStatus.text = "先点一颗能走的棋子"
            fx.buzz(10)
            return
        }

        if (!game.move(sel, idx)) {
            tvStatus.text = "这里走不了"
            fx.buzz(15)
            return
        }

        view.markLast(sel, idx)
        fx.buzz(8)

        // 连跳没走完：选中自动跟到新位置，接着跳
        if (game.forcedFrom >= 0) {
            view.select(game.forcedFrom)
            tvStatus.text = "还能继续吃"
            refreshLabels()
            return
        }

        view.select(-1)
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
            val seq = game.aiMove(levelIndex, aiSide)
            if (seq.size >= 2) {
                // AI 的连跳要一步一落，否则跳过了中间过程玩家看不懂
                for (k in 1 until seq.size) {
                    if (!game.move(seq[k - 1], seq[k])) break
                    view.markLast(seq[k - 1], seq[k])
                }
                fx.buzz(5)
            }
            view.interactive = true
            view.select(-1)
            refreshLabels()
            if (settle()) return@postDelayed
            // 只在这一手真的落下后才继续判 —— 否则 AI 无着可走时
            // 轮次还在它手里，会每 60ms 空转重试，停不下来
            if (seq.size >= 2) maybeAiTurn()
        }, 60)
    }

    private fun settle(): Boolean {
        val w = game.winner
        if (w != 0) {
            finished = true
            view.invalidate()
            sp.edit().remove("board_$levelIndex").apply()

            if (twoPlayer) {
                fx.beep(if (w == Draughts.RED) Fx.Kind.SCORE else Fx.Kind.OVER)
                AlertDialog.Builder(this)
                    .setTitle(if (w == Draughts.RED) "红方赢" else "蓝方赢")
                    .setMessage("${game.plies} 步结束。再来一局？")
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
                        "$steps 步吃光对手" +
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

        if (game.draw) {
            finished = true
            AlertDialog.Builder(this)
                .setTitle("和棋")
                .setMessage("长时间没有吃子也没有推进，判和。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }
        return false
    }

    private fun refreshLabels() {
        // 双人同屏：状态栏按当前行棋方染色 —— 两人共用一块屏，
        // 一行小字「轮到 X」太容易看漏（用户 2026-12-15 报的问题）。
        // 颜色一翻就知道换人了，比读文字快。单人档传 null 清掉染色。
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Draughts.RED else null)

        val red = game.count(Draughts.RED)
        val blue = game.count(Draughts.BLUE)

        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Draughts.RED -> "红方赢"
                game.winner == Draughts.BLUE -> "蓝方赢"
                game.draw -> "和棋"
                game.turn == Draughts.RED -> "轮到红方"
                else -> "轮到蓝方"
            }
            tvMoves.text = "红 $red 子 · 蓝 $blue 子 · ${game.plies} 步"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.winner == playerSide -> "你赢了"
                game.winner == aiSide -> "AI 赢了"
                game.draw -> "和棋"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            tvMoves.text =
                "你 ${game.count(playerSide)} 子 · AI ${game.count(aiSide)} 子 · ${game.plies} 步"
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best <= 0) "—" else "$best 步"}"
        }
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

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流 · 红先蓝后 · 有子能吃就必须吃，连跳要走完"
        } else if (playerFirst) {
            "你执红先行 · 有子能吃就必须吃，连跳要走完"
        } else {
            "你执蓝后行 · 有子能吃就必须吃，连跳要走完"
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