package com.qr2017.game.guessnumber

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.Games
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.ThemedActivity

/**
 * 猜数字。三档（3/4/5 位），各一榜，成绩记**猜的次数**（越少越好）。
 *
 * 没有自绘棋盘 —— 这个游戏的全部交互就是「输一个数、看一行 A/B」，
 * 用一个输入框加一列历史就够，自绘反而是浪费。
 */
class GuessNumberActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "guessnumber"
    }

    private class Level(val name: String, val digits: Int)

    private val levels = listOf(
        Level("3 位", 3),
        Level("4 位", 4),
        Level("5 位", 5)
    )

    private var levelIndex = 0
    private lateinit var game: GuessNumber
    private lateinit var input: EditText
    private lateinit var historyBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var tvCount: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("guessnumber", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var solved = false
    private var roundAt = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, levels.size - 1)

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
        tvCount = stat("已猜 0 次")
        head.addView(tvCount, weight(true))
        head.addView(textBtn("新一局") { confirmNew() })
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(6))
        }
        for ((i, lv) in levels.withIndex()) {
            val c = chip(lv.name) { setLevel(i) }
            chips.add(c)
            row.addView(c, weight(i < levels.size - 1))
        }
        root.addView(row)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        root.addView(tvBest)

        // 输入区
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        input = EditText(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            setHintTextColor(Palette.p("#9A98A6"))
            textSize = 20f
            typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
            hint = "输入数字"
            setBackgroundColor(Palette.p("#2A2833"))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        inputRow.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val go = TextView(this).apply {
            text = "猜"
            setTextColor(Palette.p("#16151A"))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(12), dp(22), dp(12))
            setBackgroundColor(Palette.p("#EDC22E"))
            isClickable = true
            setOnClickListener { submit() }
        }
        inputRow.addView(go)
        root.addView(inputRow)

        // 历史
        historyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        // 这行提示必须放在**可滚动区之外、输入框下方**（2026-12-06 用户报「下面的提示根本看不见」）。
        //
        // 原来它挂在整页最底部：键盘一弹出，LinearLayout 先把固定高度的子 view 依次摆完，
        // 唯一能伸缩的历史区被压到极小，最后那个固定高度的提示就被挤出窗口 —— 而猜数字时
        // 键盘几乎常开，等于这行字从来没被看见过。放这里之后，被压缩的只有历史区。
        //
        // 颜色也从 #6E6C7A 提到 #9A98A6：前者在这个深底上只有 3.54:1，小字看不清。
        root.addView(TextView(this).apply {
            text = "A＝数字和位置都对 · B＝数字对但位置不对"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(6))
        })

        scroll = ScrollView(this).apply { addView(historyBox) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // 键盘弹出时不再加导航栏留白：键盘已经挡住了那片区域，
        // 再叠一层 padding 会把「A/B 说明」这一行往中间顶。
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomInset = if (ime.bottom > 0) 0 else bars.bottom
            v.setPadding(dp(14), dp(12) + bars.top, dp(14), dp(14) + bottomInset)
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
        if (!solved && !game.solved && game.attempts() > 0) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    private fun restoreOrNew() {
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null) {
            val seed = saved.split('|').firstOrNull()?.toIntOrNull() ?: 0
            val g = GuessNumber(levels[levelIndex].digits, seed)
            if (g.deserialize(saved) && !g.solved) {
                game = g
                solved = false
                roundAt = System.currentTimeMillis()
                attach()
                return
            }
        }
        newGame()
    }

    private fun newGame() {
        solved = false
        roundAt = System.currentTimeMillis()
        val seed = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        game = GuessNumber(levels[levelIndex].digits, seed)
        sp.edit().remove("board_$levelIndex").apply()
        input.setText("")
        attach()
    }

    private fun attach() {
        renderHistory()
        refresh()
    }

    private fun refresh() {
        tvCount.text = "已猜 ${game.attempts()} 次"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 次"}"
    }

    private fun renderHistory() {
        historyBox.removeAllViews()
        if (game.guesses.isEmpty()) {
            historyBox.addView(TextView(this).apply {
                text = "还没有猜过"
                setTextColor(Palette.p("#9A98A6"))
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, 0)
            })
            return
        }
        for ((i, g) in game.guesses.withIndex()) {
            val win = g.a == game.digits
            historyBox.addView(TextView(this).apply {
                text = "${i + 1}.  ${g.text}      ${g.a}A ${g.b}B"
                setTextColor(Palette.p(if (win) "#4CAF50" else "#F2F1F5"))
                textSize = 16f
                typeface = Typeface.MONOSPACE
                setPadding(dp(8), dp(7), dp(8), dp(7))
                setBackgroundColor(Palette.p(if (win) "#1E3A22" else "#22212A"))
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(5) })
        }
        // 新猜的一行在最下面，滚动区又常常只剩几条的高度 —— 不自动滚到底，
        // 玩家会以为「按了猜没反应」。
        if (::scroll.isInitialized) scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun submit() {
        if (solved) return
        val text = input.text.toString()
        val chk = game.check(text)
        if (chk is GuessNumber.Check.Bad) {
            fx.buzz(20)
            toast(chk.reason)
            return
        }
        val g = game.submit(text) ?: return
        input.setText("")
        fx.buzz(6)
        renderHistory()
        refresh()
        if (g.a == game.digits) onSolved()
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        sp.edit().remove("board_$levelIndex").apply()
        val rank = prefs.addRecord(boardKey(), game.attempts(), roundAt, lowerIsBetter = true)
        refresh()
        AlertDialog.Builder(this)
            .setTitle("猜中了")
            .setMessage(
                "答案是 ${game.secret.joinToString("")}，你猜了 ${game.attempts()} 次" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!solved && !game.solved && game.attempts() > 0) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
    }

    private fun boardKey(): String = Games.key(GAME_ID, Games.GUESS_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT
            )
        }
    }

    private fun confirmNew() {
        if (game.attempts() == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("换一题？")
            .setMessage("这一局猜了 ${game.attempts()} 次，换题就白费了。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("换题") { _, _ -> newGame() }
            .show()
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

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
