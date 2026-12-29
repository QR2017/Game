package com.qr2017.game.army

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.qr2017.game.core.Palette
import com.qr2017.game.core.WrapRow
import com.qr2017.game.net.LanExtras

/**
 * 联机陆战棋的**布阵操作条**：一排兵种标签 + 一个「提交布阵」按钮。
 *
 * ## 为什么单独成类
 *
 * 单人档的布阵条画在 `ArmyActivity` 里，用 `WrapRow` 铺 12 个兵种 + `actionBtn` 提交。
 * 联机档的宿主是 [com.qr2017.game.net.LanRoomActivity] —— 它不认识军棋，
 * 也不该认识（房间页要同时伺候 22 个游戏）。所以这里把「布阵需要哪些控件、
 * 点下去做什么」整个封装起来，房间页只管把 View 放进布局、以及在局面变化时
 * 让它刷新一次。
 *
 * ## 状态从哪来
 *
 * 一切以 `adapter.game` 为准：还剩哪些兵种、本方是否已经提交，全都问规则层。
 * 这里不另存一份「已摆列表」—— 两份状态一旦不同步，就会出现
 * 「界面上还剩 3 颗，但规则层说你摆不满」这种自相矛盾的提示。
 */
class ArmySetupBar(context: Context) : LinearLayout(context), LanExtras {

    override val view: View get() = this

    private lateinit var adapter: ArmyLanAdapter
    private var mySide = Army.RED
    private var submit: ((String) -> Unit)? = null

    /**
     * 已经点过「提交」，但还没等到主机回声。
     *
     * 没有这个标志的话，回声回来之前连点两下就会发两条布阵 token；
     * 主机那边第二条会被 [ArmyLanAdapter.canPlay] 拒掉，客户端收到 ERR + 一条
     * 全量 SYNC，看起来像「我摆好的阵被清了」。等回声期间直接锁住最省事。
     */
    private var sent = false

    private val row = WrapRow(context)
    private val action = TextView(context)

    init {
        orientation = VERTICAL
        setPadding(dp(8), dp(4), dp(8), dp(2))

        row.gapX = dp(6)
        row.gapY = dp(6)
        addView(
            row,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        action.apply {
            gravity = Gravity.CENTER
            textSize = 14f
            setPadding(0, dp(8), 0, dp(10))
            isClickable = true
            setOnClickListener { onSubmit() }
        }
        addView(
            action,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }

    fun bind(a: ArmyLanAdapter, side: Int, onSubmit: ((String) -> Unit)?) {
        adapter = a
        mySide = side
        submit = onSubmit
        sent = false
        refresh()
    }

    /** 局面变了（摆了一颗、撤了一颗、对面也摆完了）之后由宿主调用。 */
    override fun refresh() {
        if (!this::adapter.isInitialized) return
        val g = adapter.game
        // 已经开战 / 已经提交过：整条收起，把屏幕还给棋盘
        if (!g.inSetup || sent || adapter.hasSetup(mySide)) {
            row.removeAllViews()
            row.visibility = GONE
            // 开战之后这条栏没有任何用处，连「已提交」提示也不必留着 ——
            // 棋盘本身就占满高度，多一条空栏只是白占地方
            if (!g.inSetup) {
                visibility = GONE
                return
            }
            visibility = VISIBLE
            action.visibility = VISIBLE
            action.text = "已提交，等对方摆好…"
            action.setTextColor(Palette.p("#9A98A6"))
            action.isClickable = false
            return
        }

        visibility = VISIBLE
        row.visibility = VISIBLE
        action.visibility = VISIBLE
        action.isClickable = true

        val pending = g.pendingFor(mySide)
        val grouped = pending.groupingBy { it }.eachCount()

        row.removeAllViews()
        for (t in Army.COUNTS.keys.sorted()) {
            val n = grouped[t] ?: 0
            val on = adapter.pickedType == t
            val tv = TextView(context).apply {
                text = "${Army.shortNameOf(t)} $n"
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setTextColor(Palette.p(if (on) "#16151A" else if (n == 0) "#4A4856" else "#EDC22E"))
                setBackgroundColor(Palette.p(if (on) "#EDC22E" else "#22FFFFFF"))
                isClickable = n > 0
                setOnClickListener {
                    if (n == 0) return@setOnClickListener
                    adapter.pickedType = if (adapter.pickedType == t) 0 else t
                    refresh()
                }
            }
            row.addView(
                tv,
                LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }

        if (pending.isEmpty()) {
            action.text = "提交布阵 ›"
            action.setTextColor(Palette.p("#EDC22E"))
        } else {
            action.text = "还差 ${pending.size} 颗没摆"
            action.setTextColor(Palette.p("#6E6C7A"))
        }
    }

    private fun onSubmit() {
        if (sent) return
        val g = adapter.game
        if (!g.inSetup) return
        if (!g.setupComplete(mySide)) {
            action.text = "还没摆满 25 颗"
            action.setTextColor(Palette.p("#AE2118"))
            return
        }
        val token = adapter.setupToken(mySide)
        sent = true
        refresh()
        submit?.invoke(token)
    }

    /**
     * 顶栏文案。
     *
     * 布阵阶段没有「轮到谁」—— 两边同时在摆，用「轮到你」会让人以为要轮流。
     * 所以这里明确给出「布阵中」和「等对方摆好」，房间页拿到非 null 就照用。
     */
    override fun status(): String? {
        if (!this::adapter.isInitialized) return null
        val g = adapter.game
        if (!g.inSetup) return null
        if (sent || adapter.hasSetup(mySide)) return "已提交，等对方摆好…"
        return "布阵中（${g.pendingFor(mySide).size} 颗没摆）"
    }

    /**
     * 全量同步到了 —— 以主机下发的局面为准，本地那点一次性标志全部作废。
     *
     * 典型场景是「重开」：主机的 `restart()` 会把 tokens 清空并重发 SYNC，
     * 本地 adapter 随之回到全新局面（`setupDone` 空）。如果这条栏还留着
     * `sent = true`，新一局的第一颗子就摆不进抽屉 —— 按钮永远显示「已提交」。
     */
    override fun onSynced(tokens: List<String>) {
        sent = false
        refresh()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
