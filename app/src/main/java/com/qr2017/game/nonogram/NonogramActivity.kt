package com.qr2017.game.nonogram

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
 * 数织。三档尺寸（5×5 / 10×10 / 15×15），各一榜。
 *
 * 成绩记**步数**，越少越好。步数是"改了多少次格子"，
 * 拖动刷一片按格子数计 —— 不然一直拖的人反而比一格一格点的人成绩好。
 */
class NonogramActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "nonogram"
    }

    private class Level(val name: String, val size: Int)

    private val levels = listOf(
        Level("5×5", 5),
        Level("10×10", 10),
        Level("15×15", 15)
    )

    private var levelIndex = 0
    /** 第几题（每档有多道题，做完了轮下一题）。 */
    private var puzzleIndex = 0
    private lateinit var game: Nonogram
    private lateinit var view: NonogramView
    private lateinit var tvMoves: TextView
    private lateinit var tvPuzzle: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("nonogram", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var solved = false
    private var roundAt = System.currentTimeMillis()
    /** 这一局用过提示。用过的局不进榜，换题/换档重置。 */
    private var hinted = false

    private val puzzles: List<Puzzle>
        get() = NonogramPuzzles.BY_SIZE[levels[levelIndex].size] ?: emptyList()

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
        head.addView(tvMoves, weight())
        head.addView(tvPuzzle, weight())
        head.addView(textBtn("提示") { showHint() })
        head.addView(textBtn("换题") { confirmNew() })
        // 玩法说明入口。放在顶栏而不是塞进弹窗菜单：
        // 玩到一半想查「这条规则到底怎么算」是最常见的时候。
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        for ((i, lv) in levels.withIndex()) {
            val c = chip(lv.name) { setLevel(i) }
            chips.add(c)
            row.addView(c, weight(i < levels.size - 1))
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

        view = NonogramView(this)
        view.onChanged = { refreshLabels() }
        view.onSolved = { onSolved() }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点一下涂黑，再点打叉，长按拖动刷一片"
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

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        // 没解开才存；解开的下次是新题
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val list = puzzles
        if (list.isEmpty()) return
        puzzleIndex = puzzleIndex.coerceIn(0, list.size - 1)
        val g = Nonogram(list[puzzleIndex])
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isSolved()) {
            game = g
            solved = false
            // 提示状态不进存档：退出再进来等于重开一局，
            // 那这局记不记分就该重新判 —— 宁可少记也别把提示局记进去
            hinted = false
            roundAt = System.currentTimeMillis()
            attach()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        solved = false
        hinted = false
        roundAt = System.currentTimeMillis()
        val list = puzzles
        if (list.isEmpty()) return
        game = Nonogram(list[puzzleIndex.coerceIn(0, list.size - 1)])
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
        tvMoves.text = "步数 ${game.moves}"
        tvPuzzle.text = "第 ${puzzleIndex + 1}/${puzzles.size} 题"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 步"}"
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        sp.edit().remove("board_$levelIndex").apply()
        // 用过提示的这局不进榜 —— 提示是直接报答案，
        // 记进榜等于"点 N 下就能拿第一"，榜就没意义了。
        val rank = if (game.moves > 0 && !hinted)
            prefs.addRecord(boardKey(), game.moves, roundAt, lowerIsBetter = true) else 0
        refreshLabels()
        AlertDialog.Builder(this)
            .setTitle("解开了")
            .setMessage(
                "${game.moves} 步涂完" +
                    when {
                        hinted -> "（用过提示，本局不计成绩）"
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

    /** 提示：直接按答案点亮一格。用了提示的这局不进榜 —— 不然成绩没意义。 */
    private fun showHint() {
        if (solved) return
        val h = game.hint() ?: run {
            toast("没有可提示的了")
            return
        }
        game.set(h.first, h.second, Nonogram.FILLED)
        view.invalidate()
        refreshLabels()
        fx.buzz(10)
        toast("已按答案点亮一格（本局不计成绩）")
        hinted = true
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        puzzleIndex = sp.getInt("puzzle_$levelIndex", 0)
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.NONOGRAM_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(if (i == levelIndex) Palette.accent else Palette.textDim)
            c.setBackgroundColor(if (i == levelIndex) Palette.accentSoft else Color.TRANSPARENT)
        }
    }

    private fun confirmNew() {
        if (game.moves == 0) {
            nextPuzzle()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("换一道题？")
            .setMessage("当前这局的 ${game.moves} 步会清空。")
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
