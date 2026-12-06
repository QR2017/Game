package com.qr2017.game.klotski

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
import java.util.concurrent.Executors

/**
 * 华容道。
 *
 * 12 种布局（最少 24 → 117 步），成绩用「步数」。
 * 步数比时间靠谱：这游戏是纯推理，慢慢想才是正常玩法，
 * 计时只会让人乱拖。
 */
class KlotskiActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "klotski"
        const val KEY_KLOTSKI = "klotski"
    }

    private var layoutIndex = 0
    private lateinit var game: Klotski
    private lateinit var view: KlotskiView
    private lateinit var tvMoves: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvLayout: TextView
    private lateinit var tvHint: TextView
    private lateinit var tvHintBtn: TextView
    private lateinit var fx: Fx
    private val prefs by lazy { Prefs(this) }
    private val sp by lazy { getSharedPreferences(KEY_KLOTSKI, Context.MODE_PRIVATE) }

    private var solved = false
    private var roundAt = System.currentTimeMillis()

    /**
     * 提示开关。开着的时候每走一步就重算下一步 ——
     * 只算一次的话，玩家走完第一步提示就失效了，还得再点一次按钮。
     */
    private var hintOn = false

    /** 求助次数。用了提示的局要能看出来，否则「最少 117 步」的成绩全是抄的。 */
    private var hintsUsed = 0

    /**
     * 计算代号。每次重算 +1；结果回来时代号对不上就丢掉。
     *
     * 没有它的话：玩家连点两下提示、或者算的过程中又挪了一步，
     * 旧线程晚回来会把新提示覆盖成过期的 —— 画出来就是一条走不通的箭头。
     */
    private var hintGen = 0

    /**
     * 提示专用后台线程，**单线程**。
     *
     * 拖动时 `onMoved` 每挪一格就调一次求解：一格一格拖过去会连续触发三四次。
     * 每次都开一个 Thread 的话，1 核机器上是几个 BFS 同时抢 CPU，
     * 每个还要几十 MB —— 本项目真的因为并行吃内存把网关搞挂过一次。
     * 单线程排队 + [hintPending] 合并，同一时刻只有一个搜索在跑。
     */
    private val hintExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "klotski-hint").apply { isDaemon = true }
    }

    /** 后台正在算。 */
    private var hintBusy = false

    /** 算的过程中又挪了子，回来之后要按新局面再算一次。 */
    private var hintPending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        layoutIndex = sp.getInt("layout", 0).coerceIn(0, KlotskiLayouts.total - 1)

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
        tvBest = stat("最好 —")
        header.addView(tvMoves, weight())
        header.addView(restartBtn())
        header.addView(tvBest, weight())
        root.addView(header)

        // ---------- 布局选择 ----------
        // 12 种布局用一排按钮绝对摆不下，用一个可点的条目录格。
        // 点击弹列表 —— 比「上一关/下一关」更能让人看清有哪些关可选。
        tvLayout = TextView(this).apply {
            text = ""
            setTextColor(Palette.p("#EDC22E"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundColor(Palette.p("#241F2B"))
            setPadding(0, dp(10), 0, dp(10))
            isClickable = true
            setOnClickListener { pickLayout() }
        }
        root.addView(tvLayout)

        root.addView(TextView(this).apply {
            text = "拖动棋子，把红色曹操挪到底部出口 · 点上方可换布局"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        })

        // ---------- 提示 ----------
        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#00C2D1"))
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
        }
        toolRow.addView(tvHint, weight())
        tvHintBtn = hintBtn()
        toolRow.addView(tvHintBtn)
        root.addView(toolRow)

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
        // 关掉提示线程池。不关的话 Activity 已经销毁，那个常驻线程还挂着，
        // 内存里留着 Activity 的引用（Thread 里捕获了 this）
        hintExec.shutdownNow()
    }

    override fun onPause() {
        super.onPause()
        // 没通关、且真的动过才存。每个布局一个键 ——
        // 一个键存所有布局，换布局就会把上一局的盘面盖掉。
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$layoutIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$layoutIndex").apply()
        }
    }

    private fun saveCurrent() {
        if (!::game.isInitialized) return
        if (!solved && game.moves > 0 && !game.isSolved()) {
            sp.edit().putString("board_$layoutIndex", game.serialize()).apply()
        } else {
            sp.edit().remove("board_$layoutIndex").apply()
        }
    }

    private fun onMoved() {
        tvMoves.text = "步数 ${game.moves}"
        fx.buzz(6)
        // 提示开着就跟着重算下一步，否则玩家挪完一格提示就过期了
        if (hintOn && !game.isSolved()) computeHint() else clearHint()
    }

    // ---------- 提示 ----------

    private fun hintBtn(): TextView = TextView(this).apply {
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

    /**
     * 清掉提示的**图形**，文案交给调用方写。
     *
     * 第一版在这里写死了一句「算不出来？」，结果成功算出提示时
     * 也被它先刷掉一次，闪一帧错话。clear 只管清，说什么由知道情况的人说。
     */
    private fun clearHint() {
        view.hintId = -1
        view.hintDr = 0
        view.hintDc = 0
        view.invalidate()
        tvHint.text = ""
    }

    /**
     * 后台算下一步。
     *
     * **不能在 UI 线程算**：最难的「横刀立马」要 24 万状态、手机上约 2 秒，
     * 卡在主线程就是一次 ANR。项目里没有 coroutines，用裸 Thread + `view.post`
     * 回来 —— 和 `LanClient` 同一套路。
     */
    private fun computeHint() {
        if (solved) { clearHint(); return }

        // 已经有一个搜索在跑：不另起线程，只记一笔「算完再按新盘面算一次」。
        // 拖动时一次手势会连发好几次 onMoved，全靠这一行把并发压成串行。
        if (hintBusy) {
            hintPending = true
            return
        }
        hintBusy = true
        hintPending = false
        val gen = ++hintGen

        // 拍一份快照再扔给后台：玩家随时可能继续拖，
        // 让后台线程直接读 game 就是数据竞争
        val n = game.pieces.size
        val pos = IntArray(n * 2)
        val w = IntArray(n)
        val h = IntArray(n)
        for (i in 0 until n) {
            val p = game.pieces[i]
            pos[i * 2] = p.r
            pos[i * 2 + 1] = p.c
            w[i] = p.w
            h[i] = p.h
        }

        tvHint.text = "算着呢…"
        view.hintId = -1
        view.invalidate()

        hintExec.execute {
            val path = KlotskiSolver.solve(pos, w, h)
            view.post {
                hintBusy = false
                // 代号对不上 = 这份结果已经过期（玩家又挪了一步或关了提示）
                if (gen == hintGen && hintOn) {
                    val first = path?.firstOrNull()
                    if (first == null) {
                        clearHint()
                        tvHint.text = if (path == null) "这局走不通了" else "已经到出口"
                    } else {
                        hintsUsed++
                        view.hintId = first.id
                        view.hintDr = first.dr
                        view.hintDc = first.dc
                        view.invalidate()
                        val dir = KlotskiSolver.dirName(first.dr, first.dc)
                        // 直接用棋子自带的 name（曹操/张飞/关羽/卒…），
                        // 不要另写一套显示名 —— 两处名字迟早会不一致
                        val who = game.piece(first.id)?.name ?: "棋子"
                        tvHint.text = "$who 往$dir · 还差 ${path.size} 步"
                    }
                }
                // 排队的那次请求现在补上：按**最新**盘面重算，
                // 而不是把刚算完的旧结果再贴一遍
                if (hintPending && hintOn && !solved) {
                    hintPending = false
                    computeHint()
                }
            }
        }
    }

    private fun onSolved() {
        if (solved) return
        solved = true
        fx.beep(Fx.Kind.SCORE)
        // 每个布局一个榜：24 步的「初出茅庐」和 117 步的「横刀立马」没法比
        val boardKey = "$GAME_ID/$layoutIndex"
        // **用了提示就不上排行榜**：这个榜比的是「自己想出来要几步」，
        // 照着解法抄出来的步数混进去，榜就没有意义了。
        // 不是惩罚，是分清楚「你解出来的」和「提示带你解出来的」。
        val clean = hintsUsed == 0
        val rank = if (game.moves > 0 && clean)
            prefs.addRecord(boardKey, game.moves, roundAt, lowerIsBetter = true) else 0
        tvBest.text = "最好 ${bestText()}"
        AlertDialog.Builder(this)
            .setTitle("曹操逃出去了")
            .setMessage(
                "用了 ${game.moves} 步" +
                    when {
                        !clean -> "\n（用过 ${hintsUsed} 次提示，这局不计成绩）"
                        rank == 1 -> "（新纪录！）"
                        rank > 0 -> "（第 $rank 名）"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来") { _, _ -> newGame() }
            .show()
    }

    private fun newGame() {
        solved = false
        roundAt = System.currentTimeMillis()
        // 换局或重来时提示必须清掉：旧提示指的是上一局那块棋子的位置，
        // 框在新盘面上就是一条走不通的箭头
        hintGen++
        hintOn = false
        hintsUsed = 0
        clearHint()
        // 按钮文字也要跟着回到「提示」，否则上一局切到「收起」，
        // 新开一局顶着「收起」两个字但实际没有提示
        if (::tvHintBtn.isInitialized) tvHintBtn.text = "提示"
        val layout = KlotskiLayouts.of(layoutIndex)
        game = Klotski.fromGrid(layout.name, layout.grid)
        // 有残局就接着推。`deserialize` **先校验后落地**，失败时盘面原封不动，
        // 所以失败就直接用刚建好的新盘，不需要重建。
        val saved = sp.getString("board_$layoutIndex", null)
        if (saved != null) {
            val g = Klotski.fromGrid(layout.name, layout.grid)
            if (g.deserialize(saved) && !g.isSolved()) {
                game = g
            }
        }
        view.game = game
        view.requestLayout()
        view.invalidate()
        tvMoves.text = "步数 ${game.moves}"
        tvBest.text = "最好 ${bestText()}"
        tvLayout.text = "${layout.name} · 最少 ${layout.best} 步 ▾"
    }

    /** 选布局。弹一个列表，标出当前这局和该局最好成绩。 */
    private fun pickLayout() {
        val items = KlotskiLayouts.ALL.mapIndexed { i, l ->
            val best = bestOf(i)
            val mark = if (i == layoutIndex) "● " else "   "
            val b = if (best == Int.MAX_VALUE || best <= 0) "未通" else "最好 $best 步"
            "$mark${l.name}（最少 ${l.best} 步 · $b）"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("选择布局")
            .setItems(items) { _, which ->
                if (which == layoutIndex) return@setItems
                // **先存当前布局的进度再换**，否则切一圈回来什么都没了
                saveCurrent()
                layoutIndex = which
                sp.edit().putInt("layout", which).apply()
                newGame()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun bestOf(index: Int): Int =
        prefs.best("$GAME_ID/$index", lowerIsBetter = true)

    /** 最少步数最适合当"最好成绩"，所以 best() 本身就是榜上第一名。 */
    private fun bestText(): String {
        val b = bestOf(layoutIndex)
        return if (b == Int.MAX_VALUE || b <= 0) "—" else b.toString()
    }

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
        setOnClickListener {
            // 重来必须清存档，否则重建出来又是刚才那盘
            sp.edit().remove("board_$layoutIndex").apply()
            newGame()
        }
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
