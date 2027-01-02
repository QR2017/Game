package com.qr2017.game.mergefall

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.Games
import com.qr2017.game.core.Fx
import com.qr2017.game.core.NumberLabel
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.Records
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ScoreEntry
import com.qr2017.game.core.ThemedActivity

/**
 * 「爱合成」界面。
 *
 * ## 交互
 *
 * 只有两种操作：**点某一列**把候补推上去，或**点底部的候补卡片**换用另一个数字。
 * 没有滑动、没有长按 —— 这个游戏的乐趣在"往哪一列放"，不在手势。
 *
 * 候选卡片在棋盘下面、最靠手的位置：拇指落点就是操作点，
 * 视线不用在上半屏和下半屏之间来回跳（2048 那次改版也是这个理由）。
 */
class MergeFallActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "mergefall"
        const val SP = "mergefall"
    }

    private lateinit var game: MergeFall
    private lateinit var view: MergeFallView
    private lateinit var tvScore: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvMin: TextView
    private lateinit var tvMax: TextView
    private lateinit var candBox: LinearLayout
    private lateinit var candCards: List<TextView>
    private lateinit var tvHammer: TextView
    private lateinit var tvHint: TextView

    /** 锤子模式开没开。开着时点格子是敲棋，不是落子。 */
    private var hammerMode = false

    private val sp by lazy { getSharedPreferences(SP, Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    /** 本局开始时间。同分排序用，一局只取一次。 */
    private var roundStart = System.currentTimeMillis()

    /** 本局是否已经进榜 —— 防止结束/重开/看榜三处重复记同一局。 */
    private var roundRecorded = false

    /** 撤销：只留一步，存整份局面字符串。 */
    private var undoSnap: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        // ---------- 顶栏 ----------
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvScore = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        head.addView(tvScore, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tvHammer = textBtn("🔨 0") { toggleHammer() }
        head.addView(tvHammer)
        head.addView(textBtn("撤销") { undo() })
        head.addView(textBtn("重开") { confirmRestart() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        // ---------- 两个数字小标签 ----------
        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }
        tvBest = metaLabel("")
        tvMin = metaLabel("")
        tvMax = metaLabel("")
        meta.addView(tvBest, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        meta.addView(tvMin, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        meta.addView(tvMax, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(meta)

        // ---------- 棋盘 ----------
        view = MergeFallView(this)
        val holder = FrameLayout(this)
        holder.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        root.addView(
            holder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // ---------- 候选 ----------
        tvHint = TextView(this).apply {
            text = "点一列，把这个数字推上去 · 下一颗会提前显示在第二格"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(6))
        }
        root.addView(tvHint)

        candBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val c0 = candCard(0)
        val c1 = candCard(1)
        candCards = listOf(c0, c1)
        candBox.addView(c0)
        candBox.addView(c1)
        root.addView(candBox)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(10), dp(10) + bars.top, dp(10), dp(10) + bars.bottom)
            insets
        }
        setContentView(root)

        view.onChanged = { merged, gain ->
            refresh()
            if (merged) {
                fx.buzz(8)
                if (gain > 0) fx.beep(Fx.Kind.EAT)
            }
        }
        view.onOver = { showOver() }
        view.onSmashed = {
            // 敲完之后关掉锤子模式：一把一把点，避免连续误敲
            setHammerMode(false)
            refresh()
            fx.buzz(12)
        }

        restoreOrNew()
    }

    // ---------- 存档 ----------

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val g = MergeFall()
            // 读回来还得能接着玩：已经结束的局面存了就等于"一打开就是死盘"，
            // 那正是 2048 当初被报 bug 的那个现象
            if (g.deserialize(saved) && !g.over && g.tileCount() > 0) {
                adopt(g)
                return
            }
        }
        newGame()
    }

    private fun adopt(g: MergeFall) {
        game = g
        undoSnap = null
        roundStart = System.currentTimeMillis()
        roundRecorded = false
        view.game = g
        view.resetAnim()
        // 换局/读档后必须退出敲击状态：旧局里开着的锤子模式带到新盘上，
        // 玩家第一次点列就会变成"敲棋"，白瞎一把锤子。
        setHammerMode(false)
        refresh()
    }

    private fun newGame() {
        if (::game.isInitialized) recordRound()
        adopt(MergeFall())
        tvScore.text = "0"
    }

    override fun onPause() {
        super.onPause()
        if (!::game.isInitialized) return
        // 结束局不存：存了下次打开就是一个走不动的盘
        if (!game.over && game.tileCount() > 0 && !roundRecorded) {
            sp.edit().putString("board", game.serialize()).apply()
        } else {
            sp.edit().remove("board").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    // ---------- 界面刷新 ----------

    private fun refresh() {
        tvScore.text = NumberLabel.full(game.score)
        tvBest.text = "最高 ${NumberLabel.short(best())}"
        tvMin.text = "最小出 ${NumberLabel.short(game.minTile)}"
        tvMax.text = "最大 ${NumberLabel.short(game.maxEver)}"
        tvHammer.text = "🔨 ${game.hammers}"
        // 没锤子的时候按钮变暗：点它只会 toast 一句，不如先让玩家看出来
        tvHammer.setTextColor(
            if (game.hammers > 0) Palette.p("#F2F1F5") else Palette.p("#5A5866")
        )
        for (i in 0..1) {
            val card = candCards[i]
            card.text = NumberLabel.short(game.candidate(i))
            // 第 0 格是**下一颗要落的**（队首），高亮它；两格都不能点 ——
            // 跟俄罗斯方块一样，牌是系统按顺序发的，不能自己挑。
            val next = i == 0
            card.setTextColor(if (next) Palette.onAccent else Palette.text)
            card.alpha = if (next) 1f else 0.55f
            card.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(if (next) Palette.accent else Palette.i(0xFF2C2A33.toInt()))
            }
        }
    }

    private fun best(): Long = prefs.best(GAME_ID, lowerIsBetter = false).toLong()

    private fun scores(): List<ScoreEntry> = prefs.records(GAME_ID)

    // ---------- 操作 ----------

    /**
     * 开关锤子模式。
     *
     * 为什么要单独一个模式、而不是「长按敲棋」：这个游戏里点列的频率极高，
     * 长按误触的代价是把辛辛苦苦攒的锤子敲在一颗不该敲的棋上。
     * 一个显式的开关，点错了再点一下关掉就行，不会动用道具。
     */
    private fun toggleHammer() {
        if (game.hammers <= 0) {
            toast("还没有锤子 —— 刷新最大数字才奖励一把")
            return
        }
        setHammerMode(!hammerMode)
    }

    private fun setHammerMode(on: Boolean) {
        hammerMode = on && game.hammers > 0
        view.hammerMode = hammerMode
        tvHammer.setTextColor(
            if (hammerMode) Palette.accent
            else if (game.hammers > 0) Palette.p("#F2F1F5") else Palette.p("#5A5866")
        )
        tvHint.text = if (hammerMode) {
            "点一颗棋敲掉它 · 再点一次 🔨 取消"
        } else {
            "点一列，把这个数字推上去"
        }
        if (hammerMode) fx.buzz(6)
    }

    private fun undo() {
        val snap = undoSnap
        if (snap == null) {
            toast("没有可撤销的操作")
            return
        }
        val g = MergeFall()
        if (!g.deserialize(snap)) {
            toast("存档读不回来了")
            return
        }
        game = g
        undoSnap = null
        view.game = g
        view.resetAnim()
        setHammerMode(false)
        refresh()
    }

    private fun confirmRestart() {
        if (game.score <= 0) {
            recordRound()
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前 ${NumberLabel.full(game.score)} 分会进榜，然后开新局。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重开") { _, _ ->
                recordRound()
                newGame()
            }
            .show()
    }

    /**
     * 把这一局记进榜。只在分数 > 0 且没记过时记。
     *
     * 三处会调：结束、主动重开、看榜。后两个必须有 —— 大多数对局是
     * 玩累了主动收的，只在死局时记等于大部分成绩上不了榜。
     */
    private fun recordRound(): Int {
        if (roundRecorded || !::game.isInitialized || game.score <= 0) return 0
        val v = game.score.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val rank = prefs.addRecord(GAME_ID, v, roundStart, lowerIsBetter = false)
        roundRecorded = true
        tvBest.text = "最高 ${NumberLabel.short(best())}"
        return rank
    }

    private fun showOver() {
        val qualified = !roundRecorded &&
            Records.qualifies(scores(), game.score.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), false)
        val rank = recordRound()
        sp.edit().remove("board").apply()
        AlertDialog.Builder(this)
            .setTitle("没有可以合并的格子了")
            .setMessage(
                "本局 ${NumberLabel.full(game.score)} 分" +
                    when {
                        rank == 1 -> "（新纪录！）"
                        qualified && rank > 0 -> "（第 $rank 名）"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNeutralButton("看排行榜") { _, _ -> showLeaderboard() }
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    private fun showLeaderboard() {
        recordRound()
        val list = scores()
        if (list.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("排行榜")
                .setMessage("还没有成绩。推几个数字上来就有了。")
                .setPositiveButton("好", null)
                .show()
            return
        }
        val sb = StringBuilder()
        for ((i, e) in list.withIndex()) {
            val mark = if (i == 0) "🥇 " else "  "
            val mine = if (e.value.toLong() == game.score && e.at == roundStart) " ←本局" else ""
            sb.append(mark).append(i + 1).append(".  ")
                .append(NumberLabel.full(e.value.toLong()).padStart(8))
                .append(mine)
                .append("\n")
        }
        AlertDialog.Builder(this)
            .setTitle("排行榜 · 本机最好的 ${list.size} 局")
            .setMessage(sb.toString().trimEnd())
            .setPositiveButton("关闭", null)
            .show()
    }

    // ---------- 小控件 ----------

    private fun metaLabel(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#9A98A6"))
        textSize = 12f
        gravity = Gravity.CENTER
    }

    /**
     * 候补卡片。**不可点击**（用户 2027-01-02 明确）：
     * 牌由系统按顺序发，玩家只能决定往哪一列放 —— 这是俄罗斯方块的节奏。
     *
     * 高亮的是队首（下一颗要落的那颗），后面那颗暗一档、看得出是“接下来”。
     */
    private fun candCard(idx: Int): TextView = TextView(this).apply {
        text = ""
        textSize = 24f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minWidth = dp(96)
        setPadding(dp(18), dp(12), dp(18), dp(12))
        isClickable = false
        isFocusable = false
        val p = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        p.setMargins(dp(10), 0, dp(10), 0)
        layoutParams = p
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 13f
        setPadding(dp(7), dp(6), dp(7), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()
}
