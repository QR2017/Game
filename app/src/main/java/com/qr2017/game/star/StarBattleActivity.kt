package com.qr2017.game.star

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
import com.qr2017.game.Games
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs

/**
 * 星之战界面。
 *
 * 题目来自内置题库（[StarPuzzles]），**不在手机上现场生成** ——
 * 10×10 用局部搜索要跑十几秒，让玩家等着出题不值当。
 */
class StarBattleActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "starbattle"
        const val KEY_STAR = "starbattle"

        /** 三档难度。顺序必须和 [Games.STAR_BOARDS] 一致。 */
        val SIZES = intArrayOf(6, 8, 10, 8)
        // 每行/每列/每区放几颗星。双星是独立玩法，不是难度档 ——
        // 每行两个位置让组合数从 n 涨到 C(n,2)²，推理方式完全不同。
        val PER = intArrayOf(1, 1, 1, 2)
        val NAMES = arrayOf("6×6 入门", "8×8 标准", "10×10 高级", "8×8 双星")
    }

    private var levelIndex = 0
    private var puzzleIndex = 0
    private lateinit var game: StarBattle
    private lateinit var view: StarView
    private lateinit var tvTime: TextView
    private lateinit var tvStars: TextView

    /**
     * 三个难度按钮。必须留着引用 ——
     * 原来只在 onCreate 里给选中项上色，setLevel 换了棋盘却没动颜色，
     * 表现就是"点了 8×8，棋盘变了，但高亮还停在 6×6"。
     */
    private val levelChips = ArrayList<TextView>()

    /** 底部规则说明。切难度时要跟着改文案（单星一颗 / 双星两颗）。 */
    private lateinit var tvRule: TextView

    /** 秒表。第一颗星落下才开始走。 */
    private var seconds = 0
    private var running = false
    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            seconds++
            tvTime.text = fmt(seconds)
            ticker.postDelayed(this, 1000)
        }
    }

    private val sp by lazy { getSharedPreferences(KEY_STAR, Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx
    private var solved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        levelIndex = sp.getInt("level", 0).coerceIn(0, SIZES.size - 1)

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
        tvStars = stat("0/" + (SIZES[levelIndex] * PER[levelIndex]))
        tvTime = stat("000")
        header.addView(tvStars, weight())
        header.addView(TextView(this).apply {
            text = "🙂"
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(6), dp(18), dp(6))
            setBackgroundColor(Palette.p("#2C2A33"))
            isClickable = true
            setOnClickListener { confirmRestart() }
        })
        header.addView(tvTime, weight())
        root.addView(header)

        // ---------- 难度 ----------
        val levelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        for (i in SIZES.indices) {
            val b = chip(NAMES[i]) { setLevel(i) }
            levelChips.add(b)
            levelRow.addView(b, weight())
            if (i < SIZES.size - 1) levelRow.addView(hgap(dp(6)))
        }
        paintLevelChips()
        root.addView(levelRow)

        // ---------- 棋盘 ----------
        view = StarView(this)
        val holder = FrameLayout(this).apply { foregroundGravity = Gravity.CENTER }
        holder.addView(view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        root.addView(holder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---------- 提示 ----------
        root.addView(TextView(this).apply {
            text = "点一下放星 · 再点变叉 · 按住打叉 · 滑动批量标记"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })
        // 规则提示必须随难度变 —— 只建一次的话，切到双星还写着"各一颗星"，
        // 玩家会按错规则做，而且完全不报错。所以存成字段，切档时刷新。
        tvRule = TextView(this).apply {
            setTextColor(Palette.p("#4E4C58"))
            textSize = 11f
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(0, dp(4), 0, 0)
        }
        root.addView(tvRule)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(14), dp(12) + bars.top, dp(14), dp(14) + bars.bottom)
            insets
        }
        setContentView(root)

        fx = Fx(this)
        // 空 lambda 会让「点一下」什么反馈都没有：星星计数不更新、
        // 计时器不启动、赢了也不弹窗 —— 而且完全不报错，只能靠玩才发现。
        view.onMark = { onMarked() }
        newPuzzle()
    }

    // ---------- 局面 ----------

    private fun newPuzzle() {
        stopTimer()
        seconds = 0
        tvTime.text = fmt(0)
        solved = false

        val n = SIZES[levelIndex]
        val per = PER[levelIndex]
        val list = puzzleList()
        if (list.isEmpty()) {
            // 题库缺失时别崩 —— 说清楚怎么回事比白屏好
            AlertDialog.Builder(this)
                .setTitle("题库缺失")
                .setMessage("$n×$n 的题目没有打包进来，请报告这个问题。")
                .setPositiveButton("退出") { _, _ -> finish() }
                .setCancelable(false)
                .show()
            return
        }
        // 按"上次玩到第几题"往下走，而不是每次随机 ——
        // 随机会出现连续抽到同一题，玩家会以为卡住了
        val total = list.size
        puzzleIndex = sp.getInt(puzzleKey(), 0).coerceIn(0, total - 1)
        val (regionStr, _) = list[puzzleIndex]

        val regions = IntArray(n * n) { Character.getNumericValue(regionStr[it]) }
        // 内置题的编号是 0..n-1，但不必连续；按出现顺序重编号，
        // 否则颜色表可能取到不连续的槽位，视觉上两区同色
        game = StarBattle(n, normalize(regions, n), per)
        view.game = game
        view.invalidate()
        refreshStars()
    }

    /**
     * 题库进度用的键。
     *
     * **必须按 levelIndex 而不是 n**：8×8 单星和 8×8 双星都是 8×8，
     * 用 n 做键会共用同一份进度 —— 在单星里玩到第 20 题，
     * 切到双星直接跳到第 20 题，而且切换回去进度也乱了。
     */
    private fun puzzleKey(): String = "puzzle_$levelIndex"

    /**
     * 当前档位的题库。
     *
     * 必须按 **per** 分流，不能只看 n：8×8 单星和 8×8 双星都是 n=8，
     * 按 n 取会把双星档接到单星题库上。两份题库碰巧都是 30 题，
     * 所以取错了也不越界、不报错，只是题目和规则对不上 —— 最难查的那种。
     */
    private fun puzzleList(): List<Pair<String, String>> =
        if (PER[levelIndex] == 1)
            StarPuzzles.of(SIZES[levelIndex]).map { it.r to it.s }
        else
            StarPuzzles2.of(SIZES[levelIndex]).map { it.r to it.s }

    /** 把区域编号映射成 0..n-1 的连续编号。 */
    private fun normalize(regions: IntArray, n: Int): IntArray {
        val map = HashMap<Int, Int>()
        val out = IntArray(regions.size)
        var next = 0
        for (i in regions.indices) {
            val old = regions[i]
            val v = map.getOrPut(old) { next++ }
            out[i] = v.coerceAtMost(n - 1)
        }
        return out
    }

    private fun refreshStars() {
        // 双星时总数是 n*per，不是 n
        tvStars.text = "${game.starCount()}/${game.n * game.per}"
    }

    private fun startTimerIfNeeded() {
        // 闸门关着不计时：星战（Star Battle）的用时是成绩
        if (!startGateOpen) return
        if (running || solved) return
        running = true
        ticker.postDelayed(tick, 1000)
    }

    private fun stopTimer() {
        running = false
        ticker.removeCallbacks(tick)
    }

    /** 闸门开合。星战没有 AI、没有下落，唯一受影响的就是计时器。 */
    override fun onStartGateChanged(started: Boolean) {
        if (!this::game.isInitialized) return
        if (started) {
            // 从按下开始那一刻重新计时，别把"看规则"的时间算进成绩
            seconds = 0
            tvTime.text = fmt(0)
            startTimerIfNeeded()
        } else {
            stopTimer()
        }
    }

    private fun fmt(s: Int): String = s.toString().padStart(3, '0')

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        levelIndex = i
        sp.edit().putInt("level", i).apply()
        paintLevelChips()
        newPuzzle()
    }

    /** 把选中态刷到三个按钮上。任何改动 levelIndex 的地方都要调它。 */
    private fun paintLevelChips() {
        for ((i, b) in levelChips.withIndex()) {
            val on = i == levelIndex
            b.setTextColor(Palette.p(if (on) "#EDC22E" else "#9A98A6"))
            b.setBackgroundColor(Palette.p(if (on) "#3A3140" else "#00000000"))
        }
        if (::tvRule.isInitialized) {
            tvRule.text = if (PER[levelIndex] == 1)
                "每行、每列、每个颜色区各一颗星\n两颗星不能相邻（斜角也不行）"
            else
                "每行、每列、每个颜色区各两颗星\n任意两颗星都不能相邻（斜角也不行）"
        }
    }

    /** 每次标记后调用。由 StarView 的触摸回调触发。 */
    private fun onMarked() {
        startTimerIfNeeded()
        refreshStars()
        view.invalidate()
        val bad = game.conflicts()
        if (bad.isNotEmpty()) {
            fx.buzz(8)
        }
        if (game.isSolved() && !solved) {
            solved = true
            stopTimer()
            fx.beep(Fx.Kind.SCORE)
            showWin()
        }
    }

    private fun showWin() {
        val key = Games.key(GAME_ID, Games.STAR_BOARDS[levelIndex])
        val best = prefs.best(key, lowerIsBetter = true)
        val isRecord = best == 0 || seconds < best
        if (seconds > 0) {
            prefs.addRecord(key, seconds, System.currentTimeMillis(), lowerIsBetter = true)
        }
        AlertDialog.Builder(this)
            .setTitle("解出来了")
            .setMessage(
                "用时 ${fmt(seconds)} 秒" +
                    if (isRecord) "\n\n新纪录！（上次 ${if (best == 0) "无" else "${fmt(best)} 秒"}）" else ""
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("下一题") { _, _ ->
                val total = puzzleList().size
                val next = (puzzleIndex + 1) % total
                sp.edit().putInt(puzzleKey(), next).apply()
                newPuzzle()
            }
            .show()
    }

    private fun confirmRestart() {
        if (game.starCount() == 0) {
            newPuzzle()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("换一题？")
            .setMessage("当前进度会丢失，换一道新题。")
            .setNegativeButton("继续解", null)
            .setPositiveButton("换题") { _, _ ->
                val total = puzzleList().size
                if (total > 1) {
                    val next = (puzzleIndex + 1) % total
                    sp.edit().putInt(puzzleKey(), next).apply()
                }
                newPuzzle()
            }
            .show()
    }

    override fun onPause() {
        super.onPause()
        stopTimer()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    // ---------- 控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 18f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.p("#2C2A33"))
        setPadding(dp(10), dp(6), dp(10), dp(6))
    }

    private fun chip(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Palette.p("#9A98A6"))
        textSize = 12f
        gravity = Gravity.CENTER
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
