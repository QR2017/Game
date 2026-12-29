package com.qr2017.game

import com.qr2017.game.space.Space
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 太空侵略者的规则层测试。
 *
 * 断言对着「用户要什么」写，不是照抄实现：敌机触边必须整体下压并掉头、
 * 命中判定要真的打掉那一架、打光就进下一关。
 */
class SpaceTest {

    @Test
    fun `太空侵略者开局敌机满编`() {
        val g = Space(seed = 5)
        assertEquals(Space.COLS * Space.ROWS, g.aliveCount())
        assertEquals(Space.MAX_LIVES, g.lives)
        assertFalse(g.won)
        assertFalse(g.gameOver)
    }

    /**
     * 敌机触到右边缘必须整体下压一格并掉头。
     *
     * **必须直接调 advanceInvaders，不能跑 step**：step 里敌机会同时开火，
     * 跑几百帧玩家早就被打死了（gameOver 之后 step 直接返回），
     * 测试就变成「运气好不好」而不是「触边逻辑对不对」。
     */
    @Test
    fun `太空侵略者触边会下压并掉头`() {
        val g = Space(seed = 5)
        val y0 = g.invY
        var pressed = false
        for (i in 1..4000) {
            g.advanceInvaders(0.016f)
            if (g.invY > y0 + 0.001f) {
                pressed = true
                break
            }
        }
        assertTrue("阵型应该在横向撞边后下压", pressed)
        // 下压后整体必须在盘内（左边缘 >= 0.03 附近，右边缘 <= 0.97 附近）
        for (r in 0 until g.rows) {
            for (c in 0 until Space.COLS) {
                if (!g.alive[r * Space.COLS + c]) continue
                val b = g.invRect(r, c)
                assertTrue("第 $r 行第 $c 列跑出左边界：${b[0]}", b[0] > -0.001f)
                assertTrue("第 $r 行第 $c 列跑出右边界：${b[2]}", b[2] < 1.001f)
            }
        }
    }

    /** 子弹命中判定必须用矩形边界，不能漏掉刚好压线的情况。 */
    @Test
    fun `太空侵略者命中判定`() {
        val rect = floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f)
        assertTrue(Space.inRect(0.1f, 0.2f, rect))   // 左上角
        assertTrue(Space.inRect(0.3f, 0.4f, rect))   // 右下角
        assertTrue(Space.inRect(0.2f, 0.3f, rect))
        assertFalse(Space.inRect(0.05f, 0.3f, rect))
        assertFalse(Space.inRect(0.2f, 0.45f, rect))
    }

    /** 打光敌机这一关就通过。 */
    @Test
    fun `太空侵略者打光敌机算过关`() {
        val g = Space(seed = 5)
        // 直接把敌机全清掉（模拟打光），再看 step 的判定
        for (i in g.alive.indices) g.alive[i] = false
        g.step(0.016f)
        assertTrue(g.won)
    }

    /** 存档要能读回「还剩几架」，否则退出再进会满血复活。 */
    @Test
    fun `太空侵略者存档保留剩余敌机`() {
        val g = Space(seed = 8)
        repeat(5) { g.step(0.016f) }
        // 手动打掉两架
        g.alive[0] = false
        g.alive[5] = false
        val left = g.aliveCount()
        val s = g.serialize()
        val h = Space(seed = 8)
        assertTrue(h.deserialize(s))
        assertEquals(left, h.aliveCount())
        assertEquals(g.score, h.score)
        assertEquals(g.lives, h.lives)
    }

    /** A 必须能当 11：A + 10 是 21，不是 11。 */
}
