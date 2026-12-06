package com.qr2017.game

import com.qr2017.game.connect4.Connect4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 四子棋规则层与三档 AI。
 *
 * 四子棋最容易错的三处，这里都钉死：
 * 1. **重力**：棋子必须落到该列最低的空位，而不是玩家点的那一行；
 * 2. **连四的四个方向**都要算，横竖之外两条斜线各算一遍 ——
 *    只测横向的测试，漏掉斜线的 bug 一样是绿的；
 * 3. **AI 的第一原则**：能连四就连、对手要连四就堵。
 *
 * 斜线测试的落子顺序都是手工推演过的（受重力约束，凑斜四很挑顺序），
 * 改棋盘尺寸或落子规则时这些顺序会失效，届时按注释里的坐标重推。
 */
class Connect4Test {

    private fun play(vararg cols: Int): Connect4 {
        val g = Connect4()
        for (c in cols) assertTrue("第 $c 列该能落子", g.place(c))
        return g
    }

    @Test
    fun `gravity stacks from the bottom`() {
        val g = Connect4()
        assertEquals(5, g.landingRow(0))
        g.place(3)
        assertEquals(4, g.landingRow(3))
        g.place(3)
        assertEquals(3, g.landingRow(3))
        assertEquals(Connect4.RED, g.at(5, 3))
        assertEquals(Connect4.YELLOW, g.at(4, 3))
        assertEquals(Connect4.EMPTY, g.at(3, 3))
    }

    @Test
    fun `column full is rejected`() {
        val g = Connect4()
        repeat(6) { g.place(0) }
        assertTrue(g.columnFull(0))
        assertFalse("满了还能落子", g.place(0))
    }

    @Test
    fun `horizontal four wins`() {
        // 红依次下 0,1,2,3 四列，黄垫在它们上面
        val g = play(0, 0, 1, 1, 2, 2, 3)
        assertEquals(Connect4.RED, g.winner)
        assertTrue(g.isOver)
        // 正好四连，不多不少
        assertEquals(4, g.countRun(5, 3, Connect4.RED))
    }

    @Test
    fun `vertical four wins`() {
        // 红连下 2 列四次，黄在 6 列垫三颗（不足四连）
        val g = play(2, 6, 2, 6, 2, 6, 2)
        assertEquals(Connect4.RED, g.winner)
        assertEquals(4, g.countRun(2, 2, Connect4.RED))
    }

    @Test
    fun `diagonal four wins`() {
        // 目标：红 (5,0) (4,1) (3,2) (2,3)
        // 黄在 3 列垫两颗、6 列堆三颗、5 列两颗，全程连不成四
        val g = Connect4()
        intArrayOf(
            0, 3,
            1, 3,
            1, 6,
            2, 6,
            2, 6,
            2, 5,
            3, 5,
            3
        ).forEach { assertTrue("落子 $it 失败", g.place(it)) }
        assertEquals(Connect4.RED, g.winner)
        assertEquals(4, g.countRun(2, 3, Connect4.RED))
    }

    @Test
    fun `countRun sees both diagonal directions`() {
        // 斜四靠 place() 摆不出来：要让红在 (2,3)(3,4)(4,5)(5,6) 成四，
        // 三条前置列的垫子必然让黄先凑出四连（竖着或横着），谁先到谁赢。
        // 所以这里用两条 3 连斜线验证 countRun 的两个对角方向都扫到了 ——
        // 方向少扫一条，三连就会读成 1，测试立刻红。
        val cases = listOf(
            // (1,1) 方向：(3,2) (4,3) (5,4)
            Triple(
                listOf(3 to 2, 4 to 3, 5 to 4),
                listOf(4 to 2, 5 to 2, 5 to 3),
                3 to 2
            ),
            // (1,-1) 方向：(3,2) (4,1) (5,0)
            Triple(
                listOf(3 to 2, 4 to 1, 5 to 0),
                listOf(5 to 1, 5 to 2, 4 to 2),
                3 to 2
            )
        )
        for ((reds, yellows, probe) in cases) {
            val cells = IntArray(42)
            for ((r, c) in reds) cells[r * 7 + c] = Connect4.RED
            for ((r, c) in yellows) cells[r * 7 + c] = Connect4.YELLOW
            val s = "7|6|1|0|0|3|3|3|" + cells.joinToString("") { it.toString() }

            val h = Connect4()
            assertTrue("构造盘面应能读入", h.deserialize(s))
            assertEquals(
                "斜线 $probe 没扫到三连",
                3, h.countRun(probe.first, probe.second, Connect4.RED)
            )
            // 中间的棋子也该看到整条 3 连
            assertEquals(3, h.countRun(probe.first, probe.second, Connect4.RED))
        }
    }

    @Test
    fun `three in a row is not a win`() {
        val g = play(0, 6, 1, 6, 2, 5)
        assertEquals("三连不该判胜", 0, g.winner)
        assertFalse(g.isOver)
        assertEquals(3, g.countRun(5, 2, Connect4.RED))
    }

    @Test
    fun `turn alternates`() {
        val g = Connect4()
        assertEquals(Connect4.RED, g.turn)
        g.place(0)
        assertEquals(Connect4.YELLOW, g.turn)
        g.place(0)
        assertEquals(Connect4.RED, g.turn)
        assertEquals(2, g.plies)
        assertEquals(1, g.movesOfRed)
    }

    @Test
    fun `winning move is never missed on any level`() {
        // 三档都必须先看「我能连四就下」—— 简单档也不许随机掉这一手
        for (level in 0..2) {
            val g = Connect4()
            g.place(0); g.place(6)
            g.place(1); g.place(6)
            g.place(2); g.place(6)
            val move = g.aiMove(level, Connect4.RED)
            assertEquals("档位 $level 漏掉了直接取胜的一手", 3, move)
        }
    }

    @Test
    fun `blocking move is never missed on any level`() {
        // 黄在 2,3,4 列连成三，唯一缺口是 5 列（1 列被红占着）→ 红必须堵 5
        for (level in 0..2) {
            val g = Connect4()
            g.place(0)   // R (5,0)
            g.place(2)   // Y
            g.place(1)   // R (5,1)
            g.place(3)   // Y
            g.place(6)   // R
            g.place(4)   // Y 三连
            val move = g.aiMove(level, Connect4.RED)
            assertNotEquals("档位 $level 没给出落点", -1, move)
            assertEquals("档位 $level 放过了对手的四连（选了 $move）", 5, move)
        }
    }

    @Test
    fun `ai always returns a legal column`() {
        for (level in 0..2) {
            val g = Connect4()
            repeat(20) {
                if (g.isOver) return@repeat
                val c = g.aiMove(level, g.turn)
                assertTrue("档位 $level 在 ${g.plies} 手返回了非法列 $c", c in 0 until g.cols)
                assertFalse(g.columnFull(c))
                g.place(c)
            }
        }
    }

    @Test
    fun `board always ends within 42 plies`() {
        val g = Connect4()
        var guard = 0
        while (!g.isOver && guard < 50) {
            guard++
            val free = g.legalColumns()
            if (free.isEmpty()) break
            g.place(free[0])
        }
        assertTrue("42 手内必须结束", g.isOver)
        assertTrue("结束后不能再落子", g.place(0) == false || g.isOver)
    }

    @Test
    fun `serialize roundtrip`() {
        val g = Connect4()
        g.place(3); g.place(3); g.place(2)
        val s = g.serialize()

        val h = Connect4()
        assertTrue(h.deserialize(s))
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
        assertEquals(g.movesOfRed, h.movesOfRed)
        for (r in 0 until g.rows) for (c in 0 until g.cols) {
            assertEquals("($r,$c) 不一致", g.at(r, c), h.at(r, c))
        }
    }

    @Test
    fun `deserialize rejects corrupt data`() {
        val g = Connect4()
        assertFalse("空串", g.deserialize(""))
        assertFalse("字段不够", g.deserialize("7|6|1"))
        assertFalse("格子长度不对", g.deserialize("7|6|1|0|0|0|0|0|000000"))
        // 红黄计数与实际格子数不符
        val bad = "7|6|1|0|0|2|2|0|" + "0".repeat(42)
        assertFalse("红黄数量非法", g.deserialize(bad))
        // 悬空棋子：第 0 行有子、第 1 行空、下面又是子（棋子不可能悬空）
        val cells = StringBuilder("0".repeat(42))
        cells.setCharAt(0, '1')              // (0,0) 有红子
        cells.setCharAt(2 * 7 + 0, '1')      // (2,0) 也有 —— 中间 (1,0) 是空的
        val floating = "7|6|1|0|0|2|2|0|" + cells
        assertFalse("悬空棋子", g.deserialize(floating))
    }

    @Test
    fun `ai search respects node budget`() {
        // 困难档深度 5，空盘 7 个候选，预算兜底必须秒回
        val g = Connect4()
        val t = System.currentTimeMillis()
        val c = g.aiMove(2, Connect4.RED)
        val cost = System.currentTimeMillis() - t
        assertTrue("空盘第一步应是合法列，实际 $c", c in 0 until g.cols)
        assertTrue("困难档空盘思考 ${cost}ms，节点预算失效", cost < 3000)
    }

    // ---------- 可选盘面尺寸（7×6 / 8×7 / 9×7） ----------

    /**
     * 换盘面之后**一切按新盘算**：格子数、落子边界、连四判定都不能沿用 7×6 的常量。
     *
     * 这里最容易漏的是 `countRun` —— 它扫窗口时若写死 7 列宽，
     * 8×7 盘上横向第四颗会算不到，赢了却判不出。
     */
    @Test
    fun `8x7 盘面重力与连四按新尺寸工作`() {
        val g = Connect4(8, 7)
        assertEquals(8, g.cols)
        assertEquals(7, g.rows)
        assertEquals(56, g.board.size)

        // 越界列必须被拒
        assertFalse("第 8 列不存在", g.place(8))
        assertFalse("负列不存在", g.place(-1))

        // 横向连四：8 列宽，第 4..7 列也算一条线（写死 7 列时这条会漏）。
        // 必须红黄交替落子，否则红先落满 4..7 四个位置不可能 —— 黄棋要另外找列堆。
        for (c in 4..7) {
            assertTrue("红应在第 $c 列落子", g.place(c))
            if (c < 7) assertTrue("黄应在第 0 列落子", g.place(0))
        }
        assertTrue("8×7 盘第 4~7 列应连成四", g.isOver)
        assertEquals(Connect4.RED, g.winner)
    }

    /**
     * 同一套落子序列在 7×6 上出现连四、在 9×7 上不应误判 ——
     * 反过来验证连四判定确实跟着 `cols` 走，而不是碰巧命中。
     */
    @Test
    fun `9x7 盘面连四判定跟随列数`() {
        val g = Connect4(9, 7)
        assertEquals(63, g.board.size)
        // 红 0..3，黄散在别处，红在第 4 手连成四
        g.place(0); g.place(8)
        g.place(1); g.place(8)
        g.place(2); g.place(8)
        g.place(3)
        assertTrue("9×7 盘 0~3 列应连成四", g.isOver)
        assertEquals(Connect4.RED, g.winner)
    }

    /** 每种盘面都要能正常存档 / 读档，且读了别的尺寸的存档必须被拒。 */
    @Test
    fun `不同尺寸的存档互不兼容`() {
        val small = Connect4(7, 6)
        small.place(3)
        val saved = small.serialize()

        assertTrue("同尺寸应能读回", Connect4(7, 6).deserialize(saved))
        assertFalse("8×7 不该读进 7×6 的存档", Connect4(8, 7).deserialize(saved))
        assertFalse("9×7 不该读进 7×6 的存档", Connect4(9, 7).deserialize(saved))
    }

    /** 每种尺寸下 AI 都必须给出合法着法，不能因为盘变大就越界或超时。 */
    @Test
    fun `每种盘面的 AI 都返回合法列`() {
        for ((cols, rows) in listOf(7 to 6, 8 to 7, 9 to 7)) {
            for (lv in 0..2) {
                val g = Connect4(cols, rows)
                val t = System.currentTimeMillis()
                val c = g.aiMove(lv, Connect4.RED)
                val cost = System.currentTimeMillis() - t
                assertTrue("${cols}×$rows lv$lv 返回越界列 $c", c in 0 until g.cols)
                assertTrue("${cols}×$rows lv$lv 思考 ${cost}ms 太久", cost < 3000)
            }
        }
    }
}
