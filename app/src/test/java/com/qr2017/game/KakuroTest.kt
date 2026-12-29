package com.qr2017.game

import com.qr2017.game.kakuro.Kakuro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.1.46 新增两个游戏的规则层测试。
 *
 * 共同点还是「每局现生成」：测的重点不是某一道题，而是
 * **生成器产出的题一定自洽且一定可解**。
 */
class KakuroTest {

    /** 每一档生成的舰队必须能被分解回原规模，否则「作者心中有解、玩家判不出胜」。 */
    @Test
    fun `数谜每段无重复且和等于线索`() {
        for ((cols, rows) in listOf(6 to 6, 8 to 8, 10 to 10)) {
            for (seed in listOf(1, 2, 3, 500, 9090)) {
                val g = Kakuro(cols, rows, seed)
                for (run in g.allRuns()) {
                    val idx = IntArray(run.len) {
                        if (run.horizontal) run.start + it else run.start + it * cols
                    }
                    val vals = idx.map { g.solution[it] }
                    assertEquals("${cols}x$rows seed=$seed 段内不能重复", run.len, vals.toSet().size)
                    val clue = if (run.horizontal) g.hSum[run.start - 1] else g.vSum[run.start - cols]
                    assertEquals("${cols}x$rows seed=$seed 段和", clue, vals.sum())
                }
            }
        }
    }

    /** 线索必须挂在黑格上，否则界面上一个数字都看不到（这是修过的坑）。 */
    @Test
    fun `数谜线索都写在黑格上`() {
        val cols = 8
        val rows = 8
        val g = Kakuro(cols, rows, 12345)
        for (run in g.allRuns()) {
            val clueIdx = if (run.horizontal) run.start - 1 else run.start - cols
            assertTrue("线索格 $clueIdx 必须合法", clueIdx >= 0)
            assertEquals("线索格 $clueIdx 必须是黑格", Kakuro.WALL, g.kind[clueIdx])
        }
    }

    /** 每个白格必须同时属于一个横段和一段竖段，否则玩家没有约束可依。 */
    @Test
    fun `数谜每个白格都在横纵各一段里`() {
        val cols = 7
        val rows = 7
        val g = Kakuro(cols, rows, 555)
        val inH = HashSet<Int>()
        val inV = HashSet<Int>()
        for (run in g.allRuns()) {
            for (k in 0 until run.len) {
                val i = if (run.horizontal) run.start + k else run.start + k * cols
                if (run.horizontal) inH.add(i) else inV.add(i)
            }
        }
        for (i in 0 until cols * rows) {
            if (g.kind[i] != Kakuro.CELL) continue
            assertTrue("白格 $i 不在横段里", i in inH)
            assertTrue("白格 $i 不在竖段里", i in inV)
        }
    }

    @Test
    fun `数谜填上构造解即判胜`() {
        val g = Kakuro(6, 6, 2468)
        assertFalse(g.isWon())
        g.fillSolution()
        assertTrue(g.isWon())
    }

    /** 段和超过目标要标红，且标红的是「线索那一格」，界面才画得对。 */
    @Test
    fun `数谜超和目标会标红线索格`() {
        val cols = 6
        val rows = 6
        val g = Kakuro(cols, rows, 3030)
        val run = g.allRuns().firstOrNull { it.len >= 2 }!!
        val clueIdx = if (run.horizontal) run.start - 1 else run.start - cols
        // 把第一格填成 9，若原本和已经接近上限就可能超；直接构造一个必超的情形：
        // 把整段都填 9 —— 段长 >= 2 时和必 >= 18，而合法段内不重复的最大和是 9+8=17 级数。
        for (k in 0 until run.len) {
            val i = if (run.horizontal) run.start + k else run.start + k * cols
            g.setAt(i, 9)
        }
        assertTrue("应标红线索格 $clueIdx", clueIdx in g.badRuns())
    }

    @Test
    fun `数谜段内重复会标红`() {
        val cols = 6
        val rows = 6
        val g = Kakuro(cols, rows, 606)
        val run = g.allRuns().first { it.len >= 2 }
        val a = if (run.horizontal) run.start else run.start
        val b = if (run.horizontal) run.start + 1 else run.start + cols
        g.setAt(a, 5)
        g.setAt(b, 5)
        val bad = g.badCells()
        assertTrue("$a 应标红", a in bad)
        assertTrue("$b 应标红", b in bad)
    }

    @Test
    fun `数谜点一下是循环`() {
        val g = Kakuro(6, 6, 909)
        // 找一个白格
        val i = (0 until 36).first { g.kind[it] == Kakuro.CELL }
        assertEquals(0, g.grid[i])
        for (v in 1..9) {
            g.cycle(i)
            assertEquals(v, g.grid[i])
        }
        g.cycle(i)
        assertEquals(0, g.grid[i])
    }

    @Test
    fun `数谜点黑格不生效`() {
        val g = Kakuro(6, 6, 12)
        val wall = (0 until 36).first { g.kind[it] == Kakuro.WALL }
        g.cycle(wall)
        assertEquals(0, g.grid[wall])
        assertEquals(0, g.moves)
    }

    @Test
    fun `数谜存档往返`() {
        val g = Kakuro(8, 8, 4321)
        g.fillSolution()
        val s = g.serialize()
        val h = Kakuro(8, 8, 0)
        assertTrue(h.deserialize(s))
        assertEquals(g.seed, h.seed)
        assertEquals(g.grid.toList(), h.grid.toList())
        assertEquals(g.kind.toList(), h.kind.toList())
        assertEquals(g.hSum.toList(), h.hSum.toList())
    }

    @Test
    fun `数谜存档写错尺寸读不回来`() {
        val g = Kakuro(6, 6, 1)
        val s = g.serialize()
        val h = Kakuro(8, 8, 0)
        assertFalse("尺寸不符必须拒收", h.deserialize(s))
    }

    // ==================== 注册表 ====================

}
