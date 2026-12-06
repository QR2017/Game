package com.qr2017.game.slither

import android.content.Context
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
import com.qr2017.game.Games
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ThemedActivity

/**
 * 数回。
 *
 * 三档盘面（5×5 / 7×7 / 9×9），各一榜。成绩记**用时**，越短越好。
 *
 * 题目是离线生成、写死进包体的（见 [SlitherlinkPuzzles]）：
 * 数回的多解题是废题，必须每道都枚举验证过唯一解，运行时算不起。
 *
 * 存档键带题号 —— 同一档里 10 道题各自独立，跳到下一题不能把上一题的线带过去。
 */
class SlitherlinkActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "slither"
    }

    private class Level(val name: String)

    private val levels = SlitherlinkPuzzles.levelNames.map { Level(it) }

    private var levelIndex = 0
    private var puzzleIndex = 0
    private lateinit var game: Slitherlink
    private lateinit var view: SlitherlinkView
    private lateinit var tvMoves: TextView
    private lateinit var tvTime: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHintRow: LinearLayout
    private lateinit var tvHint: TextView
    private lateinit var tvHintBtn: TextView
    private var hintOn = false
    private var hintsUsed = 0
    private lateinit var tvPuzzle: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("slither", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var solved = false
    private var startAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, levels.size - 1)
        puzzleIndex = sp.getInt("puzzle_$levelIndex", 0)
            .coerceIn(0, SlitherlinkPuzzles.LEVELS[levelIndex].size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvMoves = stat("步数 0")
        head.addView(tvMoves, weight(true))
        head.addView(textBtn("悔棋") { undo() })
        head.addView(textBtn("清空") { confirmClear() })
        head.addView(textBtn("换题") { confirmNew() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(2))
        }
        for ((i, lv) in levels.withIndex()) {
            val c = chip(lv.name) { setLevel(i) }
            chips.add(c)
            row.addView(c, weight(i < levels.size - 1, 0))
        }
        root.addView(row)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(4))
        }
        tvPuzzle = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
        }
        tvTime = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
        }
        row2.addView(tvPuzzle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(tvTime, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(tvBest)
        root.addView(row2)

        // ---------- 提示 ----------
        //
        // 数回的提示**不需要后台搜索**：答案环本来就随题带着，
        // 只要扫一遍「哪条边画错了 / 哪条该画」，是 O(边数) 的活。
        // 所以这里同步算，不引线程池 —— 为了几十次比较开一个线程，
        // 换来的只是多一处可能写错的异步状态。
        tvHintRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(2))
        }
        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#00C2D1"))
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
        }
        tvHintRow.addView(tvHint, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tvHintBtn = TextView(this).apply {
            text = "提示"
            setTextColor(Palette.p("#EDC22E"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(4), dp(12), dp(4))
            isClickable = true
            setOnClickListener {
                if (hintOn) {
                    hintOn = false
                    text = "提示"
                    clearHint()
                } else {
                    hintOn = true
                    text = "收起"
                    showHint()
                }
            }
        }
        tvHintRow.addView(tvHintBtn)
        // **不能把整行 GONE**：按钮就在这一行里，行藏起来玩家再也点不到提示。
        // 只留空文案，按钮常驻。
        root.addView(tvHintRow)

        view = SlitherlinkView(this)
        view.onEdge = { i -> tapEdge(i) }
        view.onMark = { i -> markEdge(i) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点格线画线 · 长按打叉标记 · 数字 = 这格边的线数"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(14), dp(12) + bars.top, dp(14), dp(14) + bars.bottom)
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
        val k = boardSpKey()
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit()
                .putString(k, game.serialize())
                .putLong("${k}_spent", System.currentTimeMillis() - startAt)
                .apply()
        } else {
            sp.edit().remove(k).remove("${k}_spent").apply()
        }
    }

    // ---------- 局面 ----------

    private fun boardSpKey(): String = "board_${levelIndex}_$puzzleIndex"

    private fun restoreOrNew() {
        val k = boardSpKey()
        val saved = sp.getString(k, null)
        val puzzle = SlitherlinkPuzzles.LEVELS[levelIndex][puzzleIndex]
        val g = Slitherlink(puzzle.w, puzzle.h, puzzle)

        if (saved != null && g.deserialize(saved) && !g.isSolved()) {
            game = g
            val spent = sp.getLong("${k}_spent", 0L)
            startAt = System.currentTimeMillis() - spent
            solved = false
            attach()
            return
        }
        newGame()
    }


    /**
     * 闸门开合。用时就是成绩 —— 但「读规则、挑档位」那段是界面造成的，
     * 不该算进成绩。新局（还没走过一步）在这里重新起算；残局保持原起点。
     */
    override fun onStartGateChanged(started: Boolean) {
        if (!started) return
        if (!this::game.isInitialized) return
        if (game.moves == 0) startAt = System.currentTimeMillis()
    }

    private fun newGame() {
        val puzzle = SlitherlinkPuzzles.LEVELS[levelIndex][puzzleIndex]
        game = Slitherlink(puzzle.w, puzzle.h, puzzle)
        solved = false
        startAt = System.currentTimeMillis()
        sp.edit().remove(boardSpKey()).remove("${boardSpKey()}_spent").apply()
        attach()
        hintOn = false
        hintsUsed = 0
        clearHint()
        if (::tvHintBtn.isInitialized) tvHintBtn.text = "提示"
    }

    private fun attach() {
        view.game = game
        view.requestLayout()
        view.invalidate()
        refreshLabels()
    }

    private fun elapsedSec(): Int =
        ((System.currentTimeMillis() - startAt) / 1000L).toInt().coerceAtLeast(0)

    private fun refreshLabels() {
        tvMoves.text = "步数 ${game.moves}"
        tvTime.text = "用时 ${elapsedSec()} 秒"
        tvPuzzle.text =
            "第 ${puzzleIndex + 1}/${SlitherlinkPuzzles.LEVELS[levelIndex].size} 题"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最快 ${if (best <= 0) "—" else "$best 秒"}"
    }

    private fun tapEdge(i: Int) {
        if (solved) return
        if (!game.cycle(i)) return
        view.invalidate()
        fx.buzz(4)
        refreshLabels()
        // 提示开着就跟着刷新：玩家刚改的这条边可能正是提示说的那条
        if (hintOn) showHint()
        if (game.isSolved()) onSolved()
    }

    private fun markEdge(i: Int) {
        if (solved) return
        if (!game.mark(i)) return
        view.invalidate()
        fx.buzz(4)
        refreshLabels()
        if (hintOn) showHint()
        if (game.isSolved()) onSolved()
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        val k = boardSpKey()
        sp.edit().remove(k).remove("${k}_spent").apply()

        val secs = elapsedSec().coerceAtLeast(1)
        // 用了提示就不上榜：这个榜比「自己推出来要几秒」，
        // 提示过的那几局混进去，榜就没有意义了。
        val clean = hintsUsed == 0
        val rank =
            if (clean) prefs.addRecord(boardKey(), secs, startAt, lowerIsBetter = true) else 0
        refreshLabels()

        AlertDialog.Builder(this)
            .setTitle("闭合了")
            .setMessage(
                "${game.moves} 步，用时 $secs 秒" +
                    when {
                        !clean -> "\n（用过 ${hintsUsed} 次提示，这局不计成绩）"
                        rank == 1 -> "\n（新纪录！）"
                        rank > 0 -> "\n（第 $rank 名）"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("下一题") { _, _ -> nextPuzzle() }
            .show()
    }

    /** 换一道新题。已经下过手就先问一句。 */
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

    private fun nextPuzzle() {
        val list = SlitherlinkPuzzles.LEVELS[levelIndex]
        puzzleIndex = (puzzleIndex + 1) % list.size
        sp.edit().putInt("puzzle_$levelIndex", puzzleIndex).apply()
        newGame()
        refreshChips()
    }

    private fun undo() {
        if (solved) return
        if (!game.undo()) {
            fx.buzz(4)
            return
        }
        view.invalidate()
        refreshLabels()
        if (hintOn) showHint()
    }

    private fun confirmClear() {
        if (game.moves == 0) return
        AlertDialog.Builder(this)
            .setTitle("清空重画？")
            .setMessage("当前这局的线会全部清掉。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("清空") { _, _ ->
                game.clearAll()
                view.invalidate()
                refreshLabels()
                if (hintOn) showHint()
            }
            .show()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        saveCurrent()
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        puzzleIndex = sp.getInt("puzzle_$i", 0)
            .coerceIn(0, SlitherlinkPuzzles.LEVELS[i].size - 1)
        restoreOrNew()
        refreshChips()
    }

    private fun saveCurrent() {
        if (!this::game.isInitialized) return
        if (solved || game.moves == 0) return
        val k = boardSpKey()
        sp.edit()
            .putString(k, game.serialize())
            .putLong("${k}_spent", System.currentTimeMillis() - startAt)
            .apply()
    }

    // ---------- 提示 ----------

    /** 只清图形和文案，不做判断（0.2.39 华容道踩过「先置 false 再清导致文字残留」）。 */
    private fun clearHint() {
        view.hintEdge = -1
        view.hintWrong = false
        view.invalidate()
        if (::tvHint.isInitialized) tvHint.text = ""
    }

    /**
     * 同步算并显示提示。
     *
     * 答案环随题带着（`SlitherlinkPuzzles` 每题第 4 个参数，出题器验过唯一解），
     * 所以这里不搜索、只对照，可以在主线程做完。
     */
    private fun showHint() {
        if (solved) { clearHint(); return }

        when (val h = game.hint()) {
            is Slitherlink.Hint.Draw -> {
                hintsUsed++
                view.hintEdge = h.edge
                view.hintWrong = false
                view.invalidate()
                tvHint.text = "把高亮这条边画上线"
            }
            is Slitherlink.Hint.Wrong -> {
                hintsUsed++
                view.hintEdge = h.edge
                view.hintWrong = true
                view.invalidate()
                tvHint.text = "高亮这条画错了，该擦掉"
            }
            Slitherlink.Hint.Done -> {
                clearHint()
                tvHint.text = "已经闭合了"
            }
            Slitherlink.Hint.Unavailable -> {
                clearHint()
                tvHint.text = "这道题没带答案，给不了提示"
            }
        }
    }

    private fun boardKey(): String =
        Games.key(GAME_ID, Games.SLITHER_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.accentSoft else android.graphics.Color.TRANSPARENT
            )
        }
    }

    // ---------- 小控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(8))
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

    private fun weight(gapRight: Boolean = false, gapPx: Int = dp(8)) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (gapRight) rightMargin = gapPx
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
