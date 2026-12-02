package com.qr2017.game.puzzle15

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 数字华容道。
 *
 * 三档盘面（3×3 / 4×4 / 5×5），各记各的榜。
 * 成绩用「步数」—— 这是纯推理，计时只会逼人乱点。
 *
 * 打乱之后**不用从头开始**：退出再进来接着推。
 * 但已经解开的盘面不存，下次进来是新局。
 */
class Puzzle15Activity : AppCompatActivity() {

    private companion object {
        const val GAME_ID = "puzzle15"
    }

    private class Level(val name: String, val size: Int)

    private val levels = listOf(
        Level("3×3", 3),
        Level("4×4", 4),
        Level("5×5", 5)
    )

    private var levelIndex = 0
    private lateinit var game: Puzzle15
    private lateinit var view: Puzzle15View
    private lateinit var tvMoves: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvBest: TextView
    private val levelChips = ArrayList<TextView>()

    private val sp by lazy { getSharedPreferences("puzzle15", Context.MODE_PRIVATE) }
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
            setBackgroundColor(Color.parseColor("#16151A"))
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        // ---------- 顶栏 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvMoves = stat("步数 0")
        tvLeft = stat("差 —")
        header.addView(tvMoves, weight())
        header.addView(tvLeft, weight())
        header.addView(restartBtn())
        root.addView(header)

        // ---------- 难度 + 最好成绩 ----------
        val levelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        for ((i, lv) in levels.withIndex()) {
            val chip = chip(lv.name) { setLevel(i) }
            levelChips.add(chip)
            // 间距用右边距，不要往行里塞空 View ——
            // addView 只收 View，塞 LayoutParams 是编译错误
            levelRow.addView(chip, weight(i < levels.size - 1))
        }
        root.addView(levelRow)

        tvBest = TextView(this).apply {
            setTextColor(Color.parseColor("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        root.addView(tvBest)

        // ---------- 棋盘 ----------
        view = Puzzle15View(this)
        view.onMoved = { onMoved() }
        view.onSolved = { onSolved() }
        val holder = FrameLayout(this).apply { foregroundGravity = Gravity.CENTER }
        holder.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )
        root.addView(
            holder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点空格旁边的块 · 或者往空格方向拖"
            setTextColor(Color.parseColor("#6E6C7A"))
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
        // 没解开的盘才存。已解开的下次该是新局。
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val lv = levels[levelIndex]
        val g = Puzzle15(lv.size)
        val saved = sp.getString("board_$levelIndex", null)
        // deserialize 会自己判可解；判不过就保持原盘（已解态），下面再打乱
        if (saved != null && g.deserialize(saved) && !g.isSolved()) {
            game = g
            solved = false
            roundAt = System.currentTimeMillis()
        } else {
            newGame()
            return
        }
        attach()
    }

    private fun newGame() {
        solved = false
        roundAt = System.currentTimeMillis()
        val lv = levels[levelIndex]
        game = Puzzle15(lv.size)
        game.shuffle()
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
        tvLeft.text = "差 ${game.misplaced()}"
        val best = prefs.best(boardKey(), lowerIsBetter = true)
        tvBest.text = "最好 ${if (best == Int.MAX_VALUE || best <= 0) "—" else "$best 步"}"
    }

    private fun onMoved() {
        refreshLabels()
        fx.buzz(6)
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
            .setTitle("全部归位")
            .setMessage(
                "用了 ${game.moves} 步" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        // 换难度前先存当前进度，否则切一圈回来白推了
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
        refreshChips()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.PUZZLE15_BOARDS[levelIndex])

    private fun refreshChips() {
        for ((i, chip) in levelChips.withIndex()) {
            if (i == levelIndex) {
                chip.setTextColor(Color.parseColor("#EDC22E"))
                chip.setBackgroundColor(Color.parseColor("#332C2A33"))
            } else {
                chip.setTextColor(Color.parseColor("#9A98A6"))
                chip.setBackgroundColor(Color.TRANSPARENT)
            }
        }
    }

    // ---------- 小控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Color.parseColor("#F2F1F5"))
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun restartBtn(): TextView = TextView(this).apply {
        text = "重打乱"
        setTextColor(Color.parseColor("#EDC22E"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(4), dp(12), dp(4))
        isClickable = true
        setOnClickListener { confirmNew() }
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

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(8))
        isClickable = true
        setOnClickListener { onClick() }
    }

    /** 等分行宽；最后一项不留右边距，否则右侧会多一条空隙。 */
    private fun weight(gapAfter: Boolean = false) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (gapAfter) rightMargin = dp(8)
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
