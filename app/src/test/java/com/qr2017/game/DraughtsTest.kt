package com.qr2017.game

import com.qr2017.game.draughts.Draughts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 西洋跳棋规则层测试。
 *
 * 重点验三条最容易写错的规则：
 * 吃子强制、连跳必须走完、兵到底线升王后本回合结束。
 */
class DraughtsTest {

    private fun idx(r: Int, c: Int) = r * Draughts.N + c

    /** 只留指定棋子，其余清空。turn 默认红。 */
    private fun empty(vararg pieces: Triple<Int, Int, Int>): Draughts {
        val g = Draughts()
        g.board.fill(0)
        for ((r, c, v) in pieces) g.board[idx(r, c)] = v
        return g
    }

    @Test
    fun `开局双方各十二颗`() {
        val g = Draughts()
        assertEquals(12, g.count(Draughts.RED))
        assertEquals(12, g.count(Draughts.BLUE))
    }

    @Test
    fun `红方先手`() {
        assertEquals(Draughts.RED, Draughts().turn)
    }

    @Test
    fun `棋子只摆在深色格`() {
        val g = Draughts()
        for (r in 0 until Draughts.N) {
            for (c in 0 until Draughts.N) {
                if (g.at(r, c) != 0) {
                    assertTrue("($r,$c) 应该是深色格", g.playable(r, c))
                }
            }
        }
    }

    @Test
    fun `能吃就必须吃`() {
        // 红兵 (5,2) 可以跳吃蓝兵 (4,3) 落在 (3,4)
        // 另有红兵 (7,0) 本可以平走 (6,1)，但因为有吃子，它不能动
        val g = empty(
            Triple(5, 2, Draughts.RED_MAN),
            Triple(4, 3, Draughts.BLUE_MAN),
            Triple(7, 0, Draughts.RED_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        val quiet = g.targetsFrom(idx(7, 0))
        assertEquals("有吃子时不该能平走", 0, quiet.size)

        val cap = g.targetsFrom(idx(5, 2))
        assertTrue("应该能跳吃", cap.contains(idx(3, 4)))
    }

    @Test
    fun `没有吃子时可以平走`() {
        val g = empty(
            Triple(5, 2, Draughts.RED_MAN),
            Triple(7, 0, Draughts.RED_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        val t = g.targetsFrom(idx(7, 0))
        assertTrue("(7,0) 应该能走到 (6,1)", t.contains(idx(6, 1)))
    }

    @Test
    fun `跳吃会吃掉中间的棋子`() {
        val g = empty(
            Triple(5, 2, Draughts.RED_MAN),
            Triple(4, 3, Draughts.BLUE_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        assertEquals(2, g.count(Draughts.BLUE))
        assertTrue(g.move(idx(5, 2), idx(3, 4)))
        assertEquals("蓝兵应该被吃掉", 1, g.count(Draughts.BLUE))
    }

    @Test
    fun `连跳必须走完`() {
        // (5,0) 跳吃 (4,1) 落 (3,2)，再跳吃 (2,3) 落 (1,4)
        val g = empty(
            Triple(5, 0, Draughts.RED_MAN),
            Triple(4, 1, Draughts.BLUE_MAN),
            Triple(2, 3, Draughts.BLUE_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        assertTrue(g.move(idx(5, 0), idx(3, 2)))
        assertEquals("还没跳完，应该锁在这一颗子上", idx(3, 2), g.forcedFrom)
        assertFalse("连跳没走完不该轮到对方", g.turn == Draughts.BLUE)

        assertTrue(g.move(idx(3, 2), idx(1, 4)))
        assertEquals("跳完了该放开", -1, g.forcedFrom)
        assertEquals(Draughts.BLUE, g.turn)
    }

    @Test
    fun `连跳中途不能换子`() {
        val g = empty(
            Triple(5, 0, Draughts.RED_MAN),
            Triple(4, 1, Draughts.BLUE_MAN),
            Triple(2, 3, Draughts.BLUE_MAN),
            Triple(7, 6, Draughts.RED_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        assertTrue(g.move(idx(5, 0), idx(3, 2)))
        // 另一颗红兵此刻不该能动
        assertEquals(0, g.targetsFrom(idx(7, 6)).size)
    }

    @Test
    fun `兵到底线升王`() {
        val g = empty(
            Triple(1, 0, Draughts.RED_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        assertFalse(g.isKing(g.at(1, 0)))
        assertTrue(g.move(idx(1, 0), idx(0, 1)))
        assertTrue("到顶线该升王", g.isKing(g.at(0, 1)))
    }

    @Test
    fun `升王后本回合结束`() {
        // 红兵跳进底线升王，即使还能往回跳也不许继续
        val g = empty(
            Triple(2, 1, Draughts.RED_MAN),
            Triple(1, 2, Draughts.BLUE_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        assertTrue(g.move(idx(2, 1), idx(0, 3)))
        assertTrue("跳进底线该升王", g.isKing(g.at(0, 3)))
        assertEquals("升王后不该还锁着", -1, g.forcedFrom)
    }

    @Test
    fun `王可以往回走`() {
        // 棋子必须摆在深色格 (4,3) —— 摆在浅色格上的棋子在真实对局里不存在，
        // 规则层现在也会拒掉它的落点（斜走一步不改变 r+c 的奇偶）
        val g = empty(
            Triple(4, 3, Draughts.RED_KING),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        val t = g.targetsFrom(idx(4, 3))
        // 王四个方向都行
        assertTrue("右下", t.contains(idx(5, 2)))
        assertTrue("左下", t.contains(idx(5, 4)))
        assertTrue("右上", t.contains(idx(3, 2)))
        assertTrue("左上", t.contains(idx(3, 4)))
    }

    @Test
    fun `兵不能往回走`() {
        val g = empty(
            Triple(4, 3, Draughts.RED_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        val t = g.targetsFrom(idx(4, 3))
        assertTrue("红兵应该能往上走", t.contains(idx(3, 2)))
        assertFalse("红兵不该能往回走", t.contains(idx(5, 2)))
    }

    @Test
    fun `吃光对方即胜`() {
        val g = empty(
            Triple(5, 2, Draughts.RED_MAN),
            Triple(4, 3, Draughts.BLUE_MAN)
        )
        assertTrue(g.move(idx(5, 2), idx(3, 4)))
        assertEquals(Draughts.RED, g.winner)
    }

    @Test
    fun `不能走在浅色格上`() {
        val g = empty(
            Triple(5, 2, Draughts.RED_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        // (5,3) 是浅色格
        assertFalse(g.playable(5, 3))
        assertEquals(0, g.targetsFrom(idx(5, 2)).count { it == idx(5, 3) })
    }

    @Test
    fun `存档读档往返一致`() {
        val g = Draughts()
        g.move(idx(5, 0), idx(4, 1))
        val s = g.serialize()
        val h = Draughts()
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
    }

    @Test
    fun `坏存档不崩`() {
        val g = Draughts()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|0"))
        assertFalse(g.deserialize("1|0|0|0|-1|" + "0".repeat(64)))
    }

    @Test
    fun `AI 三档都给出合法着法`() {
        for (level in 0..2) {
            val g = Draughts()
            val seq = g.aiMove(level, Draughts.RED)
            assertTrue("第 $level 档该给出着法", seq.size >= 2)
            // 逐步走，每一步都必须被规则接受
            for (k in 1 until seq.size) {
                assertTrue(
                    "第 $level 档第 $k 步不合法",
                    g.move(seq[k - 1], seq[k])
                )
            }
        }
    }

    @Test
    fun `AI 的连跳会走完整条序列`() {
        val g = empty(
            Triple(5, 0, Draughts.RED_MAN),
            Triple(4, 1, Draughts.BLUE_MAN),
            Triple(2, 3, Draughts.BLUE_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        val seq = g.aiMove(1, Draughts.RED)
        assertTrue("这段局面 AI 必须吃子", seq.size > 2)
        assertEquals("从 (5,0) 起跳", idx(5, 0), seq[0])
    }

    /**
     * 回归：王连跳时把被吃的子也清掉。
     *
     * 这个局面的关键点是**王能回头**：(4,3) 吃 (3,4) 落 (2,5)，再吃 (1,4) 落 (0,3)。
     * 修复前 `collectSequences` 在副本棋盘上推演连跳时没移走被跳过的子，
     * 于是王可以「跳过去再跳回来」反复吃同一颗，递归永不终止，
     * 最后 StackOverflowError 直接带走 App —— 用户看到的就是「玩着玩着就退出了」。
     *
     * 兵永远不会暴露这个问题（只能往前跳，天然终止），所以这个 bug 只在
     * 下到有王的局面才会碰见，也就特别难复现。
     */
    @Test
    fun `王连跳不会把被吃的子留在盘上`() {
        val g = empty(
            Triple(4, 3, Draughts.RED_KING),
            Triple(3, 4, Draughts.BLUE_MAN),
            Triple(1, 4, Draughts.BLUE_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        assertTrue(g.move(idx(4, 3), idx(2, 5)))
        assertEquals("还在连跳，应锁在新位置", idx(2, 5), g.forcedFrom)
        assertTrue(g.move(idx(2, 5), idx(0, 3)))
        assertEquals("跳完了该放开", -1, g.forcedFrom)
        // 原本 3 颗蓝子，吃掉 (3,4) 和 (1,4) 两颗
        assertEquals("被跳过的子必须真的消失", 1, g.count(Draughts.BLUE))
        assertEquals(0, g.at(3, 4))
        assertEquals(0, g.at(1, 4))
    }

    @Test
    fun `王连跳的着法序列能正常返回`() {
        // 同一个局面走 AI：修复前这里会递归到栈溢出（不是断言失败，是整条线程挂掉）
        val g = empty(
            Triple(4, 3, Draughts.RED_KING),
            Triple(3, 4, Draughts.BLUE_MAN),
            Triple(1, 4, Draughts.BLUE_MAN),
            Triple(0, 7, Draughts.BLUE_MAN)
        )
        val seq = g.aiMove(1, Draughts.RED)
        assertEquals("(4,3)→(2,5)→(0,3)，吃两颗", 3, seq.size)
        assertEquals(idx(4, 3), seq[0])
        assertEquals(idx(2, 5), seq[1])
        assertEquals(idx(0, 3), seq[2])
    }
}
