package com.qr2017.game

import com.qr2017.game.amazons.Amazons
import com.qr2017.game.hex.Hex
import com.qr2017.game.pentago.Pentago
import com.qr2017.game.tictactoe.TicTacToe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.2.32 新增四款棋盘游戏（井字棋 / 六角棋 / 亚马逊棋 / Pentago）的规则层。
 *
 * 这里刻意**不测 AI 强弱**（那要靠对局统计，单测里说不清），
 * 只钉三类错：
 * 1. **胜负判定**——错一格就整局白下；
 * 2. **失败不留副作用**——联机重放的前提，破了就两边分叉；
 * 3. **几何/编号**——旋转方向、六向邻接、座位映射，这三处写错都不崩溃。
 */
class NewFourGamesTest {

    // ---------------------------------------------------------------- 井字棋

    @Test
    fun `井字棋横竖斜都算赢`() {
        for (line in TicTacToe.LINES) {
            val g = TicTacToe()
            // 直接摆盘：X 占 line[0]、line[1]，O 占两个无关格
            val oCells = (0 until 9).filter { it !in line }.take(2)
            g.place(line[0] / 3, line[0] % 3)
            g.place(oCells[0] / 3, oCells[0] % 3)
            g.place(line[1] / 3, line[1] % 3)
            g.place(oCells[1] / 3, oCells[1] % 3)
            g.place(line[2] / 3, line[2] % 3)
            assertEquals("线 $line 应判 X 赢", TicTacToe.X, g.winner)
            assertEquals("赢的那三格要标出来", line.toList(), g.winCells!!.toList())
        }
    }

    /**
     * 60 手兜底判和。
     *
     * ⚠ 这条棋谱是**机器搜出来的**（双方都避开直接连三），不能用脑子编 ——
     * 手写序列几乎必然在中途就成线，测试会变成「永远等不到判和」。
     */
    @Test
    fun `井字棋六十手内没连成是和棋`() {
        val g = TicTacToe()
        val seq = listOf(
            6, 7, 0, 4, 8, 3, 2, 6, 7, 5, 4, 0, 3, 2, 6, 7, 8, 4, 0, 5,
            1, 6, 7, 3, 2, 8, 4, 1, 0, 7, 5, 3, 8, 6, 1, 2, 0, 7, 5, 8,
            3, 1, 6, 2, 7, 4, 0, 8, 1, 3, 5, 7, 4, 0, 2, 8, 3, 1, 6, 7
        )
        for ((k, i) in seq.withIndex()) {
            assertTrue("第 ${k + 1} 手（格 $i）应能落", g.place(i / 3, i % 3))
            if (g.winner != 0) {
                throw AssertionError("第 ${k + 1} 手就成线了，棋谱不该这样")
            }
        }
        assertEquals("应走满 60 手", 60, g.moves)
        assertTrue("应判和", g.draw)
        assertEquals("没人赢", 0, g.winner)
        assertEquals("X 三子", 3, g.countOf(TicTacToe.X))
        assertEquals("O 三子", 3, g.countOf(TicTacToe.O))
    }

    /**
     * 每方最多 3 颗子：落第 4 颗时，自己**最早**那颗必须消失。
     *
     * 这条是本次改规则的核心 —— 旧版九格下满必和、永远赢不了，
     * 就是因为它不允许「子离场」。
     */
    @Test
    fun `井字棋第四子会挤掉自己最早那颗`() {
        val g = TicTacToe()
        g.place(0, 0)   // X 落 0
        g.place(1, 0)   // O 落 3
        g.place(0, 1)   // X 落 1
        g.place(1, 1)   // O 落 4
        g.place(1, 2)   // X 落 5
        g.place(2, 2)   // O 落 8
        assertEquals("X 已有三子", 3, g.countOf(TicTacToe.X))

        assertTrue("第四子应能落", g.place(2, 0))       // X 落 6
        assertEquals("被挤掉的应是 X 最早的 0", 0, g.vanished)
        assertEquals("0 格必须空", TicTacToe.EMPTY, g.board[0])
        assertEquals("盘上仍只有三子", 3, g.countOf(TicTacToe.X))
        assertEquals("新子落在 6", TicTacToe.X, g.board[6])
        assertEquals("1 和 5 都还在", TicTacToe.X, g.board[1])
        assertEquals("1 和 5 都还在", TicTacToe.X, g.board[5])
        assertEquals("这手没连成", 0, g.winner)
    }

    /**
     * 顺序硬规则：**先挤掉最早的子，再判胜**。
     *
     * 构造让两种顺序给出不同答案：
     * X 盘上是 0、1、5（队列 [0,1,5]），再落 2 ——
     *   · 先挤后判：0 离场，剩 1、2、5，没连成；
     *   · 先判后挤：会看到 0、1、2 连成一条，误判 X 赢。
     *
     * 实测这条顺序差着 4 手杀距（先判后挤是先手 9 手杀，先挤后判是 13 手），
     * 写反了不会崩，只会让先手更强 —— 所以必须显式钉住。
     */
    @Test
    fun `井字棋先挤后判-被挤的子不参与判胜`() {
        val g = TicTacToe()
        g.place(0, 0)   // X 落 0
        g.place(1, 0)   // O 落 3
        g.place(0, 1)   // X 落 1
        g.place(1, 1)   // O 落 4
        g.place(1, 2)   // X 落 5
        g.place(2, 2)   // O 落 8

        assertTrue("第四子应能落", g.place(0, 2))       // X 落 2，挤掉 0
        assertEquals("0 必须先离场", 0, g.vanished)
        assertEquals("0 已离场，就不该判赢", 0, g.winner)
        assertFalse("也不该终局", g.isOver)
        assertNull("没有赢线", g.winCells)
    }

    @Test
    fun `井字棋落子后不能改`() {
        val g = TicTacToe()
        assertTrue(g.place(1, 1))
        assertFalse("占位格要拒绝", g.place(1, 1))
        assertFalse("越界要拒绝", g.place(3, 0))
    }

    /**
     * 困难档**算得完**：当它执先手时，随机玩家一局都赢不了。
     *
     * 为什么把「不输」改成「执先手必胜」：
     * 这套规则下**先手必胜**（杀距 13 手，两个独立算法互验过）。
     * 所以「AI 执后手也不输」在数学上做不到 —— 玩家走对了就该赢。
     * 能站得住脚的断言是：AI 执先（X）时对随机对手**全胜**。
     *
     * 这个测试同时兜住三件事：①求解表建得出来；②查表选点合法；
     * ③AI 真能抓住随机玩家的每一个错。
     */
    @Test
    fun `井字棋困难档执先手必胜`() {
        assertTrue("求解表应能建起来", com.qr2017.game.tictactoe.TicTacToeTable.ready())
        assertEquals("空盘先手应为必胜", 1, com.qr2017.game.tictactoe.TicTacToeTable.valueOfEmptyBoard())

        val rng = kotlin.random.Random(20261205)
        repeat(30) { round ->
            val g = TicTacToe(rng)
            var guard = 0
            while (!g.isOver && guard < 60) {
                guard++
                if (g.turn == TicTacToe.X) {
                    val m = g.aiMove(2, TicTacToe.X)
                    assertTrue("AI 选点必须合法（第 $round 局）", m in 0 until 9)
                    g.place(m / 3, m % 3)
                } else {
                    // 玩家（O）随便下
                    val empty = (0 until 9).filter { g.board[it] == TicTacToe.EMPTY }
                    if (empty.isEmpty()) break
                    val i = empty[rng.nextInt(empty.size)]
                    g.place(i / 3, i % 3)
                }
            }
            assertEquals("AI 执先手应赢下每一局（第 $round 局）", TicTacToe.X, g.winner)
        }
    }

    /**
     * 存档往返。
     *
     * ⚠ 这里专门覆盖**已经有赢家**的局面：`winCells` 不是存档字段，
     * 而是读档时按盘面重新推出来的。推错了不会崩，只会让高亮线消失，
     * 所以必须显式断言它。
     */
    @Test
    fun `井字棋存档往返一致`() {
        val g = TicTacToe()
        // X: 0,1,2 一条横线；O: 3,4 陪跑 → X 赢
        g.place(0, 0); g.place(1, 0)
        g.place(0, 1); g.place(1, 1)
        g.place(0, 2)
        assertTrue("应已成局", g.isOver)
        val line = g.winCells
        assertNotNull("赢线应记下来", line)

        val back = TicTacToe()
        assertTrue("读档应成功", back.deserialize(g.serialize()))
        assertEquals(g.serialize(), back.serialize())
        assertEquals("赢线要一起恢复", line!!.toList(), back.winCells!!.toList())
    }

    /** 没赢家的局面也要能往返（winCells 应为 null，不能崩）。 */
    @Test
    fun `井字棋存档往返-未分胜负`() {
        val g = TicTacToe()
        g.place(0, 0); g.place(1, 1)
        val back = TicTacToe()
        assertTrue(back.deserialize(g.serialize()))
        assertEquals(g.serialize(), back.serialize())
        assertEquals("还没赢家", null, back.winCells)
    }

    @Test
    fun `井字棋读档拒绝不合法局面`() {
        val g = TicTacToe()
        // 段数不对（旧格式）
        assertFalse("段数不对要拒绝", g.deserialize("2|0|0|3|111000000"))
        // 盘上 X 有 3 颗，但 px 说只落过 1 手 —— 不可能
        assertFalse(
            "子数与落子数对不上要拒绝",
            g.deserialize("2|0|0|3|1|2|012|345|112112000")
        )
        // 轮次与手数奇偶不符：走 3 手该轮到 O(2)
        assertFalse(
            "轮次奇偶不对要拒绝",
            g.deserialize("1|0|0|3|2|1|01.|3..|112112000")
        )
        // 正常局面要能读
        val ok = TicTacToe()
        ok.place(0, 0); ok.place(1, 1)
        assertTrue("合法的要能读", TicTacToe().deserialize(ok.serialize()))
    }

    // ---------------------------------------------------------------- 六角棋

    /**
     * 六角棋的六个邻居必须真的对称。
     *
     * 判据：`(r,c)` 的邻居里包含 `(x,y)` ⟺ `(x,y)` 的邻居里包含 `(r,c)`。
     * 少一个方向不会崩溃，只会让某条斜线"看着连着却不通"。
     */
    @Test
    fun `六角棋邻接是对称的`() {
        val n = 11
        for (r in 0 until n) {
            for (c in 0 until n) {
                for (d in Hex.DIRS) {
                    val rr = r + d[0]
                    val cc = c + d[1]
                    if (rr !in 0 until n || cc !in 0 until n) continue
                    val back = Hex.DIRS.any { it[0] == -d[0] && it[1] == -d[1] }
                    assertTrue("($r,$c)→($rr,$cc) 没有反向边", back)
                }
            }
        }
        assertEquals("必须是六个方向", 6, Hex.DIRS.size)
    }

    /** 先手从上边一路通到下边就该赢。 */
    @Test
    fun `六角棋上下连通即胜`() {
        val g = Hex()
        // 走一列，全是先手（SOUTH）。中间穿插对手的子，放在不相干的位置。
        var expectWin = false
        for (r in 0 until g.size) {
            assertTrue("先手落 ($r,0)", g.place(r, 0))
            if (r < g.size - 1) {
                // 对手随便下在不挡路的地方
                assertTrue(g.place(r, 5))
            } else {
                expectWin = true
            }
        }
        assertTrue(expectWin)
        assertEquals("先手连通应判赢", Hex.SOUTH, g.winner)
        assertTrue(g.connected(Hex.SOUTH))
    }

    /** 先手只连了一半，不能算赢。 */
    @Test
    fun `六角棋没连通不判赢`() {
        val g = Hex()
        for (r in 0 until 5) {
            g.place(r, 0)
            g.place(r, 5)
        }
        assertEquals("还没通到底不该赢", 0, g.winner)
        assertFalse(g.connected(Hex.SOUTH))
        assertFalse("恒不和棋", g.draw)
    }

    @Test
    fun `六角棋存档往返一致`() {
        val g = Hex()
        g.place(0, 0); g.place(1, 1); g.place(2, 3)
        val back = Hex()
        assertTrue(back.deserialize(g.serialize()))
        assertEquals(g.serialize(), back.serialize())
    }

    // ---------------------------------------------------------------- 亚马逊棋

    @Test
    fun `亚马逊开局十六颗子摆对`() {
        val g = Amazons()
        assertEquals("四只 A", 4, g.board.count { it == Amazons.A })
        assertEquals("四只 B", 4, g.board.count { it == Amazons.B })
        assertEquals("先手是 A", Amazons.A, g.turn)
        assertEquals("开局没箭", 0, g.board.count { it == Amazons.ARROW })
    }

    /** 一行直走：射箭后箭成为永久障碍。 */
    @Test
    fun `亚马逊走一格射一箭`() {
        val g = Amazons()
        val from = Amazons.START_A[0][0] * g.size + Amazons.START_A[0][1]   // (3,0)
        val to = 3 * g.size + 5                                             // (3,5)
        val arrow = 3 * g.size + 8                                          // (3,8)
        assertTrue("走子应成功", g.play(from, to, arrow))
        assertEquals("原位置应空了", Amazons.EMPTY, g.board[from])
        assertEquals("亚马逊应到 (3,5)", Amazons.A, g.board[to])
        assertEquals("箭要留在 (3,8)", Amazons.ARROW, g.board[arrow])
        assertEquals("轮到 B", Amazons.B, g.turn)
    }

    /**
     * 失败的一手不能留副作用。
     *
     * 走子合法、射箭落在自己的子上 —— 必须整手回退。
     */
    @Test
    fun `亚马逊非法一手完全回退`() {
        val g = Amazons()
        val before = g.serialize()
        val from = Amazons.START_A[0][0] * g.size + Amazons.START_A[0][1]
        // 箭射到 (3,0)，也就是刚离开的格子 —— 现在是空的，合法。
        // 改用射到自己的另一只亚马逊 (9,3) 上：不可通行。
        val occupiedByA = Amazons.START_A[1][0] * g.size + Amazons.START_A[1][1]
        assertFalse("箭落在自己的子上应拒绝", g.play(from, from + 1, occupiedByA))
        assertEquals("失败的一手不能改局面", before, g.serialize())
    }

    /**
     * 亚马逊不能穿过子。
     *
     * 从 (3,0) 往左下方 (0,3) 是一条对角线，路上经过 (2,1)、(1,2) ——
     * 先把 (1,2) 用箭堵上，这条线就走不通了；同一条线上更远的 (0,3)
     * 也必须判定不可达（不能"跳过"障碍落到后面）。
     */
    @Test
    fun `亚马逊不能穿过子`() {
        val g = Amazons()
        val from = 3 * g.size + 0
        val beyond = 0 * g.size + 3
        // 空盘时可达
        assertTrue("空盘应可达", g.reachable(from, beyond))
        // 堵住中间
        g.board[1 * g.size + 2] = Amazons.ARROW
        assertFalse("被子挡住就走不到", g.reachable(from, beyond))
    }

    /** 被困死的一方判负。构造一个只剩一条路的 B，然后把它堵上。 */
    @Test
    fun `亚马逊无路可走判负`() {
        val g = Amazons()
        // 直接把盘面做成"B 全被箭围死、轮到 B"
        val cells = CharArray(g.size * g.size) { '0' }
        fun put(r: Int, c: Int, v: Char) { cells[r * g.size + c] = v }
        // A 放在角落不影响
        put(0, 0, '1')
        // B 放在 (5,5)，四周八格全箭
        put(5, 5, '2')
        for (d in Amazons.DIRS) put(5 + d[0], 5 + d[1], '3')
        assertTrue(g.deserialize("10|2|0|1|" + String(cells)))
        assertFalse("B 一步都走不了", g.canMove(Amazons.B))
        assertTrue("A 还能走", g.canMove(Amazons.A))
    }

    @Test
    fun `亚马逊存档往返一致`() {
        val g = Amazons()
        val m = g.allMoves().first()
        g.play(m[0], m[1], m[2])
        val back = Amazons()
        assertTrue(back.deserialize(g.serialize()))
        assertEquals(g.serialize(), back.serialize())
    }

    // ---------------------------------------------------------------- Pentago

    /**
     * 旋转的四条边必须闭合：同一象限顺时针转四次回到原样。
     *
     * 这条能同时抓住"方向写反"和"下标算错"两类错 ——
     * 写反的话转四次会得到镜像，不是原样。
     */
    @Test
    fun `Pentago 顺时针转四次回到原样`() {
        val b = IntArray(36) { it % 3 }
        var cur = b.copyOf()
        repeat(4) { cur = Pentago.rotateQuad(cur, 6, 1, Pentago.CW) }
        assertEquals("转四次应还原", b.toList(), cur.toList())

        var ccw = b.copyOf()
        repeat(4) { ccw = Pentago.rotateQuad(ccw, 6, 1, Pentago.CCW) }
        assertEquals("逆时针四次也应还原", b.toList(), ccw.toList())
    }

    /** 顺时针一次 = 逆时针三次。 */
    @Test
    fun `Pentago 顺逆互为反操作`() {
        val b = IntArray(36) { it }
        for (q in 0..3) {
            val cw = Pentago.rotateQuad(b, 6, q, Pentago.CW)
            val ccwBack = Pentago.rotateQuad(cw, 6, q, Pentago.CCW)
            assertEquals("q=$q 顺时针再逆时针应还原", b.toList(), ccwBack.toList())
        }
    }

    /** 四个象限互不重叠 —— 转一个不能动到别的。 */
    @Test
    fun `Pentago 只转自己那个象限`() {
        val b = IntArray(36) { it }
        val out = Pentago.rotateQuad(b, 6, 0, Pentago.CW)
        // 右上 / 左下 / 右下 三块必须原封不动
        for (r in 0 until 6) {
            for (c in 0 until 6) {
                val inQuad0 = r < 3 && c < 3
                if (!inQuad0) {
                    assertEquals("($r,$c) 不该被 q=0 的旋转影响", b[r * 6 + c], out[r * 6 + c])
                }
            }
        }
    }

    /**
     * 一回合不能只放子不转身：`play` 完成之后必须已经转过了。
     *
     * 用一颗孤子做示踪：放在 (0,0) 再转左上顺时针，
     * 那颗子应该出现在 (0,2) 而不是原地。
     */
    @Test
    fun `Pentago 一回合内必须完成旋转`() {
        val g = Pentago()
        assertTrue(g.play(0, 0, 0, Pentago.CW))
        // (0,0) 已空，(0,2) 应有一颗先手子
        assertEquals("原位置应空了", Pentago.EMPTY, g.at(0, 0))
        assertEquals("旋转后应到 (0,2)", Pentago.W, g.at(0, 2))
    }

    @Test
    fun `Pentago 成五判胜`() {
        val g = Pentago()
        // 直接摆一个"W 已连五"的盘面，轮到 W
        val cells = CharArray(36) { '0' }
        for (c in 0..4) cells[0 * 6 + c] = '1'   // 第一行前五格
        assertTrue(g.deserialize("6|1|1|0|5|" + String(cells)))
        assertTrue("应认成五", g.hasFive(Pentago.W))
    }

    @Test
    fun `Pentago 落子点被占要拒绝`() {
        val g = Pentago()
        assertTrue(g.play(0, 0, 0, Pentago.CW))
        // (0,0) 现在空了（被转走了），但 (0,2) 有子 —— 不能放
        assertFalse("有子的格子要拒绝", g.play(0, 2, 1, Pentago.CW))
        assertFalse("q 越界要拒绝", g.play(5, 5, 4, Pentago.CW))
        assertFalse("dir 只能是 ±1", g.play(5, 5, 0, 0))
    }

    @Test
    fun `Pentago 存档往返一致`() {
        val g = Pentago()
        g.play(2, 2, 1, Pentago.CCW)
        g.play(3, 3, 2, Pentago.CW)
        val back = Pentago()
        assertTrue(back.deserialize(g.serialize()))
        assertEquals(g.serialize(), back.serialize())
    }

    // ---------------------------------------------------------------- 通用

    /**
     * 四款新游戏的 AI 都必须能在开局走出一手，且那一手是合法的。
     *
     * 「AI 返回了一个非法着法」在界面上表现为"想了半天什么也没发生"，
     * 而这种错不会抛异常，只会静默卡住 —— 所以每个游戏都验一遍。
     */
    @Test
    fun `四款新游戏的 AI 开局都有合法着法`() {
        // 井字棋
        run {
            val g = TicTacToe()
            for (lv in 0..2) {
                val m = g.aiMove(lv, TicTacToe.X)
                assertTrue("井字棋 lv$lv 返回越界 $m", m in 0 until 9)
                assertTrue("井字棋 lv$lv 应能落", g.place(m / 3, m % 3))
                g.reset()
            }
        }
        // 六角棋
        run {
            val g = Hex()
            for (lv in 0..2) {
                val m = g.aiMove(lv, Hex.SOUTH)
                assertTrue("六角棋 lv$lv 返回越界 $m", m in 0 until 121)
                assertTrue("六角棋 lv$lv 应能落", g.place(m / g.size, m % g.size))
                g.reset()
            }
        }
        // 亚马逊棋
        run {
            val g = Amazons()
            for (lv in 0..2) {
                val m = g.aiMove(lv, Amazons.A)
                assertNotNull("亚马逊 lv$lv 返回 null", m)
                assertTrue("亚马逊 lv$lv 应能走", g.play(m!![0], m[1], m[2]))
                g.reset()
            }
        }
        // Pentago
        run {
            val g = Pentago()
            for (lv in 0..2) {
                val m = g.aiMove(lv, Pentago.W)
                assertNotNull("Pentago lv$lv 返回 null", m)
                assertTrue("Pentago lv$lv 应能走", g.play(m!![0], m[1], m[2], m[3]))
                g.reset()
            }
        }
    }

    /** 终局之后 AI 不能再出招（否则界面会卡在"AI 思考中"永远出不来）。 */
    @Test
    fun `终局后 AI 返回空`() {
        val t = TicTacToe()
        t.place(0, 0); t.place(1, 0); t.place(0, 1); t.place(1, 1); t.place(0, 2)
        assertTrue(t.isOver)
        assertEquals("终局不该再出招", -1, t.aiMove(1, TicTacToe.O))
    }
}
