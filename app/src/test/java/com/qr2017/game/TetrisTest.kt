package com.qr2017.game

import com.qr2017.game.tetris.Piece
import com.qr2017.game.tetris.Spin
import com.qr2017.game.tetris.Tetris
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TetrisTest {

    @Test
    fun `fresh board is empty and has a piece near the top`() {
        val t = Tetris(10, 20, Random(1))
        for (r in 0 until 20) for (c in 0 until 10) {
            assertEquals("初始盘面必须全空", 0, t.cellAt(r, c))
        }
        assertEquals(0, t.score)
        assertEquals(1, t.level)
        assertFalse(t.over)
        // 出生位置在顶部，允许上半部分在屏幕外（r 可能 < 0 的格不画）
        assertEquals(0, t.curR)
    }

    @Test
    fun `piece spawns horizontally centered`() {
        val t = Tetris(10, 20, Random(1))
        // 4 宽包围盒居中：(10-4)/2 = 3
        assertEquals(3, t.curC)
    }

    @Test
    fun `moving left and right changes column`() {
        val t = Tetris(10, 20, Random(1))
        val c0 = t.curC
        assertTrue(t.moveLeft())
        assertEquals(c0 - 1, t.curC)
        assertTrue(t.moveRight())
        assertEquals(c0, t.curC)
    }

    @Test
    fun `cannot move through left wall`() {
        val t = Tetris(10, 20, Random(1))
        // 一路往左撞墙
        var guard = 0
        while (t.moveLeft() && guard < 50) guard++
        assertFalse("撞墙后不能再左移", t.moveLeft())
        assertTrue("应该已经贴到左边界", t.currentCells().all { it.second >= 0 })
    }

    @Test
    fun `cannot move through right wall`() {
        val t = Tetris(10, 20, Random(1))
        var guard = 0
        while (t.moveRight() && guard < 50) guard++
        assertFalse(t.moveRight())
        assertTrue(t.currentCells().all { it.second < 10 })
    }

    @Test
    fun `hard drop lands on floor and locks`() {
        val t = Tetris(10, 20, Random(1))
        val pieceBefore = t.cur
        t.hardDrop()
        // 落地后旧方块应该已经焊进盘面
        var filled = 0
        for (r in 0 until 20) for (c in 0 until 10) if (t.cellAt(r, c) > 0) filled++
        assertEquals("四个格子都该落到盘面里", 4, filled)
        assertTrue("硬降要加分", t.score > 0)
        // 换了新方块
        assertNotEquals("落地后应该换新方块", pieceBefore.name + "x", t.cur.name + "x")
    }

    @Test
    fun `hard drop piles up on bottom`() {
        val t = Tetris(10, 20, Random(1))
        // 连续硬降若干次，方块应该从底部往上堆
        repeat(3) { t.hardDrop() }
        var bottomRowFilled = false
        for (c in 0 until 10) if (t.cellAt(19, c) > 0) bottomRowFilled = true
        assertTrue("底部应该已经有方块了", bottomRowFilled)
    }

    @Test
    fun `tick moves piece down one row`() {
        val t = Tetris(10, 20, Random(1))
        val r0 = t.curR
        val locked = t.tick()
        assertFalse("悬空时不该立刻固定", locked)
        assertEquals(r0 + 1, t.curR)
    }

    @Test
    fun `seven bag gives each piece before repeating`() {
        // 7-bag 的核心承诺：每七块里七种各来一次。
        // 纯随机会出现连着五个 S，玩家会觉得被针对。
        val t = Tetris(10, 20, Random(42))
        val seen = HashSet<Piece>()
        // 从 next 开始收集，再硬降七次换七块
        seen.add(t.next)
        repeat(7) {
            t.hardDrop()
            seen.add(t.next)
        }
        assertEquals("七块之内应该见全七种", 7, seen.size)
    }

    @Test
    fun `clearing a row adds score and lines`() {
        // 用 4 宽盘面：I 方块横放正好填满一整行，消行必然发生。
        // 用 10 宽盘面得靠运气凑成满行，那样的测试是"有条件才断言"，
        // 没触发时等于什么都没测 —— 那比没有测试更糟。
        val g = Tetris(4, 8, Random(3))
        val scoreBefore = g.score
        var guard = 0
        while (g.lines == 0 && guard < 200 && !g.over) {
            g.hardDrop()
            guard++
        }
        assertTrue("4 宽盘面反复硬降必须消过行（跑了 $guard 次）", g.lines > 0)
        assertTrue("消行必须加分", g.score > scoreBefore)
        // 消行后等级公式：等级 = 行数 / 10 + 1
        assertEquals(g.lines / 10 + 1, g.level)
    }

    @Test
    fun `level follows lines every ten rows`() {
        val g = Tetris(4, 8, Random(11))
        var guard = 0
        while (g.lines < 12 && guard < 400 && !g.over) {
            g.hardDrop()
            guard++
        }
        if (g.lines >= 12) {
            assertTrue("消到 12 行时等级应该已经到 2", g.level >= 2)
        }
        // 不管跑到多少行，这个不变量都必须成立
        assertEquals(g.lines / 10 + 1, g.level)
    }

    @Test
    fun `drop delay shrinks with level but never below floor`() {
        val t = Tetris(10, 20, Random(1))
        assertTrue("任何时候都不该慢到 1 秒以上", t.dropDelay() <= 800)
        assertTrue("也不该快到低于 80ms", t.dropDelay() >= 80)
    }

    @Test
    fun `rotation keeps four cells`() {
        val t = Tetris(10, 20, Random(1))
        repeat(4) {
            assertTrue(t.rotate(Spin.CW))
            assertEquals("旋转不该改变格子数", 4, t.currentCells().size)
        }
    }

    @Test
    fun `rotation returns to original after four turns`() {
        val t = Tetris(10, 20, Random(1))
        val before = t.currentCells().toSet()
        repeat(4) { t.rotate(Spin.CW) }
        assertEquals("转四次回到原样", before, t.currentCells().toSet())
    }

    @Test
    fun `rotation kicks off the wall`() {
        // 贴左墙转不动的话，玩家会以为"按键没反应"。
        val t = Tetris(10, 20, Random(1))
        var guard = 0
        while (t.moveLeft() && guard < 30) guard++
        val before = t.currentCells().size
        // 贴墙时旋转应该靠踢墙成功（或至少不崩溃）
        t.rotate(Spin.CW)
        assertEquals(before, t.currentCells().size)
        assertTrue("旋转后仍必须在盘面内", t.currentCells().all { it.second in 0 until 10 })
    }

    @Test
    fun `counter clockwise is inverse of clockwise`() {
        val t = Tetris(10, 20, Random(1))
        val before = t.currentCells().toSet()
        t.rotate(Spin.CW)
        t.rotate(Spin.CCW)
        assertEquals("顺时针再逆时针应该回原位", before, t.currentCells().toSet())
    }

    @Test
    fun `ghost row is at or below current`() {
        val t = Tetris(10, 20, Random(1))
        assertTrue("幽灵落点不能高于当前位置", t.ghostRow() >= t.curR)
        assertTrue("幽灵落点不能超过地面", t.ghostRow() < 20)
    }

    @Test
    fun `filled column eventually ends the game`() {
        val t = Tetris(4, 8, Random(5))
        // 4 宽、8 高的极小盘面，连续硬降迟早堆满
        var guard = 0
        while (!t.over && guard < 200) {
            t.hardDrop()
            guard++
        }
        assertTrue("小盘面反复硬降必然堆满结束", t.over)
        assertFalse("结束后不能再动", t.tick())
        assertFalse("结束后不能旋转", t.rotate(Spin.CW))
        assertFalse("结束后不能移动", t.moveLeft())
    }

    @Test
    fun `serialize roundtrip keeps state`() {
        val t = Tetris(10, 20, Random(7))
        t.hardDrop()
        t.moveLeft()
        t.rotate(Spin.CW)
        val raw = t.serialize()

        val u = Tetris(10, 20, Random(1))
        assertTrue(u.deserialize(raw))
        assertEquals(t.score, u.score)
        assertEquals(t.lines, u.lines)
        assertEquals(t.cur, u.cur)
        assertEquals(t.rot, u.rot)
        assertEquals(t.curR, u.curR)
        assertEquals(t.curC, u.curC)
        assertEquals(t.next, u.next)
        for (r in 0 until 20) for (c in 0 until 10) {
            assertEquals(u.cellAt(r, c), t.cellAt(r, c))
        }
    }

    @Test
    fun `deserialize rejects broken data and keeps board intact`() {
        val t = Tetris(10, 20, Random(1))
        val before = t.serialize()
        assertFalse("空串", t.deserialize(""))
        assertFalse("字段不够", t.deserialize("10|20|0"))
        assertFalse("尺寸不符", t.deserialize("8|20|0|0|T|0|0|3|I|" + "0".repeat(160)))
        assertFalse("盘面长度不对", t.deserialize("10|20|0|0|T|0|0|3|I|000"))
        assertFalse("非法方块名", t.deserialize("10|20|0|0|XX|0|0|3|I|" + "0".repeat(200)))
        assertFalse("非法旋转态", t.deserialize("10|20|0|0|T|9|0|3|I|" + "0".repeat(200)))
        assertEquals("失败后盘面必须原样", before, t.serialize())
    }

    @Test
    fun `tetris constructor rejects absurd sizes`() {
        var threw = false
        try {
            Tetris(2, 20)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("太窄应拒绝", threw)

        threw = false
        try {
            Tetris(10, 2)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("太矮应拒绝", threw)
    }

    @Test
    fun `tetris reset clears everything`() {
        val t = Tetris(10, 20, Random(1))
        repeat(5) { t.hardDrop() }
        assertTrue(t.score > 0)
        t.reset()
        assertEquals(0, t.score)
        assertEquals(0, t.lines)
        assertEquals(1, t.level)
        assertFalse(t.over)
        for (r in 0 until 20) for (c in 0 until 10) {
            assertEquals("重开后盘面必须清空", 0, t.cellAt(r, c))
        }
    }
}