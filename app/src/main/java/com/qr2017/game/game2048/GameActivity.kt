package com.qr2017.game.game2048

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
import com.qr2017.game.core.ScoreEntry

/**
 * 2048 的游戏界面。
 *
 * 布局全部用代码拼，不用 XML：这个页面只有「顶栏 + 棋盘」两段，
 * 而棋盘尺寸必须跟屏幕宽度精确联动（正方形），XML 反而不如直接算。
 */
class GameActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "2048"
    }

    private lateinit var board: Board2048
    private lateinit var view: BoardView
    private lateinit var tvScore: TextView
    private lateinit var tvBest: TextView

    /** 撤销用。只留一步 —— 留多步会让"我还能反悔"变成依赖，也没那么好用。 */
    private var undoSnap: Snapshot? = null

    private val sp by lazy { getSharedPreferences("game2048", Context.MODE_PRIVATE) }

    /** 成绩统一存到 core.Prefs，排行榜页才读得到；中途盘面仍放本地的 sp。 */
    private val prefs by lazy { Prefs(this) }

    /** 震动/音效。和其余 24 个游戏共用 core/Fx，开关在「我的」里。 */
    private lateinit var fx: Fx

    /** 本局开始时间。存榜时用作同分排序依据，一局只算一次。 */
    private var roundStart = System.currentTimeMillis()
    /** 本局是否已经记入排行榜。防止 onOver 被多次触发（比如开弹窗再旋转屏幕）重复记分。 */
    private var roundRecorded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        board = Board2048(4)
        view = BoardView(this)
        view.board = board

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            // 顶栏不贴状态栏，但左右/底部留白。
            // 上边距在 setDecorFitsSystemWindows 之后由 fitsSystemWindows 处理，
            // 这里只给视觉留白。
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }

        // ---------- 顶栏 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "2048"
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
        }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        root.addView(header)

        // ---------- 按钮条（放在棋盘上方）----------
        // 用户反馈：按钮原来在底部，手指够不着要往下伸，
        // 而棋盘贴在上面 —— 正好反了。现在按钮在上、棋盘沉到底。
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        // 排行榜不放在这里：主界面底部有「排行榜」tab，
        // 游戏里再放一个按钮既占地方又重复 —— 用户明确说过要去掉。
        // 想看榜就去 tab，或者等这局结束时的对话框里点。
        bar.addView(actionBtn("撤销") { undo() }, weight())
        bar.addView(space(dp(10)))
        bar.addView(actionBtn("重新开始") { confirmRestart() }, weight())
        root.addView(bar)

        // ---------- 分数行（在按钮下面）----------
        // 用户要求：分数和最高分挪到两个按钮下面。
        // 好处是拇指够得着的下半屏只放"看的东西"，上半屏放"点的东西"，
        // 玩的时候视线不用在两个角落之间来回跳。
        val scoreRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val scoreBoxView = scoreBox("分数", 0)
        val bestBoxView = scoreBox("最高", 0)
        // scoreBox 返回的是容器，真正要更新的数字在里面
        tvScore = valueOf(scoreBoxView)
        tvBest = valueOf(bestBoxView)
        // 等分两半，跟上面两个按钮对齐
        scoreRow.addView(scoreBoxView, weight())
        scoreRow.addView(space(dp(10)))
        scoreRow.addView(bestBoxView, weight())
        root.addView(scoreRow)

        // ---------- 棋盘 ----------
        // weight=1 的容器吃掉剩余高度，棋盘在**容器内底部**对齐。
        // 这样棋盘永远贴着屏幕下沿，拇指自然落在格子上，
        // 屏幕越高多余的空间就留在棋盘上方，而不是把人手支到半空。
        val boardHolder = FrameLayout(this).apply {
            foregroundGravity = Gravity.CENTER
        }
        boardHolder.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            )
        )
        root.addView(
            boardHolder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val hint = TextView(this).apply {
            text = "滑动屏幕 · 相同数字合并成双倍"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(hint)

        // 内容需要避开导航栏：不用 fitsSystemWindows（它会把 padding 全吃掉），
        // 直接给根布局加底部 inset。
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(16), dp(12) + bars.top, dp(16), dp(16) + bars.bottom)
            insets
        }

        setContentView(root)

        // 每次移动前抓一张快照，撤销才有东西可回。
        // 放在 onBeforeMove 而不是 onStateChanged：后者在 move 之后才触发，
        // 那时盘面已经被改过，抓下来的"快照"就是移动后的，撤销等于没撤。
        view.onBeforeMove = { undoSnap = board.snapshot() }

        view.onStateChanged = {
            tvScore.text = board.score.toString()
            // 最高分直接从榜单派生，不再单独存一份
            tvBest.text = maxOf(best(), board.score).toString()
        }
        view.onWin = { showWin() }
        view.onOver = { showOver() }
        view.onMoveFx = { r ->
            // 反馈力度按"这一滑发生了什么"分层，跟其余游戏一个口径：
            // 每次滑动都响会吵 —— 2048 一局几百滑，且大半是无效操作，
            // edge 到脸上了再叫一声就够。
            if (r.merged > 0) fx.buzz(10)
            // 三个音只放一个：won/over 时不能再叠一声音效，
            // ToneGenerator 是同一个实例，后一个 startTone 会把前一个打断，
            // 听起来像"响了半声就断"。
            when {
                r.over -> fx.beep(Fx.Kind.OVER)
                r.won -> fx.beep(Fx.Kind.SCORE)
                r.merged > 0 && r.maxValue > r.prevMaxValue && r.maxValue >= 128 ->
                    fx.beep(Fx.Kind.EAT)
            }
        }

        // 每次打开先看有没有**没失败的**残局，有就接着玩。
        restoreOrNew()
    }

    // ---------- 存档 ----------

    /**
     * 有残局就接着玩，没有或存档坏了就开新局。
     *
     * 0.1.18 曾改成"一律新局"（用户当时报"一打开就是个残局，以为坏了"）。
     * 0.1.19 用户改主意了：**只要不是玩到失败退出，回来该看到原来的盘**。
     * 两个诉求不矛盾 —— 差别在于**失败局不住档**：
     * 用户真正不耐的是"一打开就是个走不动的死盘"，而那正是老版把死盘也存了。
     */
    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        if (saved != null) {
            val b = Board2048(4)
            if (b.deserialize(saved) && b.canMove()) {
                // 空盘（一笔没动）不值得恢复，不如直接开新局给两块
                if (b.tiles.isNotEmpty()) {
                    board = b
                    undoSnap = null
                    roundStart = System.currentTimeMillis()
                    roundRecorded = false
                    view.board = b
                    view.resetAnimState()
                    view.invalidate()
                    tvScore.text = b.score.toString()
                    tvBest.text = maxOf(best(), b.score).toString()
                    return
                }
            }
        }
        newGame()
    }

    override fun onPause() {
        super.onPause()
        // **只存还能接着玩的**。
        //
        // 死盘一律不存 —— 存了就变成「一打开就是个走不动的局面」，
        // 那正是 0.1.18 用户当成 bug 报的那个现象。
        // 存了就得能读回来接着玩，所以 restoreOrNew() 也会再判一次 canMove()：
        // 两道防线都要有，旧版存档可能就是死盘。
        if (board.canMove() && board.tiles.isNotEmpty() && !roundRecorded) {
            sp.edit().putString("board", board.serialize()).apply()
        } else {
            sp.edit().remove("board").apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        fx.release()
    }

    private fun newGame() {
        board = Board2048(4)
        undoSnap = null
        roundStart = System.currentTimeMillis()
        roundRecorded = false
        view.board = board
        view.resetAnimState()
        // 开局给两块，跟原版一致
        board.spawn()
        board.spawn()
        view.invalidate()
        tvScore.text = board.score.toString()
        tvBest.text = best().toString()
    }

    private fun best(): Int {
        // 最高分从排行榜算，**不再单独存一份 best**。
        // 存两份就会出现"最高分 1024，排行榜第一名 512"这种自相矛盾的状态 ——
        // 数据只该有一个真相来源。
        return prefs.best(GAME_ID, lowerIsBetter = false)
    }

    private fun scores(): List<ScoreEntry> = prefs.records(GAME_ID)

    // ---------- 交互 ----------

    private fun undo() {
        val snap = undoSnap
        if (snap == null) {
            toast("没有可撤销的操作")
            return
        }
        board.restore(snap)
        undoSnap = null
        view.resetAnimState()
        view.invalidate()
        tvScore.text = board.score.toString()
    }

    private fun confirmRestart() {
        // 分数高的时候重开是要心疼的，问一句。
        if (board.score < 100) {
            // 就算不问，重开前也该把这一局记进榜 —— 否则它就这样无声无息不见了
            recordRound()
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前 ${board.score} 分会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重开") { _, _ ->
                recordRound()
                newGame()
            }
            .show()
    }

    /**
     * 把当前这一局记进榜。只记一次，且只在分数 > 0 时记。
     *
     * 三处会调：游戏结束、手动重开、点开排行榜。
     * 后两个是必须的 —— 真正的玩家很少打到"死局"，大多是玩累了主动重开或退出。
     * 只在 game over 时记，等于绝大部分对局都不会上榜，用户会觉得"排行榜是坏的"。
     *
     * @return 本局在榜上的名次（1 起）；没记或有 0 分返回 0。
     */
    private fun recordRound(): Int {
        if (roundRecorded || board.score <= 0) return 0
        val rank = prefs.addRecord(GAME_ID, board.score, roundStart, lowerIsBetter = false)
        roundRecorded = true
        tvBest.text = best().toString()
        return rank
    }

    private fun showWin() {
        AlertDialog.Builder(this)
            .setTitle("达成 2048")
            .setMessage("要继续冲更高分吗？")
            .setCancelable(false)
            .setNegativeButton("这局到此") { _, _ -> finish() }
            .setPositiveButton("继续") { _, _ -> }
            .show()
    }

    private fun showOver() {
        // 只有真的没死格子才算一局结束。这里记一次榜，且只记一次 ——
        // onOver 可能因为开弹窗、转屏而重复触发，重复记分会让同一局占好几行。
        val qualified = !roundRecorded &&
            com.qr2017.game.core.Records.qualifies(scores(), board.score, lowerIsBetter = false)
        val rank = recordRound()
        // 死盘不留在存档里，否则下次打开又恢复出一个走不动的局面
        sp.edit().remove("board").apply()
        AlertDialog.Builder(this)
            .setTitle("没有可以移动的格子了")
            .setMessage(
                "本局 ${board.score} 分" +
                    if (rank == 1) "（新纪录！）"
                    else if (qualified && rank > 0) "（第 $rank 名）"
                    else ""
            )
            .setCancelable(false)
            .setNeutralButton("看排行榜") { _, _ -> showLeaderboard() }
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
            .show()
    }

    /**
     * 本地排行榜。
     *
     * 0.1.4 起主界面有了「排行榜」tab，这里保留一个弹窗是为了游戏中途
     * 想看一眼不用退出去。两处读的是同一份数据，不会出现两个数。
     */
    private fun showLeaderboard() {
        // 打开榜单先把当前这局记进去。
        // 不记的话，用户玩到 300 分点开榜单看到"还没有成绩"，
        // 会认为功能坏了 —— 他的成绩明明就在眼前。
        recordRound()
        val list = scores()

        // 标记出"本局"那一行。按 (值, 时间) 精确匹配 ——
        // 只比分数的话，同分时会标到别人的记录上。
        val myRank = list.indexOfFirst { it.value == board.score && it.at == roundStart } + 1

        if (list.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("排行榜")
                .setMessage("还没有成绩。\n玩一会儿再来，随便滑几步也算一局。")
                .setPositiveButton("好", null)
                .show()
            return
        }
        // 用字符串拼列表而不用 RecyclerView：最多 10 行，
        // 就为了这个引一个 RecyclerView 不划算。
        val sb = StringBuilder()
        for ((i, e) in list.withIndex()) {
            val mark = if (i == 0) "🥇 " else "  "
            val mine = if (i + 1 == myRank) " ←本局" else ""
            sb.append(mark).append(i + 1).append(".  ")
                .append(e.value.toString().padStart(6))
                .append(mine)
                .append("\n")
        }
        AlertDialog.Builder(this)
            .setTitle("排行榜 · 本机最好的 ${list.size} 局")
            .setMessage(sb.toString().trimEnd())
            .setPositiveButton("关闭", null)
            .setNeutralButton("去排行榜页") { _, _ -> finish() }
            .show()
    }

    // ---------- 小控件 ----------

    private fun scoreBox(label: String, value: Int): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Palette.p("#2C2A33"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val l = TextView(this).apply {
            text = label
            setTextColor(Palette.p("#9A98A6"))
            textSize = 11f
            gravity = Gravity.CENTER
        }
        val v = TextView(this).apply {
            text = value.toString()
            setTextColor(Palette.p("#F2F1F5"))
            // 分数是这个界面最该看清的东西 —— 玩的时候余光扫一眼就要认出来，
            // 17f 要凑近看。放大到 26f，同时不抢棋盘的视觉重心。
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        box.addView(l)
        box.addView(v)
        // 让调用方拿到的永远是"值那个 TextView"，避免把 label 当值更新
        v.tag = "value"
        return box
    }

    /** scoreBox 返回的是容器，这里取里面的数值控件。 */
    private fun valueOf(box: LinearLayout): TextView =
        box.findViewWithTag("value") as TextView

    private fun actionBtn(text: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(Palette.p("#EDC22E"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundColor(Palette.p("#2C2A33"))
            setPadding(0, dp(12), 0, dp(12))
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun space(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(h, 1)
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()
}