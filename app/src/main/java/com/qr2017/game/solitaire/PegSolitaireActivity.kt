package com.qr2017.game.solitaire

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.ThemedActivity
import com.qr2017.game.core.Rules
import com.qr2017.game.Games

/**
 * 独立钻石。
 *
 * 成绩记**用时**，越短越好 —— 理由见 [PegSolitaire] 的类注释：
 * 33 孔吃到 1 枚必然是 31 步，步数是常量，排名只能靠时间。
 *
 * 一局只有一个盘面，所以只有一个榜（`boards` 默认一份、key 为空）。
 */
class PegSolitaireActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "pegsolitaire"
    }

    private lateinit var game: PegSolitaire
    private lateinit var view: PegSolitaireView
    private lateinit var tvMoves: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvTime: TextView

    private val sp by lazy { getSharedPreferences("pegsolitaire", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var solved = false

    /** 本局开始时刻（`SystemClock.elapsedRealtime`，不受系统时间调整影响）。 */
    private var startAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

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
        tvLeft = stat("剩 32")
        head.addView(tvMoves, weight(true))
        head.addView(tvLeft, weight(true))
        head.addView(textBtn("悔棋") { undo() })
        head.addView(textBtn("重来") { confirmReset() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        tvTime = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
        }
        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.END
        }
        row2.addView(tvTime, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(tvBest)
        root.addView(row2)

        view = PegSolitaireView(this)
        view.onTap = { idx -> onTap(idx) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点一枚子，再点金色圆圈跳到那里 · 被跳过的子被吃掉"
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
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit()
                .putString("board", game.serialize())
                .putLong("spent", SystemClock.elapsedRealtime() - startAt)
                .apply()
        } else {
            sp.edit().remove("board").remove("spent").apply()
        }
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val g = PegSolitaire()
            if (g.deserialize(saved) && !g.isSolved()) {
                game = g
                // 跨会话继续计时：把上次已经花掉的时间补进 startAt，
                // 否则退出重进等于白送一段用时，榜就没意义了。
                val spent = sp.getLong("spent", 0L)
                startAt = SystemClock.elapsedRealtime() - spent
                attach()
                return
            }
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
        if (game.moves == 0) startAt = SystemClock.elapsedRealtime()
    }

    private fun newGame() {
        solved = false
        game = PegSolitaire()
        startAt = SystemClock.elapsedRealtime()
        view.selected = -1
        sp.edit().remove("board").remove("spent").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.requestLayout()
        view.invalidate()
        refreshLabels()
    }

    private fun elapsedSec(): Int =
        ((SystemClock.elapsedRealtime() - startAt) / 1000L).toInt().coerceAtLeast(0)

    private fun refreshLabels() {
        tvMoves.text = "步数 ${game.moves}"
        tvLeft.text = "剩 ${game.pegsLeft()}"
        tvTime.text = "用时 ${elapsedSec()} 秒"
        val best = prefs.best(Games.key(GAME_ID, Games.PEG_BOARDS[0]), lowerIsBetter = true)
        tvBest.text = "最快 ${if (best <= 0) "—" else "$best 秒"}"
    }

    private fun onTap(idx: Int) {
        if (solved) return
        if (!game.isHole(idx)) return

        // 先尝试「跳」：已选了子，且这一点是合法落点
        if (view.selected >= 0 && game.canMove(view.selected, idx)) {
            game.move(view.selected, idx)
            view.selected = -1
            view.invalidate()
            fx.buzz(8)
            refreshLabels()
            afterMove()
            return
        }

        // 再尝试「选子 / 取消选子」
        if (game.at(idx)) {
            view.selected = if (view.selected == idx) -1 else idx
            view.invalidate()
            fx.buzz(5)
        } else {
            // 点了空孔又没得跳：清掉选中，避免一直亮着
            if (view.selected >= 0) {
                view.selected = -1
                view.invalidate()
            }
        }
    }

    private fun afterMove() {
        if (game.isSolved()) {
            onSolved()
            return
        }
        if (!game.hasMove()) {
            // 走死了：还剩 >1 枚但一步都走不了
            AlertDialog.Builder(this)
                .setTitle("走不动了")
                .setMessage("还剩 ${game.pegsLeft()} 枚，已经没有任何合法走法。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("重来") { _, _ -> newGame() }
                .show()
        }
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        val secs = elapsedSec().coerceAtLeast(1)
        sp.edit().remove("board").remove("spent").apply()

        val rank = prefs.addRecord(
            Games.key(GAME_ID, Games.PEG_BOARDS[0]), secs, startAt, lowerIsBetter = true
        )
        refreshLabels()

        val title = if (game.isPerfect()) "完美！" else "吃到最后了"
        val extra = if (game.isPerfect()) "\n最后一枚正好留在正中心。" else ""
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(
                "${game.moves} 步，用时 $secs 秒$extra" +
                    if (rank == 1) "\n（新纪录！）" else if (rank > 0) "\n（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    private fun undo() {
        if (solved) return
        if (!game.undo()) {
            fx.buzz(4)
            return
        }
        view.selected = -1
        view.invalidate()
        refreshLabels()
    }

    private fun confirmReset() {
        if (game.moves == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前这局 ${game.moves} 步会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ -> newGame() }
            .show()
    }

    // ---------- 小控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 15f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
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
