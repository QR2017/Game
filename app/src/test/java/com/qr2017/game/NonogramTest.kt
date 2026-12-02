package com.qr2017.game

import com.qr2017.game.nonogram.Nonogram
import com.qr2017.game.nonogram.NonogramPuzzles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数织规则层。
 *
 * 重点验三件事：
 * 1. 出题数据本身合法（线索和答案一致、答案唯一 —— 唯一性由 `tools/nono_gen.py` 离线保证，
 *    这里只对拍"线索读出来的黑块长度 == 表里的线索"，防止手改数据表改出不一致）；
 * 2. 判定：涂对算赢，多涂/漏涂都算不赢；
 * 3. 打叉不影响判定 —— 它只是玩家的草稿纸。
 */
class NonogramTest {

    private fun first(size: Int) = NonogramPuzzles.BY_SIZE.getValue(size).first()

    // ---------- 题目数据自检 ----------

    @Test
    fun everyPuzzleClueMatchesItsSolution() {
        for ((size, list) in NonogramPuzzles.BY_SIZE) {
            for ((idx, p) in list.withIndex()) {
                assertEquals("$size 阶第 ${idx + 1} 题答案长度不等于 $size×$size", size * size, p.solution.length)
                // 行线索
                for (r in 0 until size) {
                    var run = 0
                    val got = ArrayList<Int>()
                    for (c in 0 until size) {
                        val black = p.solution[r * size + c] == '1'
                        if (black) run++ else if (run > 0) {
                            got.add(run); run = 0
                        }
                    }
                    if (run > 0) got.add(run)
                    assertEquals("$size 阶第 ${idx + 1} 题第 $r 行线索与答案不符", p.rows[r], got)
                }
                // 列线索
                for (c in 0 until size) {
                    var run = 0
                    val got = ArrayList<Int>()
                    for (r in 0 until size) {
                        val black = p.solution[r * size + c] == '1'
                        if (black) run++ else if (run > 0) {
                            got.add(run); run = 0
                        }
                    }
                    if (run > 0) got.add(run)
                    assertEquals("$size 阶第 ${idx + 1} 题第 $c 列线索与答案不符", p.cols[c], got)
                }
            }
        }
    }

    @Test
    fun everySizeHasEnoughPuzzles() {
        // 三档各至少 10 题，不然"换题"点两下就转回来了
        for (size in listOf(5, 10, 15)) {
            val n = NonogramPuzzles.BY_SIZE.getValue(size).size
            assertTrue("$size 阶只有 $n 题，太少", n >= 10)
        }
    }

    @Test
    fun puzzlesAreDistinct() {
        for ((size, list) in NonogramPuzzles.BY_SIZE) {
            val answers = list.map { it.solution }
            assertEquals("$size 阶有重复题目", answers.size, answers.toSet().size)
        }
    }

    // ---------- 格子状态 ----------

    @Test
    fun startsAllUnknown() {
        val g = Nonogram(first(5))
        for (i in g.cells.indices) assertEquals(Nonogram.UNKNOWN, g.cells[i])
        assertEquals(0, g.moves)
    }

    @Test
    fun cycleGoesUnknownToFilledToMarkedAndBack() {
        val g = Nonogram(first(5))
        g.cycle(0, 0)
        assertEquals(Nonogram.FILLED, g.cells[0])
        g.cycle(0, 0)
        assertEquals(Nonogram.MARKED, g.cells[0])
        g.cycle(0, 0)
        assertEquals(Nonogram.UNKNOWN, g.cells[0])
        // 三次点击 = 三次改格子
        assertEquals(3, g.moves)
    }

    @Test
    fun setToSameStateDoesNotCountAsMove() {
        val g = Nonogram(first(5))
        assertTrue(g.set(0, 0, Nonogram.FILLED))
        // 已经是这个状态了，再设一次不该算步数 ——
        // 拖动刷一片时，起点那一格会被设两次，算两次步数会让成绩虚高
        assertFalse(g.set(0, 0, Nonogram.FILLED))
        assertEquals(1, g.moves)
    }

    // ---------- 胜利判定 ----------

    @Test
    fun fillingExactlyTheAnswerWins() {
        val p = first(5)
        val g = Nonogram(p)
        for (r in 0 until p.height) for (c in 0 until p.width) {
            if (p.answer(r * p.width + c)) g.set(r, c, Nonogram.FILLED)
        }
        assertTrue("按答案涂完应当判胜", g.isSolved())
    }

    @Test
    fun markingWrongCellsDoesNotWin() {
        val p = first(5)
        val g = Nonogram(p)
        // 全涂黑
        for (r in 0 until p.height) for (c in 0 until p.width) g.set(r, c, Nonogram.FILLED)
        assertFalse("全涂黑不可能是答案", g.isSolved())
    }

    @Test
    fun oneMissingCellDoesNotWin() {
        val p = first(5)
        val g = Nonogram(p)
        var skipped = false
        for (r in 0 until p.height) for (c in 0 until p.width) {
            if (p.answer(r * p.width + c)) {
                if (!skipped) {
                    skipped = true
                    continue
                }
                g.set(r, c, Nonogram.FILLED)
            }
        }
        assertFalse("少涂一格不该判胜", g.isSolved())
    }

    @Test
    fun markedCellsAreNeutral() {
        val p = first(5)
        val g = Nonogram(p)
        for (r in 0 until p.height) for (c in 0 until p.width) {
            if (p.answer(r * p.width + c)) g.set(r, c, Nonogram.FILLED)
            else g.set(r, c, Nonogram.MARKED)
        }
        // 该白的都打了叉，也不影响判胜 —— 打叉只是草稿
        assertTrue("打叉不影响判定", g.isSolved())
    }

    // ---------- 线索状态（界面标红用） ----------

    @Test
    fun overfullRowDetected() {
        val p = first(5)
        val g = Nonogram(p)
        // 挑一行线索不是"整行全黑"的：第一题第 0 行线索正好是 [5]，
        // 涂满它是对的，拿它测越界会误判。
        val r = (0 until p.height).first { p.rows[it] != listOf(p.width) }
        for (c in 0 until p.width) g.set(r, c, Nonogram.FILLED)
        assertTrue("整行涂黑应判越界", g.rowOverfull(r))
    }

    @Test
    fun doneRowDetectedOnlyWhenFullySettled() {
        val p = first(5)
        val g = Nonogram(p)
        // 挑一行线索不是"整行全黑"的：全黑那行涂满就已经没有未知格了，
        // 拿它测"还有未知格"会误判。第 0 行正好是 [5]，跳过它。
        val r = (0 until p.height).first { p.rows[it] != listOf(p.width) }
        // 按答案涂黑该黑的，剩下的格子还是"未知"，不算落实
        for (c in 0 until p.width) {
            g.set(r, c, if (p.answer(r * p.width + c)) Nonogram.FILLED else Nonogram.UNKNOWN)
        }
        assertFalse("还有未知格时不该算落实", g.rowDone(r))
        // 把空位打叉后再看
        for (c in 0 until p.width) {
            if (!p.answer(r * p.width + c)) g.set(r, c, Nonogram.MARKED)
        }
        assertTrue("空位打叉后应算落实", g.rowDone(r))
    }

    // ---------- 提示 ----------

    @Test
    fun hintReturnsAnUnfilledAnswerCell() {
        val p = first(5)
        val g = Nonogram(p)
        val h = g.hint()
        assertNotNull("开局应当有可提示的格子", h)
        val (r, c) = h!!
        assertTrue("提示的位置必须是答案里的黑格", p.answer(r * p.width + c))
        assertEquals("提示的位置必须是未涂的", Nonogram.UNKNOWN, g.cells[r * p.width + c])
    }

    @Test
    fun hintReturnsNullWhenNothingLeft() {
        val p = first(5)
        val g = Nonogram(p)
        for (r in 0 until p.height) for (c in 0 until p.width) {
            if (p.answer(r * p.width + c)) g.set(r, c, Nonogram.FILLED)
        }
        assertNull("全涂完了就没得提示", g.hint())
    }

    @Test
    fun hintSkipsCellsThatAreWronglyFilled() {
        val p = first(5)
        val g = Nonogram(p)
        // 先把第一格"该白的"涂黑 —— 提示应该无视它，只找该黑没黑的那格
        var wrong = -1
        for (i in 0 until p.width * p.height) {
            if (!p.answer(i)) {
                wrong = i
                break
            }
        }
        if (wrong >= 0) g.set(wrong / p.width, wrong % p.width, Nonogram.FILLED)
        val h = g.hint()
        assertNotNull(h)
        assertTrue(p.answer(h!!.first * p.width + h.second))
    }

    // ---------- 存档 ----------

    @Test
    fun serializeRoundTrips() {
        val p = first(5)
        val g = Nonogram(p)
        g.set(1, 2, Nonogram.FILLED)
        g.set(3, 0, Nonogram.MARKED)

        val s = g.serialize()
        val g2 = Nonogram(p)
        assertTrue(g2.deserialize(s))
        for (i in g.cells.indices) assertEquals("第 $i 格没还原", g.cells[i], g2.cells[i])
        assertEquals(g.moves, g2.moves)
    }

    @Test
    fun deserializeRejectsGarbage() {
        val g = Nonogram(first(5))
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("abc"))
        // 长度不对（少一格）
        assertFalse(g.deserialize("0|0|000000000000000000000000"))
    }
}