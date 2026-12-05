package com.qr2017.game.sudoku

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
 * 数独。
 *
 * 成绩用「用时」不用步数：数独的乐趣就是慢慢推，
 * 数步数只会逼人乱填。用时是这类推理游戏公认的衡量方式。
 *
 * 三档难度各排各的榜 —— 简单 3 分钟和困难 3 分钟完全不是一回事。
 */
class SudokuActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "sudoku"
        /** 提示最多用几次。给个上限，否则"提示"会让排行榜失去意义。 */
        const val MAX_HINTS = 3
    }

    private val levels = listOf("简单", "中等", "困难")

    private var levelIndex = 0
    private var puzzleIndex = 0
    private lateinit var game: Sudoku
    private lateinit var view: SudokuView
    private lateinit var tvTime: TextView
    private lateinit var tvLeft: TextView
    private lateinit var btnNotes: TextView
    private val levelChips = ArrayList<TextView>()
    private val handler = Handler(Looper.getMainLooper())

    private val sp by lazy { getSharedPreferences("sudoku", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var notesMode = false
    private var hintsLeft = MAX_HINTS
    private var startAt = 0L
    private var elapsed = 0L
    private var running = false
    private var solved = false

    /** 每秒刷一次计时。用 Handler 不用 Timer：Timer 在自己的线程上，回来还得 post。 */
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            elapsed = SystemClock.elapsedRealtime() - startAt
            tvTime.text = fmt(elapsed)
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, levels.size - 1)
        puzzleIndex = sp.getInt("puzzle_$levelIndex", 0)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        // ---------- 顶栏：时间 / 剩余 / 重来 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvLeft = stat("剩 0")
        tvTime = stat("00:00")
        header.addView(tvLeft, weight())
        header.addView(restartBtn())
        header.addView(tvTime, weight())
        root.addView(header)

        // ---------- 难度 ----------
        val levelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }
        for ((i, name) in levels.withIndex()) {
            val b = chip(name) { setLevel(i) }
            levelChips.add(b)
            levelRow.addView(b, weight())
            if (i < levels.size - 1) levelRow.addView(hgap(dp(6)))
        }
        root.addView(levelRow)

        // ---------- 棋盘 ----------
        view = SudokuView(this)
        view.onPick = { i -> onPick(i) }
        val holder = FrameLayout(this).apply { foregroundGravity = Gravity.CENTER }
        // 撑满容器，高度才会真实下发（扫雷踩过的坑）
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

        // ---------- 数字键盘 ----------
        // 1~9 一排排不下（9 个按钮在竖屏每格才 30dp，手指点不准），
        // 分两行：1~5 一行、6~9 + 擦除 一行
        val pad1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        for (n in 1..5) pad1.addView(keyBtn(n.toString()) { onDigit(n) }, weightWithGap())
        root.addView(pad1)

        val pad2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        for (n in 6..9) pad2.addView(keyBtn(n.toString()) { onDigit(n) }, weightWithGap())
        pad2.addView(keyBtn("擦") { onErase() }, weightWithGap())
        root.addView(pad2)

        // ---------- 辅助按钮 ----------
        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        btnNotes = toolBtn("笔记 关") { toggleNotes() }
        tools.addView(btnNotes, weightWithGap())
        tools.addView(toolBtn("提示 $hintsLeft") { useHint() }, weightWithGap())
        tools.addView(toolBtn("换一题") { nextPuzzle() }, weightWithGap())
        root.addView(tools)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(10) + bars.top, dp(12), dp(12) + bars.bottom)
            insets
        }
        setContentView(root)

        paintChips()
        newPuzzle()
    }

    override fun onPause() {
        super.onPause()
        running = false
        handler.removeCallbacks(tick)
        sp.edit().putInt("level", levelIndex).apply()
    }

    /**
     * 闸门开合。数独没有 AI、没有下落，唯一受影响的就是计时器 ——
     * 但计时是成绩，所以还是要在按下开始那一刻才起算。
     */
    override fun onStartGateChanged(started: Boolean) {
        if (!this::game.isInitialized) return
        if (started) {
            elapsed = 0L
            startAt = SystemClock.elapsedRealtime()
            running = true
            handler.removeCallbacks(tick)
            handler.post(tick)
        } else {
            running = false
            handler.removeCallbacks(tick)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!startGateOpen) return
        if (!solved && !running) {
            // 从后台回来接着计时，把离开的那段补上
            startAt = SystemClock.elapsedRealtime() - elapsed
            running = true
            handler.post(tick)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // 计时回调挂在这个 Activity 的 Handler 上，不撤掉会一直转
        handler.removeCallbacksAndMessages(null)
        fx.release()
    }

    // ---------- 交互 ----------

    private fun onPick(i: Int) {
        view.selected = i
        // 选已有的格子时不自动做任何事 —— 玩家可能只是想看这一行有什么
    }

    private fun onDigit(n: Int) {
        val i = view.selected
        if (i < 0) {
            toast("先点一个格子")
            return
        }
        if (game.isFixed(i)) {
            fx.buzz(20)
            return
        }
        if (notesMode) {
            // 笔记模式：填数字没意义，记候选
            game.toggleNote(i, n)
            view.invalidate()
            return
        }
        if (game.value(i) == n) {
            // 再按一次同一个数 = 擦掉，比去点"擦"快
            game.clear(i)
        } else {
            if (!game.set(i, n)) return
        }
        view.invalidate()
        refreshStats()
        if (game.isSolved()) onSolved()
    }

    private fun onErase() {
        val i = view.selected
        if (i < 0) return
        if (game.isFixed(i)) {
            fx.buzz(20)
            return
        }
        game.clear(i)
        game.clearNotes(i)
        view.invalidate()
        refreshStats()
    }

    private fun toggleNotes() {
        notesMode = !notesMode
        btnNotes.text = if (notesMode) "笔记 开" else "笔记 关"
        btnNotes.setTextColor(Palette.p(if (notesMode) "#EDC22E" else "#9A98A6"))
    }

    /**
     * 填一个提示格。
     *
     * 从「空格里优先选候选最少的」—— 那是玩家自己也会先看的地方，
     * 提示落在那里最不突兀。直接按答案填。
     */
    private fun useHint() {
        if (hintsLeft <= 0) {
            toast("提示用完了（每局 $MAX_HINTS 次）")
            return
        }
        var target = -1
        var bestCount = 99
        for (i in 0 until Sudoku.SIZE) {
            if (game.value(i) != Sudoku.EMPTY) continue
            var count = 0
            for (v in 1..9) if (game.hasNote(i, v)) count++
            // 没记候选的按 9 算
            if (count == 0) count = 9
            if (count < bestCount) {
                bestCount = count
                target = i
            }
        }
        if (target < 0) {
            toast("没有空格了")
            return
        }
        game.set(target, game.answer[target] - '0')
        game.clearNotes(target)
        view.selected = target
        view.invalidate()
        hintsLeft--
        refreshStats()
        // 按钮上的数字一起改
        updateHintButton()
        fx.buzz(12)
        if (game.isSolved()) onSolved()
    }

    private fun updateHintButton() {
        // 提示按钮在 tools 行第 2 个
        val row = btnNotes.parent as? LinearLayout ?: return
        val b = row.getChildAt(1) as? TextView ?: return
        b.text = "提示 $hintsLeft"
    }

    private fun nextPuzzle() {
        val list = SudokuPuzzles.of(levelIndex)
        puzzleIndex = (puzzleIndex + 1) % list.size
        sp.edit().putInt("puzzle_$levelIndex", puzzleIndex).apply()
        newPuzzle()
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        running = false
        handler.removeCallbacks(tick)
        elapsed = SystemClock.elapsedRealtime() - startAt
        fx.beep(Fx.Kind.SCORE)

        // 用时记成秒。提示用得多的局照样上榜 —— 那是玩家自己的选择，
        // 但会记录在成绩里，榜上看得到
        val secs = (elapsed / 1000).toInt()
        val rank = if (secs > 0)
            prefs.addRecord("$GAME_ID/$levelIndex", secs, System.currentTimeMillis(), lowerIsBetter = true)
        else 0

        // 分段拼再合：直接写成一串 `a + if(...) x else y + c`，
        // Kotlin 会把后半截并进 else 分支，用提示时"第 N 名"就丢了
        val hintPart =
            if (hintsLeft < MAX_HINTS) "（用了 ${MAX_HINTS - hintsLeft} 次提示）" else ""
        val rankPart =
            when {
                rank == 1 -> "\n新纪录！"
                rank > 0 -> "\n第 $rank 名"
                else -> ""
            }
        AlertDialog.Builder(this)
            .setTitle("完成了")
            .setMessage("用时 ${fmt(elapsed)}$hintPart$rankPart")
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("下一题") { _, _ -> nextPuzzle() }
            .show()
    }

    private fun newPuzzle() {
        handler.removeCallbacks(tick)
        solved = false
        notesMode = false
        hintsLeft = MAX_HINTS
        updateHintButton()
        btnNotes.text = "笔记 关"
        btnNotes.setTextColor(Palette.p("#9A98A6"))

        val list = SudokuPuzzles.of(levelIndex)
        if (puzzleIndex >= list.size) puzzleIndex = 0
        val p = list[puzzleIndex]
        game = Sudoku(p.givens, p.answer)
        view.game = game
        view.selected = -1
        view.requestLayout()
        view.invalidate()

        elapsed = 0L
        startAt = SystemClock.elapsedRealtime()
        // 闸门关着就先别计时：数独的用时是成绩，不能让"看规则"的时间算进去
        running = startGateOpen
        if (running) handler.post(tick)
        refreshStats()
    }

    private fun refreshStats() {
        tvLeft.text = "剩 ${game.emptyCount()}"
        tvTime.text = fmt(elapsed)
    }

    private fun setLevel(i: Int) {
        if (i == levelIndex) return
        levelIndex = i
        puzzleIndex = sp.getInt("puzzle_$i", 0)
        sp.edit().putInt("level", i).apply()
        paintChips()
        newPuzzle()
    }

    private fun paintChips() {
        for ((i, b) in levelChips.withIndex()) {
            b.setTextColor(Palette.p(if (i == levelIndex) "#EDC22E" else "#9A98A6"))
            b.setBackgroundColor(
                Palette.p(if (i == levelIndex) "#332C2A33" else "#00000000")
            )
        }
    }

    private fun fmt(ms: Long): String {
        val s = (ms / 1000).toInt()
        return "%02d:%02d".format(s / 60, s % 60)
    }

    // ---------- 小控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 15f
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
        setOnClickListener { newPuzzle() }
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(Palette.p("#9A98A6"))
        setPadding(0, dp(7), 0, dp(7))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun keyBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 22f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Palette.p("#F2F1F5"))
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.p("#2C2A33"))
        setPadding(0, dp(10), 0, dp(10))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun toolBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        setTextColor(Palette.p("#9A98A6"))
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.p("#241F2B"))
        setPadding(0, dp(9), 0, dp(9))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    /** 键盘按钮要留缝，直接 weight 会挨在一起。 */
    private fun weightWithGap() = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    ).apply { setMargins(dp(3), 0, dp(3), 0) }

    private fun hgap(v: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(v, 1)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()
}
