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

    /**
     * 直接往盘上摆一颗黑子，**不走 place**。
     *
     * 禁手测试需要"同色多子"的任意局面，而 [Gomoku.place] 严格黑白交替 ——
     * 用它摆不出来，硬摆还会触发禁手判定互锁。
     * `board` 是公开可变数组，测试里直接写是最干净的做法。
     */
    private fun Gomoku.blackAt(r: Int, c: Int) {
        board[r * size + c] = Gomoku.BLACK
    }

    private fun Gomoku.whiteAt(r: Int, c: Int) {
        board[r * size + c] = Gomoku.WHITE
    }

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

    // ------------------------------------------------------------ 禁手

    /**
     * 黑棋三三：两条活三交叉在同一手。
     *
     * **默认关闭**时这一手是合法的（休闲规则），打开后必须被拒。
     */
    /** 第 7 行 5,6 与第 7 列 5,6 都摆好黑子 → 落 (7,7) 同时成两条活三。 */
    private fun threeThree(): Gomoku = Gomoku().apply {
        blackAt(7, 5)
        blackAt(7, 6)
        blackAt(5, 7)
        blackAt(6, 7)
    }

    /**
     * 默认关闭时三三是**能下**的 —— 休闲规则不该拦玩家。
     *
     * 注意 [Gomoku.forbiddenAt] 本身只负责"算"，不看开关；
     * 开关只在 [Gomoku.place] 里生效。所以这里测 place，不是测 forbiddenAt。
     */
    @Test
    fun `三三禁手默认关闭时能下`() {
        val g = threeThree()
        assertFalse("默认应当关闭", g.forbidBlack)
        assertEquals("算得出是三三", Gomoku.FORBID_THREE_THREE, g.forbiddenAt(7, 7))
        assertTrue("关着就该下得去", g.place(7, 7))
        assertEquals(Gomoku.BLACK, g.at(7, 7))
    }

    @Test
    fun `打开后三三被拒绝且局面不变`() {
        val g = threeThree()
        g.forbidBlack = true
        assertEquals(Gomoku.FORBID_THREE_THREE, g.forbiddenAt(7, 7))
        assertFalse("三三应当下不了", g.place(7, 7))
        // 被拒之后局面不能变
        assertEquals(Gomoku.EMPTY, g.at(7, 7))
        assertEquals("轮次不能变", Gomoku.BLACK, g.turn)
    }

    @Test
    fun `四四禁手`() {
        val g = Gomoku()
        // 第 6 行 2,3,4；第 5 列 3,4,5 → 落 (6,5) 两个四
        g.blackAt(6, 2)
        g.blackAt(6, 3)
        g.blackAt(6, 4)
        g.blackAt(3, 5)
        g.blackAt(4, 5)
        g.blackAt(5, 5)
        g.forbidBlack = true
        assertEquals(Gomoku.FORBID_FOUR_FOUR, g.forbiddenAt(6, 5))
    }

    @Test
    fun `长连禁手`() {
        val g = Gomoku()
        for (c in 2..6) g.blackAt(7, c)
        g.forbidBlack = true
        // 落 7 会连成六个
        assertEquals(Gomoku.FORBID_OVERLINE, g.forbiddenAt(7, 7))
    }

    @Test
    fun `成五优先于一切禁手`() {
        val g = Gomoku()
        // 第 7 行 3,4,5,6 → 落 7 直接成五；同时第 7 列 5,6 让这手也算三三
        for (c in 3..6) g.blackAt(7, c)
        g.blackAt(5, 7)
        g.blackAt(6, 7)
        g.forbidBlack = true
        assertEquals("能成五就不是禁手", Gomoku.FORBID_NONE, g.forbiddenAt(7, 7))
        assertTrue(g.place(7, 7))
        assertEquals(Gomoku.BLACK, g.winner)
    }

    @Test
    fun `活四只算一个四不误判成四四`() {
        val g = Gomoku()
        // 第 7 行 4,5,6 → 落 3 是活四（1 和 7 都空），只有一条线
        g.blackAt(7, 4)
        g.blackAt(7, 5)
        g.blackAt(7, 6)
        g.forbidBlack = true
        assertEquals(
            "单一活四不是四四",
            Gomoku.FORBID_NONE, g.forbiddenAt(7, 3)
        )
    }

    /**
     * 白棋永远没有禁手。
     *
     * 禁手存在的前提是黑先手占便宜，所以要限黑。白棋长连反而是赢 ——
     * 如果这里也判禁手，白方会在本该赢的一手被判负。
     */
    @Test
    fun `白棋长连算赢不算禁手`() {
        val g = Gomoku(rng = seed())
        // 白：第 7 行 2..6 五颗，落 7 就是六连（长连）
        for (c in 2..6) g.whiteAt(7, c)
        // 黑：随便摆几颗，够让 turn 轮到白即可（这里直接改 turn 不行，用别的方式）
        for (c in 0..4) g.blackAt(0, c)
        // 轮到白：黑 5 白 5，deserialize 要求 nb>=nw 且差不超过 1 → 5,5 合法
        val cells = CharArray(225) { '0' }
        for (c in 2..6) cells[7 * 15 + c] = '2'
        for (c in 0..4) cells[0 * 15 + c] = '1'
        assertTrue("局面应能载入", g.deserialize("15|2|0|0|5|5|" + String(cells)))

        g.forbidBlack = true   // 开着禁手
        // 白落 (7,7) 成六连 → 白棋长连算赢，必须下得去
        assertTrue("白棋长连不该被禁手拦住", g.place(7, 7))
        assertEquals("白棋六连直接赢", Gomoku.WHITE, g.winner)
    }

    private fun seed() = kotlin.random.Random(7)

}
