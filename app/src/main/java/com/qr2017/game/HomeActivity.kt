package com.qr2017.game

import com.qr2017.game.core.Palette
import com.qr2017.game.core.Rules
import com.qr2017.game.core.ThemedActivity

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
class HomeActivity : ThemedActivity() {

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

        /**
         * 分类收起时先显示几个。
         *
         * 2 个：让每个分类都"露个脸"，一眼能看出这组是干嘛的，
         * 又不至于把四个分类撑成一屏。想全看就点分组标题。
         */
        const val CAT_PREVIEW = 2

        /** 当前 tab 的保存键。 */
        const val KEY_TAB = "home_tab"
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
            setBackgroundColor(Palette.p("#16151A"))
        }

        // 标题栏
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(10))
        }
        tvTitle = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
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
            setBackgroundColor(Palette.p("#1E1D24"))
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
        // 恢复上次所在的 tab。
        //
        // 原来这里写死 show(TAB_GAMES)：换主题时 recreate() 重建 Activity，
        // 用户在「我的」点开关，页面重建后又被踹回首页 ——
        // 开关就在「我的」里，人却不在「我的」了，看着像切完主题就丢了位置。
        show(savedInstanceState?.getInt(KEY_TAB, TAB_GAMES) ?: TAB_GAMES)
    }

    /**
     * 记录当前 tab。
     *
     * `recreate()` 会走完整的销毁重建流程，这一份就是它唯一能带过河的东西。
     * 排行榜的展开态和首页的分类折叠态存在内存里（`expanded` / `collapsedCats`），
     * 重建后归零 —— 那是有意的：切完主题回到默认折叠态不奇怪。
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, tab)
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
            setPadding(dp(10), dp(7), dp(10), dp(5))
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
        // 旧版只改了文字颜色，但图标是 emoji（🎮🏆👤）——
        // **emoji 字形自带颜色，setTextColor 对它完全无效**，
        // 于是选中时只有 11sp 的小字在变色，用户报「排行榜没有选中效果」。
        // 现在改用「背景药丸 + 标签加粗」做选中态，跟图标是什么无关。
        for ((i, col) in navItems.withIndex()) {
            val on = i == index
            val color = if (on) Palette.accent else Palette.p("#6E6C7A")
            navIcons[i].setTextColor(color)
            navLabels[i].setTextColor(color)
            navLabels[i].setTypeface(
                null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            col.background = if (on) navPill() else null
            col.alpha = 1f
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

    /**
     * 游戏列表。
     *
     * 十七个游戏铺成一条长列表已经有点滑不动了，所以分三段：
     * ①置顶 + 最近常玩（只在有内容时出现）；②按分类分组的全部游戏；
     * ③每组可折叠，默认前 [CAT_PREVIEW] 个，展开看全组。
     *
     * 为什么"最近常玩"排在置顶之后而不是在分类里高亮：
     * 找东西的人走的是"我知道它在哪一类"的路径，重玩的人走的是"我上把玩的那个"。
     * 两条路径不该互相插队，所以上下分开。
     */
    private fun renderGames() {
        // 0.2.13 起加了局域网对战，所以要了 INTERNET 权限。
        // 这里不能再写"不联网"—— 那句话已经不成立了，写了就是骗人。
        // 现在准确的卖点是：不登录、没有广告、只有同一 Wi-Fi 内互发数据。
        body.addView(sub("不用登录 · 没有广告 · 装完就能玩"))

        // ---- 局域网对战（固定横幅） ----
        //
        // 0.2.13 第一版把它当成普通游戏塞进「对弈」分类末尾 —— 实际根本看不见：
        // 那个分类有 14 个游戏、默认只露前 2 个，得先展开再滑到底才找得到。
        // 用户的原话是「没看到有房间入口」。
        //
        // 所以它不参与分类，单独做一条横幅放在最上面。它也确实不是"一个游戏"：
        // 是另一种对手，跟「跟 AI 下」不是一个层级的东西，混在棋类列表里本来就不对。
        body.addView(lanBanner(), topMargin(dp(12)))

        // ---- 置顶 ----
        val pinnedGames = Games.all.filter { prefs.isPinned(it.id) && it.ready }
        if (pinnedGames.isNotEmpty()) {
            body.addView(sectionTitle("置顶"), topMargin(dp(14)))
            addGameCards(pinnedGames)
        }

        // ---- 最近常玩 ----
        val recentGames = prefs.recent
            .mapNotNull { Games.byId(it) }
            .filter { it.ready && !prefs.isPinned(it.id) }
            .take(4)
        if (recentGames.isNotEmpty()) {
            body.addView(sectionTitle("最近常玩"), topMargin(dp(14)))
            addGameCards(recentGames)
        }

        // ---- 分类 ----
        for (cat in Games.Cat.entries) {
            // 联机入口已在最上面单独立了横幅，这里再列一次就重复了
            val list = Games.all.filter { it.cat == cat && it.id != Games.ID_LAN }
            if (list.isEmpty()) continue

            val open = !collapsedCats.contains(cat)
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(18), 0, dp(6))
                isClickable = true
                setOnClickListener { toggleCat(cat) }
            }
            header.addView(TextView(this).apply {
                text = cat.label
                setTextColor(Palette.p("#9A98A6"))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            header.addView(TextView(this).apply {
                text = if (open) "${list.size} 个 ⌃" else "${list.size} 个 ⌄"
                setTextColor(Palette.p("#5A5866"))
                textSize = 11f
            })
            body.addView(header)

            val shown = if (open) list else list.take(CAT_PREVIEW)
            addGameCards(shown)
            if (!open && list.size > CAT_PREVIEW) {
                body.addView(TextView(this).apply {
                    text = "还有 ${list.size - CAT_PREVIEW} 个 · 点分组展开"
                    setTextColor(Palette.p("#5A5866"))
                    textSize = 11f
                    setPadding(dp(4), dp(6), 0, 0)
                    isClickable = true
                    setOnClickListener { toggleCat(cat) }
                })
            }
        }
    }

    /**
     * 平板上卡片排几列。
     *
     * 手机（内容区 ≈ 360dp）一列；平板每张卡有 700dp 以上就分两列。
     * 一行卡片拉到 900dp、左边一个 emoji 右边一个箭头、中间空着 600dp，
     * 是"装上了但没适配"最典型的观感。
     * 不排三列：内容宽上限 900dp 下每列只剩 290dp，
     * 游戏名+描述会挤成两行，反而比两列难读。
     */
    private fun gameColumns(): Int {
        val cfg = resources.configuration
        // 只给平板开双列。手机横屏虽然也能到 800dp 宽，
        // 但那是"把手机转过来"，用户对一排卡片的预期没变；
        // 突然变成两列反而像出了 bug。
        if (cfg.smallestScreenWidthDp < ThemedActivity.TABLET_MIN_WIDTH_DP) return 1
        val contentDp = minOf(cfg.screenWidthDp, ThemedActivity.CONTENT_MAX_WIDTH_DP)
        return if (contentDp >= 700) 2 else 1
    }

    /**
     * 把一串游戏卡片按 [gameColumns] 排成网格。
     *
     * 每张卡 weight=1，最后一行不满就用空 View 补位 ——
     * 不然单独一张卡会自己拉满整行宽，跟上面的两列对不齐。
     */
    private fun addGameCards(list: List<Games.Info>) {
        val cols = gameColumns()
        if (cols <= 1) {
            for (g in list) body.addView(gameCard(g), topMargin(dp(8)))
            return
        }
        var i = 0
        while (i < list.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in 0 until cols) {
                if (k > 0) row.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
                val g = list.getOrNull(i + k)
                if (g == null) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                } else {
                    // WRAP_CONTENT 而不是 MATCH_PARENT：父行自己是 WRAP_CONTENT，
                    // 子项写 MATCH_PARENT 在某些测量路径下会被算成 0 高。
                    // 卡片内容本来就等高（图标 + 名字 + 一行描述），不需要强行拉齐。
                    row.addView(
                        gameCard(g),
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    )
                }
            }
            body.addView(row, topMargin(dp(8)))
            i += cols
        }
    }

    /** 折叠起来的分类。和 [expanded] 一样只存内存 —— 重启回到全展开的默认态。 */
    private val collapsedCats = HashSet<Games.Cat>()

    private fun toggleCat(cat: Games.Cat) {
        if (!collapsedCats.add(cat)) collapsedCats.remove(cat)
        val y = (body.parent as? ScrollView)?.scrollY ?: 0
        body.removeAllViews()
        renderGames()
        (body.parent as? ScrollView)?.post { (body.parent as? ScrollView)?.scrollTo(0, y) }
    }

    private fun gameCard(g: Games.Info): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Palette.p("#232229"))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            alpha = if (g.ready) 1f else 0.42f
            setOnClickListener {
                if (!g.ready) {
                    toast("${g.name} 还在做")
                    return@setOnClickListener
                }
                // 先记"最近玩过"再进游戏：进了游戏再记的话，
                // 进程被杀就丢了这条，下次回来首页还是旧的
                prefs.touchRecent(g.id)
                g.open?.invoke(this@HomeActivity)
            }
            // 长按出菜单。「置顶」原来是长按直接切，但规则说明也需要一个入口，
            // 两个动作挤在同一个手势上就必须让用户选一次。
            // 菜单只有两项，点两下比"猜长按是干嘛的"清楚。
            setOnLongClickListener {
                if (!g.ready) return@setOnLongClickListener true
                val items = if (Games.rulesOf(g.id).isEmpty()) {
                    arrayOf(if (prefs.isPinned(g.id)) "取消置顶" else "置顶到最前")
                } else {
                    arrayOf(
                        if (prefs.isPinned(g.id)) "取消置顶" else "置顶到最前",
                        "玩法说明"
                    )
                }
                AlertDialog.Builder(this@HomeActivity)
                    .setTitle(g.name)
                    .setItems(items) { _, which ->
                        // 有规则时第 0 项是置顶、第 1 项是说明；没规则时只有置顶
                        if (which == 0) {
                            prefs.togglePin(g.id)
                            toast(
                                if (prefs.isPinned(g.id)) "${g.name} 已置顶"
                                else "${g.name} 已取消置顶"
                            )
                            show(tab)
                        } else {
                            Rules.show(this@HomeActivity, g.id)
                        }
                    }
                    .show()
                true
            }
        }

        // 图标加一块浅色底板。
        //
        // 原来直接把 emoji 裸放在卡片上：⚫ 画在 #232229 的深卡片上，
        // 几乎就是同一个颜色，用户看到的是一块空白（他报的"棋子看不清"就是这个）。
        // 换成把图标放在一枚圆角浅底上，深色 emoji 和浅色 emoji 都立得起来，
        // 而且不管以后换成什么图标都不用再改这里。
        row.addView(TextView(this).apply {
            text = g.emoji
            textSize = 20f
            gravity = Gravity.CENTER
            // 底板不跟主题走，**永远浅**：这一块只是给图标当衬，
            // 浅色模式下跟卡片同为白色、看不出边界也无所谓，
            // 深色模式下它是唯一让 ⚫ 可见的东西，不能变暗。
            setBackgroundColor(0xFFEDEAF4.toInt())
            setPadding(dp(9), dp(7), dp(9), dp(7))
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(12) })

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = g.name
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
        })
        col.addView(TextView(this).apply {
            text = if (g.ready) g.desc else "还在做"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 12f
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (prefs.isPinned(g.id)) {
            row.addView(TextView(this).apply {
                text = "📌"
                textSize = 12f
                setPadding(0, 0, dp(6), 0)
            })
        }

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
                    setTextColor(Palette.p("#6E6C7A"))
                    textSize = 12f
                    setPadding(0, 0, dp(8), 0)
                })
            }
            row.addView(TextView(this).apply {
                text = "›"
                setTextColor(Palette.p("#EDC22E"))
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
            setBackgroundColor(Palette.p("#232229"))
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
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // 单榜游戏把最好成绩放标题右侧；多榜的放各档那一行
        if (g.boards.size == 1) {
            val best = prefs.best(Games.key(g.id, g.boards.first()), g.lowerIsBetter)
            if (best > 0) head.addView(TextView(this).apply {
                text = "最好 " + bestText(best, g.unit)
                setTextColor(Palette.p("#EDC22E"))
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
                setTextColor(Palette.p("#EDC22E"))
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
                    setTextColor(Palette.p("#9A98A6"))
                    textSize = 12f
                    width = dp(52)
                })
            }

            if (list.isEmpty()) {
                row.addView(TextView(this).apply {
                    text = "还没有成绩"
                    setTextColor(Palette.p("#5A5866"))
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
                    setTextColor(Palette.p("#D8D7DE"))
                    textSize = 13f
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                if (list.size > 3) {
                    row.addView(TextView(this).apply {
                        text = "共 ${list.size} 条"
                        setTextColor(Palette.p("#5A5866"))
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
                setTextColor(Palette.p("#5A5866"))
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
        body.addView(sectionTitle("外观"))

        body.addView(toggleRow(
            "深色模式", "关掉换成浅色底", ThemedActivity.isDark(this)
        ) { dark ->
            ThemedActivity.setDark(this, dark)
            // 换主题要整页重建：颜色是建控件时一次性取好的，
            // 不改的话页面里会一半新色一半旧色，比不换更难看。
            recreate()
        }, topMargin(dp(8)))

        body.addView(sectionTitle("玩起来"), topMargin(dp(22)))

        body.addView(toggleRow(
            "震动反馈", "吃分、撞墙时轻震一下",
            prefs.vibrate
        ) { prefs.vibrate = it }, topMargin(dp(8)))

        body.addView(toggleRow(
            "音效", "吃到和结束时发声",
            prefs.sound
        ) { prefs.sound = it }, topMargin(dp(8)))

        body.addView(sectionTitle("首页"), topMargin(dp(22)))
        body.addView(TextView(this).apply {
            text = "长按游戏卡片可以置顶。最近玩过的四个会自动出现在首页最上面。"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            setLineSpacing(dp(3).toFloat(), 1f)
        })

        val clearRecentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Palette.p("#232229"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            setOnClickListener {
                prefs.clearRecent()
                toast("已清空最近常玩")
            }
        }
        clearRecentRow.addView(TextView(this).apply {
            text = "清空最近常玩"
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 15f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(clearRecentRow, topMargin(dp(10)))

        body.addView(sectionTitle("数据"), topMargin(dp(22)))
        body.addView(TextView(this).apply {
            text = "成绩只存在这台手机上，卸载就没了。"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            setPadding(0, 0, 0, dp(8))
        })

        val clearRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Palette.p("#232229"))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            setOnClickListener { confirmClear() }
        }
        clearRow.addView(TextView(this).apply {
            text = "清除所有记录"
            setTextColor(Palette.p("#E57373"))
            textSize = 15f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(clearRow, topMargin(dp(4)))

        body.addView(sectionTitle("关于"), topMargin(dp(22)))
        body.addView(TextView(this).apply {
            text = "小游戏合集 · ${Games.all.size} 个都在一个应用里\n不联网、不收集任何数据，没有广告。"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            setLineSpacing(dp(4).toFloat(), 1f)
        })
    }

    private fun toggleRow(title: String, desc: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Palette.p("#232229"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = title
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 15f
        })
        col.addView(TextView(this).apply {
            text = desc
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // 自绘开关。用 Switch 需要引 Material 之外的主题适配，
        // 这里只有两个状态，画一个够用。
        val sw = TextView(this).apply {
            text = if (initial) "开" else "关"
            setTextColor(if (initial) Palette.p("#16151A") else Palette.p("#9A98A6"))
            textSize = 12f
            gravity = Gravity.CENTER
            setBackgroundColor(
                if (initial) Palette.p("#EDC22E") else Palette.p("#2C2A33")
            )
            setPadding(dp(18), dp(7), dp(18), dp(7))
            isClickable = true
        }
        var state = initial
        sw.setOnClickListener {
            state = !state
            sw.text = if (state) "开" else "关"
            sw.setTextColor(if (state) Palette.p("#16151A") else Palette.p("#9A98A6"))
            sw.setBackgroundColor(
                if (state) Palette.p("#EDC22E") else Palette.p("#2C2A33")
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
        setTextColor(Palette.p("#9A98A6"))
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(8))
    }

    /**
     * 局域网对战入口横幅。
     *
     * 为什么单独做一条而不是复用 [gameCard]：
     * 卡片的信息结构是「图标 / 名字 / 一行描述 / 右侧成绩」，联机入口没有成绩，
     * 硬套会在右边留一块空。而且这条要的是"一眼看见"，配色和高度都得跟普通卡不同。
     */
    private fun lanBanner(): View {
        val g = Games.byId(Games.ID_LAN) ?: return View(this)
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Palette.p("#2A2440"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            setOnClickListener {
                prefs.touchRecent(g.id)
                g.open?.invoke(this@HomeActivity)
            }
            addView(TextView(this@HomeActivity).apply {
                text = g.emoji
                textSize = 22f
            })
            addView(LinearLayout(this@HomeActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
                addView(TextView(this@HomeActivity).apply {
                    text = g.name
                    setTextColor(Palette.p("#F2F1F5"))
                    textSize = 16f
                    typeface = Typeface.DEFAULT_BOLD
                })
                addView(TextView(this@HomeActivity).apply {
                    text = "同一个 Wi-Fi · 两人对战"
                    setTextColor(Palette.p("#9A98A6"))
                    textSize = 12f
                    setPadding(0, dp(2), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@HomeActivity).apply {
                text = "进 ›"
                setTextColor(Palette.p("#EDC22E"))
                textSize = 14f
            })
        }
    }

    private fun sub(t: String): TextView = TextView(this).apply {
        text = t
        setTextColor(Palette.p("#6E6C7A"))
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

    /**
     * 底部导航选中时的背景药丸。
     *
     * 用低透明度强调色而不是实心块：实心黄底上标签得换成深色，
     * 而深色在两种主题下又得再算一遍对比度。低透明度底色不改变文字可读性，
     * 哪种主题下都成立。
     */
    private fun navPill() = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = dp(14).toFloat()
        setColor(if (Palette.dark) 0x22EDC22E else 0x1FA8790A)
    }
}
