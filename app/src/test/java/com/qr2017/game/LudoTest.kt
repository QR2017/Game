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
 * 这套数字（OWN_Q、STARTS、FLY_FROM/TO）全部来自用户给的**真实棋盘图**逐格像素采样，
 * 不是凭印象推的。前四版错因都一样：没看图就动手。改动前先跑 tools/ludo_check.py。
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
    fun `四家起点都在自己的颜色格上`() {
        assertEquals(4, Ludo.STARTS.size)
        // 实测图：红 24 / 黄 50 / 蓝 11 / 绿 37，四家不对等间隔 —— 不要改成 13 等分
        assertEquals(listOf(24, 50, 11, 37), Ludo.STARTS.toList())
        for (k in 0 until 4) {
            assertEquals("$k 号起点必须是自己的颜色格", k, Ludo.cellColor(Ludo.STARTS[k]))
        }
        assertEquals("四家起点各不相同", 4, Ludo.STARTS.toSet().size)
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
    fun `跑道只有 20 格着色其余 32 格是白底`() {
        val colored = (0 until Ludo.RING).filter { Ludo.cellColor(it) >= 0 }
        assertEquals("实测图：52 格里只有 20 格着色", 20, colored.size)
        assertEquals("其余 32 格必须是白底", 32, Ludo.RING - colored.size)
        // 每色正好 5 格
        for (k in 0 until 4) {
            assertEquals("$k 号应正好 5 格", 5, colored.count { Ludo.cellColor(it) == k })
        }
    }

    @Test
    fun `着色格位置必须与实测图一字不差`() {
        val expect = mapOf(
            0 to 2, 9 to 1, 10 to 1, 11 to 2, 12 to 0, 13 to 0,
            22 to 2, 23 to 2, 24 to 0, 25 to 3, 26 to 3,
            35 to 0, 36 to 0, 37 to 3, 38 to 1, 39 to 1,
            48 to 3, 49 to 3, 50 to 1, 51 to 2
        )
        for (i in 0 until Ludo.RING) {
            val want = expect[i] ?: -1
            assertEquals("第 $i 格颜色不对", want, Ludo.cellColor(i))
        }
    }

    @Test
    fun `自己颜色格恒为进度 0 11 12 40 41 且四家同构`() {
        val ownQ = listOf(0, 11, 12, 40, 41)
        for (who in 0 until 4) {
            for (q in 0..Ludo.START_RING) {
                assertEquals("玩家 $who 进度 $q 判定不对", q in ownQ, Ludo.isOwnColor(who, q))
            }
            assertFalse("终点道里不该有自己颜色", Ludo.isOwnColor(who, Ludo.START_RING + 1))
            // 自己的 5 个颜色格必须和 cellColor 给出的位置吻合
            val ownRings = (0..Ludo.START_RING).filter { Ludo.isOwnColor(who, it) }
                .map { Math.floorMod(Ludo.STARTS[who] + it, Ludo.RING) }.sorted()
            val coloredRings = (0 until Ludo.RING).filter { Ludo.cellColor(it) == who }.sorted()
            assertEquals("玩家 $who 的颜色格与着色不一致", coloredRings, ownRings)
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
    fun `落在自己颜色格自动跳到下一个自己颜色格`() {
        val g = Ludo()
        // 38 走 2 步到 40（自己颜色格）→ 跳到 41
        g.progress[0][0] = 38
        g.roll(2)
        val mv = g.legalMoves(0, 2).first { it.token == 0 }
        assertEquals("40 是自己颜色格，应跳到 41", 41, mv.to)
        assertEquals("landed 是跳之前的 40", 40, mv.landed)
        assertTrue("这是跳跃", mv.jumped)
        assertFalse("40 是飞行终点不是起点，不该飞", mv.flew)
    }

    @Test
    fun `跳到飞行格要继续飞完`() {
        // 10 走 1 步到 11 → 跳 12 → 飞 40 → 跳 41。
        // 停在 12 会变成「站在飞机上却不飞」的陷阱格，玩起来像 bug。
        val g = Ludo()
        g.progress[0][0] = 10
        g.roll(1)
        val mv = g.legalMoves(0, 1).first { it.token == 0 }
        assertEquals("应一路飞到 41", 41, mv.to)
        assertTrue("链里经过了飞行", mv.flew)
        assertTrue("链里也包含跳跃", mv.jumped)
    }

    @Test
    fun `落到跳格 11 会一路连跳到 41`() {
        // 11(跳格) → 12(飞行格) → 40(落地) → 41(跳格) 是一条链，不能停在中间
        val g = Ludo()
        assertEquals("11 必须连着飞完", 41, g.resolveLanding(0, 11))
        assertEquals("12 也必须连着走完", 41, g.resolveLanding(0, 12))
    }

    @Test
    fun `起飞不触发连跳`() {
        // 掷 6 起飞是「摆到起点」，不是「落到起点」—— 否则一起飞就窜到 41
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
    fun `40 跳到 41 是纯跳跃`() {
        assertEquals(41, Ludo().resolveLanding(0, 40))
    }

    @Test
    fun `跳跃不会扎进终点道`() {
        val g = Ludo()
        // 40 是最后一个能跳的自己颜色格 → 41
        assertEquals(41, g.resolveLanding(0, 40))
        // 41 之后没有任何跳跃
        assertEquals(42, g.resolveLanding(0, 42))
        // 终点道里完全没有跳跃
        assertEquals(51, g.resolveLanding(0, 51))
        assertEquals(55, g.resolveLanding(0, 55))
    }

    @Test
    fun `跳跃落地时按跳之后的格子吃子`() {
        val g = Ludo()
        // 0 号 38 走 2 步 → 落到 40 → 跳到 41；对手的子正等在 41
        g.progress[1][0] = qToReach(1, ringOf(0, 41))
        g.progress[0][0] = 38
        g.roll(2)
        val res = g.play(0)!!
        assertEquals("应落在跳跃后的 41", 41, g.progress[0][0])
        assertEquals("跳跃落到对手子应吃掉", 1, res.capturedSeat)
        assertEquals(Ludo.BASE, g.progress[1][0])
    }

    // ---------- 飞行 ----------

    @Test
    fun `落在飞行格 12 直飞到 40 再跳到 41`() {
        val g = Ludo()
        g.progress[0][0] = 10
        g.roll(2)
        val mv = g.legalMoves(0, 2).first { it.token == 0 }
        assertEquals("landed 是飞行格 12", 12, mv.landed)
        assertEquals("飞 40 后再跳 41", 41, mv.to)
        assertTrue(mv.flew)
        assertTrue("40→41 也是跳跃", mv.jumped)
    }

    @Test
    fun `飞行两端都在自己颜色上且横穿整个棋盘`() {
        assertEquals("飞行起点必须是自己的颜色格", 12, Ludo.FLY_FROM)
        assertEquals("飞行终点必须是自己的颜色格", 40, Ludo.FLY_TO)
        // 进度轴上跨 28 格；几何上是贯穿棋盘的一条直线，跨 14 格（见下一条测试）
        assertEquals("进度轴上跨 28 格", 28, Ludo.FLY_TO - Ludo.FLY_FROM)
        for (q in intArrayOf(Ludo.FLY_FROM, Ludo.FLY_TO)) {
            assertTrue("进度 $q 该是自己的颜色格", Ludo.isOwnColor(0, q))
        }
    }

    @Test
    fun `四家各自的飞行线都贯穿棋盘中心`() {
        val segments = (0 until 4).map {
            val a = Ludo.PATH[(Ludo.STARTS[it] + Ludo.FLY_FROM) % Ludo.RING]
            val b = Ludo.PATH[(Ludo.STARTS[it] + Ludo.FLY_TO) % Ludo.RING]
            intArrayOf(a, b)
        }
        assertEquals("四条飞行线不能重合", 4, segments.map { it.toList() }.toSet().size)
        for (k in 0 until 4) {
            val a = segments[k][0]
            val b = segments[k][1]
            val ar = Ludo.row(a); val ac = Ludo.col(a)
            val br = Ludo.row(b); val bc = Ludo.col(b)
            assertTrue("$k 号飞行线必须同列或同行", ar == br || ac == bc)
            // 穿中心：中间那一步必须落在 6..8 区间
            if (ar == br) assertTrue("$k 号飞行线没穿过中心", ar in 6..8)
            else assertTrue("$k 号飞行线没穿过中心", ac in 6..8)
            // 两端都必须是自己的颜色
            assertEquals("$k 号飞行起点颜色不对", k, Ludo.cellColor((Ludo.STARTS[k] + Ludo.FLY_FROM) % Ludo.RING))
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