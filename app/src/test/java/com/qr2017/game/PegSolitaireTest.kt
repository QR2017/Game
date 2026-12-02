package com.qr2017.game

import com.qr2017.game.solitaire.PegSolitaire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 独立钻石规则测试。
 *
 * 重点钉三件事：
 * 1. 盘面是 33 孔（十字形）—— 画错一格整局作废；
 * 2. 「必须跳过一枚子」这条不能漏 —— 漏了就能空跳，31 步定数不成立；
 * 3. 31 步定数本身 —— 每步只掉一枚，32 枚到 1 枚必然是 31 步。
 */
class PegSolitaireTest {

    private fun idx(r: Int, c: Int) = r * PegSolitaire.SIZE + c

    /**
     * 离线求解器（`tools/` 外的临时 DFS）搜出的 31 步完美解。
     * 搜完逐歩回放校验过：每歩合法、最后剩一枚、且正好在正中心。
     * 钉在测试里是因为「31 步定数」和「完美可达」都得有机器证据，不能靠口头。
     */
    private val PERFECT_SOLUTION =
        "1,3>3,3;2,1>2,3;0,2>2,2;0,4>0,2;2,3>2,1;2,0>2,2;2,4>0,4;2,6>2,4;" +
            "3,2>1,2;0,2>2,2;3,0>3,2;3,2>1,2;3,4>1,4;0,4>2,4;3,6>3,4;3,4>1,4;" +
            "5,2>3,2;4,0>4,2;4,2>2,2;1,2>3,2;3,2>3,4;4,4>2,4;1,4>3,4;4,6>4,4;" +
            "4,3>4,5;6,4>4,4;3,4>5,4;6,2>6,4;6,4>4,4;4,5>4,3;5,3>3,3"

    @Test
    fun `盘面是 33 孔十字`() {
        assertEquals(33, PegSolitaire.HOLE_COUNT)

        // 四角各 2×2 共 16 格必须不是孔
        for (r in 0..1) for (c in 0..1) assertFalse("($r,$c)", PegSolitaire.HOLES[idx(r, c)])
        for (r in 0..1) for (c in 5..6) assertFalse("($r,$c)", PegSolitaire.HOLES[idx(r, c)])
        for (r in 5..6) for (c in 0..1) assertFalse("($r,$c)", PegSolitaire.HOLES[idx(r, c)])
        for (r in 5..6) for (c in 5..6) assertFalse("($r,$c)", PegSolitaire.HOLES[idx(r, c)])

        // 中间三行 / 中间三列必须都是孔
        for (r in 2..4) for (c in 0..6) assertTrue("($r,$c)", PegSolitaire.HOLES[idx(r, c)])
        for (c in 2..4) for (r in 0..6) assertTrue("($r,$c)", PegSolitaire.HOLES[idx(r, c)])
    }

    @Test
    fun `开局中心空其余全满`() {
        val g = PegSolitaire()
        assertFalse(g.at(PegSolitaire.CENTER))
        assertEquals(32, g.pegsLeft())
        assertEquals(0, g.moves)
        assertFalse(g.isSolved())
        assertFalse(g.isPerfect())
    }

    @Test
    fun `能跳`() {
        val g = PegSolitaire()
        // 中心空，从 (3,1) 跳过 (3,2) 到中心
        assertTrue(g.canMove(idx(3, 1), idx(3, 3)))
        assertTrue(g.move(idx(3, 1), idx(3, 3)))
        assertEquals(1, g.moves)
        assertEquals(31, g.pegsLeft())
        assertFalse(g.at(idx(3, 1)))
        assertFalse(g.at(idx(3, 2)))
        assertTrue(g.at(idx(3, 3)))
    }

    @Test
    fun `中间没子不能跳`() {
        val g = PegSolitaire()
        // 先把中间那枚子吃掉：(0,2) 跳过 (0,3) 落到 (0,4) —— 但 (0,4) 有子，非法
        assertFalse(g.canMove(idx(0, 2), idx(0, 4)))
        // 现在真的清空 (0,3)：从 (2,3) 跳过 (1,3) 落到 (0,3)，合法
        assertTrue(g.move(idx(2, 3), idx(0, 3)))
        assertFalse(g.at(idx(1, 3)))
        // (0,2) 到 (0,4) 之间隔的 (0,3) 是空孔了 —— 仍然非法（终点有子）
        assertFalse(g.canMove(idx(0, 2), idx(0, 4)))
    }

    @Test
    fun `禁止斜跳`() {
        val g = PegSolitaire()
        // (2,2) 到 (4,4) 是对角，中间虽然可能有子也不能跳
        assertFalse(g.canMove(idx(2, 2), idx(4, 4)))
        assertFalse(g.canMove(idx(3, 1), idx(4, 2)))
    }

    @Test
    fun `禁止跳一格`() {
        val g = PegSolitaire()
        // 相邻一格不是合法走法
        assertFalse(g.canMove(idx(3, 1), idx(3, 2)))
        assertFalse(g.canMove(idx(3, 1), idx(2, 1)))
    }

    @Test
    fun `落点必须有子才能起跳`() {
        val g = PegSolitaire()
        // 中心是空的，起跳无效
        assertFalse(g.canMove(PegSolitaire.CENTER, idx(3, 5)))
    }

    @Test
    fun `悔棋回到上一步`() {
        val g = PegSolitaire()
        val before = g.pegs.copyOf()
        assertTrue(g.move(idx(3, 1), idx(3, 3)))
        assertTrue(g.undo())
        assertEquals(0, g.moves)
        assertTrue(before.contentEquals(g.pegs))
        // 没得悔了
        assertFalse(g.undo())
    }

    @Test
    fun `存档往返一致`() {
        val g = PegSolitaire()
        g.move(idx(3, 1), idx(3, 3))
        val s = g.serialize()

        val h = PegSolitaire()
        assertTrue(h.deserialize(s))
        assertEquals(g.moves, h.moves)
        assertEquals(g.pegsLeft(), h.pegsLeft())
        assertTrue(g.pegs.contentEquals(h.pegs))
    }

    @Test
    fun `坏存档读不进去`() {
        val g = PegSolitaire()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("abc|000"))
        assertFalse(g.deserialize("0|000"))
        assertFalse(g.deserialize("0|" + "0".repeat(48)))
        assertFalse(g.deserialize("0|" + "2".repeat(49)))
        // 读坏了不能污染已有局面
        assertEquals(32, g.pegsLeft())
    }

    @Test
    fun `每走一步恰好掉一枚`() {
        // 随机走若干步，每一步都必须满足「剩余 = 32 - 步数」。
        // 这是 31 步定数的来源，也是悔棋能对上的前提。
        val rng = java.util.Random(20261202)
        val g = PegSolitaire()
        repeat(4000) {
            val froms = (0 until PegSolitaire.SIZE * PegSolitaire.SIZE)
                .filter { g.at(it) && g.targetsFrom(it).isNotEmpty() }
            if (froms.isEmpty()) return@repeat
            val from = froms[rng.nextInt(froms.size)]
            val targets = g.targetsFrom(from)
            val to = targets[rng.nextInt(targets.size)]
            val before = g.pegsLeft()
            assertTrue(g.move(from, to))
            assertEquals(before - 1, g.pegsLeft())
            assertEquals(before - 1, 32 - g.moves)
        }
    }

    @Test
    fun `经典开局存在解到只剩一枚`() {
        // 32 枚吃到 1 枚的定数必须先证明「解得开」，否则用户永远打不通。
        // 下面这条 31 步是离线求解器搜出来、并逐步回放校验过的。
        val g = PegSolitaire()
        assertEquals(31, replay(g, PERFECT_SOLUTION))
        assertTrue(g.isSolved())
        assertEquals(1, g.pegsLeft())
    }

    @Test
    fun `存在完美解 最后一枚在正中心`() {
        val g = PegSolitaire()
        assertEquals(31, replay(g, PERFECT_SOLUTION))
        assertTrue(g.isPerfect())
        assertTrue(g.pegs[PegSolitaire.CENTER])
    }

    /** 按 `r,c>r,c;...` 一步一步走，返回走成功的步数。每步都断言合法。 */
    private fun replay(g: PegSolitaire, s: String): Int {
        var n = 0
        for (mv in s.split(';')) {
            val p = mv.split('>')
            val f = p[0].split(',')
            val t = p[1].split(',')
            val from = idx(f[0].trim().toInt(), f[1].trim().toInt())
            val to = idx(t[0].trim().toInt(), t[1].trim().toInt())
            assertTrue("第 ${n + 1} 步 $mv 非法", g.canMove(from, to))
            assertTrue(g.move(from, to))
            n++
        }
        return n
    }
}
