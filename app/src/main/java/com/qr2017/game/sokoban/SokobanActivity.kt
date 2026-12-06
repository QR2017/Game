package com.qr2017.game.sokoban

import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.HintRunner

/**
 * 推箱子。
 *
 * 12 关内置，成绩用「步数」。
 * 每关一个榜 —— 第 1 关 10 步和第 12 关 19 步没法比。
 */
class SokobanActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "sokoban"
    }

    private var levelIndex = 0
    private lateinit var game: Sokoban
    private lateinit var view: SokobanView
    private lateinit var tvMoves: TextView
    private lateinit var tvLevel: TextView

    private val sp by lazy { getSharedPreferences("sokoban", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var solved = false
    private var roundAt = System.currentTimeMillis()
    /** 死局提示只弹一次，否则每走一步都弹。 */
    private var deadlockWarned = false
    private lateinit var tvHint: TextView
    private lateinit var tvHintBtn: TextView
    private var hintOn = false
    private var hintsUsed = 0
    /** 提示要后台算（BFS 最多几十万状态），走共享调度器，单线程排队 + 结果代号。 */
    private val hintRunner = HintRunner<SokobanSolver.Step>("sokoban-hint")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        levelIndex = sp.getInt("level", 0).coerceIn(0, SokobanLevels.total - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        // ---------- 顶栏 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvMoves = stat("步数 0")
        tvLevel = stat("")
        header.addView(tvMoves, weight())
        header.addView(restartBtn())
        header.addView(tvLevel, weight())
        root.addView(header)

        // ---------- 导航 ----------
        // 12 关用一排会挤，直接做「上一关 / 下一关」两个按钮，
        // 比一堆小方块好点，也不占高度
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }
        nav.addView(navBtn("‹ 上一关") { switchLevel(-1) }, weightWithGap())
        nav.addView(navBtn("重来") { restartLevel() }, weightWithGap())
        nav.addView(navBtn("撤销") { undo() }, weightWithGap())
        nav.addView(navBtn("下一关 ›") { switchLevel(1) }, weightWithGap())
        root.addView(nav)

        // ---------- 提示 ----------
        //
        // 放在导航下面、棋盘上面：提示文字要挨着棋盘看，
        // 塞在顶栏会被「步数 / 重来 / 关卡」挤掉。
        val hintRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#00C2D1"))
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
        }
        hintRow.addView(tvHint, weight())
        tvHintBtn = TextView(this).apply {
            text = "提示"
            setTextColor(Palette.p("#EDC22E"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(4), dp(12), dp(4))
            isClickable = true
            setOnClickListener {
                if (hintOn) {
                    hintOn = false
                    text = "提示"
                    clearHint()
                } else {
                    hintOn = true
                    text = "收起"
                    computeHint()
                }
            }
        }
        hintRow.addView(tvHintBtn)
        root.addView(hintRow)

        // ---------- 棋盘 ----------
        view = SokobanView(this)
        view.onStep = { onStep() }
        view.onSolved = { onSolved() }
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

        root.addView(TextView(this).apply {
            text = "滑动屏幕挪人 · 走到箱子后面才能推动它"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(10) + bars.top, dp(12), dp(12) + bars.bottom)
            insets
        }
        setContentView(root)

        loadLevel()
    }

    override fun onDestroy() {
        super.onDestroy()
        fx.release()
        // 线程里捕获了 this，不关就泄漏 Activity
        hintRunner.shutdown()
    }

    override fun onPause() {
        super.onPause()
        // **只存还能接着玩、且真的动过的局**。
        // 通关了不存（下次重打），一开局没动也不存（存了也没意义）。
        saveCurrent()
    }

    private fun undo() {
        if (!game.canUndo()) {
            toast("没得撤了")
            return
        }
        game.undo()
        deadlockWarned = false
        tvMoves.text = "步数 ${game.moves}"
        view.invalidate()
        if (hintOn) computeHint() else clearHint()
    }

    // ---------- 逻辑 ----------

    private fun onStep() {
        tvMoves.text = "步数 ${game.moves}"
        // 提示开着就跟着重算：上一步走完，上一条提示就过期了
        if (hintOn) computeHint() else clearHint()
        // 箱子进目标点给个正反馈，别等全推完才有回应
        if (game.boxesOnGoal() > 0) fx.buzz(10)

        // 死局检测。只在第一次推到死角时提醒一句，
        // **不自动重开** —— 玩家可能只是想练手，或者觉得自己还能救
        if (!deadlockWarned && !game.isSolved() && game.isDeadlocked()) {
            deadlockWarned = true
            AlertDialog.Builder(this)
                .setTitle("推死了")
                .setMessage("有箱子被推进死角，这关过不去了。\n要重来吗？")
                .setNegativeButton("继续看", null)
                .setPositiveButton("重来") { _, _ -> restartLevel() }
                .show()
        }
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        // 通关了就把存档清掉，下次进来是新局
        sp.edit().remove("board_$levelIndex").apply()

        // 每关一个榜：第 1 关 10 步和第 12 关 19 步不是一回事
        // **用了提示就不上排行榜**：这个榜比的是「自己想出来要几步」，
        // 跟着提示一条条走出来的步数混进去，榜就没有意义了。
        // 不是惩罚，是分清「你推出来的」和「提示带你推出来的」。
        val clean = hintsUsed == 0
        val rank = if (game.moves > 0 && clean)
            prefs.addRecord(
                "$GAME_ID/$levelIndex", game.moves, roundAt, lowerIsBetter = true
            ) else 0

        val isLast = levelIndex >= SokobanLevels.total - 1
        val msg = buildString {
            append("用了 ${game.moves} 步")
            when {
                !clean -> append("\n（用过 ${hintsUsed} 次提示，这局不计成绩）")
                rank == 1 -> append("\n新纪录！")
                rank > 0 -> append("\n第 $rank 名")
            }
        }
        AlertDialog.Builder(this)
            .setTitle("通关")
            .setMessage(msg)
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton(if (isLast) "再来一次" else "下一关") { _, _ ->
                if (isLast) restartLevel() else switchLevel(1)
            }
            .show()
    }

    private fun switchLevel(delta: Int) {
        val next = levelIndex + delta
        if (next < 0 || next >= SokobanLevels.total) {
            toast(if (delta > 0) "已经是最后一关" else "已经是第一关")
            return
        }
        // **先存当前关的进度再走**。不存的话，点"下一关"再退回来，
        // 刚推了二十步的箱子就没了 —— 而用户要的正是"回来接着推"。
        saveCurrent()
        levelIndex = next
        sp.edit().putInt("level", levelIndex).apply()
        loadLevel()
    }

    private fun saveCurrent() {
        if (!::game.isInitialized) return
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$levelIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$levelIndex").apply()
        }
    }

    private fun restartLevel() {
        sp.edit().remove("board_$levelIndex").apply()
        loadLevel()
    }

    private fun loadLevel() {
        solved = false
        deadlockWarned = false
        // 换关/重来都是另一局，提示状态归零 ——
        // 否则上一关的 hintsUsed 会带过来，没用提示也不计成绩
        hintOn = false
        hintsUsed = 0
        hintRunner.invalidate()
        clearHint()
        if (::tvHintBtn.isInitialized) tvHintBtn.text = "提示"
        roundAt = System.currentTimeMillis()
        val lv = SokobanLevels.of(levelIndex)
        game = Sokoban(lv.map)
        // 有残局就接着推。**只认没通关、且箱子数对得上的**，
        // 读档失败就当新局 —— 关卡改过之后旧存档可能已经对不上了。
        val saved = sp.getString("board_$levelIndex", null)
        if (saved != null && game.deserialize(saved) && !game.isSolved()) {
            // 读回来的步数接着算
        } else {
            game.reset()
        }
        view.game = game
        view.requestLayout()
        view.invalidate()
        tvMoves.text = "步数 ${game.moves}"
        val best = prefs.best("$GAME_ID/$levelIndex", lowerIsBetter = true)
        val bestText = if (best == Int.MAX_VALUE || best <= 0) "—" else "$best"
        tvLevel.text = "${lv.name} · 最好 $bestText"
    }

    // ---------- 提示 ----------

    /** 只清图形和文案，不做判断（0.2.39 华容道踩过「先置 false 再清，文字残留」）。 */
    private fun clearHint() {
        view.hintDir = -1
        view.hintPush = false
        view.invalidate()
        if (::tvHint.isInitialized) tvHint.text = ""
    }

    /**
     * 后台算下一步。
     *
     * **快照必须在主线程拍**：`snapshot()` 会读 `boxes`（可变 HashSet），
     * 后台线程边遍历边被玩家改就会抛并发修改异常。
     */
    private fun computeHint() {
        if (solved) { clearHint(); return }

        val snap = game.snapshot()
        tvHint.text = "算着呢…"
        view.hintDir = -1
        view.invalidate()

        hintRunner.request({ SokobanSolver.nextStep(snap) }) { step ->
            if (!hintOn || solved) { clearHint(); return@request }
            if (step == null) {
                clearHint()
                // 三种「算不出来」要说清是哪一种，否则玩家以为提示坏了
                tvHint.text = if (game.isSolved()) {
                    "已经通了"
                } else if (game.isDeadlocked()) {
                    "推死了，重来一关吧"
                } else {
                    "这步想不出来，试试撤销几步"
                }
            } else {
                hintsUsed++
                view.hintDir = step.dir
                view.hintPush = step.pushing
                view.invalidate()
                tvHint.text = step.text
            }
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
        setOnClickListener { restartLevel() }
    }

    private fun navBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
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

    private fun weightWithGap() = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    ).apply { setMargins(dp(3), 0, dp(3), 0) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()
}
