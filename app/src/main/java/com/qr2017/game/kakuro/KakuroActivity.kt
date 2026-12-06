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
import com.qr2017.game.core.HintRunner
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
    private lateinit var tvHint: TextView
    private lateinit var tvHintBtn: TextView
    private var hintOn = false
    private var hintsUsed = 0
    private val hintRunner = HintRunner<Kakuro.Hint>("kakuro-hint")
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

        // ---------- 提示 ----------
        //
        // 独立一行，不塞进顶部按钮列 —— 那一行已经有 返回/步数/撤销/清空/换题/? 六个，
        // 窄屏再加一个会把「清空」「换题」挤成两个字。
        val hintRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(2))
        }
        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#00C2D1"))
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
        }
        hintRow.addView(tvHint, weight())
        tvHintBtn = hintBtn()
        hintRow.addView(tvHintBtn)
        root.addView(hintRow)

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
        // 线程里捕获了 this，不关掉就泄漏 Activity
        hintRunner.shutdown()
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
        // 读档/换档都是「另一局」，提示状态必须归零，
        // 否则上一局的 hintsUsed 会带进这一局，玩家明明没用提示却不计成绩。
        hintOn = false
        hintsUsed = 0
        hintRunner.invalidate()
        if (::tvHint.isInitialized) clearHint()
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
        hintOn = false
        hintsUsed = 0
        hintRunner.invalidate()
        clearHint()
        if (::tvHintBtn.isInitialized) tvHintBtn.text = "提示"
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
        // 提示开着就跟着重算：玩家动了一格，上一条提示就过期了
        if (hintOn) computeHint() else clearHint()
        if (game.isWon()) onSolved()
    }

    private fun doUndo() {
        if (solved) return
        if (game.undo()) {
            fx.buzz(8)
            refresh()
            if (hintOn) computeHint() else clearHint()
        }
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        sp.edit().remove("board_$levelIndex").apply()
        // **用了提示就不上排行榜**：这个榜比的是「自己想出来要几步」，
        // 跟着提示填出来的成绩混进去，榜就没有意义了。
        // 不是惩罚，是分清「你解出来的」和「提示带你解出来的」。
        val clean = hintsUsed == 0
        val rank =
            if (clean) prefs.addRecord(boardKey(), game.moves, roundAt, lowerIsBetter = true) else 0
        refresh()
        AlertDialog.Builder(this)
            .setTitle("填完了")
            .setMessage(
                "${levels[levelIndex].name} 用 ${game.moves} 步" +
                    when {
                        !clean -> "\n（用过 ${hintsUsed} 次提示，这局不计成绩）"
                        rank == 1 -> "（新纪录！）"
                        rank > 0 -> "（第 $rank 名）"
                        else -> ""
                    }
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

    // ---------- 提示 ----------

    private fun hintBtn(): TextView = TextView(this).apply {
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
                computeHint()
            }
        }
    }

    /**
     * 只清**图形和文案**，不做判断。谁清谁知道该说什么。
     *
     * 第一版在 clear 里写死了「算不出来？」，结果成功算出提示时也被它先刷一次，
     * 闪一帧错话（0.2.39 华容道已经踩过这个坑）。
     */
    private fun clearHint() {
        view.hintIdx = -1
        view.invalidate()
        if (::tvHint.isInitialized) tvHint.text = ""
    }

    /**
     * 后台算下一步。
     *
     * **必须先在主线程拍快照**：求解要跑几十万次递归，读的若是玩家正在改的
     * 那个 grid，就是数据竞争。所以用 serialize/deserialize 复制一份同款模型。
     */
    private fun computeHint() {
        if (solved) { clearHint(); return }

        val ser = game.serialize()
        val seed = ser.split('|').firstOrNull()?.toIntOrNull() ?: 0
        val snap = Kakuro(game.cols, game.rows, seed)
        if (!snap.deserialize(ser)) { clearHint(); return }

        tvHint.text = "算着呢…"
        view.hintIdx = -1
        view.invalidate()

        hintRunner.request({ snap.hint() }) { h ->
            if (!hintOn || solved) { clearHint(); return@request }
            if (h == null) {
                clearHint()
                tvHint.text = when {
                    snap.isWon() -> "已经填完了"
                    snap.badCells().isNotEmpty() || snap.overSums().isNotEmpty() ->
                        "盘面有填错的地方，先清掉再问"
                    // 数谜提示只给「逻辑必然」的格。没有必然格不代表走不通，
                    // 只代表这一步要玩家自己推 —— 不能骗他说「填不下去了」。
                    else -> "这一步看不出必然的数，自己推推看"
                }
            } else {
                hintsUsed++
                view.hintIdx = h.idx
                view.invalidate()
                val r = h.idx / game.cols + 1
                val c = h.idx % game.cols + 1
                tvHint.text = "第 $r 行第 $c 列填 ${h.value}"
            }
        }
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