package com.qr2017.game.pipes

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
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

/**
 * 接水管。**无限关卡**，不是固定题库。
 *
 * ## 为什么这游戏不做「关卡表」
 *
 * 库里推箱子 13 关、华容道 12 关、数桥 34 题，都是人工设计的题面 ——
 * 玩家反馈「关卡太少、可玩性低」，根子就在这里：**买完就没了**。
 *
 * 接水管天生能自动出题（生成树 + 随机转乱，见 [Pipes] 的注释），
 * 所以这里做成**一关接一关、越往后盘面越大**：
 *
 * ```
 * 第 1~2 关  4×4        第 7~8 关   7×7
 * 第 3~4 关  5×5        第 9 关起   8×8，之后固定 8×8、环逐关变多
 * 第 5~6 关  6×6
 * ```
 *
 * 成绩记**过关数**，越多越好。一局的「局」= 从第 1 关开始连续过，
 * 过一关自动进下一关；中途退出会存下当前关卡，回来接着打。
 *
 * ## 和别的关卡游戏的区别
 *
 * 别的游戏「第 3 关」是设计好的第 3 道题；这里的「第 3 关」是
 * **按种子随机生成**的第 3 道题，种子存在盘面里，所以退出再进还是同一道。
 */
class PipesActivity : ThemedActivity() {

    private companion object {
        const val GAME_ID = "pipes"

        /** 从第几关开始盘面不再变大（再大就点不准了）。 */
        const val MAX_SIZE_LEVEL = 9
    }

    private var level = 0                 // 0-based：第 level+1 关
    private var seed = 0L
    private lateinit var game: Pipes
    private lateinit var view: PipesView
    private lateinit var tvLevel: TextView
    private lateinit var tvProgress: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvHint: TextView

    private val sp by lazy { getSharedPreferences("pipes", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }
    private lateinit var fx: Fx

    private var cleared = 0
    private var finished = false
    private var roundAt = System.currentTimeMillis()

    /** 第 [level] 关的边长：每两关 +1，到 8 封顶。 */
    private fun sizeFor(lv: Int): Int = minOf(4 + lv / 2, 8)

    /** 第 [level] 关的加环比例：纯树太单调，慢慢加环。 */
    private fun loopFor(lv: Int): Double =
        if (lv < MAX_SIZE_LEVEL) 0.0 else minOf(0.10 + (lv - MAX_SIZE_LEVEL) * 0.06, 0.36)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)
        level = sp.getInt("level", 0).coerceAtLeast(0)
        cleared = sp.getInt("cleared", 0).coerceAtLeast(0)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
            setPadding(dp(14), dp(12), dp(14), dp(10))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(textBtn("‹ 返回") { finish() })
        tvLevel = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        head.addView(tvLevel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tvProgress = TextView(this).apply {
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        head.addView(tvProgress, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(textBtn("?") { com.qr2017.game.core.Rules.show(this, GAME_ID) })
        root.addView(head)

        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
        }
        tools.addView(textBtn("↺ 撤销") { undo() })
        tools.addView(textBtn("换一局") { confirmReroll() })
        tools.addView(textBtn("从头开始") { confirmRestart() })
        root.addView(tools)

        tvBest = TextView(this).apply {
            setTextColor(Palette.p("#EDC22E"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(6))
        }
        root.addView(tvBest)

        view = PipesView(this)
        view.onTap = { i -> onTap(i) }
        root.addView(
            FrameLayout(this).apply { addView(view) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvHint = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(tvHint)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(14), dp(12) + bars.top, dp(14), dp(10) + bars.bottom)
            insets
        }
        setContentView(root)

        restoreOrNew()
        refreshLabels()
    }

    override fun onPause() {
        super.onPause()
        if (!this::game.isInitialized) return
        if (!finished && !game.isSolved()) {
            sp.edit()
                .putString("board", game.serialize())
                .putInt("level", level)
                .putInt("cleared", cleared)
                .putLong("seed", seed)
                .apply()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fx.isInitialized) fx.release()
    }

    // ---------- 局面 ----------

    private fun restoreOrNew() {
        val saved = sp.getString("board", null)
        val savedSeed = sp.getLong("seed", 0L)
        if (saved != null && savedSeed != 0L) {
            val g = Pipes(sizeFor(level), savedSeed, loopFor(level))
            if (g.deserialize(saved) && !g.isSolved()) {
                seed = savedSeed
                game = g
                finished = false
                attach()
                return
            }
        }
        newLevel()
    }

    /** 生成当前关。 */
    private fun newLevel() {
        finished = false
        // ⚠ 不要用 0x9E3779B97F4A7C15L：它超过 Long.MAX，Kotlin 报「Value out of range」
        //（CI 抓到的，check_static.py 只看十六进制位数，查不出值域）
        seed = System.nanoTime() xor (level * 1_000_003L) xor (sizeFor(level).toLong() shl 40)
        game = Pipes(sizeFor(level), seed, loopFor(level))
        sp.edit()
            .putInt("level", level)
            .putInt("cleared", cleared)
            .putLong("seed", seed)
            .apply()
        attach()
    }

    private fun attach() {
        view.game = game
        view.requestLayout()
        view.invalidate()
        refreshLabels()
    }

    private fun refreshLabels() {
        tvLevel.text = "第 ${level + 1} 关"
        val total = game.size * game.size
        tvProgress.text = "${game.connectedCells()}/$total"
        val best = prefs.best(boardKey(), lowerIsBetter = false)
        tvBest.text = "最好 过 ${if (best <= 0) "—" else "$best 关"}"
        tvHint.text = "点一下转 90° · 全部接通进下一关（盘面会变大）"
    }

    private fun onTap(i: Int) {
        if (finished) return
        val before = game.connectedCells()
        val m = game.turn(i)
        view.invalidate()
        fx.buzz(5)
        if (game.connectedCells() > before) fx.buzz(9)
        refreshLabels()
        if (game.isSolved()) onCleared()
    }

    private fun onCleared() {
        if (finished) return
        finished = true
        cleared += 1
        fx.beep(Fx.Kind.SCORE)
        view.invalidate()
        // 过关立刻记一次成绩：万一后面卡死/退出，这一关的成果已经落袋
        prefs.addRecord(boardKey(), cleared, roundAt, lowerIsBetter = false)
        sp.edit()
            .putInt("cleared", cleared)
            .remove("board")
            .apply()

        AlertDialog.Builder(this)
            .setTitle("通了！")
            .setMessage(
                "第 ${level + 1} 关 · ${game.moves} 次旋转\n" +
                    "已连续过 $cleared 关" +
                    (if (sizeFor(level + 1) > sizeFor(level)) "\n下一关盘面变大为 ${sizeFor(level + 1)}×${sizeFor(level + 1)}" else "")
            )
            .setCancelable(false)
            .setNegativeButton("先歇会儿") { _, _ -> finish() }
            .setPositiveButton("下一关") { _, _ ->
                level += 1
                roundAt = System.currentTimeMillis()
                newLevel()
            }
            .show()
    }

    private fun undo() {
        if (finished) return
        if (game.undo()) {
            view.invalidate()
            refreshLabels()
            fx.buzz(4)
        } else {
            fx.buzz(3)
        }
    }

    /** 换一局：同一关，换种子重生成。不计成绩、不再往上加关。 */
    private fun confirmReroll() {
        if (game.moves == 0) { newLevel(); return }
        AlertDialog.Builder(this)
            .setTitle("换一局？")
            .setMessage("当前这关的进度会清空，关卡数不变。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("换") { _, _ -> newLevel() }
            .show()
    }

    private fun confirmRestart() {
        AlertDialog.Builder(this)
            .setTitle("从第 1 关重来？")
            .setMessage("当前关卡进度会清空（成绩榜不受影响）。")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重来") { _, _ ->
                level = 0
                cleared = 0
                roundAt = System.currentTimeMillis()
                newLevel()
            }
            .show()
    }

    /**
     * **只有一份榜**。
     *
     * 不按尺寸分榜：成绩本来就是「连续过关数」，一局里盘面自己会变大，
     * 按尺寸拆开反而没法表达「我从头打到第 12 关」这件事。
     */
    private fun boardKey(): String = GAME_ID

    private fun textBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 14f
        setPadding(dp(8), dp(6), dp(8), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
