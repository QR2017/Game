package com.qr2017.game.battleship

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
 * 战舰。三档（6×6 / 8×8 / 10×10），各一榜，成绩记步数（越少越好）。
 *
 * 出题靠 seed：n 和 seed 一定，这道题就固定。存档只记 seed + 玩家标出的船格。
 */
class BattleshipActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "battleship"
    }

    private class Level(val name: String, val n: Int)

    private val levels = listOf(
        Level("6×6", 6),
        Level("8×8", 8),
        Level("10×10", 10)
    )

    private var levelIndex = 0
    private lateinit var game: Battleship
    private lateinit var view: BattleshipView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvFleet: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("battleship", Context.MODE_PRIVATE) }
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
        // 先建好控件再摆，最后才 setContentView：ThemedActivity 会包一层平板夹宽
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvMoves = stat("步数 0")
        head.addView(tvMoves, weight(true))
        head.addView(textBtn("提示") { doHint() })
        head.addView(textBtn("撤销") { doUndo() })
        head.addView(textBtn("清空") { game.clearAll(); refresh() })
        head.addView(textBtn("重开") { confirmNew() })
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

        view = BattleshipView(this)
        view.onTap = { i -> onTap(i) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvFleet = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(tvFleet)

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
            val g = Battleship(lv.n, seed)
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

    /** 换一道新题。已经下过手就先问一句。 */
    private fun confirmNew() {
        if (game.moves == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("换一道题？")
            .setMessage("当前这局的 ${game.moves} 步会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重开") { _, _ -> newGame() }
            .show()
    }

    private fun newGame() {
        solved = false
        roundAt = System.currentTimeMillis()
        val seed = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        game = Battleship(levels[levelIndex].n, seed)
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
        // 舰队要摆成什么样，直接写出来 —— 玩家不该去点「?」才知道是 3+3+2
        tvFleet.text = "要摆的船：" + game.fleet.joinToString(" + ") { "$it 格" }
        view.invalidate()
    }

    private fun onTap(i: Int) {
        if (solved) return
        game.toggle(i)
        fx.buzz(5)
        refresh()
        if (game.isWon()) onSolved()
    }

    private fun doHint() {
        if (solved) return
        val i = game.hintCell()
        if (i < 0) return
        game.toggle(i)
        fx.buzz(10)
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
            .setTitle("摆好了")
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

    private fun boardKey(): String = Games.key(GAME_ID, Games.BATTLESHIP_BOARDS[levelIndex])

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