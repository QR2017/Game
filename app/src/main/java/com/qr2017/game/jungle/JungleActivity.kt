package com.qr2017.game.jungle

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
 * 斗兽棋。玩家执红（下方），先手。
 *
 * 交互是**两步点击**：先点自己的棋子选中，再点目标格。
 * 不像五子棋点一下就行 —— 斗兽棋一盘只有 8 颗子，选错了想改很常见，
 * 而且"这颗能走去哪"本身就要看高亮。
 *
 * 成绩记**红方步数**，越少越好；输了不记。
 */
class JungleActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "jungle"

        /** 「双人」在第 4 档。 */
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")

    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1

    /** 玩家是不是先手。双人同屏无意义 —— 两人各执一色。 */
    private var playerFirst = true

    private lateinit var game: Jungle
    private lateinit var view: JungleView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("jungle", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 玩家执的那一方；AI 执另一方。 */
    private val playerSide get() = if (playerFirst) Jungle.RED else Jungle.BLUE
    private val aiSide get() = if (playerFirst) Jungle.BLUE else Jungle.RED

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

        view = JungleView(this)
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
        val g = Jungle()
        val saved = sp.getString("board_$levelIndex", null)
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
        game = Jungle()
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
     * **字要倒、和双人档无关**：隔着棋盘看对手的子，本来就是倒的。
     * 人机档也一样 —— AI 那半边的字正立反而像把两张小盘拼在一起。
     *
     * 判据只认阵营、不动盘面朝向：玩家的子无论在哪一半都正立（朝自己），
     * 对面的子一律倒置（朝对面）。翻不翻盘面是另一回事，两者互不牵连。
     *
     * 亮线才是双人档专属：单人档屏幕对面没人，画一条「该谁动」只是噪音。
     */
    private fun syncViewMode() {
        // 单人档先把玩家换到屏幕下方：执蓝（后手）时若不翻，自己的兽穴在上半边、
        // AI 的在下半边，再把 AI 那些字倒过来，就成了「对面坐在我一头」。
        // 双人同屏不翻：两人轮流看同一块屏，翻了对面那位反而看不清。
        view.flip = !twoPlayer && !playerFirst
        view.awaySide = if (twoPlayer) Jungle.BLUE else aiSide
        view.turnSide = if (twoPlayer) game.turn else 0
    }

    /**
     * 两步点击：先选子，再选落点。
     *
     * 点自己另一颗子 = 改选；点空地或敌子 = 尝试走。
     */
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
        val idx = r * Jungle.COLS + c
        val v = game.at(idx)

        if (!twoPlayer && game.turn != playerSide) return

        val sel = view.selected

        // 点自己另一颗子 → 换选
        if (v != 0 && game.sideOf(v) == game.turn) {
            view.select(idx)
            tvStatus.text = "已选 ${game.nameOf(v)}，点目标格"
            fx.buzz(5)
            return
        }

        // 没选子时点别处：忽略
        if (sel < 0) {
            tvStatus.text = "先点一颗自己的棋子"
            fx.buzz(10)
            return
        }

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

        // 双人模式轮到对面，什么都不用做；单人模式蓝方是电脑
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
                game.move(m / 63, m % 63)
                view.markLast(m / 63, m % 63)
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            if (settle()) return@postDelayed
            // 只在这一手真的落下后才继续判 —— 否则 AI 无着可走时
            // 轮次还在它手里，会每 60ms 空转重试，停不下来
            if (m >= 0) maybeAiTurn()
        }, 60)
    }

    private fun settle(): Boolean {
        val w = game.winner
        if (w == 0) return false

        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        // 双人模式不记成绩：两个人共用一台手机，记谁头上都说不清
        if (twoPlayer) {
            fx.beep(if (w == Jungle.RED) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == Jungle.RED) "红方赢" else "蓝方赢")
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
                    "$steps 步拿下对手" +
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
        val red = game.pieceCount(Jungle.RED)
        val blue = game.pieceCount(Jungle.BLUE)

        view.turnSide = if (twoPlayer) game.turn else 0
        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Jungle.RED -> "红方赢"
                game.winner == Jungle.BLUE -> "蓝方赢"
                game.turn == Jungle.RED -> "◀ 轮到红方 ▶"
                else -> "◀ 轮到蓝方 ▶"
            }
            tvMoves.text = "红 $red 子 · 蓝 $blue 子 · ${game.plies} 步"
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.winner == playerSide -> "你赢了"
                game.winner == aiSide -> "AI 赢了"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            tvMoves.text =
                "你 ${game.pieceCount(playerSide)} 子 · AI ${game.pieceCount(aiSide)} 子 · ${game.plies} 步"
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
            "两人轮流 · 红先蓝后 · 鼠可下水，进对方兽穴即胜"
        } else if (playerFirst) {
            "你执红先行 · 鼠可下水，进对方兽穴即胜"
        } else {
            "你执蓝后行 · 鼠可下水，进对方兽穴即胜"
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
