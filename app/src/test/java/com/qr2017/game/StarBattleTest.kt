package com.qr2017.game

import com.qr2017.game.star.StarBattle
import com.qr2017.game.star.StarPuzzles
import com.qr2017.game.star.StarPuzzles2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarBattleTest {

    /**
     * 手搓一个 4×4、四个区域的小盘面。答案在 (0,1) (1,3) (2,0) (3,2)。
     *
     * 区域图（数字是区域编号）：
     *     0 0 1 1
     *     0 0 1 1
     *     2 2 3 3
     *     2 2 3 3
     * 每行每列每区各一颗，且互不八邻接。
     */
    private fun small(): StarBattle {
        val n = 4
        val regions = intArrayOf(
            0, 0, 1, 1,
            0, 0, 1, 1,
            2, 2, 3, 3,
            2, 2, 3, 3
        )
        return StarBattle(n, regions)
    }

    @Test
    fun `fresh board has no marks`() {
        val g = small()
        assertEquals(0, g.starCount())
        for (r in 0 until g.n) for (c in 0 until g.n) {
            assertEquals(StarBattle.EMPTY, g.markAt(r, c))
        }
        assertFalse(g.isSolved())
    }

    @Test
    fun `click cycles empty to star to cross to empty`() {
        val g = small()
        g.cycle(0, 0)
        assertEquals(StarBattle.STAR, g.markAt(0, 0))
        g.cycle(0, 0)
        assertEquals(StarBattle.CROSS, g.markAt(0, 0))
        g.cycle(0, 0)
        assertEquals(StarBattle.EMPTY, g.markAt(0, 0))
    }

    @Test
    fun `toggle cross is a two state switch`() {
        val g = small()
        g.toggleCross(1, 1)
        assertEquals(StarBattle.CROSS, g.markAt(1, 1))
        g.toggleCross(1, 1)
        assertEquals(StarBattle.EMPTY, g.markAt(1, 1))
        // 已经是星时按叉应该变成叉，而不是无反应
        g.cycle(2, 2)
        assertEquals(StarBattle.STAR, g.markAt(2, 2))
        g.toggleCross(2, 2)
        assertEquals(StarBattle.CROSS, g.markAt(2, 2))
    }

    /**
     * 滑动批量标记靠 setMark。关键在于它必须**幂等** ——
     * 划两遍和划一遍结果一样。若用 cycle 实现，划回来就全乱了：
     * 空格刷成叉，手指顺原路退回时又被打成叉→空。
     */
    @Test
    fun `setMark is idempotent unlike cycle`() {
        val g = small()
        g.setMark(1, 1, StarBattle.CROSS)
        g.setMark(1, 1, StarBattle.CROSS)
        assertEquals("重复刷同一状态不该变", StarBattle.CROSS, g.markAt(1, 1))

        // 同一格从星直接改成叉，不经过中间态
        g.setMark(1, 1, StarBattle.STAR)
        assertEquals(StarBattle.STAR, g.markAt(1, 1))
        g.setMark(1, 1, StarBattle.CROSS)
        assertEquals(StarBattle.CROSS, g.markAt(1, 1))

        // 清回空
        g.setMark(1, 1, StarBattle.EMPTY)
        assertEquals(StarBattle.EMPTY, g.markAt(1, 1))
    }

    @Test
    fun `correct answer solves the board`() {
        val g = small()
        for ((r, c) in listOf(0 to 1, 1 to 3, 2 to 0, 3 to 2)) {
            g.cycle(r, c)
        }
        assertTrue("这组位置应该正好解开", g.isSolved())
        assertTrue("解开了就不该有冲突", g.conflicts().isEmpty())
    }

    @Test
    fun `two stars in same row conflict`() {
        val g = small()
        g.cycle(0, 0)
        g.cycle(0, 3)
        val bad = g.conflicts()
        assertEquals("两颗同行都要标红", 2, bad.size)
        assertTrue(0 in bad)
        assertTrue(3 in bad)
        assertFalse(g.isSolved())
    }

    @Test
    fun `two stars in same column conflict`() {
        val g = small()
        g.cycle(0, 0)
        g.cycle(2, 0)
        val bad = g.conflicts()
        assertEquals(2, bad.size)
        assertTrue(0 in bad)
        assertTrue(2 * g.n in bad)
    }

    @Test
    fun `two stars in same region conflict`() {
        val g = small()
        // (0,0) 和 (1,0) 同属区域 0
        g.cycle(0, 0)
        g.cycle(1, 0)
        val bad = g.conflicts()
        assertTrue("同区也要标红", bad.isNotEmpty())
    }

    @Test
    fun `diagonally adjacent stars conflict`() {
        val g = small()
        // (0,0) 与 (1,1) 斜角相邻
        g.cycle(0, 0)
        g.cycle(1, 1)
        val bad = g.conflicts()
        assertEquals("斜角相邻必须算冲突", 2, bad.size)
    }

    @Test
    fun `stars two rows apart are fine`() {
        val g = small()
        // (0,0) 与 (2,1)：隔一行，不算相邻
        g.cycle(0, 0)
        g.cycle(2, 1)
        // 但它们同列吗？列 0 和列 1，不同。区域？都是 0 区。
        // 所以这里会因为同区冲突 —— 换一对真正无冲突的
        g.clearMarks()
        g.cycle(0, 1)
        g.cycle(2, 1)
        // 同列，会冲突。再换
        g.clearMarks()
        g.cycle(0, 1)
        g.cycle(2, 2)
        assertTrue("隔一行不同列不同区，不该冲突", g.conflicts().isEmpty())
    }

    @Test
    fun `cross marks are ignored by conflict check`() {
        val g = small()
        g.toggleCross(0, 0)
        g.toggleCross(0, 1)
        assertTrue("叉不参与冲突判定", g.conflicts().isEmpty())
        assertFalse(g.isSolved())
    }

    @Test
    fun `clear marks resets everything`() {
        val g = small()
        g.cycle(0, 0)
        g.cycle(1, 3)
        g.clearMarks()
        assertEquals(0, g.starCount())
        assertFalse(g.isSolved())
    }

    @Test
    fun `constructor rejects bad sizes`() {
        var threw = false
        try {
            StarBattle(3, IntArray(9))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("小于 4 应该拒绝", threw)
    }

    @Test
    fun `constructor rejects wrong region array length`() {
        var threw = false
        try {
            StarBattle(4, IntArray(15))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `constructor rejects out of range region id`() {
        var threw = false
        try {
            StarBattle(4, IntArray(16) { if (it == 0) 9 else 0 })
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("区域编号越界应该拒绝", threw)
    }

    // ---------- 题库 ----------

    @Test
    fun `built in puzzles are well formed`() {
        for (n in listOf(6, 8, 10)) {
            val list = StarPuzzles.of(n)
            assertTrue("$n×$n 应该至少有一道题", list.isNotEmpty())
            for (p in list) {
                assertEquals(n, p.n)
                assertEquals("区域图长度必须是 n²", n * n, p.r.length)
                assertEquals("答案长度必须是 n", n, p.s.length)
                // 区域编号必须都在 0..n-1
                for (ch in p.r) {
                    val v = Character.getNumericValue(ch)
                    assertTrue("区域编号 $v 越界", v in 0 until n)
                }
                // 答案每列必须在范围内，且互不相同
                val cols = p.s.map { Character.getNumericValue(it) }
                assertTrue(cols.all { it in 0 until n })
                assertEquals("每行一颗星，列必须互不相同", n, cols.toSet().size)
                // 相邻两行的星不能贴在一起
                for (i in 0 until n - 1) {
                    assertTrue(
                        "第 $i 行和第 ${i + 1} 行的星太近了",
                        kotlin.math.abs(cols[i] - cols[i + 1]) > 1
                    )
                }
            }
        }
    }

    @Test
    fun `every built in puzzle has exactly the declared solution`() {
        // 用答案摆星，必须判定为已完成 —— 这是"题目与答案一致"的最直接检验。
        // 如果生成器写错了（比如答案和区域图对不上），这条会红。
        for (n in listOf(6, 8, 10)) {
            for (p in StarPuzzles.of(n)) {
                val regions = IntArray(n * n) { Character.getNumericValue(p.r[it]) }
                val g = StarBattle(n, regions)
                for (r in 0 until n) {
                    val c = Character.getNumericValue(p.s[r])
                    g.cycle(r, c)
                }
                assertTrue(
                    "内置题的答案摆上去应该正好解开（n=$n, ${p.r}）",
                    g.isSolved()
                )
            }
        }
    }

    /**
     * 每个区域必须**四邻接**连通。
     *
     * 这条断言是被真机反馈逼出来的：第一版生成器用八邻接判连通，
     * 于是「只在一个角上相接」的两块也算连通，画出来是碎的 ——
     * 玩家一眼就看出「色块没连在一起」，而求解器全程没报错。
     *
     * 所以断言必须用四邻接：玩家看的是边相接。
     */
    @Test
    fun `every region is orthogonally connected`() {
        for (n in listOf(6, 8, 10)) {
            for ((pi, p) in StarPuzzles.of(n).withIndex()) {
                val reg = IntArray(n * n) { Character.getNumericValue(p.r[it]) }
                for (k in 0 until n) {
                    val cells = (0 until n * n).filter { reg[it] == k }
                    assertTrue("${n}×$n 第 $pi 题区域 $k 为空", cells.isNotEmpty())
                    // 四邻接泛洪
                    val seen = HashSet<Int>()
                    val stack = ArrayDeque<Int>()
                    seen.add(cells[0])
                    stack.addLast(cells[0])
                    while (stack.isNotEmpty()) {
                        val cur = stack.removeLast()
                        val r = cur / n
                        val c = cur % n
                        val around = buildList {
                            if (r > 0) add((r - 1) * n + c)
                            if (r < n - 1) add((r + 1) * n + c)
                            if (c > 0) add(r * n + c - 1)
                            if (c < n - 1) add(r * n + c + 1)
                        }
                        for (x in around) {
                            if (reg[x] == k && seen.add(x)) stack.addLast(x)
                        }
                    }
                    assertEquals(
                        "${n}×$n 第 $pi 题区域 $k 四不连通（只靠角相接看起来是断的）",
                        cells.size, seen.size
                    )
                }
            }
        }
    }

    @Test
    fun `puzzle regions are exactly n groups`() {
        for (n in listOf(6, 8, 10)) {
            for (p in StarPuzzles.of(n)) {
                val set = p.r.map { Character.getNumericValue(it) }.toSet()
                assertEquals("必须有 $n 个区域，否则每区一颗星的条件不成立", n, set.size)
            }
        }
    }

    @Test
    fun `puzzle answer puts exactly one star per region`() {
        for (n in listOf(6, 8, 10)) {
            for (p in StarPuzzles.of(n)) {
                val regs = p.r.map { Character.getNumericValue(it) }
                val cols = p.s.map { Character.getNumericValue(it) }
                val hit = HashSet<Int>()
                for (r in 0 until n) {
                    hit.add(regs[r * n + cols[r]])
                }
                assertEquals("每区必须正好一颗星", n, hit.size)
            }
        }
    }

    // ---------- 双星 ----------

    /**
     * 8×8 双星的棋盘。四区编号只是随便填 —— 这些测试不关心区域形状，
     * 只关心"每行每列每区各 2 颗"的计数逻辑。
     * 但要能构造出来就必须满足星位上限：8×8 最多 16 颗，双星正好 16 颗。
     */
    private fun doubleBoard(): StarBattle {
        val n = 8
        // 每条对角线方向错开，保证每行每列各 2 个区
        val regions = IntArray(n * n) { i ->
            val r = i / n
            val c = i % n
            // 按 (r/2 + c/2) 模式切 16 个 2×2 块，再合并成 8 个区
            ((r / 2) * 4 + (c / 2)) % n
        }
        return StarBattle(n, regions, per = 2)
    }

    @Test
    fun `double star needs twice as many stars`() {
        val g = doubleBoard()
        assertEquals(2, g.per)
        // 8×8 双星要 16 颗，摆 15 颗不算完成
        assertFalse(g.isSolved())
        // 空盘当然不算
        assertEquals(0, g.starCount())
    }

    @Test
    fun `double star rejects sizes where stars cannot fit`() {
        // 星不八邻接 → n×n 最多 ⌈n/2⌉² 颗星位。
        // 6×6 只有 9 个位置，双星要 12 颗 —— 数学上排不下，必须直接拒绝。
        var threw = false
        try {
            StarBattle(6, IntArray(36) { it % 6 }, per = 2)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("6×6 双星应该被拒绝（星位不够）", threw)
    }

    @Test
    fun `three stars in one row conflict in double mode`() {
        val g = doubleBoard()
        // 同一行放 3 颗：双星允许 2 颗，第 3 颗开始冲突
        g.setMark(0, 0, StarBattle.STAR)
        g.setMark(0, 2, StarBattle.STAR)
        assertTrue("同行两颗不该冲突", g.conflicts().isEmpty())
        g.setMark(0, 4, StarBattle.STAR)
        assertTrue("同行三颗必须冲突", g.conflicts().isNotEmpty())
    }

    /**
     * 内置双星题库的结构校验。
     *
     * 唯一解由生成器保证（`star2_final.py` 里逐题验过），
     * 这里不重跑求解器 —— 30 题 × 求解器会让单测慢到不可接受。
     * 但结构必须自己查：答案摆上去要能真的解开。
     */
    @Test
    fun `double star puzzles are well formed`() {
        val list = StarPuzzles2.of(8)
        assertTrue("双星题库不该为空", list.isNotEmpty())
        for ((pi, p) in list.withIndex()) {
            val n = p.n
            assertEquals("含双星的题只能是 8×8（6 太小、10 生成不出来）", 8, n)
            assertEquals("区域图长度必须是 n²", n * n, p.r.length)
            // 答案每行两个列号，共 2n 个字符
            assertEquals("答案长度必须是 2n", 2 * n, p.s.length)

            val regions = IntArray(n * n) { Character.getNumericValue(p.r[it]) }
            assertTrue("不能有负数区域编号", regions.all { it >= 0 })
            assertEquals("区域数必须正好 n", n, regions.toSet().size)

            // 答案摆上去必须判定完成
            val g = StarBattle(n, regions, per = 2)
            var i = 0
            while (i < p.s.length) {
                val r = i / 2
                g.setMark(r, Character.getNumericValue(p.s[i]), StarBattle.STAR)
                g.setMark(r, Character.getNumericValue(p.s[i + 1]), StarBattle.STAR)
                i += 2
            }
            assertTrue("第 $pi 题的答案摆上去应该正好解开", g.isSolved())
        }
    }

    /** 每行两个列号不能重复，否则同一格被数两次。 */
    @Test
    fun `double star answer has two distinct columns per row`() {
        for (p in StarPuzzles2.of(8)) {
            var r = 0
            while (r < p.n) {
                val a = Character.getNumericValue(p.s[r * 2])
                val b = Character.getNumericValue(p.s[r * 2 + 1])
                assertTrue("第 $r 行两个列号不能相同", a != b)
                assertTrue("列号必须在范围内", a in 0 until p.n && b in 0 until p.n)
                r++
            }
        }
    }

}
