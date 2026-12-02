package com.qr2017.game

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.core.Prefs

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

        /**
         * 折叠时最多显示几档。
         *
         * 3 是"扫雷三档刚好全显示"的数 —— 它本来就不该有折叠按钮。
         * 华容道 12 种布局、推箱子 12 关这种才需要收起。
         */
        const val COLLAPSED_ROWS = 3
    }

    private var tab = TAB_GAMES

    /**
     * 排行榜里**已展开**的游戏 id。
     *
     * 华容道 12 种布局、推箱子 12 关、数字华容道 3 档……
     * 十六个游戏全铺开是五六十行，谁也不想滑到底。
     * 所以默认只显示前 [COLLAPSED_ROWS] 档，点标题展开。
     *
     * 存在内存里而不是 SharedPreferences：这是"我正在看什么"的临时状态，
     * 重启应用回到全折叠才是对的 —— 存起来反而会让下次进来莫名其妙展开一堆。
     */
    private val expanded = HashSet<String>()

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
     * 排行榜页：每个游戏一张卡片，竖向排下去。
     *
     * 原来是顶部一排游戏标签、选谁看谁，还有第二排难度标签。
     * 问题有两个：游戏多了标签会挤（五个的时候"俄罗斯方块"就换行了），
     * 而且得点开才知道那个游戏有没有成绩。
     *
     * 改成一屏列出全部：游戏名、难度、前几名、最好成绩都在卡片里。
     * 想看某个游戏的完整榜单，点卡片进去 —— 那时候才需要"详情页"。
     */
    private fun renderRank() {
        body.addView(sub("只记在这台手机上 · 不上传"))

        for (g in Games.withRecords) {
            body.addView(rankCard(g), topMargin(dp(10)))
        }
    }

    /**
     * 展开/收起某个游戏的分档。
     *
     * 重绘整个排行榜会丢掉滚动位置 —— 华容道在页面中间偏下，
     * 点一下展开就被弹回顶部，那这个交互就没法用了。所以存一下再还原。
     */
    private fun toggleRank(id: String) {
        if (!expanded.add(id)) expanded.remove(id)

        val scroll = body.parent as? ScrollView
        val y = scroll?.scrollY ?: 0
        body.removeAllViews()
        renderRank()
        // 布局还没量完时 scrollTo 会被忽略，所以排到下一帧
        scroll?.post { scroll.scrollTo(0, y) }
    }

    /**
     * 一个游戏的榜单卡片。
     *
     * 多榜游戏（扫雷三档、星之战三档）每一档各占一行 ——
     * 初级 10 秒和高级 40 秒根本不是一回事，混在一条榜里没有意义。
     * 但也不需要先选档再看，直接全列出来。
     */
    private fun rankCard(g: Games.Info): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#232229"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        // ---- 标题行 ----
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = g.emoji
            textSize = 20f
            setPadding(0, 0, dp(10), 0)
        })
        head.addView(TextView(this).apply {
            text = g.name
            setTextColor(Color.parseColor("#F2F1F5"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // 单榜游戏把最好成绩放标题右侧；多榜的放各档那一行
        if (g.boards.size == 1) {
            val best = prefs.best(Games.key(g.id, g.boards.first()), g.lowerIsBetter)
            if (best > 0) head.addView(TextView(this).apply {
                text = "最好 " + bestText(best, g.unit)
                setTextColor(Color.parseColor("#EDC22E"))
                textSize = 12f
            })
        }

        // 分档超过 COLLAPSED_ROWS 的才给折叠开关。
        // 扫雷三档本来就能一屏看完，给它加个"展开"是纯噪音。
        val collapsible = g.boards.size > COLLAPSED_ROWS
        val open = !collapsible || expanded.contains(g.id)
        if (collapsible) {
            head.addView(TextView(this).apply {
                text = if (open) "收起 ⌃" else "展开 ${g.boards.size} 档 ⌄"
                setTextColor(Color.parseColor("#EDC22E"))
                textSize = 12f
                setPadding(dp(8), dp(2), 0, dp(2))
            })
            // 整张卡片的标题行都能点，不用精确点到那三个字
            head.isClickable = true
            head.setPadding(0, 0, 0, dp(2))
            head.setOnClickListener { toggleRank(g.id) }
        }
        card.addView(head)

        // ---- 每一档一行 ----
        val shown = if (open) g.boards else g.boards.take(COLLAPSED_ROWS)
        for (b in shown) {
            val list = prefs.records(Games.key(g.id, b))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(11), 0, 0)
            }

            // 档位名（单榜游戏没有名字，留空占位对齐）
            if (g.boards.size > 1) {
                row.addView(TextView(this).apply {
                    text = b.label
                    setTextColor(Color.parseColor("#9A98A6"))
                    textSize = 12f
                    width = dp(52)
                })
            }

            if (list.isEmpty()) {
                row.addView(TextView(this).apply {
                    text = "还没有成绩"
                    setTextColor(Color.parseColor("#5A5866"))
                    textSize = 12f
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            } else {
                // 前三名一行显示完，不铺开五行 ——
                // 五个游戏 × 三档 × 五行 = 七十五行，谁也不想滑。
                val brief = StringBuilder()
                for ((i, e) in list.take(3).withIndex()) {
                    if (i > 0) brief.append("  ")
                    val medal = when (i) {
                        0 -> "🥇"
                        1 -> "🥈"
                        else -> "🥉"
                    }
                    brief.append(medal).append(bestText(e.value, g.unit))
                }
                row.addView(TextView(this).apply {
                    text = brief.toString()
                    setTextColor(Color.parseColor("#D8D7DE"))
                    textSize = 13f
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                if (list.size > 3) {
                    row.addView(TextView(this).apply {
                        text = "共 ${list.size} 条"
                        setTextColor(Color.parseColor("#5A5866"))
                        textSize = 11f
                    })
                }
            }
            card.addView(row)
        }

        // 收起时明确告诉用户"后面还有"，否则会以为这游戏只有 3 档
        if (collapsible && !open) {
            card.addView(TextView(this).apply {
                text = "还有 ${g.boards.size - COLLAPSED_ROWS} 档 · 点标题展开"
                setTextColor(Color.parseColor("#5A5866"))
                textSize = 11f
                setPadding(0, dp(8), 0, 0)
                isClickable = true
                setOnClickListener { toggleRank(g.id) }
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
