package com.qr2017.game

import com.qr2017.game.gomoku.Gomoku
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 五子棋规则层与三档 AI。
 *
 * AI 的测试不追求"棋力"，只锁死**不能犯的错**：
 * 能连五不连、对手要连五不堵、下到已有子的位置。
 * 棋力本身靠人试，测试只能保证它不犯错。
 */
class GomokuTest {

    @Test
    fun `black moves first and alternates`() {
        val g = Gomoku()
        assertEquals(Gomoku.BLACK, g.turn)
        assertTrue(g.place(7, 7))
        assertEquals(Gomoku.WHITE, g.turn)
        assertTrue(g.place(7, 8))
        assertEquals(Gomoku.BLACK, g.turn)
    }

    @Test
    fun `cannot place on occupied or out of range`() {
        val g = Gomoku()
        assertTrue(g.place(7, 7))
        assertFalse("同一个位置不能下两次", g.place(7, 7))
        assertFalse(g.place(-1, 0))
        assertFalse(g.place(0, 15))
        assertEquals(1, g.movesOfBlack)
    }

    @Test
    fun `five in a row wins`() {
        val g = Gomoku()
        // 黑下 (7,0..4)，白在别处应
        for (c in 0..4) {
            g.place(7, c)
            if (c < 4) g.place(0, c)
        }
        assertEquals(Gomoku.BLACK, g.winner)
        assertTrue(g.isOver)
    }

    @Test
    fun `win is detected in all four directions`() {
        val dirs = listOf(
            listOf(5 to 0, 5 to 1, 5 to 2, 5 to 3, 5 to 4),      // 横
            listOf(0 to 5, 1 to 5, 2 to 5, 3 to 5, 4 to 5),      // 竖
            listOf(2 to 2, 3 to 3, 4 to 4, 5 to 5, 6 to 6),      // 撇
            listOf(2 to 6, 3 to 5, 4 to 4, 5 to 3, 6 to 2)       // 捺
        )
        for (line in dirs) {
            val g = Gomoku()
            for ((i, rc) in line.withIndex()) {
                g.place(rc.first, rc.second)
                if (i < line.size - 1) g.place(14, 14 - i)  // 白应付，避免自己也连上
            }
            assertEquals("方向 $line 没判出五连", Gomoku.BLACK, g.winner)
        }
    }

    @Test
    fun `four in a row is not a win`() {
        val g = Gomoku()
        for (c in 0..3) {
            g.place(7, c)
            g.place(0, c)
        }
        assertEquals(0, g.winner)
        assertFalse(g.isOver)
    }

    @Test
    fun `no moves after game over`() {
        val g = Gomoku()
        for (c in 0..4) {
            g.place(7, c)
            if (c < 4) g.place(0, c)
        }
        assertTrue(g.isOver)
        assertFalse("结束后不能再落子", g.place(10, 10))
    }

    @Test
    fun `board full without five is a draw`() {
        // 用 6×6 造满盘和棋。花纹必须满足「四个方向都连不到 5 个」：
        // 简单的棋盘格 (r+c)%2 不行 —— 它的对角线全是同色，6 连直接判胜。
        // 下面这个手工验证过：黑白各 18 格，最长同色连线只有 4。
        val black = listOf(
            0 to 0, 0 to 1, 0 to 2, 0 to 4, 0 to 5,
            1 to 1, 1 to 2, 1 to 4, 1 to 5,
            2 to 2, 3 to 0, 3 to 2, 3 to 3, 3 to 5,
            4 to 1, 4 to 3, 5 to 0, 5 to 2
        )
        val white = listOf(
            0 to 3, 1 to 0, 1 to 3,
            2 to 0, 2 to 1, 2 to 3, 2 to 4, 2 to 5,
            3 to 1, 3 to 4,
            4 to 0, 4 to 2, 4 to 4, 4 to 5,
            5 to 1, 5 to 3, 5 to 4, 5 to 5
        )
        assertEquals("这个花纹应当黑白各 18 格", black.size, white.size)
        assertEquals(18, black.size)

        val g = Gomoku(size = 6)
        for (i in black.indices) {
            assertTrue("黑下不去 (${black[i]})", g.place(black[i].first, black[i].second))
            assertTrue("白下不去 (${white[i]})", g.place(white[i].first, white[i].second))
        }
        assertEquals("这个花纹不该有人连五", 0, g.winner)
        assertTrue("36 格下满却没判和", g.draw)
        assertTrue(g.isOver)
    }

    @Test
    fun `ai takes the winning move when available`() {
        val g = Gomoku()
        // 黑白各自错开一格摆四连：黑 (7,0..3)，白 (8,1..4)
        g.place(7, 0)
        g.place(8, 1)
        g.place(7, 1)
        g.place(8, 2)
        g.place(7, 2)
        g.place(8, 3)
        g.place(7, 3)
        g.place(8, 4)
        // 黑白都四连。轮到黑 —— 黑先手，应当直接连五而不是去堵
        assertEquals(Gomoku.BLACK, g.turn)
        val mv = g.aiMove(2)
        assertEquals("黑有四连必须直接连五", 7 * 15 + 4, mv)
        g.place(mv / 15, mv % 15)
        assertEquals(Gomoku.BLACK, g.winner)
    }

    @Test
    fun `every ai level blocks an immediate five`() {
        for (level in 0..2) {
            val g = Gomoku()
            // 黑四连 (7,0..3)，轮到白：三档都必须堵 (7,4) 或 (7,-1 不存在)
            g.place(7, 0)
            g.place(0, 0)
            g.place(7, 1)
            g.place(0, 2)
            g.place(7, 2)
            g.place(0, 4)
            g.place(7, 3)
            assertEquals(Gomoku.WHITE, g.turn)
            val mv = g.aiMove(level)
            assertEquals("level=$level 没堵住黑棋的四连", 7 * 15 + 4, mv)
        }
    }

    @Test
    fun `ai returns a legal empty cell`() {
        for (level in 0..2) {
            val g = Gomoku()
            g.place(7, 7)
            val mv = g.aiMove(level)
            assertTrue("level=$level 返回非法位置 $mv", mv in 0 until 225)
            assertTrue("level=$level 下到了已有子", g.isEmpty(mv / 15, mv % 15))
        }
    }

    @Test
    fun `ai on empty board takes the center`() {
        val g = Gomoku()
        assertEquals(7 * 15 + 7, g.aiMove(2, Gomoku.BLACK))
    }

    @Test
    fun `hard ai replies within a sane time`() {
        val g = Gomoku()
        // 摆十几个子造个中盘，量一下困难档耗时（CI 机器慢，给足余量）
        val seq = listOf(
            7 to 7, 8 to 8, 7 to 8, 8 to 7, 6 to 7, 9 to 9,
            7 to 6, 8 to 6, 6 to 8, 9 to 7, 5 to 7, 10 to 8
        )
        for ((r, c) in seq) g.place(r, c)
        val t0 = System.currentTimeMillis()
        val mv = g.aiMove(2)
        val ms = System.currentTimeMillis() - t0
        assertTrue("困难档思考 $ms ms，超过 3000ms 会让人以为卡死", ms < 3000)
        assertTrue(mv >= 0)
    }

    @Test
    fun `serialize roundtrip`() {
        val g = Gomoku()
        val seq = listOf(7 to 7, 8 to 8, 7 to 8, 6 to 6)
        for ((r, c) in seq) g.place(r, c)

        val text = g.serialize()
        val h = Gomoku()
        assertTrue(h.deserialize(text))
        assertEquals(g.board.toList(), h.board.toList())
        assertEquals(g.turn, h.turn)
        assertEquals(g.movesOfBlack, h.movesOfBlack)
        assertEquals(g.movesOfWhite, h.movesOfWhite)
    }

    @Test
    fun `deserialize rejects bad data`() {
        val g = Gomoku()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("15|1|0|0|1|0"))
        // 尺寸不对
        assertFalse(g.deserialize("9|1|0|0|1|0|" + "0".repeat(81)))
        // 格子数不对
        assertFalse(g.deserialize("15|1|0|0|1|0|000"))
        // 子数对不上
        val cells = StringBuilder("1").append("0".repeat(224)).toString()
        assertFalse("黑子数写成 99 应拒", g.deserialize("15|1|0|0|99|0|$cells"))
    }

    @Test
    fun `deserialize rejects illegal stone count balance`() {
        val g = Gomoku()
        // 白比黑多（黑先，不可能）
        val cells = CharArray(225) { '0' }
        cells[0] = '2'
        cells[1] = '2'
        cells[2] = '1'
        assertFalse(g.deserialize("15|1|0|0|1|2|" + String(cells)))
    }
}
