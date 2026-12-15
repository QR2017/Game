package com.qr2017.game.net

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 局域网对局的**主机**（开房间的那一头）。
 *
 * 座位由开房时选定（[mySeat] 0 = 先手，1 = 后手），默认先手。
 * 这一层只管"我坐哪边"，对面自动是另一边 —— 谁先走由**具体棋类的规则**决定，
 * 不是由"谁是主机"决定。
 *
 * ## 线程模型（这块是这类代码最容易出错的地方）
 *
 * 三个线程：
 * - **accept 线程**：等连接，来一个就起一个会话；
 * - **读线程**：只做 `readLine` + `parse`，解析完立刻 `post` 到主线程；
 * - **广播线程**：每秒发一条 UDP「房间在这儿」，方便对方在列表里看到。
 *
 * **所有 adapter 调用都在主线程**（`post` 里）。读线程绝不直接碰棋盘 ——
 * 否则界面正在 `onDraw` 时棋盘被别的线程改了，轻则画面撕裂，重则
 * 数组越界崩溃，而且是那种一天复现一次、日志里什么都没有的崩溃。
 *
 * ## 权威性
 *
 * 主机是唯一权威：着法合法性由这里判，`tokens` 只有这里能改。
 * 客户端发来的着法先过 `adapter.play()`，非法就回 `ERR` 并补一条 `SYNC`，
 * 让它从正确局面重新对齐 —— 这比让它自己猜哪里错了可靠。
 */
class LanHost(
    adapter: LanGameAdapter,
    private val post: (Runnable) -> Unit,
    private val listener: LanSession.Listener,
    /**
     * 我坐哪边：0 = 先手，1 = 后手。
     *
     * 默认 0 保持旧行为（主机先手）。开房时可以让出来 ——
     * 有些棋先手方明显吃亏（比如圣托里尼），强制主机先手等于强制主机吃亏。
     */
    initialSeat: Int = 0
) : LanSession {

    /**
     * 我坐哪边。开局前可以换（[setSeat]），所以不能是 `val`。
     * 广播线程和写线程都会读它，换座发生在主线程 —— 必须 volatile。
     */
    @Volatile
    private var mySeat: Int = if (initialSeat == 1) 1 else 0

    /** 对面坐哪边。永远和我相反。 */
    private val peerSeat: Int get() = 1 - mySeat

    /**
     * 当前规则层。**房间内可以换**，所以不能是 `val`。
     *
     * 广播线程要读 `adapter.gameId`，写线程要读它发消息，
     * 而换类发生在主线程 —— 必须 volatile。
     */
    @Volatile
    private var adapter: LanGameAdapter = adapter

    /** 只有主线程会动这个列表。 */
    private val tokens = ArrayList<String>()

    /**
     * 开局行（暗棋这类"靠洗牌铺子"的棋才有）。
     *
     * **刻意和 [tokens] 分开存**：它不算一手棋。混进去的话
     * `playedMoves()` 会变成 1，房间内「换棋类」就永远被拒了 ——
     * 明明一步没走，却提示"对局中不能换"。
     */
    private var openToken: String? = null

    /** 下发给对方的完整着法序列：开局行（如果有）+ 真正的着法。 */
    private fun fullTokens(): List<String> =
        if (openToken == null) ArrayList(tokens) else listOf(openToken!!) + tokens

    /**
     * 所有出站写都在这一条线程上做，**主线程只负责排队**。
     *
     * 为什么非这样不可：
     *
     * Android 会禁止在主线程做网络 I/O（`NetworkOnMainThreadException`）。
     * 而握手回包原来是在主线程的 `handle()` 里直接写的 ——
     * 真机上那次写会抛异常，又被 `send()` 里的 `catch (_: Exception)`
     * 静默吞掉。结果就是：开房那边本地状态照常推进（看起来一切正常），
     * 加入那边永远等不到 `WELCOME`，10 秒后报「对方没有应答」。
     *
     * **JVM 回环测试测不出来**：测试里 `post` 是普通线程，不是 Android 主线程，
     * 根本没有这个限制。所以 837 条测试全绿，真机依然连不上。
     */
    private val writeExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "lan-host-write").apply { isDaemon = true }
    }

    /** 只在写线程上访问，不要在主线程读它。 */
    @Volatile
    private var writer: BufferedWriter? = null

    private var server: ServerSocket? = null
    @Volatile
    private var peer: Socket? = null
    private var udp: DatagramSocket? = null

    /**
     * 座位占没占。用 CAS 而不是「连上就置 true」：
     * accept 和 Hello 之间有几十毫秒空窗，两个人同时连进来时
     * 只看 `peerReady` 会让两个人都以为自己是唯一的对手。
     */
    private val slot = java.util.concurrent.atomic.AtomicBoolean(false)

    /** 主线程写、广播线程读，必须 volatile，否则广播会一直发到进程退出。 */
    @Volatile
    private var peerReady = false

    @Volatile
    private var closed = false

    override fun start() {
        Thread({ acceptLoop() }, "lan-host-accept").apply { isDaemon = true }.start()
    }

    private fun acceptLoop() {
        val ss: ServerSocket
        try {
            // 显式开 SO_REUSEADDR：上一局退出后系统还要把端口挂一会儿（TIME_WAIT），
            // 不重用的话「退出房间再马上开一个」会直接 BindException。
            ss = ServerSocket().apply {
                reuseAddress = true
                bind(java.net.InetSocketAddress(LanProto.PORT))
            }
        } catch (e: Exception) {
            // **绝不能把广播留在这时候开着。**
            //
            // 原来 start() 是「同时起监听线程和广播线程」：监听失败了它自己 return，
            // 广播却照发不误 —— 表现就是「对方能搜到房间，但怎么也进不去」。
            // 而且监听失败的错误只弹在开房那台手机上，对面什么都看不到。
            // 现在：先绑端口，绑成功才开广播。
            val why = when (e) {
                is java.net.BindException -> "端口 ${LanProto.PORT} 被占用（可能上个房间还没退干净）"
                else -> "端口 ${LanProto.PORT} 打不开：${e.message ?: e.javaClass.simpleName}"
            }
            post { listener.onError(why) }
            return
        }
        server = ss
        Thread({ broadcastLoop() }, "lan-host-udp").apply { isDaemon = true }.start()
        post { listener.onWaiting() }

        while (!closed) {
            val s = try {
                ss.accept()
            } catch (e: Exception) {
                // **被关掉（close/Activity 退出）才是真结束，其余一律接着等。**
                //
                // 原来这里一句 `break` 就走人：广播线程还在跑，房间名单里永远
                // 挂着这个房间，但监听已经死了 —— 对面看到房间、点进去连不上，
                // 和用户遇到的现象一模一样。而 accept 偶尔抽一下（被信号打断、
                // 瞬时 fd 耗尽）并不代表房间该关。
                if (closed) break
                post { listener.onError("监听出了点问题，正在恢复") }
                try { Thread.sleep(200) } catch (_: InterruptedException) { break }
                continue
            }
            // 已经有对手了（或者刚有人占了位在握手）→ 回 FULL 就关，
            // 别让第三个人以为连上了
            if (!slot.compareAndSet(false, true)) {
                try {
                    val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    w.write(LanProto.encode(LanProto.Msg.Full) + "\n")
                    w.flush()
                } catch (_: Exception) {
                }
                try { s.close() } catch (_: Exception) {}
                continue
            }
            peer = s
            // 有人连进来就告诉界面：否则开房那台完全不知道对面试过，
            // “他没连上”和“他根本没点”在屏幕上长得一模一样
            post { listener.onPeerTrying() }
            post { listener.onDiag("有设备连进来了") }
            Thread({ serve(s) }, "lan-host-peer").apply { isDaemon = true }.start()
        }
    }

    private fun serve(s: Socket) {
        val reader = try {
            BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
        } catch (e: Exception) {
            // **必须放座位再 return。**
            //
            // 这里漏了释放的话，slot 会永远停在 true，之后的每一次连接
            // 都会在 acceptLoop 里被当成“已有人”而回 FULL —— 表现是
            // “房间一直能搜到，但谁都进不去，只能重开 App”。
            post { listener.onError("连接建立失败") }
            dropPeer(null)
            return
        }

        // 握手阶段给 10 秒上限。
        //
        // 不加这条的话，任何连上来却不说话的连接（端口扫描、App 被杀在握手途中）
        // 会永远占着座位 —— 表现是「房间显示有人，但对方永远进不来，也踢不掉」。
        // 握手完成后必须把超时清回 0：对局中间的等待可能是几分钟，
        // 留着超时会把正常对局当成断线踢掉。
        try {
            s.soTimeout = 10_000
        } catch (_: Exception) {
        }
        var handshaken = false

        try {
            while (!closed) {
                // readLine 在对方断开时返回 null —— 这就是「对面走了」的唯一可靠信号
                val line = reader.readLine() ?: break
                val m = LanProto.parse(line) ?: continue
                if (!handshaken) {
                    if (m !is LanProto.Msg.Hello) break
                    handshaken = true
                    // 握手成功后取消读超时，正常对局的空档不该被判定为断线
                    runCatching { s.soTimeout = 0 }
                    post { listener.onDiag("收到握手请求") }
                }
                post { handle(m) }
            }
        } catch (e: Exception) {
            // 静默断开（拔网线/切 Wi-Fi）在这条路径上，不打好过打一堆吓人的堆栈
        }
        dropPeer(if (handshaken) "对手离开了" else null)
    }

    /**
     * 放掉座位 + 清掉写端。
     *
     * [reason] 为 null 表示「还没握手就断了」，这种不值得弹窗打扰用户
     * （多半是有人扫端口或者对方的连接试探）。
     */
    private fun dropPeer(reason: String?) {
        if (closed) return
        slot.set(false)
        peer = null
        // writer 只在写线程上碰，重置也丢给它 —— 否则两条线程同时改这个字段
        try { writeExec.execute { writer = null } } catch (_: Exception) {}
        post {
            val wasReady = peerReady
            peerReady = false
            if (reason != null && wasReady) listener.onPeerLeft(reason)
        }
    }

    /** 主线程。 */
    private fun handle(m: LanProto.Msg) {
        when (m) {
            is LanProto.Msg.Hello -> {
                if (m.version != LanProto.VERSION) {
                    send(LanProto.Msg.Bye("版本不一致"))
                    listener.onError("对方版本不一致，双方都得是同一个版本")
                    return
                }
                // **不再因 gameId 不一致就踢人。**
                //
                // 房间内可以换棋类（0.2.18 起），客户端连上的那一刻
                // 它以为的游戏未必就是房间现在的游戏；而房间刚刚换过的话
                // 两边必然不一致。所以一律以主机为准：先把当前棋类告诉它，
                // 再给座位和局面。
                peerReady = true
                // **只在游戏不一致时才发 GAME。**
                //
                // 无条件发的话，客户端会把手里那个 adapter 丢掉重建 ——
                // 明明两边都是五子棋，却平白重建一次规则层，
                // 还让“调用方持有的引用”和“会话内部持有的引用”变成两个对象
                // （CI run 47363212567 的 `客户端局面没跟上` 就是这么来的）。
                if (m.gameId != adapter.gameId) send(LanProto.Msg.Game(adapter.gameId))
                send(LanProto.Msg.Welcome(peerSeat))
                // 客机进来时才需要第一副牌（暗棋这类靠洗牌铺子的棋）。
                // 已经有 openToken 就沿用 —— 客人中途掉线重连时，
                // 必须回到同一副牌上，不能重掷。
                if (openToken == null && tokens.isEmpty()) {
                    openToken = adapter.freshOpenToken()
                }
                val full = fullTokens()
                send(LanProto.Msg.Sync(full))
                listener.onDiag("已回应握手，对手应该进来了")
                listener.onReady(mySeat)
                listener.onSync(full)
            }

            is LanProto.Msg.Move -> {
                if (!peerReady) return
                // **轮次必须问规则层，不能数着法奇偶。**
                //
                // 黑白棋一方无子可下时会被跳过（`Othello.place` 把 turn 留在
                // 自己这边），这时同一个座位要连走两步 —— `tokens.size % 2`
                // 会把合法的第二手判成「还没轮到你」，玩家看到的是「轮到我但下不了」。
                // 现在交给 adapter 如实回答。
                // 对面发来的着法 → 此刻**不该**轮到我。轮到我就说明他抢跑了
                // 用 canPlay 而不是 isMyTurn：军棋布阵阶段两边同时能动手，
                // 「轮到谁」回答不了「他能不能发这一条」。
                if (adapter.canPlay(peerSeat, m.token).not()) {
                    send(LanProto.Msg.Err("还没轮到你"))
                    return
                }
                if (adapter.isOver()) {
                    send(LanProto.Msg.Err("这局已经结束了"))
                    return
                }
                if (!adapter.play(m.token)) {
                    send(LanProto.Msg.Err("这步不合法"))
                    // 补一条全量，让它从正确局面重来，而不是各自猜
                    send(LanProto.Msg.Sync(fullTokens()))
                    listener.onError("对方走了不合法的一步，已拒绝")
                    return
                }
                tokens.add(m.token)
                send(LanProto.Msg.Move(m.token))
                listener.onMove(m.token, peerSeat)
            }

            is LanProto.Msg.Ping -> send(LanProto.Msg.Pong)
            // 对方礼貌退出：同样要放座位，否则「他退了我就再也开不了新一轮」
            is LanProto.Msg.Bye -> {
                // 先抓住 socket 再放座位 —— dropPeer 里会把 peer 置 null，
                // 顺序反了就关不掉，那个连接会一直挂到超时
                val s = peer
                dropPeer(m.reason.ifEmpty { "对手离开了" })
                try { s?.close() } catch (_: Exception) {}
            }
            else -> Unit
        }
    }

    override fun sendMove(token: String) {
        if (!peerReady) {
            listener.onError("对手还没连上")
            return
        }
        // 同上：问规则层，别数奇偶
        if (!adapter.canPlay(mySeat, token)) {
            listener.onError("还没轮到你")
            return
        }
        if (!adapter.play(token)) {
            listener.onError("这步下不了")
            return
        }
        tokens.add(token)
        send(LanProto.Msg.Move(token))
        listener.onMove(token, mySeat)
    }

    /** 重开一局：清历史并让双方都从空局开始。 */
    fun restart() {
        tokens.clear()
        // 重开要重掷：暗棋每局的摆法都该不一样
        openToken = adapter.freshOpenToken()
        val full = fullTokens()
        send(LanProto.Msg.Sync(full))
        listener.onSync(full)
    }

    /**
     * 房间内换棋类。**只能开局前换**（一步未走）。
     *
     * 开局后换会把「已经走了 N 手的局面」套到另一套规则上，两边必然分叉，
     * 所以这里直接拒绝，而不是默默清盘 —— 默默清盘等于把对方刚下的一步吃掉。
     */
    fun changeGame(next: LanGameAdapter): Boolean {
        if (tokens.isNotEmpty()) return false
        adapter = next
        // 换了棋类，上一副牌的种子作废
        openToken = next.freshOpenToken()
        // 先通知对手，再通知自己界面：对手那边的棋盘要先换过来，
        // 否则它接下来发来的着法还是按旧规则解释的
        send(LanProto.Msg.Game(next.gameId))
        // 换类后也要把开局行补上，否则客机那边是新 adapter、不知道种子
        send(LanProto.Msg.Sync(fullTokens()))
        listener.onGameChanged(next.gameId)
        return true
    }

    /**
     * 换先后手。**只能在开局前换**（一步未走）。
     *
     * 换座本身只是改 `mySeat`／对面座位，但对方必须知道 ——
     * 否则它会一直按旧座位判"轮到我了吗"，表现是"对面走完了，我这还显示等对方"。
     * 重发一次 `WELCOME` 就是最省事的通知：协议里本来就有这个字段，
     * 不用加消息类型，也不用升版本。
     */
    fun setSeat(seat: Int): Boolean {
        if (tokens.isNotEmpty()) return false
        val next = if (seat == 1) 1 else 0
        if (next == mySeat) return true
        mySeat = next
        // 对面已经连上才需要通知；没连上时它握手阶段自然会拿到新座位
        if (peerReady) send(LanProto.Msg.Welcome(peerSeat))
        listener.onSeatChanged(mySeat)
        return true
    }

    /** 我坐哪边。给界面显示用。 */
    fun mySeatNow(): Int = mySeat

    /** 现在下的是什么游戏。给界面显示用。 */
    fun currentGameId(): String = adapter.gameId

    /** 已经走了几步。换棋类只允许在它为 0 时。 */
    fun playedMoves(): Int = tokens.size

    override fun setAdapter(adapter: LanGameAdapter) {
        this.adapter = adapter
    }

    override fun lastAdapter(): LanGameAdapter = adapter

    fun hasPeer(): Boolean = peerReady

    private fun send(m: LanProto.Msg) {
        val line = LanProto.encode(m)
        // peer 随时可能被换掉/置空，先抓一份；真正写的时候再确认还是同一个
        val target = peer ?: return
        try {
            writeExec.execute {
                if (target !== peer) return@execute
                try {
                    val w = writer ?: BufferedWriter(
                        OutputStreamWriter(target.getOutputStream(), Charsets.UTF_8)
                    ).also { writer = it }
                    w.write(line + "\n")
                    w.flush()
                } catch (_: Exception) {
                    // 写失败就是对方没了，交给读线程去报 onPeerLeft。
                    //
                    // 注意：这里吞异常是对的（对方断线很常见），
                    // 但**绝不能因此把写动作留在主线程** —— 那会吞掉
                    // NetworkOnMainThreadException，变成“看起来发成功了，其实一条没出去”。
                }
            }
        } catch (_: Exception) {
            // 线程池已关（房间已经结束），丢弃即可
        }
    }

    private fun broadcastLoop() {
        val sock = try {
            DatagramSocket().apply { broadcast = true }
        } catch (e: Exception) {
            return
        }
        udp = sock
        // 报文里不放房间名：越短越不容易被 AP 丢掉，游戏名由接收方按 gameId 翻译。
        //
        // gameId **每次循环都重新拼**：房间内可以换棋类，写死一次的话
        // 广播里永远是开房时那个游戏，对方列表里显示的也是旧名字。
        // **不能写 `while (!closed && !peerReady)`**：
        // 一旦有了对手广播就永久停了，对手走了之后这个房间再也搜不到 ——
        // 表现是「第一局能玩，结束后对方在列表里找不到我了」。
        // 广播只是一秒一个几十字节的 UDP 包，一直发没有任何代价。
        while (!closed) {
            val payload = "${LanProto.DISCOVERY_MAGIC} ${LanProto.PORT} ${adapter.gameId}".toByteArray()
            try {
                sock.send(
                    DatagramPacket(
                        payload, payload.size,
                        InetAddress.getByName("255.255.255.255"), LanProto.DISCOVERY_PORT
                    )
                )
            } catch (_: Exception) {
            }
            try {
                Thread.sleep(1000)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    override fun close() {
        if (closed) return
        val wasReady = peerReady
        closed = true
        // 先把 Bye 排进去，再给写线程一点时间发完，最后才关 socket。
        // 顺序反了的话对方收不到「我退了」，会一直等到读超时。
        if (wasReady) send(LanProto.Msg.Bye("主机关闭了房间"))
        writeExec.shutdown()
        try { writeExec.awaitTermination(300, TimeUnit.MILLISECONDS) } catch (_: Exception) {}
        try { peer?.close() } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        try { udp?.close() } catch (_: Exception) {}
    }
}
