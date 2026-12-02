package com.qr2017.game

import com.qr2017.game.klotski.Klotski
import com.qr2017.game.klotski.KlotskiLayouts
import com.qr2017.game.klotski.fromGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 华容道的规则层。
 *
 * 这个游戏最容易出的错不是"挪不动"，而是**布局本身摆错了**：
 * 多一个卒、少一个空，表面上能玩，实际永远解不开。
 * 所以第一组测试专门钉住「横刀立马」的格子账。
 */
class KlotskiTest {

    @Test
    fun `classic layout fills 18 of 20 cells leaving exactly two blanks`() {
        // 4×5 = 20 格。曹操 4 + 关羽 2 + 四个竖将 8 + 四个卒 4 = 18，
        // 所以必须正好空 2 格。多摆一个卒只剩 1 格空 —— 那是死局，
        // 而且玩的时候完全看不出问题，只会觉得"这游戏怎么解不开"。
        val g = Klotski.classic()
        var occupied = 0
        var blanks = 0
        for (r in 0 until Klotski.ROWS) {
            for (c in 0 until Klotski.COLS) {
                if (g.at(r, c) == null) blanks++ else occupied++
            }
        }
        assertEquals("应有 18 格被占", 18, occupied)
        assertEquals("必须正好空 2 格", 2, blanks)
        assertEquals(occupied + blanks, Klotski.ROWS * Klotski.COLS)
    }

    @Test
    fun `classic layout has no overlapping pieces`() {
        // 重叠是另一个"看着能玩其实废了"的毛病：
        // at() 只返回第一个，后面那个永远摸不到也挪不动
        val g = Klotski.classic()
        val seen = HashSet<Int>()
        for (p in g.pieces) {
            for (r in p.r until p.r + p.h) {
                for (c in p.c until p.c + p.w) {
                    assertTrue("棋子 ${p.name} 超出了棋盘", r in 0 until Klotski.ROWS && c in 0 until Klotski.COLS)
                    val key = r * Klotski.COLS + c
                    assertTrue("格 ($r,$c) 被两个棋子占了", seen.add(key))
                }
            }
        }
    }

    @Test
    fun `cao starts at top and is not solved`() {
        val g = Klotski.classic()
        val cao = g.cao()
        assertNotNull(cao)
        assertEquals("曹操宽 2", 2, cao!!.w)
        assertEquals("曹操高 2", 2, cao.h)
        assertEquals("开局曹操在第 0 行", 0, cao.r)
        assertEquals("开局曹操在第 1 列", 1, cao.c)
        assertFalse("开局当然没解开", g.isSolved())
    }

    @Test
    fun `solved only when cao reaches the exit`() {
        val g = Klotski.classic()
        val cao = g.cao()!!

        // 直接把曹操摆到出口 —— 这是唯一判定赢的条件
        // 不能挪过去（中间堵着），所以用反射式的做法不行；
        // 这里改成构造一个"曹操已在出口"的盘面来验证判定。
        val g2 = Klotski()
        g2.pieces.clear()
        g2.pieces.add(Klotski.Piece(0, 2, 2, "曹操").also {
            // Piece 的 r/c 是 internal set，测试和主代码同一个模块，能直接写
            it.r = Klotski.EXIT_ROW
            it.c = Klotski.EXIT_COL
        })
        assertTrue("曹操在出口就算解开", g2.isSolved())

        // 差一格就不算
        val g3 = Klotski()
        g3.pieces.clear()
        g3.pieces.add(Klotski.Piece(0, 2, 2, "曹操").also {
            it.r = Klotski.EXIT_ROW - 1
            it.c = Klotski.EXIT_COL
        })
        assertFalse("差一格不算解开", g3.isSolved())

        // 原盘面也确认一下
        assertFalse(g.isSolved())
        assertEquals(0, cao.r)
    }

    @Test
    fun `moving into a free cell works and counts one step`() {
        val g = Klotski.classic()
        // 第 4 行有空位（4,1）和（4,2）。第 3 行 (3,1) 的卒下面就是空的。
        assertNull("前提：(4,1) 是空的", g.at(4, 1))
        val pawn = g.at(3, 1)
        assertNotNull("前提：(3,1) 有个卒", pawn)

        assertTrue("应该能往下挪", g.move(pawn!!.id, 1, 0))
        assertEquals("挪完到第 4 行", 4, pawn.r)
        assertEquals("一次挪一格 = 一步", 1, g.moves)
        assertEquals("老位置应该空了", pawn, g.at(4, 1))
    }

    @Test
    fun `moving into another piece is rejected and does not count a step`() {
        val g = Klotski.classic()
        // 左下角的卒（4,0）往右是空，往上是马超（3,0）
        val pawn = g.at(4, 0)!!
        assertFalse("往右被空位挡不住，但这里测的是往上撞马超", g.move(pawn.id, -1, 0))
        assertEquals("撞墙不该计步", 0, g.moves)
        assertEquals("位置不该变", 4, pawn.r)
    }

    @Test
    fun `moving off the board is rejected`() {
        val g = Klotski.classic()
        val pawn = g.at(4, 0)!!
        assertFalse("往下出界", g.move(pawn.id, 1, 0))
        assertFalse("往左出界", g.move(pawn.id, 0, -1))
        assertEquals("出界不该计步", 0, g.moves)
    }

    @Test
    fun `canMove agrees with move`() {
        // 两个函数是同一份判定，如果一个能行一个不行，界面就会"看着能拖却拖不动"
        val g = Klotski.classic()
        for (p in g.pieces) {
            for ((dr, dc) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                // 用副本验证，避免真挪动影响后续判断
                val before = g.signature()
                val can = g.canMove(p.id, dr, dc)
                if (can) {
                    assertTrue(g.move(p.id, dr, dc))
                } else {
                    assertFalse(g.move(p.id, dr, dc))
                }
                // 还原：挪回去
                if (can) assertTrue(g.move(p.id, -dr, -dc))
                assertEquals("挪回去之后盘面该复原", before, g.signature())
            }
        }
    }

    @Test
    fun `unknown piece id is rejected`() {
        val g = Klotski.classic()
        assertFalse("不存在的棋子", g.move(999, 1, 0))
        assertNull(g.piece(999))
        assertEquals(0, g.moves)
    }

    @Test
    fun `zero move is rejected`() {
        // dr=dc=0 等于原地不动，不能算一步
        val g = Klotski.classic()
        val p = g.at(4, 0)!!
        assertFalse(g.move(p.id, 0, 0))
        assertEquals(0, g.moves)
    }

    @Test
    fun `reset restores the opening layout and clears moves`() {
        val g = Klotski.classic()
        val start = g.signature()
        g.move(g.at(3, 1)!!.id, 1, 0)
        assertTrue(g.moves > 0)

        g.reset()
        assertEquals("重开后步数归零", 0, g.moves)
        assertEquals("重开后盘面复原", start, g.signature())
    }

    @Test
    fun `piece count matches the classic setup`() {
        // 曹操 1 + 竖将 4 + 关羽 1 + 卒 4 = 10 个棋子
        val g = Klotski.classic()
        assertEquals(10, g.pieces.size)
        assertEquals("2×2 的只有曹操一个", 1, g.pieces.count { it.w == 2 && it.h == 2 })
        assertEquals("1×2 的竖将四个", 4, g.pieces.count { it.w == 1 && it.h == 2 })
        assertEquals("2×1 的横将一个", 1, g.pieces.count { it.w == 2 && it.h == 1 })
        assertEquals("1×1 的卒四个", 4, g.pieces.count { it.w == 1 && it.h == 1 })
    }

    @Test
    fun `signature changes only when the board actually changes`() {
        val g = Klotski.classic()
        val a = g.signature()
        // 撞墙不动
        g.move(g.at(4, 0)!!.id, 1, 0)
        assertEquals("没挪动，指纹不该变", a, g.signature())
        // 真的挪一格
        g.move(g.at(3, 1)!!.id, 1, 0)
        assertTrue("挪动了，指纹该变", a != g.signature())
    }

    @Test
    fun `every layout parses and fills exactly 18 of 20 cells`() {
        // 布局是手写的字符图，最容易摆错的是「多一个卒」——
        // 那会让空格只剩 1 个，永远解不开，而且玩的时候完全看不出问题。
        // fromGrid 里有硬校验，这里只是把它钉成测试。
        for (l in KlotskiLayouts.ALL) {
            val g = Klotski.fromGrid(l.name, l.grid)
            var occupied = 0
            for (r in 0 until Klotski.ROWS) {
                for (c in 0 until Klotski.COLS) {
                    if (g.at(r, c) != null) occupied++
                }
            }
            assertEquals("${l.name} 必须正好占 18 格", 18, occupied)
            assertEquals("${l.name} 必须 10 个棋子", 10, g.pieces.size)
            assertEquals("${l.name} 曹操必须是 id 0", 0, g.pieces.first().id)
            assertFalse("${l.name} 开局不该已解", g.isSolved())
        }
    }

    @Test
    fun `layout names are unique`() {
        val names = KlotskiLayouts.ALL.map { it.name }
        assertEquals("布局名不该重复", names.size, names.toSet().size)
    }

    @Test
    fun `layouts are ordered from easy to hard`() {
        // 最少步数由 tools/klotski_check.py 的 BFS 算出，顺序乱了玩家会撞墙
        val best = KlotskiLayouts.ALL.map { it.best }
        for (i in 1 until best.size) {
            assertTrue("第 $i 个布局比前一个简单：$best", best[i] >= best[i - 1])
        }
    }

    @Test
    fun `serialize round trip keeps the position`() {
        val g = KlotskiLayouts.of(0).let { Klotski.fromGrid(it.name, it.grid) }
        // 找一个能动的棋子，走两步
        var moved = 0
        outer@ for (p in g.pieces) {
            for ((dr, dc) in listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)) {
                if (g.move(p.id, dr, dc)) { moved++; break }
            }
            if (moved >= 2) break@outer
        }
        assertTrue("这个布局总该有能动的棋子", moved > 0)
        val saved = g.serialize()
        val sig = g.signature()
        val moves = g.moves

        val h = KlotskiLayouts.of(0).let { Klotski.fromGrid(it.name, it.grid) }
        assertTrue("读档应该成功", h.deserialize(saved))
        assertEquals("读档后盘面必须一样", sig, h.signature())
        assertEquals("读档后步数必须一样", moves, h.moves)
    }

    @Test
    fun `deserialize rejects a save from another layout`() {
        // 布局改过之后旧存档会残留。棋子数量对不上就该拒绝，
        // 硬塞进去会得到一个叠着两个棋子的烂盘面。
        val g = KlotskiLayouts.of(0).let { Klotski.fromGrid(it.name, it.grid) }
        assertFalse("字段数不对要拒绝", g.deserialize("1,1|3"))
        assertFalse("坐标越界要拒绝", g.deserialize("9,9;9,9;9,9;9,9;9,9;9,9;9,9;9,9;9,9;9,9|1"))
        assertFalse("棋子数量不对要拒绝", g.deserialize("1,1|1"))
    }
}
