package com.qr2017.game.klotski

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
 * 华容道。
 *
 * 12 种布局（最少 24 → 117 步），成绩用「步数」。
 * 步数比时间靠谱：这游戏是纯推理，慢慢想才是正常玩法，
 * 计时只会让人乱拖。
 */
class KlotskiActivity : AppCompatActivity() {

    private companion object {
        const val GAME_ID = "klotski"
        const val KEY_KLOTSKI = "klotski"
    }

    private var layoutIndex = 0
    private lateinit var game: Klotski
    private lateinit var view: KlotskiView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvLayout: TextView
    private lateinit var fx: Fx
    private val prefs by lazy { Prefs(this) }
    private val sp by lazy { getSharedPreferences(KEY_KLOTSKI, Context.MODE_PRIVATE) }

    private var solved = false
    private var roundAt = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        layoutIndex = sp.getInt("layout", 0).coerceIn(0, KlotskiLayouts.total - 1)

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
        tvBest = stat("最好 —")
        header.addView(tvMoves, weight())
        header.addView(restartBtn())
        header.addView(tvBest, weight())
        root.addView(header)

        // ---------- 布局选择 ----------
        // 12 种布局用一排按钮绝对摆不下，用一个可点的条目录格。
        // 点击弹列表 —— 比「上一关/下一关」更能让人看清有哪些关可选。
        tvLayout = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#EDC22E"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#241F2B"))
            setPadding(0, dp(10), 0, dp(10))
            isClickable = true
            setOnClickListener { pickLayout() }
        }
        root.addView(tvLayout)

        root.addView(TextView(this).apply {
            text = "拖动棋子，把红色曹操挪到底部出口 · 点上方可换布局"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        })

        // ---------- 棋盘 ----------
        view = KlotskiView(this)
        view.onMoved = { onMoved() }
        view.onSolved = { onSolved() }
        val holder = FrameLayout(this).apply { foregroundGravity = Gravity.CENTER }
        // 撑满容器，高度才会被真实下发（扫雷踩过的坑）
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

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(14), dp(12) + bars.top, dp(14), dp(14) + bars.bottom)
            insets
        }
        setContentView(root)

        newGame()
    }

    override fun onDestroy() {
        super.onDestroy()
        fx.release()
    }

    override fun onPause() {
        super.onPause()
        // 没通关、且真的动过才存。每个布局一个键 ——
        // 一个键存所有布局，换布局就会把上一局的盘面盖掉。
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$layoutIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$layoutIndex").apply()
        }
    }

    private fun saveCurrent() {
        if (!::game.isInitialized) return
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$layoutIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$layoutIndex").apply()
        }
    }

    private fun onMoved() {
        tvMoves.text = "步数 ${game.moves}"
        fx.buzz(6)
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        // 每个布局一个榜：24 步的「初出茅庐」和 117 步的「横刀立马」没法比
        val boardKey = "$GAME_ID/$layoutIndex"
        val rank = if (game.moves > 0)
            prefs.addRecord(boardKey, game.moves, roundAt, lowerIsBetter = true) else 0
        tvBest.text = "最好 ${bestText()}"
        AlertDialog.Builder(this)
            .setTitle("曹操逃出去了")
            .setMessage(
                "用了 ${game.moves} 步" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来") { _, _ -> newGame() }
            .show()
    }

    private fun newGame() {
        solved = false
        roundAt = System.currentTimeMillis()
        val layout = KlotskiLayouts.of(layoutIndex)
        game = Klotski.fromGrid(layout.name, layout.grid)
        // 有残局就接着推。`deserialize` **先校验后落地**，失败时盘面原封不动，
        // 所以失败就直接用刚建好的新盘，不需要重建。
        val saved = sp.getString("board_$layoutIndex", null)
        if (saved != null) {
            val g = Klotski.fromGrid(layout.name, layout.grid)
            if (g.deserialize(saved) && !g.isSolved()) {
                game = g
            }
        }
        view.game = game
        view.requestLayout()
        view.invalidate()
        tvMoves.text = "步数 ${game.moves}"
        tvBest.text = "最好 ${bestText()}"
        tvLayout.text = "${layout.name} · 最少 ${layout.best} 步 ▾"
    }

    /** 选布局。弹一个列表，标出当前这局和该局最好成绩。 */
    private fun pickLayout() {
        val items = KlotskiLayouts.ALL.mapIndexed { i, l ->
            val best = bestOf(i)
            val mark = if (i == layoutIndex) "● " else "   "
            val b = if (best == Int.MAX_VALUE || best <= 0) "未通" else "最好 $best 步"
            "$mark${l.name}（最少 ${l.best} 步 · $b）"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("选择布局")
            .setItems(items) { _, which ->
                if (which == layoutIndex) return@setItems
                // **先存当前布局的进度再换**，否则切一圈回来什么都没了
                saveCurrent()
                layoutIndex = which
                sp.edit().putInt("layout", which).apply()
                newGame()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun bestOf(index: Int): Int =
        prefs.best("$GAME_ID/$index", lowerIsBetter = true)

    /** 最少步数最适合当"最好成绩"，所以 best() 本身就是榜上第一名。 */
    private fun bestText(): String {
        val b = bestOf(layoutIndex)
        return if (b == Int.MAX_VALUE || b <= 0) "—" else b.toString()
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Color.parseColor("#F2F1F5"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun restartBtn(): TextView = TextView(this).apply {
        text = "重来"
        setTextColor(Color.parseColor("#EDC22E"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(4), dp(12), dp(4))
        isClickable = true
        setOnClickListener {
            // 重来必须清存档，否则重建出来又是刚才那盘
            sp.edit().remove("board_$layoutIndex").apply()
            newGame()
        }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}