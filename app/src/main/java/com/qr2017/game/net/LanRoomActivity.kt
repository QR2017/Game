package com.qr2017.game.net

import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

/**
 * 局域网对弈的**唯一房间页**。
 *
 * ## 0.2.18 的架构变化：从「一个游戏一个 Activity」改成「一个房间 + 可换棋盘」
 *
 * 0.2.17 是 `GomokuLanActivity` / `OthelloLanActivity` / … 各一个，
 * 于是「开房时必须先选好棋类」是必然的：棋类写死在 Activity 里，房间就是棋类。
 *
 * 但那样有两个硬伤：
 * 1. 想换棋类只能退出重进 —— 退出就断线，对手掉线；
 * 2. 每接一个游戏就多一个 Activity，二十个游戏就有二十个几乎一样的文件。
 *
 * 现在只有这一个页面，房间里的棋盘是一个可替换的 [LanBoard]。
 * 开房之后、走第一步之前，谁都（其实只有房主）能把棋类换掉，
 * 换完两边同步切过去。
 *
 * ## 为什么换类只允许「一步未走」
 *
 * 局面是按某一套规则累积出来的。走了 N 手之后换成另一套规则，
 * 「这些着法在跳棋规则下是什么意思」根本无从解释，两边必然分叉。
 * 所以主机端直接拒绝，而不是默默清盘 —— 默默清盘等于把对方刚下的一步吃掉。
 *
 * ## 线程
 *
 * 网络回调已由 [LanHost] / [LanClient] 切到主线程，本类所有方法都在 UI 线程。
 */
class LanRoomActivity : ThemedActivity() {

    /** 首页是导航、联机页是房间，都不是"一局游戏"，不挂开始闸门。 */
    protected override val wantsStartGate: Boolean get() = false

    private enum class Phase { CHOOSE, HOST_WAIT, JOIN_WAIT, PLAY }

    // ---------- 共用状态 ----------

    private val ui = Handler(Looper.getMainLooper())
    private val post: (Runnable) -> Unit = { r -> ui.post(r) }

    private var session: LanSession? = null
    private var discovery: LanDiscovery? = null
    private var phase = Phase.CHOOSE

    /** 当前棋类。开房 / 加入之前就选好了，进房间后还能换。 */
    private var board: LanBoard = LanBoards.all.first()

    /** 我的座位：0 先手，1 后手。握手前是 -1。 */
    private var seat = -1

    /** 开房时选的先后手（房主自己坐哪边）。开局前可换。 */
    private var hostSeat = 0

    /** 房间里实际在玩的棋类（以主机为准）。可能与我进房时选的不同。 */
    private var activeBoard: LanBoard = board

    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var gameBtn: TextView
    private lateinit var seatBtn: TextView
    private lateinit var passBtn: TextView
    private lateinit var panel: LinearLayout
    private lateinit var boardBox: FrameLayout
    private lateinit var boardView: View
    private lateinit var fx: Fx

    private lateinit var extrasBox: LinearLayout

    /**
     * 棋盘的额外操作栏（目前只有陆战棋的布阵条有）。
     *
     * 房间页不认识任何具体棋类，所以它只持有一个 [LanExtras]：
     * 谁需要谁自己建，房间页负责放进布局、以及在局面变化时喊一声 [LanExtras.refresh]。
     */
    private var extras: LanExtras? = null

    /**
     * 连线诊断条（常驻底部，只留最近 3 条）。
     *
     * 局域网失败时，「没收到连接」「收到但不回握手」「回了但对方没收到」
     * 三种在界面上完全一样。没有这一栏，用户只能报「进不去」，我就只能猜 ——
     * 已经猜错过两次了。它不在 panel 里，切阶段时不会被清掉。
     */
    private lateinit var diag: TextView
    private val diagLines = ArrayDeque<String>()

    private var overShown = false

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        fx = Fx(this)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.p("#16151A"))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(6))
        }
        head.addView(btn("‹ 返回") { leave() })
        status = TextView(this).apply {
            setTextColor(Palette.p("#F2F1F5"))
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        head.addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // 换棋类：只有房主能看到，而且只有一步未走时能用。
        // 对局中换会把已走的着法套到另一套规则上，两边必然分叉。
        gameBtn = btn("换棋类") { askChangeGame() }.apply { visibility = View.GONE }
        head.addView(gameBtn)
        // 换先后手：房主开局前能让出去。座位决定整盘要不要转 180°，
        // 所以换完必须重绑棋盘，不能只改个变量。
        seatBtn = btn("换先后") { toggleSeat() }.apply { visibility = View.GONE }
        head.addView(seatBtn)
        // 虚手：只有围棋有。没有这个按钮的话，两边都无处可下时就是死局。
        passBtn = btn("虚手") { submit(activeBoard.passToken() ?: return@btn) }
            .apply { visibility = View.GONE }
        head.addView(passBtn)
        head.addView(btn("重开") { confirmRestart() })
        root.addView(head)

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(40), dp(24), dp(24))
        }
        root.addView(panel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        boardBox = FrameLayout(this)
        boardBox.visibility = View.GONE
        root.addView(boardBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        extrasBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(
            extrasBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        diag = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            setPadding(dp(14), dp(6), dp(14), dp(8))
            visibility = View.GONE
        }
        root.addView(diag, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, b.top, 0, b.bottom)
            insets
        }
        setContentView(root)

        showChoose()
    }

    // ---------- 选棋类 + 开房 ----------

    private fun showChoose() {
        phase = Phase.CHOOSE
        status.text = "局域网对战"
        boardBox.visibility = View.GONE
        panel.visibility = View.VISIBLE
        panel.removeAllViews()

        panel.addView(TextView(this).apply {
            text = "两台手机连同一个 Wi-Fi，一台开房、一台加入。"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14))
        })

        // 棋类选择：一排横向滚动的短标签。**不是必须选**，默认就是第一个，
        // 开房之后还能换 —— 所以这里标「先随便挑一个，进房间还能换」。
        panel.addView(TextView(this).apply {
            text = "选个棋类（进房间还能换）"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(8))
        })
        // 外层必须是**竖向**：里面每一行已经是横向的了。
        // 原来这里写的是 HORIZONTAL，结果四行被并排挤成一条，每列被压到看不清。
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        // 也不需要 ScrollView：每行 4 个（17 个游戏折成 5 行）本身就不高，
        // 套一层 ScrollView 反而会因为不给高度而量出 0。
        // 一行放不下十几个（横向滚动太费劲）→ 每行 4 个，折成几行
        LanBoards.all.chunked(4).forEach { row ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { b ->
                line.addView(chip(b.displayName, board.gameId == b.gameId) {
                    board = b
                    showChoose()
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(6) })
            }
            // 补满这一行，免得最后一行的按钮被拉得很宽
            repeat(4 - row.size) {
                line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            }
            chips.addView(line, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        panel.addView(chips, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        // 先后手由房主自己定。默认先手（和以前一样），但可以让出去 ——
        // 有的棋先手明显吃亏，强制主机先手等于强制开房的人吃亏。
        panel.addView(TextView(this).apply {
            text = "我坐哪边"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.START
            setPadding(0, dp(14), 0, dp(6))
        })
        val seatRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        seatRow.addView(chip("我先手", hostSeat == 0) { hostSeat = 0; showChoose() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = dp(6) })
        seatRow.addView(chip("我后手", hostSeat == 1) { hostSeat = 1; showChoose() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(seatRow)

        panel.addView(bigBtn("开房间（我${if (hostSeat == 0) "先手" else "后手"}）") {
            startHost()
        })
        panel.addView(bigBtn("加入房间") { showJoin() })

        val ips = LanDiscovery.localAddresses()
        panel.addView(TextView(this).apply {
            text = if (ips.isEmpty()) "本机 IP 读取失败，请到系统设置里查看"
            else "本机 IP：${ips.joinToString(" / ")}"
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        })
    }

    private fun startHost() {
        phase = Phase.HOST_WAIT
        seat = hostSeat
        activeBoard = board
        status.text = "等待对手…"
        panel.removeAllViews()

        val ip = LanDiscovery.bestLocalAddress() ?: "（看系统设置）"
        panel.addView(TextView(this).apply {
            text = "房间已开\n让对手连：$ip"
            setTextColor(Palette.p("#EDC22E"))
            textSize = 16f
            gravity = Gravity.CENTER
            setLineSpacing(dp(6).toFloat(), 1f)
        })
        panel.addView(TextView(this).apply {
            text = "现在选的是「${board.displayName}」。对手进来后、走第一步之前，" +
                "点上面「换棋类」还能改。"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })
        panel.addView(bigBtn("取消") { leave() })

        val a = board.newAdapter()
        a.reset()
        currentAdapter = a
        session = LanHost(a, post, listener, hostSeat).also { it.start() }
    }

    private fun showJoin() {
        phase = Phase.JOIN_WAIT
        status.text = "加入房间"
        panel.removeAllViews()

        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val hint = TextView(this).apply {
            text = "正在搜索附近的房间…"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        }
        panel.addView(hint)
        panel.addView(ScrollView(this).apply {
            addView(listBox)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(160)
            )
        })

        val seen = HashSet<String>()
        // **不再按 gameId 过滤。**
        //
        // 0.2.17 及以前只显示同类游戏的房间，因为那时握手里要校验游戏一致。
        // 现在房间内可换棋类，游戏以主机为准，所以只要是「局域网房间」都该列出来；
        // 连上去之后会自动切到主机选的那个棋类。
        discovery = LanDiscovery { room ->
            // 发现回调是 UDP 收包线程发出的，改 View 必须切主线程
            post {
                // 同一台主机一秒广播一次，不筛就是个疯狂增长的列表
                if (seen.add(room.address)) {
                    hint.text = "点一个房间加入"
                    val name = LanDiscovery.gameName(room.gameId)
                    listBox.addView(bigBtn("$name  ${room.address}") { join(room.address) })
                }
            }
        }.also { it.start() }

        panel.addView(bigBtn("手动输入 IP") { askIp() })
        panel.addView(bigBtn("取消") { leave() })
    }

    private fun askIp() {
        val input = EditText(this).apply {
            hint = "192.168.1.100"
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(Palette.p("#F2F1F5"))
            setHintTextColor(Palette.p("#6E6C7A"))
        }
        AlertDialog.Builder(this)
            .setTitle("对方手机上的 IP")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("连接") { _, _ ->
                val ip = input.text.toString().trim()
                if (ip.isNotEmpty()) join(ip)
            }
            .show()
    }

    private fun join(ip: String) {
        discovery?.stop()
        discovery = null
        phase = Phase.JOIN_WAIT
        status.text = "连接 $ip …"
        panel.removeAllViews()
        panel.addView(TextView(this).apply {
            text = "正在连接…"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 14f
            gravity = Gravity.CENTER
        })
        panel.addView(bigBtn("取消") { leave() })

        // 客户端先用本地选的棋类发握手，主机收到后会回 GAME 纠正成房间的真实棋类
        val a = board.newAdapter()
        a.reset()
        currentAdapter = a
        session = LanClient(ip, a, post, listener).also { it.start() }
    }

    // ---------- 对局 ----------

    private fun showPlay() {
        phase = Phase.PLAY
        panel.visibility = View.GONE
        boardBox.visibility = View.VISIBLE
        mountBoard(activeBoard, keepOverlay = false)
        refreshPlayLabels()
        refreshGameButton()
    }

    /**
     * 「换棋类」按钮的可见与可用。
     *
     * 客机永远不可用 —— 房间棋类以主机为准，否则两边各持一套永远对不上。
     */
    /**
     * 往诊断条推一条。
     *
     * 原来是内联在 [LanSession.Listener.onDiag] 里的，界面自己想记一条
     * （比如"你改为先手"）就没法调 —— 那是接口回调，不是本类的方法。
     * 抽出来两边共用，逻辑只留一份。
     */
    private fun diag(message: String) {
        if (isFinishing || isDestroyed) return
        diagLines.addLast(message)
        while (diagLines.size > 3) diagLines.removeFirst()
        diag.text = diagLines.joinToString("\n")
        diag.visibility = View.VISIBLE
    }

    private fun refreshGameButton() {
        val host = session as? LanHost
        gameBtn.visibility = if (host != null) View.VISIBLE else View.GONE
        gameBtn.alpha = if (host != null && host.playedMoves() == 0) 1f else 0.4f
        // 虚手只在有 passToken 的游戏里出现，否则按钮点下去什么也不会发生
        passBtn.visibility = if (activeBoard.passToken() != null) View.VISIBLE else View.GONE
        // 换先后同样只有房主能点，且必须一步未走
        seatBtn.visibility = if (host != null) View.VISIBLE else View.GONE
        seatBtn.alpha = if (host != null && host.playedMoves() == 0) 1f else 0.4f
    }

    /**
     * 换先后手（房主用）。
     *
     * 只在开局前允许：走了子再换，等于把「已经下了三步的局面」塞给对面那一边，
     * 双方对这个局面的"谁该走"会立刻不一致。
     */
    private fun toggleSeat() {
        val host = session as? LanHost ?: return
        if (host.playedMoves() > 0) {
            AlertDialog.Builder(this)
                .setTitle("已经走子了")
                .setMessage("对局中不能换先后手。先点「重开」清掉局面，再换。")
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        val next = 1 - host.mySeatNow()
        host.setSeat(next)
        // 自己这边的座位马上跟着变，不必等回调
        seat = next
        activeBoard.clearLast(boardView)
        mountBoard(activeBoard, keepOverlay = true)
        refreshPlayLabels()
        refreshGameButton()
        diag("你改为${if (next == 0) "先手" else "后手"}")
    }

    private fun askChangeGame() {
        val host = session as? LanHost ?: return
        if (host.playedMoves() > 0) {
            AlertDialog.Builder(this)
                .setTitle("已经走子了")
                .setMessage("对局中不能换棋类。先点「重开」清掉局面，再换。")
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        val names = LanBoards.all.map { it.displayName }.toTypedArray()
        val idx = LanBoards.all.indexOfFirst { it.gameId == activeBoard.gameId }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("换哪个棋类")
            .setSingleChoiceItems(names, idx) { d, which ->
                d.dismiss()
                changeGameByHost(LanBoards.all[which])
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 换棋盘。**这是房间内换棋类的关键动作。**
     *
     * 三步不能少：建新 View → 绑新局面 → 把新 adapter 塞回会话。
     * 只换 View 不换会话的话，画面是象棋、校验还是刚才那个游戏，第一步就被拒。
     */
    private fun mountBoard(next: LanBoard, keepOverlay: Boolean) {
        activeBoard = next
        val adapter = adapterOf() ?: return
        boardView = next.createView(this)
        boardBox.removeAllViews()
        boardBox.addView(boardView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        next.bind(boardView, adapter, seat) { token -> submit(token) }

        // 重建额外操作栏。**必须先清掉旧的**：换棋类时上一块棋盘的布阵条
        // 会连着老 adapter 一起留在屏幕上，点下去改的是已经作废的那个局面。
        extrasBox.removeAllViews()
        extras = if (seat >= 0) next.extraBar(this, boardView, adapter, seat) { t -> submit(t) } else null
        extras?.let {
            extrasBox.addView(
                it.view,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            extrasBox.visibility = View.VISIBLE
            it.refresh()
        } ?: run { extrasBox.visibility = View.GONE }

        if (!keepOverlay) next.clearLast(boardView)
        if (keepOverlay) boardBox.visibility = View.VISIBLE
    }

    /** 会话手里那个规则层实例（界面和网络必须共用同一个）。 */
    private fun adapterOf(): LanGameAdapter? = currentAdapter

    /**
     * 当前规则层的引用。
     *
     * 主机和客机都通过 [LanSession.setAdapter] 收下同一个实例 ——
     * 界面 `bind` 用得是它，网络校验也用得是它。**必须是同一个对象**，
     * 否则画面走了一步而规则层不知道。
     */
    private var currentAdapter: LanGameAdapter? = null

    /** 子类点击回调统一走这里。三道闸都在 adapter 上问，不在界面里猜。 */
    private fun submit(token: String) {
        if (phase != Phase.PLAY) return
        val a = currentAdapter ?: return
        if (a.isOver()) return
        if (seat < 0) return
        // canPlay 而不是 isMyTurn：军棋布阵阶段两边同时能动手，
        // 「轮到谁」回答不了「这一条能不能发」。
        if (!a.canPlay(seat, token)) return
        // 本地只发不落 —— 等回声，双方局面永远一致
        session?.sendMove(token)
    }

    private fun refreshPlayLabels() {
        val a = currentAdapter ?: return
        // 有额外操作栏的游戏（陆战棋布阵）能给出更准确的顶栏文案，
        // 比如「布阵中（12 颗没摆）」——「轮到你」在布阵阶段是误导。
        status.text = extras?.status() ?: when {
            a.isOver() && a.isDraw() -> "和棋"
            a.isOver() -> if (a.winnerSeat() == seat) "你赢了" else "你输了"
            seat >= 0 && a.isMyTurn(seat) -> "轮到你"
            else -> "等对方…"
        }
        extras?.refresh()
    }

    private fun updateGameChip() {
        // 已由 refreshGameButton 接管
    }
    /** 房主在开局前换棋类。已走步则拒绝。 */
    private fun changeGameByHost(next: LanBoard) {
        val host = session as? LanHost ?: return
        // 只负责换。**换完的重建交给 onGameChanged** ——
        // changeGame() 里会同步回调它，再在这里挂一次就是挂两遍，
        // 白白多建一个 View，而且会把玩家刚点的选中状态抹掉。
        if (!host.changeGame(next.newAdapter())) {
            AlertDialog.Builder(this)
                .setTitle("已经走子了")
                .setMessage("对局中不能换棋类，先点「重开」再换。")
                .setPositiveButton("知道了", null)
                .show()
        }
    }

    private fun confirmRestart() {
        if (phase != Phase.PLAY) return
        val host = session as? LanHost
        if (host == null) {
            AlertDialog.Builder(this)
                .setTitle("重开需要房主操作")
                .setMessage("让开房间的那一方点「重开」。")
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("重新开局？")
            .setNegativeButton("再想想", null)
            .setPositiveButton("重开") { _, _ ->
                currentAdapter?.reset()
                activeBoard.clearLast(boardView)
                host.restart()
                refreshPlayLabels()
                refreshGameButton()
            }
            .show()
    }

    // ---------- 网络回调（都在主线程） ----------

    private val listener = object : LanSession.Listener {
        override fun onWaiting() {
            // 端口已开，界面在 startHost 里已经画好了
        }

        override fun onPeerTrying() {
            if (phase == Phase.HOST_WAIT) status.text = "对手正在连接…"
        }

        override fun onDiag(message: String) = diag(message)

        override fun onReady(seat: Int) {
            this@LanRoomActivity.seat = seat
            // 会话手里的 adapter 才是权威实例
            currentAdapter = when (val s = session) {
                is LanHost -> s.lastAdapter()
                is LanClient -> s.lastAdapter()
                else -> currentAdapter
            }
            showPlay()
        }

        override fun onMove(token: String, seat: Int) {
            // adapter 已经应用过了，这里只管画面
            activeBoard.markLast(boardView, currentAdapter ?: return, token)
            // 自己刚下的那手震得重一点，对方下的轻一点
            val mine = seat == this@LanRoomActivity.seat
            fx.buzz(if (mine) 8L else 4L)
            boardView.invalidate()
            refreshPlayLabels()
            checkOver()
        }

        override fun onSync(tokens: List<String>) {
            boardView.invalidate()
            // 新一局的同步必须清掉上一局的结束标记，
            // 否则「再来」之后赢了也不弹结果
            overShown = false
            // 以主机下发的局面为准：额外操作栏里那些「一次性标志」（比如军棋
            // 布阵条的「已提交」）必须跟着作废，否则重开之后新一局摆不了子
            extras?.onSynced(tokens)
            if (phase == Phase.PLAY) {
                activeBoard.clearLast(boardView)
                refreshPlayLabels()
            }
        }

        /**
         * 主机换了棋类（客机这边收到）或房主自己换了。
         *
         * **必须整块重建棋盘**，不能只换个 title —— View 的类型都不一样。
         */
        override fun onGameChanged(gameId: String) {
            val next = LanBoards.byId(gameId) ?: return
            // 两边都直接取会话里那个实例。
            //
            // 曾经在这里给客机另建一个 adapter 再 setAdapter —— 两次建实例，
            // 虽然结果碰巧一样，但「界面持一份、网络持一份」就是状态下叉的温床。
            // 会话已经是新规则层，取它就行。
            currentAdapter = session?.lastAdapter() ?: return
            if (phase == Phase.PLAY) mountBoard(next, keepOverlay = true)
            else activeBoard = next
            refreshPlayLabels()
            refreshGameButton()
            onDiag("棋类已切换为${next.displayName}")
        }

        /**
         * 房主换了先后手（客机这边收到新的 WELCOME）。
         *
         * **必须重绑棋盘**：座位决定整盘要不要转 180°，也决定"轮到你"怎么算。
         * 只改变量不重绑的话，后手那方会看到棋盘是正的、而且一直显示"等对方"。
         */
        override fun onSeatChanged(seat: Int) {
            this@LanRoomActivity.seat = seat
            if (phase == Phase.PLAY) {
                mountBoard(activeBoard, keepOverlay = true)
                refreshPlayLabels()
                refreshGameButton()
            }
            diag("房主换了先后手，你现在是${if (seat == 0) "先手" else "后手"}")
        }

        override fun onPeerLeft(reason: String) {
            if (isFinishing || isDestroyed) return
            AlertDialog.Builder(this@LanRoomActivity)
                .setTitle("对手离开了")
                .setMessage(reason)
                .setCancelable(false)
                .setNegativeButton("退出") { _, _ -> finish() }
                .setPositiveButton("重新开始") { _, _ -> backToChoose() }
                .show()
        }

        override fun onError(message: String) {
            if (isFinishing || isDestroyed) return
            status.text = message
            // 还没进对局就失败了 → 回到选模式，别让人卡在"连接中"
            if (phase != Phase.PLAY) {
                AlertDialog.Builder(this@LanRoomActivity)
                    .setTitle("没连上")
                    .setMessage(message)
                    .setPositiveButton("重来") { _, _ -> backToChoose() }
                    .show()
            }
        }
    }

    private fun checkOver() {
        val a = currentAdapter ?: return
        if (overShown || !a.isOver()) return
        overShown = true
        val win = a.winnerSeat()
        fx.beep(if (win == seat) Fx.Kind.SCORE else Fx.Kind.OVER)
        AlertDialog.Builder(this)
            .setTitle(
                when {
                    a.isDraw() -> "和棋"
                    win == seat -> "你赢了"
                    else -> "你输了"
                }
            )
            .setMessage("联机局不记成绩。")
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来") { _, _ ->
                // 只有房主能重开，客机这边等对方发 SYNC
                overShown = false
                val host = session as? LanHost
                if (host != null) {
                    a.reset()
                    activeBoard.clearLast(boardView)
                    host.restart()
                    refreshPlayLabels()
                    refreshGameButton()
                } else {
                    status.text = "等房主重开…"
                }
            }
            .show()
    }

    private fun backToChoose() {
        teardown()
        overShown = false
        seat = -1
        currentAdapter = null
        boardBox.removeAllViews()
        showChoose()
    }

    private fun teardown() {
        discovery?.stop()
        discovery = null
        session?.close()
        session = null
    }

    private fun leave() {
        teardown()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        teardown()
        ui.removeCallbacksAndMessages(null)
        if (::fx.isInitialized) fx.release()
    }

    // ---------- 小工具 ----------

    private fun bigBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#EDC22E"))
        textSize = 16f
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(14), dp(18), dp(14))
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    }

    private fun chip(label: String, on: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p(if (on) "#16151A" else "#C9C7D4"))
        setBackgroundColor(Palette.p(if (on) "#EDC22E" else "#242230"))
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(10), dp(6), dp(10))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun btn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Palette.p("#9A98A6"))
        textSize = 14f
        setPadding(dp(8), dp(6), dp(8), dp(6))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
