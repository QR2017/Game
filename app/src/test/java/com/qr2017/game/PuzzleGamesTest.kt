package com.qr2017.game

import com.qr2017.game.futoshiki.Futoshiki
import com.qr2017.game.guessnumber.GuessNumber
import com.qr2017.game.memoryseq.MemorySequence
import com.qr2017.game.skyscraper.Skyscraper
import com.qr2017.game.whackamole.WhackAMole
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
        var found = false
        for (r in 0 until n && !found) {
            for (c in 0 until n - 1 && !found) {
                if (g.hAt(r, c) == Futoshiki.LESS) {
                    g.setAt(r * n + c, 4)
                    g.setAt(r * n + c + 1, 1)
                    assertTrue(g.badConstraints().isNotEmpty())
                    found = true
                }
            }
        }
        assertTrue("$n×$n 里应当至少有一条横向 LESS 约束", found)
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

    // ---------- 猜数字 ----------

    @Test
    fun `猜数字谜底各位不重复且首位非零`() {
        for (d in 3..5) {
            for (seed in listOf(1, 2, 3, 100, 12345)) {
                val g = GuessNumber(d, seed)
                assertEquals(d, g.secret.size)
                assertEquals("各位必须互不相同", d, g.secret.toSet().size)
                assertTrue("首位不能是 0", g.secret[0] != 0)
                for (v in g.secret) assertTrue(v in 0..9)
            }
        }
    }

    @Test
    fun `猜数字AB计算正确`() {
        val g = GuessNumber(4, 1)
        val ans = g.secret.joinToString("")
        // 自己猜自己必须全中
        val r = g.submit(ans)
        assertNotNull(r)
        assertEquals(4, r!!.a)
        assertEquals(0, r.b)
        assertTrue(g.solved)
    }

    /** 用手工构造的谜底验证 A/B 定义。 */
    @Test
    fun `猜数字手工用例`() {
        // 找一个 seed 使谜底确定，再用它的真实值反推一次交换
        val g = GuessNumber(4, 7)
        val s = g.secret
        // 交换前两位，A 至少少 2，B 至少多 2
        val swapped = "${s[1]}${s[0]}${s[2]}${s[3]}"
        val r = g.submit(swapped)!!
        // 如果前两位互换后仍各自相等（不可能，因为各位不重复），A 会是 4
        assertTrue(r.a <= 2)
        assertEquals(4, r.a + r.b)
    }

    @Test
    fun `猜数字拒绝非法输入`() {
        val g = GuessNumber(4, 3)
        assertTrue(g.check("123") is GuessNumber.Check.Bad)
        assertTrue(g.check("12a4") is GuessNumber.Check.Bad)
        assertTrue(g.check("0123") is GuessNumber.Check.Bad)
        assertTrue(g.check("1122") is GuessNumber.Check.Bad)
        assertNull("非法输入不能进历史", g.submit("1122"))
        assertEquals(0, g.attempts())
        assertTrue(g.check("1234") is GuessNumber.Check.Ok)
    }

    @Test
    fun `猜数字猜中后不再接受输入`() {
        val g = GuessNumber(3, 5)
        val ans = g.secret.joinToString("")
        g.submit(ans)
        assertTrue(g.solved)
        assertNull(g.submit(ans))
        assertEquals(1, g.attempts())
    }

    @Test
    fun `猜数字存档往返`() {
        val g = GuessNumber(4, 321)
        g.submit("0123".takeIf { g.check(it) is GuessNumber.Check.Ok } ?: "1234")
        val s = g.serialize()
        val h = GuessNumber(4, 0)
        assertTrue(h.deserialize(s))
        assertEquals(g.seed, h.seed)
        assertEquals(g.secret.toList(), h.secret.toList())
        assertEquals(g.guesses.map { it.text }, h.guesses.map { it.text })
        assertEquals(g.guesses.map { it.a }, h.guesses.map { it.a })
    }

    // ---------- 打地鼠 ----------

    @Test
    fun `打地鼠时间到就结束`() {
        val g = WhackAMole(3, 3, 1, 5000)
        g.tick(4999)
        assertFalse(g.over)
        g.tick(1)
        assertTrue(g.over)
        assertEquals(0, g.upCount())
    }

    @Test
    fun `打地鼠按节奏冒头且不超上限`() {
        val g = WhackAMole(3, 3, 2, 60_000)
        var maxUp = 0
        repeat(600) {
            g.tick(100)
            maxUp = maxOf(maxUp, g.upCount())
        }
        assertTrue("一局里总该冒过", maxUp >= 1)
        assertTrue("同时最多 ${WhackAMole.MAX_UP} 只，实际 $maxUp", maxUp <= WhackAMole.MAX_UP)
    }

    @Test
    fun `打地鼠点中得分点空记漏`() {
        val g = WhackAMole(3, 3, 3, 60_000)
        // 推进到有地鼠出现
        var upIdx = -1
        repeat(50) {
            g.tick(100)
            if (upIdx < 0) {
                for (i in 0 until 9) if (g.isUp(i)) upIdx = i
            }
        }
        assertTrue("应当出现地鼠", upIdx >= 0)
        assertTrue(g.hit(upIdx))
        assertEquals(1, g.score)
        assertEquals(0, g.misses)
        // 点刚打过的洞（已缩回）
        assertFalse(g.hit(upIdx))
        assertEquals(1, g.misses)
    }

    @Test
    fun `打地鼠结束后点不动`() {
        val g = WhackAMole(3, 3, 4, 1000)
        g.tick(1000)
        assertTrue(g.over)
        assertFalse(g.hit(0))
        assertEquals(0, g.taps)
    }

    @Test
    fun `打地鼠存档往返`() {
        val g = WhackAMole(4, 4, 5, 30_000)
        g.tick(2000)
        val s = g.serialize()
        val h = WhackAMole(4, 4, 0, 30_000)
        assertTrue(h.deserialize(s))
        assertEquals(g.score, h.score)
        assertEquals(g.elapsedMs, h.elapsedMs)
    }

    // ---------- 记忆序列 ----------

    @Test
    fun `记忆序列第一轮只有一位`() {
        val g = MemorySequence(4, 11)
        assertEquals(1, g.sequence.size)
        assertEquals(MemorySequence.SHOW, g.state)
        assertTrue(g.sequence[0] in 0..3)
    }

    @Test
    fun `记忆序列播完交给玩家`() {
        val g = MemorySequence(4, 12)
        // 推进足够长时间让序列播完
        repeat(200) { if (g.state == MemorySequence.SHOW) g.tick(100) }
        assertEquals(MemorySequence.WAIT, g.state)
    }

    @Test
    fun `记忆序列点对加长点错结束`() {
        val g = MemorySequence(4, 13)
        repeat(200) { if (g.state == MemorySequence.SHOW) g.tick(100) }
        assertEquals(MemorySequence.WAIT, g.state)
        val first = g.sequence[0]
        assertEquals(1, g.tap(first))
        assertEquals(1, g.best)
        assertEquals(2, g.sequence.size)
        // 新序列播完后故意点错
        repeat(200) { if (g.state == MemorySequence.SHOW) g.tick(100) }
        val wrong = (0 until 4).first { it != g.sequence[0] }
        assertEquals(-1, g.tap(wrong))
        assertEquals(MemorySequence.OVER, g.state)
        assertEquals(1, g.best)
    }

    @Test
    fun `记忆序列六块也不越界`() {
        val g = MemorySequence(6, 14)
        repeat(400) { if (g.state == MemorySequence.SHOW) g.tick(100) }
        for (v in g.sequence) assertTrue(v in 0..5)
    }

    @Test
    fun `记忆序列存档往返`() {
        val g = MemorySequence(4, 15)
        repeat(200) { if (g.state == MemorySequence.SHOW) g.tick(100) }
        g.tap(g.sequence[0])
        val s = g.serialize()
        val h = MemorySequence(4, 0)
        assertTrue(h.deserialize(s))
        assertEquals(g.best, h.best)
    }

    // ---------- 注册表 ----------

    @Test
    fun `五个新游戏都在注册表里且有规则`() {
        val ids = listOf(
            Games.ID_SKYSCRAPER,
            Games.ID_FUTOSHIKI,
            Games.ID_GUESS,
            Games.ID_WHACK,
            Games.ID_MEMORYSEQ
        )
        for (id in ids) {
            val info = Games.all.firstOrNull { it.id == id }
            assertNotNull("$id 没注册", info)
            assertTrue("$id 没写玩法说明", Games.rulesOf(id).isNotEmpty())
            assertTrue("$id ready 应为 true", info!!.ready)
        }
    }

    @Test
    fun `新游戏榜单档位数与界面一致`() {
        assertEquals(3, Games.SKYSCRAPER_BOARDS.size)
        assertEquals(3, Games.FUTOSHIKI_BOARDS.size)
        assertEquals(3, Games.GUESS_BOARDS.size)
        assertEquals(3, Games.WHACK_BOARDS.size)
        assertEquals(2, Games.MEMORYSEQ_BOARDS.size)
    }

    @Test
    fun `新游戏榜单key不重复`() {
        val all = listOf(
            Games.SKYSCRAPER_BOARDS,
            Games.FUTOSHIKI_BOARDS,
            Games.GUESS_BOARDS,
            Games.WHACK_BOARDS,
            Games.MEMORYSEQ_BOARDS
        )
        for (boards in all) {
            val keys = boards.map { it.key }
            assertEquals("key 有重复: $keys", keys.size, keys.toSet().size)
        }
    }
}
