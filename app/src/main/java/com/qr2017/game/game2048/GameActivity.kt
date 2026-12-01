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

/**
 * 2048 的游戏界面。
 *
 * 布局全部用代码拼，不用 XML：这个页面只有「顶栏 + 棋盘」两段，
 * 而棋盘尺寸必须跟屏幕宽度精确联动（正方形），XML 反而不如直接算。
 */
class GameActivity : AppCompatActivity() {

    private lateinit var board: Board2048
    private lateinit var view: BoardView
    private lateinit var tvScore: TextView
    private lateinit var tvBest: TextView

    /** 撤销用。只留一步 —— 留多步会让"我还能反悔"变成依赖，也没那么好用。 */
    private var undoSnap: Snapshot? = null

    private val sp by lazy { getSharedPreferences("game2048", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        board = Board2048(4)
        view = BoardView(this)
        view.board = board

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#16151A"))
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
        root.addView(space(dp(12)))

        // ---------- 棋盘 ----------
        val boardWrap = FrameLayout(this)
        boardWrap.addView(view)
        root.addView(
            boardWrap,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        root.addView(space(dp(14)))

        // ---------- 底部按钮 ----------
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        bar.addView(actionBtn("撤销") { undo() }, weight())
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

        setContentView(root)

        // 每次移动前抓一张快照，撤销才有东西可回。
        // 放在 onBeforeMove 而不是 onStateChanged：后者在 move 之后才触发，
        // 那时盘面已经被改过，抓下来的"快照"就是移动后的，撤销等于没撤。
        view.onBeforeMove = { undoSnap = board.snapshot() }

        view.onStateChanged = {
            tvScore.text = board.score.toString()
            if (board.score > best()) {
                sp.edit().putInt("best", board.score).apply()
            }
            tvBest.text = best().toString()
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
        view.board = board
        view.resetAnimState()
        // 开局给两块，跟原版一致
        board.spawn()
        board.spawn()
        view.invalidate()
        tvScore.text = board.score.toString()
        tvBest.text = best().toString()
    }

    private fun best() = sp.getInt("best", 0)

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
            newGame()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前 $${board.score} 分会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重开") { _, _ -> newGame() }
            .show()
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
        AlertDialog.Builder(this)
            .setTitle("没有可以移动的格子了")
            .setMessage("本局 ${board.score} 分" +
                if (board.score >= best()) "（新纪录）" else "")
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame() }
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