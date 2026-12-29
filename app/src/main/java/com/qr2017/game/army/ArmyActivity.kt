package com.qr2017.game.army

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity
import com.qr2017.game.core.WrapRow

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
 * 陆战棋（军棋）。
 *
 * ## 两个阶段
 *
 * 1. **布阵**：玩家把自己 25 颗子摆进己方半场。军旗必须在大本营，地雷不能放前线。
 *    摆完点「开战」。AI 那边用 [Army.setupDefault] 一键铺好。
 * 2. **对局**：两步点击走子，规则、吃子、夺旗都在 [Army] 里。
 *
 * ## 隐藏信息
 *
 * 对方的子只有阵营色，没字。交手翻明的才露出来（[Army.revealed]）。
 * 这不是没做完 —— 军棋本来就是看不到对方是什么子。
 *
 * 成绩记**步数**（越少越好），双人档不计。
 */
class ArmyActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "army"
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true

    private lateinit var game: Army
    private lateinit var view: ArmyView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private lateinit var actionBtn: TextView
    private lateinit var setupRow: WrapRow
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    /** 布阵时当前手上选中的兵种（0 表示没选）。 */
    private var pickedType = 0

    private val sp by lazy { getSharedPreferences("army", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    private val playerSide get() = if (playerFirst) Army.RED else Army.BLUE
    private val aiSide get() = if (playerFirst) Army.BLUE else Army.RED

    /**
     * 现在该谁布阵。
     *
     * 单人档永远是玩家自己那一方（AI 那半场用 [Army.setupDefault] 一键铺）。
     *
     * 双人同屏是**两个人轮流摆同一块屏**：红方先摆，摆满 25 颗自动轮到蓝方。
     * 之所以用「本方是否摆满」来推，而不是再存一个阶段变量：摆满就是不可逆的
     * （[Army.unplace] 只允许在布阵阶段撤子，而这一方摆满后玩家只会去动另一方），
     * 多一个变量就多一处能和规则层打架的地方。
     */
    private val setupSide: Int
        get() = if (twoPlayer) {
            if (game.setupComplete(Army.RED)) Army.BLUE else Army.RED
        } else {
            playerSide
        }

    /** 上一次刷新时展示的布阵方。换边要把手上的兵种清掉，否则会「拿着红方的子去点蓝方半场」。 */
    private var setupSideShown = 0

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
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(tvBest)

        view = ArmyView(this)
        view.onTap = { idx -> onTap(idx) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // 布阵抽屉：摆子时显示"手上还剩什么"
        //
        // 原来是 HorizontalScrollView + 一排，12 个兵种横向滚 —— 竖屏要滑，
        // 横屏被挤进只有 42% 宽的左栏只能露一截，而下面明明有空。
        // 改成自动换行：全部选项一眼看得到。
        setupRow = WrapRow(this).apply {
            visibility = android.view.View.GONE
            gapX = dp(6)
            gapY = dp(6)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        root.addView(
            setupRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        actionBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(12))
            isClickable = true
            setOnClickListener { onAction() }
        }
        root.addView(actionBtn)

        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), dp(10))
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
        val g = Army()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            bindGame()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Army()
        finished = false
        pickedType = 0
        setupSideShown = 0
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()

        // 玩家那半场留空等他自己摆；AI 那半场直接铺好。
        // 双人档两边都留空 —— 红方先摆、摆满轮到蓝方（见 [setupSide]）。
        if (!twoPlayer) game.setupDefault(aiSide)

        bindGame()
    }

    private fun bindGame() {
        view.game = game
        view.mySide = if (twoPlayer) Army.RED else playerSide
        // 执蓝（后手）时把自己的半场转到屏幕下方 —— 和联机后手倒置同一套规则。
        // 双人同屏不翻：两人轮流看同一块屏，翻了反而对面看不清。
        view.flip = !twoPlayer && playerSide == Army.BLUE
        // 同屏双人看不到"对方看不见自己"这件事，全明更有意义
        view.revealAll = twoPlayer
        // 棋子文字各自朝本方：对面那一家的字转 180°。
        // **和双人档无关** —— 隔着棋盘看对手的棋子，本来就是倒的；
        // 人机档 AI 那半边正立着，反而像两块棋盘拼在一起。
        // 上面那行 flip 已经把玩家固定到屏幕下方，所以对面永远是 aiSide。
        view.awaySide = if (twoPlayer) Army.BLUE else aiSide
        // 亮线才是双人档专属：单人档屏幕对面没人，画一条「该谁动」只是噪音
        view.turnSide = if (twoPlayer) game.turn else 0
        view.clearLast()
        view.select(-1)
        view.interactive = true
        refreshLabels()
        refreshSetup()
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
        if (twoPlayer || finished || game.isOver || game.inSetup) return
        if (game.turn == aiSide) aiTurn()
    }

    // ---------- 布阵 ----------

    /** 重建布阵抽屉：手上还剩哪些子。 */
    private fun refreshSetup() {
        val inSetup = game.inSetup
        setupRow.visibility = if (inSetup) android.view.View.VISIBLE else android.view.View.GONE
        actionBtn.visibility = if (inSetup) android.view.View.VISIBLE else android.view.View.GONE
        if (!inSetup) return

        val side = setupSide
        // 换边（红方摆满 → 蓝方）时手上那颗必须清掉，
        // 否则会拿着红方剩下的兵种去点蓝方半场，点了没反应还看不出为什么
        if (side != setupSideShown) {
            setupSideShown = side
            pickedType = 0
        }

        val pending = game.pendingFor(side)
        setupRow.removeAllViews()

        // 按兵种归并：一个兵种一个按钮，角标显示剩余数量
        val grouped = pending.groupingBy { it }.eachCount()
        for (t in Army.COUNTS.keys.sorted()) {
            val n = grouped[t] ?: 0
            val tv = TextView(this).apply {
                text = "${Army.shortNameOf(t)} $n"
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setTextColor(
                    Palette.p(
                        if (t == pickedType) "#16151A"
                        else if (n == 0) "#4A4856" else "#EDC22E"
                    )
                )
                setBackgroundColor(
                    Palette.p(if (t == pickedType) "#EDC22E" else "#22FFFFFF")
                )
                isClickable = n > 0
                setOnClickListener {
                    if (n == 0) return@setOnClickListener
                    pickedType = if (pickedType == t) 0 else t
                    refreshSetup()
                    refreshLabels()
                }
            }
            setupRow.addView(
                tv, ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        if (pending.isNotEmpty()) {
            actionBtn.text = "还差 ${pending.size} 颗没摆"
            actionBtn.setTextColor(Palette.p("#6E6C7A"))
        } else if (game.setupComplete(if (side == Army.RED) Army.BLUE else Army.RED)) {
            actionBtn.text = "开始对局 ›"
            actionBtn.setTextColor(Palette.p("#EDC22E"))
        } else {
            // 本方摆满、另一方才刚要开始。单人档走不到这里（AI 那半场建局就铺好了），
            // 双人档这一下是「交给对方摆」。
            actionBtn.text = if (side == Army.RED) "红方摆好 · 换蓝方 ›" else "蓝方摆好 ›"
            actionBtn.setTextColor(Palette.p("#EDC22E"))
        }
    }

    /** 布阵阶段点了一个格子。 */
    private fun onSetupTap(idx: Int) {
        val side = setupSide
        val v = game.at(idx)
        // 点自己已摆的子 → 收回
        if (v != 0 && Army.sideOf(v) == side) {
            if (game.unplace(side, idx)) {
                fx.buzz(5)
                refreshSetup()
                refreshLabels()
                view.invalidate()
            }
            return
        }
        if (pickedType == 0) {
            tvStatus.text = "先在上面选一个兵种"
            fx.buzz(10)
            return
        }
        if (game.place(side, idx, pickedType)) {
            fx.buzz(5)
            if (game.pendingFor(side).count { it == pickedType } == 0) pickedType = 0
            refreshSetup()
            refreshLabels()
            view.invalidate()
        } else {
            val why = when {
                Army.isCamp(Army.row(idx), Army.col(idx)) -> "行营里不能布子"
                Army.sideOfRow(Army.row(idx)) != side -> "只能摆在自己半场"
                pickedType == Army.FLAG -> "军旗必须放在大本营（带方框的格子）"
                pickedType == Army.MINE && Army.row(idx) == (if (side == Army.RED) 6 else 5) ->
                    "地雷不能放在最前线那一排"
                else -> "这里不能放"
            }
            tvStatus.text = why
            fx.buzz(15)
        }
    }

    // ---------- 对局 ----------

    private fun onTap(idx: Int) {
        if (finished || game.isOver || !view.interactive) return
        if (game.inSetup) {
            onSetupTap(idx)
            return
        }
        if (!twoPlayer && game.turn != playerSide) return

        val v = game.at(idx)
        val sel = view.selected

        if (v != 0 && Army.sideOf(v) == game.turn) {
            if (sel == idx) {
                view.select(-1); refreshLabels(); return
            }
            val targets = game.legalTargets(idx)
            if (targets.isEmpty()) {
                tvStatus.text = "这颗子没处可走"
                fx.buzz(15)
                return
            }
            view.select(idx)
            tvStatus.text = "已选，点落点"
            fx.buzz(5)
            return
        }

        if (sel < 0) {
            tvStatus.text = "先点一颗自己的棋子"
            fx.buzz(10)
            return
        }

        if (!game.move(sel, idx)) {
            tvStatus.text = "这步不能走"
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
                val from = m / Army.CELLS
                val to = m % Army.CELLS
                game.move(from, to)
                view.markLast(from, to)
                fx.buzz(5)
            }
            view.interactive = true
            refreshLabels()
            if (settle()) return@postDelayed
        }, 420)
    }

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        view.invalidate()
        sp.edit().remove("board_$levelIndex").apply()

        val w = game.winner
        if (twoPlayer) {
            fx.beep(if (w == Army.RED) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == Army.RED) "红方赢" else "蓝方赢")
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
                    "$steps 步夺旗" +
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
                .setMessage("军旗被夺。再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        }
        return true
    }

    private fun refreshLabels() {
        if (game.inSetup) {
            renderSetupLabels()
            return
        }
        // 双人同屏每走一步都要挪那条「该谁动」的亮线
        view.turnSide = if (twoPlayer) game.turn else 0
        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Army.RED -> "红方赢"
                game.winner == Army.BLUE -> "蓝方赢"
                game.turn == Army.RED -> "◀ 轮到红方 ▶"
                else -> "◀ 轮到蓝方 ▶"
            }
            tvMoves.text = "红 ${count(Army.RED)} 子 · 蓝 ${count(Army.BLUE)} 子 · ${game.plies} 步"
            tvBest.text = "双人同屏 · 不计成绩"
            return
        }
        tvStatus.text = when {
            game.winner == playerSide -> "你赢了"
            game.winner == aiSide -> "AI 赢了"
            game.turn == playerSide -> "轮到你"
            else -> "AI 思考中…"
        }
        tvMoves.text = "你 ${count(playerSide)} 子 · AI ${count(aiSide)} 子 · ${game.plies} 步"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 步"}"
    }

    /**
     * 布阵阶段的顶栏文案。
     *
     * 双人档要说清**现在该谁摆** —— 两个人轮流用同一块屏，屏幕上没有任何
     * 其它提示能说明换人了（边缘亮线画的是行棋方，布阵时还没有「行棋方」）。
     */
    private fun renderSetupLabels() {
        val side = setupSide
        val mine = Army.COUNTS.values.sum() - game.pendingFor(side).size
        tvStatus.text = if (!twoPlayer) {
            "布阵中"
        } else if (side == Army.RED) {
            "◀ 红方布阵 ▶"
        } else {
            "◀ 蓝方布阵 ▶"
        }
        tvMoves.text = if (!twoPlayer) {
            "已摆 $mine / 25"
        } else {
            "红 ${count(Army.RED)} 子 · 蓝 ${count(Army.BLUE)} 子"
        }
        tvBest.text = "军旗进大本营 · 地雷别放前线"
    }

    private fun count(side: Int): Int {
        var n = 0
        for (i in 0 until Army.CELLS) if (Army.sideOf(game.at(i)) == side) n++
        return n
    }

    private fun onAction() {
        if (!game.inSetup) return
        val side = setupSide
        if (!game.setupComplete(side)) {
            tvStatus.text = "还没摆满 25 颗"
            fx.buzz(12)
            return
        }
        // 双人档：红方先摆，摆满这一下只是**换手**，不是开局。
        // 蓝方也摆满之后按钮才变成「开始对局」，那时才真的开打。
        if (twoPlayer && !game.setupComplete(if (side == Army.RED) Army.BLUE else Army.RED)) {
            pickedType = 0
            refreshSetup()
            refreshLabels()
            view.invalidate()
            fx.beep(Fx.Kind.SCORE)
            return
        }
        // AI 那半场若没铺（理论上已铺），兜底。
        // **双人档绝不能走这一步**：`aiSide` 在双人档只是个占位值，
        // 真去铺一次会把对面刚摆好的阵整个抹掉，而且看上去像"点了开始棋就乱了"。
        if (!twoPlayer && !game.setupComplete(aiSide)) game.setupDefault(aiSide)
        if (!game.finishSetup()) {
            tvStatus.text = "布阵不完整"
            fx.buzz(12)
            return
        }
        pickedType = 0
        refreshSetup()
        refreshLabels()
        view.invalidate()
        fx.beep(Fx.Kind.SCORE)
        maybeAiTurn()
    }

    // ---------- 设置 ----------

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!finished && !game.isOver && !game.inSetup) {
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
        firstRow.visibility =
            if (twoPlayer) android.view.View.GONE else android.view.View.VISIBLE
        for ((i, c) in firstChips.withIndex()) {
            val on = (i == 0) == playerFirst
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else android.graphics.Color.TRANSPARENT)
        }
    }

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流 · 红先蓝后 · 夺旗即胜"
        } else if (playerFirst) {
            "你执红先行 · 摆好阵再开战"
        } else {
            "你执蓝后行 · 摆好阵再开战"
        }
    }

    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.AI_BOARDS[levelIndex])

    private fun confirmNew() {
        if (game.plies == 0 && game.inSetup) {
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
