package com.qr2017.game.net

/**
 * 主机和客户端共用的接口 —— 界面层只认这个，不关心自己是哪一头。
 *
 * ## 回调线程
 *
 * 所有回调都在**调用方指定的线程**上执行（构造时传的 `post`）。
 * Android 那边传的是 `Handler(Looper.getMainLooper())`，所以界面代码
 * 可以直接改 View，不用再自己 post 一遍。
 */
interface LanSession {

    fun start()

    /** 发一步。**不要本地先落子**，等主机回声（[Listener.onMove]）再动局面。 */
    fun sendMove(token: String)

    /**
     * 换掉规则层实例。
     *
     * 房间内换棋类时必须调：面层已经建了新的 adapter，但
     * [LanHost] / [LanClient] 手里还拿着旧的那个 —— 不换过来的话，
     * 画面是新棋盘，校验还是在用旧规则，第一步就会被拒。
     */
    fun setAdapter(adapter: LanGameAdapter)

    /**
     * 会话当前持有的规则层实例。
     *
     * 房间换棋类之后，界面必须拿到**和网络层同一个对象**：
     * 两处各持一份的话，画面走了一步而校验层不知道。
     */
    fun lastAdapter(): LanGameAdapter

    fun close()

    interface Listener {
        /** 主机：端口开好了，在等对手。 */
        fun onWaiting() {}

        /**
         * 主机：有设备连进来了，正在握手。
         *
         * 这条不是为了好看 —— 开房那台手机本来对“对面试过了但被卡在握手”
         * 一无所知，而“连不上”和“他没点”在屏幕上长得一模一样，没法排查。
         */
        fun onPeerTrying() {}

        /** 握手完成，我坐 [seat]（0 先手）。**这时棋盘才能显示**。 */
        fun onReady(seat: Int) {}

        /** 有一步落定了。[token] 已经由 adapter 应用过（或即将由 onSync 修正）。 */
        fun onMove(token: String, seat: Int) {}

        /** 全量同步。空列表 = 新开一局。 */
        fun onSync(tokens: List<String>) {}

        /** 对面走了 / 断了。 */
        fun onPeerLeft(reason: String) {}

        /** 出错（连不上、着法被拒、协议不认）。**不一定致命**，看文案决定要不要收摊。 */
        fun onError(message: String) {}

        /**
         * 主机把棋类换了（或客户端收到主机的换类通知）。
         *
         * 两边必须同时换，否则一边下象棋一边下跳棋，第一步就会互相拒绝。
         * 只在**开局前**（着法数 0）允许换，对局中间改会把局面搞成两边不一致。
         */
        fun onGameChanged(gameId: String) {}

        /**
         * 座位变了（房主开局前换了先后手）。
         *
         * 收到它必须**重绑棋盘**：座位决定整盘要不要转 180°，
         * 也决定「轮到你 / 等对方」怎么算。只改个变量而不重绑，
         * 后手那一方会看到棋盘是正的、并且一直显示"等对方"。
         */
        fun onSeatChanged(seat: Int) {}

        /**
         * 连线诊断（已切到主线程）。
         *
         * 局域网这类问题不看日志就只能猜：没收到连接 / 收到但不回握手 /
         * 回了但对方没收到，三种在界面上长得一模一样。把几步关键的
         * 打印出来，用户拍个照就能定性。
         */
        fun onDiag(message: String) {}
    }
}
