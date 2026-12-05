package com.qr2017.game.akari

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
 * 数方（Akari）界面。
 *
 * 成绩记**用时（秒）**，越少越好，按尺寸分档。
 *
 * 每局现生成（种子 + 时间），所以没有「第几关」只有尺寸档 ——
 * 用户明确要求不要固定关卡的游戏。
 */
class AkariActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "akari"
    }

    /** 三档尺寸，和 `Games.AKARI_BOARDS` 顺序一致。 */
    private val sizes = listOf(5 to 5, 7 to 7, 9 to 9)

    private lateinit var game: Akari
    private lateinit var view: AkariView
    private lateinit var tvTime: TextView
    private lateinit var tvLights: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvBest: TextView

    private var levelIndex = 0
    private var won = false
    private var startAt = 0L

    private val sp by lazy { getSharedPreferences("akari", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, sizes.size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvTime = stat("0 秒")
        tvLights = stat("0 灯")
        tvLeft = stat("未亮 0")
        head.addView(tvTime, weight())
        head.addView(tvLights, weight())
        head.addView(tvLeft, weight())
        head.addView(textBtn("悔棋") { undo() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(4))
        }
        for ((i, sz) in sizes.withIndex()) {
            tabs.addView(tabBtn("${sz.first}×${sz.second}", i))
        }
        root.addView(tabs)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(4))
        }
        root.addView(tvBest)

        view = AkariView(this)
        view.onTap = { i -> onTapCell(i) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val foot = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }
        foot.addView(textBtn("清空") { clearLights() })
        foot.addView(textBtn("提示") { hint() })
        foot.addView(textBtn("换一题") { newGame() })
        root.addView(foot)

        root.addView(TextView(this).apply {
            text = "点白格放/撤灯 · 灯要照亮所有白格 · 两灯不能互照 · 黑格数字=四周灯数"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(8) + bars.top, dp(12), dp(8) + bars.bottom)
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
                .putString("board_$levelIndex", game.serialize())
                .putLong("spent", SystemClock.elapsedRealtime() - startAt)
                .apply()
        }
    }

    private fun boardKey(): String =
        com.qr2017.game.Games.key(GAME_ID, com.qr2017.game.Games.AKARI_BOARDS[levelIndex])

    private fun restoreOrNew() {
        val saved = sp.getString("board_$levelIndex", null)
        val (r, c) = sizes[levelIndex]
        if (saved != null) {
            val g = Akari(r, c, 0)
            if (g.deserialize(saved) && !g.isWon()) {
                game = g
                startAt = SystemClock.elapsedRealtime() - sp.getLong("spent", 0L)
                won = false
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
        val (r, c) = sizes[levelIndex]
        // 种子取纳秒低 31 位：每局都不同，同一局可复现（存档里也存着墙和数字）
        val seed = (System.nanoTime() and 0x7FFFFFFFL).toInt()
        game = Akari(r, c, seed)
        won = false
        startAt = SystemClock.elapsedRealtime()
        sp.edit().remove("board_$levelIndex").remove("spent").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        refreshLabels()
        view.invalidate()
    }

    private fun elapsedSec(): Int =
        ((SystemClock.elapsedRealtime() - startAt) / 1000L).toInt().coerceAtLeast(0)

    private fun refreshLabels() {
        tvTime.text = "${elapsedSec()} 秒"
        tvLights.text = "${game.lightCount()} 灯"
        val unlit = game.unlitCount()
        tvLeft.text = "未亮 $unlit"
        tvLeft.setTextColor(
            if (unlit == 0) Palette.p("#66BB6A") else Palette.p("#F2F1F5")
        )
        tvBest.text = "最佳 ${prefs.best(boardKey(), true).let { if (it <= 0) "—" else "$it 秒" }}"
    }

    private fun onTapCell(i: Int) {
        if (won) return
        if (!game.toggle(i)) {
            fx.buzz(3)
            return
        }
        fx.buzz(5)
        refreshLabels()
        view.invalidate()
        if (game.isWon()) onWon()
    }

    private fun undo() {
        if (won) return
        if (!game.undo()) { fx.buzz(4); return }
        fx.buzz(5)
        refreshLabels()
        view.invalidate()
    }

    private fun clearLights() {
        if (won) return
        game.clearLights()
        fx.buzz(4)
        refreshLabels()
        view.invalidate()
    }

    private fun hint() {
        if (won) return
        val i = game.hintCell()
        if (i < 0) {
            flash("这一局已经摆对了")
            return
        }
        if (game.isLight(i)) {
            flash("这一盏是多余的，点它撤掉")
        } else {
            val r = i / game.cols + 1
            val c = i % game.cols + 1
            flash("试试第 $r 行第 $c 列")
        }
        fx.buzz(4)
    }

    private fun flash(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun onWon() {
        if (won) return
        won = true
        fx.beep(Fx.Kind.SCORE)
        val secs = elapsedSec().coerceAtLeast(1)
        sp.edit().remove("board_$levelIndex").remove("spent").apply()
        val rank = prefs.addRecord(boardKey(), secs, startAt, lowerIsBetter = true)
        refreshLabels()

        AlertDialog.Builder(this)
            .setTitle("点亮了！")
            .setMessage(
                "${sizes[levelIndex].first}×${sizes[levelIndex].second} · ${game.lightCount()} 盏灯 · 用时 $secs 秒" +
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

    private fun tabBtn(label: String, index: Int): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(6), dp(14), dp(6))
        updateTab(this, index)
        isClickable = true
        setOnClickListener { switchLevel(index) }
        val p = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        p.setMargins(dp(4), 0, dp(4), 0)
        layoutParams = p
    }

    private fun updateTab(tv: TextView, index: Int) {
        tv.setTextColor(
            if (index == levelIndex) Palette.p("#16151A") else Palette.p("#9A98A6")
        )
        tv.background = if (index == levelIndex) {
            android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Palette.p("#EDC22E"))
            }
        } else null
    }

    private fun switchLevel(i: Int) {
        if (i == levelIndex) return
        if (!won && this::game.isInitialized && game.moves > 0) {
            sp.edit()
                .putString("board_$levelIndex", game.serialize())
                .putLong("spent", SystemClock.elapsedRealtime() - startAt)
                .apply()
        }
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        restoreOrNew()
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