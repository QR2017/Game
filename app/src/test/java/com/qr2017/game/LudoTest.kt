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
 * 飞行棋规则层测试。
 *
 * 覆盖三件用户明确要求的东西：**白底跑道 + 20 个彩色关键格**、**跳跃**、**飞行**。
 *
 * 规则是经典中国式：**四色循环跑道**（每格有色，无白格）+ **跳 4 格** + **飞 24 格**。
 * 前几版反复错在「跑道该长什么样」上，用户最终明确：44 色一循环、不许有白格。
 */
class LudoTest {

    // ---------- 几何 ----------

    @Test
    fun `环形正好 52 格且首尾相接`() {
        assertEquals(52, Ludo.PATH.size)
        assertEquals("环形路径有重复格", 52, Ludo.PATH.toSet().size)

        var diagonal = 0
        for (i in 0 until Ludo.RING) {
            val a = Ludo.PATH[i]
            val b = Ludo.PATH[(i + 1) % Ludo.RING]
            val d = Math.abs(Ludo.row(a) - Ludo.row(b)) + Math.abs(Ludo.col(a) - Ludo.col(b))
            if (d == 2) {
                // 四条臂交界处是对角相接，52 格里正好 4 处，都在 i % 13 == 4
                diagonal++
                assertEquals("第 $i 格的对角连接位置不对", 4, i % 13)
            } else {
                assertEquals("第 $i 格与下一格不相邻", 1, d)
            }
        }
        assertEquals("对角连接应正好 4 处（折返跑道）", 4, diagonal)
    }

    @Test
    fun `四家起点等距 13 格且都是自己的颜色`() {
        assertEquals(4, Ludo.STARTS.size)
        assertEquals(listOf(0, 13, 26, 39), Ludo.STARTS.toList())
        for (k in 1 until 4) {
            assertEquals(13, Math.floorMod(Ludo.STARTS[k] - Ludo.STARTS[k - 1], Ludo.RING))
        }
        for (k in 0 until 4) {
            assertEquals("$k 号起点必须是自己的颜色格", k, Ludo.cellColor(Ludo.STARTS[k]))
            assertEquals("起点取模必须等于座位号", k, Ludo.STARTS[k] % 4)
        }
    }

    @Test
    fun `基地环终点道中心铺满 225 格且互不重叠`() {
        val used = HashMap<Int, String>()
        fun put(cell: Int, what: String) {
            val prev = used.put(cell, what)
            assertNull("格 ${Ludo.row(cell)},${Ludo.col(cell)} 被 $prev 与 $what 重复占用", prev)
        }
        for (k in 0 until 4) {
            val o = Ludo.BASE_ORIGIN[k]
            for (r in o[0] until o[0] + 6) for (c in o[1] until o[1] + 6) put(r * Ludo.SIZE + c, "基地$k")
        }
        for (p in Ludo.PATH) put(p, "环形")
        for (h in Ludo.HOMES) for (p in h) put(p, "终点道")
        for (r in 6..8) for (c in 6..8) put(r * Ludo.SIZE + c, "中心")
        assertEquals("棋盘必须正好铺满 15×15", 225, used.size)
    }

    @Test
    fun `每家终点道 5 格且首格接在环形最后一步`() {
        for (k in 0 until 4) {
            val h = Ludo.HOMES[k]
            assertEquals(Ludo.HOME_LEN, h.size)
            for (i in 1 until h.size) {
                val a = h[i - 1]
                val b = h[i]
                assertEquals("终点道第 $i 格不连续", 1,
                    Math.abs(Ludo.row(a) - Ludo.row(b)) + Math.abs(Ludo.col(a) - Ludo.col(b)))
            }
            val entry = Ludo.PATH[(Ludo.STARTS[k] + Ludo.START_RING) % Ludo.RING]
            assertEquals("终点道入口不和环形接上", 1,
                Math.abs(Ludo.row(entry) - Ludo.row(h[0])) + Math.abs(Ludo.col(entry) - Ludo.col(h[0])))
        }
    }

    // ---------- 四色循环 ----------

    @Test
    fun `跑道四色循环每格都有颜色没有白格`() {
        // 用户两次强调：「格子不是 4 个颜色一个循环排布」「格子怎么还有白色的」。
        // 所以这里钉死：每一格都必须有颜色，且顺着走就是 0,1,2,3,0,1,2,3…
        for (i in 0 until Ludo.RING) {
            val c = Ludo.cellColor(i)
            assertTrue("第 $i 格必须是四种颜色之一，不能是白格", c in 0..3)
            assertEquals("第 $i 格颜色应等于 i % 4", i % 4, c)
            assertEquals("相邻格必须换色", (i + 1) % 4, Ludo.cellColor((i + 1) % Ludo.RING))
        }
        for (k in 0 until 4) {
            assertEquals("每种颜色在 52 格里应正好 13 格", 13,
                (0 until Ludo.RING).count { Ludo.cellColor(it) == k })
        }
    }

    @Test
    fun `自己颜色格就是进度能被 4 整除的格`() {
        for (who in 0 until 4) {
            for (q in 0..Ludo.START_RING) {
                assertEquals("玩家 $who 进度 $q 判定不对", q % 4 == 0, Ludo.isOwnColor(who, q))
            }
            assertFalse("终点道里不该有自己颜色", Ludo.isOwnColor(who, Ludo.START_RING + 1))
            // 四家同构：自己的颜色格都在环上，且与 cellColor 一致
            val ownRings = (0..Ludo.START_RING).filter { Ludo.isOwnColor(who, it) }
                .map { Math.floorMod(Ludo.STARTS[who] + it, Ludo.RING) }.sorted()
            val coloredRings = (0 until Ludo.RING).filter { Ludo.cellColor(it) == who }.sorted()
            assertEquals("玩家 $who 的颜色格与跑道着色不一致", coloredRings, ownRings)
        }
        assertEquals("每人 13 个自己颜色格", 13, (0..Ludo.START_RING).count { it % 4 == 0 })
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
        assertTrue("起飞应落在起点", m.all { it.from == Ludo.BASE && it.to == 0 })
        assertTrue("起飞不触发跳跃", m.none { it.jumped || it.flew })
    }

    @Test
    fun `终点必须正好走到 WIN 不能超过`() {
        val g = Ludo()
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

    // ---------- 跳跃 ----------

    @Test
    fun `落在自己颜色格自动跳 4 格`() {
        val g = Ludo()
        // 起点 0 走 4 步到 4（自己颜色格）→ 跳到 8
        g.progress[0][0] = 0
        g.roll(4)
        val mv = g.legalMoves(0, 4).first { it.token == 0 }
        assertEquals("应落在 8（4 再跳 4）", 8, mv.to)
        assertEquals("landed 是跳之前的 4", 4, mv.landed)
        assertTrue(mv.jumped)
        assertFalse(mv.flew)
    }

    @Test
    fun `起飞不触发跳跃`() {
        // 掷 6 起飞是「摆到起点」，不是「走到起点」——起点虽是自己颜色格，但不跳
        val g = Ludo()
        g.roll(6)
        val mv = g.legalMoves(0, 6).first()
        assertEquals("起飞就停在起点 0", 0, mv.to)
        assertFalse(mv.jumped)
        assertFalse(mv.flew)
    }

    @Test
    fun `停在非自己颜色格不跳`() {
        val g = Ludo()
        g.progress[0][0] = 0
        g.roll(5)
        val mv = g.legalMoves(0, 5).first { it.token == 0 }
        assertEquals("5 不是自己颜色，原地", 5, mv.to)
        assertFalse(mv.jumped)
        assertFalse(mv.flew)
    }

    @Test
    fun `跳跃不会扎进终点道`() {
        val g = Ludo()
        // 44 是自己颜色格，跳到 48 仍在环形段，可以跳
        assertEquals(48, g.resolveLanding(0, 44))
        // 48 也是自己颜色格，但 48+4=52 会跳过终点道第 1 格 → 不跳
        assertEquals("48 跳过去会穿过终点道第一格，必须不跳", 48, g.resolveLanding(0, 48))
        // 进终点道后完全没有跳跃
        assertEquals(52, g.resolveLanding(0, 52))
        assertEquals(55, g.resolveLanding(0, 55))
    }

    @Test
    fun `跳跃落地时按跳之后的格子吃子`() {
        val g = Ludo()
        // 0 号走 4 步 → 落到 4（自己颜色）→ 跳到 8；对手的子正等在 8
        g.progress[1][0] = qToReach(1, ringOf(0, 8))
        g.progress[0][0] = 0
        g.roll(4)
        val res = g.play(0)!!
        assertEquals("应落在跳跃后的 8", 8, g.progress[0][0])
        assertEquals("跳跃落到对手子应吃掉", 1, res.capturedSeat)
        assertEquals(Ludo.BASE, g.progress[1][0])
    }

    // ---------- 飞行 ----------

    @Test
    fun `停在飞机格直飞 24 格再跳 4 格`() {
        val g = Ludo()
        // 从进度 8 走 4 步到飞机格 12 → 飞 24 到 36 → 跳 4 到 40
        g.progress[0][0] = 8
        g.roll(4)
        val mv = g.legalMoves(0, 4).first { it.token == 0 }
        assertEquals("应飞到 40", 40, mv.to)
        assertEquals("landed 是飞机格 12", Ludo.PLANE_FROM, mv.landed)
        assertTrue(mv.flew)
        assertTrue("飞完再跳 4", mv.jumped)
    }

    @Test
    fun `飞机格和落点都在自己颜色上`() {
        assertEquals("飞机格自己必须是同色格", 0, Ludo.PLANE_FROM % 4)
        assertEquals("落点也必须是同色格", 0, Ludo.PLANE_TO % 4)
        assertEquals("飞行距离 24 格", 24, Ludo.PLANE_TO - Ludo.PLANE_FROM)
        assertEquals("飞完再跳 4 还是同色", 0, Ludo.JUMP % 4)
    }

    @Test
    fun `四家各有自己的飞机格`() {
        val rings = (0 until 4).map { (Ludo.STARTS[it] + Ludo.PLANE_FROM) % Ludo.RING }
        assertEquals("四家的飞机格必须各不相同", 4, rings.toSet().size)
        for (k in 0 until 4) {
            assertEquals("$k 号飞机格颜色不对", k, Ludo.cellColor(rings[k]))
        }
    }

    @Test
    fun `飞行线是贯穿棋盘的一条直线`() {
        // 每条飞行线从飞机格连到落点，几何上必须同列/同行，且贯穿棋盘跨 14 格
        for (k in 0 until 4) {
            val a = Ludo.PATH[(Ludo.STARTS[k] + Ludo.PLANE_FROM) % Ludo.RING]
            val b = Ludo.PATH[(Ludo.STARTS[k] + Ludo.PLANE_TO) % Ludo.RING]
            val ar = Ludo.row(a); val ac = Ludo.col(a)
            val br = Ludo.row(b); val bc = Ludo.col(b)
            assertTrue("$k 号飞行线必须同列或同行", ar == br || ac == bc)
            val span = if (ar == br) Math.abs(ac - bc) else Math.abs(ar - br)
            assertEquals("$k 号飞行线应贯穿棋盘，跨 14 格", 14, span)
        }
    }

    // ---------- 吃子 ----------

    @Test
    fun `落到对手单子上撞回基地`() {
        val g = Ludo()
        g.progress[1][0] = qToReach(1, ringOf(0, 3))
        g.progress[0][0] = 0
        g.roll(3)
        val res = g.play(0)
        assertNotNull(res)
        assertEquals(1, res!!.capturedSeat)
        assertEquals(1, res.capturedCount)
        assertEquals(Ludo.BASE, g.progress[1][0])
    }

    @Test
    fun `对手叠了两颗也一起撞回去`() {
        val g = Ludo()
        val q = qToReach(1, ringOf(0, 5))
        g.progress[1][0] = q
        g.progress[1][1] = q
        g.progress[0][0] = 0
        g.roll(5)
        val res = g.play(0)!!
        assertEquals("两颗都要回家", 2, res.capturedCount)
        assertEquals(Ludo.BASE, g.progress[1][0])
        assertEquals(Ludo.BASE, g.progress[1][1])
    }

    @Test
    fun `自家叠子不互撞`() {
        val g = Ludo()
        // 两颗叠在 20（非自己颜色格），第三颗在基地
        g.progress[0][0] = 20
        g.progress[0][1] = 20
        g.progress[0][2] = Ludo.BASE
        g.roll(1)
        val mv = g.legalMoves(0, 1)
        assertTrue("自家叠子不该挡住下面的子", mv.any { it.token == 0 })
        assertTrue("自家叠子不该挡住下面的子", mv.any { it.token == 1 })
        assertEquals("21 不是自己颜色格，原地", 21, mv.first { it.token == 0 }.to)
        assertFalse(mv.first { it.token == 0 }.jumped)
        assertTrue("自家叠子不算撞子", mv.all { it.capturedSeatHint == -1 })
    }

    @Test
    fun `吃子奖励额外一回合`() {
        val g = Ludo()
        g.progress[1][0] = qToReach(1, ringOf(0, 3))
        g.progress[0][0] = 0
        g.roll(3)
        val res = g.play(0)!!
        assertTrue(res.extraTurn)
        assertEquals("额外回合仍该是玩家 0", 0, g.turn)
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
        val code = g.roll(3)
        assertEquals(1, code)
        assertEquals(1, g.turn)
    }

    // ---------- 双人局 ----------

    @Test
    fun `双人局只坐对角两家`() {
        val g = Ludo(twoPlayer = true)
        assertArrayEqualsInt(intArrayOf(0, 1), g.seats)
        assertEquals(0, g.turn)
        g.roll(1)
        assertEquals(1, g.turn)
        g.roll(1)
        assertEquals("只在对角两家间轮换", 0, g.turn)
    }

    @Test
    fun `双人局不会出现另两家的子`() {
        val g = Ludo(twoPlayer = true)
        assertTrue(g.progress[2].all { it == Ludo.BASE })
        assertTrue(g.progress[3].all { it == Ludo.BASE })
    }

    // ---------- AI ----------

    @Test
    fun `AI 每一档都只返回合法着法`() {
        val rng = Random(7)
        for (level in 0..2) {
            for (seed in 0 until 30) {
                val g = Ludo()
                g.rng = Random(seed.toLong())
                var guard = 0
                while (!g.isOver && guard < 4000) {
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
        g.progress[1][0] = qToReach(1, ringOf(0, 3))
        g.progress[0][0] = 0
        g.progress[0][1] = 10
        g.roll(3)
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
        val bad = "0|0|false|-1|0|-1|0|0,-1,-1,-1;-1,-1,-1,-1;5,-1,-1,-1;-1,-1,-1,-1|0,0,0,0"
        assertFalse(Ludo(twoPlayer = true).deserialize(bad))
    }

    // ---------- 随机自走 ----------

    @Test
    fun `随机对局一定能终局`() {
        val rng = Random(20261210)
        for (n in 0 until 40) {
            val g = Ludo()
            g.rng = Random(rng.nextLong())
            var guard = 0
            while (!g.isOver) {
                if (!g.awaitingMove) {
                    if (g.roll() != 0) {
                        guard++
                        assertTrue("对局没有终止", guard < 40000)
                        continue
                    }
                }
                g.play(pick(g).token)
                guard++
                assertTrue("对局没有终止", guard < 40000)
            }
        }
    }

    @Test
    fun `环形上不会出现两家共存`() {
        val rng = Random(99)
        for (n in 0 until 20) {
            val g = Ludo()
            g.rng = Random(rng.nextLong())
            var guard = 0
            while (!g.isOver && guard < 5000) {
                if (!g.awaitingMove && g.roll() != 0) {
                    guard++
                    continue
                }
                g.play(pick(g).token)
                for (cell in 0 until Ludo.RING) {
                    val seats = g.ringTokens(Ludo.PATH[cell]).map { it[0] }.toSet()
                    assertTrue("同一格不该有两家共存", seats.size <= 1)
                }
                guard++
            }
        }
    }

    // ---------- 辅助 ----------

    /** 玩家 `who` 进度 `q` 落在环形第几格。 */
    private fun ringOf(who: Int, q: Int) = Math.floorMod(Ludo.STARTS[who] + q, Ludo.RING)

    /** 要落到环形第 `ring` 格，某家的进度应该是多少（必须在环形段）。 */
    private fun qToReach(pl: Int, ring: Int): Int {
        val q = Math.floorMod(ring - Ludo.STARTS[pl], Ludo.RING)
        require(q <= Ludo.START_RING) { "第 $ring 格不在玩家 $pl 的环形段内" }
        return q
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

    private fun assertArrayEqualsInt(a: IntArray, b: IntArray) {
        assertEquals(a.toList(), b.toList())
    }
}