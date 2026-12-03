package com.qr2017.game

import com.qr2017.game.morris.Morris
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 米字棋规则。
 *
 * 相邻表和三连表是硬编码的常数，**第一组测试就是校验它们自洽** ——
 * 表错了的表现是「视觉上连着、程序说不能走」，玩家一眼看出是 bug，
 * 但单元测试如果只测走子逻辑就永远发现不了。
 */
class MorrisTest {

    // ---------- 棋盘表本身 ----------

    @Test
    fun `相邻关系必须双向对称`() {
        // 真正的对称校验：p 的邻居里含 q ⇔ q 的邻居里含 p
        for (p in 0 until 24) {
            for (q in Morris.ADJ[p]) {
                assertTrue("$p->$q 但 $q 的邻居里没有 $p", Morris.ADJ[q].contains(p))
            }
        }
    }

    @Test
    fun `相邻两点必须同行或同列`() {
        for (p in 0 until 24) {
            val (x1, y1) = Morris.COORD[p]
            for (q in Morris.ADJ[p]) {
                val (x2, y2) = Morris.COORD[q]
                assertTrue(
                    "点 $p($x1,$y1) 与 $q($x2,$y2) 不共线",
                    x1 == x2 || y1 == y2
                )
            }
        }
    }

    @Test
    fun `相邻两点之间不能隔着别的棋盘点`() {
        val pts = Morris.COORD.toSet()
        for (p in 0 until 24) {
            val (x1, y1) = Morris.COORD[p]
            for (q in Morris.ADJ[p]) {
                val (x2, y2) = Morris.COORD[q]
                if (x1 == x2) {
                    val lo = minOf(y1, y2)
                    val hi = maxOf(y1, y2)
                    for (y in lo + 1 until hi) {
                        assertFalse("$p->$q 中间隔着 ($x1,$y) ", (x1 to y) in pts)
                    }
                } else {
                    val lo = minOf(x1, x2)
                    val hi = maxOf(x1, x2)
                    for (x in lo + 1 until hi) {
                        assertFalse("$p->$q 中间隔着 ($x,$y1) ", (x to y1) in pts)
                    }
                }
            }
        }
    }

    @Test
    fun `共有十六条三连且每点属于两条`() {
        assertEquals(16, Morris.MILLS.size)
        for (m in Morris.MILLS) assertEquals(3, m.size)
        val cnt = IntArray(24)
        for (m in Morris.MILLS) for (p in m) cnt[p]++
        // 9 点棋盘上每个点恰好属于 2 条线
        for (p in 0 until 24) assertEquals("点 $p 属于 ${cnt[p]} 条三连", 2, cnt[p])
    }

    @Test
    fun `三连必须共线且等距`() {
        for (m in Morris.MILLS) {
            val pts = m.map { Morris.COORD[it] }
            val sameX = pts.all { it.first == pts[0].first }
            val sameY = pts.all { it.second == pts[0].second }
            assertTrue("三连 $m 不共线", sameX || sameY)
            val d = if (sameX) pts.map { it.second }.sorted() else pts.map { it.first }.sorted()
            assertEquals("三连 $m 不等距", d[1] - d[0], d[2] - d[1])
        }
    }

    // ---------- 开局与摆子 ----------

    @Test
    fun `开局二十四点全空各九子`() {
        val g = Morris()
        assertEquals(24, g.at.count { it == Morris.EMPTY })
        assertEquals(9, g.hand1)
        assertEquals(9, g.hand2)
        assertEquals(Morris.P1, g.turn)
        assertTrue(g.placing)
        assertFalse(g.isOver)
    }

    @Test
    fun `摆子后换手且手牌减一`() {
        val g = Morris()
        assertTrue(g.place(0))
        assertEquals(Morris.P1, g.at[0])
        assertEquals(8, g.hand1)
        assertEquals(Morris.P2, g.turn)
        assertTrue(g.place(3))
        assertEquals(8, g.hand2)
        assertEquals(Morris.P1, g.turn)
    }

    @Test
    fun `占位点不能重复摆子`() {
        val g = Morris()
        assertTrue(g.place(0))
        assertFalse(g.place(0))
        assertEquals(0, g.moves2)
    }

    @Test
    fun `成三进入待吃子状态`() {
        val g = Morris()
        // P1: 0 1 2 连成一条线，P2 走别处
        g.place(0)      // P1
        g.place(3)      // P2
        g.place(1)      // P1
        g.place(4)      // P2
        g.place(2)      // P1 成三
        assertEquals(Morris.P1, g.pending)
        assertEquals(Morris.P1, g.turn)  // 还没换手
    }

    @Test
    fun `有待吃子时不能再摆子`() {
        val g = Morris()
        g.place(0); g.place(3); g.place(1); g.place(4); g.place(2)
        assertEquals(Morris.P1, g.pending)
        assertFalse("待吃子时不该允许继续摆子", g.place(6))
    }

    @Test
    fun `吃子后换手并清空待吃`() {
        val g = Morris()
        g.place(0); g.place(3); g.place(1); g.place(4); g.place(2)
        assertTrue(g.capture(3))
        assertEquals(Morris.EMPTY, g.at[3])
        assertEquals(0, g.pending)
        assertEquals(Morris.P2, g.turn)
    }

    // ---------- 吃子限制 ----------

    @Test
    fun `不能吃对方已成三的子`() {
        // P2 有 3,4,5 一条三连，另有 6 一颗散子；P1 成三待吃
        val g = Morris()
        val cells = CharArray(24) { '0' }
        // P1: 0,1,2  P2: 3,4,5,6
        for (i in listOf(0, 1, 2)) cells[i] = '1'
        for (i in listOf(3, 4, 5, 6)) cells[i] = '2'
        val s = "1|6|5|1|0|3|4|" + String(cells)
        assertTrue(g.deserialize(s))
        val targets = g.captureTargets()
        assertEquals(listOf(6), targets)
        assertFalse("不能吃已经在三连里的子", g.capture(3))
        assertTrue(g.capture(6))
    }

    @Test
    fun `对方全部子都成三时只能吃三连里的`() {
        val g = Morris()
        val cells = CharArray(24) { '0' }
        for (i in listOf(0, 1, 2)) cells[i] = '1'
        for (i in listOf(3, 4, 5)) cells[i] = '2'
        val s = "1|6|6|1|0|3|3|" + String(cells)
        assertTrue(g.deserialize(s))
        assertEquals(3, g.captureTargets().size)
        assertTrue(g.capture(4))
    }

    // ---------- 走子与飞子 ----------

    @Test
    fun `走子只能走到相邻空点`() {
        // 必须是**走子阶段**（手牌为 0）才能走子，否则 move 一律被拒。
        // 同时子数要 ≥ 4，否则触发飞子（三子可飞，相邻限制就不成立了）。
        val g = Morris()
        val cells = CharArray(24) { '0' }
        for (i in listOf(0, 1, 2, 4, 5)) cells[i] = '1'
        for (i in listOf(9, 10, 11, 12, 13)) cells[i] = '2'
        val s = "1|0|0|0|0|3|3|" + String(cells)
        assertTrue(g.deserialize(s))
        assertFalse("摆子阶段不该能走子", g.placing)
        assertFalse("三子才能飞，五子不该能飞", g.canFly(Morris.P1))
        // 14 与 2 相邻（ADJ[2] = 1,14）→ 合法
        assertTrue(g.move(2, 14))
        assertEquals(Morris.P1, g.at[14])
        // 23 与 2 不相邻，且此刻已换手，双重理由都该失败
        assertFalse(g.move(14, 23))
    }

    @Test
    fun `只剩三子时可以飞到任意空点`() {
        val g = Morris()
        val cells = CharArray(24) { '0' }
        // P1 三子、P2 三子，手牌都为 0 → 走子阶段
        for (i in listOf(0, 3, 6)) cells[i] = '1'
        for (i in listOf(21, 22, 23)) cells[i] = '2'
        val s = "1|0|0|0|0|5|5|" + String(cells)
        assertTrue(g.deserialize(s))
        assertTrue(g.canFly(Morris.P1))
        // 0 号点飞到一个明显不相邻的点
        assertTrue(g.move(0, 20))
        assertEquals(Morris.P1, g.at[20])
    }

    @Test
    fun `摆子阶段不能走子`() {
        val g = Morris()
        g.place(0)
        assertFalse(g.move(0, 1))
    }

    // ---------- 终局 ----------

    @Test
    fun `子数不足三判负`() {
        // 关键：**手牌必须为 0**。total() 是「盘上子 + 手里未摆的子」，
        // 手里还有 7 颗就永远凑不出「不足三」。
        val cells = CharArray(24) { '0' }
        for (i in listOf(0, 1, 2, 3)) cells[i] = '1'
        for (i in listOf(9, 10)) cells[i] = '2'
        val g = Morris()
        assertTrue(g.deserialize("1|0|0|1|0|4|2|" + String(cells)))
        assertEquals("P2 盘上只有 2 颗", 2, g.total(Morris.P2))
        assertTrue(g.capture(9))
        assertEquals("P2 只剩 1 颗，应判负", Morris.P1, g.winner)
    }

    // ---------- 存档 ----------

    @Test
    fun `存档读档往返一致`() {
        val g = Morris()
        g.place(0); g.place(3); g.place(1); g.place(4); g.place(2)
        val s = g.serialize()
        val h = Morris()
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
    }

    @Test
    fun `非法存档一律拒绝`() {
        val g = Morris()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|2|3"))
        // 盘上子 + 手牌超过 9 → 不可能出现
        val ten = "1".repeat(10) + "0".repeat(14)
        assertFalse("10 颗 + 0 手牌超过上限", g.deserialize("1|0|0|0|0|0|0|$ten"))
        // 盘面长度不对
        assertFalse(g.deserialize("1|0|0|0|0|0|0|1010"))
    }

    @Test
    fun `吃过子的存档还能读回来`() {
        // 回归：以前校验写的是「盘上 + 手牌 == 9」，吃子之后总数永远小于 9，
        // 存盘读不回来 → 玩家吃子后退出再进，棋局被重置。
        val g = Morris()
        val cells = CharArray(24) { '0' }
        for (i in listOf(0, 1, 2)) cells[i] = '1'
        for (i in listOf(3, 4, 5, 6)) cells[i] = '2'
        assertTrue(g.deserialize("1|0|0|1|0|3|3|" + String(cells)))
        assertTrue(g.capture(6))
        val saved = g.serialize()
        assertEquals("吃子后 P2 只剩 3 颗", 3, g.at.count { it == Morris.P2 })
        val h = Morris()
        assertTrue("吃子后的存档必须能读回", h.deserialize(saved))
        assertEquals(saved, h.serialize())
    }

    // ---------- AI ----------

    @Test
    fun `AI 不改变棋盘状态`() {
        val g = Morris()
        g.place(0); g.place(3); g.place(1); g.place(4)
        val before = g.serialize()
        for (lv in 0..2) {
            val mv = g.aiMove(lv, g.turn)
            assertNotNull("level=$lv 没有返回着法", mv)
            assertEquals("level=$lv 改变了棋盘", before, g.serialize())
        }
    }

    @Test
    fun `AI 返回的着法一定是合法的`() {
        val g = Morris()
        g.place(0); g.place(3); g.place(1); g.place(4)
        repeat(6) {
            val who = g.turn
            val mv = g.aiMove(1, who) ?: return
            val ok = when (mv[0]) {
                Morris.PLACE -> g.at[mv[1]] == Morris.EMPTY
                Morris.CAPTURE -> mv[1] in g.captureTargets()
                else -> g.at[mv[0]] == who && g.at[mv[1]] == Morris.EMPTY &&
                    (g.canFly(who) || mv[1] in Morris.ADJ[mv[0]])
            }
            assertTrue("AI 走了非法着法 ${mv.toList()}", ok)
            when (mv[0]) {
                Morris.PLACE -> g.place(mv[1])
                Morris.CAPTURE -> g.capture(mv[1])
                else -> g.move(mv[0], mv[1])
            }
        }
    }

    @Test
    fun `AI 会优先吃掉能破对方二连的子`() {
        val g = Morris()
        // P1 待吃；P2 在 3,4（差 5 就成三），另一颗在 6 无关
        val cells = CharArray(24) { '0' }
        for (i in listOf(0, 1, 2)) cells[i] = '1'
        for (i in listOf(3, 4, 6)) cells[i] = '2'
        assertTrue(g.deserialize("1|6|6|1|0|3|3|" + String(cells)))
        val mv = g.aiMove(2, Morris.P1)
        assertNotNull(mv)
        assertEquals(Morris.CAPTURE, mv!![0])
        assertTrue("应吃 3 或 4，实际吃 ${mv[1]}", mv[1] == 3 || mv[1] == 4)
    }
}
