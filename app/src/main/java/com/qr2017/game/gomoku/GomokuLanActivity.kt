package com.qr2017.game.gomoku

import com.qr2017.game.core.Fx
import com.qr2017.game.core.Palette
import com.qr2017.game.core.ThemedActivity

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.qr2017.game.net.LanClient
import com.qr2017.game.net.LanDiscovery
import com.qr2017.game.net.LanHost
import com.qr2017.game.net.LanSession

/**
 * 五子棋 · 局域网联机。
 *
 * 一屏四态：选模式（开房 / 加入）→ 等待（显示本机 IP）→ 对局 → 结束。
 * 状态切换全靠 [LanSession.Listener] 的回调驱动，界面自己不判断"连上没"。
 *
 * ## 为什么单独做一个 Activity 而不是给 [GomokuActivity] 加一个档位
 *
 * 单机那边有存档、排行榜、AI 线程、先手切换，全是"一个人玩"的假设。
 * 联机局不计成绩（跟双人同屏同理），也没有存档的意义（对方不在了续不了）。
 * 塞进同一个 Activity 会到处写 `if (lan)`，正是那种越改越不敢改的代码。
 * 规则层 [Gomoku] 共用，界面各写一份 —— 反正棋子渲染只有 [GomokuView]。
 *
 * ## 主线程约束
 *
 * 网络回调统一 `post` 到主线程再来这里，所以下面所有方法都在 UI 线程，
 * 直接改 View 是安全的。别在这里开线程做 socket —— 那会 GC 掉一半的 bug。
 */
class GomokuLanActivity : ThemedActivity() {

    private enum class Phase { CHOOSE, HOST_WAIT, JOIN_WAIT, PLAY }

    private val adapter = GomokuLanAdapter()
    private val ui = Handler(Looper.getMainLooper())
    private val post: (Runnable) -> Unit = { r -> ui.post(r) }

    private var session: LanSession? = null
    private var discovery: LanDiscovery? = null
    private var phase = Phase.CHOOSE

    /** 我坐哪边：0 先手（黑），1 后手（白）。 */
    private var seat = -1

    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    /**
     * 连线诊断条（常驻底部）。
     *
     * 为什么要有它：局域网失败时，"没收到连接"、"收到但不回握手"、
     * "回了但对方没收到" 三种在界面上完全一样。没有这一栏，
     * 用户只能报「进不去」，我就只能猜 —— 而猜错过两次了。
     *
     * 它不进 panel，所以切阶段（panel.removeAllViews）不会被清掉。
     */
    private lateinit var diag: TextView
    /** 只保留最近几条，避免越滚越长把界面顶掉。 */
    private val diagLines = ArrayDeque<String>()
    private lateinit var boardBox: FrameLayout
    private lateinit var view: GomokuView
    private lateinit var panel: LinearLayout
    private lateinit var fx: Fx

    override fun onCreate(savedInstanceState: Bundle?) {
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
            typeface = Typeface.DEFAULT_BOLD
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

        view = GomokuView(this)
        view.onTap = { r, c -> onTap(r, c) }
        boardBox = FrameLayout(this).apply {
            addView(view)
            visibility = View.GONE
        }
        root.addView(boardBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // 诊断条放在最底下，不进 panel —— 切阶段时 panel 会清空，它要一直在
        diag = TextView(this).apply {
            setTextColor(Palette.p("#6E6C7A"))
            textSize = 11f
            setPadding(dp(14), dp(6), dp(14), dp(8))
            visibility = View.GONE
        }
        root.addView(diag, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, b.top, 0, b.bottom)
            insets
        }
        setContentView(root)

        showChoose()
    }

    // ---------- 各阶段界面 ----------

    private fun showChoose() {
        phase = Phase.CHOOSE
        status.text = "局域网联机"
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

        panel.addView(bigBtn("开房间（我执黑）") { startHost() })
        panel.addView(bigBtn("加入房间") { showJoin() })

        // 本机 IP 直接摆出来：路由器开了 AP 隔离时广播发现会失败，
        // 这时唯一的路是让对方手输这个地址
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

        adapter.game.reset()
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
            // 发现回调是**读线程**发出的（UDP 收包线程），
            // 这里要改 View，必须先切回主线程
            post {
                // 同一台主机一秒广播一次，不筛就是个疯狂增长的列表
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

        adapter.game.reset()
        session = LanClient(ip, adapter, post, listener).also { it.start() }
    }

    private fun showPlay() {
        phase = Phase.PLAY
        panel.visibility = View.GONE
        boardBox.visibility = View.VISIBLE
        view.game = adapter.game
        view.interactive = true
        view.clearLast()
        refreshPlayLabels()
    }

    // ---------- 对局 ----------

    private fun onTap(r: Int, c: Int) {
        if (phase != Phase.PLAY) return
        if (adapter.isOver()) return
        val myTurn = adapter.game.turn == (if (seat == 0) Gomoku.BLACK else Gomoku.WHITE)
        if (!myTurn) return
        if (!adapter.game.isEmpty(r, c)) return
        // 本地只发不落 —— 等回声。这样双方看到的局面永远一致
        session?.sendMove("$r,$c")
    }

    private fun refreshPlayLabels() {
        val g = adapter.game
        status.text = when {
            g.winner != 0 -> if (winnerSeat() == seat) "你赢了" else "你输了"
            g.draw -> "和棋"
            g.turn == (if (seat == 0) Gomoku.BLACK else Gomoku.WHITE) -> "轮到你"
            else -> "等对方…"
        }
    }

    private fun winnerSeat(): Int {
        val w = adapter.game.winner
        return when (w) {
            Gomoku.BLACK -> 0
            Gomoku.WHITE -> 1
            else -> -1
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
                adapter.game.reset()
                view.clearLast()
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
            // 有人连进来了。开房那台手机原本对这个一无所知 ——
            // 结果“对方试了但被卡住”和“对方根本没点”在屏幕上完全一样，没法查。
            if (phase == Phase.HOST_WAIT) status.text = "对手正在连接…"
        }

        override fun onDiag(message: String) {
            if (isFinishing || isDestroyed) return
            // 只留最近 3 条：屏幕底部这块地方是借来的，不能把按钮挤出去
            diagLines.addLast(message)
            while (diagLines.size > 3) diagLines.removeFirst()
            diag.text = diagLines.joinToString("\n")
            diag.visibility = View.VISIBLE
        }

        override fun onReady(seat: Int) {
            this@GomokuLanActivity.seat = seat
            showPlay()
        }

        override fun onMove(token: String, seat: Int) {
            // adapter 已经应用过了，这里只管画面
            val p = token.split(',')
            if (p.size == 2) {
                val r = p[0].toIntOrNull() ?: -1
                val c = p[1].toIntOrNull() ?: -1
                if (r >= 0 && c >= 0) view.markLast(r, c)
            }
            // 自己刚下的那手震得重一点，对方下的轻一点 —— 不看屏幕也知道轮到谁
            val mine = seat == this@GomokuLanActivity.seat
            fx.buzz(if (mine) 8L else 4L)
            view.invalidate()
            refreshPlayLabels()
            checkOver()
        }

        override fun onSync(tokens: List<String>) {
            view.invalidate()
            // 新一局的同步必须清掉上一局的结束标记，
            // 否则「再来」之后赢了也不弹结果
            overShown = false
            if (phase == Phase.PLAY) {
                view.clearLast()
                refreshPlayLabels()
            }
        }

        override fun onPeerLeft(reason: String) {
            if (isFinishing || isDestroyed) return
            AlertDialog.Builder(this@GomokuLanActivity)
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
                AlertDialog.Builder(this@GomokuLanActivity)
                    .setTitle("没连上")
                    .setMessage(message)
                    .setPositiveButton("重来") { _, _ -> backToChoose() }
                    .show()
            }
        }
    }

    private var overShown = false

    private fun checkOver() {
        if (overShown || !adapter.isOver()) return
        overShown = true
        val win = winnerSeat()
        fx.beep(if (win == seat) Fx.Kind.SCORE else Fx.Kind.OVER)
        AlertDialog.Builder(this)
            .setTitle(if (adapter.isDraw()) "和棋" else if (win == seat) "你赢了" else "你输了")
            .setMessage("联机局不记成绩。")
            .setCancelable(false)
            .setNegativeButton("退出") { _, _ -> finish() }
            .setPositiveButton("再来") { _, _ ->
                // 只有房主能重开，客机这边等对方发 SYNC
                overShown = false
                val host = session as? LanHost
                if (host != null) {
                    adapter.game.reset()
                    view.clearLast()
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
        adapter.game.reset()
        view.game = null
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
