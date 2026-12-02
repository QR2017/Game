package com.qr2017.game

import com.qr2017.game.puzzle15.Puzzle15
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 数字华容道规则层。
 *
 * 重点测两件事：
 * 1. **打乱出来的盘一定可解** —— 这是玩家最容易被坑的地方（推到死也过不去）
 * 2. 读写档不会把不可解的盘面放进来
 */
class Puzzle15Test {

    @Test
    fun `new board is solved`() {
        val g = Puzzle15(4)
        assertTrue(g.isSolved())
        assertEquals(0, g.moves)
        assertEquals(15, g.blank)
    }

    @Test
    fun `reset returns to solved`() {
        val g = Puzzle15(3)
        g.shuffle()
        assertFalse(g.isSolved())
        g.reset()
        assertTrue(g.isSolved())
        assertEquals(8, g.blank)
    }

    @Test
    fun `shuffle always produces a solvable board`() {
        // 不同尺寸、多个随机种子都要可解。抽样 200 次足够抓出逆序数判错
        for (size in 3..5) {
            repeat(40) { seed ->
                val g = Puzzle15(size, Random(seed * 31 + size))
                g.shuffle()
                assertTrue("$size×$size seed=$seed 打乱后不可解", g.solvable())
            }
        }
    }

    @Test
    fun `shuffle actually scrambles the board`() {
        // 随机游走有极小概率走回原样，所以不能对单次断言"一定不是已解态"——
        // 那是个会偶发变红的测试。改成 40 次里绝大多数必须被打乱。
        for (size in 3..5) {
            var scrambled = 0
            repeat(40) { seed ->
                val g = Puzzle15(size, Random(seed))
                g.shuffle()
                if (!g.isSolved()) scrambled++
            }
            assertTrue("$size×$size 打乱 40 次只有 $scrambled 次真的乱了", scrambled >= 39)
        }
    }

    @Test
    fun `shuffle keeps every tile exactly once`() {
        val g = Puzzle15(4)
        repeat(20) { seed ->
            g.shuffle()
            val want = (0..15).toList()
            assertEquals(want, g.tiles.sorted())
        }
    }

    @Test
    fun `only tiles next to the blank can move`() {
        val g = Puzzle15(4)
        // 已解态空格在 15（右下角）
        assertTrue(g.canMove(14))   // 左边
        assertTrue(g.canMove(11))   // 上面
        assertFalse(g.canMove(10))  // 斜着不算
        assertFalse(g.canMove(0))   // 远处
        assertFalse(g.canMove(15))  // 空格自己
    }

    @Test
    fun `move swaps tile and blank and counts one step`() {
        val g = Puzzle15(4)
        assertTrue(g.move(14))
        assertEquals(0, g.at(3, 2))
        assertEquals(15, g.at(3, 3))
        assertEquals(1, g.moves)
    }

    @Test
    fun `illegal move does nothing`() {
        val g = Puzzle15(4)
        val before = g.tiles.copyOf()
        assertFalse(g.move(0))
        assertEquals(before.toList(), g.tiles.toList())
        assertEquals(0, g.moves)
    }

    @Test
    fun `moveByDir pushes the tile opposite the slide direction`() {
        val g = Puzzle15(4)
        // 往左滑（dc = -1）应把空格右边那块推过来；空格在 15，右边没有 -> 不动
        assertFalse(g.moveByDir(0, -1))
        // 往右滑 -> 空格左边那块（15 号牌）被推进空格，空格落到 (3,2)
        assertTrue(g.moveByDir(0, 1))
        assertEquals("空格应落到 (3,2)", 0, g.at(3, 2))
        assertEquals("15 号牌应被推到 (3,3)", 15, g.at(3, 3))
    }

    @Test
    fun `misplaced counts tiles not in their home`() {
        val g = Puzzle15(3)
        assertEquals(0, g.misplaced())
        g.move(7)
        // 8 号本来就在最后一格（下标 8 是它的家），挪走空格后
        // 只有下标 7 上不是它该有的数 —— 所以只算 1 个
        assertEquals(1, g.misplaced())
    }

    @Test
    fun `serialize roundtrip keeps board and moves`() {
        val g = Puzzle15(4, Random(7))
        g.shuffle()
        repeat(5) {
            val cands = (0 until 16).filter { g.canMove(it) }
            g.move(cands[it % cands.size])
        }
        val text = g.serialize()

        val h = Puzzle15(4)
        assertTrue(h.deserialize(text))
        assertEquals(g.tiles.toList(), h.tiles.toList())
        assertEquals(g.moves, h.moves)
    }

    @Test
    fun `deserialize rejects wrong size`() {
        val g = Puzzle15(3, Random(1))
        g.shuffle()
        val text = g.serialize()

        // 4×4 读一份 3×3 的档必须拒绝，否则格子数对不上直接错位
        assertFalse(Puzzle15(4).deserialize(text))
    }

    @Test
    fun `deserialize rejects duplicate or out of range tiles`() {
        val g = Puzzle15(3)
        assertFalse(g.deserialize("3|0|1,1,2,3,4,5,6,7,0"))   // 1 重复
        assertFalse(g.deserialize("3|0|1,2,3,4,5,6,7,8,9"))   // 9 越界
        assertFalse(g.deserialize("3|0|1,2,3"))               // 数量不够
        assertFalse(g.deserialize("3|0|1,2,3,4,5,6,7,7,0"))   // 7 重复
    }

    @Test
    fun `deserialize rejects unsolvable arrangement`() {
        // 已解态是 1..8 然后空格；把最后两块（8 和空格）对调 = 经典的不可解盘
        val bad = "3|0|1,2,3,4,5,6,7,0,8".let {
            // 正确写法：1,2,3,4,5,6,7,8,0 是已解；把 7 和 8 对调则不可解
            "3|0|1,2,3,4,5,6,8,7,0"
        }
        val g = Puzzle15(3)
        assertFalse(g.deserialize(bad))
        // 拒了之后必须保持原状，不能留下半套数据
        assertTrue(g.isSolved())
    }

    @Test
    fun `solvable agrees with known cases`() {
        // 4×4 已解态（空格最后）可解
        assertTrue(Puzzle15(4).solvable())
        // 4×4 把 14 和 15 对调 -> 不可解
        val g = Puzzle15(4)
        g.tiles[13] = 15
        g.tiles[14] = 14
        assertFalse(g.solvable())
    }
}
