package com.qr2017.game

import com.qr2017.game.dots.Dots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 点格棋规则。
 *
 * 最容易错的不是画线，而是**吃格后不换手**和**连锁吃格**。
 * 这两条错了，游戏就成了「轮流画线、格子白送」。
 */
class DotsTest {

    @Test
    fun `开局线数正确`() {
        val g = Dots(4, 4)
        // 横线 (r+1)*c = 5*4 = 20，竖线 r*(c+1) = 4*5 = 20
        assertEquals(20, g.h.size)
        assertEquals(20, g.v.size)
        assertEquals(16, g.box.size)
        assertTrue(g.h.none { it })
        assertTrue(g.v.none { it })
        assertEquals(Dots.P1, g.turn)
        assertEquals(40, g.legalMoves().size)
    }

    @Test
    fun `没吃到格子就换手`() {
        val g = Dots(2, 2)
        assertEquals(0, g.drawH(0, 0))
        assertEquals(Dots.P2, g.turn)
        assertEquals(1, g.lines1)
        assertEquals(0, g.lines2)
    }

    @Test
    fun `围满一格得该格且不换手`() {
        val g = Dots(1, 1)
        // 上、左、右三条边
        assertEquals(0, g.drawH(0, 0))   // P1 上
        assertEquals(0, g.drawV(0, 0))   // P2 左
        assertEquals(0, g.drawH(1, 0))   // P1 下
        // P2 画右边 → 围成，格子归 P2，且不换手
        assertEquals(1, g.drawV(0, 1))
        assertEquals(Dots.P2, g.box[0])
        assertEquals("吃到格子不该换手", Dots.P2, g.turn)
        assertEquals(1, g.score2)
        assertEquals(0, g.score1)
    }

    @Test
    fun `一条线可同时围成两格`() {
        // 2×1 竖排两格共用中间那条横线 h(1,0)。
        // 把其它 6 条边都画上，最后画中间这条 → **一手吃两格**。
        //
        // 早先的测试用 1×2，两格并不共用同一条线（左格靠 h(1,0)、右格靠 h(1,1)），
        // 那条断言永远不可能成立 —— 是测试本身错了，不是规则错了。
        val g = Dots(2, 1)
        g.drawH(0, 0)   // 上边
        g.drawV(0, 0)   // 左上
        g.drawV(0, 1)   // 右上
        g.drawH(2, 0)   // 下边
        g.drawV(1, 0)   // 左下
        g.drawV(1, 1)   // 右下
        assertFalse("两格都还差中间那条", g.boxComplete(0, 0))
        assertFalse(g.boxComplete(1, 0))

        val who = g.turn
        val gained = g.drawH(1, 0)
        assertEquals("一手应吃两格", 2, gained)
        assertEquals(who, g.box[0])
        assertEquals(who, g.box[1])
        assertEquals(2, if (who == Dots.P1) g.score1 else g.score2)
        // 吃格不换手
        assertEquals(who, g.turn)
    }

    @Test
    fun `同一格不能重复计分`() {
        val g = Dots(1, 1)
        g.drawH(0, 0)
        g.drawV(0, 0)
        g.drawH(1, 0)
        g.drawV(0, 1)
        assertEquals(1, g.score2)
        // 全部格已归，游戏应结束
        assertTrue(g.allTaken)
    }

    @Test
    fun `重复画同一条线被拒绝`() {
        val g = Dots(2, 2)
        assertEquals(0, g.drawH(0, 0))
        assertEquals(-1, g.drawH(0, 0))
        assertEquals(-1, g.drawV(5, 5))   // 越界
        assertEquals(-1, g.drawH(-1, 0))
    }

    @Test
    fun `终局按格数判胜负`() {
        val g = Dots(1, 2)
        // P1 拿两格
        g.drawH(0, 0)   // P1
        g.drawH(0, 1)   // P2
        g.drawH(1, 0)   // P1
        g.drawH(1, 1)   // P2
        g.drawV(0, 0)   // P1
        g.drawV(0, 2)   // P2
        g.drawV(0, 1)   // P1 → 补齐两格，P1 得 2 格
        assertTrue(g.allTaken)
        assertEquals(Dots.P1, g.winner)
        assertEquals(2, g.score1)
        assertEquals(0, g.score2)
    }

    @Test
    fun `gainOf 不改变盘面`() {
        val g = Dots(2, 2)
        g.drawH(0, 0); g.drawH(1, 0); g.drawV(0, 0)
        val before = g.serialize()
        for (mv in g.legalMoves()) g.gainOf(mv)
        assertEquals(before, g.serialize())
    }

    @Test
    fun `givesAway 不改变盘面`() {
        val g = Dots(2, 2)
        g.drawH(0, 0); g.drawH(1, 0); g.drawV(0, 0)
        val before = g.serialize()
        for (mv in g.legalMoves()) g.givesAway(mv)
        assertEquals(before, g.serialize())
    }

    @Test
    fun `givesAway 能识别送出格子的线`() {
        // 差一条边会给对方送格：画它会让某格变成 3 边
        val h2 = Dots(1, 1)
        h2.drawH(0, 0)   // 1 边
        h2.drawV(0, 0)   // 2 边
        // 现在画下边 → 变成 3 边，等于送给对方
        assertTrue(h2.givesAway(intArrayOf(1, 1, 0)))
    }

    @Test
    fun `AI 不改变盘面`() {
        val g = Dots(3, 3)
        g.drawH(0, 0); g.drawV(0, 0)
        val before = g.serialize()
        for (lv in 0..2) {
            val mv = g.aiMove(lv, g.turn)
            assertNotNull("level=$lv", mv)
            assertEquals("level=$lv 改变了盘面", before, g.serialize())
        }
    }

    @Test
    fun `AI 能吃格时一定吃`() {
        val g = Dots(1, 1)
        // 差最后一条边，轮到 P1
        g.drawH(0, 0)   // P1
        g.drawV(0, 0)   // P2
        g.drawH(1, 0)   // P1 → 又轮到 P2
        // P2 该吃：画右边
        val mv = g.aiMove(1, Dots.P2)
        assertNotNull(mv)
        assertTrue("应选能围成格子的线 ${mv!!.toList()}", g.gainOf(mv) > 0)
    }

    @Test
    fun `AI 返回的着法都合法`() {
        val g = Dots(3, 3)
        repeat(10) {
            if (g.isOver) return
            val mv = g.aiMove(1, g.turn) ?: return
            val gained = if (mv[0] == 1) g.drawH(mv[1], mv[2]) else g.drawV(mv[1], mv[2])
            assertTrue("AI 画了非法线 ${mv.toList()}", gained >= 0)
        }
    }

    @Test
    fun `存档读档往返一致`() {
        val g = Dots(2, 2)
        g.drawH(0, 0); g.drawV(0, 0); g.drawH(1, 0); g.drawV(0, 1)
        val s = g.serialize()
        val h = Dots(2, 2)
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
    }

    @Test
    fun `非法存档被拒绝`() {
        val g = Dots(2, 2)
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|0|0"))
        // 长度对不上
        assertFalse(g.deserialize("1|0|0|0|0|0|111|" + "0".repeat(12) + "|" + "0".repeat(4)))
    }

    @Test
    fun `格数统计和盘面一致`() {
        val g = Dots(1, 1)
        g.drawH(0, 0); g.drawV(0, 0); g.drawH(1, 0); g.drawV(0, 1)
        val c1 = g.box.count { it == Dots.P1 }
        val c2 = g.box.count { it == Dots.P2 }
        assertEquals(c1, g.score1)
        assertEquals(c2, g.score2)
    }
}
