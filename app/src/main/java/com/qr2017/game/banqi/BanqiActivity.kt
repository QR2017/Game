package com.qr2017.game.banqi

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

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
import com.qr2017.game.core.Prefs

/**
 * 暗棋（翻翻棋）。单机版对人机，玩家执红先行（可选后手）。
 *
 * ## 一次点击，规则层决定这是翻还是走
 *
 * 和象棋那种"先选子再选落点"不同，这里**点一下就够**：
 * 点到暗子就是翻，点到自己的明子就是选中，再点目标就走。
 * 规则层 [Banqi.legalActions] 已经把可行动作都算出来了，
 * 界面只需要把那一下翻译成 token 的动作编码。
 *
 * ## 成绩记步数
 *
 * 步数越少越好。但暗棋有运气成分（翻出来什么全看洗牌），
 * 所以成绩只在自己跟自己比时才有意义 —— 榜上照样排，不额外说明。
 */
class BanqiActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "banqi"

        /** 「双人」在第 4 档。 */
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")

    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1

    /** 玩家是不是先手（红）。 */
    private var playerFirst = true

    private lateinit var game: Banqi
    private lateinit var view: BanqiView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("banqi", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 玩家执的那一方；AI 执另一方。 */
    private val playerSide get() = if (playerFirst) Banqi.RED else Banqi.BLACK
    private val aiSide get() = if (playerFirst) Banqi.BLACK else Banqi.RED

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

        view = BanqiView(this)
        view.onTap = { idx -> onTap(idx) }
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
        val g = Banqi()
        val saved = sp.getString("board_$levelIndex", null)
        // 存档必须带着开局种子 —— 没有种子的残局无法复原暗子的摆法，
        // 所以 serialize 里带了 seed，deserialize 会一起读回来。
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            view.game = game
            view.markLast(sp.getInt("last_from", -1), sp.getInt("last_to", -1))
            syncViewMode()
            refreshLabels()
            maybeAiTurn()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Banqi(seedFor(levelIndex))
        finished = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        view.game = game
        view.clearLast()
        view.select(-1)
        view.interactive = true
        syncViewMode()
        refreshLabels()
        maybeAiTurn()
    }

    /**
     * 把「谁坐在对面」这件事同步给棋盘。
     *
     * **字要倒、和双人档无关**：暗棋的红黑子混在一整张盘上，实物上
     * 黑子朝黑方、红子朝红方，所以对面那家的字看着就是倒的。人机档同样。
     *
     * 暗棋不翻盘面（`flip` 保持 false）：4 行 8 列的宽盘、红黑又是打散摆的，
     * 转 180° 只是把同一个散乱局面再转一遍，没有「自己的半场」可归位。
     * 亮线仍然只在双人档画 —— 单人档屏幕对面没人，那只是噪音。
     */
    private fun syncViewMode() {
        view.awaySide = if (twoPlayer) Banqi.BLACK else aiSide
        view.turnSide = if (twoPlayer) game.turn else 0
    }

    /**
     * 单机版每局换一个种子，否则每盘摆法都一模一样。
     *
     * 联机版不能这样 —— 两边必须同一个种子，那边由主机下发 `s<seed>` token。
     */
    private fun seedFor(level: Int): Int = (System.nanoTime() xor (level * 0x9E3779B9L)).toInt()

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

    /**
     * 一次点击。
     *
     * - 点暗子 → 翻（规则层判定，翻完自动换手）
     * - 点自己的明子 → 选中（再点一次取消）
     * - 已有选中 + 点目标 → 走/吃
     */
    private fun onTap(idx: Int) {
        if (finished || game.isOver || !view.interactive) return
        if (!twoPlayer && game.turn != playerSide) return

        val hiddenHere = game.isHidden(idx)
        val v = game.at(idx)
        val sel = view.selected

        // 暗子：直接翻。不需要先选 —— 翻子本来就不需要"选中"这个中间态。
        if (hiddenHere) {
            if (!game.flip(idx)) {
                fx.buzz(15)
                return
            }
            view.select(-1)
            view.flash(idx)
            view.markLast(idx, idx)
            fx.buzz(8)
            refreshLabels()
            if (settle()) return
            if (!twoPlayer) maybeAiTurn()
            return
        }

        // 点自己的明子 → 选中 / 取消
        if (v != Banqi.EMPTY && Banqi.colorOf(v) == game.turn) {
            if (sel == idx) {
                view.select(-1)
                tvStatus.text = "已取消选择"
            } else {
                view.select(idx)
                tvStatus.text = "已选 ${Banqi.charOf(Banqi.rankOf(v), Banqi.colorOf(v))}，点目标格"
            }
            fx.buzz(5)
            return
        }

        // 没选中就点别处：提示
        if (sel < 0) {
            tvStatus.text = "先点一颗自己的棋子，或翻开一张暗棋"
            fx.buzz(10)
            return
        }

        // 走 / 吃
        if (!game.move(sel, idx)) {
            tvStatus.text = "这颗棋子走不到那里"
            fx.buzz(15)
            return
        }
        view.select(-1)
        view.markLast(sel, idx)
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
            val a = game.aiMove(levelIndex, aiSide)
            if (a >= 0) {
                if (game.actionIsFlip(a)) {
                    val at = a
                    game.flip(at)
                    view.flash(at)
                    view.markLast(at, at)
                } else {
                    val f = game.fromOf(a)
                    val t = game.toOf(a)
                    game.move(f, t)
                    view.markLast(f, t)
                }
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            if (settle()) return@postDelayed
            // 只在真的落下后才继续 —— 否则 AI 无路可走时轮次还在它手上，
            // 会每 60ms 空转重试
            if (a >= 0) maybeAiTurn()
        }, 60)
    }

    private fun settle(): Boolean {
        val w = game.winner
        if (w == 0) return false

        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        // 判定文案要写清是哪一方 —— 暗棋盘上棋子越来越少，只说"赢了"看不出谁
        val who = if (w == Banqi.RED) "红方" else "黑方"

        if (twoPlayer) {
            fx.beep(if (w == Banqi.RED) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle("$who 赢")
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

    private fun refreshLabels() {
        val red = game.countOf(Banqi.RED)
        val black = game.countOf(Banqi.BLACK)
        val hidden = game.hiddenCount()

        view.turnSide = if (twoPlayer) game.turn else 0
        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Banqi.RED -> "红方赢"
                game.winner == Banqi.BLACK -> "黑方赢"
                game.turn == Banqi.RED -> "◀ 轮到红方 ▶"
                else -> "◀ 轮到黑方 ▶"
            }
            tvMoves.text = "红 $red 子 · 黑 $black 子 · 暗 $hidden 张 · ${game.plies} 步"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.winner == playerSide -> "你赢了"
                game.winner == aiSide -> "AI 赢了"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            tvMoves.text =
                "你 ${game.countOf(playerSide)} 子 · AI ${game.countOf(aiSide)} 子 · 暗 $hidden 张 · ${game.plies} 步"
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best <= 0) "—" else "$best 步"}"
        }
    }

    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        // 各档存档都是按旧阵营存的，一并清掉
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
            "两人轮流 · 红先 · 点暗棋翻开，走子只能上下左右一格"
        } else if (playerFirst) {
            "你执红先行 · 点暗棋翻开，走子只能上下左右一格"
        } else {
            "你执黑后行 · 点暗棋翻开，走子只能上下左右一格"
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
        firstRow.visibility = if (twoPlayer) View.GONE else View.VISIBLE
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
