package com.qr2017.game.gomoku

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
 * 五子棋。玩家执黑先手，AI 执白。
 *
 * 三档 AI（`Gomoku.aiMove` 的 level）：简单只看自己一眼，普通会堵，
 * 困难是深度 4 的 α-β 搜索。**每档一个榜**，因为「10 步赢简单」和
 * 「60 步赢困难」不是一个含金量。
 *
 * 成绩记**黑棋步数**，越少越好：赢得越快越强。
 * 输了不记成绩（记了会鼓励"乱冲送人头换小步数"）。
 *
 * AI 跑在主线程 —— 困难档最坏约 0.3~0.8 秒，
 * 期间把 `view.interactive` 关掉防连点。不上线程是因为
 * 棋盘状态不是线程安全的，为 0.5 秒引一套同步机制不值。
 */
class GomokuActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "gomoku"

        /**
         * 双人同屏在 `levelNames` 里的下标。
         *
         * 它不是一个 AI 难度，而是"电脑不参与"这个第四种模式。
         * 之所以塞进同一排档位而不是另做一个开关：玩的人想的就是"这局我找谁对手"，
         * 难度和对手本来就是同一个问题的两种答案。
         */
        const val TWO_PLAYER = 3
    }

    private val levelNames = listOf("简单", "普通", "困难", "双人")

    /** 黑先白后，两个真人轮流走，AI 不上场。 */
    private val twoPlayer get() = levelIndex == TWO_PLAYER

    private var levelIndex = 1

    /** 玩家是不是先手。双人同屏无意义 —— 两人各执一色。 */
    private var playerFirst = true

    private lateinit var game: Gomoku
    private lateinit var view: GomokuView
    private lateinit var tvStatus: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView
    private val chips = ArrayList<TextView>()
    private val firstChips = ArrayList<TextView>()
    private lateinit var firstRow: LinearLayout

    /** 黑棋禁手开关。默认关闭 —— 休闲玩家连出六个不该被判负。 */
    private var forbid = false
    private lateinit var forbidChip: TextView

    private val sp by lazy { getSharedPreferences("gomoku", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private val ui = Handler(Looper.getMainLooper())

    private var roundAt = System.currentTimeMillis()
    private var finished = false

    /** 玩家执的那一方；AI 执另一方。 */
    private val playerSide get() = if (playerFirst) Gomoku.BLACK else Gomoku.WHITE
    private val aiSide get() = if (playerFirst) Gomoku.WHITE else Gomoku.BLACK

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 1).coerceIn(0, levelNames.size - 1)
        playerFirst = sp.getBoolean("first", true)
        forbid = sp.getBoolean("forbid", false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
        }

        // 顶栏：返回 + 状态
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
        head.addView(
            tvStatus,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        head.addView(textBtn("重开") { confirmNew() })
        // 玩法说明入口。放在顶栏而不是塞进弹窗菜单：
        // 玩到一半想查「这条规则到底怎么算」是最常见的时候。
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        // 难度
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
                    // 四个档位挤在一行，"双人"和"困难"之间留一格空隙，
                    // 让人一眼看出前三档是难度、最后一个是另一种玩法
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

        // 禁手开关。单独一行而不是塞进难度：它和"对手是谁"无关，
        // 双人同屏也要能开，所以不能放进会隐藏的 firstRow。
        val ruleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), dp(6))
        }
        ruleRow.addView(TextView(this).apply {
            text = "规则："
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
        })
        forbidChip = chip("禁手") { setForbid(!forbid) }
        forbidChip.setPadding(dp(12), dp(6), dp(12), dp(6))
        ruleRow.addView(
            forbidChip,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(6) }
        )
        ruleRow.addView(TextView(this).apply {
            text = "（黑棋不能三三/四四/长连）"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            setPadding(dp(6), 0, 0, 0)
        })
        root.addView(ruleRow)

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

        view = GomokuView(this)
        view.onTap = { r, c -> onPlayerTap(r, c) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvHint = TextView(this).apply {
            text = "你执黑先行 · 连成五个即胜"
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
        val g = Gomoku()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isOver) {
            g.forbidBlack = forbid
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
        game = Gomoku()
        // **必须在 new 之后** —— 先赋值再 new，那个赋值作用在旧对象上，直接被扔掉
        game.forbidBlack = forbid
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

    private fun onPlayerTap(r: Int, c: Int) {
        if (finished || game.isOver) return
        // 单人模式玩家固定执黑；双人模式两边都能落子，轮到谁就谁点
        if (!twoPlayer && game.turn != playerSide) return
        if (!game.place(r, c)) {
            // **点不动要说清为什么**。禁手是唯一"看着能下却下不去"的情况，
            // 不说的话玩家会以为程序卡了，反复戳同一格。
            if (forbid && game.turn == Gomoku.BLACK) {
                val why = when (game.forbiddenAt(r, c)) {
                    Gomoku.FORBID_THREE_THREE -> "这里是三三禁手，换个点"
                    Gomoku.FORBID_FOUR_FOUR -> "这里是四四禁手，换个点"
                    Gomoku.FORBID_OVERLINE -> "这里会连成六子，长连禁手"
                    else -> null
                }
                if (why != null) {
                    tvStatus.text = why
                    fx.buzz(15)
                }
            }
            return
        }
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
        // 让"思考中"先画出来，再算 —— 否则直接算完，界面像卡了一下
        ui.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val idx = game.aiMove(levelIndex, aiSide)
            if (idx >= 0) {
                val r = idx / game.size
                val c = idx % game.size
                game.place(r, c)
                view.markLast(r, c)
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

    /** 处理终局。返回是否已经结束。 */
    private fun settle(): Boolean {
        if (game.draw) {
            finished = true
            view.invalidate()
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("和棋")
                .setMessage("棋盘满了，谁也没连成五个。")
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

        // 双人模式：两个真人下完的棋，成绩记谁头上都说不清 —— 只报结果不记分
        if (twoPlayer) {
            fx.beep(if (w == Gomoku.BLACK) Fx.Kind.SCORE else Fx.Kind.OVER)
            AlertDialog.Builder(this)
                .setTitle(if (w == Gomoku.BLACK) "黑棋赢" else "白棋赢")
                .setMessage("${game.movesOfBlack + game.movesOfWhite} 手结束。再来一局？")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("再来") { _, _ -> newGame() }
                .show()
            return true
        }

        if (w == playerSide) {
            fx.beep(Fx.Kind.SCORE)
            val steps = if (playerSide == Gomoku.BLACK) game.movesOfBlack else game.movesOfWhite
            val rank = prefs.addRecord(boardKey(), steps, roundAt, lowerIsBetter = true)
            refreshLabels()
            AlertDialog.Builder(this)
                .setTitle("你赢了")
                .setMessage(
                    "${steps} 步取胜" +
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
                .setMessage("这局不算成绩。换个思路再来？")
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
        com.qr2017.game.core.TurnBanner.paint(tvStatus, if (twoPlayer) game.turn == Gomoku.BLACK else null)

        if (twoPlayer) {
            tvStatus.text = when {
                game.winner == Gomoku.BLACK -> "黑棋赢"
                game.winner == Gomoku.WHITE -> "白棋赢"
                game.draw -> "和棋"
                game.turn == Gomoku.BLACK -> "轮到黑棋"
                else -> "轮到白棋"
            }
            tvMoves.text = "黑 ${game.movesOfBlack} 步 · 白 ${game.movesOfWhite} 步"
            // 两个人轮流用的同一台手机，成绩记在谁头上都说不清，干脆不记
            tvBest.text = "双人同屏 · 不计成绩"
        } else {
            tvStatus.text = when {
                game.winner == playerSide -> "你赢了"
                game.winner == aiSide -> "AI 赢了"
                game.draw -> "和棋"
                game.turn == playerSide -> "轮到你"
                else -> "AI 思考中…"
            }
            tvMoves.text = if (playerSide == Gomoku.BLACK) {
                "你 ${game.movesOfBlack} 步 · AI ${game.movesOfWhite} 步"
            } else {
                "你 ${game.movesOfWhite} 步 · AI ${game.movesOfBlack} 步"
            }
            val best = prefs.best(boardKey(), lowerIsBetter = true)
            tvBest.text = "最好 ${if (best == Int.MAX_VALUE || best <= 0) "—" else "$best 步"}"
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

    private fun setForbid(on: Boolean) {
        if (on == forbid) return
        forbid = on
        sp.edit().putBoolean("forbid", on).apply()
        // 开关一变就重开：旧局面是按旧规则下的，可能已经有三三/长连，
        // 继续下会出现"盘上明明有禁手却不判"的不一致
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
     * 底部说明文字跟着模式变。
     *
     * 双人模式里"你执黑先行"是错的 —— 两个人各执一色，谁先走是规则不是身份。
     * 这句错话会让人以为只有一个人能下。
     */
    private fun refreshHint() {
        tvHint.text = if (twoPlayer) {
            "两人轮流 · 黑先白后 · 连成五个即胜"
        } else if (playerFirst) {
            "你执黑先行 · 连成五个即胜"
        } else {
            "你执白后行 · 连成五个即胜"
        }
    }

    /**
     * 成绩存储键。
     *
     * 双人模式没有榜（见 [refreshLabels]），但存档路径仍会走到这里，
     * 所以给它一个独立的键而不是让 `AI_BOARDS[3]` 越界崩溃。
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
        // 禁手只管黑棋，双人同屏一样有效，所以恒显示
        if (this::forbidChip.isInitialized) {
            forbidChip.setTextColor(Palette.p(if (forbid) "#EDC22E" else "#9A98A6"))
            forbidChip.setBackgroundColor(
                if (forbid) Palette.p("#332C2A33") else Color.TRANSPARENT
            )
        }
        firstRow.visibility = if (twoPlayer) android.view.View.GONE else android.view.View.VISIBLE
        for ((i, c) in firstChips.withIndex()) {
            val on = (i == 0) == playerFirst
            c.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(if (on) Palette.p("#332C2A33") else Color.TRANSPARENT)
        }
    }

    private fun confirmNew() {
        if (game.movesOfBlack == 0 && game.movesOfWhite == 0) {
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
