package com.qr2017.game.memory

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 记忆翻牌。
 *
 * 成绩用「步数」不用时间：翻牌是纯记忆游戏，计时只会逼人乱点。
 * 步数才反映"你到底记住了几张"。
 *
 * 不匹配的两张牌**不立刻翻回去** —— 先晾 650ms。
 * 一判定就关的话，玩家连第二张是什么都没看清，等于白翻一张。
 */
class MatchActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "memory"
        /** 不匹配时停留多久再翻回。短了看不清，长了拖沓。 */
        const val PEEK_MS = 650L
    }

    /** 四档难度：格子越多越难，排行榜分开记。 */
    private class Level(val name: String, val cols: Int, val rows: Int)

    private val levels = listOf(
        Level("4×4", 4, 4),
        Level("4×6", 4, 6),
        Level("5×6", 5, 6),
        Level("6×6", 6, 6)
    )

    private var levelIndex = 0
    private lateinit var game: MatchGame
    private lateinit var view: MatchView
    private lateinit var tvMoves: TextView
    private lateinit var tvLeft: TextView
    private val levelChips = ArrayList<TextView>()
    private val handler = Handler(Looper.getMainLooper())

    private val sp by lazy { getSharedPreferences("memory", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var roundRecorded = false
    private var roundAt = System.currentTimeMillis()
    /** 判定期间锁住输入，否则玩家手快会点出第三张。 */
    private var locked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, levels.size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        // ---------- 顶栏 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvMoves = stat("步数 0")
        tvLeft = stat("剩 0 对")
        header.addView(tvMoves, weight())
        header.addView(restartBtn())
        header.addView(tvLeft, weight())
        root.addView(header)

        // ---------- 难度 ----------
        val levelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        for ((i, lv) in levels.withIndex()) {
            val b = chip(lv.name) { setLevel(i) }
            levelChips.add(b)
            levelRow.addView(b, weight())
            if (i < levels.size - 1) levelRow.addView(hgap(dp(6)))
        }
        root.addView(levelRow)

        // ---------- 棋盘 ----------
        view = MatchView(this)
        view.onTap = { i -> onTap(i) }
        val holder = FrameLayout(this).apply { foregroundGravity = Gravity.CENTER }
        // 必须是 MATCH_PARENT：WRAP_CONTENT 时容器先量子 View 再撑自己，
        // 高度拿不到真实剩余空间（扫雷踩过这个坑）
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

        root.addView(TextView(this).apply {
            text = "点开两张，花色相同就消掉"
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

        paintChips()
        newGame()
    }

    override fun onDestroy() {
        super.onDestroy()
        // 关页面时把挂着的延时回调撤掉，否则 650ms 后它还会摸已经销毁的 View
        handler.removeCallbacksAndMessages(null)
        fx.release()
    }

    override fun onPause() {
        super.onPause()
        sp.edit().putInt("level", levelIndex).apply()
    }

    // ---------- 逻辑 ----------

    private fun onTap(i: Int) {
        if (locked) return
        val r = game.flip(i)
        view.invalidate()
        when (r) {
            MatchGame.Result.IGNORED -> Unit
            MatchGame.Result.OPENED -> {
                fx.buzz(8)
                refreshStats()
            }
            MatchGame.Result.MATCHED -> {
                fx.buzz(18)
                // 配对成功是这游戏唯一"做对了"的时刻，得有声音；
                // 只震不响的话戴耳机玩的人会以为没反馈。
                fx.beep(Fx.Kind.EAT)
                refreshStats()
                if (game.isSolved()) onSolved()
            }
            MatchGame.Result.MISMATCH -> {
                // 先让两张牌都亮着，等玩家看完再翻回去
                locked = true
                handler.postDelayed({
                    game.closeMismatch()
                    locked = false
                    view.invalidate()
                    refreshStats()
                }, PEEK_MS)
            }
        }
    }

    private fun onSolved() {
        fx.beep(Fx.Kind.SCORE)
        val rank = recordRound()
        AlertDialog.Builder(this)
            .setTitle("全部配对完成")
            .setMessage(
                "用了 ${game.moves} 步" +
                    if (rank == 1) "（新纪录！）" else if (rank > 0) "（第 $rank 名）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    private fun newGame() {
        handler.removeCallbacksAndMessages(null)
        locked = false
        roundRecorded = false
        roundAt = System.currentTimeMillis()
        val lv = levels[levelIndex]
        game = MatchGame(lv.cols, lv.rows)
        view.game = game
        view.requestLayout()
        view.invalidate()
        refreshStats()
    }

    private fun refreshStats() {
        tvMoves.text = "步数 ${game.moves}"
        tvLeft.text = "剩 ${game.pairCount - game.matchedCount() / 2} 对"
    }

    private fun recordRound(): Int {
        if (roundRecorded || game.moves <= 0) return 0
        // 每档单独一个榜：4×4 用 20 步和 6×6 用 20 步完全不是一回事。
        // 键就直接拼在 GAME_ID 后面，不另建对象 —— 少一层就少一处能拼错的地方。
        val rank = prefs.addRecord(
            "$GAME_ID/$levelIndex", game.moves, roundAt, lowerIsBetter = true
        )
        roundRecorded = true
        return rank
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        paintChips()
        newGame()
    }

    private fun paintChips() {
        for ((i, b) in levelChips.withIndex()) {
            b.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            b.setBackgroundColor(
                Palette.p(if (i == levelIndex) "#332C2A33" else "#00000000")
            )
        }
    }

    // ---------- 小控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun restartBtn(): TextView = TextView(this).apply {
        text = "重来"
        setTextColor(Palette.p("#EDC22E"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(4), dp(12), dp(4))
        isClickable = true
        setOnClickListener { newGame() }
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(Palette.p("#9A98A6"))
        setPadding(0, dp(8), 0, dp(8))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun hgap(v: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(v, 1)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
