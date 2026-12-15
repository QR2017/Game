package com.qr2017.game.xiangqi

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
 * 中国象棋。玩家执红（下方），先手。
 *
 * 交互两步点击：先点自己的子选中，再点目标交叉点。
 * 选中后会显示所有合法落点（绿点），可吃子的位置是红点 ——
 * 象棋的走法约束多，不给提示的话新手根本不知道该走哪儿。
 *
 * 成绩记**红方步数**，越少越好；输了不记。
 */
class XiangqiActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "xiangqi"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")

    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1

    /** 玩家是不是先手。双人同屏无意义 —— 两人各执一色。 */
    private var playerFirst = true

    private lateinit var game: Xiangqi
    private lateinit var view: XiangqiView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    private val sp by lazy { getSharedPreferences("xiangqi", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 玩家执的那一方；AI 执另一方。 */
    private val playerSide get() = if (playerFirst) Xiangqi.RED else Xiangqi.BLACK
    private val aiSide get() = if (playerFirst) Xiangqi.BLACK else Xiangqi.RED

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

        view = XiangqiView(this)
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
        val g = Xiangqi()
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
        game = Xiangqi()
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
     * 把「双人同屏」相关的开关一次性同步给规则层和棋盘。
     *
     * 三处必须一起改，漏一处就会出现「字倒了但规则还强制解将」这种半截状态：
     * - [XiangqiView.awaySide]：对面那一家的棋子文字转 180°；
     * - [XiangqiView.turnSide]：本方半场外沿的「该谁动」亮线；
     * - [Xiangqi.freeMove]：不强制解将，走坏了自己承担。
     *
     * **字要倒、和双人档无关**：隔着棋盘看对手的子就是倒的，人机也一样。
     * 只有亮线和「不强制解将」才是双人档专属 —— AI 必须走严格着法，
     * 而单人档屏幕对面没人，画一条「该谁动」的线只是噪音。
     */
    private fun syncViewMode() {
        // 单人档先把玩家换到屏幕下方：执黑（后手）时若不翻，自己的子在上半边、
        // AI 的子在下半边，再把 AI 那些倒过来，就成了「对面坐在我一头」。
        // 翻盘面的代码路径本来就在（联机后手一直用它），不是新逻辑。
        // 双人同屏不翻：两人轮流看同一块屏，翻了对面那位反而看不清。
        view.flip = !twoPlayer && !playerFirst
        // 双人同屏时坐对面的是黑方（不翻盘，黑在上）；单人档是对手 AI 那一家
        view.awaySide = if (twoPlayer) Xiangqi.BLACK else aiSide
        view.turnSide = if (twoPlayer) game.turn else 0
        game.freeMove = twoPlayer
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
        if (!twoPlayer && game.turn != playerSide) return

        val idx = r * Xiangqi.COLS + c
        val v = game.at(idx)
        val sel = view.selected

        // 点自己的子 → 换选（点两次同一颗则取消，省得选错了没法退）
        if (v != 0 && game.sideOf(v) == game.turn) {
            if (sel == idx) {
                view.select(-1)
                refreshLabels()
                return
            }
            val targets = game.targetsFrom(idx)
            if (targets.isEmpty()) {
                tvStatus.text = "这颗子没处可走"
                fx.buzz(15)
                return
            }
            view.select(idx)
            tvStatus.text = "已选 ${game.nameOf(v)}，点落点"
            fx.buzz(5)
            return
        }

        if (sel < 0) {
            tvStatus.text = "先点一颗自己的棋子"
            fx.buzz(10)
            return
        }

        if (!game.move(sel, idx)) {
            tvStatus.text = "这步棋不能走"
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
            val m = game.aiMove(levelIndex, aiSide)
            if (m >= 0) {
                game.move(m / Xiangqi.CELLS, m % Xiangqi.CELLS)
                view.markLast(m / Xiangqi.CELLS, m % Xiangqi.CELLS)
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
        if (game.draw) {
            finished = true
            view.invalidate()
            sp.edit().remove("board_$levelIndex").apply()
            AlertDialog.Builder(this)
                .setTitle("和棋")
                .setMessage("长时间没有进展，判和。")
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
        sp.edit().remove("board_$levelIndex").apply()

        if (twoPlayer) {
            fx.beep(if (w == Xiangqi.RED) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == Xiangqi.RED) "红方赢" else "黑方赢")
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
        // 双人同屏每走一步都要挪那条「该谁动」的亮线
        view.turnSide = if (twoPlayer) game.turn else 0
        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Xiangqi.RED -> "红方赢"
                game.winner == Xiangqi.BLACK -> "黑方赢"
                game.draw -> "和棋"
                game.turn == Xiangqi.RED -> "◀ 轮到红方 ▶"
                else -> "◀ 轮到黑方 ▶"
            }
            tvMoves.text = "红 ${game.count(Xiangqi.RED)} 子 · 黑 ${game.count(Xiangqi.BLACK)} 子 · ${game.plies} 步"
            tvBest.text = if (game.isInCheck(game.turn)) "被将军！（可自由应对，不强制解将）"
            else "双人同屏 · 不强制解将 · 不计成绩"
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
            "两人轮流 · 红先黑后 · 不强制解将，吃将即胜"
        } else if (playerFirst) {
            "你执红先行 · 被将死或无子可走都算输"
        } else {
            "你执黑后行 · 被将死或无子可走都算输"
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
