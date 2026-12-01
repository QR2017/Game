package com.qr2017.game

import com.qr2017.game.memory.MatchGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 记忆翻牌的规则层。
 *
 * 重点测三件事：洗牌必须成对、状态机不许乱、成绩（步数）只算真的判定。
 */
class MatchGameTest {

    @Test
    fun `every face appears exactly twice`() {
        // 洗牌洗错最常见的表现是"某个花色只出现一次/三次"，
        // 那样最后会剩下两张配不上的牌，而这局永远解不完。
        for (seed in 1..30) {
            val g = MatchGame(4, 4, Random(seed))
            val counts = IntArray(g.pairCount)
            for (i in 0 until g.size) counts[g.faceAt(i)]++
            for ((face, n) in counts.withIndex()) {
                assertEquals("花色 $face 应出现两次（seed=$seed）", 2, n)
            }
        }
    }

    @Test
    fun `each seed produces a different arrangement`() {
        // 防止"洗牌其实没生效"——所有种子出同一个盘面
        val a = (0 until 16).joinToString(",") { MatchGame(4, 4, Random(1)).faceAt(it).toString() }
        val b = (0 until 16).joinToString(",") { MatchGame(4, 4, Random(2)).faceAt(it).toString() }
        assertTrue("不同种子应该出不同盘面", a != b)
    }

    @Test
    fun `odd cell count is rejected`() {
        // 3×3 = 9 格，配不成对 —— 构造时就该炸，不能等玩到最后才发现
        var threw = false
        try {
            MatchGame(3, 3)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("奇数格应该被拒绝", threw)
    }

    @Test
    fun `flipping two of the same face marks them matched`() {
        val g = MatchGame(4, 4, Random(7))
        // 找一对面
        val first = 0
        val face = g.faceAt(first)
        var second = -1
        for (i in 1 until g.size) if (g.faceAt(i) == face) { second = i; break }
        assertTrue(second > 0)

        assertEquals(MatchGame.Result.OPENED, g.flip(first))
        assertEquals(MatchGame.Result.MATCHED, g.flip(second))
        assertTrue(g.isMatched(first))
        assertTrue(g.isMatched(second))
        assertEquals("配对成功只算一步", 1, g.moves)
        assertTrue("配对后不该再有翻开的牌", g.open.isEmpty())
    }

    @Test
    fun `mismatched pair stays open until explicitly closed`() {
        // 这是最关键的一条：判定不匹配时两张牌必须还开着，
        // 否则玩家根本来不及看清第二张是什么。
        val g = MatchGame(4, 4, Random(11))
        val a = 0
        var b = -1
        for (i in 1 until g.size) if (g.faceAt(i) != g.faceAt(a)) { b = i; break }
        assertTrue(b > 0)

        assertEquals(MatchGame.Result.OPENED, g.flip(a))
        assertEquals(MatchGame.Result.MISMATCH, g.flip(b))
        assertEquals("不匹配也要计步", 1, g.moves)
        assertEquals("两张牌应该还开着", 2, g.open.size)
        assertFalse(g.isMatched(a))

        g.closeMismatch()
        assertTrue("关掉之后就都合上了", g.open.isEmpty())
    }

    @Test
    fun `third tap is ignored while a mismatch is pending`() {
        // 玩家手快，在不匹配的两张还开着时点第三张。
        // 如果放行就会变成三张同时开着，状态机乱掉。
        val g = MatchGame(4, 4, Random(13))
        val a = 0
        var b = -1
        for (i in 1 until g.size) if (g.faceAt(i) != g.faceAt(a)) { b = i; break }

        g.flip(a)
        g.flip(b)
        val third = (0 until g.size).first { it != a && it != b }
        assertEquals(
            MatchGame.Result.IGNORED,
            g.flip(third)
        )
        assertEquals("状态没变，还是两张开着", 2, g.open.size)
        assertEquals("也不该多计一步", 1, g.moves)
    }

    @Test
    fun `tapping an already matched cell is ignored`() {
        val g = MatchGame(4, 4, Random(17))
        val face = g.faceAt(0)
        var second = -1
        for (i in 1 until g.size) if (g.faceAt(i) == face) { second = i; break }
        g.flip(0)
        g.flip(second)
        val movesBefore = g.moves

        assertEquals(MatchGame.Result.IGNORED, g.flip(0))
        assertEquals(MatchGame.Result.IGNORED, g.flip(second))
        assertEquals("重复点已配对的格子不该计步", movesBefore, g.moves)
    }

    @Test
    fun `tapping the same cell twice is ignored`() {
        val g = MatchGame(4, 4, Random(19))
        assertEquals(MatchGame.Result.OPENED, g.flip(3))
        assertEquals(MatchGame.Result.IGNORED, g.flip(3))
        assertEquals("同一格点两次不该算一步", 0, g.moves)
        assertEquals(1, g.open.size)
    }

    @Test
    fun `out of range index is ignored`() {
        val g = MatchGame(4, 4, Random(23))
        assertEquals(MatchGame.Result.IGNORED, g.flip(-1))
        assertEquals(MatchGame.Result.IGNORED, g.flip(16))
        assertEquals(0, g.moves)
    }

    @Test
    fun `solved when every pair is matched`() {
        // **不能"按顺序翻一遍"** —— 2×2 可能是 [0,1,0,1] 这种交错排布，
        // 顺着翻 0,1,2,3 张永远配不上。必须真的按花色成对翻。
        // （这条测试第一版就栽在这，CI 红在 `solved when all pairs matched`）
        val g = MatchGame(2, 2, Random(29))

        // 按花色归组，每个花色正好两格
        val byFace = HashMap<Int, MutableList<Int>>()
        for (i in 0 until g.size) {
            byFace.getOrPut(g.faceAt(i)) { ArrayList() }.add(i)
        }
        assertEquals("2×2 应该有两对", 2, byFace.size)

        for (cells in byFace.values) {
            assertEquals("每对两个格子", 2, cells.size)
            assertEquals(MatchGame.Result.OPENED, g.flip(cells[0]))
            assertEquals(MatchGame.Result.MATCHED, g.flip(cells[1]))
        }
        assertTrue("全部成对之后应该解开", g.isSolved())
        assertEquals("两对就是两步", 2, g.moves)
        assertTrue("不该有牌还开着", g.open.isEmpty())
    }

    /**
     * 交错排布也能解开 —— 钉住"配对只看花色，不看位置"。
     * 上面那条按花色配对，这条反过来确认交错盘面里同样成立。
     */
    @Test
    fun `interleaved layout is solvable by pairing faces`() {
        var checked = 0
        for (seed in 1..20) {
            val g = MatchGame(2, 2, Random(seed))
            val byFace = HashMap<Int, MutableList<Int>>()
            for (i in 0 until g.size) {
                byFace.getOrPut(g.faceAt(i)) { ArrayList() }.add(i)
            }
            for (cells in byFace.values) {
                g.flip(cells[0])
                g.flip(cells[1])
            }
            assertTrue("seed=$seed 应该能解开", g.isSolved())
            checked++
        }
        assertEquals("20 个种子全都要能解开", 20, checked)
    }

    @Test
    fun `matched count reflects pairs not cells`() {
        val g = MatchGame(4, 4, Random(31))
        val face = g.faceAt(0)
        var second = -1
        for (i in 1 until g.size) if (g.faceAt(i) == face) { second = i; break }
        g.flip(0)
        g.flip(second)
        assertEquals("配对一对 = 2 格", 2, g.matchedCount())
    }

    @Test
    fun `reset reshuffles and clears progress`() {
        val g = MatchGame(4, 4, Random(37))
        g.flip(0)
        g.flip(1)
        if (g.open.size == 2) g.closeMismatch()
        g.reset(Random(41))
        assertEquals("重开后步数归零", 0, g.moves)
        assertEquals("重开后没有配对的", 0, g.matchedCount())
        assertTrue("重开后没有翻开的", g.open.isEmpty())
        assertFalse(g.isSolved())

        // 重开之后仍然必须是完整的牌堆
        val counts = IntArray(g.pairCount)
        for (i in 0 until g.size) counts[g.faceAt(i)]++
        assertTrue("重开后每种花色仍然各两张", counts.all { it == 2 })
    }

    @Test
    fun `board sizes used by the ui satisfy the pair invariant`() {
        // 界面上那四档：4×4 / 4×6 / 5×6 / 6×6 —— 必须都是偶数格
        for ((c, r) in listOf(4 to 4, 4 to 6, 5 to 6, 6 to 6)) {
            val g = MatchGame(c, r, Random(c * 100 + r))
            assertEquals("${c}×$r 的格子数应为偶数", 0, (c * r) % 2)
            assertEquals("配对数应是一半", c * r / 2, g.pairCount)
        }
    }
}
