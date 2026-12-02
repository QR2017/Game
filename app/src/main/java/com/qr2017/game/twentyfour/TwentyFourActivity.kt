package com.qr2017.game.twentyfour

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ThemedActivity

/**
 * 24 点界面。
 *
 * ## 交互
 *
 * 四张牌摆在上面。玩家的操作全是「点两张牌 + 选一个运算」：
 * 点第一张（选中）→ 点第二张 → 点运算符 → 两张并成一张结果。
 * 答对 24 就直接进下一题，答错只提示不惩罚 —— 这是个休闲游戏，
 * 让玩家自己发现算错了比弹出「错误！」更舒服。
 *
 * ## 成绩
 *
 * 记**用了几题**（做题数量），越多越好。不限时间：24 点的乐趣在于想，
 * 计时只会变成「乱点」。
 */
class TwentyFourActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "twentyfour"
    }

    private val rng = kotlin.random.Random(System.nanoTime())

    /** 当前场上的数（1~4 张，合并时会减少）。 */
    private val values = ArrayList<TwentyFour.Frac>()
    private lateinit var cardRow: GridLayout
    private lateinit var tvSolved: TextView
    private lateinit var tvHistory: TextView

    private var sel = -1
    private var solvedCount = 0
    private val roundAt = System.currentTimeMillis()

    private val sp by lazy { getSharedPreferences("twentyfour", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        solvedCount = sp.getInt("solved", 0)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(14), dp(10), dp(14), dp(12))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvSolved = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        head.addView(tvSolved, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(textBtn("换一题") { newPuzzle() })
        head.addView(textBtn("提示") { hint() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        cardRow = GridLayout(this).apply {
            columnCount = 2
            setPadding(0, dp(18), 0, dp(10))
        }
        root.addView(cardRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 3f
        ))

        val ops = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }
        for ((sym, op) in listOf(
            "+" to '+', "−" to '-', "×" to '*', "÷" to '/'
        )) {
            ops.addView(opBtn(sym, op))
        }
        root.addView(ops)

        tvHistory = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 13f
            gravity = Gravity.CENTER
            minLines = 2
        }
        root.addView(tvHistory)

        root.addView(TextView(this).apply {
            text = "点一张牌 → 点运算符 → 点另一张牌，两张合成一张 · 最后剩 24 即过关"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(14), dp(10) + bars.top, dp(14), dp(12) + bars.bottom)
            insets
        }
        setContentView(root)

        newPuzzle()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.TWENTYFOUR_BOARDS[0])

    private fun newPuzzle() {
        val cards = TwentyFour.newPuzzle(rng)
        values.clear()
        for (c in cards) values.add(TwentyFour.Frac.of(c))
        sel = -1
        tvHistory.text = "点一张牌开始"
        renderCards()
        refreshHead()
    }

    private fun refreshHead() {
        tvSolved.text = "已解 $solvedCount 题"
    }

    private fun renderCards() {
        cardRow.removeAllViews()
        for (i in values.indices) {
            val tv = TextView(this).apply {
                text = values[i].toString()
                textSize = 30f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (i == sel) Palette.p("#16151A") else Palette.p("#F2F1F5"))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(if (i == sel) Palette.p("#EDC22E") else Palette.p("#2C2A33"))
                }
                isClickable = true
                setOnClickListener { onPickCard(i) }
            }
            cardRow.addView(tv, cellParams())
        }
    }

    private fun cellParams(): GridLayout.LayoutParams {
        val p = GridLayout.LayoutParams()
        p.width = 0
        p.height = 0
        p.rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
        p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
        p.setMargins(dp(6), dp(6), dp(6), dp(6))
        return p
    }

    /**
     * 点牌。状态机是一条直线：
     * `sel<0` → 选中它；再有 op 待用 → 立刻算；否则换选中。
     */
    private fun onPickCard(i: Int) {
        val op = pendingOp
        if (sel < 0) {
            sel = i
            renderCards()
            fx.buzz(4)
            return
        }
        if (sel == i) {
            sel = -1
            pendingOp = null
            renderCards()
            fx.buzz(3)
            return
        }
        if (op != null) {
            applyOp(sel, i, op)
            return
        }
        // 选了一张、还没选运算符，又点另一张：换选中
        sel = i
        renderCards()
        fx.buzz(4)
    }

    /** 选运算符：必须有选中的牌，之后等玩家点第二张。 */
    private fun onOp(op: Char) {
        if (sel < 0) {
            tvHistory.text = "先点一张牌"
            fx.buzz(3)
            return
        }
        pendingOp = op
        tvHistory.text = "选好了「${opText(op)}」，再点另一张牌"
        fx.buzz(4)
    }

    private var pendingOp: Char? = null

    private fun applyOp(a: Int, b: Int, op: Char) {
        val x = values[a]
        val y = values[b]
        val r: TwentyFour.Frac? = when (op) {
            '+' -> x.plus(y)
            '-' -> x.minus(y)
            '*' -> x.times(y)
            '/' -> x.div(y)
            else -> null
        }
        if (r == null) {
            tvHistory.text = "不能除以 0"
            fx.buzz(3)
            sel = -1
            pendingOp = null
            renderCards()
            return
        }
        val hi = kotlin.math.max(a, b)
        val lo = kotlin.math.min(a, b)
        values.removeAt(hi)
        values.removeAt(lo)
        values.add(r)
        sel = -1
        pendingOp = null
        fx.buzz(6)
        tvHistory.text = "$x ${opText(op)} $y = $r"
        renderCards()
        checkWin()
    }

    private fun opText(op: Char) = when (op) {
        '+' -> "+"; '-' -> "−"; '*' -> "×"; else -> "÷"
    }

    private fun checkWin() {
        if (values.size != 1) return
        if (values[0].is24()) {
            solvedCount++
            sp.edit().putInt("solved", solvedCount).apply()
            fx.beep(Fx.Kind.SCORE)
            refreshHead()
            val rank = prefs.addRecord(boardKey(), solvedCount, roundAt, lowerIsBetter = false)
            AlertDialog.Builder(this)
                .setTitle("算出来了！")
                .setMessage(
                    "已解 $solvedCount 题" +
                        when {
                            rank == 1 -> "\n（新纪录！）"
                            rank > 0 -> "\n（第 $rank 名）"
                            else -> ""
                        }
                )
                .setCancelable(false)
                .setPositiveButton("下一题") { _, _ -> newPuzzle() }
                .show()
        } else {
            tvHistory.text = "结果是 ${values[0]}，不是 24 —— 换一题吧"
            fx.buzz(3)
        }
    }

    private fun hint() {
        val cards = values.map { it }.filter { it.den == 1 }.map { it.num }
        val s = TwentyFour.solution(cards)
        tvHistory.text = if (s != null) "参考解：$s" else "提示只能用于一开始的四张牌"
        fx.buzz(4)
    }

    private fun opBtn(sym: String, code: Char): TextView = TextView(this).apply {
        text = sym
        textSize = 26f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setTextColor(Palette.p("#F2F1F5"))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Palette.p("#2C2A33"))
        }
        isClickable = true
        setOnClickListener { onOp(code) }
        setPadding(dp(8), dp(10), dp(8), dp(10))
        val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        p.setMargins(dp(4), 0, dp(4), 0)
        layoutParams = p
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 14f
        gravity = Gravity.CENTER
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 13f
        setPadding(dp(6), dp(6), dp(6), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}