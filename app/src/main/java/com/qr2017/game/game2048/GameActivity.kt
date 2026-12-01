package com.qr2017.game.game2048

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

/**
 * 2048 的游戏界面。
 *
 * 布局全部用代码拼，不用 XML：这个页面只有「顶栏 + 棋盘」两段，
 * 而棋盘尺寸必须跟屏幕宽度精确联动（正方形），XML 反而不如直接算。
 */
class GameActivity : AppCompatActivity() {

    private companion object {
        const val KEY_SCORES = "scores"
    }

    private lateinit var board: Board2048
    private lateinit var view: BoardView
    private lateinit var tvScore: TextView
    private lateinit var tvBest: TextView

    /** 撤销用。只留一步 —— 留多步会让"我还能反悔"变成依赖，也没那么好用。 */
    private var undoSnap: Snapshot? = null

    private val sp by lazy { getSharedPreferences("game2048", Context.MODE_PRIVATE) }

    /** 本局开始时间。存榜时用作同分排序依据，一局只算一次。 */
    private var roundStart = System.currentTimeMillis()
    /** 本局是否已经记入排行榜。防止 onOver 被多次触发（比如开弹窗再旋转屏幕）重复记分。 */
    private var roundRecorded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        board = Board2048(4)
        view = BoardView(this)
        view.board = board

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#16151A"))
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
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
        }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val scoreBoxView = scoreBox("分数", 0)
        val bestBoxView = scoreBox("最高", 0)
        // scoreBox 返回的是容器，真正要更新的数字在里面
        tvScore = valueOf(scoreBoxView)
        tvBest = valueOf(bestBoxView)
        header.addView(scoreBoxView)
        header.addView(space(dp(8)))
        header.addView(bestBoxView)

        root.addView(header)

        // ---------- 棋盘 ----------
        // 关键：用 weight=1 的容器把棋盘**垂直撑开并居中**。
        // 之前直接 addView(view) 且不留 weight，内容就全部堆在顶部，
        // 长屏手机上下面空一大块，拇指够不到 —— 这是真机上最难受的那种「看着没问题」。
        val boardHolder = FrameLayout(this).apply {
            foregroundGravity = Gravity.CENTER
        }
        boardHolder.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        root.addView(
            boardHolder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // ---------- 底部按钮 ----------
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        bar.addView(actionBtn("撤销") { undo() }, weight())
        bar.addView(space(dp(10)))
        bar.addView(actionBtn("排行榜") { showLeaderboard() }, weight())
        bar.addView(space(dp(10)))
        bar.addView(actionBtn("重新开始") { confirmRestart() }, weight())
        root.addView(bar)

        val hint = TextView(this).apply {
            text = "滑动屏幕 · 相同数字合并成双倍"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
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

        restore()
    }

    // ---------- 存档 ----------

    override fun onPause() {
        super.onPause()
        // 退出即存。用户从后台回来接着玩，而不是发现盘面没了。
        sp.edit().putString("board", board.serialize()).apply()
    }

    private fun restore() {
        val raw = sp.getString("board", null)
        if (raw != null && board.deserialize(raw)) {
            tvScore.text = board.score.toString()
            tvBest.text = best().toString()
            return
        }
        newGame()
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
        val list = Scores.parse(sp.getString(KEY_SCORES, null))
        return list.maxOfOrNull { it.score } ?: 0
    }

    private fun scores(): List<ScoreEntry> = Scores.parse(sp.getString(KEY_SCORES, null))

    private fun saveScores(list: List<ScoreEntry>) {
        sp.edit().putString(KEY_SCORES, Scores.format(list)).apply()
    }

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
        val updated = Scores.add(scores(), board.score, roundStart)
        saveScores(updated)
        roundRecorded = true
        tvBest.text = best().toString()
        return Scores.rankOf(updated, board.score, roundStart)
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
        val qualified = !roundRecorded && Scores.qualifies(scores(), board.score)
        val rank = recordRound()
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

    /** 本地排行榜。不联网、不上传，就是这台手机上打过的最好成绩。 */
    private fun showLeaderboard() {
        // 打开榜单先把当前这局记进去。
        // 不记的话，用户玩到 300 分点开榜单看到"还没有成绩"，
        // 会认为功能坏了 —— 他的成绩明明就在眼前。
        recordRound()
        val list = scores()

        // 标记出"本局"那一行。按 (score, at) 精确匹配 ——
        // 只比分数的话，同分时会标到别人的记录上。
        val myRank = list.indexOfFirst { it.score == board.score && it.at == roundStart } + 1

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
                .append(e.score.toString().padStart(6))
                .append(mine)
                .append("\n")
        }
        AlertDialog.Builder(this)
            .setTitle("排行榜 · 本机最好的 ${list.size} 局")
            .setMessage(sb.toString().trimEnd())
            .setPositiveButton("关闭", null)
            .setNeutralButton("清空") { _, _ -> confirmClearScores() }
            .show()
    }

    private fun confirmClearScores() {
        AlertDialog.Builder(this)
            .setTitle("清空排行榜？")
            .setMessage("这 ${Scores.MAX} 条记录会消失，不可恢复。")
            .setNegativeButton("不清", null)
            .setPositiveButton("清空") { _, _ ->
                sp.edit().remove(KEY_SCORES).apply()
                tvBest.text = "0"
                toast("已清空")
            }
            .show()
    }

    // ---------- 小控件 ----------

    private fun scoreBox(label: String, value: Int): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#2C2A33"))
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        val l = TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#9A98A6"))
            textSize = 10f
            gravity = Gravity.CENTER
        }
        val v = TextView(this).apply {
            text = value.toString()
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 17f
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
            setTextColor(Color.parseColor("#EDC22E"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#2C2A33"))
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