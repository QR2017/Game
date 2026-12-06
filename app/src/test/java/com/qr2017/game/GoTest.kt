package com.qr2017.game

import com.qr2017.game.go.Go
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 迷你围棋规则。
 *
 * 围棋的坑集中在四处：**气算错、提子漏提、自杀没拦住、打劫没禁**。
 * 这四条各自单独测，再加一组「连片大块」的测试。
 */
class GoTest {

    private fun filled(size: Int, cells: CharArray): Go {
        val g = Go(size)
        assertTrue(g.deserialize("1|-1|0|0|0|0|0|" + String(cells)))
        return g
    }

    // ---------- 气 ----------

    @Test
    fun `单子在中央有四口气`() {
        val g = Go(9)
        g.play(4, 4)
        // play 后换手，但棋盘上还是黑子
        assertEquals(4, g.liberties(4, 4))
    }

    @Test
    fun `单子在角上只有两口气`() {
        val g = Go(9)
        g.play(0, 0)
        assertEquals(2, g.liberties(0, 0))
    }

    @Test
    fun `单子在边上有三口气`() {
        val g = Go(9)
        g.play(0, 4)
        assertEquals(3, g.liberties(0, 4))
    }

    @Test
    fun `连成一片时气要合并去重`() {
        val g = Go(9)
        g.play(4, 4)   // 黑
        g.play(0, 0)   // 白（占位，避免白连下）
        g.play(4, 5)   // 黑
        // 两颗黑子连成一块：气 = 周围空点，去重后 6 个
        assertEquals(6, g.liberties(4, 4))
        assertEquals(6, g.liberties(4, 5))
    }

    // ---------- 提子 ----------

    @Test
    fun `提掉对方唯一一口气的子`() {
        val g = Go(9)
        // 白子在 (0,0)，黑子围住 (1,0) 和 (0,1)，最后一手填满
        g.play(1, 0)   // 黑
        g.play(0, 0)   // 白
        g.play(0, 1)   // 黑 → 白只剩 0 气？不，(0,0) 的邻点是 (0,1),(1,0) 都已占
        // 白应已被提
        assertEquals(Go.EMPTY, g.at(0, 0))
        assertEquals(1, g.capturedByBlack)
    }

    @Test
    fun `一次可以提掉整块`() {
        val g = Go(9)
        // 白两颗在 (0,0),(0,1)，黑围住 (1,0),(1,1),(0,2)
        g.play(1, 0)   // 黑
        g.play(0, 0)   // 白
        g.play(1, 1)   // 黑
        g.play(0, 1)   // 白
        g.play(0, 2)   // 黑 → 白两块只剩合并的一块，气为 0 → 全提
        assertEquals(Go.EMPTY, g.at(0, 0))
        assertEquals(Go.EMPTY, g.at(0, 1))
        assertEquals(2, g.capturedByBlack)
    }

    @Test
    fun `提子后对方的气不会被误算`() {
        val g = Go(9)
        g.play(1, 0); g.play(0, 0); g.play(0, 1)
        // 白已提走，(0,0) 是空点
        assertEquals(Go.EMPTY, g.at(0, 0))
        // 黑子 (0,1) 的气应包含 (0,0)
        assertEquals(3, g.liberties(0, 1))
    }

    // ---------- 自杀 ----------

    @Test
    fun `不能自杀`() {
        val g = Go(9)
        // 黑把 (0,0) 的邻点全占，白此时下 (0,0) 是自杀
        g.play(0, 0)   // 黑占角
        g.play(5, 5)   // 白随便走
        g.play(0, 1)   // 黑
        g.play(5, 6)   // 白
        g.play(1, 0)   // 黑 —— 现在 (0,0) 周围是黑子，(0,0) 上是黑子
        // 上面 (0,0) 已经有黑子，所以白不能下。换个更干净的构造：
        val h = filled(9, "0".repeat(81).toCharArray())
        // 构造：白子在 (0,0) 周围被黑占满，只留 (0,0) 空
        // 手写盘：黑 (0,1),(1,0)，白 (0,0) 已不存在 → 这是白下 (0,0) 自杀
        val s = CharArray(81) { '0' }
        s[1] = '1'    // (0,1) 黑
        s[9] = '1'    // (1,0) 黑
        val g2 = filled(9, s)
        // 轮到白（serialize 里 turn=1，改成 2）
        assertTrue(g2.deserialize("2|-1|0|0|0|0|0|" + String(s)))
        assertFalse("白下 (0,0) 是自杀，应被拒绝", g2.play(0, 0))
        assertEquals(Go.EMPTY, g2.at(0, 0))
    }

    @Test
    fun `能提子时不算自杀`() {
        // 白 (0,0) 只有一口气就是 (0,0) 旁边那个点；黑下那里能提白
        val s = CharArray(81) { '0' }
        s[0] = '2'    // (0,0) 白
        s[1 + 9] = '0'
        s[1] = '1'    // (0,1) 黑
        s[9] = '1'    // (1,0) 黑
        // 白 (0,0) 现在 0 气 —— 这个局面本身非法，但用来测「提子不算自杀」
        val g = filled(9, s)
        // 换个合法思路：黑下最后一点提白
        val s2 = CharArray(81) { '0' }
        s2[0] = '2'   // 白 (0,0)
        s2[10] = '0'
        s2[1] = '1'   // 黑 (0,1)
        val g2 = filled(9, s2)
        assertTrue(g2.deserialize("1|-1|0|0|0|0|0|" + String(s2)))
        // 黑下 (1,0) 提掉白 (0,0)
        assertTrue(g2.play(1, 0))
        assertEquals(Go.EMPTY, g2.at(0, 0))
        assertEquals(1, g2.capturedByBlack)
    }

    // ---------- 打劫 ----------

    @Test
    fun `打劫点记录下来`() {
        // 真正的劫形（9 路左上角）：
        //   行1: . 黑 白
        //   行2: 黑 白 .
        //   行3: . 黑 白
        // 黑下 (1,2) 提白 (1,1) 一子，黑 (1,2) 自身是一颗孤子 → 设劫点 (1,1)
        //
        // ⚠ 注意：黑必须真的**只有一颗子在那一块**才算劫。
        // 早先的测试局面里黑 (1,0) 连片 3 颗，groupSizeAt != 1，本来就不该设劫。
        val s = CharArray(81) { '0' }
        s[1] = '1'    // (0,1) 黑
        s[2] = '2'    // (0,2) 白
        s[9] = '1'    // (1,0) 黑
        s[10] = '2'   // (1,1) 白 —— 要被提的那颗
        s[12] = '2'   // (1,3) 白
        s[19] = '1'   // (2,1) 黑
        s[20] = '2'   // (2,2) 白
        val g = filled(9, s)
        assertTrue(g.play(1, 2))
        assertEquals(1, g.capturedByBlack)
        assertEquals("应记下打劫点 (1,1) = 10", 10, g.koPoint)
        // 白立刻在 (1,1) 提回，应被拒绝
        assertFalse("打劫禁止立即回提", g.play(1, 1))
    }

    @Test
    fun `pass 清掉打劫点`() {
        val s = CharArray(81) { '0' }
        s[1] = '1'; s[2] = '2'; s[9] = '1'; s[10] = '2'
        s[12] = '2'; s[19] = '1'; s[20] = '2'
        val g = filled(9, s)
        g.play(1, 2)
        assertEquals(10, g.koPoint)
        // 轮到白，虚手 → 劫点必须清掉
        g.pass()
        assertEquals(-1, g.koPoint)
    }

    // ---------- 终局与计分 ----------

    @Test
    fun `两次 pass 结束对局`() {
        val g = Go(9)
        g.play(4, 4)
        g.pass()
        assertFalse(g.isOver)
        g.pass()
        assertTrue(g.isOver)
    }

    @Test
    fun `数子法算空地被单方围住才算`() {
        // 3×3 盘：黑围住中间一格
        val g = Go(3)
        // 黑下 (0,1),(1,0),(1,2),(2,1)，中间 (1,1) 是黑围空
        g.play(0, 1)
        g.play(0, 0)   // 白
        g.play(1, 0)
        g.play(0, 2)   // 白
        g.play(1, 2)
        g.play(2, 0)   // 白
        g.play(2, 1)
        // 此时 (1,1) 周围全是黑
        val (b, w) = g.score()
        // 黑子 4 + 围空 1 = 5；白子 3 + 贴目(9 路 5.5)
        assertTrue("黑分应含围空", b >= 5.0)
        assertTrue("白分含贴目", w >= 3.0)
    }

    @Test
    fun `双方都围住的空地不算任何一方`() {
        // 用 5×5，中间留一片两人都能到的空
        val g = Go(5)
        val s = CharArray(25) { '0' }
        // 左边黑一列、右边白一列，中间空着
        for (r in 0 until 5) { s[r * 5 + 0] = '1'; s[r * 5 + 4] = '2' }
        val h = filled(5, s)
        assertTrue(h.deserialize("1|-1|0|0|0|0|0|" + String(s)))
        val (b, w) = h.score()
        // 中间 3 列都被双方夹着，不算任何一方
        assertEquals(5.0, b, 0.001)   // 只有 5 颗黑子
        assertEquals(5.0 + Go.komi(5), w, 0.001)
    }

    @Test
    fun `认输直接判对方赢`() {
        val g = Go(9)
        g.resign(Go.BLACK)
        assertEquals(Go.WHITE, g.winner)
        assertTrue(g.isOver)
    }

    // ---------- 界面辅助 ----------

    @Test
    fun `canPlay 不改变盘面`() {
        val g = Go(9)
        g.play(4, 4)
        val before = g.serialize()
        for (r in 0 until 9) for (c in 0 until 9) g.canPlay(r, c)
        assertEquals(before, g.serialize())
    }

    @Test
    fun `legalPoints 不改变盘面`() {
        val g = Go(9)
        g.play(4, 4); g.play(4, 5)
        val before = g.serialize()
        val pts = g.legalPoints(g.turn)
        assertTrue("应有大量合法点", pts.size > 70)
        assertEquals(before, g.serialize())
    }

    @Test
    fun `AI 不改变盘面`() {
        val g = Go(9)
        g.play(4, 4); g.play(4, 5)
        val before = g.serialize()
        for (lv in 0..2) {
            g.aiMove(lv, g.turn)
            assertEquals("level=$lv 改变了盘面", before, g.serialize())
        }
    }

    @Test
    fun `AI 返回的点一定合法`() {
        val g = Go(9)
        repeat(8) {
            if (g.isOver) return
            val idx = g.aiMove(1, g.turn)
            if (idx < 0) return
            val r = idx / 9
            val c = idx % 9
            assertTrue("AI 选了非法点 ($r,$c)", g.canPlay(r, c))
            g.play(r, c)
        }
    }

    @Test
    fun `AI 会提掉对方只剩一气的子`() {
        val s = CharArray(81) { '0' }
        s[0] = '2'    // 白 (0,0) 只剩 (1,0) 一口气
        s[1] = '1'    // 黑 (0,1)
        val g = filled(9, s)
        assertTrue(g.deserialize("1|-1|0|0|0|0|0|" + String(s)))
        val idx = g.aiMove(1, Go.BLACK)
        assertEquals("应下 (1,0) 提子", 9, idx)
    }

    // ---------- 存档 ----------

    @Test
    fun `存档读档往返一致`() {
        val g = Go(9)
        g.play(4, 4); g.play(4, 5); g.play(3, 3)
        val s = g.serialize()
        val h = Go(9)
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
    }

    @Test
    fun `非法存档被拒绝`() {
        val g = Go(9)
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|-1|0|0|0|0|0"))
        // 盘面长度不对
        assertFalse(g.deserialize("1|-1|0|0|0|0|0|010"))
    }

    @Test
    fun `13 路棋盘尺寸正确`() {
        val g = Go(13)
        assertEquals(169, g.board.size)
        g.play(6, 6)
        assertEquals(4, g.liberties(6, 6))
    }

    // ---------- 19 路标准盘 ----------

    @Test
    fun `19 路棋盘尺寸与贴目正确`() {
        val g = Go(19)
        assertEquals(361, g.board.size)
        // 天元（10,10 为 0-based）在中央，四口气
        g.play(9, 9)
        assertEquals(4, g.liberties(9, 9))
        // 角上仍是两气 —— 尺寸变大不该改变角落的气数
        val h = Go(19)
        h.play(0, 0)
        assertEquals(2, h.liberties(0, 0))
        // 9 路贴 5.5，13 路以上贴 6.5
        assertEquals(5.5, Go.komi(9), 0.001)
        assertEquals(6.5, Go.komi(13), 0.001)
        assertEquals(6.5, Go.komi(19), 0.001)
    }

    /** 19 路的存档长度是 361，读进 9 路盘必须被拒（反之亦然）。 */
    @Test
    fun `19 路与 9 路存档互不兼容`() {
        val big = Go(19)
        big.play(9, 9)
        val saved = big.serialize()

        assertTrue("19 路应能读回自己的存档", Go(19).deserialize(saved))
        assertFalse("9 路不该读进 361 格的存档", Go(9).deserialize(saved))
        assertFalse("13 路不该读进 361 格的存档", Go(13).deserialize(saved))
    }

    /**
     * 19 路盘上 AI 必须**秒回**。
     *
     * `aiMove` 对每个合法点做一次 `evaluatePoint`，19 路有 361 个点 ——
     * 若哪天真加了「每个点再模拟一遍提子」的重逻辑，这一条会先红。
     */
    @Test
    fun `19 路 AI 思考不超时`() {
        val g = Go(19)
        for (lv in 0..2) {
            val t = System.currentTimeMillis()
            val p = g.aiMove(lv, Go.BLACK)
            val cost = System.currentTimeMillis() - t
            assertTrue("19 路 lv$lv 应给出落点，实际 $p", p >= 0)
            assertTrue("19 路 lv$lv 思考 ${cost}ms 过久", cost < 2000)
            assertTrue("落点必须在盘内，实际 $p", p in 0 until 361)
        }
    }
}
