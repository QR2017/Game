package com.qr2017.game.spider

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
import com.qr2017.game.Games
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ThemedActivity

/**
 * 蜘蛛纸牌。
 *
 * ## 成绩口径
 *
 * 记 Windows 版那套分值（起手 500，每步 -1，每收一串 +100），**越高越好**。
 * 不用步数：步数被发牌次数和拆串时机左右，拿步数排名会让「故意拖」
 * 比「打得干净」更占便宜。
 *
 * ## 为什么每局都从种子表里取
 *
 * 见 [SpiderSeeds] —— 只发验证过可解的牌，避免玩半小时发现赢不了。
 *
 * ## 三档花色，各一个榜
 *
 * 1 花色 / 2 花色 / 4 花色。4 花色极难，种子表短，界面上照常给，
 * 但重开时必然换到另一个种子（表里就那么多手）。
 */
class SpiderActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "spider"
    }

    private lateinit var game: Spider
    private lateinit var view: SpiderView
    private lateinit var tvScore: TextView
    private lateinit var tvRuns: TextView
    private lateinit var tvDeals: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvTime: TextView
    private lateinit var levelRow: LinearLayout

    private val sp by lazy { getSharedPreferences("spider", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    /** 当前档位。初始值取第一个**有验证种子**的档，见 [firstPlayable]。 */
    private var suits = firstPlayable()
    private var won = false
    private var startAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvScore = stat("0 分")
        tvRuns = stat("0/8")
        head.addView(tvScore, weight())
        head.addView(tvRuns, weight())
        head.addView(textBtn("悔棋") { undo() })
        head.addView(textBtn("发牌") { onDeal() })
        head.addView(textBtn("重来") { confirmReset() })
        head.addView(textBtn("?") { Rules.show(this, GAME_ID) })
        root.addView(head)

        levelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(2))
        }
        root.addView(levelRow)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
        }
        tvTime = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 12f
        }
        tvDeals = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 12f
            gravity = Gravity.CENTER
        }
        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.END
        }
        row2.addView(tvTime, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(tvDeals, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(tvBest, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row2)

        view = SpiderView(this)
        view.onTap = { col, y -> onCol(col, y) }
        view.onStockTap = { onDeal() }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "点一列选牌，再点目标列搬过去 · 「发牌」给每列补一张（有空列时不能发）"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(10) + bars.top, dp(12), dp(10) + bars.bottom)
            insets
        }
        setContentView(root)

        buildLevelChips()
        restoreOrNew()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        saveNow()
    }

    /**
     * 当前档位对应的存储键。
     *
     * [Games.key] 要的是 `Board` 而不是字符串 —— 榜的键统一由 `Games.SPIDER_BOARDS`
     * 生成，别处不能自己拼 `"spider/s1"` 这种字面量，否则改档位名就漏了旧榜。
     */
    private fun boardKey(): String {
        val board = Games.SPIDER_BOARDS.firstOrNull { it.key == "s$suits" }
            ?: Games.SPIDER_BOARDS[0]
        return Games.key(GAME_ID, board)
    }

    // ---------- 档位 ----------

    /**
     * 第一个可玩的档位。
     *
     * 没通过求解器验证的档位**不进界面** —— 摆一个「选进去发现每局都赢不了」
     * 的档位，比不摆更糟。
     */
    private fun firstPlayable(): Int =
        listOf(1, 2).firstOrNull { SpiderSeeds.has(it) } ?: 1

    private fun buildLevelChips() {
        levelRow.removeAllViews()
        for (s in listOf(1, 2).filter { SpiderSeeds.has(it) }) {
            val on = s == suits
            val tv = TextView(this).apply {
                text = "${s}花"
                textSize = 13f
                setPadding(dp(14), dp(6), dp(14), dp(6))
                setTextColor(if (on) Palette.p("#16151A") else Palette.p("#9A98A6"))
                typeface = if (on) android.graphics.Typeface.DEFAULT_BOLD
                else android.graphics.Typeface.DEFAULT
                isClickable = true
                setOnClickListener {
                    if (s != suits) switchTo(s)
                }
            }
            if (on) {
                tv.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(13).toFloat()
                    setColor(Palette.p("#EDC22E"))
                }
            }
            levelRow.addView(tv, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(6) })
        }
        // 只有一档时不显示任何提示；两档以上给一句说明难度递增
        if (listOf(1, 2).count { SpiderSeeds.has(it) } > 1) {
            levelRow.addView(TextView(this).apply {
                text = "· 花色越多越难"
                setTextColor(Palette.p("#6E6C7A"))
                textSize = 11f
            })
        }
    }

    private fun switchTo(s: Int) {
        // 切档前先存当前进度，切回来能接上
        saveNow()
        suits = s
        buildLevelChips()
        restoreOrNew()
    }

    private fun saveNow() {
        if (!this::game.isInitialized || won) return
        if (game.moves > 0 && !game.isWon()) {
            sp.edit()
                .putString("board_$suits", game.serialize())
                .putLong("spent_$suits", SystemClock.elapsedRealtime() - startAt)
                .apply()
        }
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        // 存档是按档位分开的：键里带花色，否则切档会读到别档的局面
        val keyBoard = "board_$suits"
        val saved = sp.getString(keyBoard, null)
        if (saved != null) {
            // 先随便用一个种子构造，deserialize 会把存档里的 seed 读回来
            val preview = Spider(0, suits)
            if (preview.deserialize(saved) && !preview.isWon()) {
                game = preview
                val spent = sp.getLong("spent_$suits", 0L)
                startAt = SystemClock.elapsedRealtime() - spent
                attach()
                return
            }
        }
        newGame(suits)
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

    private fun newGame(s: Int) {
        won = false
        // 已打过多少局：靠种子表轮转，避免连开两次同一手牌
        val played = sp.getInt("played_$s", 0)
        val seed = SpiderSeeds.pick(s, played)
        sp.edit().putInt("played_$s", played + 1).apply()

        game = Spider(seed, s)
        startAt = SystemClock.elapsedRealtime()
        sp.edit().remove("board_$s").remove("spent_$s").apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.clearSelection()
        refreshLabels()
    }

    private fun elapsedSec(): Int =
        ((SystemClock.elapsedRealtime() - startAt) / 1000L).toInt().coerceAtLeast(0)

    private fun refreshLabels() {
        tvScore.text = "${game.score()} 分"
        tvRuns.text = "${game.done}/8"
        tvTime.text = "用时 ${elapsedSec()} 秒"
        tvDeals.text = "剩 ${game.dealsLeft()} 次发牌"
        val best = prefs.best(boardKey(), lowerIsBetter = false)
        tvBest.text = "最高 ${if (best <= 0) "—" else "$best 分"}"
        view.invalidate()
    }

    // ---------- 交互 ----------

    private fun onCol(col: Int, y: Float) {
        if (won) return

        // 已有选中：先尝试搬过去
        if (view.selCol >= 0 && view.selCount > 0) {
            if (view.selCol == col) {
                // 点同一列 = 取消选中
                view.clearSelection()
                fx.buzz(4)
                return
            }
            if (game.move(view.selCol, view.selCount, col)) {
                view.clearSelection()
                fx.buzz(8)
                refreshLabels()
                afterMove()
                return
            }
            // 搬不过去：如果新点的是有牌的列，改选它；否则报错清选中
            if (game.cols[col].isNotEmpty()) {
                view.clearSelection()
                select(col, y)
                return
            }
            view.clearSelection()
            fx.buzz(4)
            onInvalid()
            return
        }

        select(col, y)
    }

    /**
     * 选中某列从被点那张起的一段。
     *
     * 手感的口径：**点哪张就从哪张开始选**，但不超过这一列能整体搬走的上限
     * （同花连续段）。所以点了中间一张不会被强行扩到整列 —— 5-4-3-2-A
     * 全同花时，点 3 就是搬 3-2-A，点 5 才是搬整串。
     */
    private fun select(col: Int, y: Float) {
        if (game.cols[col].isEmpty()) {
            fx.buzz(4)
            onInvalid()
            return
        }
        val max = game.movableLen(col)
        if (max <= 0) {
            fx.buzz(4)
            return
        }
        val n = game.cols[col].size
        val idx = view.hitIndex(col, y).coerceIn(0, n - 1)
        // 点中的位置到列尾的张数，但不能超过「同花连续段」的长度
        val want = (n - idx).coerceAtMost(max)
        if (want <= 0) {
            fx.buzz(4)
            return
        }
        // 点在了暗牌上（idx < faceDown）→ 只能从明牌段头开始选；
        // 且选中的张数不能超过「能整体搬走」的上限
        val upStart = n - game.upCount(col)
        val start = (n - want).coerceAtLeast(upStart)
        val count = (n - start).coerceAtMost(max)
        if (count <= 0) {
            fx.buzz(4)
            return
        }
        view.setSelection(col, count)
        fx.buzz(5)
    }

    private fun onInvalid() {
        // 搬不动时轻震一下即可，不弹窗打断
        fx.buzz(4)
    }

    private fun afterMove() {
        if (game.isWon()) {
            onWon()
            return
        }
        // 没有可走的牌又没有可发的牌 = 死局
        if (!hasAnyMove() && game.dealsLeft() <= 0) {
            AlertDialog.Builder(this)
                .setTitle("走不动了")
                .setMessage("已收 ${game.done} 串，还剩 ${104 - game.done * 13} 张牌无处可去。")
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("重来") { _, _ -> newGame(suits) }
                .show()
        }
    }

    private fun hasAnyMove(): Boolean {
        for (src in 0 until Spider.COLS) {
            val max = game.movableLen(src)
            if (max <= 0) continue
            for (count in 1..max) {
                for (dst in 0 until Spider.COLS) {
                    if (src == dst) continue
                    if (!game.canMove(src, count, dst)) continue
                    if (game.cols[dst].isEmpty() && count == game.cols[src].size) continue
                    return true
                }
            }
        }
        return false
    }

    private fun onDeal() {
        if (won) return
        view.clearSelection()
        if (!game.deal()) {
            // 有空列或牌堆空了
            if (game.dealsLeft() <= 0) {
                toast("牌堆已经发完了")
            } else {
                toast("有空列时不能发牌，先把空列填上")
            }
            fx.buzz(4)
            return
        }
        fx.buzz(6)
        refreshLabels()
        afterMove()
    }

    private fun onWon() {
        if (won) return
        won = true
        fx.beep(Fx.Kind.SCORE)

        val secs = elapsedSec().coerceAtLeast(1)
        val score = game.score()
        sp.edit().remove("board_$suits").remove("spent_$suits").apply()

        val rank = prefs.addRecord(
            boardKey(), score, startAt, lowerIsBetter = false
        )
        refreshLabels()

        AlertDialog.Builder(this)
            .setTitle("过关！")
            .setMessage(
                "$suits 花色 · ${game.moves} 步 · 用时 $secs 秒\n得分 $score" +
                    when {
                        rank == 1 -> "\n（新纪录！）"
                        rank > 0 -> "\n（第 $rank 名）"
                        else -> ""
                    }
            )
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来一局") { _, _ -> newGame(suits) }
            .show()
    }

    private fun undo() {
        if (won) return
        view.clearSelection()
        if (!game.undo()) {
            fx.buzz(4)
            return
        }
        fx.buzz(5)
        refreshLabels()
    }

    private fun confirmReset() {
        if (game.moves == 0) {
            newGame(suits)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新开始？")
            .setMessage("当前这局 ${game.moves} 步会清空。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ -> newGame(suits) }
            .show()
    }

    // ---------- 小控件 ----------

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun stat(initial: String): TextView = TextView(this).apply {
        text = initial
        setTextColor(Palette.p("#F2F1F5"))
        textSize = 14f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 13f
        setPadding(dp(6), dp(6), dp(6), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight() =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
