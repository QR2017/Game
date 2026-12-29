package com.qr2017.game

import com.qr2017.game.pipes.Pipes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 接水管的规则层测试。
 *
 * **不碰 Android**（纯 Kotlin），所以能在 JVM 单测里直接跑。
 * 这正是把规则和 View 分开的目的：0.2.2 中国跳棋把几何写进 View 私有 companion，
 * 结果「画歪了测试也拦不住」。
 */
class PipesTest {

    @Test
    fun `每个盘面至少有一条边`() {
        for (seed in 0L until 30L) {
            val g = Pipes(5, seed)
            for (i in 0 until 25) {
                assertTrue("种子 $seed 第 $i 格没有管道", g.mask(i) != 0)
            }
        }
    }

    @Test
    fun `未转乱时一定已解`() {
        // 生成树直接就是解；scramble 一定会转乱，所以这里手工转回去验证
        for (seed in 0L until 20L) {
            val g = Pipes(5, seed)
            for (i in 0 until 25) g.rot[i] = 0
            assertTrue("种子 $seed 原样不算解", g.isSolved())
        }
    }

    @Test
    fun `生成的乱局必有解`() {
        for (seed in 0L until 40L) {
            for (size in 4..7) {
                val g = Pipes(size, seed, if (size >= 6) 0.2 else 0.0)
                assertFalse("种子 $seed 的 ${size}×$size 开局就是解", g.isSolved())
                // 把每格转回去 = 恢复生成时的形状
                for (i in 0 until size * size) g.rot[i] = 0
                assertTrue("种子 $seed 的 ${size}×$size 还原后不是解", g.isSolved())
            }
        }
    }

    @Test
    fun `开口不能落到界外——开局即检测得出`() {
        val g = Pipes(4, 7L)
        g.rot.fill(0)
        assertTrue(g.isSolved())
        // 把左上角的管子硬转一下，必然对不上墙
        g.turn(g.index(0, 0))
        assertFalse(g.isSolved())
    }

    @Test
    fun `旋转换算 90 度四次回到原样`() {
        for (m in 1..15) {
            assertEquals(m, Pipes.rotate(m, 4))
            assertEquals(m, Pipes.rotate(m, 0))
            assertEquals(Pipes.rot90(m), Pipes.rotate(m, 1))
            // 周期 4：转 3 次 = 转 7 次。
            // ⚠ 我第一版写的是 rotate(m,3) == rotate(m,5)，那是拿 3 次比 1 次
            //（5 mod 4 = 1），CI 报 expected:<8> but was:<2> —— 错的是断言，不是代码。
            assertEquals(Pipes.rotate(m, 3), Pipes.rotate(m, 7))
            assertEquals(Pipes.rotate(m, 1), Pipes.rotate(m, 5))
        }
    }

    @Test
    fun `直管只有两种朝向 弯管四种 十字一种`() {
        assertEquals(2, Pipes.distinctRotations(Pipes.N or Pipes.S))
        assertEquals(2, Pipes.distinctRotations(Pipes.E or Pipes.W))
        assertEquals(4, Pipes.distinctRotations(Pipes.N or Pipes.E))
        assertEquals(1, Pipes.distinctRotations(Pipes.N or Pipes.E or Pipes.S or Pipes.W))
        // 三通转四次才回来
        assertEquals(4, Pipes.distinctRotations(Pipes.N or Pipes.E or Pipes.S))
    }

    @Test
    fun `转一下加步数 撤销减回来`() {
        val g = Pipes(5, 11L)
        val before = g.moves
        g.turn(3)
        assertEquals(before + 1, g.moves)
        assertTrue(g.undo())
        assertEquals(before, g.moves)
        // 撤到空为止
        while (g.undo()) { /* 耗光 */ }
        assertFalse(g.undo())
    }

    @Test
    fun `存档往返保真`() {
        for (seed in 0L until 15L) {
            val g = Pipes(6, seed, 0.15)
            g.turn(4); g.turn(9); g.turn(4)
            val s = g.serialize()
            val h = Pipes(6, seed, 0.15)
            assertTrue("种子 $seed 读档失败", h.deserialize(s))
            assertEquals(g.moves, h.moves)
            assertEquals(s, h.serialize())
            // 旋转状态也要一致，否则玩家看到的是另一道题
            for (i in 0 until 36) assertEquals(g.rot[i], h.rot[i])
        }
    }

    @Test
    fun `存档拒绝坏数据`() {
        val g = Pipes(5, 3L)
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("5|3|0.0|0|"))
        assertFalse(g.deserialize("6|3|0.0|0|0000000000000000000000000"))  // 边长不符
        assertFalse(g.deserialize("5|3|0.0|0|0000000000000000000000009"))  // 非法数字
        assertFalse(g.deserialize("5|4|0.0|0|0000000000000000000000000"))  // 种子不符
    }

    @Test
    fun `接通格数不超过总数`() {
        for (seed in 0L until 20L) {
            val g = Pipes(6, seed, 0.2)
            val n = g.connectedCells()
            assertTrue(n in 0..36)
            if (g.isSolved()) assertEquals(36, n)
        }
    }

    @Test
    fun `环很多时也一定能解回`() {
        // loopRatio 高的时候管道会有多条通路，判定只看开口是否对上
        for (seed in 0L until 20L) {
            val g = Pipes(5, seed, 0.5)
            for (i in 0 until 25) g.rot[i] = 0
            assertTrue("种子 $seed 加环后还原不是解", g.isSolved())
        }
    }

    @Test
    //
    // 0.2.25 之前这里摆的是「正中对角两颗」((2,2) 红 / (3,3) 蓝)，
    // 两颗子只隔一个对角 —— **先手第一手就能把对方同化光**，
    // 15 种着法里有 5 种直接清盘。玩家看到的是「谁先手谁赢」
    // 「选了后手，AI 赢完重开还是立刻赢，切不回来」。
    //
    // 上面那条「开局两子 红先」**红灯不了**这个错：它只数子数，
    // 不管这局还能不能下。所以必须有一条专门断言"开局不是残局"。

    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    @Test
    fun `接水管成绩是过关数 越多越好`() {
        val info = Games.byId(Games.ID_PIPES)!!
        assertFalse("过关数越多越好", info.lowerIsBetter)
        assertEquals("关", info.unit)
    }
}
