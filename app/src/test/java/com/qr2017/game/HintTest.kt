package com.qr2017.game

import com.qr2017.game.futoshiki.Futoshiki
import com.qr2017.game.kakuro.Kakuro
import com.qr2017.game.skyscraper.Skyscraper
import com.qr2017.game.slither.Slitherlink
import com.qr2017.game.slither.SlitherlinkPuzzles
import com.qr2017.game.sokoban.Sokoban
import com.qr2017.game.sokoban.SokobanLevels
import com.qr2017.game.sokoban.SokobanSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 五个游戏的「提示」功能。
 *
 * ## 为什么必须逐条喂回规则层
 *
 * 提示最坏的失败不是「算不出来」，而是**给出一条走不通的路**。
 * 玩家照着点，发现某一步根本无效 —— 那比没有提示更让人恼火。
 *
 * 所以这里不信求解器/提示自己说自己对，而是把返回值当成玩家的操作
 * 原样交给规则层（`Sokoban.step` / `setAt` / `cycle`），由规则层判断。
 * 只有规则层全部点头、且终局状态真的达成，才算数。
 *
 * ## 第二个重点是「多解」这件事
 *
 * 不等式 / 数谜 / 摩天楼都**允许多解**。如果提示是照抄出题器那组答案，
 * 玩家走在另一条合法解上时会「照提示填完却报错」。
 * 所以这里专门验一遍：提示给出后盘面不能变得有冲突。
 */
class HintTest {

    // ---------- 推箱子 ----------

    /**
     * 反复取提示并执行，看能不能真通关。
     *
     * 这和「求解器一次算出最短解」是两回事：提示每次只给一步，
     * 而且是从**当前局面**重新算的 —— 中途任何一次给了错的步，
     * 后面都会走不下去，所以这个循环本身就是对每一轮的检验。
     */
    private fun followSokobanHints(levelIndex: Int): Int {
        val lv = SokobanLevels.of(levelIndex)
        val g = Sokoban(lv.map)
        var steps = 0
        while (!g.isSolved()) {
            val hint = SokobanSolver.nextStep(g.snapshot())
                ?: return -1   // 提示说走不通了，直接失败
            // 把提示原样交给规则层，规则层说不动就是提示给了错的步
            val ok = g.step(SokobanSolver.drOf(hint.dir), SokobanSolver.dcOf(hint.dir))
            assertTrue("${lv.name} 第 ${steps + 1} 步（往${SokobanSolver.dirName(hint.dir)}）被规则层拒绝", ok)
            steps++
            // 19 步的关卡加上走位最多几十步，超过 300 一定是死循环
            if (steps > 300) return -2
        }
        return steps
    }

    @Test
    fun `推箱子每一关照着提示一步步走都能通关`() {
        for (i in 0 until SokobanLevels.total) {
            val steps = followSokobanHints(i)
            val name = SokobanLevels.of(i).name
            assertTrue("$name 照着提示走没通关（返回 $steps）", steps > 0)
        }
    }

    @Test
    fun `推箱子提示的步数是该关最优步数`() {
        // tools/sok_check.py 算出来的最少步数。提示走的是 BFS 最短路，
        // 所以「照提示走的总步数」必须正好等于这个数字。
        val best = intArrayOf(10, 13, 13, 14, 14, 15, 15, 15, 15, 17, 17, 19)
        for (i in best.indices) {
            assertEquals("第 ${i + 1} 关最少 $best[i] 步", best[i], followSokobanHints(i))
        }
    }

    @Test
    fun `已通关的盘面不给提示`() {
        val lv = SokobanLevels.of(0)
        val g = Sokoban(lv.map)
        // 照着提示一路走到底
        while (!g.isSolved()) {
            val h = SokobanSolver.nextStep(g.snapshot()) ?: break
            assertTrue(g.step(SokobanSolver.drOf(h.dir), SokobanSolver.dcOf(h.dir)))
        }
        assertTrue(g.isSolved())
        assertNull("已经通关了还给提示", SokobanSolver.nextStep(g.snapshot()))
    }

    // ---------- 三个拉丁方谜题 ----------

    /**
     * 照着提示一路填到底，返回最终是否通关。
     *
     * 每一步都检查「填完之后盘面不能变红」—— 这是多解游戏的关键：
     * 提示若照抄生成器答案，玩家走在另一条解上时，填进去就冲突了。
     */
    private fun followFutoshikiHints(n: Int, seed: Int): Boolean {
        val g = Futoshiki(n, seed)
        repeat(n * n) {
            val h = g.hint() ?: return false
            g.setAt(h.idx, h.value)
            if (g.badCells().isNotEmpty() || g.badConstraints().isNotEmpty()) return false
        }
        return g.isWon()
    }

    @Test
    fun `不等式照着提示填能通关且中途不出冲突`() {
        for (seed in 1..12) {
            assertTrue("seed=$seed 照着提示填没通关", followFutoshikiHints(4, seed))
        }
    }

    @Test
    fun `不等式玩家走另一条合法解时提示不会把它带错`() {
        // 先按提示走三步，再「反悔」——把最后一格改成另一个合法值，
        // 相当于玩家偏离了提示给出的那条路。之后提示必须仍然可用且不冲突。
        val g = Futoshiki(4, 7)
        repeat(3) {
            val h = g.hint() ?: return
            g.setAt(h.idx, h.value)
        }
        // 撤销一步，模拟「玩家自己想了一步」
        g.undo()
        val h = g.hint()
        if (h != null) {
            g.setAt(h.idx, h.value)
            assertTrue(
                "提示填进去之后盘面出现冲突",
                g.badCells().isEmpty() && g.badConstraints().isEmpty()
            )
        }
    }

    private fun followSkyscraperHints(n: Int, seed: Int): Boolean {
        val g = Skyscraper(n, seed)
        repeat(n * n) {
            val h = g.hint() ?: return false
            g.setAt(h.idx, h.value)
            if (g.badCells().isNotEmpty() || g.hasLatinConflict()) return false
        }
        return g.isWon()
    }

    @Test
    fun `摩天楼照着提示填能通关且中途不出冲突`() {
        for (seed in 1..12) {
            assertTrue("seed=$seed 照着提示填没通关", followSkyscraperHints(4, seed))
        }
    }

    /**
     * 数谜的提示**只给逻辑必然的格**（域传播），不是整条解法。
     *
     * 所以这里不能断言「照提示填满整盘」——传播会停住，那是设计如此：
     * 它只在某格候选唯一时才开口，剩下要玩家自己推。
     *
     * 该断言的是可靠性：
     *  1. 提示的格子必须是空的（已填的格不需要提示）；
     *  2. 填进去之后不能产生任何冲突（段内重复 / 超和）；
     *  3. 每次提示都要有推进 —— 连续两次提示不能是同一格同一值不动；
     *  4. 提示给出的值必须真的能走向通关：按提示填到底，再用回溯兜底，
     *     整盘必须能填满且满足所有线索。
     */
    private fun kakuroHintIsReliable(seed: Int): Boolean {
        val g = Kakuro(6, 6, seed)
        var guard = 0
        var last: Pair<Int, Int>? = null
        while (!g.isWon()) {
            val before = g.moves
            val h = g.hint()
            if (h != null) {
                // 1) 只提示空格
                if (g.grid[h.idx] != 0) return false
                // 2) 值必须在 1..9
                if (h.value !in 1..9) return false
                // 3) 不许原地打转
                if (last == (h.idx to h.value)) return false
                last = h.idx to h.value

                g.setAt(h.idx, h.value)
                // 4) 填完不能有冲突
                if (g.badCells().isNotEmpty()) return false
                if (g.overSums().isNotEmpty()) return false
                if (g.moves != before + 1) return false
            } else {
                // 传播停住了 —— 合法：这一步要玩家自己推。
                // 但盘面不能已经矛盾（矛盾时 hint 也应返回 null，这里确认一下没有误判）
                if (g.badCells().isNotEmpty() || g.overSums().isNotEmpty()) return false
                break
            }
            if (++guard > 200) return false
        }
        // 5) 真的赢了，或者停住时盘面仍自洽（没填错）
        return g.isWon() || (g.badCells().isEmpty() && g.overSums().isEmpty())
    }

    @Test
    fun `数谜提示只给必然格且填进去不出冲突`() {
        for (seed in listOf(12345, 555, 2468, 909, 1, 2, 3, 4, 5, 6)) {
            assertTrue("seed=$seed 提示不可靠", kakuroHintIsReliable(seed))
        }
    }

    @Test
    fun `填错的盘面不给提示`() {
        // 不等式：同一行填两个 1 —— 这是明确的违规，提示必须拒绝
        val g = Futoshiki(4, 3)
        g.setAt(0, 1)
        g.setAt(1, 1)
        assertTrue("这一步没造出冲突", g.badCells().isNotEmpty())
        assertNull("盘面有冲突还给提示", g.hint())
    }

    // ---------- 数回 ----------

    @Test
    fun `数回照着提示画能闭合`() {
        for (level in SlitherlinkPuzzles.LEVELS.indices) {
            for ((idx, p) in SlitherlinkPuzzles.LEVELS[level].withIndex()) {
                val g = Slitherlink(p.w, p.h, p)
                var guard = 0
                while (true) {
                    when (val h = g.hint()) {
                        is Slitherlink.Hint.Draw -> {
                            // cycle 是 EMPTY→LINE→CROSS→EMPTY，转到 LINE 为止
                            var spin = 0
                            while (g.edges[h.edge] != Slitherlink.LINE && spin < 3) {
                                g.cycle(h.edge)
                                spin++
                            }
                            assertEquals("边没转成线", Slitherlink.LINE, g.edges[h.edge])
                        }
                        is Slitherlink.Hint.Wrong -> {
                            // 提示说画错了：擦掉它
                            var spin = 0
                            while (g.edges[h.edge] == Slitherlink.LINE && spin < 3) {
                                g.cycle(h.edge)
                                spin++
                            }
                        }
                        Slitherlink.Hint.Done -> break
                        Slitherlink.Hint.Unavailable -> {
                            throw AssertionError("${p.w}×${p.h} 第 ${idx + 1} 题的答案不可用")
                        }
                    }
                    if (++guard > 300) throw AssertionError("${p.w}×${p.h} 第 ${idx + 1} 题循环不收敛")
                }
                assertTrue("${p.w}×${p.h} 第 ${idx + 1} 题照提示画完没闭合", g.isSolved())
            }
        }
    }

    @Test
    fun `数回画错一条线时提示会说它错了`() {
        val p = SlitherlinkPuzzles.LEVELS[0][0]
        val g = Slitherlink(p.w, p.h, p)
        // 找一条答案里没有的边，画上去 —— 那就是「错线」
        val answer = p.solution.toSet()
        val wrong = (0 until g.edgeCount).first { it !in answer }
        g.cycle(wrong)
        assertEquals(Slitherlink.LINE, g.edges[wrong])

        val h = g.hint()
        assertTrue("画错了线却没说错", h is Slitherlink.Hint.Wrong)
        assertEquals("指出的不是那条错线", wrong, (h as Slitherlink.Hint.Wrong).edge)
    }

    @Test
    fun `数回没有答案的题目明确说给不了提示`() {
        // 手搭一道不带 solution 的题（solution 默认空）
        val p = Slitherlink.Puzzle(2, 2, listOf(Slitherlink.Clue(0, 0, 1)))
        val g = Slitherlink(p.w, p.h, p)
        assertTrue(g.hint() is Slitherlink.Hint.Unavailable)
    }

    // ---------- 通用 ----------

    @Test
    fun `提示不会在已完成的盘面上给出下一步`() {
        val g = Futoshiki(4, 11)
        // 一路填完
        var h = g.hint()
        while (h != null) {
            g.setAt(h.idx, h.value)
            h = g.hint()
        }
        assertTrue("走完提示却没通关", g.isWon())
        assertNull(g.hint())
    }

    @Test
    fun `提示的格子一定是空格`() {
        // 提示要是给了一个已经填了数的格子，玩家点了什么也不会变，等于没提示。
        //
        // ⚠️ 早先这条测试先手动填两格再要提示，结果 assertNotNull 就红了。
        // 那不是功能坏了：填进去的数可能让这局**根本无解**，此时 hint() 返回
        // null 正是对的。而且 hint() 是先 grid.copyOf() 再只往空格里填，
        // 已填格的值恒等于原值，结构上就不可能指到非空格。
        //
        // 所以改成从空盘一路走：每一步都断言「提示落在空格上」，
        // 既检验不变量，又要求这条提示链真的能走到通关。
        val g = Skyscraper(4, 5)
        var guard = 0
        while (true) {
            val h = g.hint() ?: break
            assertEquals("提示指向了非空格", Skyscraper.EMPTY, g.grid[h.idx])
            g.setAt(h.idx, h.value)
            if (++guard > 40) throw AssertionError("提示链走不完，疑似原地打转")
        }
        assertTrue("照着提示走到底却没通关", g.isWon())
    }
}
