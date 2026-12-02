package com.qr2017.game

import com.qr2017.game.slither.Slitherlink
import com.qr2017.game.slither.SlitherlinkPuzzles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数回规则测试。
 *
 * 最要紧的一条是「**出题器的答案能通过游戏自己的判定**」：
 * 两边各写一套解定义，谁也不知道哪个对。所以每个真实答案都跑一遍
 * `isSolved()`，再单独钉住几个**看起来像解但其实不是**的局面：
 * 两个不相交的环、有断头的线、线索不满足的环。
 */
class SlitherlinkTest {

    /** 把答案环铺到盘面上。 */
    private fun boardOf(p: Slitherlink.Puzzle): Slitherlink {
        val g = Slitherlink(p.w, p.h, p)
        for (i in p.solution) {
            assertTrue("答案边 $i 越界", i in 0 until g.edgeCount)
            g.cycle(i)
            // cycle 是从 EMPTY 开始转的，第一次一定是 LINE
            assertEquals(Slitherlink.LINE, g.edges[i])
        }
        return g
    }

    @Test
    fun `每道题的答案都能通过判定`() {
        var n = 0
        for ((level, list) in SlitherlinkPuzzles.LEVELS.withIndex()) {
            for ((idx, p) in list.withIndex()) {
                val g = boardOf(p)
                assertTrue(
                    "第 $level 档第 ${idx + 1} 题的答案通过不了 isSolved()",
                    g.isSolved()
                )
                n++
            }
        }
        assertTrue("一道题都没测到", n > 0)
        assertEquals(28, n)
    }

    @Test
    fun `答案严格满足每条线索`() {
        for (list in SlitherlinkPuzzles.LEVELS) {
            for (p in list) {
                val g = boardOf(p)
                for (clue in p.clues) {
                    assertEquals(
                        "格 (${clue.r},${clue.c}) 应有 ${clue.n} 条线",
                        clue.n, g.cellLineCount(clue.r, clue.c)
                    )
                }
            }
        }
    }

    @Test
    fun `答案上每个点线数只能是零或二`() {
        for (list in SlitherlinkPuzzles.LEVELS) {
            for (p in list) {
                val g = boardOf(p)
                for (r in 0..p.h) for (c in 0..p.w) {
                    val d = g.dotDegree(r, c)
                    assertTrue("点 ($r,$c) 线数 $d", d == 0 || d == 2)
                }
            }
        }
    }

    @Test
    fun `空盘不算解`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = Slitherlink(p.w, p.h, p)
        assertFalse(g.isSolved())
    }

    @Test
    fun `少一条线就不算解`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = boardOf(p)
        assertTrue(g.isSolved())
        // 随便抹掉一条
        g.cycle(p.solution[0])
        g.cycle(p.solution[0])
        assertFalse(g.isSolved())
    }

    /**
     * 两个不相交的环**不是**解。
     *
     * 这是数回最容易写错的一条：只查「每点度数 0/2」和「线索满足」，
     * 两个套着的圈也能通过。必须单独查连通性。
     *
     * 用 6×6 盘面上两个 1×2 的骨牌环：每格刚好 3 条边，
     * 所以线索能写（1×1 的框要 4 条边，而线索只能 0~3，根本表达不了）。
     */
    @Test
    fun `两个不相交的环不算解`() {
        val p = Slitherlink.Puzzle(
            6, 6,
            listOf(
                Slitherlink.Clue(0, 0, 3), Slitherlink.Clue(0, 1, 3),
                Slitherlink.Clue(4, 4, 3), Slitherlink.Clue(4, 5, 3)
            )
        )
        val g = Slitherlink(p.w, p.h, p)

        // 左上 1×2：格 (0,0) 与 (0,1) 的并集边界
        for (i in intArrayOf(0, 1, 6, 7, 42, 44)) g.cycle(i)
        // 右下 1×2
        for (i in intArrayOf(28, 29, 34, 35, 74, 76)) g.cycle(i)

        // 线索都满足了、每点度数也全是 2
        assertTrue(g.allCluesSatisfied())
        // 但两个环 → 不是解
        assertFalse(g.isSolved())
    }

    @Test
    fun `三态循环`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = Slitherlink(p.w, p.h, p)
        val e = 0
        assertEquals(Slitherlink.EMPTY, g.edges[e])
        g.cycle(e)
        assertEquals(Slitherlink.LINE, g.edges[e])
        g.cycle(e)
        assertEquals(Slitherlink.CROSS, g.edges[e])
        g.cycle(e)
        assertEquals(Slitherlink.EMPTY, g.edges[e])
    }

    @Test
    fun `长按不在线上打叉`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = Slitherlink(p.w, p.h, p)
        // 空白 → 叉
        assertTrue(g.mark(0))
        assertEquals(Slitherlink.CROSS, g.edges[0])
        // 叉 → 空白
        assertTrue(g.mark(0))
        assertEquals(Slitherlink.EMPTY, g.edges[0])
        // 画上线之后，长按不该动它
        g.cycle(0)
        assertEquals(Slitherlink.LINE, g.edges[0])
        assertFalse(g.mark(0))
        assertEquals(Slitherlink.LINE, g.edges[0])
    }

    @Test
    fun `悔棋回到上一步`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = Slitherlink(p.w, p.h, p)
        g.cycle(3)
        g.cycle(3)
        assertEquals(Slitherlink.CROSS, g.edges[3])
        assertEquals(2, g.moves)

        assertTrue(g.undo())
        assertEquals(Slitherlink.LINE, g.edges[3])
        assertEquals(1, g.moves)

        assertTrue(g.undo())
        assertEquals(Slitherlink.EMPTY, g.edges[3])
        assertEquals(0, g.moves)

        assertFalse(g.undo())
    }

    @Test
    fun `存档往返一致`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = boardOf(p)
        val s = g.serialize()

        val h = Slitherlink(p.w, p.h, p)
        assertTrue(h.deserialize(s))
        assertEquals(g.moves, h.moves)
        assertTrue(g.edges.contentEquals(h.edges))
        // 读回来的局面必须仍然判为解
        assertTrue(h.isSolved())
    }

    @Test
    fun `坏存档读不进去`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = Slitherlink(p.w, p.h, p)
        g.cycle(0)
        assertEquals(Slitherlink.LINE, g.edges[0])

        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("5|5|0"))
        assertFalse(g.deserialize("4|4|0|0"))          // 宽高对不上
        assertFalse(g.deserialize("5|5|x|000"))
        assertFalse(g.deserialize("5|5|0|" + "0".repeat(g.edgeCount - 1)))  // 长度不对
        assertFalse(g.deserialize("5|5|0|" + "9".repeat(g.edgeCount)))      // 非法字符

        // 读坏了不能污染已有局面
        assertEquals(Slitherlink.LINE, g.edges[0])
    }

    @Test
    fun `清空重置一切`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = boardOf(p)
        g.clearAll()
        assertEquals(0, g.moves)
        assertEquals(0, g.lineCount())
        assertFalse(g.isSolved())
        assertFalse(g.undo())
    }

    @Test
    fun `三档题目数量符合预期`() {
        assertEquals(listOf(5, 5), listOf(
            SlitherlinkPuzzles.LEVELS[0][0].w, SlitherlinkPuzzles.LEVELS[0][0].h
        ))
        assertEquals(listOf(7, 7), listOf(
            SlitherlinkPuzzles.LEVELS[1][0].w, SlitherlinkPuzzles.LEVELS[1][0].h
        ))
        assertEquals(listOf(9, 9), listOf(
            SlitherlinkPuzzles.LEVELS[2][0].w, SlitherlinkPuzzles.LEVELS[2][0].h
        ))
        assertEquals(listOf(10, 10, 8), SlitherlinkPuzzles.LEVELS.map { it.size })
        assertEquals(listOf("5×5", "7×7", "9×9"), SlitherlinkPuzzles.levelNames)
    }
}
