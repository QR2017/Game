package com.qr2017.game

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Prefs
import com.qr2017.game.core.Records

/**
 * 主界面。三个 tab：游戏 / 排行榜 / 我的。
 *
 * 用「一个 Activity 换内容」而不是三个 Activity 或 Fragment：
 * 三个页面都很轻（列表 + 开关），切 tab 时没有动画也不需要状态恢复，
 * 用 Fragment 得引依赖，用 Activity 会让返回栈变成"返回回到了几个 tab"。
 */
class HomeActivity : AppCompatActivity() {

    private companion object {
        const val TAB_GAMES = 0
        const val TAB_RANK = 1
        const val TAB_ME = 2
    }

    private var tab = TAB_GAMES

    /** 排行榜当前选中的游戏下标 / 榜内分组下标（扫雷的难度）。 */
    private var rankGame = 0
    private var rankBoard = 0

    private lateinit var prefs: Prefs

    private lateinit var body: LinearLayout
    private lateinit var navRow: LinearLayout
    private val navItems = ArrayList<LinearLayout>()
    private val navIcons = ArrayList<TextView>()
    private val navLabels = ArrayList<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#16151A"))
        }

        // 标题栏
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(10))
        }
        tvTitle = TextView(this).apply {
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
        }
        head.addView(tvTitle)
        root.addView(head)

        // 内容区（可滚）
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(16))
        }
        root.addView(
            ScrollView(this).apply { addView(body) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // 底部导航
        navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#1E1D24"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        addNav("🎮", "游戏", TAB_GAMES)
        addNav("🏆", "排行榜", TAB_RANK)
        addNav("👤", "我的", TAB_ME)
        root.addView(navRow)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // 顶部给标题栏，底部给导航栏 —— 不这么做，系统手势条会压住 tab
            head.setPadding(dp(20), dp(18) + bars.top, dp(20), dp(10))
            navRow.setPadding(dp(8), dp(6), dp(8), dp(6) + bars.bottom)
            insets
        }

        setContentView(root)
        show(TAB_GAMES)
    }

    override fun onResume() {
        super.onResume()
        // 从游戏回来时刷新：刚打完的分要立刻出现在排行榜上
        show(tab)
    }

    // ---------- 导航 ----------

    private fun addNav(icon: String, label: String, index: Int) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(4))
            isClickable = true
            setOnClickListener { show(index) }
        }
        val i = TextView(this).apply {
            text = icon
            textSize = 19f
            gravity = Gravity.CENTER
        }
        val t = TextView(this).apply {
            text = label
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(1), 0, 0)
        }
        col.addView(i)
        col.addView(t)
        navRow.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        navItems.add(col)
        navIcons.add(i)
        navLabels.add(t)
    }

    private fun show(index: Int) {
        tab = index
        for ((i, col) in navItems.withIndex()) {
            val on = i == index
            val color = if (on) Color.parseColor("#EDC22E") else Color.parseColor("#6E6C7A")
            navIcons[i].setTextColor(color)
            navLabels[i].setTextColor(color)
            col.alpha = if (on) 1f else 0.8f
        }
        body.removeAllViews()
        when (index) {
            TAB_GAMES -> {
                tvTitle.text = "小游戏"
                renderGames()
            }
            TAB_RANK -> {
                tvTitle.text = "排行榜"
                renderRank()
            }
            else -> {
                tvTitle.text = "我的"
                renderMe()
            }
        }
    }

    private lateinit var tvTitle: TextView

    // ---------- 游戏列表 ----------

    private fun renderGames() {
        body.addView(sub("不联网 · 没有广告 · 装完就能玩"))
        for (g in Games.all) body.addView(gameCard(g), topMargin(dp(10)))
    }

    private fun gameCard(g: Games.Info): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232229"))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            alpha = if (g.ready) 1f else 0.42f
            setOnClickListener {
                if (g.ready) g.open?.invoke(this@HomeActivity)
                else toast("${g.name} 还在做")
            }
        }

        row.addView(TextView(this).apply {
            text = g.emoji
            textSize = 26f
            setPadding(0, 0, dp(14), 0)
        })

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = g.name
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
        })
        col.addView(TextView(this).apply {
            text = if (g.ready) g.desc else "还在做"
            setTextColor(Color.parseColor("#9A98A6"))
            textSize = 12f
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (g.ready) {
            // 顺手把最高成绩显示在卡片上，不用点进排行榜才知道
            // 多榜的游戏（扫雷）取三档里最好的那个显示
            val best = Games.keysOf(g)
                .map { prefs.best(it, g.lowerIsBetter) }
                .filter { it > 0 }
                .let { if (it.isEmpty()) 0 else if (g.lowerIsBetter) it.min() else it.max() }
            if (best > 0) {
                row.addView(TextView(this).apply {
                    text = bestText(best, g.unit)
                    setTextColor(Color.parseColor("#6E6C7A"))
                    textSize = 12f
                    setPadding(0, 0, dp(8), 0)
                })
            }
            row.addView(TextView(this).apply {
                text = "›"
                setTextColor(Color.parseColor("#EDC22E"))
                textSize = 22f
            })
        }
        return row
    }

    // ---------- 排行榜 ----------

    /**
     * 排行榜页：顶部一排游戏标签，选谁看谁。
     *
     * 原来是四个游戏纵向堆成四张卡片，滑下去才知道后面还有什么，
     * 而且扫雷三档用时的记录全混在一张榜里 —— 初级 10 秒和高级 40 秒
     * 根本不是一回事，排在一起就没有意义。
     */
    private fun renderRank() {
        body.addView(sub("只记在这台手机上 · 不上传"))

        // ---------- 第一排：选游戏（横向滚动） ----------
        // 原来是等分宽度，五个游戏时"俄罗斯方块"被压成两行。
        // 游戏只会越来越多，等分迟早全部换行 —— 改成横向滚动，
        // 每个标签按内容占宽，加多少游戏都不会挤。
        val gameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        for ((i, g) in Games.withRecords.withIndex()) {
            gameRow.addView(tabChip("${g.emoji} ${g.name}", i == rankGame, hpad = true) {
                rankGame = i
                rankBoard = 0
                show(TAB_RANK)
            })
            if (i < Games.withRecords.size - 1) gameRow.addView(hgap(dp(6)))
        }
        val gameScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(12), 0, 0)
            addView(gameRow)
        }
        body.addView(gameScroll)

        val g = Games.withRecords.getOrNull(rankGame) ?: return

        // ---------- 第二排：只有多榜的游戏才需要（目前是扫雷） ----------
        if (g.boards.size > 1) {
            val boardRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            }
            for ((i, b) in g.boards.withIndex()) {
                val on = i == rankBoard
                boardRow.addView(tabChip(b.label, on, small = true) {
                    rankBoard = i
                    show(TAB_RANK)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (i < g.boards.size - 1) boardRow.addView(hgap(dp(6)))
            }
            body.addView(boardRow)
        }

        val board = g.boards.getOrNull(rankBoard) ?: g.boards.first()
        val list = prefs.records(Games.key(g.id, board))
        body.addView(rankCard(g, board, list), topMargin(dp(12)))

        // ---------- 玩法提示 ----------
        // 空榜时给一句怎么玩的，比只有"还没有成绩"有信息量
        if (list.isEmpty()) {
            body.addView(TextView(this).apply {
                text = g.desc
                setTextColor(Color.parseColor("#6E6C7A"))
                textSize = 12f
                setPadding(dp(4), dp(10), 0, 0)
            })
        }
    }

    /**
     * 标签按钮。选中的用主色，未选中的灰下去。
     *
     * `hpad` 用于横向滚动的场景：那种地方不能等分，必须靠左右内边距撑开，
     * 否则 wrap_content 会贴着文字，看着像一坨。
     */
    private fun tabChip(
        label: String,
        on: Boolean,
        small: Boolean = false,
        hpad: Boolean = false,
        onClick: () -> Unit
    ): TextView =
        TextView(this).apply {
            text = label
            textSize = if (small) 12f else 13f
            gravity = Gravity.CENTER
            val h = if (hpad) dp(14) else 0
            setPadding(h, dp(if (small) 7 else 9), h, dp(if (small) 7 else 9))
            setTextColor(
                if (on) Color.parseColor("#EDC22E") else Color.parseColor("#9A98A6")
            )
            setBackgroundColor(
                if (on) Color.parseColor("#3A3140") else Color.parseColor("#232229")
            )
            typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun rankCard(
        g: Games.Info,
        board: Games.Board,
        list: List<com.qr2017.game.core.ScoreEntry>
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#232229"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = if (board.label.isEmpty()) g.name else "${g.name} · ${board.label}"
        head.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val best = Records.best(list, g.lowerIsBetter)
        if (best > 0) {
            head.addView(TextView(this).apply {
                text = "最好 " + bestText(best, g.unit)
                setTextColor(Color.parseColor("#EDC22E"))
                textSize = 12f
            })
        }
        card.addView(head)

        if (list.isEmpty()) {
            card.addView(TextView(this).apply {
                text = "还没有成绩"
                setTextColor(Color.parseColor("#6E6C7A"))
                textSize = 12f
                setPadding(0, dp(8), 0, 0)
            })
            return card
        }

        // 最多显示 5 条，再多卡片会挤满整屏。想看全部去点卡片。
        for ((i, e) in list.take(5).withIndex()) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(7), 0, 0)
            }
            line.addView(TextView(this).apply {
                text = if (i == 0) "🥇" else "  ${i + 1}"
                setTextColor(Color.parseColor("#9A98A6"))
                textSize = 13f
                gravity = Gravity.CENTER
                width = dp(28)
            })
            line.addView(TextView(this).apply {
                text = bestText(e.value, g.unit)
                setTextColor(if (i == 0) Color.parseColor("#EDC22E") else Color.parseColor("#D8D7DE"))
                textSize = 14f
                typeface = if (i == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setPadding(dp(6), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            line.addView(TextView(this).apply {
                text = agoText(e.at)
                setTextColor(Color.parseColor("#6E6C7A"))
                textSize = 11f
            })
            card.addView(line)
        }

        if (list.size > 5) {
            card.addView(TextView(this).apply {
                text = "还有 ${list.size - 5} 条…"
                setTextColor(Color.parseColor("#6E6C7A"))
                textSize = 11f
                setPadding(0, dp(6), 0, 0)
            })
        }
        return card
    }

    // ---------- 我的 ----------

    private fun renderMe() {
        body.addView(sectionTitle("玩起来"))

        body.addView(toggleRow(
            "震动反馈", "吃分、撞墙时轻震一下",
            prefs.vibrate
        ) { prefs.vibrate = it }, topMargin(dp(8)))

        body.addView(toggleRow(
            "音效", "吃到和结束时发声",
            prefs.sound
        ) { prefs.sound = it }, topMargin(dp(8)))

        body.addView(sectionTitle("数据"), topMargin(dp(22)))
        body.addView(TextView(this).apply {
            text = "成绩只存在这台手机上，卸载就没了。"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            setPadding(0, 0, 0, dp(8))
        })

        val clearRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232229"))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            setOnClickListener { confirmClear() }
        }
        clearRow.addView(TextView(this).apply {
            text = "清除所有记录"
            setTextColor(Color.parseColor("#E57373"))
            textSize = 15f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(clearRow, topMargin(dp(4)))

        body.addView(sectionTitle("关于"), topMargin(dp(22)))
        body.addView(TextView(this).apply {
            text = "小游戏合集 · ${Games.all.size} 个都在一个应用里\n不联网、不收集任何数据，没有广告。"
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 12f
            setLineSpacing(dp(4).toFloat(), 1f)
        })
    }

    private fun toggleRow(title: String, desc: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232229"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 15f
        })
        col.addView(TextView(this).apply {
            text = desc
            setTextColor(Color.parseColor("#6E6C7A"))
            textSize = 11f
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // 自绘开关。用 Switch 需要引 Material 之外的主题适配，
        // 这里只有两个状态，画一个够用。
        val sw = TextView(this).apply {
            text = if (initial) "开" else "关"
            setTextColor(if (initial) Color.parseColor("#16151A") else Color.parseColor("#9A98A6"))
            textSize = 12f
            gravity = Gravity.CENTER
            setBackgroundColor(
                if (initial) Color.parseColor("#EDC22E") else Color.parseColor("#2C2A33")
            )
            setPadding(dp(18), dp(7), dp(18), dp(7))
            isClickable = true
        }
        var state = initial
        sw.setOnClickListener {
            state = !state
            sw.text = if (state) "开" else "关"
            sw.setTextColor(if (state) Color.parseColor("#16151A") else Color.parseColor("#9A98A6"))
            sw.setBackgroundColor(
                if (state) Color.parseColor("#EDC22E") else Color.parseColor("#2C2A33")
            )
            onChange(state)
        }
        row.addView(sw)
        return row
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle("清除所有记录？")
            .setMessage("所有游戏的成绩都会消失（含扫雷三档难度），不可恢复。震动和音效设置不受影响。")
            .setNegativeButton("不清", null)
            .setPositiveButton("清除") { _, _ ->
                prefs.clearAllRecords(Games.all.flatMap { Games.keysOf(it) })
                toast("记录已清除")
                show(TAB_RANK)
            }
            .show()
    }

    // ---------- 小工具 ----------

    private fun bestText(v: Int, unit: String) = "$v $unit"

    /** 相对时间。显示"今天/昨天/N 天前"，比一个时间戳有意义得多。 */
    private fun agoText(at: Long): String {
        val diff = System.currentTimeMillis() - at
        val day = diff / (24 * 3600 * 1000)
        return when {
            day <= 0 -> "今天"
            day == 1L -> "昨天"
            day < 30 -> "$day 天前"
            else -> "${day / 30} 个月前"
        }
    }

    private fun sectionTitle(t: String): TextView = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#9A98A6"))
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(8))
    }

    private fun sub(t: String): TextView = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#6E6C7A"))
        textSize = 12f
    }

    /** 横向间距。用 View 撑开而不是 margin —— margin 在 weight 布局里会被均分掉。 */
    private fun hgap(v: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(v, 1)
    }

    private fun topMargin(v: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = v }

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}