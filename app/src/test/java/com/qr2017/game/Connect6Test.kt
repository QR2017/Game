package com.qr2017.game

import com.qr2017.game.connect6.Connect6
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 六子棋的规则层。
 *
 * 纯 Kotlin，不碰 Android，所以能在 JVM 单测里直接跑。
 * 编译在 CI 上做（容器 1 核，本地跑 Gradle 会 OOM 打挂网关）。
 *
 * 这些用例刻意只依赖**规则层公开接口**，不动 View —— View 在 JVM 单测里
 * 实例化不了（`Canvas`/`Paint` 都要 Android 运行时），碰了就是白费。
 */
class Connect6Test {
    @Test
    fun `六子棋黑先只落一子`() {
        val g = Connect6()
        assertEquals("开局轮到黑", Connect6.BLACK, g.turn)
        assertEquals("首手只落一颗", 1, g.stonesLeft)
        assertTrue(g.place(9, 9))
        assertEquals("落完该换白", Connect6.WHITE, g.turn)
        assertEquals("之后每回合两颗", 2, g.stonesLeft)
    }
    @Test
    fun `六子棋一回合两颗不换手`() {
        val g = Connect6()
        assertTrue(g.place(9, 9))          // 黑 1/1 → 换白
        assertTrue(g.place(0, 0))          // 白 1/2
        assertEquals("白还有一颗", 1, g.stonesLeft)
        assertEquals("还是白的回合", Connect6.WHITE, g.turn)
        assertTrue("白应该还能下", g.isMyTurnSeat(1))
        assertFalse("黑这时候不该能下", g.isMyTurnSeat(0))
        assertTrue(g.place(0, 1))          // 白 2/2 → 换黑
        assertEquals("白落满两颗换黑", Connect6.BLACK, g.turn)
        assertEquals(2, g.stonesLeft)
    }
    @Test
    fun `六子棋连成六子判胜`() {
        val g = Connect6()
        for (c in 0..4) g.board[5 * g.size + c] = Connect6.BLACK
        assertTrue(g.place(5, 5))
        assertEquals(Connect6.BLACK, g.winner)
        assertTrue(g.isOver)
        assertEquals("终局后配额清零", 0, g.stonesLeft)
    }
    /** 五子棋里五连就赢，这里五连**不算** —— 差一个就是差一个。 */
    @Test
    fun `六子棋五连不算赢`() {
        val g = Connect6()
        for (c in 0..3) g.board[5 * g.size + c] = Connect6.BLACK
        assertTrue(g.place(5, 4))
        assertEquals("五连不该判胜", 0, g.winner)
        assertFalse(g.isOver)
    }
    /** 四个方向都要能判胜，不能只测横的。 */
    @Test
    fun `六子棋斜向连六也判胜`() {
        val g = Connect6()
        assertTrue(g.place(0, 0))      // 黑 1 颗 → 换白
        assertTrue(g.place(3, 3))
        assertTrue(g.place(4, 4))
        assertTrue(g.place(1, 0))      // 黑 2、3
        assertTrue(g.place(2, 0))
        assertTrue(g.place(5, 5))
        assertTrue(g.place(6, 6))
        assertTrue(g.place(0, 1))      // 黑 4、5
        assertTrue(g.place(0, 2))
        assertTrue(g.place(7, 7))      // 白 5 连
        assertEquals("白已五连", 5, g.countRun(7, 7, Connect6.WHITE))
        assertTrue("白应能斜向补到六连", g.place(8, 8))
        assertEquals(Connect6.WHITE, g.winner)
    }
    @Test
    fun `六子棋占位和越界都拒绝`() {
        val g = Connect6()
        assertTrue(g.place(0, 0))
        assertFalse("占位不能下", g.place(0, 0))
        assertFalse("负数越界", g.place(-1, 0))
        assertFalse("上界越界", g.place(0, g.size))
    }
    @Test
    fun `六子棋存档往返`() {
        val g = Connect6()
        g.place(9, 9)
        g.place(0, 0)
        val h = Connect6()
        assertTrue(h.deserialize(g.serialize()))
        assertEquals(g.turn, h.turn)
        assertEquals(g.stonesLeft, h.stonesLeft)
        assertEquals(g.placed, h.placed)
        for (i in g.board.indices) assertEquals("格 $i", g.board[i], h.board[i])
    }
    @Test
    fun `六子棋存档拒绝坏数据`() {
        val g = Connect6()
        assertFalse("段数不对", g.deserialize("1|2|3"))
        assertFalse("尺寸不对", g.deserialize("15|1|2|0|0|1|0|" + "0".repeat(225)))
        assertFalse("格子串长度不对", g.deserialize("19|1|2|0|0|1|0|01"))
        // 声明白 2 颗，实际一颗都没有 —— 计数对不上必须拒绝
        assertFalse("子数对不上", g.deserialize("19|1|2|0|0|1|2|" + "0".repeat(360) + "1"))
    }
    @Test
    fun `六子棋 AI 会堵对手的六连`() {
        val g = Connect6()
        // 黑 1 + 2 + 2 = 5 颗，散在四角
        assertTrue(g.place(0, 0))
        assertTrue(g.place(5, 1))
        assertTrue(g.place(5, 2))
        assertTrue(g.place(10, 0))
        assertTrue(g.place(12, 0))
        assertTrue(g.place(5, 3))
        assertTrue(g.place(5, 4))
        assertTrue(g.place(0, 18))
        assertTrue(g.place(12, 18))
        assertTrue(g.place(5, 5))
        assertTrue(g.place(15, 15))
        assertEquals("轮到黑", Connect6.BLACK, g.turn)
        assertEquals("白已五连", 5, g.countRun(5, 3, Connect6.WHITE))

        val m = g.aiMove(2, Connect6.BLACK)
        assertTrue("AI 该堵在 (5,0) 或 (5,6)，实际 $m", m == 5 * 19 + 0 || m == 5 * 19 + 6)
    }
    @Test
    fun `六子棋 AI 会直接连六取胜`() {
        val g = Connect6()
        assertTrue(g.place(5, 0))
        assertTrue(g.place(0, 0))
        assertTrue(g.place(0, 1))
        assertTrue(g.place(5, 1))
        assertTrue(g.place(5, 2))
        assertTrue(g.place(0, 2))
        assertTrue(g.place(0, 3))
        assertTrue(g.place(5, 3))
        assertTrue(g.place(5, 4))
        assertTrue(g.place(15, 0))
        assertTrue(g.place(15, 1))
        assertEquals("轮到黑", Connect6.BLACK, g.turn)

        val m = g.aiMove(0, Connect6.BLACK)
        assertEquals("能连六就一定要连", 5 * 19 + 5, m)
    }
}