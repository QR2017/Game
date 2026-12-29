package com.qr2017.game

import com.qr2017.game.tictactoe.TicTacToe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 井字棋的规则层。
 *
 * 这里刻意**不测 AI 强弱**（那要靠对局统计，单测里说不清），
 * 只钉两类错：
 * 1. **胜负判定**——错一格就整局白下；
 * 2. **失败不留副作用**——联机重放的前提，破了就两边分叉。
 */
class TicTacToeTest {
    // ---------------------------------------------------------------- 井字棋
    @Test
    fun `井字棋横竖斜都算赢`() {
        for (line in TicTacToe.LINES) {
            val g = TicTacToe()
            // 直接摆盘：X 占 line[0]、line[1]，O 占两个无关格
            val oCells = (0 until 9).filter { it !in line }.take(2)
            g.place(line[0] / 3, line[0] % 3)
            g.place(oCells[0] / 3, oCells[0] % 3)
            g.place(line[1] / 3, line[1] % 3)
            g.place(oCells[1] / 3, oCells[1] % 3)
            g.place(line[2] / 3, line[2] % 3)
            assertEquals("线 $line 应判 X 赢", TicTacToe.X, g.winner)
            assertEquals("赢的那三格要标出来", line.toList(), g.winCells!!.toList())
        }
    }
    @Test
    fun `井字棋六十手内没连成是和棋`() {
        val g = TicTacToe()
        val seq = listOf(
            6, 7, 0, 4, 8, 3, 2, 6, 7, 5, 4, 0, 3, 2, 6, 7, 8, 4, 0, 5,
            1, 6, 7, 3, 2, 8, 4, 1, 0, 7, 5, 3, 8, 6, 1, 2, 0, 7, 5, 8,
            3, 1, 6, 2, 7, 4, 0, 8, 1, 3, 5, 7, 4, 0, 2, 8, 3, 1, 6, 7
        )
        for ((k, i) in seq.withIndex()) {
            assertTrue("第 ${k + 1} 手（格 $i）应能落", g.place(i / 3, i % 3))
            if (g.winner != 0) {
                throw AssertionError("第 ${k + 1} 手就成线了，棋谱不该这样")
            }
        }
        assertEquals("应走满 60 手", 60, g.moves)
        assertTrue("应判和", g.draw)
        assertEquals("没人赢", 0, g.winner)
        assertEquals("X 三子", 3, g.countOf(TicTacToe.X))
        assertEquals("O 三子", 3, g.countOf(TicTacToe.O))
    }
    @Test
    fun `井字棋第四子会挤掉自己最早那颗`() {
        val g = TicTacToe()
        g.place(0, 0)   // X 落 0
        g.place(1, 0)   // O 落 3
        g.place(0, 1)   // X 落 1
        g.place(1, 1)   // O 落 4
        g.place(1, 2)   // X 落 5
        g.place(2, 2)   // O 落 8
        assertEquals("X 已有三子", 3, g.countOf(TicTacToe.X))

        assertTrue("第四子应能落", g.place(2, 0))       // X 落 6
        assertEquals("被挤掉的应是 X 最早的 0", 0, g.vanished)
        assertEquals("0 格必须空", TicTacToe.EMPTY, g.board[0])
        assertEquals("盘上仍只有三子", 3, g.countOf(TicTacToe.X))
        assertEquals("新子落在 6", TicTacToe.X, g.board[6])
        assertEquals("1 和 5 都还在", TicTacToe.X, g.board[1])
        assertEquals("1 和 5 都还在", TicTacToe.X, g.board[5])
        assertEquals("这手没连成", 0, g.winner)
    }
    @Test
    fun `井字棋先挤后判-被挤的子不参与判胜`() {
        val g = TicTacToe()
        g.place(0, 0)   // X 落 0
        g.place(1, 0)   // O 落 3
        g.place(0, 1)   // X 落 1
        g.place(1, 1)   // O 落 4
        g.place(1, 2)   // X 落 5
        g.place(2, 2)   // O 落 8

        assertTrue("第四子应能落", g.place(0, 2))       // X 落 2，挤掉 0
        assertEquals("0 必须先离场", 0, g.vanished)
        assertEquals("0 已离场，就不该判赢", 0, g.winner)
        assertFalse("也不该终局", g.isOver)
        assertNull("没有赢线", g.winCells)
    }
    @Test
    fun `井字棋落子后不能改`() {
        val g = TicTacToe()
        assertTrue(g.place(1, 1))
        assertFalse("占位格要拒绝", g.place(1, 1))
        assertFalse("越界要拒绝", g.place(3, 0))
    }
    @Test
    fun `井字棋困难档执先手必胜`() {
        assertTrue("求解表应能建起来", com.qr2017.game.tictactoe.TicTacToeTable.ready())
        assertEquals("空盘先手应为必胜", 1, com.qr2017.game.tictactoe.TicTacToeTable.valueOfEmptyBoard())

        val rng = kotlin.random.Random(20261205)
        repeat(30) { round ->
            val g = TicTacToe(rng)
            var guard = 0
            while (!g.isOver && guard < 60) {
                guard++
                if (g.turn == TicTacToe.X) {
                    val m = g.aiMove(2, TicTacToe.X)
                    assertTrue("AI 选点必须合法（第 $round 局）", m in 0 until 9)
                    g.place(m / 3, m % 3)
                } else {
                    // 玩家（O）随便下
                    val empty = (0 until 9).filter { g.board[it] == TicTacToe.EMPTY }
                    if (empty.isEmpty()) break
                    val i = empty[rng.nextInt(empty.size)]
                    g.place(i / 3, i % 3)
                }
            }
            assertEquals("AI 执先手应赢下每一局（第 $round 局）", TicTacToe.X, g.winner)
        }
    }
    @Test
    fun `井字棋存档往返一致`() {
        val g = TicTacToe()
        // X: 0,1,2 一条横线；O: 3,4 陪跑 → X 赢
        g.place(0, 0); g.place(1, 0)
        g.place(0, 1); g.place(1, 1)
        g.place(0, 2)
        assertTrue("应已成局", g.isOver)
        val line = g.winCells
        assertNotNull("赢线应记下来", line)

        val back = TicTacToe()
        assertTrue("读档应成功", back.deserialize(g.serialize()))
        assertEquals(g.serialize(), back.serialize())
        assertEquals("赢线要一起恢复", line!!.toList(), back.winCells!!.toList())
    }
    /** 没赢家的局面也要能往返（winCells 应为 null，不能崩）。 */
    @Test
    fun `井字棋存档往返-未分胜负`() {
        val g = TicTacToe()
        g.place(0, 0); g.place(1, 1)
        val back = TicTacToe()
        assertTrue(back.deserialize(g.serialize()))
        assertEquals(g.serialize(), back.serialize())
        assertEquals("还没赢家", null, back.winCells)
    }
    @Test
    fun `井字棋读档拒绝不合法局面`() {
        val g = TicTacToe()
        // 段数不对（旧格式）
        assertFalse("段数不对要拒绝", g.deserialize("2|0|0|3|111000000"))
        // 盘上 X 有 3 颗，但 px 说只落过 1 手 —— 不可能
        assertFalse(
            "子数与落子数对不上要拒绝",
            g.deserialize("2|0|0|3|1|2|012|345|112112000")
        )
        // 轮次与手数奇偶不符：走 3 手该轮到 O(2)
        assertFalse(
            "轮次奇偶不对要拒绝",
            g.deserialize("1|0|0|3|2|1|01.|3..|112112000")
        )
        // 正常局面要能读
        val ok = TicTacToe()
        ok.place(0, 0); ok.place(1, 1)
        assertTrue("合法的要能读", TicTacToe().deserialize(ok.serialize()))
    }
    /** 终局之后 AI 不能再出招（否则界面会卡在"AI 思考中"永远出不来）。 */
    @Test
    fun `终局后 AI 返回空`() {
        val t = TicTacToe()
        t.place(0, 0); t.place(1, 0); t.place(0, 1); t.place(1, 1); t.place(0, 2)
        assertTrue(t.isOver)
        assertEquals("终局不该再出招", -1, t.aiMove(1, TicTacToe.O))
    }
}
