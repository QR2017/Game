package com.qr2017.game.golf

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
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ThemedActivity

/**
 * 高尔夫纸牌界面。
 *
 * 成绩记**用时（秒）**，越少越好 —— 与另外三个纸牌一致。
 */
class GolfActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "golf"
    }

    private lateinit var game: Golf
    private lateinit var view: GolfView
    private lateinit var tvTime: TextView
    private lateinit var tvDeals: TextView
    private lateinit var tvBest: TextView

    private val sp by lazy { getSharedPreferences("golf", Context.MODE_PRIVATE) }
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
        tvDeals = stat("剩 17 张")
        head.addView(tvTime, weight())
        head.addView(tvDeals, weight())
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

        view = GolfView(this)
        view.onTap = { area, idx -> onTap(area, idx) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "只能接点数相邻的牌（K 接 A）· 把 7 列清空就赢"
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
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.GOLF_BOARDS[0])

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val preview = Golf(1)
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
        val played = sp.getInt("played", 0)
        sp.edit().putInt("played", played + 1).apply()
        game = Golf(played * 7919 + 211)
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
        tvDeals.text = "剩 ${game.dealsLeft()} 张"
        tvBest.text = "最佳 ${prefs.best(boardKey(), true).let { if (it <= 0) "—" else "$it 秒" }}"
        view.invalidate()
    }

    private fun onTap(area: Int, idx: Int) {
        if (won) return

        when (area) {
            1 -> {
                view.clearSelection()
                if (game.draw()) {
                    fx.buzz(4)
                    afterMove()
                } else {
                    fx.buzz(3)
                    // 牌堆翻完且没走完 = 这局结束了
                    onDead()
                }
                return
            }
            2 -> {
                if (game.waste.isEmpty()) { fx.buzz(3); return }
                view.setSelection(2, 0)
                fx.buzz(5)
                return
            }
        }

        // 列
        if (view.selArea == 2) {
            if (game.moveWasteToCol(idx)) {
                view.clearSelection()
                fx.buzz(8)
                afterMove()
            } else {
                fx.buzz(4)
            }
            return
        }
        if (view.selArea == 0) {
            if (view.selCol == idx) {
                view.clearSelection()
                return
            }
            if (game.moveColToCol(view.selCol, idx)) {
                view.clearSelection()
                fx.buzz(8)
                afterMove()
                return
            }
            if (game.upCount(idx) > 0) {
                view.setSelection(0, idx)
                fx.buzz(4)
            } else {
                view.clearSelection()
                fx.buzz(4)
            }
            return
        }
        if (game.upCount(idx) > 0) {
            view.setSelection(0, idx)
            fx.buzz(5)
        } else {
            fx.buzz(3)
        }
    }

    private fun afterMove() {
        refreshLabels()
        if (game.isWon()) {
            onWon()
            return
        }
        if (!game.hasMove()) onDead()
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
            .setTitle("清空了！")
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

    private fun onDead() {
        if (won) return
        won = true
        sp.edit().remove("board").remove("spent").apply()
        val left = game.cols.count { it.isNotEmpty() }
        AlertDialog.Builder(this)
            .setTitle("牌翻完了")
            .setMessage("还剩 $left 列没清空。\n（这局不计成绩。）")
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
