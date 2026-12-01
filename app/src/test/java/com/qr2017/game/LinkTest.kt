package com.qr2017.game

import com.qr2017.game.link.LinkGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 连连看规则层。
 *
 * 这游戏的规则全在 `canLink` 一处：最多两个弯、中途只能走空格、可以绕到棋盘外。
 * 每条单独钉住，因为写错了照样"能玩"，只是有些牌永远连不上 ——
 * 玩家会以为是运气差。
 */
class LinkTest {

    /** 用固定盘面测判定，不靠随机发牌。 */
    private fun fixed(rows: Int, cols: Int, cells: IntArray): LinkGame {
        // LinkGame 只有随机发牌，所以这里用反射之外的替代办法：
        // 发牌后逐个改 symbol 不可能（private），因此改用"造盘面"的辅助类
        return LinkGame.forTesting(rows, cols, cells)
    }

    @Test
    fun `same row adjacent tiles connect with zero turns`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 1,
                2, 2
            )
        )
        assertTrue(g.canLink(0, 1))
        assertTrue(g.canLink(2, 3))
    }

    @Test
    fun `same row with a gap cannot connect through a tile`() {
        val g = fixed(
            2, 3,
            intArrayOf(
                1, 2, 1,
                3, 3, 2
            )
        )
        // (0,0) 和 (0,2) 中间夹着 2，直线走不通。
        // 但可以走外面：从 (0,0) 往上出界→绕到右边→下到 (0,2)。
        // 这是标准规则允许的，所以这里应当能连
        assertTrue("绕棋盘外面应该能连", g.canLink(0, 2))
    }

    @Test
    fun `different symbols never connect`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 2,
                2, 1
            )
        )
        assertFalse(g.canLink(0, 1))
        assertFalse(g.canLink(0, 2))
        assertFalse(g.canLink(0, 3))
    }

    @Test
    fun `already cleared cell is not linkable`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 1,
                2, 2
            )
        )
        assertEquals(LinkGame.Result.MATCHED, g.pick(0, 1))
        // 消掉后这两格都空了，点上去应当被忽略
        assertEquals(LinkGame.Result.IGNORED, g.pick(0))
        assertEquals(LinkGame.Result.IGNORED, g.pick(1))
    }

    @Test
    fun `one turn connects when the corner is free`() {
        val h = fixed(
            3, 3,
            intArrayOf(
                1, 5, 0,
                0, 0, 0,
                0, 0, 1
            )
        )
        // (0,0) 与 (2,2)：不同行不同列，必然要拐弯。
        // 走右上角 (0,2) 被 5 挡住，只能走左下角 (2,0) —— 正好一个弯。
        assertTrue("左下角空着，可以拐一个弯", h.canLink(0, 8))
    }

    @Test
    fun `corner tile in the way forces a different route`() {
        // 与上一条同构，但把左下角也堵上：只剩两个弯可走（从棋盘外绕），
        // 如果实现只做了零弯和一弯，这里会误判成连不上
        val h = fixed(
            3, 3,
            intArrayOf(
                1, 5, 5,
                0, 0, 5,
                5, 0, 1
            )
        )
        assertFalse("这个形状连两个弯都走不通", h.canLink(0, 8))
    }

    @Test
    fun `two turns connect around an L shaped wall`() {
        val g = fixed(
            3, 4,
            intArrayOf(
                1, 5, 5, 1,
                5, 5, 5, 5,
                0, 5, 5, 0
            )
        )
        // (0,0) 与 (0,3) 中间被 5 挡住，但可以往上出界绕过
        assertTrue("从棋盘上方绕过去", g.canLink(0, 3))
    }

    @Test
    fun `blocked pair inside a sealed box cannot connect`() {
        // 用 4×4，把 (1,1) 和 (2,2) 用不同花色围死
        val g = fixed(
            4, 4,
            intArrayOf(
                5, 5, 5, 5,
                5, 1, 5, 5,
                5, 5, 1, 5,
                5, 5, 5, 5
            )
        )
        // (1,1)、(2,2) 都是 1，但四周全被 5 挡住，出不去也进不来
        assertFalse("被围死应该连不上", g.canLink(5, 10))
    }

    @Test
    fun `picking the same tile twice deselects`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 1,
                2, 2
            )
        )
        assertEquals(LinkGame.Result.SELECTED, g.pick(0))
        assertEquals(0, g.firstPick)
        assertEquals(LinkGame.Result.DESELECTED, g.pick(0))
        assertEquals(-1, g.firstPick)
    }

    @Test
    fun `mismatch keeps both highlighted until cleared`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 2,
                2, 1
            )
        )
        assertEquals(LinkGame.Result.SELECTED, g.pick(0))
        assertEquals(LinkGame.Result.MISMATCH, g.pick(1))
        assertEquals("第一张还在", 0, g.firstPick)
        assertEquals("第二张记为失败", 1, g.secondPick)

        // 失败状态下不接受第三次点击 —— 否则会变成三张同时亮着
        assertEquals(LinkGame.Result.IGNORED, g.pick(2))

        g.clearPicks()
        assertEquals(-1, g.firstPick)
        assertEquals(-1, g.secondPick)
    }

    @Test
    fun `match clears both tiles and counts once`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 1,
                2, 2
            )
        )
        assertEquals(LinkGame.Result.MATCHED, g.pick(0, 1))
        assertTrue(g.isCleared(0))
        assertTrue(g.isCleared(1))
        assertEquals("消了一对", 1, g.cleared)
        assertEquals("还剩两张", 2, g.remaining())
        assertFalse(g.isClearedAll())
    }

    @Test
    fun `last match finishes the board`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 1,
                2, 2
            )
        )
        g.pick(0, 1)
        g.pick(2, 3)
        assertTrue(g.isClearedAll())
        assertEquals(0, g.remaining())
    }

    @Test
    fun `lastMatched records the pair for drawing`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 1,
                2, 2
            )
        )
        assertNull(g.lastMatched)
        g.pick(0)
        g.pick(1)
        assertEquals("配对成功后要留下记录给界面画线", 0 to 1, g.lastMatched)
    }

    @Test
    fun `dealt board is always playable`() {
        // 发牌必须保证至少有一对能连 —— 开局死局是产品级错误
        repeat(30) { seed ->
            val g = LinkGame(6, 6, 8, Random(seed.toLong()))
            assertTrue("种子 $seed 发牌后却无路可走", g.hasMove())
        }
    }

    @Test
    fun `fill is complete and paired`() {
        val g = LinkGame(6, 8, 8, Random(7))
        assertEquals(48, g.remaining())
        // 每种花色的张数必须是偶数（成对出现）
        val counts = HashMap<Int, Int>()
        for (i in 0 until 48) {
            val s = g.symbolAt(i)
            assertTrue("不该有空格", s > 0)
            counts[s] = (counts[s] ?: 0) + 1
        }
        for ((s, n) in counts) {
            assertEquals("花色 $s 张数应为偶数", 0, n % 2)
        }
    }

    @Test
    fun `shuffle keeps the same multiset of symbols`() {
        val g = LinkGame(6, 6, 8, Random(11))
        val before = (0 until 36).map { g.symbolAt(it) }.sorted()
        g.shuffle(Random(12))
        val after = (0 until 36).map { g.symbolAt(it) }.sorted()
        assertEquals("重排不该改变各花色张数", before, after)
    }

    @Test
    fun `shuffle leaves cleared cells empty`() {
        val g = fixed(
            2, 2,
            intArrayOf(
                1, 1,
                2, 2
            )
        )
        g.pick(0, 1)
        g.shuffle(Random(1))
        assertTrue("已消的格子重排后还得是空的", g.isCleared(0))
        assertTrue(g.isCleared(1))
        assertTrue("未消的还在", !g.isCleared(2))
    }

    @Test
    fun `link rejects odd cell count`() {
        var threw = false
        try {
            LinkGame(3, 3, 4, Random(1))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("3×3=9 格配不成对，应该拒绝", threw)
    }

    @Test
    fun `too many kinds is rejected`() {
        var threw = false
        try {
            // 2×2 只有 2 对，要 5 种花色不可能
            LinkGame(2, 2, 5, Random(1))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `findPair returns a real linkable pair`() {
        val g = LinkGame(6, 6, 8, Random(3))
        val p = g.findPair()
        assertNotNull("发完牌应该能找到一对", p)
        val (a, b) = p!!
        assertTrue("找出来的对必须真能连", g.canLink(a, b))
    }

    @Test
    fun `signature changes after a match`() {
        val g = LinkGame(6, 6, 8, Random(5))
        val before = g.signature()
        val p = g.findPair()!!
        g.pick(p.first)
        g.pick(p.second)
        assertTrue("消了一对，盘面指纹该变", before != g.signature())
    }

    @Test
    fun `out of range picks are ignored`() {
        val g = LinkGame(4, 4, 4, Random(2))
        assertEquals(LinkGame.Result.IGNORED, g.pick(-1))
        assertEquals(LinkGame.Result.IGNORED, g.pick(16))
        assertEquals(LinkGame.Result.IGNORED, g.pick(999))
    }
}
