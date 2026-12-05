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
            setOf(
                "xiangqi", "chess", "draughts", "jungle", "mancala", "checkers",
                "quoridor", "santorini", "army"
            ),
            flippable
        )
    }

    @Test
    fun `对称与重力棋盘不翻转`() {
        // 四子棋有重力、倒过来规则就不成立；五子/黑白/同化/围棋/米字/点格完全对称。
        val symmetric = LanBoards.all.filter { !it.flippable }.map { it.gameId }.toSet()
        assertTrue("gomoku" in symmetric)
        assertTrue("connect4" in symmetric)
        assertTrue("othello" in symmetric)
        assertTrue("ataxx" in symmetric)
        assertTrue("go" in symmetric)
        assertTrue("morris" in symmetric)
        assertTrue("dots" in symmetric)
        // 暗棋 32 颗全随机扣满，没有"我的半场"，翻了只是把习惯方向拧过来
        assertTrue("banqi" in symmetric)
    }

    @Test
    fun `联机目录覆盖全部已知的翻转判断`() {
        // 防止以后加新棋盘时忘了决定它要不要翻转（默认 false 会悄悄按对称处理）。
        assertEquals(22, LanBoards.all.size)
    }

    /**
     * 0.2.21 新增的四款：三款有朝向、六子棋没有。
     *
     * - **步步围**：各自从自己这侧出发往对边走，后手不倒过来等于让他朝下走；
     * - **圣托里尼**：开局四个工人是斜对称的，但玩家心里有「我这边」，
     *   而翻过来没有任何信息损失，所以跟着翻；
     * - **陆战棋**：12 行棋盘、红蓝各有底线，后手必须倒过来才看得懂；
     * - **六子棋**：19×19 完全对称，翻了纯属多此一举。
     */
    @Test
    fun `新四款棋的翻转判断`() {
        assertTrue("quoridor 应翻转", LanBoards.byId("quoridor")!!.flippable)
        assertTrue("santorini 应翻转", LanBoards.byId("santorini")!!.flippable)
        assertTrue("army 应翻转", LanBoards.byId("army")!!.flippable)
        assertTrue("connect6 不该翻转", !LanBoards.byId("connect6")!!.flippable)
    }

    /**
     * 0.2.32 新增的四款：全都不翻转，但理由各不相同。
     *
     * - **井字棋**：3×3 完全对称，翻了只是让人找不到方向；
     * - **六角棋**：翻了上下目标和左右目标就对调，玩家会朝错的方向连；
     * - **亚马逊棋**：开局中心对称，翻了等于让后手执先手那套摆位；
     * - **Pentago**：象限编号（左上/右上…）在协议里是绝对位置，翻了会转错象限。
     */
    @Test
    fun `井字棋六角棋亚马逊五格棋都不翻转`() {
        for (id in listOf("tictactoe", "hex", "amazons", "pentago")) {
            val b = LanBoards.byId(id)
            assertTrue("$id 没注册", b != null)
            assertTrue("$id 不该翻转", !b!!.flippable)
        }
    }
}
