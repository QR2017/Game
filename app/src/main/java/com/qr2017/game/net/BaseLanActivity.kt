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
 * 所有「局域网对弈」类游戏共用的界面与流程。
 *
 * ## 为什么要抽这一层
 *
 * 五子棋那一版是 500 行专用代码。接第二个游戏时最省事的做法是复制一份改改，
 * 但那样黑白棋 / 四子棋 / 同化棋就是四份 500 行 —— 改一处（比如连接超时文案）
 * 要改四处，漏一处就出现「三个游戏能连、一个连不上」这种最难查的差异。
 *
 * 抽完之后**每个游戏只剩三件事**：
 * 1. `adapter` —— 规则层适配（落子、判胜、轮到谁）；
 * 2. `createBoardView()` —— 画棋盘的那个 View；
 * 3. `bindBoard()` / `markLast()` —— 点击怎么变成 token、最近一手怎么高亮。
 *
 * 开房、搜索房间、手动输 IP、握手、诊断条、断线弹窗、重开，全在这里。
 *
 * ## 线程
 *
 * 网络回调已经由 [LanHost] / [LanClient] 切到主线程（构造时传的 `post`），
 * 所以本类所有方法都在 UI 线程，直接改 View 是安全的。
 */
abstract class BaseLanActivity : ThemedActivity() {

    private enum class Phase { CHOOSE, HOST_WAIT, JOIN_WAIT, PLAY }

    /** 这个页面玩哪个游戏。子类各给一个实例。 */
    protected abstract val adapter: LanGameAdapter

    /** 标题，比如「五子棋 · 联机」。 */
    protected abstract val title: String

    /** 开房按钮文案。「我执黑」这种细节交给子类说，基类不猜先后手叫什么。 */
    protected open val hostLabel: String get() = "开房间（我先手）"

    /** 创建棋盘 View。**必须已经能画空盘**，绑局面由 [bindBoard] 做。 */
    protected abstract fun createBoardView(): View

    /**
     * 把局面对象交给 View，并接好点击。
     *
     * 子类在这里调 `view.game = adapter.xxx` 和 `view.onTap = { ... submit(token) }`。
     * 点击里**只调 [submit]，不要本地落子** —— 等主机回声，双方局面才不会分叉。
     */
    protected abstract fun bindBoard(view: View)

    /** 高亮最近一手。[token] 是对方或自己刚走的那一步的原文。 */
    protected abstract fun markLast(token: String)

    /** 清掉最近一手的高亮（开新局、退出对局时）。 */
    protected abstract fun clearLast()

    // ---------- 共用状态 ----------

    private val ui = Handler(Looper.getMainLooper())
    private val post: (Runnable) -> Unit = { r -> ui.post(r) }

    private var session: LanSession? = null
    private var discovery: LanDiscovery? = null
    private var phase = Phase.CHOOSE

    /** 我坐哪边：0 先手，1 后手。握手前是 -1。 */
    protected var seat = -1
        private set

    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var panel: LinearLayout
    private lateinit var boardBox: FrameLayout
    private lateinit var board: View
    private lateinit var fx: Fx

    /**
     * 连线诊断条（常驻底部）。
     *
     * 局域网失败时，「没收到连接」「收到但不回握手」「回了但对方没收到」
     * 三种在界面上完全一样。没有这一栏，用户只能报「进不去」，我就只能猜 ——
     * 已经猜错过两次了。
     *
     * 它不进 panel，所以切阶段（`panel.removeAllViews`）不会被清掉。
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
        head.addView(btn("重开") { confirmRestart() })
        root.addView(head)

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(40), dp(24), dp(24))
        }
        root.addView(panel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        board = createBoardView()
        boardBox = FrameLayout(this).apply {
            addView(board)
            visibility = View.GONE
        }
        root.addView(boardBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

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

    // ---------- 各阶段界面 ----------

    private fun showChoose() {
        phase = Phase.CHOOSE
        status.text = title
        boardBox.visibility = View.GONE
        panel.visibility = View.VISIBLE
        panel.removeAllViews()

        panel.addView(TextView(this).apply {
            text = "两台手机连同一个 Wi-Fi，一台开房、一台加入。"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(24))
        })

        panel.addView(bigBtn(hostLabel) { startHost() })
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
        seat = 0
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
            text = "对方在「加入房间」里能看到这个房间，也可以手动输入上面的 IP。"
            setTextColor(Palette.p("#9A98A6"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })
        panel.addView(bigBtn("取消") { leave() })

        adapter.reset()
        session = LanHost(adapter, post, listener).also { it.start() }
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
        discovery = LanDiscovery { room ->
            // 发现回调是 UDP 收包线程发出的，改 View 必须切主线程
            post {
                // 同一台主机一秒广播一次，不筛就是个疯狂增长的列表。
                // 只收同类游戏：别的游戏的房间连上去也只会被 BYE「游戏不一致」。
                if (room.gameId != adapter.gameId) return@post
                if (seen.add(room.address)) {
                    hint.text = "点一个房间加入"
                    listBox.addView(bigBtn("${room.name}  ${room.address}") { join(room.address) })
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

        adapter.reset()
        session = LanClient(ip, adapter, post, listener).also { it.start() }
    }

    private fun showPlay() {
        phase = Phase.PLAY
        panel.visibility = View.GONE
        boardBox.visibility = View.VISIBLE
        bindBoard(board)
        clearLast()
        refreshPlayLabels()
    }

    // ---------- 对局 ----------

    /**
     * 子类的点击回调统一走这里。
     *
     * 三道闸都在 adapter 上问，不在界面里猜：
     * 已经结束 / 不是我走 / 对面还没坐好 —— 任何一种都不该把 token 发出去。
     */
    protected fun submit(token: String) {
        if (phase != Phase.PLAY) return
        if (adapter.isOver()) return
        if (seat < 0) return
        if (!adapter.isMyTurn(seat)) return
        // 本地只发不落 —— 等回声，双方局面永远一致
        session?.sendMove(token)
    }

    private fun refreshPlayLabels() {
        status.text = when {
            adapter.isOver() && adapter.isDraw() -> "和棋"
            adapter.isOver() -> if (adapter.winnerSeat() == seat) "你赢了" else "你输了"
            seat >= 0 && adapter.isMyTurn(seat) -> "轮到你"
            else -> "等对方…"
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
                adapter.reset()
                clearLast()
                host.restart()
                refreshPlayLabels()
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

        override fun onDiag(message: String) {
            if (isFinishing || isDestroyed) return
            diagLines.addLast(message)
            while (diagLines.size > 3) diagLines.removeFirst()
            diag.text = diagLines.joinToString("\n")
            diag.visibility = View.VISIBLE
        }

        override fun onReady(seat: Int) {
            this@BaseLanActivity.seat = seat
            showPlay()
        }

        override fun onMove(token: String, seat: Int) {
            // adapter 已经应用过了，这里只管画面
            markLast(token)
            // 自己刚下的那手震得重一点，对方下的轻一点
            val mine = seat == this@BaseLanActivity.seat
            fx.buzz(if (mine) 8L else 4L)
            board.invalidate()
            refreshPlayLabels()
            checkOver()
        }

        override fun onSync(tokens: List<String>) {
            board.invalidate()
            // 新一局的同步必须清掉上一局的结束标记，
            // 否则「再来」之后赢了也不弹结果
            overShown = false
            if (phase == Phase.PLAY) {
                clearLast()
                refreshPlayLabels()
            }
        }

        override fun onPeerLeft(reason: String) {
            if (isFinishing || isDestroyed) return
            AlertDialog.Builder(this@BaseLanActivity)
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
                AlertDialog.Builder(this@BaseLanActivity)
                    .setTitle("没连上")
                    .setMessage(message)
                    .setPositiveButton("重来") { _, _ -> backToChoose() }
                    .show()
            }
        }
    }

    private fun checkOver() {
        if (overShown || !adapter.isOver()) return
        overShown = true
        val win = adapter.winnerSeat()
        fx.beep(if (win == seat) Fx.Kind.SCORE else Fx.Kind.OVER)
        AlertDialog.Builder(this)
            .setTitle(
                when {
                    adapter.isDraw() -> "和棋"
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
                    adapter.reset()
                    clearLast()
                    host.restart()
                    refreshPlayLabels()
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
        adapter.reset()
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
