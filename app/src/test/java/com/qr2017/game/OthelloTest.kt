package com.qr2017.game

import com.qr2017.game.othello.Othello
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 黑白棋规则层与三档 AI。
 *
 * 重点锁死规则里最容易错的三条：
 * 1. 夹不住不能下
 * 2. 无子可下要跳过，不是判负
 * 3. 双方都不能下才终局
 */
class OthelloTest {

    @Test
    fun `standard opening has four stones`() {
        val g = Othello()
        assertEquals(2, g.count(Othello.BLACK))
        assertEquals(2, g.count(Othello.WHITE))
        assertEquals(Othello.BLACK, g.turn)
        // 开局黑有 4 个合法点
        assertEquals(4, g.legalMoves().size)
    }

    @Test
    fun `flips require a bracket`() {
        val g = Othello()
        // 开局 (2,3) 上方是白 (3,3)... 实际标准开局黑可下 (2,3)
        val f = g.flips(2, 3, Othello.BLACK)
        assertEquals("(2,3) 应翻 1 子", 1, f.size)
        // 远离棋子的地方夹不住
        assertTrue(g.flips(0, 0, Othello.BLACK).isEmpty())
        // 已有子的位置
        assertTrue(g.flips(3, 3, Othello.BLACK).isEmpty())
    }

    @Test
    fun `cannot place where nothing flips`() {
        val g = Othello()
        assertFalse(g.place(0, 0))
        assertEquals(2, g.count(Othello.BLACK))
    }

    @Test
    fun `placing flips and switches turn`() {
        val g = Othello()
        assertTrue(g.place(2, 3))
        assertEquals(4, g.count(Othello.BLACK))
        assertEquals(1, g.count(Othello.WHITE))
        assertEquals(Othello.WHITE, g.turn)
    }

    @Test
    fun `every legal move actually flips something`() {
        val g = Othello()
        for (i in g.legalMoves()) {
            assertTrue(
                "合法点 (${i / 8},${i % 8}) 一个子都翻不到",
                g.flips(i / 8, i % 8, Othello.BLACK).isNotEmpty()
            )
        }
    }

    @Test
    fun `no legal move at all returns false`() {
        val g = Othello()
        // 造一个黑无子可下的局面：把棋盘清空只留两白一黑夹不成
        g.board.fill(Othello.EMPTY)
        g.board[0] = Othello.WHITE
        g.board[1] = Othello.BLACK
        g.board[56] = Othello.WHITE
        assertFalse(g.canPlay(Othello.BLACK))
    }

    @Test
    fun `pass happens when opponent has no move`() {
        val g = Othello()
        // 构造「白被贴边封死、黑仍有子可下」的局面：
        //   白 (0,3) 与 (7,3)；黑在同行左侧铺满 (0,0..2)、(7,0..2)
        // 白翻不回来 —— 想从右边翻，紧邻的就是自己的子，中间没有黑子可夹。
        g.board.fill(Othello.EMPTY)
        g.board[3] = Othello.WHITE                       // (0,3)
        g.board[8 * 7 + 3] = Othello.WHITE               // (7,3)
        for (c in 0..2) {
            g.board[c] = Othello.BLACK                   // (0,0..2)
            g.board[8 * 7 + c] = Othello.BLACK           // (7,0..2)
        }
        g.turn = Othello.BLACK
        assertFalse("这个局面白应当无子可下", g.canPlay(Othello.WHITE))

        // 黑下 (0,4) 夹掉 (0,3)；此后白只剩 (7,3)，依然被封死
        assertTrue(g.place(0, 4))
        assertFalse("白仍应无子可下", g.canPlay(Othello.WHITE))
        assertEquals("白无子可下时应跳过，仍由黑走", Othello.BLACK, g.turn)
        assertEquals(Othello.WHITE, g.lastSkipped)
        assertFalse("黑还能下 (7,4)，不该判终局", g.isOver)
    }

    @Test
    fun `game over when both sides stuck`() {
        val g = Othello()
        g.board.fill(Othello.BLACK)
        // 只留一个白子在角落，黑占满其余：白无处可下，黑也无处可下
        g.board[0] = Othello.WHITE
        g.turn = Othello.BLACK
        assertFalse(g.canPlay(Othello.BLACK))
        assertFalse(g.canPlay(Othello.WHITE))
        assertEquals(Othello.BLACK, g.winner())
    }

    @Test
    fun `winner compares counts`() {
        val g = Othello()
        g.board.fill(Othello.BLACK)
        g.board[0] = Othello.WHITE
        g.board[1] = Othello.WHITE
        assertEquals(Othello.BLACK, g.winner())

        g.board.fill(Othello.WHITE)
        g.board[0] = Othello.BLACK
        assertEquals(Othello.WHITE, g.winner())

        g.board.fill(Othello.EMPTY)
        g.board[0] = Othello.BLACK
        g.board[1] = Othello.WHITE
        assertEquals("各一子应平局", 0, g.winner())
    }

    @Test
    fun `corner is never lost`() {
        // 角上的子在任何方向都夹不到它，是"稳定子"
        val g = Othello()
        g.board.fill(Othello.EMPTY)
        g.board[0] = Othello.BLACK
        g.turn = Othello.WHITE
        // 白怎么下都翻不掉 (0,0)
        for (i in 0 until 64) {
            if (g.board[i] != Othello.EMPTY) continue
            val f = g.flips(i / 8, i % 8, Othello.WHITE)
            assertFalse("白下 (${i / 8},${i % 8}) 翻掉了角", f.contains(0))
        }
    }

    @Test
    fun `every ai level returns a legal move`() {
        for (level in 0..2) {
            val g = Othello()
            val mv = g.aiMove(level)
            assertTrue("level=$level 返回非法位置 $mv", mv in 0 until 64)
            assertTrue(
                "level=$level 下了夹不住的位置",
                g.flips(mv / 8, mv % 8, Othello.BLACK).isNotEmpty()
            )
        }
    }

    @Test
    fun `normal and hard ai take a corner when offered`() {
        // 角是永久子，普通/困难档的估值里角权重最高。
        // 简单档是**故意随机**的（在"翻得差不多"的点里随机挑），
        // 不能要求它抢角，否则就是逼 AI 装聪明。
        for (level in intArrayOf(1, 2)) {
            val g = Othello()
            g.board.fill(Othello.EMPTY)
            // (0,0) 可下：右邻白、再右黑
            g.board[1] = Othello.WHITE
            g.board[2] = Othello.BLACK
            // 再给一个「不那么好」的选择：(4,3) 可下，翻 1 子
            g.board[8 * 4 + 4] = Othello.WHITE
            g.board[8 * 4 + 5] = Othello.BLACK
            g.turn = Othello.BLACK

            assertTrue(g.flips(0, 0, Othello.BLACK).isNotEmpty())
            assertEquals(
                "level=$level 没抢角，反而下了别的",
                0, g.aiMove(level)
            )
        }
    }

    @Test
    fun `ai 能为指定的一方走棋`() {
        // 玩家可以选先手/后手，所以 AI 既可能执黑也可能执白。
        // 之前所有测试都走 aiMove(level) 的默认参数 = 当前行棋方，
        // 传「白方」这条路一次都没验过 —— 而它正是「玩家选先手」时的真实路径。
        for (level in 0..2) {
            val g = Othello()
            // 黑先走一步，轮到白
            assertTrue(g.place(2, 3))
            assertEquals(Othello.WHITE, g.turn)
            val mv = g.aiMove(level, Othello.WHITE)
            assertTrue("level=$level 白方返回非法位置 $mv", mv in 0 until 64)
            assertTrue(
                "level=$level 白方下了夹不住的位置 (${mv / 8},${mv % 8})",
                g.flips(mv / 8, mv % 8, Othello.WHITE).isNotEmpty()
            )
        }
    }

    @Test
    fun `easy ai still makes a legal move`() {
        // 简单档的价值在于"像个不太会玩的人"，不是"会送死"：
        // 任何时候都必须落在合法点上。
        repeat(20) { seed ->
            val g = Othello()
            repeat(6) {
                val mv = g.aiMove(0)
                if (mv < 0) return@repeat
                assertTrue(
                    "简单档下了夹不住的位置 (${mv / 8},${mv % 8})",
                    g.flips(mv / 8, mv % 8, g.turn).isNotEmpty()
                )
                g.place(mv / 8, mv % 8)
            }
        }
    }

    @Test
    fun `hard ai answers in reasonable time`() {
        val g = Othello()
        // 走十几步造中盘
        repeat(12) {
            val mv = g.aiMove(1)
            if (mv < 0) return@repeat
            g.place(mv / 8, mv % 8)
        }
        val t0 = System.currentTimeMillis()
        g.aiMove(2)
        val ms = System.currentTimeMillis() - t0
        assertTrue("困难档思考 $ms ms，超过 3000ms 用户会以为卡死", ms < 3000)
    }

    @Test
    fun `ai state is fully restored after thinking`() {
        // AI 内部会临时改棋盘，算完必须一字不差地还回来
        val g = Othello()
        g.place(2, 3)
        val snapshot = g.board.copyOf()
        val turn = g.turn
        val plies = g.plies
        g.aiMove(2)
        assertEquals("AI 思考后棋盘没还原", snapshot.toList(), g.board.toList())
        assertEquals(turn, g.turn)
        assertEquals(plies, g.plies)
    }

    @Test
    fun `serialize roundtrip`() {
        val g = Othello()
        g.place(2, 3)
        g.place(2, 2)
        val text = g.serialize()

        val h = Othello()
        assertTrue(h.deserialize(text))
        assertEquals(g.board.toList(), h.board.toList())
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
    }

    @Test
    fun `deserialize rejects bad data`() {
        val g = Othello()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("8|1|0"))
        // 尺寸不对
        assertFalse(g.deserialize("9|1|0|" + "0".repeat(81)))
        // 格子数不对
        assertFalse(g.deserialize("8|1|0|" + "0".repeat(63)))
        // 非法字符
        assertFalse(g.deserialize("8|1|0|" + "9".repeat(64)))
        // 子太少（开局就有 4 子）
        assertFalse(g.deserialize("8|1|0|" + "0".repeat(64)))
    }
}
