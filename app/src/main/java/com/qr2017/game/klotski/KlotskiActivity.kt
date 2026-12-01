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
 * 只有一局（横刀立马），成绩用「步数」。
 * 步数比时间靠谱：这游戏是纯推理，慢慢想才是正常玩法，
 * 计时只会让人乱拖。
 */
class KlotskiActivity : AppCompatActivity() {

    private companion object {
        const val GAME_ID = "klotski"
    }

    private lateinit var game: Klotski
    private lateinit var view: KlotskiView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var fx: Fx
    private val prefs by lazy { Prefs(this) }

    private var solved = false
    private var roundAt = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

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

        root.addView(TextView(this).apply {
            text = "拖动棋子，把红色曹操挪到底部出口"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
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

    private fun onMoved() {
        tvMoves.text = "步数 ${game.moves}"
        fx.buzz(6)
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        val rank = if (game.moves > 0)
            prefs.addRecord(GAME_ID, game.moves, roundAt, lowerIsBetter = true) else 0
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
        game = Klotski.classic()
        view.game = game
        view.requestLayout()
        view.invalidate()
        tvMoves.text = "步数 0"
        tvBest.text = "最好 ${bestText()}"
    }

    /** 最少步数最适合当"最好成绩"，所以 best() 本身就是榜上第一名。 */
    private fun bestText(): String {
        val b = prefs.best(GAME_ID, lowerIsBetter = true)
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
        setOnClickListener { newGame() }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}