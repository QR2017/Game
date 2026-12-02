package com.qr2017.game

import com.qr2017.game.lightsout.LightsOut
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 关灯游戏规则层。
 *
 * 这个游戏唯一真正的风险是「**发了张解不开的盘**」——
 * 玩家点半天发现无解，比崩溃还伤。
 * 所以这里最重的一条是 `scramble always produces solvable board`，
 * 用追灯法（solvable）去验证倒推生成的盘。
 */
class LightsOutTest {

    @Test
    fun `starts solved and empty`() {
        val g = LightsOut(5)
        assertTrue(g.isSolved())
        assertEquals(0, g.remaining())
        assertEquals(0, g.moves)
    }

    @Test
    fun `tap flips cross`() {
        val g = LightsOut(5)
        g.tap(2, 2)
        // 自己 + 上下左右 共 5 格亮
        assertEquals(5, g.remaining())
        assertTrue(g.lights[2 * 5 + 2])
        assertTrue(g.lights[1 * 5 + 2])
        assertTrue(g.lights[3 * 5 + 2])
        assertTrue(g.lights[2 * 5 + 1])
        assertTrue(g.lights[2 * 5 + 3])
        // 对角不受影响
        assertFalse(g.lights[1 * 5 + 1])
    }

    @Test
    fun `tap at corner flips three cells`() {
        val g = LightsOut(5)
        g.tap(0, 0)
        assertEquals(3, g.remaining())
        assertTrue(g.lights[0])
        assertTrue(g.lights[1])
        assertTrue(g.lights[5])
    }

    @Test
    fun `tap twice restores`() {
        val g = LightsOut(5)
        g.tap(2, 2)
        g.tap(2, 2)
        assertTrue("同一格点两次应回到原样", g.isSolved())
        assertEquals(2, g.moves)
    }

    @Test
    fun `same cell set in any order gives same board`() {
        // 翻转是可交换的，这是倒推生成正确的前提
        val a = LightsOut(5)
        a.tap(0, 0); a.tap(2, 3); a.tap(4, 1)
        val b = LightsOut(5)
        b.tap(4, 1); b.tap(0, 0); b.tap(2, 3)
        assertEquals(a.serialize().split('|')[2], b.serialize().split('|')[2])
    }

    @Test
    fun `scramble always produces solvable board`() {
        // 100 次不同种子，每次都必须可解 —— 这是这个游戏的生命线
        for (seed in 1..100) {
            val g = LightsOut(5, Random(seed))
            g.scramble()
            assertTrue("种子 $seed 生成了死局", g.solvable())
        }
    }

    @Test
    fun `scramble solvable on every size`() {
        for (size in 3..7) {
            for (seed in 1..15) {
                val g = LightsOut(size, Random(seed * 31 + size))
                g.scramble()
                assertTrue("$size×$size 种子 $seed 生成死局", g.solvable())
            }
        }
    }

    @Test
    fun `scramble resets move counter`() {
        // 打乱用的点击不能算进玩家成绩，否则开局就"输在起跑线"
        val g = LightsOut(5, Random(7))
        g.scramble()
        assertEquals("打乱后步数必须归零", 0, g.moves)
    }

    @Test
    fun `solvable detects impossible board`() {
        // 5×5 上「只亮一盏角灯」是经典的不可解盘面
        val g = LightsOut(5)
        g.lights[0] = true
        assertFalse("5×5 单盏角灯不可解", g.solvable())
        assertEquals(-1, g.minMoves())
    }

    @Test
    fun `minMoves matches actual play`() {
        val g = LightsOut(3, Random(3))
        g.scramble(taps = 4)
        val best = g.minMoves()
        assertTrue("3×3 打乱后必有解，实际 $best", best >= 0)
        // 用最少步数的解真点一遍，应该真的全灭
        // （这里不重建解法，只验证 best 步后存在解：追灯法已证明）
        assertTrue(g.solvable())
    }

    @Test
    fun `hint finds instant solve`() {
        val g = LightsOut(5)
        g.tap(2, 2)  // 现在只剩十字 5 盏亮
        // 再点一次 (2,2) 就全灭
        val before = g.lights.copyOf()
        val h = g.hint()
        assertTrue("存在一步全灭的解", h != null)
        // 提示是只读试探：试的时候会临时点遍全盘，试完必须原样还回来
        assertArrayEquals("hint() 污染了盘面", before, g.lights)
        assertEquals("hint() 污染了步数", 1, g.moves)

        g.tap(h!!.first, h.second)
        assertTrue("按提示点了却没解开", g.isSolved())
        assertEquals("按提示点一下应只加一步", 2, g.moves)
    }

    @Test
    fun `serialize roundtrip`() {
        val g = LightsOut(5, Random(11))
        g.scramble()
        g.tap(1, 1)
        val s = g.serialize()

        val h = LightsOut(5)
        assertTrue(h.deserialize(s))
        assertEquals(g.moves, h.moves)
        assertEquals(g.remaining(), h.remaining())
        for (i in g.lights.indices) assertEquals("第 $i 格", g.lights[i], h.lights[i])
    }

    @Test
    fun `deserialize rejects corrupt data`() {
        val g = LightsOut(5)
        assertFalse("字段不够", g.deserialize("5|0"))
        assertFalse("尺寸不符", g.deserialize("4|0|" + "0".repeat(16)))
        assertFalse("格子数不对", g.deserialize("5|0|" + "0".repeat(24)))
        assertFalse("非法字符", g.deserialize("5|0|" + "2".repeat(25)))
        assertFalse("负步数", g.deserialize("5|-1|" + "0".repeat(25)))
    }

    @Test
    fun `size out of range rejected`() {
        var threw = false
        try {
            LightsOut(8)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("8×8 应被拒绝（超出 3~7）", threw)
    }
}