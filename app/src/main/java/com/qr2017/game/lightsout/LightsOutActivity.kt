package com.qr2017.game.lightsout

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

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
import com.qr2017.game.core.Prefs

/**
 * 关灯游戏。三档盘面（3×3 / 4×4 / 5×5），各一榜。
 *
 * 成绩记**步数**，越少越好。注意：这里的"步数"是玩家实际点了多少下，
 * 不是理论最少步数 —— 算理论最少要跑一遍追灯法枚举，那是出题时的事，
 * 不该在结算时算给玩家看（会变成"你比最优多点了 3 下"这种指责）。
 */
class LightsOutActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "lightsout"
    }

    private class Level(val name: String, val size: Int)

    private val levels = listOf(
        Level("3×3", 3),
        Level("4×4", 4),
        Level("5×5", 5)
    )

    private var levelIndex = 0
    private lateinit var game: LightsOut
    private lateinit var view: LightsOutView
    private lateinit var tvMoves: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("lightsout", Context.MODE_PRIVATE) }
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
        tvLeft = stat("剩 —")
        head.addView(tvMoves, weight(true))
        head.addView(tvLeft, weight(true))
        head.addView(textBtn("重打乱") { confirmNew() })
        // 玩法说明入口。放在顶栏而不是塞进弹窗菜单：
        // 玩到一半想查「这条规则到底怎么算」是最常见的时候。
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(6))
        }
        for ((i, lv) in levels.withIndex()) {
            val c = chip(lv.name) { setLevel(i) }
            chips.add(c)
            row.addView(c, weight(i < levels.size - 1, 0))
        }
        root.addView(row)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        root.addView(tvBest)

        view = LightsOutView(this)
        view.onTap = { r, c -> onTap(r, c) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点一盏灯，它和上下左右一起翻转 · 全部熄灭即胜"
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
        // 没解开才存；解开的下次是新局
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val lv = levels[levelIndex]
        val g = LightsOut(lv.size)
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.isSolved()) {
            game = g
            solved = false
            roundAt = System.currentTimeMillis()
            attach()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        solved = false
        roundAt = System.currentTimeMillis()
        val lv = levels[levelIndex]
        game = LightsOut(lv.size)
        game.scramble()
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
        tvLeft.text = "剩 ${game.remaining()}"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best <= 0) "—" else "$best 步"}"
    }

    private fun onTap(r: Int, c: Int) {
        if (solved) return
        val before = game.remaining()
        game.tap(r, c)
        view.invalidate()
        fx.buzz(6)
        refreshLabels()
        // 灯变少了往上的音，变多了不响 —— 至少给一点方向反馈
        if (game.remaining() < before && game.remaining() > 0) fx.buzz(10)
        if (game.isSolved()) onSolved()
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        sp.edit().remove("board_$levelIndex").apply()
        val rank = if (game.moves > 0)
            prefs.addRecord(boardKey(), game.moves, roundAt, lowerIsBetter = true) else 0
        refreshLabels()
        AlertDialog.Builder(this)
            .setTitle("全灭了")
            .setMessage(
                "${game.moves} 步点亮全部" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.LIGHTS_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT
            )
        }
    }

    private fun confirmNew() {
        if (game.moves == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新打乱？")
            .setMessage("当前这局 ${game.moves} 步会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重打乱") { _, _ -> newGame() }
            .show()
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

    /** 等分；gapRight 给非末项留右边距（横排等分时不能用占位 View）。 */
    private fun weight(gapRight: Boolean = false, gapPx: Int = dp(8)) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (gapRight) rightMargin = gapPx
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}