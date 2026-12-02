package com.qr2017.game

import com.qr2017.game.jungle.Jungle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 斗兽棋规则层测试。
 *
 * 重点验五条容易写错的规则：鼠下水、鼠吃象、陷阱归零、虎狮跳河、进穴即胜。
 *
 * 水域坐标记牢：`r in 3..5 && c in {1,2,4,5}` —— 中间两片 2×3 的河。
 * 写测试时最容易拿 (6,x) 当水，实际那已经是岸了。
 */
class JungleTest {

    private fun idx(r: Int, c: Int) = r * Jungle.COLS + c

    @Test
    fun `开局双方各八颗棋子`() {
        val g = Jungle()
        assertEquals(8, g.pieceCount(Jungle.RED))
        assertEquals(8, g.pieceCount(Jungle.BLUE))
    }

    @Test
    fun `红方先手`() {
        assertEquals(Jungle.RED, Jungle().turn)
    }

    @Test
    fun `鼠能下水`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(6, 1)] = Jungle.RAT       // 岸上，正上方 (5,1) 是水
        g.board[idx(0, 0)] = -Jungle.ELEPHANT
        val targets = targetsOf(g, idx(6, 1))
        assertTrue("鼠应该能进水 (5,1)", targets.contains(idx(5, 1)))
    }

    @Test
    fun `象不能下水`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(6, 1)] = Jungle.ELEPHANT  // 紧挨着水
        g.board[idx(0, 0)] = -Jungle.RAT
        val targets = targetsOf(g, idx(6, 1))
        assertFalse("象不该能进水 (5,1)", targets.contains(idx(5, 1)))
    }

    @Test
    fun `鼠能吃象`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(5, 0)] = Jungle.RAT
        g.board[idx(4, 0)] = -Jungle.ELEPHANT
        g.board[idx(0, 6)] = -Jungle.CAT       // 给蓝方留一颗能动的子，避免判困毙
        assertTrue("鼠应该能吃象", g.move(idx(5, 0), idx(4, 0)))
    }

    @Test
    fun `象不能吃鼠`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(5, 0)] = Jungle.ELEPHANT
        g.board[idx(4, 0)] = -Jungle.RAT
        val targets = targetsOf(g, idx(5, 0))
        assertFalse("象不该能吃鼠", targets.contains(idx(4, 0)))
    }

    @Test
    fun `大子能吃小子`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(5, 0)] = Jungle.LION
        g.board[idx(4, 0)] = -Jungle.CAT
        assertTrue("狮应该能吃猫", g.move(idx(5, 0), idx(4, 0)))
    }

    @Test
    fun `小子不能吃大子`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(5, 0)] = Jungle.CAT
        g.board[idx(4, 0)] = -Jungle.LION
        val targets = targetsOf(g, idx(5, 0))
        assertFalse("猫不该能吃狮", targets.contains(idx(4, 0)))
    }

    @Test
    fun `同级可以互吃`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(5, 0)] = Jungle.WOLF
        g.board[idx(4, 0)] = -Jungle.WOLF
        assertTrue("同级应该能互吃", g.move(idx(5, 0), idx(4, 0)))
    }

    @Test
    fun `站在对方陷阱里战力归零`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(0, 2)] = Jungle.ELEPHANT    // 蓝方陷阱
        assertEquals(0, g.effectiveRank(idx(0, 2)))

        // 站自己陷阱里不受影响（红方陷阱 (8,2)）
        val h = Jungle()
        h.board.fill(0)
        h.board[idx(8, 2)] = Jungle.ELEPHANT
        assertEquals(Jungle.ELEPHANT, h.effectiveRank(idx(8, 2)))
    }

    @Test
    fun `陷阱里的棋子会被小子吃掉`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(7, 3)] = -Jungle.ELEPHANT   // 蓝象踩进红方陷阱 (7,3)
        g.board[idx(6, 3)] = Jungle.CAT         // 红猫本来吃不动象
        g.board[idx(0, 0)] = -Jungle.RAT
        assertTrue("陷阱里的象应该被猫吃掉", g.move(idx(6, 3), idx(7, 3)))
    }

    @Test
    fun `进对方兽穴即胜`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(1, 3)] = Jungle.LION
        g.board[idx(8, 0)] = -Jungle.ELEPHANT
        assertTrue(g.move(idx(1, 3), idx(0, 3)))
        assertEquals(Jungle.RED, g.winner)
    }

    @Test
    fun `不能进自己的兽穴`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(7, 3)] = Jungle.LION
        g.board[idx(0, 0)] = -Jungle.ELEPHANT
        val targets = targetsOf(g, idx(7, 3))
        assertFalse("不该能进自己的穴", targets.contains(idx(8, 3)))
    }

    @Test
    fun `虎能跳河`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(3, 0)] = Jungle.TIGER      // 河边左岸
        g.board[idx(8, 6)] = -Jungle.ELEPHANT
        val targets = targetsOf(g, idx(3, 0))
        // (3,1)(3,2) 是水，(3,3) 是岸 —— 应该能跳过去
        assertTrue("虎应该能跳过河", targets.contains(idx(3, 3)))
    }

    @Test
    fun `河里有人时虎不能跳`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(3, 0)] = Jungle.TIGER
        g.board[idx(3, 1)] = Jungle.RAT        // 鼠在河里挡路
        g.board[idx(8, 6)] = -Jungle.ELEPHANT
        val targets = targetsOf(g, idx(3, 0))
        assertFalse("河里有鼠时不该能跳", targets.contains(idx(3, 3)))
    }

    @Test
    fun `水陆不相犯`() {
        val g = Jungle()
        g.board.fill(0)
        g.board[idx(3, 1)] = Jungle.RAT        // 红鼠在水里
        g.board[idx(2, 1)] = -Jungle.RAT       // 蓝鼠在岸上
        val targets = targetsOf(g, idx(3, 1))
        assertFalse("水里的鼠不该能吃岸上的子", targets.contains(idx(2, 1)))
    }

    @Test
    fun `存档读档往返一致`() {
        val g = Jungle()
        g.move(idx(6, 0), idx(5, 0))
        val s = g.serialize()
        val h = Jungle()
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
    }

    @Test
    fun `坏存档不崩`() {
        val g = Jungle()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|2"))
        assertFalse(g.deserialize("9|0|0|0|0|" + "0".repeat(63)))
    }

    @Test
    fun `AI 三档都给出合法着法`() {
        for (level in 0..2) {
            val g = Jungle()
            val m = g.aiMove(level, Jungle.RED)
            assertTrue("第 $level 档该给出着法", m >= 0)
            assertTrue("第 $level 档的着法必须合法", g.move(m / 63, m % 63))
        }
    }

    /** 取某个位置棋子的合法落点集合。 */
    private fun targetsOf(g: Jungle, from: Int): Set<Int> =
        g.legalMoves().filter { it / 63 == from }.map { it % 63 }.toSet()
}
