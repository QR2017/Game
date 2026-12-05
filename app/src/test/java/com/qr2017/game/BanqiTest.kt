package com.qr2017.game

import com.qr2017.game.banqi.Banqi
import com.qr2017.game.banqi.BanqiLanAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 暗棋规则层。
 *
 * ## 为什么这款棋特别需要测
 *
 * 它的吃子关系**不是全序**（不是"大的一定能吃小的"）：
 * 卒能吃將、將吃不了卒，是个环；炮又完全不参与这个序，只能隔子打。
 * 这种"差一点就对"的规则，写错一个 `>` 也不会崩，只会让某一方莫名吃亏。
 *
 * 所以下面把**整个 7×7 吃子矩阵**都断言一遍，而不是抽查几条。
 */
class BanqiTest {

    private fun piece(color: Int, rank: Int) = Banqi.piece(color, rank)

    // ------------------------------------------------------------ 开局

    @Test
    fun `开局铺满 32 格且全是暗子`() {
        val g = Banqi(12345)
        assertEquals(Banqi.CELLS, 32)
        assertEquals(32, g.hiddenCount())
        assertTrue("每一格都该有子", (0 until Banqi.CELLS).all { g.at(it) != Banqi.EMPTY })
    }

    @Test
    fun `每方各 16 颗，兵种数量对得上象棋`() {
        val g = Banqi(7)
        assertEquals(16, g.countOf(Banqi.RED))
        assertEquals(16, g.countOf(Banqi.BLACK))
        val ranks = (0 until Banqi.CELLS).map { Banqi.rankOf(g.at(it)) }
        assertEquals("兵/卒 各 5 颗、共 10", 10, ranks.count { it == Banqi.SOLDIER })
        assertEquals("將 共 2 颗", 2, ranks.count { it == Banqi.GENERAL })
        assertEquals("士 共 4 颗", 4, ranks.count { it == Banqi.ADVISOR })
        assertEquals("象 共 4 颗", 4, ranks.count { it == Banqi.ELEPHANT })
        assertEquals("車 共 4 颗", 4, ranks.count { it == Banqi.CHARIOT })
        assertEquals("馬 共 4 颗", 4, ranks.count { it == Banqi.HORSE })
        assertEquals("炮 共 4 颗", 4, ranks.count { it == Banqi.CANNON })
    }

    @Test
    fun `同一个种子摆法一样，不同种子不一样`() {
        // 联机重放全靠这条：客机拿主机的种子，必须铺出同一副牌
        val a = Banqi(999)
        val b = Banqi(999)
        for (i in 0 until Banqi.CELLS) assertEquals("第 $i 格", a.at(i), b.at(i))

        val c = Banqi(1000)
        val diff = (0 until Banqi.CELLS).count { a.at(it) != c.at(it) }
        assertTrue("不同种子应该铺出不同摆法（实际只有 $diff 格不同）", diff > 8)
    }

    @Test
    fun `红先手`() {
        assertEquals(Banqi.RED, Banqi(1).turn)
    }

    // ------------------------------------------------------------ 吃子矩阵

    /**
     * 整个矩阵一次断言完。
     *
     * 行 = 我方（红），列 = 对方（黑）。
     * 期望值按传统暗棋规则写死，**不从实现里推导** —— 从实现推导等于没测。
     */
    @Test
    fun `七种棋子两两之间的吃子关系全对`() {
        val ranks = listOf(
            Banqi.SOLDIER, Banqi.CANNON, Banqi.HORSE, Banqi.CHARIOT,
            Banqi.ELEPHANT, Banqi.ADVISOR, Banqi.GENERAL
        )
        // 每行：卒 炮 馬 車 象 士 將 —— true 表示这行的子能吃那列的子
        val expect = mapOf(
            // 卒：只吃卒和將（將是单向的）
            Banqi.SOLDIER to listOf(true, false, false, false, false, false, true),
            // 炮：贴身一律不吃（列表里全是 false），隔子打由 move 单独判
            Banqi.CANNON to listOf(false, false, false, false, false, false, false),
            // 馬：吃卒和炮
            Banqi.HORSE to listOf(true, true, true, false, false, false, false),
            // 車：吃卒 炮 馬，同级互吃
            Banqi.CHARIOT to listOf(true, true, true, true, false, false, false),
            // 象：吃卒 炮 馬 車，同级互吃
            Banqi.ELEPHANT to listOf(true, true, true, true, true, false, false),
            // 士：吃卒 炮 馬 車 象，同级互吃
            Banqi.ADVISOR to listOf(true, true, true, true, true, true, false),
            // 將：吃炮 馬 車 象 士，同级互吃，但**吃不了卒**
            Banqi.GENERAL to listOf(false, true, true, true, true, true, true)
        )
        for ((i, ra) in ranks.withIndex()) {
            for ((j, rb) in ranks.withIndex()) {
                val got = Banqi.canCapture(piece(Banqi.RED, ra), piece(Banqi.BLACK, rb))
                assertEquals(
                    "红${nam(ra)} 吃 黑${nam(rb)} 应为 ${expect[ra]!![j]}",
                    expect[ra]!![j], got
                )
            }
        }
    }

    private fun nam(rank: Int) = Banqi.charOf(rank, Banqi.RED)

    @Test
    fun `卒能吃將，將吃不了卒`() {
        assertTrue(Banqi.canCapture(piece(Banqi.RED, Banqi.SOLDIER), piece(Banqi.BLACK, Banqi.GENERAL)))
        assertTrue(Banqi.canCapture(piece(Banqi.BLACK, Banqi.SOLDIER), piece(Banqi.RED, Banqi.GENERAL)))
        assertFalse(Banqi.canCapture(piece(Banqi.RED, Banqi.GENERAL), piece(Banqi.BLACK, Banqi.SOLDIER)))
        assertFalse(Banqi.canCapture(piece(Banqi.BLACK, Banqi.GENERAL), piece(Banqi.RED, Banqi.SOLDIER)))
    }

    @Test
    fun `自己的子不能吃`() {
        for (r in 1..7) {
            assertFalse(
                "同级同色的子不该互吃",
                Banqi.canCapture(piece(Banqi.RED, r), piece(Banqi.RED, r))
            )
        }
    }

    // ------------------------------------------------------------ 翻子

    @Test
    fun `翻子之后换手`() {
        val g = Banqi(3)
        assertEquals(Banqi.RED, g.turn)
        assertTrue(g.flip(0))
        assertEquals(Banqi.BLACK, g.turn)
        assertFalse("翻过的不能再翻", g.flip(0))
    }

    @Test
    fun `翻出来的子归它自己的颜色`() {
        val g = Banqi(42)
        val before = g.at(5)
        val color = Banqi.colorOf(before)
        val redBefore = g.countOf(Banqi.RED)
        g.flip(5)
        // 总子数不变（翻不改归属），只是从暗变明
        assertEquals(redBefore, g.countOf(Banqi.RED))
        assertEquals(color, Banqi.colorOf(g.at(5)))
    }

    // ------------------------------------------------------------ 走子

    @Test
    fun `只能走一格，不能斜走`() {
        val g = Banqi(11)
        // 先造个明子局面：全部翻开，所有人都有子
        for (i in 0 until Banqi.CELLS) g.flip(i)
        // 找一颗红子（此时轮到谁转了几手，用 legalActions 避开轮次问题）
        val acts = g.legalActions(g.turn)
        assertTrue("翻完应该还有得走", acts.isNotEmpty())
        for (a in acts) {
            if (g.actionIsFlip(a)) continue
            val f = g.fromOf(a)
            val t = g.toOf(a)
            val dr = kotlin.math.abs(g.r(f) - g.r(t))
            val dc = kotlin.math.abs(g.c(f) - g.c(t))
            // 正交相邻，或（炮）同行同列远程
            val ok = (dr + dc == 1) || (dr == 0 || dc == 0)
            assertTrue("$f → $t 不是合法位移", ok)
        }
    }

    @Test
    fun `炮只能隔一个子吃`() {
        val g = Banqi(5)
        // 手工搭一个局面：底行 炮 空 空 架 空 敵
        val empty = Banqi(0)
        empty.reset(1)
        // 直接改盘面：用 deserialize 构造一个确定局面
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        // 第 0 行：0=红炮 3=红兵(炮架) 5=黑卒
        cells[0] = piece(Banqi.RED, Banqi.CANNON)
        cells[3] = piece(Banqi.RED, Banqi.SOLDIER)
        cells[5] = piece(Banqi.BLACK, Banqi.SOLDIER)
        val st = "1;${Banqi.RED};0;" +
            cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))

        // 隔一个子 → 能吃
        assertTrue("炮隔一子应该能吃黑卒", g.move(0, 5))
        // **落点必须是明的**：炮弹过去之后那一格是炮自己，不是扣着的牌。
        // 少了这一句，`hidden[to]` 漏赋值就会溜过去 —— 玩家看到的是「炮没了」。
        assertFalse("炮落点不该还是暗牌", g.isHidden(5))
        assertEquals("落点应当是炮", Banqi.CANNON, Banqi.rankOf(g.at(5)))
    }

    /**
     * 炮隔子打**暗棋**：打完之后炮必须画成明的。
     *
     * 这是 0.2.28 用户报的 bug 原样：「点开炮之后，炮就没了」。
     * 根因是炮的远程吃分支允许打暗子，却漏了把落点的暗标记清掉，
     * 于是棋盘上那一格继续画木牌背面，炮被自己盖住了。
     */
    @Test
    fun `炮隔子打暗棋后自己是明的`() {
        val g = Banqi(5)
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        // 第 0 行：0=红炮 3=红兵(炮架) 5=**扣着的**黑子
        cells[0] = piece(Banqi.RED, Banqi.CANNON)
        cells[3] = piece(Banqi.RED, Banqi.SOLDIER)
        cells[5] = piece(Banqi.BLACK, Banqi.CHARIOT)
        hid[5] = true
        val st = "1;${Banqi.RED};0;" +
            cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))
        assertTrue("打之前目标确实是暗的", g.isHidden(5))

        assertTrue("炮应该能隔子打暗棋", g.move(0, 5))
        assertFalse("打完之后炮那格必须是明的", g.isHidden(5))
        assertEquals("落点是炮", Banqi.CANNON, Banqi.rankOf(g.at(5)))
        assertEquals("炮是红方的", Banqi.RED, Banqi.colorOf(g.at(5)))
        assertEquals("原位置应清空", Banqi.EMPTY, g.at(0))
    }

    /**
     * 换个角度兜底：不管怎么走，**只要子动过，落点就不能还是暗的**。
     *
     * 上面两条是具体场景，这条是全局不变量 —— 以后再加新的走法分支，
     * 忘了清 `hidden[to]` 这里会直接红。
     */
    @Test
    fun `任何走子落点都不能残留暗标记`() {
        val g = Banqi(23)
        g.reset(23)
        // 先全部翻开，保证盘上每个子都有机会被走
        for (i in 0 until Banqi.CELLS) g.flip(i)
        var moved = 0
        while (!g.isOver && moved < 40) {
            val acts = g.legalActions(g.turn)
            if (acts.isEmpty()) break
            val a = acts.firstOrNull { !g.actionIsFlip(it) } ?: break
            val f = g.fromOf(a)
            val t = g.toOf(a)
            if (g.move(f, t)) {
                assertFalse("落点 $t 残留暗标记（from=$f）", g.isHidden(t))
                assertTrue("落点 $t 应该真的有子", g.at(t) != Banqi.EMPTY)
                moved++
            } else {
                break
            }
        }
        assertTrue("应该至少走成过几步", moved > 0)
    }

    @Test
    fun `炮不能吃贴身的子`() {
        val g = Banqi(5)
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        cells[0] = piece(Banqi.RED, Banqi.CANNON)
        cells[1] = piece(Banqi.BLACK, Banqi.SOLDIER)
        val st = "1;${Banqi.RED};0;" + cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))
        assertFalse("炮不能贴身吃", g.move(0, 1))
        // 而且不合法的着法不能留下副作用
        assertEquals(piece(Banqi.RED, Banqi.CANNON), g.at(0))
        assertEquals(Banqi.RED, g.turn)
    }

    @Test
    fun `炮不能隔着两个子吃`() {
        val g = Banqi(5)
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        cells[0] = piece(Banqi.RED, Banqi.CANNON)
        cells[2] = piece(Banqi.RED, Banqi.SOLDIER)  // 炮架 1
        cells[3] = piece(Banqi.RED, Banqi.SOLDIER)  // 炮架 2
        cells[5] = piece(Banqi.BLACK, Banqi.GENERAL)
        val st = "1;${Banqi.RED};0;" + cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))
        assertFalse("隔着两个子不能吃", g.move(0, 5))
    }

    // ------------------------------------------------------------ 暗子保护

    @Test
    fun `暗棋不能被普通子吃`() {
        val g = Banqi(5)
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        cells[0] = piece(Banqi.RED, Banqi.GENERAL)
        cells[1] = piece(Banqi.BLACK, Banqi.SOLDIER)   // 还扣着
        hid[1] = true
        val st = "1;${Banqi.RED};0;" + cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))
        assertFalse("不能吃暗子", g.move(0, 1))
    }

    @Test
    fun `炮能隔子打暗棋`() {
        val g = Banqi(5)
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        cells[0] = piece(Banqi.RED, Banqi.CANNON)
        cells[2] = piece(Banqi.RED, Banqi.SOLDIER)
        cells[4] = piece(Banqi.BLACK, Banqi.GENERAL)
        hid[4] = true                                 // 目标是暗的
        val st = "1;${Banqi.RED};0;" + cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))
        assertTrue("炮可以隔子打暗棋", g.move(0, 4))
    }

    // ------------------------------------------------------------ 胜负

    @Test
    fun `吃光对方即胜`() {
        val g = Banqi(5)
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        cells[0] = piece(Banqi.RED, Banqi.CHARIOT)
        cells[1] = piece(Banqi.BLACK, Banqi.SOLDIER)   // 对方最后一颗
        val st = "1;${Banqi.RED};0;" + cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))
        assertEquals(1, g.countOf(Banqi.BLACK))
        assertTrue(g.move(0, 1))
        assertTrue(g.isOver)
        assertEquals(Banqi.RED, g.winner)
    }

    /**
     * 黑方只剩一颗卒卡在角落，右边和下边都被**比它大的红子**堵住，
     * 且盘上没有任何暗棋可翻 → 无子可动，判负。
     *
     * 注意：卒能吃將，所以堵它的不能是將（卒会直接吃掉它）。
     * 用象（5）堵住的卒（1）就真的动不了了。
     */
    @Test
    fun `无子可动判负`() {
        val g = Banqi(5)
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        cells[0] = piece(Banqi.BLACK, Banqi.SOLDIER)   // (0,0) 角上
        cells[1] = piece(Banqi.RED, Banqi.ELEPHANT)    // 右边堵住
        cells[8] = piece(Banqi.RED, Banqi.ELEPHANT)    // 下边堵住
        val st = "1;${Banqi.BLACK};3;" + cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))
        assertTrue("黑方无子可动应判负", g.isOver)
        assertEquals(Banqi.RED, g.winner)
    }

    /**
     * 反过来：**被將堵住的卒其实能吃掉將，所以不算无路可走**。
     *
     * 这条是「卒吃將」在胜负判定上的体现 ——
     * 如果胜负判定偷懒只数"有没有空格可走"，这个局面会被误判成黑方输。
     */
    @Test
    fun `被將堵住的卒还能吃掉將所以不算无子可动`() {
        val g = Banqi(5)
        val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
        val hid = BooleanArray(Banqi.CELLS)
        cells[0] = piece(Banqi.BLACK, Banqi.SOLDIER)
        cells[1] = piece(Banqi.RED, Banqi.GENERAL)     // 卒能吃將
        cells[8] = piece(Banqi.RED, Banqi.ELEPHANT)
        val st = "1;${Banqi.BLACK};3;" + cells.joinToString(",") + ";" +
            hid.joinToString("") { if (it) "1" else "0" }
        assertTrue(g.deserialize(st))
        assertFalse("卒能吃將，不该判负", g.isOver)
        assertTrue("吃掉將这一步必须在合法动作里", g.legalActions(Banqi.BLACK).contains(32 + 0 * 32 + 1))
    }

    // ------------------------------------------------------------ AI

    @Test
    fun `AI 返回的一定是合法动作`() {
        for (level in 0..2) {
            val g = Banqi(77)
            val a = g.aiMove(level, Banqi.RED)
            assertTrue("AI 无路可走（开局不可能）", a >= 0)
            assertTrue("AI 给了非法动作 $a", g.legalActions(Banqi.RED).contains(a))
        }
    }

    @Test
    fun `AI 不会偷看暗子身份`() {
        // 两个局面：暗子真实身份不同，但"可见状态"完全一样。
        // AI 在这两个局面里必须选同一个动作 —— 否则就是偷看了。
        fun build(secret: Int): Banqi {
            val g = Banqi(0)
            val cells = IntArray(Banqi.CELLS) { Banqi.EMPTY }
            val hid = BooleanArray(Banqi.CELLS)
            cells[0] = piece(Banqi.RED, Banqi.CANNON)
            hid[0] = false
            cells[4] = piece(Banqi.RED, Banqi.SOLDIER)   // 炮架
            hid[4] = false
            cells[9] = secret                            // 暗子，身份不同
            hid[9] = true
            val st = "1;${Banqi.RED};0;" + cells.joinToString(",") + ";" +
                hid.joinToString("") { if (it) "1" else "0" }
            g.deserialize(st)
            return g
        }
        val a = build(piece(Banqi.BLACK, Banqi.GENERAL))
        val b = build(piece(Banqi.BLACK, Banqi.SOLDIER))
        // 同为困难档，同样可见状态 → 必须选同一个动作
        assertEquals(
            "AI 在身份不同的暗子局面下选了不同动作，说明它偷看了",
            a.aiMove(2, Banqi.RED), b.aiMove(2, Banqi.RED)
        )
    }

    // ------------------------------------------------------------ 存档

    @Test
    fun `存档能完整复原暗子摆法与种子`() {
        val g = Banqi(2024)
        repeat(3) { g.flip(it * 2) }
        val s = g.serialize()
        val h = Banqi(0)
        assertTrue(h.deserialize(s))
        assertEquals(g.seed, h.seed)
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
        for (i in 0 until Banqi.CELLS) {
            assertEquals("第 $i 格棋子", g.at(i), h.at(i))
            assertEquals("第 $i 格是否暗", g.isHidden(i), h.isHidden(i))
        }
    }

    @Test
    fun `坏存档不落地`() {
        val g = Banqi(5)
        val before = g.serialize()
        assertFalse(g.deserialize("这不是存档"))
        assertFalse(g.deserialize("1;1;0;1,2,3"))
        assertEquals("失败后局面必须原封不动", before, g.serialize())
    }

    // ------------------------------------------------------------ 联机适配器

    @Test
    fun `联机适配器开局行能把两边铺成同一副牌`() {
        val host = BanqiLanAdapter()
        val open = host.freshOpenToken()
        assertNotNull("暗棋必须有开局行", open)
        assertTrue("开局行要以 s 开头", open!!.startsWith("s"))

        // 客机只拿这一行就要铺出一模一样的盘面
        val client = BanqiLanAdapter()
        assertTrue(client.play(open))
        for (i in 0 until Banqi.CELLS) {
            assertEquals("第 $i 格", host.game.at(i), client.game.at(i))
        }
    }

    @Test
    fun `联机 token 不含空格和换行`() {
        val a = BanqiLanAdapter()
        val toks = mutableListOf<String>()
        a.freshOpenToken()?.let { toks.add(it) }
        // 走几步（翻子 + 走子都可能）
        var guard = 0
        while (!a.game.isOver && guard++ < 12) {
            val act = a.game.aiMove(1, a.game.turn)
            if (act < 0) break
            val tk = if (a.game.actionIsFlip(act)) {
                "f$act"
            } else {
                "${a.game.fromOf(act)},${a.game.toOf(act)}"
            }
            assertTrue(a.play(tk))
            toks.add(tk)
        }
        for (t in toks) {
            assertFalse("token 不能含空格：$t", t.contains(' '))
            assertFalse("token 不能含换行：$t", t.contains('\n'))
        }
        assertTrue(toks.size > 2)
    }

    @Test
    fun `联机重放整串能复原`() {
        val a = BanqiLanAdapter()
        val toks = mutableListOf<String>()
        a.freshOpenToken()?.let { toks.add(it) }
        repeat(4) {
            val act = a.game.aiMove(1, a.game.turn)
            if (act < 0) return@repeat
            val tk = if (a.game.actionIsFlip(act)) "f$act"
            else "${a.game.fromOf(act)},${a.game.toOf(act)}"
            if (a.play(tk)) toks.add(tk)
        }
        val b = BanqiLanAdapter()
        assertTrue(b.replayAll(toks))
        for (i in 0 until Banqi.CELLS) assertEquals(a.game.at(i), b.game.at(i))
        assertEquals(a.game.turn, b.game.turn)
    }

    @Test
    fun `重开要换新种子`() {
        val a = BanqiLanAdapter()
        val s1 = a.freshOpenToken()
        val s2 = a.freshOpenToken()
        assertTrue("两局不能是同一副牌", s1 != s2)
    }
}
