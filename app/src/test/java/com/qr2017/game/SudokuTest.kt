package com.qr2017.game

import com.qr2017.game.sudoku.Sudoku
import com.qr2017.game.sudoku.SudokuPuzzles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数独规则层。
 *
 * 重点在三件事：题面不可改、冲突检测找得准、题库本身是合法的。
 * 最后那条尤其重要 —— 题库是脚本生成的，生成脚本改一次就可能悄悄产出坏题。
 */
class SudokuTest {

    private fun first() = SudokuPuzzles.EASY[0]

    /** 把答案按行摆成一个 9 位数数组，方便断言。 */
    private fun rowsOf(s: String): List<String> = (0 until 9).map { s.substring(it * 9, it * 9 + 9) }

    @Test
    fun `given cells cannot be changed`() {
        // 题面格必须锁死。界面即便有 bug 也不能把题面改掉，
        // 否则玩家一改题面，这局永远解不开，还以为是自己算错了。
        val p = first()
        val g = Sudoku(p.givens, p.answer)
        var checked = 0
        for (i in 0 until Sudoku.SIZE) {
            if (p.givens[i] != '0') {
                val original = g.value(i)
                assertFalse("题面格 $i 不该允许写", g.set(i, 5))
                assertEquals("题面格 $i 不该被改动", original, g.value(i))
                assertFalse("题面格 $i 不该允许清空", g.clear(i))
                assertEquals(original, g.value(i))
                assertTrue(g.isFixed(i))
                checked++
            }
        }
        assertTrue("这道题应有题面格", checked > 0)
    }

    @Test
    fun `empty cells accept digits and can be cleared`() {
        val p = first()
        val g = Sudoku(p.givens, p.answer)
        val i = (0 until Sudoku.SIZE).first { p.givens[it] == '0' }
        assertFalse(g.isFixed(i))

        assertTrue(g.set(i, 3))
        assertEquals(3, g.value(i))
        assertTrue("清空应该成功", g.clear(i))
        assertEquals(Sudoku.EMPTY, g.value(i))
    }

    @Test
    fun `out of range writes are rejected`() {
        val g = Sudoku(first().givens, first().answer)
        val i = (0 until Sudoku.SIZE).first { g.value(it) == Sudoku.EMPTY }
        assertFalse("下标越界", g.set(Sudoku.SIZE, 1))
        assertFalse("负数下标", g.set(-1, 1))
        assertFalse("0 不是合法数字", g.set(i, 0))
        assertFalse("10 超了", g.set(i, 10))
        assertEquals(Sudoku.EMPTY, g.value(i))
    }

    @Test
    fun `filling the answer solves the puzzle`() {
        // 题库里的答案必须真能解开题面 —— 这是题库最基本的有效性
        val p = first()
        val g = Sudoku(p.givens, p.answer)
        for (i in 0 until Sudoku.SIZE) {
            if (p.givens[i] == '0') g.set(i, p.answer[i] - '0')
        }
        assertTrue("按答案填满应该算完成", g.isSolved())
        assertEquals("不该还剩空格", 0, g.emptyCount())
        assertTrue("不该有冲突", g.conflicts().isEmpty())
    }

    @Test
    fun `duplicate in a row is reported as conflict`() {
        val p = first()
        val g = Sudoku(p.givens, p.answer)
        // 找两个同一行的空格，填同一个数
        var a = -1
        var b = -1
        for (r in 0 until 9) {
            val empties = (0 until 9).map { r * 9 + it }.filter { p.givens[it] == '0' }
            if (empties.size >= 2) { a = empties[0]; b = empties[1]; break }
        }
        assertTrue("总得有同一行两个空格", a >= 0 && b >= 0)
        g.set(a, 7)
        g.set(b, 7)
        val bad = g.conflicts()
        assertTrue("第一个格子应报冲突", a in bad)
        assertTrue("第二个格子应报冲突", b in bad)
    }

    @Test
    fun `conflict detection does not flag the given cells when they are legal`() {
        // 只填题面、不填任何东西时不该有任何冲突（题库本身合法）
        val g = Sudoku(first().givens, first().answer)
        assertTrue("空盘面不该有冲突", g.conflicts().isEmpty())
    }

    @Test
    fun `notes toggle on and off`() {
        val p = first()
        val g = Sudoku(p.givens, p.answer)
        val i = (0 until Sudoku.SIZE).first { p.givens[it] == '0' }
        assertFalse(g.hasNote(i, 4))
        g.toggleNote(i, 4)
        assertTrue(g.hasNote(i, 4))
        assertEquals(listOf(4), g.notesOf(i))
        g.toggleNote(i, 4)
        assertFalse("再点一次应该取消", g.hasNote(i, 4))
        assertTrue(g.notesOf(i).isEmpty())
    }

    @Test
    fun `notes not allowed on given cells or filled cells`() {
        val p = first()
        val g = Sudoku(p.givens, p.answer)
        val givenIdx = (0 until Sudoku.SIZE).first { p.givens[it] != '0' }
        g.toggleNote(givenIdx, 3)
        assertFalse("题面格不该能记笔记", g.hasNote(givenIdx, 3))

        val emptyIdx = (0 until Sudoku.SIZE).first { p.givens[it] == '0' }
        g.set(emptyIdx, 5)
        g.toggleNote(emptyIdx, 3)
        assertFalse("填了数的格子不该能记笔记", g.hasNote(emptyIdx, 3))
    }

    @Test
    fun `clearing notes works`() {
        val g = Sudoku(first().givens, first().answer)
        val i = (0 until Sudoku.SIZE).first { g.value(it) == Sudoku.EMPTY }
        g.toggleNote(i, 1)
        g.toggleNote(i, 5)
        assertEquals(2, g.notesOf(i).size)
        g.clearNotes(i)
        assertTrue(g.notesOf(i).isEmpty())
    }

    @Test
    fun `every puzzle in the bank is structurally valid`() {
        // 这条防的是生成脚本出错。题库有 80 道，
        // 只要一道坏了，玩家可能刚好抽到它就以为游戏有 bug。
        for (level in 0..2) {
            val list = SudokuPuzzles.of(level)
            assertTrue("第 $level 档不该为空", list.isNotEmpty())
            for ((pi, p) in list.withIndex()) {
                val tag = "难度 $level 第 $pi 题"

                // 长度
                assertEquals("$tag 题面长度", 81, p.givens.length)
                assertEquals("$tag 答案长度", 81, p.answer.length)

                // 答案每行必须是 1..9 的一个排列
                for (row in rowsOf(p.answer)) {
                    assertEquals("$tag 答案有一行不是 1-9", "123456789", row.toCharArray().sorted().joinToString(""))
                }
                // 答案每列同理
                for (c in 0 until 9) {
                    val col = (0 until 9).map { p.answer[it * 9 + c] }.sorted().joinToString("")
                    assertEquals("$tag 答案有一列不是 1-9", "123456789", col)
                }
                // 答案每宫同理
                for (br in 0 until 3) for (bc in 0 until 3) {
                    val box = ArrayList<Char>(9)
                    for (dr in 0 until 3) for (dc in 0 until 3) {
                        box.add(p.answer[(br * 3 + dr) * 9 + bc * 3 + dc])
                    }
                    assertEquals("$tag 答案有一宫不是 1-9", "123456789", box.sorted().joinToString(""))
                }

                // 题面必须是答案的子集：题面给的数不能和答案矛盾
                for (i in 0 until 81) {
                    if (p.givens[i] != '0') {
                        assertEquals("$tag 第 $i 格题面和答案不符", p.answer[i], p.givens[i])
                    }
                }

                // 题面自己不能有冲突
                val g = Sudoku(p.givens, p.answer)
                assertTrue("$tag 题面本身就有冲突", g.conflicts().isEmpty())
            }
        }
    }

    @Test
    fun `puzzle bank has the expected sizes`() {
        assertEquals("简单应有 30 题", 30, SudokuPuzzles.EASY.size)
        assertEquals("中等应有 30 题", 30, SudokuPuzzles.MEDIUM.size)
        assertEquals("困难应有 20 题", 20, SudokuPuzzles.HARD.size)
        assertEquals("总计 80 题", 80, SudokuPuzzles.total)
    }

    @Test
    fun `harder levels have fewer clues`() {
        // 难度是靠线索数分档的，如果困难反而线索更多，说明生成脚本档位串了
        fun avgClues(list: List<SudokuPuzzles.Puzzle>) = list.map { it.clues }.average()
        val easy = avgClues(SudokuPuzzles.EASY)
        val medium = avgClues(SudokuPuzzles.MEDIUM)
        val hard = avgClues(SudokuPuzzles.HARD)
        assertTrue("简单($easy)应比中等($medium)线索多", easy > medium)
        assertTrue("中等($medium)应比困难($hard)线索多", medium > hard)
    }

    @Test
    fun `no duplicate puzzles within a level`() {
        for (level in 0..2) {
            val list = SudokuPuzzles.of(level)
            val set = list.map { it.givens }.toSet()
            assertEquals("第 $level 档有重复题目", list.size, set.size)
        }
    }

    @Test
    fun `filled and empty counts are consistent`() {
        val p = first()
        val g = Sudoku(p.givens, p.answer)
        assertEquals(81, g.filledCount() + g.emptyCount())
        assertEquals(p.clues, g.filledCount())
    }
}
