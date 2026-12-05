package com.qr2017.game.tangram

import android.content.Context
import android.graphics.Typeface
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
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ThemedActivity

/**
 * 七巧板。
 *
 * 成绩记**用时（秒）**，越少越好。
 *
 * ## 为什么用「拖动 + 按钮旋转」而不是手势旋转
 *
 * 双指旋转在七巧板上很难用：块的面积小，两指一放就盖住半块板，
 * 而且旋转时很容易顺手把块挪走。改成一个明确的「转 90°」按钮，
 * 点一次转一次，位置纹丝不动 —— 拼图要的是精确，不是手感。
 */
class TangramActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "tangram"
    }

    private lateinit var game: Tangram
    private lateinit var view: TangramView
    private lateinit var tvTime: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvPick: TextView

    private val sp by lazy { getSharedPreferences("tangram", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var won = false
    private var startAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvTime = stat("0 秒")
        tvLeft = stat("0/7")
        head.addView(tvTime, weight())
        head.addView(tvLeft, weight())
        head.addView(textBtn("打散") { confirmShuffle() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(2))
        }
        root.addView(tvBest)

        view = TangramView(this)
        view.onSelect = { i -> onSelect(i) }
        view.onChange = { checkSolvedAfterDrag() }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // 选中提示 + 操作按钮
        tvPick = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(2))
            text = "点一块选中，再拖动"
        }
        root.addView(tvPick)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bar.addView(actBtn("↺ 转 90°") { rotateSel() })
        bar.addView(actBtn("⇄ 翻转") { mirrorSel() })
        root.addView(bar)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(10), dp(8) + bars.top, dp(10), dp(8) + bars.bottom)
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
        if (!this::game.isInitialized || won) return
        sp.edit()
            .putString("board", game.serialize())
            .putLong("spent", SystemClock.elapsedRealtime() - startAt)
            .apply()
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.TANGRAM_BOARDS[0])

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val preview = Tangram()
            if (preview.deserialize(saved) && !preview.solved) {
                game = preview
                startAt = SystemClock.elapsedRealtime() - sp.getLong("spent", 0L)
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
        won = false
        // Tangram() 的 init 已经打散过一次，不必再调
        game = Tangram()
        startAt = SystemClock.elapsedRealtime()
        sp.edit().remove("board").remove("spent").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.selected = -1
        refreshLabels()
    }

    private fun elapsedSec(): Int =
        ((SystemClock.elapsedRealtime() - startAt) / 1000L).toInt().coerceAtLeast(0)

    private fun refreshLabels() {
        tvTime.text = "${elapsedSec()} 秒"
        tvLeft.text = "${game.placedCount()}/${Tangram.N}"
        val best = prefs.best(boardKey(), true)
        tvBest.text = "最佳 ${if (best <= 0) "—" else "$best 秒"}"
    }

    private fun onSelect(i: Int) {
        if (i < 0) {
            tvPick.text = "点一块选中，再拖动"
        } else {
            tvPick.text = "已选中：${Tangram.NAMES[i]}" +
                if (game.isPlaced(i)) "（已归位，锁定）" else ""
        }
        if (i >= 0) fx.buzz(4)
    }

    private fun rotateSel() {
        val i = view.selected
        if (i < 0) { fx.buzz(3); tvPick.text = "先点一块再转"; return }
        if (game.isPlaced(i)) { fx.buzz(3); tvPick.text = "这块已归位，不用再转"; return }
        if (game.rotate(i)) {
            fx.buzz(6)
            view.invalidate()
            afterChange()
        }
    }

    private fun mirrorSel() {
        val i = view.selected
        if (i < 0) { fx.buzz(3); tvPick.text = "先点一块再翻"; return }
        if (game.isPlaced(i)) { fx.buzz(3); tvPick.text = "这块已归位，不用再翻"; return }
        if (game.mirror(i)) {
            fx.buzz(6)
            view.invalidate()
            afterChange()
        }
    }

    /** 每次水面变化后检查是否拼好 —— 拖动不经过这里，所以 View 里也要调。 */
    private fun afterChange() {
        refreshLabels()
        if (game.solved) onWin()
    }

    private fun checkSolvedAfterDrag() {
        if (won || !this::game.isInitialized) return
        refreshLabels()
        if (game.solved) onWin()
    }

    private fun onWin() {
        if (won) return
        won = true
        fx.beep(Fx.Kind.SCORE)
        val secs = elapsedSec().coerceAtLeast(1)
        sp.edit().remove("board").remove("spent").apply()
        val rank = prefs.addRecord(boardKey(), secs, startAt, lowerIsBetter = true)
        refreshLabels()

        AlertDialog.Builder(this)
            .setTitle("拼好了！")
            .setMessage(
                "用时 $secs 秒" +
                    when {
                        rank == 1 -> "\n（新纪录！）"
                        rank > 0 -> "\n（第 $rank 名）"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来") { _, _ -> newGame() }
            .show()
    }

    private fun confirmShuffle() {
        if (game.moves == 0 && game.placedCount() == 0) { newGame(); return }
        AlertDialog.Builder(this)
            .setTitle("重新打散？")
            .setMessage("当前进度会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("打散") { _, _ -> newGame() }
            .show()
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun actBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#EDC22E"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(18), dp(10), dp(18), dp(10))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 13f
        setPadding(dp(6), dp(6), dp(6), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight() =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
