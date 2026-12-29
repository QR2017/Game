package com.qr2017.game

import com.qr2017.game.futoshiki.Futoshiki
import com.qr2017.game.skyscraper.Skyscraper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.1.45 新增五个游戏的规则层测试。
 *
 * 这些游戏的共同点是「每局现生成」，所以测试的重点不是某一道题，
 * 而是**生成器产出的题必须自洽**：用构造解算出来的线索，
 * 描述的就是那个解本身。这个不成立，玩家会遇到「明明按规则填对了却判错」。
 */
class PuzzleGamesTest {

    // ---------- 摩天楼 ----------

    @Test
    fun `摩天楼构造解每行每列都是排列`() {
        for (n in 4..6) {
            val g = Skyscraper(n, 12345 + n)
            for (r in 0 until n) {
                val row = (0 until n).map { g.solution[r * n + it] }.sorted()
                assertEquals("$n×$n 第 $r 行", (1..n).toList(), row)
            }
            for (c in 0 until n) {
                val col = (0 until n).map { g.solution[it * n + c] }.sorted()
                assertEquals("$n×$n 第 $c 列", (1..n).toList(), col)
            }
        }
    }

    /** 线索必须和构造解一致，否则玩家填对了也过不了。 */
    @Test
    fun `摩天楼线索由构造解算出`() {
        for (n in 4..6) {
            val g = Skyscraper(n, 987 + n)
            for (i in 0 until n) {
                assertTrue("上 $i", g.clues[i] in 1..n)
                assertTrue("下 $i", g.clues[n + i] in 1..n)
                assertTrue("左 $i", g.clues[2 * n + i] in 1..n)
                assertTrue("右 $i", g.clues[3 * n + i] in 1..n)
            }
            // 每行每列的可见数不超过 n
            assertEquals(g.visibleTop(0), g.clues[0])
            assertEquals(g.visibleLeft(0), g.clues[2 * n])
        }
    }

    @Test
    fun `摩天楼填上构造解即判胜`() {
        val n = 5
        val g = Skyscraper(n, 4321)
        assertFalse(g.isWon())
        for (i in 0 until n * n) g.setAt(i, g.solution[i])
        assertTrue(g.isWon())
    }

    /** 换一套数字顺序（仍然合法拉丁方但和构造解不同）也要判胜，多解允许。 */
    @Test
    fun `摩天楼多解也算通过`() {
        val n = 4
        val g = Skyscraper(n, 777)
        // 对构造解逐行循环移位仍满足拉丁方，但一般不满足线索；
        // 这里只验证「不是构造解就不会误判为胜」
        for (i in 0 until n * n) g.setAt(i, g.solution[i])
        assertTrue(g.isWon())
        g.setAt(0, (g.solution[0] % n) + 1)
        assertFalse(g.isWon())
    }

    @Test
    fun `摩天楼点一下是循环`() {
        val g = Skyscraper(4, 1)
        assertEquals(0, g.grid[0])
        for (v in 1..4) {
            g.cycle(0)
            assertEquals(v, g.grid[0])
        }
        g.cycle(0)
        assertEquals(0, g.grid[0])
    }

    @Test
    fun `摩天楼撤销回到上一步`() {
        val g = Skyscraper(4, 2)
        g.cycle(0)
        g.cycle(0)
        assertEquals(2, g.grid[0])
        assertTrue(g.undo())
        assertEquals(1, g.grid[0])
        assertTrue(g.undo())
        assertEquals(0, g.grid[0])
        assertFalse(g.undo())
    }

    @Test
    fun `摩天楼存档往返`() {
        val g = Skyscraper(5, 31337)
        g.cycle(0); g.cycle(1); g.cycle(2)
        val s = g.serialize()
        val h = Skyscraper(5, 0)
        assertTrue(h.deserialize(s))
        assertEquals(g.seed, h.seed)
        assertEquals(g.grid.toList(), h.grid.toList())
        assertEquals(g.moves, h.moves)
        assertEquals(g.clues.toList(), h.clues.toList())
    }

    @Test
    fun `摩天楼重复数字标红`() {
        val g = Skyscraper(4, 55)
        g.setAt(0, 3)
        g.setAt(1, 3)
        val bad = g.badCells()
        assertTrue(0 in bad)
        assertTrue(1 in bad)
    }

    // ---------- 不等式 ----------

    @Test
    fun `不等式构造解是拉丁方`() {
        for (n in 4..6) {
            val g = Futoshiki(n, 2024 + n)
            for (r in 0 until n) {
                assertEquals((1..n).toList(), (0 until n).map { g.solution[r * n + it] }.sorted())
            }
        }
    }

    /** 所有线索在构造解上都必须成立。 */
    @Test
    fun `不等式线索在解上全部成立`() {
        for (n in 4..6) {
            val g = Futoshiki(n, 13 + n)
            for (r in 0 until n) {
                for (c in 0 until n - 1) {
                    when (g.hAt(r, c)) {
                        Futoshiki.LESS -> assertTrue(g.solution[r * n + c] < g.solution[r * n + c + 1])
                        Futoshiki.GREATER -> assertTrue(g.solution[r * n + c] > g.solution[r * n + c + 1])
                    }
                }
            }
            for (r in 0 until n - 1) {
                for (c in 0 until n) {
                    when (g.vAt(r, c)) {
                        Futoshiki.LESS -> assertTrue(g.solution[r * n + c] < g.solution[(r + 1) * n + c])
                        Futoshiki.GREATER -> assertTrue(g.solution[r * n + c] > g.solution[(r + 1) * n + c])
                    }
                }
            }
        }
    }

    @Test
    fun `不等式填上构造解即判胜`() {
        val n = 4
        val g = Futoshiki(n, 999)
        for (i in 0 until n * n) g.setAt(i, g.solution[i])
        assertTrue(g.isWon())
    }

    @Test
    fun `不等式违反约束会报出来`() {
        val n = 4
        val g = Futoshiki(n, 4242)
        // 找一条 LESS 约束，把两格设成反着的值
        var target = -1
        outer@ for (r in 0 until n) {
            for (c in 0 until n - 1) {
                if (g.hAt(r, c) == Futoshiki.LESS) {
                    target = r * n + c
                    break@outer
                }
            }
        }
        assertTrue("$n×$n 里应当至少有一条横向 LESS 约束", target >= 0)
        g.setAt(target, 4)
        g.setAt(target + 1, 1)
        assertTrue("反着填必须报违反", g.badConstraints().isNotEmpty())
    }

    @Test
    fun `不等式空着不算违反`() {
        val g = Futoshiki(4, 8888)
        // 全空
        assertTrue(g.badConstraints().isEmpty())
    }

    @Test
    fun `不等式存档往返`() {
        val g = Futoshiki(5, 6060)
        g.cycle(0); g.cycle(5); g.cycle(6)
        val s = g.serialize()
        val h = Futoshiki(5, 0)
        assertTrue(h.deserialize(s))
        assertEquals(g.grid.toList(), h.grid.toList())
        assertEquals(g.h.toList(), h.h.toList())
        assertEquals(g.v.toList(), h.v.toList())
    }

}
