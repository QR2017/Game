package com.qr2017.game.pyramid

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
import com.qr2017.game.core.Cards
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ThemedActivity

/**
 * 金字塔纸牌界面。
 *
 * 成绩记**用时（秒）**，越少越好 —— 与另外三个纸牌一致。
 */
class PyramidActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "pyramid"
    }

    private lateinit var game: Pyramid
    private lateinit var view: PyramidView
    private lateinit var tvTime: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvBest: TextView

    private val sp by lazy { getSharedPreferences("pyramid", Context.MODE_PRIVATE) }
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
        tvLeft = stat("剩 28 张")
        head.addView(tvTime, weight())
        head.addView(tvLeft, weight())
        head.addView(textBtn("悔棋") { undo() })
        head.addView(textBtn("重来") { confirmReset() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(2))
        }
        root.addView(tvBest)

        view = PyramidView(this)
        view.onTap = { area, idx -> onTap(area, idx) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "两张牌加起来是 13 就能消 · K 自己消 · 点牌堆翻牌"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })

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
        if (game.moves > 0 && !game.isWon()) {
            sp.edit()
                .putString("board", game.serialize())
                .putLong("spent", SystemClock.elapsedRealtime() - startAt)
                .apply()
        }
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.PYRAMID_BOARDS[0])

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val preview = Pyramid(1)
            if (preview.deserialize(saved) && !preview.isWon()) {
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
        // 每局换种子：换局就是换一手牌，玩家重开才有意义
        val played = sp.getInt("played", 0)
        sp.edit().putInt("played", played + 1).apply()
        game = Pyramid(played * 7919 + 101)
        startAt = SystemClock.elapsedRealtime()
        sp.edit().remove("board").remove("spent").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.clearSelection()
        refreshLabels()
    }

    private fun elapsedSec(): Int =
        ((SystemClock.elapsedRealtime() - startAt) / 1000L).toInt().coerceAtLeast(0)

    private fun refreshLabels() {
        tvTime.text = "${elapsedSec()} 秒"
        tvLeft.text = "剩 ${game.left()} 张"
        tvBest.text = "最佳 ${prefs.best(boardKey(), true).let { if (it <= 0) "—" else "$it 秒" }}"
        view.invalidate()
    }

    private fun onTap(area: Int, idx: Int) {
        if (won) return

        when (area) {
            1 -> {
                // 牌堆：翻牌
                view.clearSelection()
                if (game.draw()) {
                    fx.buzz(4)
                    afterMove()
                } else {
                    fx.buzz(3)
                }
                return
            }
            2 -> {
                // 废牌堆顶是 K 就单独消，否则提示不能点
                if (game.takeWasteKing()) {
                    view.clearSelection()
                    fx.buzz(8)
                    afterMove()
                } else if (view.sel >= 0) {
                    // 选中了台面牌，再点废牌堆 = 试着配对
                    if (game.pairWithWaste(view.sel)) {
                        view.clearSelection()
                        fx.buzz(8)
                        afterMove()
                    } else {
                        fx.buzz(4)
                    }
                } else {
                    fx.buzz(4)
                }
                return
            }
        }

        // 台面
        if (!game.isFree(idx)) {
            // 被压着的牌点了没反应，只提示一下
            fx.buzz(3)
            return
        }

        // 先试单独消 K
        if (Cards.rank(game.pyr[idx]) == 13) {
            if (game.takeKing(idx)) {
                view.clearSelection()
                fx.buzz(8)
                afterMove()
                return
            }
        }

        if (view.sel < 0) {
            view.setSelection(idx)
            fx.buzz(5)
            return
        }
        if (view.sel == idx) {
            view.clearSelection()
            return
        }
        if (game.pair(view.sel, idx)) {
            view.clearSelection()
            fx.buzz(8)
            afterMove()
            return
        }
        // 配不上：换成新选中的那张，别让玩家非得先点空白取消
        view.setSelection(idx)
        fx.buzz(4)
    }

    private fun afterMove() {
        refreshLabels()
        if (game.isWon()) {
            onWon()
            return
        }
        if (!game.hasMove()) onStuck()
    }

    private fun onWon() {
        if (won) return
        won = true
        fx.beep(Fx.Kind.SCORE)
        val secs = elapsedSec().coerceAtLeast(1)
        sp.edit().remove("board").remove("spent").apply()
        val rank = prefs.addRecord(boardKey(), secs, startAt, lowerIsBetter = true)
        refreshLabels()

        AlertDialog.Builder(this)
            .setTitle("通关！")
            .setMessage(
                "${game.moves} 步 · 用时 $secs 秒" +
                    when {
                        rank == 1 -> "\n（新纪录！）"
                        rank > 0 -> "\n（第 $rank 名）"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    private fun onStuck() {
        AlertDialog.Builder(this)
            .setTitle("走不下去了")
            .setMessage("没有能配成 13 的牌了，换一局吧。\n（这局不计成绩。）")
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("换一局") { _, _ -> newGame() }
            .show()
    }

    private fun undo() {
        if (won) return
        view.clearSelection()
        if (!game.undo()) { fx.buzz(4); return }
        fx.buzz(5)
        refreshLabels()
    }

    private fun confirmReset() {
        if (game.moves == 0) { newGame(); return }
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前这局 ${game.moves} 步会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ -> newGame() }
            .show()
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 14f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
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

    private fun weight() =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
