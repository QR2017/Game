package com.qr2017.game.bridges

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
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
 * 数桥。三档尺寸（7×7 / 8×8 / 9×9），各一榜。
 *
 * 成绩记**步数**，越少越好。步数是"点了几次岛"，
 * 一次点击要么加一座桥要么减一座 —— 所以成绩的含义是
 * "用了多少次操作把这座桥连通"，而不是最终桥的总数。
 *
 * 这里**故意不做提示**：数桥的提示只能靠求解器现场算，
 * 而求解器是回溯枚举（见 [Bridges.Solver]），在手机上跑会卡。
 * 何况提示等于直接给答案，记进榜里这榜就没意义了。
 */
class BridgesActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "bridges"
    }

    private var levelIndex = 0
    /** 第几题。每档多道题，做完轮下一题。 */
    private var puzzleIndex = 0

    private lateinit var game: Bridges.Board
    private lateinit var view: BridgesView
    private lateinit var tvMoves: TextView
    private lateinit var tvPuzzle: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("bridges", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var solved = false
    /** 本局已操作次数。存档里存的也是它。 */
    private var moves = 0
    private var roundAt = System.currentTimeMillis()

    private val levels: List<List<Bridges.Puzzle>> get() = BridgesPuzzles.LEVELS
    private val puzzles: List<Bridges.Puzzle>
        get() = levels.getOrElse(levelIndex) { emptyList() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        levelIndex = sp.getInt("level", 0).coerceIn(0, levels.size - 1)
        puzzleIndex = sp.getInt("puzzle_$levelIndex", 0)
            .coerceIn(0, (puzzles.size - 1).coerceAtLeast(0))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.bg)
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvMoves = stat("步数 0")
        tvPuzzle = stat("第 1 题")
        head.addView(tvMoves, weight(true))
        head.addView(tvPuzzle, weight(true))
        head.addView(textBtn("换题") { confirmNew() })
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        for ((i, name) in BridgesPuzzles.levelNames.withIndex()) {
            val c = chip(name) { setLevel(i) }
            chips.add(c)
            row.addView(c, weight(i < BridgesPuzzles.levelNames.size - 1))
        }
        root.addView(row)

        tvBest = TextView(this).apply {
            setTextColor(Palette.accent)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(4))
        }
        root.addView(tvBest)

        view = BridgesView(this)
        view.onTap = { idx, prev -> onTap(idx, prev) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点一个岛再点另一个岛 → 连桥；同一对再点 → 双桥 → 取消"
            setTextColor(Palette.textFaint)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(10) + bars.top, dp(12), dp(12) + bars.bottom)
            insets
        }
        setContentView(root)

        restoreOrNew()
        refreshChips()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        // 没解开才存；解开的局下次是新题
        if (!solved && moves > 0) {
            sp.edit()
                .putString("board_$levelIndex", serializeWithMoves())
                .apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    // ---------- 局面 ----------

    /**
     * 存档 = 桥 + 步数。
     *
     * 步数必须一起存：只存桥的话，退出再进来 `moves` 归零，
     * 这局就能"零步通关"拿第一 —— 榜直接被作弊。
     */
    private fun serializeWithMoves(): String =
        "$moves|" + game.serialize()

    private fun restoreOrNew() {
        val list = puzzles
        if (list.isEmpty()) return
        puzzleIndex = puzzleIndex.coerceIn(0, list.size - 1)
        val b = list[puzzleIndex].newBoard()
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null) {
            val bar = saved.indexOf('|')
            val m = if (bar > 0) saved.substring(0, bar).toIntOrNull() else null
            val body = if (bar > 0) saved.substring(bar + 1) else saved
            if (m != null && b.deserialize(body) && !b.isSolved()) {
                game = b
                moves = m
                solved = false
                roundAt = System.currentTimeMillis()
                attach()
                return
            }
        }
        newGame()
    }

    private fun newGame() {
        val list = puzzles
        if (list.isEmpty()) return
        game = list[puzzleIndex.coerceIn(0, list.size - 1)].newBoard()
        moves = 0
        solved = false
        roundAt = System.currentTimeMillis()
        sp.edit().remove("board_$levelIndex").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.requestLayout()
        view.invalidate()
        refreshLabels()
    }

    private fun refreshLabels() {
        tvMoves.text = "步数 $moves"
        tvPuzzle.text = "第 ${puzzleIndex + 1}/${puzzles.size} 题"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 步"}"
    }

    /**
     * 点岛的响应。
     *
     * `prev` 是上一次选中的岛（-1 表示没有）。
     * 同两个岛之间**反复点**会 0→1→2→0 循环 ——
     * 比"长按减桥"好发现，手机上也不会误触。
     */
    private fun onTap(idx: Int, prev: Int) {
        if (solved) return

        if (prev < 0 || prev == idx) {
            // 第一次点：选中
            view.select(if (prev == idx) -1 else idx)
            fx.buzz(5)
            return
        }

        val cur = game.count(prev, idx)
        if (cur >= 2) {
            // 已经是双桥，再点一次拆掉 —— 循环回 0
            game.remove(prev, idx)
            game.remove(prev, idx)
            moves++
            fx.buzz(8)
        } else if (!game.add(prev, idx)) {
            // 加不上：不相邻 / 数字已经满了
            val reason = when {
                !game.puzzle.clearLine(prev, idx) -> "这两个岛连不上"
                game.used(prev) >= game.puzzle.islands[prev].need -> "这个岛的桥已经够了"
                else -> "那个岛的桥已经够了"
            }
            toast(reason)
            fx.buzz(15)
            view.select(idx)
            view.invalidate()
            refreshLabels()
            return
        } else {
            moves++
            fx.buzz(8)
        }

        view.select(-1)
        view.invalidate()
        refreshLabels()

        if (game.isSolved()) onSolved()
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        sp.edit().remove("board_$levelIndex").apply()
        val rank = if (moves > 0)
            prefs.addRecord(boardKey(), moves, roundAt, lowerIsBetter = true) else 0
        refreshLabels()
        AlertDialog.Builder(this)
            .setTitle("连通了")
            .setMessage(
                "$moves 步全部连通" +
                    when {
                        rank == 1 -> "（新纪录！）"
                        rank > 0 -> "（第 $rank 名）"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("下一题") { _, _ -> nextPuzzle() }
            .show()
    }

    private fun nextPuzzle() {
        val list = puzzles
        if (list.isEmpty()) return
        puzzleIndex = (puzzleIndex + 1) % list.size
        sp.edit().putInt("puzzle_$levelIndex", puzzleIndex).apply()
        newGame()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!solved && moves > 0) {
            sp.edit().putString("board_$levelIndex", serializeWithMoves()).apply()
        }
        levelIndex = i
        puzzleIndex = sp.getInt("puzzle_$levelIndex", 0)
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.BRIDGE_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(if (i == levelIndex) Palette.accent else Palette.textDim)
            c.setBackgroundColor(if (i == levelIndex) Palette.accentSoft else Color.TRANSPARENT)
        }
    }

    private fun confirmNew() {
        if (moves == 0) {
            nextPuzzle()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("换一道题？")
            .setMessage("当前这局的 $moves 步会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("换题") { _, _ -> nextPuzzle() }
            .show()
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    // ---------- 小控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.text)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(0, dp(7), 0, dp(7))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.textDim)
        textSize = 14f
        setPadding(dp(6), dp(6), dp(6), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight(gapRight: Boolean = false) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (gapRight) rightMargin = dp(6)
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
