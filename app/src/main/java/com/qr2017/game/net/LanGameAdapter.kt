package com.qr2017.game.net

/**
 * 一个游戏要接入局域网，只需要实现这几个方法。
 *
 * 设计上刻意**不传棋盘对象**：主机和客户端各自持有一份自己的局面，
 * 网络层只负责「把 token 送过去」和「按顺序重放」。这样任何一方的
 * 界面都不会直接操作对方的对象，也就不存在跨线程改同一个数组。
 *
 * ## token 必须满足两个条件
 *
 * 1. **不含空格和换行**（文本协议按行切帧，见 [LanProto]）；
 * 2. **能确定性重放** —— 同一个 token 序列在任何一台机器上重放，
 *    必须得到完全相同的局面。带随机性的着法（比如掷骰子）不能直接当 token。
 *
 * 五子棋/黑白棋是 `"r,c"`，四子棋是 `"3"`（列号），同化棋是 `"from,to"`。
 *
 * ## 为什么有 [isMyTurn] 和 [reset]
 *
 * 原来这两个动作写在 `GomokuLanActivity` 里，直接摸 `game.turn` / `game.reset()`。
 * 那样每接一个新游戏就得复制一份界面代码。把它们收进 adapter 之后，
 * 界面层完全不需要知道用的是哪个规则类 —— 这是能共用同一个 Activity 的前提。
 *
 * 约定：**这些方法都不是线程安全的**，调用方（[LanHost] / [LanClient]）
 * 已经把它们串行化了，实现里不要再加锁。
 */
interface LanGameAdapter {

    /** 和 `Games.ID_XXX` 一致。主机用它拒绝「想连五子棋房间却开了象棋」的客户端。 */
    val gameId: String

    /**
     * 落一步。非法（越界、占位、已终局）返回 false，
     * **且不得留下任何副作用** —— 半途改坏局面再返回 false，两边就分叉了。
     */
    fun play(token: String): Boolean

    /** 清空并按顺序重放。任何一个 token 非法就整体失败，接手前的局面保持不变。 */
    fun replayAll(tokens: List<String>): Boolean

    fun isOver(): Boolean

    fun isDraw(): Boolean

    /** 赢家坐哪边：0 / 1；还没结束或是和棋返回 -1。 */
    fun winnerSeat(): Int

    /**
     * 现在轮到 [seat] 这一方走了吗。
     *
     * 界面上「轮到你 / 等对方…」和「能不能点」都靠它，所以**规则要在这里如实反映**：
     * 无子可走被跳过（黑白棋两边都无子时的连锁跳过）也要在这一层算清，
     * 不能只比 `turn` 字段 —— 否则会出现「轮到我但点哪都不行」。
     */
    fun isMyTurn(seat: Int): Boolean

    /** 开新局（重开 / 退出后重进）。 */
    fun reset()
}
