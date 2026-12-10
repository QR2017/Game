package com.qr2017.game

import com.qr2017.game.ludo.Ludo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * 飞行棋规则层。
 *
 * 几何那几条（路径 52 格、四家旋转对称、225 格铺满）不是"锦上添花" ——
 * 本机没有编译器也看不见真机，坐标写错时唯一能拦住的就是这些断言。
 * `tools/ludo_check.py` 是同一套断言的 Python 版，两边对不上说明有一边漂了。
 */
class LudoTest {

    // ---------- 几何 ----------

    @Test
    fun `环形路径 52 格且互不重复`() {
        assertEquals(52, Ludo.PATH.size)
        assertEquals("环形路径有重复格", 52, Ludo.PATH.toSet().size)
        assertEquals(52, Ludo.RING)
    }

    @Test
    fun `环形首尾相接且只有四处对角连接`() {
        var diag = 0
        for (i in 0 until Ludo.RING) {
            val a = Ludo.PATH[i]
            val b = Ludo.PATH[(i + 1) % Ludo.RING]
            val d = Math.abs(Ludo.row(a) - Ludo.row(b)) + Math.abs(Ludo.col(a) - Ludo.col(b))
            if (d == 2) {
                diag++
                assertEquals("第 $i 格出现意外的对角步", 4, i % 13)
            } else {
                assertEquals("第 $i 格 ${Ludo.row(a)},${Ludo.col(a)} 与下一格不相邻", 1, d)
            }
        }
        assertEquals(4, diag)
    }

    @Test
    fun `四家起点严格旋转对称`() {
        assertEquals(4, Ludo.STARTS.size)
        // 相邻两家起点沿环形差 13 格
        for (k in 1 until 4) {
            assertEquals(13, Math.floorMod(Ludo.STARTS[k] - Ludo.STARTS[k - 1], Ludo.RING))
        }
    }

    @Test
    fun `终点道四条互不重叠且各自接在自家最后一格上`() {
        val ring = Ludo.PATH.toSet()
        val all = HashSet<Int>()
        for (k in 0 until 4) {
            val h = Ludo.HOMES[k]
            assertEquals(Ludo.HOME_LEN, h.size)
            for (j in 0 until h.size) {
                val p = h[j]
                assertFalse("终点道 $p 落在环形上", p in ring)
                assertTrue("终点道 $p 重复", all.add(p))
                if (j > 0) {
                    val q = h[j - 1]
                    val d = Math.abs(Ludo.row(p) - Ludo.row(q)) + Math.abs(Ludo.col(p) - Ludo.col(q))
                    assertEquals("终点道不连续", 1, d)
                }
            }
            // 入口格：环形上「起点 + 50」
            val entry = Ludo.PATH[(Ludo.STARTS[k] + Ludo.START_RING) % Ludo.RING]
            val d = Math.abs(Ludo.row(entry) - Ludo.row(h[0])) + Math.abs(Ludo.col(entry) - Ludo.col(h[0]))
            assertEquals("玩家 $k 终点道入口不接", 1, d)
        }
    }

    @Test
    fun `十五条棋盘正好被基地 环 终点道 中心铺满`() {
        val used = HashSet<Int>()
        fun put(cell: Int, what: String) {
            assertTrue("$what 格 ${Ludo.row(cell)},${Ludo.col(cell)} 重复占用", used.add(cell))
        }
        for (k in 0 until 4) {
            val o = Ludo.BASE_ORIGIN[k]
            for (r in o[0] until o[0] + 6) for (c in o[1] until o[1] + 6) put(r * Ludo.SIZE + c, "基地")
        }
        assertEquals(144, used.size)
        for (p in Ludo.PATH) put(p, "环形")
        for (h in Ludo.HOMES) for (p in h) put(p, "终点道")
        assertEquals("环 + 终点道 + 基地 应占 216 格", 216, used.size)
        for (r in 6..8) for (c in 6..8) put(r * Ludo.SIZE + c, "中心")
        assertEquals("应正好铺满 225 格", 225, used.size)
    }

    @Test
    fun `安全格正好八个且不含终点道`() {
        assertEquals(8, Ludo.SAFE.count { it })
        val homes = Ludo.HOMES.flatMap { it.toList() }.toSet()
        for (i in 0 until Ludo.RING) {
            if (Ludo.SAFE[i]) assertFalse(Ludo.PATH[i] in homes)
        }
        // 每家起点与起点后第 8 格都是安全格
        for (s in Ludo.STARTS) {
            assertTrue(Ludo.SAFE[s % Ludo.RING])
            assertTrue(Ludo.SAFE[(s + 8) % Ludo.RING])
        }
    }

    // ---------- 起飞与终点 ----------

    @Test
    fun `只有掷 6 才能起飞`() {
        for (v in 1..5) {
            val g = Ludo()
            g.roll(v)
            assertEquals("掷 $v 不该能起飞", 0, g.legalMoves(0, v).size)
        }
        val g = Ludo()
        g.roll(6)
        val m = g.legalMoves(0, 6)
        assertEquals(4, m.size)
        assertTrue(m.all { it.from == Ludo.BASE && it.to == 0 })
    }

    @Test
    fun `终点必须正好走到 WIN 不能超过`() {
        val g = Ludo()
        // 直接摆在离终点道末端 3 格的位置（终点道第 2 格，进度 53）
        g.progress[0][0] = Ludo.WIN - 2
        assertEquals("超出终点不能走", 0, g.legalMoves(0, 3).size)
        assertEquals("正好到达可以走", 1, g.legalMoves(0, 2).size)
    }

    @Test
    fun `走满四颗子就获胜`() {
        val g = Ludo()
        for (i in 0 until 3) g.progress[0][i] = Ludo.WIN
        g.progress[0][3] = Ludo.WIN - 1
        g.roll(1)
        val res = g.play(3)
        assertNotNull(res)
        assertTrue(res!!.won)
        assertTrue(g.isOver)
        assertEquals(0, g.winner)
    }

    // ---------- 吃子 ----------

    @Test
    fun `环形非安全格上单子会被吃回基地`() {
        val g = Ludo()
        // 把玩家 1 的一颗子摆到**环形第 3 格**（玩家 0 掷 3 正好落到那里）
        g.progress[1][0] = qToReach(1, 3)
        g.progress[0][0] = 0
        g.roll(3)
        val res = g.play(0)
        assertNotNull(res)
        assertEquals(1, res!!.capturedSeat)
        assertEquals(Ludo.BASE, g.progress[1][0])
    }

    @Test
    fun `安全格上被踩不会死`() {
        val g = Ludo()
        // 玩家 1 的一颗子摆在**环形第 8 格**（玩家 0 的起点后第 8 格，安全格）
        g.progress[1][0] = qToReach(1, 8)
        g.progress[0][0] = 5
        g.roll(3)
        val res = g.play(0)
        assertNotNull(res)
        assertEquals(-1, res!!.capturedSeat)
        assertEquals(qToReach(1, 8), g.progress[1][0])
    }

    @Test
    fun `吃子奖励额外一回合`() {
        val g = Ludo()
        g.progress[1][0] = qToReach(1, 3)
        g.progress[0][0] = 0
        g.roll(3)
        val res = g.play(0)!!
        assertTrue(res.extraTurn)
        assertEquals("额外回合仍该是玩家 0", 0, g.turn)
    }

    // ---------- 路障 ----------

    @Test
    fun `双叠子既是路障也是屏障`() {
        val g = Ludo()
        // 玩家 1 两颗子叠在**环形第 4 格**上 → 路障
        val q = qToReach(1, 4)
        g.progress[1][0] = q
        g.progress[1][1] = q
        g.progress[0][0] = 0
        // 玩家 0 想走 4 步正好落到路障上 → 不能走
        assertEquals(0, g.legalMoves(0, 4).count { it.token == 0 })
        // 走 6 步要越过它 → 也不能走
        assertEquals(0, g.legalMoves(0, 6).count { it.token == 0 })
    }

    @Test
    fun `自家叠子不算路障`() {
        val g = Ludo()
        g.progress[0][0] = 4
        g.progress[0][1] = 4
        g.progress[0][2] = 0
        // 自己两子叠着，第三颗照样可以走过去落到同一格
        assertEquals(1, g.legalMoves(0, 4).count { it.token == 2 })
    }

    // ---------- 掷骰奖励与三连 6 ----------

    @Test
    fun `掷 6 给额外回合`() {
        val g = Ludo()
        g.progress[0][0] = 0
        g.roll(6)
        val res = g.play(0)!!
        assertTrue(res.extraTurn)
        assertEquals(0, g.turn)
    }

    @Test
    fun `连掷三个 6 这一轮作废并换人`() {
        val g = Ludo()
        for (i in 0 until 4) g.progress[0][i] = 0
        g.roll(6); g.play(0)
        assertEquals(0, g.turn)
        g.roll(6); g.play(1)
        assertEquals(0, g.turn)
        val code = g.roll(6)
        assertEquals("第三个 6 应作废", 2, code)
        assertEquals("应换到下一家", 1, g.turn)
        assertEquals("骰子应清空", 0, g.dice)
    }

    @Test
    fun `没有可走的子会自动换人`() {
        val g = Ludo()
        // 四颗全在基地，掷 3 谁都动不了
        val code = g.roll(3)
        assertEquals(1, code)
        assertEquals(1, g.turn)
    }

    // ---------- 双人局 ----------

    @Test
    fun `双人局只坐对角两家`() {
        val g = Ludo(twoPlayer = true)
        assertArrayEqualsInt(intArrayOf(0, 2), g.seats)
        assertEquals(0, g.turn)
        g.roll(1) // 无子可走（掷 1 不能起飞）→ 换人
        assertEquals(2, g.turn)
        g.roll(1)
        assertEquals("只在对角两家间轮换", 0, g.turn)
    }

    @Test
    fun `双人局不会出现另两家的子`() {
        val g = Ludo(twoPlayer = true)
        assertTrue(g.progress[1].all { it == Ludo.BASE })
        assertTrue(g.progress[3].all { it == Ludo.BASE })
    }

    // ---------- AI ----------

    @Test
    fun `AI 每一档都只返回合法着法`() {
        val rng = Random(7)
        for (level in 0..2) {
            for (seed in 0 until 40) {
                val g = Ludo()
                g.rng = Random(seed.toLong())
                var guard = 0
                var spins = 0
                while (!g.isOver && guard < 4000) {
                    spins++
                    assertTrue("空转太多，规则可能卡死", spins < 80000)
                    if (!g.awaitingMove) {
                        if (g.roll() != 0) continue
                    }
                    val mv = g.aiMove(level, g.turn)
                    assertNotNull("AI 在有待走子时返回了 null", mv)
                    val legal = g.legalMoves(g.turn, g.dice)
                    assertTrue("AI 给了非法着法", legal.any { it.token == mv!!.token })
                    g.play(mv!!.token)
                    guard++
                }
                assertTrue("对局没能在预算内结束", g.isOver)
                rng.nextInt()
            }
        }
    }

    @Test
    fun `AI 会优先选吃子而不是乱走`() {
        val g = Ludo()
        g.progress[1][0] = qToReach(1, 3)
        g.progress[0][0] = 0
        g.progress[0][1] = 10
        g.roll(3)
        // 用困难档：吃子分值明显高于推进
        val mv = g.aiMove(2, 0)!!
        assertEquals("应选能吃到子的那颗", 0, mv.token)
    }

    // ---------- 存档 ----------

    @Test
    fun `存档往返一致`() {
        val g = Ludo()
        g.roll(6)
        g.play(0)
        g.progress[1][2] = 17
        g.progress[2][0] = 30
        val s = g.serialize()
        val h = Ludo()
        assertTrue(h.deserialize(s))
        assertEquals(g.turn, h.turn)
        assertEquals(g.lastRolled, h.lastRolled)
        assertEquals(g.sixStreakCount, h.sixStreakCount)
        for (pl in 0 until 4) {
            assertArrayEqualsInt(g.progress[pl], h.progress[pl])
            assertEquals(g.turns[pl], h.turns[pl])
        }
        assertEquals(s, h.serialize())
    }

    @Test
    fun `坏存档读不回来而不是读出半个局面`() {
        val g = Ludo()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("0|0|false|0|0|-1|"))
        assertFalse(g.deserialize("9|0|false|-1|0|-1|0,-1,-1,-1;-1,-1,-1,-1;-1,-1,-1,-1;-1,-1,-1,-1|0,0,0,0"))
        // 进度越界
        assertFalse(g.deserialize("0|0|false|-1|0|-1|56,-1,-1,-1;-1,-1,-1,-1;-1,-1,-1,-1;-1,-1,-1,-1|0,0,0,0"))
    }

    @Test
    fun `双人局存档里另两家的子必须在基地`() {
        val g = Ludo(twoPlayer = true)
        g.progress[1][0] = 5
        // 手动拼一个"1 号有子"的双人存档，必须读不回来
        val bad = "0|0|false|-1|0|-1|0|0,-1,-1,-1;5,-1,-1,-1;-1,-1,-1,-1;-1,-1,-1,-1|0,0,0,0"
        assertFalse(Ludo(twoPlayer = true).deserialize(bad))
    }

    // ---------- 随机自走 ----------

    @Test
    fun `随机对局一定能终局`() {
        val rng = Random(20261210)
        for (n in 0 until 60) {
            val g = Ludo()
            g.rng = Random(rng.nextLong())
            var guard = 0
            while (!g.isOver) {
                if (!g.awaitingMove) {
                    if (g.roll() == 0) {
                        g.play(pick(g).token)
                    }
                } else {
                    g.play(pick(g).token)
                }
                guard++
                assertTrue("对局没有终止", guard < 40000)
            }
        }
    }

    @Test
    fun `非安全格上不会出现两家同时停留`() {
        val rng = Random(99)
        for (n in 0 until 25) {
            val g = Ludo()
            g.rng = Random(rng.nextLong())
            var guard = 0
            while (!g.isOver && guard < 5000) {
                if (!g.awaitingMove) {
                    if (g.roll() != 0) { guard++; continue }
                }
                g.play(pick(g).token)
                for (cell in 0 until Ludo.RING) {
                    if (Ludo.SAFE[cell]) continue
                    val seats = g.ringTokens(Ludo.PATH[cell]).map { it[0] }.toSet()
                    assertTrue("非安全格上多色共存", seats.size <= 1)
                }
                guard++
            }
        }
    }

    /**
     * 从当前合法着法里随机挑一个。
     *
     * 用 `java.util.Random` 自己取下标，不用 `List.random(Random)` ——
     * 后者要的是 `kotlin.random.Random`，而规则层的 `rng` 是 java.util，
     * 两者不能互换（CI 48503634940 就红在这）。
     */
    private fun pick(g: Ludo): Ludo.Move {
        val list = g.legalMoves(g.turn, g.dice)
        return list[g.rng.nextInt(list.size)]
    }

    /** 某家进度 q 落在环形第几格。 */
    private fun ringIndexOf(pl: Int, q: Int) = Math.floorMod(Ludo.STARTS[pl] + q, Ludo.RING)

    /** 要落到环形第 `ring` 格，某家的进度应该是多少（必须在环形段）。 */
    private fun qToReach(pl: Int, ring: Int): Int {
        val q = Math.floorMod(ring - Ludo.STARTS[pl], Ludo.RING)
        require(q <= Ludo.START_RING) { "第 $ring 格不在玩家 $pl 的环形段内" }
        return q
    }

    private fun assertArrayEqualsInt(a: IntArray, b: IntArray) {
        assertEquals(a.toList(), b.toList())
    }
}

