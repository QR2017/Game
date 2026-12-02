package com.qr2017.game.maze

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
 * 走迷宫。三档尺寸（12×12 / 18×18 / 24×24），各一榜。
 *
 * 成绩记**步数**，越少越好。注意口径：步数是「走了多少格」，
 * 不是最短路径 —— 玩家绕路要自己承担，这正是成绩有区分度的原因。
 * 界面会给「最优 N 步」做参考，但不作为成绩。
 */
class MazeActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "maze"
    }

    private class Level(val name: String, val size: Int)

    private val levels = listOf(
        Level("12×12", 12),
        Level("18×18", 18),
        Level("24×24", 24)
    )

    private var levelIndex = 0
    private lateinit var game: Maze
    private lateinit var view: MazeView
    private lateinit var tvSteps: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvBest: TextView
    private val chips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("maze", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var won = false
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
        tvSteps = stat("步数 0")
        tvLeft = stat("最优 —")
        head.addView(tvSteps, weight(true))
        head.addView(tvLeft, weight(true))
        head.addView(textBtn("换一张") { confirmNew() })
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

        view = MazeView(this)
        view.onMoved = { onMoved() }
        view.onReached = { onReached() }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点相邻格或直接拖动 · 走到蓝点即胜"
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
        // 没到终点才存；到过终点的下次是新地图
        if (!won && game.steps > 0 && !game.atEnd) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val lv = levels[levelIndex]
        val g = Maze(lv.size)
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && g.deserialize(saved) && !g.atEnd) {
            game = g
            won = false
            roundAt = System.currentTimeMillis()
            attach()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        won = false
        roundAt = System.currentTimeMillis()
        val lv = levels[levelIndex]
        game = Maze(lv.size)
        game.generate()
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
        tvSteps.text = "步数 ${game.steps}"
        val best = game.shortestPath()
        tvLeft.text = if (best < 0) "最优 —" else "最优 $best 步"
        val record = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (record <= 0) "—" else "$record 步"}"
    }

    private fun onMoved() {
        refreshLabels()
        fx.buzz(4)
    }

    private fun onReached() {
        if (won) return
        won = true
        fx.beep(Fx.Kind.SCORE)
        sp.edit().remove("board_$levelIndex").apply()
        val rank = if (game.steps > 0)
            prefs.addRecord(boardKey(), game.steps, roundAt, lowerIsBetter = true) else 0
        refreshLabels()

        // 最优步数用来夸人："刚好最优"是这套玩法唯一的成就点
        val optimal = game.shortestPath()
        val extra = if (optimal == game.steps) "\n正好是最短路线！" else
            if (optimal > 0) "\n最短只要 $optimal 步" else ""

        AlertDialog.Builder(this)
            .setTitle("走出来了")
            .setMessage(
                "${game.steps} 步到达" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else "" +
                    extra
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("换一张") { _, _ -> newGame() }
            .show()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        if (!won && game.steps > 0 && !game.atEnd) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.MAZE_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, c) in chips.withIndex()) {
            c.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            c.setBackgroundColor(
                if (i == levelIndex) Palette.p("#332C2A33") else Color.TRANSPARENT
            )
        }
    }

    private fun confirmNew() {
        if (game.steps == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("换一张迷宫？")
            .setMessage("当前这张会丢掉（${game.steps} 步）。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("换一张") { _, _ -> newGame() }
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

    private fun weight(gapRight: Boolean = false) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (gapRight) rightMargin = dp(8)
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}