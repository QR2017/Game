package com.qr2017.game

import com.qr2017.game.net.BoardFlip
import com.qr2017.game.net.LanBoards
import org.junit.Assert.assertEquals

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 联机「我的棋盘在我这侧」的坐标镜像。
 *
 * ## 为什么值得单独测
 *
 * 镜像只改绘制与触摸的坐标换算，**规则层和 token 一个字没动** ——
 * 所以这里要证明的正是这个前提：镜像必须是对合的（做两次回到原处），
 * 且端点必须真的交换。镜像写错一倍（比如用 `N` 而不是 `N-1`）不会崩溃，
 * 只会让后手的棋盘错一格，那是最容易漏过去的一类 bug。
 */
class BoardFlipTest {

    @Test
    fun `不翻转时原样返回`() {
        for (i in 0..10) {
            assertEquals(i, BoardFlip.row(i, 11, false))
            assertEquals(i, BoardFlip.col(i, 11, false))
            assertEquals(i, BoardFlip.x2(i, 10, false))
        }
    }

    @Test
    fun `翻转两次回到原处`() {
        // 对合性：绘制和触摸用的是同一个函数，正因为对合才敢两处复用同一个实现。
        for (n in listOf(7, 8, 9, 10, 11, 13, 17)) {
            for (i in 0 until n) {
                val once = BoardFlip.row(i, n, true)
                assertEquals(i, BoardFlip.row(once, n, true))
            }
        }
        for (span in listOf(10, 12, 24)) {
            for (x in 0..span) {
                val once = BoardFlip.x2(x, span, true)
                assertEquals(x, BoardFlip.x2(once, span, true))
            }
        }
    }

    @Test
    fun `翻转后首尾互换，不能差一`() {
        assertEquals(8, BoardFlip.row(0, 9, true))
        assertEquals(0, BoardFlip.row(8, 9, true))
        assertEquals(6, BoardFlip.col(0, 7, true))
        assertEquals(0, BoardFlip.col(6, 7, true))
        // 奇数长度时，正中间那一格翻转后还是自己
        assertEquals(4, BoardFlip.row(4, 9, true))
    }

    @Test
    fun `跳棋 x2 按双倍跨度镜像`() {
        // 星形真实跨度 SPAN_X = 12，x2 ∈ 0..24。传真实跨度会把整盘压成一半。
        assertEquals(24, BoardFlip.x2(0, 24, true))
        assertEquals(0, BoardFlip.x2(24, 24, true))
        assertEquals(12, BoardFlip.x2(12, 24, true))
    }

    @Test
    fun `只有有方向的棋盘才翻转`() {
        val flippable = LanBoards.all.filter { it.flippable }.map { it.gameId }.toSet()
        assertEquals(
            setOf("xiangqi", "chess", "draughts", "jungle", "mancala"),
            flippable
        )
    }

    @Test
    fun `对称与重力棋盘不翻转`() {
        // 四子棋有重力、倒过来规则就不成立；五子/黑白/围棋完全对称。
        val symmetric = LanBoards.all.filter { !it.flippable }.map { it.gameId }.toSet()
        assertTrue("gomoku" in symmetric)
        assertTrue("connect4" in symmetric)
        assertTrue("othello" in symmetric)
        assertTrue("go" in symmetric)
        // 暗棋 32 颗全随机扣满，没有"我的半场"，翻了只是把习惯方向拧过来
        assertTrue("banqi" in symmetric)
    }

    @Test
    fun `联机目录覆盖全部已知的翻转判断`() {
        // 防止以后加新棋盘时忘了决定它要不要翻转（默认 false 会悄悄按对称处理）。
        assertEquals(12, LanBoards.all.size)
    }

    /** 井字棋 3×3 完全对称，翻了只是让人找不到方向。 */
    @Test
    fun `井字棋不翻转`() {
        val b = LanBoards.byId("tictactoe")
        assertTrue("井字棋没注册", b != null)
        assertTrue("井字棋不该翻转", !b!!.flippable)
    }
}
