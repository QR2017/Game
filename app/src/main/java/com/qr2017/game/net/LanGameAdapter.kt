package com.qr2017.game.net

/**
 * 一个游戏要接入局域网，只需要实现这四个方法。
 *
 * 设计上刻意**不传棋盘对象**：主机和客户端各自持有一份自己的局面，
 * 网络层只负责「把 token 送过去」和「按顺序重放」。这样任何一方的
 * 界面都不会直接操作对方的对象，也就不存在跨线程改同一个数组。
 *
 * 约定：**这些方法都不是线程安全的**，调用方（[LanHost] / [LanClient]）
 * 已经把它们包在自己的锁里了，实现里不要再加锁。
 */
interface LanGameAdapter {

    /** 和 `Games.ID_XXX` 一致。主机用它拒绝「想连五子棋房间却开了象棋」的客户端。 */
    val gameId: String

    /**
     * 落一步。非法（越界、占位、已终局、轮次不对由调用方另判）返回 false，
     * **且不得留下任何副作用** —— 半途改坏局面再返回 false，两边就分叉了。
     */
    fun play(token: String): Boolean

    /** 清空并按顺序重放。任何一个 token 非法就整体失败，接手前的局面保持不变。 */
    fun replayAll(tokens: List<String>): Boolean

    fun isOver(): Boolean

    fun isDraw(): Boolean

    /** 赢家坐哪边：0 / 1；还没结束或是和棋返回 -1。 */
    fun winnerSeat(): Int
}
