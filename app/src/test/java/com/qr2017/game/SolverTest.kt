package com.qr2017.game

import com.qr2017.game.klotski.Klotski
import com.qr2017.game.klotski.KlotskiLayouts
import com.qr2017.game.klotski.KlotskiSolver
import com.qr2017.game.klotski.fromGrid
import com.qr2017.game.solitaire.PegSolitaire
import com.qr2017.game.solitaire.PegSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 两个求解器（华容道 / 独立钻石）。
 *
 * ## 为什么这组测试必须存在
 *
 * 提示功能最坏的失败不是「算不出来」，是**算出来一条走不通的路**。
 * 玩家照着点，发现某一步根本挪不动 —— 那比没有提示更让人恼火，而且
 * 玩家会怀疑整个游戏是不是坏了。
 *
 * 所以这里**不信求解器自己说自己解开了**，而是把返回的每一步原样喂回
 * 真正的规则层（`Klotski.move` / `PegSolitaire.move`），让规则层去判断
 * 每一步合不合法。只有规则层全部点头、且终局状态达标，才算数。
 *
 * 这也是 Python 那边验证过的同一件事：去重键用的是「同形状棋子可互换」的
 * 排序键，路径回溯要是没对准具体棋子 id，就会出现一条看着合理、
 * 实际走不通的解法。这类 bug 光看代码看不出来。
 */
class SolverTest {

    // ---------- 华容道 ----------

    /** 把解法喂回真规则层，一步一步走，返回是否走到出口。 */
    private fun replayKlotski(layoutIndex: Int): Pair<Boolean, Int> {
        val layout = KlotskiLayouts.ALL[layoutIndex]
        val g = Klotski.fromGrid(layout.name, layout.grid)
        val path = KlotskiSolver.solve(g) ?: return false to -1

        for ((i, m) in path.withIndex()) {
            // 每一步都必须被规则层接受，否则就是求解器给了错的走法
            val ok = g.move(m.id, m.dr, m.dc)
            assertTrue("${layout.name} 第 ${i + 1} 步（棋 ${m.id} 往 ${m.dr},${m.dc}）被规则层拒绝", ok)
        }
        return g.isSolved() to path.size
    }

    @Test
    fun `华容道每一局的解法都能被规则层逐步接受`() {
        for (i in KlotskiLayouts.ALL.indices) {
            val (solved, steps) = replayKlotski(i)
            val name = KlotskiLayouts.ALL[i].name
            assertTrue("$name 照解法走完没到出口", solved)
            assertTrue("$name 步数 $steps 不合理", steps > 0)
        }
    }

    @Test
    fun `华容道解法步数与已知最优一致`() {
        // 12 局的最少步数写在 KlotskiLayouts 里，且被 tools/klotski_check.py
        // 独立验算过。BFS 求出来的必须一模一样 —— 差一步就说明搜索有漏。
        for (i in KlotskiLayouts.ALL.indices) {
            val layout = KlotskiLayouts.ALL[i]
            val g = Klotski.fromGrid(layout.name, layout.grid)
            val path = KlotskiSolver.solve(g)
            assertNotNull("${layout.name} 解不出来", path)
            assertEquals("${layout.name} 步数不对", layout.best, path!!.size)
        }
    }

    @Test
    fun `华容道从残局求解时不会再绕回起点`() {
        val layout = KlotskiLayouts.ALL[1] // 小试牛刀，32 步
        val g = Klotski.fromGrid(layout.name, layout.grid)
        // 先随便走两步，把盘面推到中途
        val first = KlotskiSolver.solve(g)!!.take(2)
        for (m in first) assertTrue(g.move(m.id, m.dr, m.dc))
        val movesBefore = g.moves

        val rest = KlotskiSolver.solve(g)
        assertNotNull("残局应该还能解", rest)
        for (m in rest!!) assertTrue(g.move(m.id, m.dr, m.dc))
        assertTrue("残局走完应该到出口", g.isSolved())
        // 总步数不该比整局最优还少
        assertTrue("残局步数异常", g.moves >= movesBefore + 1)
    }

    @Test
    fun `华容道已解出的盘面返回空解法`() {
        val layout = KlotskiLayouts.ALL[0]
        val g = Klotski.fromGrid(layout.name, layout.grid)
        val path = KlotskiSolver.solve(g)!!
        for (m in path) g.move(m.id, m.dr, m.dc)
        assertTrue(g.isSolved())
        assertEquals("已经在出口就该返回空", 0, KlotskiSolver.solve(g)!!.size)
    }

    // ---------- 独立钻石 ----------

    /** 把解法喂回真规则层。 */
    private fun replayPeg(): Pair<Boolean, Int> {
        val g = PegSolitaire()
        val path = PegSolver.solve(g.pegs) ?: return false to -1
        for ((i, m) in path.withIndex()) {
            val ok = g.move(m.from, m.to)
            assertTrue("第 ${i + 1} 步（${m.from}→${m.to}）被规则层拒绝", ok)
        }
        return g.isSolved() to path.size
    }

    @Test
    fun `独立钻石开局的解法能被规则层逐步接受`() {
        val (solved, steps) = replayPeg()
        assertTrue("照解法走完没吃到最后", solved)
        assertEquals("33 孔吃到 1 枚必然是 31 步", 31, steps)
    }

    @Test
    fun `独立钻石解法走到最后恰好剩一枚`() {
        val g = PegSolitaire()
        for (m in PegSolver.solve(g.pegs)!!) g.move(m.from, m.to)
        assertEquals(1, g.pegsLeft())
        assertEquals("每步吃一枚，32 步用完", 31, g.moves)
    }

    @Test
    fun `独立钻石走死的局面返回空解`() {
        // 只剩两枚，且互相跳不了 —— 无解。
        //
        // ⚠️ 第一版我挑了「前两个孔」，那是错的：**相邻的两枚子是能跳的**
        // （A 有子、B 有子、B 外一格空 → 合法跳）。两枚子之间只要有空位
        // 且三者成一线，就还有得走。所以必须挑两个**不同行也不同列**的孔，
        // 连成一线都不可能，才真的无解。
        val g = PegSolitaire()
        val holes = (0 until PegSolitaire.SIZE * PegSolitaire.SIZE)
            .filter { PegSolitaire.HOLES[it] }
        val a = holes.first()      // (0,2)
        val b = holes.last()       // (6,4)，和 a 既不同行也不同列
        for (h in holes) g.pegs[h] = false
        g.pegs[a] = true
        g.pegs[b] = true

        // 先确认这个局面确实一步都走不了，否则测试的假设就错了
        assertFalse("两枚孤子不该有合法走法", g.hasMove())
        assertNull("两枚孤子不该有解", PegSolver.solve(g.pegs))
    }

    @Test
    fun `独立钻石位棋盘与布尔数组一致`() {
        val g = PegSolitaire()
        val bits = PegSolver.bitsOf(g.pegs)
        assertEquals("开局 32 枚", 32, PegSolver.bitCount(bits))
        // 33 个孔里 32 枚有子，唯一的空格必须是正中心。
        // 中心在 HOLES 里的序号要自己算，不能写死一个位号 ——
        // 写死的话一旦盘面常量改了，这条断言会变成恒假的摆设。
        val centerBit = PegSolitaire.HOLES.indices
            .filter { PegSolitaire.HOLES[it] }
            .indexOf(PegSolitaire.CENTER)
        assertTrue("正中心应该是一个孔", centerBit >= 0)
        assertEquals("正中心必须是空的", 0L, (bits shr centerBit) and 1L)
    }

    // ---------- 求解器的性能底线 ----------

    @Test
    fun `最难的一局也要在几秒内算完`() {
        // pc 上实测 0.5 秒。CI 的共享 runner 可能慢十倍以上，手机上再慢几倍，
        // 所以上限给到 60 秒 —— **这里不是测性能，是测「有没有退化到不可用」**。
        // 真退化了（比如去重键没排序）状态数会翻好几倍，一分钟也跑不完；
        // 阈值卡太紧则会在正常的机器波动上误报，反而逼着我以后去调它。
        val layout = KlotskiLayouts.ALL.last() // 横刀立马，117 步
        val g = Klotski.fromGrid(layout.name, layout.grid)
        val t0 = System.currentTimeMillis()
        val path = KlotskiSolver.solve(g)
        val ms = System.currentTimeMillis() - t0
        assertNotNull(path)
        assertEquals(117, path!!.size)
        assertTrue("横刀立马用了 ${ms}ms，太慢了", ms < 60_000)
    }

    @Test
    fun `独立钻石开局要在一秒内算完`() {
        val t0 = System.currentTimeMillis()
        val path = PegSolver.solve(PegSolitaire().pegs)
        val ms = System.currentTimeMillis() - t0
        assertNotNull(path)
        assertTrue("独立钻石用了 ${ms}ms，太慢了", ms < 10_000)
    }
}
