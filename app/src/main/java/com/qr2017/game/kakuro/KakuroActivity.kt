package com.qr2017.game.kakuro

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
import com.qr2017.game.Games
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.ThemedActivity

/**
 * 数谜。三档（6×6 / 8×8 / 10×10），各一榜，成绩记步数（越少越好）。
 *
 * 点击格子从小到大循环 1..9 → 空。每段互不相同、和等于线索即胜。
 */
class KakuroActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "kakuro"
    }

    private class Level(val name: String, val cols: Int, val rows: Int)

    private val levels = listOf(
        Level("6×6", 6, 6),
        Level("8×8", 8, 8),
        Level("10×10", 10, 10)
    )

    private var levelIndex = 0
    private lateinit var game: Kakuro
    private lateinit var view: KakuroView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("kakuro", Context.MODE_PRIVATE) }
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
        tvMoves = stat("步数 0")
        head.addView(tvMoves, weight(true))
        head.addView(textBtn("撤销") { doUndo() })
        head.addView(textBtn("清空") { game.clearAll(); refresh() })
        head.addView(textBtn("换题") { confirmNew() })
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

        view = KakuroView(this)
        view.onTap = { i -> onTap(i) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "每段填 1..9 互不相同 · 黑格右上＝横段和，左下＝竖段和"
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
        if (!solved && game.moves > 0 && !game.isWon()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    private fun restoreOrNew() {
        val lv = levels[levelIndex]
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null) {
            val seed = saved.split('|').firstOrNull()?.toIntOrNull() ?: 0
            val g = Kakuro(lv.cols, lv.rows, seed)
            if (g.deserialize(saved) && !g.isWon()) {
                game = g
                solved = false
                roundAt = System.currentTimeMillis()
                attach()
                return
            }
        }
        newGame()
    }

    /**
     * 换一道新题。已经下过手就先问一句 ——
     * 「清空」是清掉填的数字、题还是这道；「换题」是整道换掉，两者别混。
     */
    private fun confirmNew() {
        if (game.moves == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("换一道题？")
            .setMessage("当前这局的 ${game.moves} 步会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("换题") { _, _ -> newGame() }
            .show()
    }

    private fun newGame() {
        solved = false
        roundAt = System.currentTimeMillis()
        val seed = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        game = Kakuro(levels[levelIndex].cols, levels[levelIndex].rows, seed)
        sp.edit().remove("board_$levelIndex").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.invalidate()
        refresh()
    }

    private fun refresh() {
        tvMoves.text = "步数 ${game.moves}"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 步"}"
        view.invalidate()
    }

    private fun onTap(i: Int) {
        if (solved) return
        game.cycle(i)
        fx.buzz(5)
        refresh()
        if (game.isWon()) onSolved()
    }

    private fun doUndo() {
        if (solved) return
        if (game.undo()) {
            fx.buzz(8)
            refresh()
        }
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        sp.edit().remove("board_$levelIndex").apply()
        val rank = prefs.addRecord(boardKey(), game.moves, roundAt, lowerIsBetter = true)
        refresh()
        AlertDialog.Builder(this)
            .setTitle("填完了")
            .setMessage(
                "${levels[levelIndex].name} 用 ${game.moves} 步" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!solved && game.moves > 0 && !game.isWon()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
    }

    private fun boardKey(): String = Games.key(GAME_ID, Games.KAKURO_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT
            )
        }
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