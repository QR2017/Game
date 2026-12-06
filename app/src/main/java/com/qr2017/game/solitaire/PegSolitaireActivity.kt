package com.qr2017.game.solitaire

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
import com.qr2017.game.core.ThemedActivity
import com.qr2017.game.core.Rules
import com.qr2017.game.Games
import java.util.concurrent.Executors

/**
 * 独立钻石。
 *
 * 成绩记**用时**，越短越好 —— 理由见 [PegSolitaire] 的类注释：
 * 33 孔吃到 1 枚必然是 31 步，步数是常量，排名只能靠时间。
 *
 * 一局只有一个盘面，所以只有一个榜（`boards` 默认一份、key 为空）。
 */
class PegSolitaireActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "pegsolitaire"
    }

    private lateinit var game: PegSolitaire
    private lateinit var view: PegSolitaireView
    private lateinit var tvMoves: TextView
    private lateinit var tvLeft: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvTime: TextView
    private lateinit var tvHint: TextView
    private lateinit var tvHintBtn: TextView

    private val sp by lazy { getSharedPreferences("pegsolitaire", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var solved = false

    /**
     * 提示状态。
     *
     * 独立钻石每局必有 31 步（32 枚吃到 1 枚），所以「步数」没有信息量，
     * 成绩比的是用时。提示会让用时失去可比性，所以用了提示的局不计成绩 ——
     * 和「作弊」无关，是为了让「最快 42 秒」这个数字还站得住。
     */
    private var hintOn = false
    private var hintsUsed = 0

    /** 计算代号，防止过期的后台结果盖掉新提示。 */
    private var hintGen = 0

    /**
     * 提示专用单线程。
     *
     * 点得快或者连续悔棋时会连发几次求解，每次都开 Thread 就是几个 DFS
     * 抢同一个核（容器只有 1 核），既慢又费内存。排队 + 合并最省。
     */
    private val hintExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "peg-hint").apply { isDaemon = true }
    }

    private var hintBusy = false
    private var hintPending = false

    /** 本局开始时刻（`SystemClock.elapsedRealtime`，不受系统时间调整影响）。 */
    private var startAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvMoves = stat("步数 0")
        tvLeft = stat("剩 32")
        head.addView(tvMoves, weight(true))
        head.addView(tvLeft, weight(true))
        head.addView(textBtn("悔棋") { undo() })
        head.addView(textBtn("重来") { confirmReset() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        tvTime = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
        }
        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.END
        }
        row2.addView(tvTime, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(tvBest)
        root.addView(row2)

        // ---------- 提示 ----------
        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(4))
        }
        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#00C2D1"))
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
        }
        toolRow.addView(tvHint, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tvHintBtn = hintBtn()
        toolRow.addView(tvHintBtn)
        root.addView(toolRow)

        view = PegSolitaireView(this)
        view.onTap = { idx -> onTap(idx) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点一枚子，再点金色圆圈跳到那里 · 被跳过的子被吃掉"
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

        restoreOrNew()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
        // 关掉提示线程池，否则 Activity 销毁后线程还活着，
        // 而且它捕获了 this，等于把整个 Activity 拖在内存里不放
        hintExec.shutdownNow()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit()
                .putString("board", game.serialize())
                .putLong("spent", SystemClock.elapsedRealtime() - startAt)
                .apply()
        } else {
            sp.edit().remove("board").remove("spent").apply()
        }
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val g = PegSolitaire()
            if (g.deserialize(saved) && !g.isSolved()) {
                game = g
                // 跨会话继续计时：把上次已经花掉的时间补进 startAt，
                // 否则退出重进等于白送一段用时，榜就没意义了。
                val spent = sp.getLong("spent", 0L)
                startAt = SystemClock.elapsedRealtime() - spent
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
        solved = false
        // 新开局：旧提示指的是上一局的孔位，必须清掉
        hintGen++
        hintOn = false
        hintsUsed = 0
        clearHint()
        // 按钮文字跟着复位，否则还挂着上一局的「收起」
        if (::tvHintBtn.isInitialized) tvHintBtn.text = "提示"
        game = PegSolitaire()
        startAt = SystemClock.elapsedRealtime()
        view.selected = -1
        sp.edit().remove("board").remove("spent").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.requestLayout()
        view.invalidate()
        refreshLabels()
    }

    private fun elapsedSec(): Int =
        ((SystemClock.elapsedRealtime() - startAt) / 1000L).toInt().coerceAtLeast(0)

    private fun refreshLabels() {
        tvMoves.text = "步数 ${game.moves}"
        tvLeft.text = "剩 ${game.pegsLeft()}"
        tvTime.text = "用时 ${elapsedSec()} 秒"
        val best = prefs.best(Games.key(GAME_ID, Games.PEG_BOARDS[0]), lowerIsBetter = true)
        tvBest.text = "最快 ${if (best <= 0) "—" else "$best 秒"}"
    }

    private fun onTap(idx: Int) {
        if (solved) return
        if (!game.isHole(idx)) return

        // 先尝试「跳」：已选了子，且这一点是合法落点
        if (view.selected >= 0 && game.canMove(view.selected, idx)) {
            game.move(view.selected, idx)
            view.selected = -1
            view.invalidate()
            fx.buzz(8)
            refreshLabels()
            afterMove()
            return
        }

        // 再尝试「选子 / 取消选子」
        if (game.at(idx)) {
            view.selected = if (view.selected == idx) -1 else idx
            view.invalidate()
            fx.buzz(5)
        } else {
            // 点了空孔又没得跳：清掉选中，避免一直亮着
            if (view.selected >= 0) {
                view.selected = -1
                view.invalidate()
            }
        }
    }

    private fun afterMove() {
        // 提示开着就跟着走一步重算一步；否则清掉（旧提示在新盘面上是错的）
        if (hintOn && !game.isSolved()) computeHint() else clearHint()
        if (game.isSolved()) {
            onSolved()
            return
        }
        if (!game.hasMove()) {
            // 走死了：还剩 >1 枚但一步都走不了
            AlertDialog.Builder(this)
                .setTitle("走不动了")
                .setMessage("还剩 ${game.pegsLeft()} 枚，已经没有任何合法走法。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("重来") { _, _ -> newGame() }
                .show()
        }
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        val secs = elapsedSec().coerceAtLeast(1)
        sp.edit().remove("board").remove("spent").apply()

        // 用过提示就不计时排名：这个榜比的是「你自己多想得快」，
        // 跟着提示走出来的 40 秒不是同一个东西。
        val clean = hintsUsed == 0
        val rank = if (clean) prefs.addRecord(
            Games.key(GAME_ID, Games.PEG_BOARDS[0]), secs, startAt, lowerIsBetter = true
        ) else 0
        refreshLabels()

        val title = if (game.isPerfect()) "完美！" else "吃到最后了"
        val extra = if (game.isPerfect()) "\n最后一枚正好留在正中心。" else ""
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(
                "${game.moves} 步，用时 $secs 秒$extra" +
                    when {
                        !clean -> "\n（用过 ${hintsUsed} 次提示，这局不计成绩）"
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
        if (solved) return
        if (!game.undo()) {
            fx.buzz(4)
            return
        }
        view.selected = -1
        view.invalidate()
        refreshLabels()
        if (hintOn) computeHint() else clearHint()
    }

    // ---------- 提示 ----------

    private fun hintBtn(): TextView = TextView(this).apply {
        text = "提示"
        setTextColor(Palette.p("#EDC22E"))
        textSize = 14f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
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

    private fun clearHint() {
        view.hintFrom = -1
        view.hintTo = -1
        view.invalidate()
        // 一定要清文案。第一版写的是 `if (hintOn) tvHint.text = ""`，
        // 而关提示时是先把 hintOn 置 false 再调这里 —— 于是文字留在屏幕上，
        // 按钮已经变回「提示」，底下却还挂着「跳右 · 还差 20 步」。
        tvHint.text = ""
    }

    /**
     * 后台算下一步。
     *
     * 开局 33 枚的搜索约 3 万节点、0.1 秒，理论上主线程也扛得住，
     * 但**手机上会慢几倍**，而且残局有时要翻更多节点。一律扔后台，
     * 不给自己留「偶尔卡一下」的口子。
     */
    private fun computeHint() {
        if (solved || game.isSolved()) { clearHint(); return }

        // 已经有一个搜索在跑：只记一笔，等它回来再按新盘面算
        if (hintBusy) {
            hintPending = true
            return
        }
        hintBusy = true
        hintPending = false
        val gen = ++hintGen

        // 拍快照：`pegs` 是可变数组，后台读的同时玩家可能已经走了一步
        val snap = game.pegs.copyOf()
        tvHint.text = "算着呢…"
        view.hintFrom = -1
        view.hintTo = -1
        view.invalidate()

        hintExec.execute {
            val path = PegSolver.solve(snap)
            view.post {
                hintBusy = false
                if (gen == hintGen && hintOn) {
                    val first = path?.firstOrNull()
                    if (first == null) {
                        clearHint()
                        tvHint.text = if (path == null) "这局走死了" else "已经吃完了"
                    } else {
                        hintsUsed++
                        view.hintFrom = first.from
                        view.hintTo = first.to
                        view.invalidate()
                        tvHint.text = "跳${PegSolver.dirName(first.from, first.to)} · 还差 ${path.size} 步"
                    }
                }
                // 排队的那次请求补上，按最新盘面重算
                if (hintPending && hintOn && !solved) {
                    hintPending = false
                    computeHint()
                }
            }
        }
    }

    private fun confirmReset() {
        if (game.moves == 0) {
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前这局 ${game.moves} 步会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ -> newGame() }
            .show()
    }

    // ---------- 小控件 ----------

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 15f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 14f
        setPadding(dp(8), dp(6), dp(8), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight(gapRight: Boolean = false, gapPx: Int = dp(8)) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (gapRight) rightMargin = gapPx
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
