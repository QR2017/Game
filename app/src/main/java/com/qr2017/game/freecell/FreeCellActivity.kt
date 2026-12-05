package com.qr2017.game.freecell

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
 * 空当接龙界面。
 *
 * ## 成绩口径
 *
 * 记**用时（秒）**，越少越好。空当接龙每一局的最少步数不好定义
 * （和拆牌、绕路都有关），但「打完一局花多久」对玩家是直观的、也骗不了人。
 *
 * ## 每局都从验证过可解的种子表里取
 *
 * 见 [FreeCell.SEEDS]。随机发牌会发出死局，玩十分钟发现赢不了是 bug 级体验。
 */
class FreeCellActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "freecell"
    }

    private lateinit var game: FreeCell
    private lateinit var view: FreeCellView
    private lateinit var tvTime: TextView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView

    private val sp by lazy { getSharedPreferences("freecell", Context.MODE_PRIVATE) }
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
        tvMoves = stat("0 步")
        head.addView(tvTime, weight())
        head.addView(tvMoves, weight())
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

        view = FreeCellView(this)
        view.onTap = { area, idx, y -> onTap(area, idx, y) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点牌选中，再点目标放下 · 一次能搬的张数受空闲单元和空列限制"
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
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.FREECELL_BOARDS[0])

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val preview = FreeCell(FreeCell.SEEDS[0])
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
        val seed = FreeCell.SEEDS[played % FreeCell.SEEDS.size]
        sp.edit().putInt("played", played + 1).apply()
        game = FreeCell(seed)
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
        tvMoves.text = "${game.moves} 步"
        tvBest.text = "最佳 ${prefs.best(boardKey(), true).let { if (it <= 0) "—" else "$it 秒" }}"
        view.invalidate()
    }

    private fun onTap(area: Int, idx: Int, y: Float) {
        if (won) return

        // 已有选中 → 尝试落子
        if (view.selArea >= 0) {
            if (view.selArea == area && view.selIndex == idx) {
                view.clearSelection(); fx.buzz(4); return
            }
            if (tryDrop(area, idx, y)) return
            // 落不下去：如果是可选的东西，改选它
            if (pickSelectable(area, idx, y)) return
            view.clearSelection()
            fx.buzz(4)
            return
        }
        pickSelectable(area, idx, y)
    }

    private fun tryDrop(area: Int, idx: Int, y: Float): Boolean {
        val ok = when {
            view.selArea == 0 && area == 0 ->
                game.moveColToCol(view.selIndex, view.selCount, idx)
            view.selArea == 0 && area == 1 ->
                if (view.selCount == 1) game.moveColToCell(view.selIndex, idx) else false
            view.selArea == 0 && area == 2 ->
                if (view.selCount == 1) game.moveColToFoundation(view.selIndex) else false
            view.selArea == 1 && area == 0 ->
                game.moveCellToCol(view.selIndex, idx)
            view.selArea == 1 && area == 2 ->
                game.moveCellToFoundation(view.selIndex)
            else -> false
        }
        if (!ok) return false
        view.clearSelection()
        fx.buzz(8)
        refreshLabels()
        afterMove()
        return true
    }

    private fun pickSelectable(area: Int, idx: Int, y: Float): Boolean {
        when (area) {
            0 -> {
                if (game.cols[idx].isEmpty()) return false
                val n = game.cols[idx].size
                val hit = view.hitIndex(idx, y).coerceIn(0, n - 1)
                val want = n - hit
                // 不能超过这一列末尾能整体搬的长度
                val max = game.movableLen(idx)
                val count = want.coerceAtMost(max).coerceAtLeast(1)
                view.setSelection(0, idx, count)
                fx.buzz(5)
                return true
            }
            1 -> {
                if (game.cells[idx] < 0) return false
                view.setSelection(1, idx, 1)
                fx.buzz(5)
                return true
            }
        }
        return false
    }

    private fun afterMove() {
        if (game.isWon()) {
            onWon()
            return
        }
        if (!game.hasAnyMove()) {
            AlertDialog.Builder(this)
                .setTitle("走不动了")
                .setMessage("已收 ${game.found.sum()} 张，这局卡住了。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("换一局") { _, _ -> newGame() }
                .show()
        }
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
