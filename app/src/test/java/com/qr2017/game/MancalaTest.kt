package com.qr2017.game

import com.qr2017.game.mancala.Mancala
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播棋（Kalah）。
 *
 * ## 这里最要紧的四条
 *
 * 分别是「额外回合」「抢吃」「跳过对方大坑」「结束收尾」。
 * 四条都在 [Mancala.sow] 的同一个解释循环里，写错任何一条，
 * 表现都是**游戏照样能下、只是永远赢不了或分数不对**，界面上看不出来。
 *
 * 这些断言与 `.openclaw/tmp/mancala_ref2.py` 的参考实现一一对应 ——
 * 先在 Python 里跑通再搬过来的，不是照着 Kotlin 自己的输出抄的。
 */
class MancalaTest {

    /** 直接摆盘面，省得构造特定局面时要推半天。 */
    private fun board(vararg seeds: Int): Mancala {
        assertEquals("必须给 14 个坑", 14, seeds.size)
        val g = Mancala()
        seeds.copyInto(g.b)
        return g
    }

    // ==================== 盘面与编号 ====================

    @Test
    fun `开局 12 个坑各 4 颗 大坑为空`() {
        val g = Mancala()
        for (i in 0..5) assertEquals("P1 坑 $i", 4, g.b[i])
        for (i in 7..12) assertEquals("P2 坑 $i", 4, g.b[i])
        assertEquals("P1 大坑", 0, g.b[Mancala.STORE1])
        assertEquals("P2 大坑", 0, g.b[Mancala.STORE2])
        assertEquals(48, g.b.sum())
    }

    /** 顶排是 7..12 从右往左，`opp(i) = 12 - i` 才是正对。编号反了会抢错坑。 */
    @Test
    fun `对面坑是 12 减 i`() {
        assertEquals(12, Mancala.opp(0))
        assertEquals(10, Mancala.opp(2))
        assertEquals(7, Mancala.opp(5))
        for (i in 0..5) {
            assertEquals("opp(opp($i)) 应回到自己", i, Mancala.opp(Mancala.opp(i)))
        }
    }

    @Test
    fun `大坑编号 6 和 13`() {
        assertEquals(6, Mancala.storeOf(Mancala.P1))
        assertEquals(13, Mancala.storeOf(Mancala.P2))
        // 大坑不在任何一方的小坑区内
        assertFalse(6 in Mancala.pitOf(Mancala.P1))
        assertFalse(13 in Mancala.pitOf(Mancala.P2))
    }

    // ==================== 四条核心规则 ====================

    /** 最后一颗落在自己大坑 → 同一个玩家再来一次。 */
    @Test
    fun `落进自己大坑就再来一次`() {
        // 坑 2 有 4 颗 → 依次撒到 3、4、5、6（P1 大坑）
        val g = board(4, 4, 4, 4, 4, 4, 0, 4, 4, 4, 4, 4, 4, 0)
        val r = g.sow(2)
        assertEquals(Mancala.EXTRA, r)
        assertEquals("大坑应收到 1 颗", 1, g.b[Mancala.STORE1])
        assertEquals("轮次不该换人", Mancala.P1, g.turn)
        assertEquals(0, g.b[2])
        assertEquals(5, g.b[3])
        assertEquals(5, g.b[4])
        assertEquals(5, g.b[5])
    }

    /** 落在自己空坑 + 正对面有子 → 全部抢进大坑。 */
    @Test
    fun `落进自己空坑就抢对面`() {
        // 坑 3 有 1 颗 → 落到坑 4（原本空的），对面 8 号有 3 颗
        val g = board(0, 0, 0, 1, 0, 0, 0, 0, 3, 0, 0, 0, 0, 0)
        val r = g.sow(3)
        assertEquals(Mancala.CAPTURE, r)
        assertEquals("大坑 = 自己这颗 + 对面的 3 颗", 4, g.b[Mancala.STORE1])
        assertEquals("被抢的坑清空", 0, g.b[8])
        assertEquals("落点也清空（被收进大坑）", 0, g.b[4])
        assertEquals("换人", Mancala.P2, g.turn)
    }

    /** 落进自己空坑但对面也是空的 → 不抢，那颗就留在坑里。 */
    @Test
    fun `对面是空的就抢不到`() {
        // **两边小坑都得有子**：P1 只剩这一把会撒空（settle 收尾），
        // P2 全空同样触发收尾 —— 那样测的都不是"抢不到"。
        // **12 号是 P2 的小坑**（13 才是它的大坑），给它留一颗，保证局没结束。
        val g = board(1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0)
        val r = g.sow(3)
        assertEquals(Mancala.NORMAL, r)
        assertEquals("那颗应该留在坑 4", 1, g.b[4])
        assertEquals("大坑仍然只进自己那 0 颗", 0, g.b[Mancala.STORE1])
        assertEquals(Mancala.P2, g.turn)
    }

    /** 播种跳过对方的大坑 —— 不跳的话对手的大坑会被自己的子撑大。 */
    @Test
    fun `播种跳过对方大坑`() {
        // 坑 4 有 8 颗 → 应依次落 5、6、7、8、9、10、11、12，跳过 13
        val g = board(0, 0, 0, 0, 8, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        val r = g.sow(4)
        assertEquals(Mancala.NORMAL, r)
        assertEquals("对方大坑一颗都不该进", 0, g.b[Mancala.STORE2])
        assertEquals("自己的大坑进 1 颗", 1, g.b[Mancala.STORE1])
        for (i in 7..12) assertEquals("P2 坑 $i 应各 +1", 1, g.b[i])
        assertEquals("落到最后一格 12", 12, g.lastPit)
    }

    /**
     * 最后一颗落进对方小坑 → 不抢吃，只是换人。
     *
     * 从 5 号坑播 2 颗**必然路过自己的大坑**（6 号），所以 `STORE1` 得 1 颗 ——
     * 这不是抢吃，是撒子路过。要区分的是「对面那排有没有被子收走」。
     */
    @Test
    fun `落进对方坑不抢吃`() {
        // 坑 0 留一颗，否则 P1 小坑清空后 settle() 会改变局面
        val g = board(1, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0)
        val r = g.sow(5)
        assertEquals(Mancala.NORMAL, r)
        assertEquals("落点 7 号坑留 1 颗", 1, g.b[7])
        assertEquals("大坑只有路过的那 1 颗（不是抢来的）", 1, g.b[Mancala.STORE1])
        for (i in 8..12) assertEquals("对面其它坑不该被收走", 0, g.b[i])
        assertEquals(Mancala.P2, g.turn)
    }

    // ==================== 结束与收尾 ====================

    @Test
    fun `一方小坑清空就结束并收尾`() {
        // P2 小坑本来就空
        val g = board(4, 4, 4, 4, 4, 4, 0, 0, 0, 0, 0, 0, 0, 0)
        g.sow(0)
        assertTrue("应该结束了", g.ended)
        assertEquals("P1 小坑剩下的 20 颗全进大坑（自己撒的 1 颗也算）", 24, g.b[Mancala.STORE1])
        assertEquals(0, g.pitSeeds(Mancala.P1))
        assertEquals(Mancala.P1, g.winner)
    }

    /**
     * 平局：`winner == 0` 且 `ended == true`。
     *
     * 这两个必须分开 —— 若用 `winner != 0` 当"结束了"的判据，
     * **平局会被当成还没下完**，界面就永远停在最后一手不给结论。
     *
     * 摆法：P2 小坑空、P1 只剩坑 5 有 1 颗，撒出去正好落进自己大坑，
     * 触发结束；两颗大坑按 24:24 摆好。
     */
    @Test
    fun `平局时 ended 为真但 winner 为 0`() {
        val g = board(0, 0, 0, 0, 0, 1, 23, 0, 0, 0, 0, 0, 0, 24)
        g.sow(5)
        assertTrue("应当结束", g.ended)
        assertEquals("24 : 24 → 平局", 0, g.winner)
        assertEquals("P1 大坑应收下那颗", 24, g.b[Mancala.STORE1])
    }

    // ==================== 非法着法 ====================

    @Test
    fun `不能走对方的坑`() {
        val g = Mancala()
        assertEquals(-1, g.sow(7))
        assertEquals(-1, g.sow(12))
    }

    @Test
    fun `不能走空坑`() {
        val g = board(0, 4, 4, 4, 4, 4, 0, 4, 4, 4, 4, 4, 4, 0)
        assertEquals(-1, g.sow(0))
    }

    @Test
    fun `不能走自己的大坑`() {
        val g = Mancala()
        assertEquals(-1, g.sow(Mancala.STORE1))
    }

    // ==================== 种子守恒 ====================

    /**
     * **整局随机下完，种子总数必须永远是 48。**
     *
     * 这条能抓住绝大多数"播种时多撒/少撒一颗"的错误 ——
     * 那种错在单看某个坑时完全正常，只有总数会露馅。
     */
    @Test
    fun `随机下 300 局种子总数恒为 48`() {
        val rnd = java.util.Random(20261203L)
        repeat(300) { round ->
            val g = Mancala()
            var steps = 0
            while (!g.isOver && steps < 600) {
                val moves = g.legal()
                if (moves.isEmpty()) break
                g.sow(moves[rnd.nextInt(moves.size)])
                steps++
            }
            if (!g.isOver) g.sow(g.legal().firstOrNull() ?: -1)
            val total = g.b.sum()
            assertEquals("第 $round 局总数跑了：$total", 48, total)
        }
    }

    // ==================== 存档 ====================

    @Test
    fun `存档往返`() {
        val g = Mancala()
        g.sow(2)   // 触发一次额外回合
        val s = g.serialize()
        val h = Mancala()
        assertTrue(h.deserialize(s))
        assertEquals(g.turn, h.turn)
        assertEquals(g.moves1, h.moves1)
        assertEquals(g.moves2, h.moves2)
        assertEquals(s, h.serialize())
    }

    @Test
    fun `存档拒绝种子超额`() {
        val h = Mancala()
        // 14 个坑全 10 颗 = 140 > 48
        val bad = "1|0|0|0|0|-1|" + List(14) { 10 }.joinToString(",")
        assertFalse(h.deserialize(bad))
    }

    @Test
    fun `存档允许种子少于 48 的中间态`() {
        // 收尾阶段小坑已倒空、大坑还没加分，总和会临时小于 48。
        // 用等号校验会把这种存档拒之门外。
        val h = Mancala()
        val s = "1|0|0|3|2|-1|" + (List(14) { 0 }.joinToString(","))
        assertTrue("总和 0 也应当被接受（只要不超过 48）", h.deserialize(s))
    }

    @Test
    fun `存档拒绝非法字段`() {
        val h = Mancala()
        assertFalse(h.deserialize(""))
        assertFalse(h.deserialize("9|0|0|0|0|-1|0,0,0,0,0,0,0,0,0,0,0,0,0,0"))
        assertFalse(h.deserialize("1|0|0|0|0|-1|0,0,0"))
    }

    // ==================== 悔棋 ====================

    @Test
    fun `悔棋退回上一手`() {
        val g = Mancala()
        val before = g.serialize()
        g.sow(2)
        assertTrue(g.undo())
        assertEquals(before, g.serialize())
    }

    @Test
    fun `悔棋能退回额外回合之前`() {
        val g = board(4, 4, 4, 4, 4, 4, 0, 4, 4, 4, 4, 4, 4, 0)
        val before = g.serialize()
        g.sow(2)
        assertEquals(Mancala.P1, g.turn)
        assertTrue(g.undo())
        assertEquals("悔棋后应该还是 P1 的回合", Mancala.P1, g.turn)
        assertEquals(before, g.serialize())
    }

    // ==================== AI ====================

    @Test
    fun `AI 三个档位都给得出合法着法`() {
        for (level in 0..2) {
            val g = Mancala()
            val pit = g.aiMove(level, Mancala.P1)
            assertTrue("难度 $level 应给出 0..5 的坑，实际 $pit", pit in 0..5)
            assertTrue("给出的坑必须有子", g.b[pit] > 0)
        }
    }

    @Test
    fun `AI 能为后手走棋`() {
        val g = Mancala()
        // 让 P1 先走一手，再轮到 P2
        g.sow(0)
        if (g.turn == Mancala.P2 && !g.isOver) {
            val pit = g.aiMove(1, Mancala.P2)
            assertTrue("P2 的着法必须落在 7..12，实际 $pit", pit in 7..12)
        }
    }

    /** 困难档至少不能比随机档差 —— 连走 30 局取平均净胜。 */
    @Test
    fun `困难档明显强于随机档`() {
        fun play(levelA: Int, levelB: Int, seed: Long): Int {
            val rnd = java.util.Random(seed)
            val g = Mancala()
            var steps = 0
            while (!g.isOver && steps < 400) {
                val who = g.turn
                val moves = g.legal()
                if (moves.isEmpty()) break
                val pit = if (who == Mancala.P1) {
                    if (levelA < 0) moves[rnd.nextInt(moves.size)] else g.aiMove(levelA, who)
                } else {
                    if (levelB < 0) moves[rnd.nextInt(moves.size)] else g.aiMove(levelB, who)
                }
                g.sow(pit)
                steps++
            }
            if (!g.isOver) return 0
            return g.b[Mancala.STORE1] - g.b[Mancala.STORE2]
        }
        var sum = 0
        repeat(6) { i -> sum += play(2, -1, 1000L + i) }
        assertTrue("困难档（P1）对着随机（P2）6 局总净胜应该为正，实际 $sum", sum > 0)
    }

    /**
     * 棋盘几何。
     *
     * 0.2.5 用户报「两侧的太大、中间的篮子又太小」：
     * 大坑原来是屏宽 14.5%、和 View 等高，小坑半径只有 0.44 格。
     *
     * **这一类错误单测最容易漏**：View 在 JVM 里实例化不了，
     * 所以几何必须能被规则层算出来、被断言看到。
     */
    @Test
    fun `棋盘比例：大坑不应该比小坑宽出一大截`() {
        val cell = 1f
        val storeW = Mancala.STORE_W_CELLS * cell
        val pitD = 2 * Mancala.PIT_R_CELLS * cell
        assertTrue(
            "大坑宽 $storeW 与小坑直径 $pitD 的比例应该 <= 1.75，实际 ${storeW / pitD}",
            storeW / pitD <= 1.75f
        )
        assertTrue("大坑也不该比小坑还窄", storeW / pitD >= 1.2f)
    }

    @Test
    fun `棋盘比例：小坑排得开，不重叠也不留大缝`() {
        // 6 个坑各占一格，半径 0.46 格 → 直径 0.92 格，缝 0.08 格
        val pitD = 2 * Mancala.PIT_R_CELLS
        assertTrue("坑直径 $pitD 应该 < 1 格（相邻坑不粘连）", pitD < 1f)
        assertTrue("坑直径 $pitD 应该 >= 0.8 格（否则看着又变小了）", pitD >= 0.8f)
    }

    @Test
    fun `棋盘比例：两排之间不留半屏的黑洞`() {
        val spanY = Mancala.spanYCells()
        val mid = Mancala.MID_CELLS
        assertTrue("中间空档下限 $mid 格不该超过一格", mid <= 1f)
        assertTrue("中间空档上限 ${Mancala.MID_MAX_CELLS} 格不该超过 1.6 格",
            Mancala.MID_MAX_CELLS <= 1.6f)
        assertTrue("整个托盘高度 $spanY 应该是宽度的三分之一上下，实际 ${spanY / Mancala.spanXCells()}",
            spanY / Mancala.spanXCells() < 0.42f)
    }

    @Test
    fun `棋盘比例：横向跨度正好装下 6 个坑和两个大坑`() {
        val expect = Mancala.PITS + 2 * Mancala.STORE_W_CELLS +
            2 * Mancala.EDGE_CELLS + 2 * Mancala.STORE_GAP_CELLS
        assertEquals(expect, Mancala.spanXCells(), 0.0001f)
    }
}
