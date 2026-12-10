package com.qr2017.game.ludo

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
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.ThemedActivity

/**
 * 飞行棋。三档 AI + 双人同屏 + 先手/后手可选。
 *
 * ## 单人局是「一对三」
 *
 * 真飞行棋是四个人各占一角，手机上没法四个人盯一块屏。所以单人模式是
 * 玩家执红（图上右下那角），另外三家都由 AI 走 —— 这也是手机飞行棋 App 的通行做法。
 * 三家的难度共用一个档位，不分开调（分开调等于多三个 chip，收益极小）。
 *
 * ## 掷骰与走子是两段操作
 *
 * 先按「掷骰子」，出点数之后再点要走的子。不合成一步，是因为
 * 掷 6 时可能有好几个子都能走，玩家需要看到点数才能决定 ——
 * 自动选一个会让"该走哪颗"这件事被机器代劳，那是另一种游戏。
 *
 * ## 双人同屏为什么不记成绩
 *
 * 跟其它 22 个对弈游戏一致：两人共用一台手机，记谁都说不清。
 */
class LudoActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "ludo"
        const val TWO_PLAYER = 3
        const val DICE_MS = 420L
        const val AI_MS = 380L
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1
    private var playerFirst = true

    private lateinit var game: Ludo
    private lateinit var view: LudoView
    private lateinit var tvStatus: TextView
    private lateinit var tvDice: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private lateinit var tvCount: TextView
    private lateinit var firstRow: LinearLayout
    private lateinit var btnRoll: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("ludo", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false
    private var rolling = false
    private var animToken = 0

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
            setPadding(dp(14), 0, dp(14), dp(4))
        }
        for ((i, name) in levelNames.withIndex()) {
            val c = chip(name) { setLevel(i) }
            chips.add(c)
            row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(row)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), dp(4))
        }
        firstRow = row2
        row2.addView(TextView(this).apply {
            text = "我先走："
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
        })
        for ((i, label) in listOf("是", "否").withIndex()) {
            val c = chip(label) { setFirst(i == 0) }
            firstChips.add(c)
            row2.addView(c, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(4); rightMargin = dp(4) })
        }
        root.addView(row2)

        view = LudoView(this)
        view.onPick = { t -> onPick(t) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(6), dp(14), dp(6))
        }
        tvDice = TextView(this).apply {
            text = "🎲"
            textSize = 26f
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(14), 0)
        }
        bar.addView(tvDice)
        btnRoll = TextView(this).apply {
            text = "掷骰子"
            setTextColor(Palette.p("#16151A"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(10), dp(18), dp(10))
            setBackgroundColor(Palette.p("#EDC22E"))
            isClickable = true
            setOnClickListener { startRoll() }
        }
        bar.addView(btnRoll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, 0, 0)
        }
        bar.addView(tvBest)
        root.addView(bar)

        tvCount = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(2), dp(8), 0)
        }
        root.addView(tvCount)

        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), dp(10))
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
        if (!game.isOver && game.turns.sum() > 0) {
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
        val g = Ludo(twoPlayer)
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            game = g
            finished = false
            roundAt = System.currentTimeMillis()
            bindGame(openGate = true)
            refreshLabels()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        game = Ludo(twoPlayer)
        finished = false
        rolling = false
        animToken++
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        // 后手：开局第一个掷骰的是 AI 而不是玩家 —— 直接指定起始座位，
        // 不要「先掷一次再换人」那种假动作（会凭空吃掉一颗 6 的连击计数）。
        game.newGame(if (!twoPlayer && !playerFirst) game.seats[1] else game.seats[0])
        bindGame(openGate = false)
        closeStartGate()
        refreshLabels()
    }

    private fun bindGame(openGate: Boolean) {
        view.game = game
        view.seat = 0
        view.movable = emptySet()
        view.interactive = openGate
        if (openGate) {
            // openStartGate 在已经开着时会直接返回（不回调 onStartGateChanged），
            // 切档位回来就会没人替 AI 掷骰 —— 这里显式补一次"该谁动"。
            if (!startGateOpen) openStartGate() else afterTurnSettled()
        }
    }

    override fun onStartGateChanged(started: Boolean) {
        if (!this::game.isInitialized) return
        view.interactive = started && !game.isOver
        refreshLabels()
        if (started) afterTurnSettled()
    }

    // ---------- 掷骰 ----------

    private fun startRoll() {
        if (!startGateOpen || finished || game.isOver || rolling) return
        if (game.awaitingMove) return
        if (!myTurn() && !twoPlayer) return
        rolling = true
        animToken++
        val myToken = animToken
        btnRoll.isEnabled = false

        // 骰子滚动动画：转几帧再定值。纯装饰，但它决定了「掷骰」有没有手感。
        var k = 0
        val anim = object : Runnable {
            override fun run() {
                if (myToken != animToken || isFinishing) return
                if (k < 6) {
                    tvDice.text = faces[(k * 3 + animToken) % 6]
                    k++
                    ui.postDelayed(this, DICE_MS / 7)
                } else {
                    doRoll()
                }
            }
        }
        ui.post(anim)
    }

    private fun doRoll() {
        rolling = false
        val r = game.roll()
        val rolled = game.lastRolled
        tvDice.text = faces[(rolled - 1).coerceIn(0, 5)]
        if (rolled > 0) fx.buzz(6)
        when (r) {
            2 -> {
                toastHint("连掷三个 6，这一轮作废")
                fx.beep(Fx.Kind.OVER)
            }
            1 -> {
                toastHint(if (game.dice == 0) "没有可走的子，跳过" else "跳过")
            }
        }
        refreshLabels()
        if (r == 0) {
            // 进入选子阶段：单人模式下如果是 AI 的回合（双人模式不会走到这）
            if (!twoPlayer && game.turn != 0) {
                ui.postDelayed({ aiPick() }, AI_MS)
            }
        } else {
            afterTurnSettled()
        }
    }

    private fun myTurn() = game.turn == 0

    private fun onPick(t: Int) {
        if (!startGateOpen || finished || game.isOver) return
        if (!twoPlayer && !myTurn()) return
        val res = game.play(t) ?: run { fx.buzz(3); return }
        afterPlay(res)
    }

    private fun aiPick() {
        if (finished || game.isOver || isFinishing) return
        if (game.turn == 0) return
        val mv = game.aiMove(levelIndex, game.turn) ?: run {
            // 理论上不会发生（roll 已经过滤无子可走），保险起见换人
            refreshLabels()
            return
        }
        val res = game.play(mv.token) ?: return
        afterPlay(res)
    }

    private fun afterPlay(res: Ludo.PlayResult) {
        view.movable = emptySet()
        view.seat = if (twoPlayer) game.turn else 0
        view.invalidate()
        if (!twoPlayer) fx.buzz(if (res.capturedSeat >= 0) 14 else 8)
        if (res.flew) {
            toastHint("✈️ 上飞机！直飞 24 格")
            fx.beep(Fx.Kind.SCORE)
        } else if (res.jumped && res.capturedSeat < 0) {
            toastHint("踩到自己颜色，跳到下一个同色格")
        }
        if (res.capturedSeat >= 0) {
            val who = seatName(res.capturedSeat)
            toastHint("吃掉$who 一颗子，再掷一次")
            fx.beep(Fx.Kind.SCORE)
        }
        refreshLabels()
        if (settle()) return
        afterTurnSettled()
    }

    /** 每次「这一手彻底结束」之后调用：决定是继续掷骰、等 AI、还是等玩家选子。 */
    private fun afterTurnSettled() {
        if (!startGateOpen || finished || game.isOver) return
        view.movable = emptySet()
        if (game.awaitingMove) {
            view.seat = if (twoPlayer) game.turn else 0
            // 等选子
            if (!twoPlayer && game.turn != 0) {
                ui.postDelayed({ aiPick() }, AI_MS)
            } else {
                view.movable = game.legalMoves(game.turn, game.dice).map { it.token }.toSet()
                view.interactive = true
                view.invalidate()
                btnRoll.isEnabled = false
            }
            refreshLabels()
            return
        }
        view.interactive = startGateOpen
        if (!twoPlayer && game.turn != 0) {
            btnRoll.isEnabled = false
            refreshLabels()
            ui.postDelayed({ aiRoll() }, AI_MS)
        } else {
            btnRoll.isEnabled = true
            refreshLabels()
        }
    }

    private fun aiRoll() {
        if (finished || game.isOver || isFinishing || !startGateOpen) return
        if (game.turn == 0 || game.awaitingMove) return
        rolling = true
        animToken++
        val myToken = animToken
        val v = game.rng.nextInt(6) + 1
        var k = 0
        val anim = object : Runnable {
            override fun run() {
                if (myToken != animToken || isFinishing) return
                if (k < 4) {
                    tvDice.text = faces[(k * 5 + myToken) % 6]
                    k++
                    ui.postDelayed(this, 45)
                } else {
                    rolling = false
                    val r = game.roll(v)
                    tvDice.text = faces[(v - 1).coerceIn(0, 5)]
                    refreshLabels()
                    if (r == 0) ui.postDelayed({ aiPick() }, AI_MS) else afterTurnSettled()
                }
            }
        }
        ui.post(anim)
    }

    // ---------- 结算 ----------

    private fun settle(): Boolean {
        if (!game.isOver) return false
        finished = true
        view.movable = emptySet()
        view.invalidate()
        btnRoll.isEnabled = false
        sp.edit().remove("board_$levelIndex").apply()
        val w = game.winner

        if (twoPlayer) {
            AlertDialog.Builder(this)
                .setTitle(seatName(w) + "获胜")
                .setMessage("四颗子全部到家。\n双人同屏 · 不计成绩")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (w == 0) {
            fx.beep(Fx.Kind.SCORE)
            val used = game.turns[0]
            val rank = prefs.addRecord(boardKey(), used, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "掷了 $used 次骰子拿下" +
                        if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
                )
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        } else {
            fx.beep(Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(seatName(w) + "先到家")
                .setMessage("这局不算成绩。换个打法再来？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
        }
        return true
    }

    /**
     * 座位名。**颜色必须和 LudoView.SEAT / BASE_ORIGIN 一致**：
     * 0 红（右下）/ 1 黄（左上）/ 2 蓝（右上）/ 3 绿（左下）。
     */
    private fun seatName(seat: Int): String = when (seat) {
        0 -> if (twoPlayer) "红方" else "你"
        1 -> if (twoPlayer) "黄方" else "黄方 AI"
        2 -> "蓝方 AI"
        3 -> "绿方 AI"
        else -> "对手"
    }

    // ---------- 界面 ----------

    private fun refreshLabels() {
        if (game.isOver) {
            tvStatus.text = seatName(game.winner) + "获胜"
        } else if (!startGateOpen) {
            tvStatus.text = "准备开局"
        } else if (game.awaitingMove) {
            tvStatus.text = if (twoPlayer) "${seatName(game.turn)}：选一颗子"
            else if (game.turn == 0) "选一颗子走 ${game.dice} 步"
            else "AI 走子中…"
        } else {
            tvStatus.text = if (twoPlayer) "轮到${seatName(game.turn)}"
            else if (game.turn == 0) "轮到你，掷骰子"
            else "AI 掷骰中…"
        }

        // 每家到家数，一眼看进度
        val sb = StringBuilder()
        for (s in game.seats) {
            if (sb.isNotEmpty()) sb.append("   ")
            sb.append(seatShort(s)).append(" ").append(game.finishedCount(s)).append("/4")
        }
        tvCount.text = sb.toString()

        tvBest.text = if (twoPlayer) "双人 · 不计成绩" else {
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            "最好 ${if (best == Int.MAX_VALUE || best <= 0) "—" else "$best 次"}"
        }
        btnRoll.isEnabled = startGateOpen && !game.isOver && !game.awaitingMove && !rolling &&
            (twoPlayer || game.turn == 0)
        // 不能掷的时候按钮明显变暗 —— 只靠点击无反应玩家会以为卡住了
        btnRoll.alpha = if (btnRoll.isEnabled) 1f else 0.42f
    }

    private fun seatShort(s: Int) = when (s) {
        0 -> "红"
        1 -> "黄"
        2 -> "蓝"
        else -> "绿"
    }

    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "掷 6 起飞 · 踩同色格跳到下一同色格 · ✈ 直飞 24 格 · 撞子整叠回家"
        } else {
            "你执红 · 掷 6 起飞 · 踩同色格往前跳 · ✈ 直飞 24 格 · 撞子回家"
        }
    }

    private fun toastHint(msg: String) {
        tvHint.text = msg
        ui.postDelayed({ if (!isFinishing) refreshHint() }, 2200)
    }

    private fun boardKey(): String =
        if (twoPlayer) "$GAME_ID/2p"
        else com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.AI_BOARDS[levelIndex])

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!game.isOver && game.turns.sum() > 0) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        animToken++
        refreshHint()
        restoreOrNew()
        refreshChips()
    }

    private fun setFirst(first: Boolean) {
        if (first == playerFirst) return
        playerFirst = first
        sp.edit().putBoolean("first", first).apply()
        // 换先后手要清掉所有档位的存档：旧局面的「轮到谁」属于旧设定
        for (i in levelNames.indices) sp.edit().remove("board_$i").apply()
        newGame()
        refreshChips()
    }

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
        firstRow.visibility = if (twoPlayer) View.GONE else View.VISIBLE
        for ((i, c) in firstChips.withIndex()) {
            val on = (i == 0) == playerFirst
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
    }

    private fun confirmNew() {
        if (game.turns.sum() == 0) { newGame(); return }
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
        setPadding(dp(12), dp(6), dp(12), dp(6))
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

    private val faces = arrayOf("⚀", "⚁", "⚂", "⚃", "⚄", "⚅")
}
