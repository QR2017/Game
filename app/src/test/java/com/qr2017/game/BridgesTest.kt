package com.qr2017.game

import com.qr2017.game.bridges.Bridges
import com.qr2017.game.bridges.BridgesPuzzles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数桥规则层测试。
 *
 * 最要紧的一条是 [`every shipped puzzle has exactly one solution`] ——
 * 数桥出多解题，玩家推到一半会发现两条路都通，题目就废了。
 * 这条测试把"发出去的题必须唯一解"变成 CI 会拦的硬约束，
 * 以后有人手改题目（或换生成器参数）忘了验证，这里会红。
 */
class BridgesTest {

    /** 一个 5×5、两岛同行的最小题，方便单独验桥的增删。 */
    private fun twoIsland(): Bridges.Puzzle = Bridges.Puzzle(
        5, 5,
        listOf(
            Bridges.Puzzle.Island(0, 0, 2),
            Bridges.Puzzle.Island(0, 4, 2)
        )
    )

    @Test
    fun `bridges connect along the same row`() {
        val p = twoIsland()
        assertTrue("同行两岛应能直连", p.clearLine(0, 1))
    }

    @Test
    fun `bridges cannot pass through another island`() {
        // 中间插一个岛，两端就再也连不上了 —— 这是数桥最常见的非法连线
        val p = Bridges.Puzzle(
            5, 5,
            listOf(
                Bridges.Puzzle.Island(0, 0, 2),
                Bridges.Puzzle.Island(0, 2, 4),
                Bridges.Puzzle.Island(0, 4, 2)
            )
        )
        assertFalse("中间有岛，0 和 2 不该直连", p.clearLine(0, 2))
        assertTrue("隔壁的 0 和 1 仍可直连", p.clearLine(0, 1))
    }

    @Test
    fun `diagonal islands cannot connect`() {
        val p = Bridges.Puzzle(
            5, 5,
            listOf(
                Bridges.Puzzle.Island(0, 0, 1),
                Bridges.Puzzle.Island(2, 2, 1)
            )
        )
        assertFalse("斜着不算相邻", p.clearLine(0, 1))
    }

    @Test
    fun `at most two bridges between a pair`() {
        val b = twoIsland().newBoard()
        assertTrue(b.add(0, 1))
        assertTrue(b.add(0, 1))
        assertFalse("第三座桥不该被接受", b.add(0, 1))
        assertEquals(2, b.count(0, 1))
    }

    @Test
    fun `cannot exceed an island number`() {
        val p = Bridges.Puzzle(
            5, 5,
            listOf(
                Bridges.Puzzle.Island(0, 0, 1),
                Bridges.Puzzle.Island(0, 4, 4)
            )
        )
        val b = p.newBoard()
        assertTrue(b.add(0, 1))
        assertFalse("0 号岛只要 1 座，不能再加", b.add(0, 1))
        assertEquals(1, b.used(0))
    }

    @Test
    fun `remove takes back one bridge`() {
        val b = twoIsland().newBoard()
        b.add(0, 1)
        b.add(0, 1)
        assertTrue(b.remove(0, 1))
        assertEquals(1, b.count(0, 1))
        assertTrue(b.remove(0, 1))
        assertEquals(0, b.count(0, 1))
        assertFalse("没有桥可减时应返回 false", b.remove(0, 1))
    }

    @Test
    fun `numbers alone are not enough - must be connected`() {
        // 四个岛两两成对：数字都对，但分成两堆，没连成一片
        val p = Bridges.Puzzle(
            9, 9,
            listOf(
                Bridges.Puzzle.Island(0, 0, 2),
                Bridges.Puzzle.Island(0, 8, 2),
                Bridges.Puzzle.Island(8, 0, 2),
                Bridges.Puzzle.Island(8, 8, 2)
            )
        )
        val b = p.newBoard()
        b.add(0, 1)
        b.add(0, 1)
        b.add(2, 3)
        b.add(2, 3)
        assertTrue("每个岛的数字都对上了", b.numbersOk())
        assertFalse("但分成两堆，不算解开", b.connected())
        assertFalse(b.isSolved())
    }

    @Test
    fun `simple puzzle can be solved`() {
        val b = twoIsland().newBoard()
        assertFalse(b.isSolved())
        b.add(0, 1)
        b.add(0, 1)
        assertTrue(b.isSolved())
    }

    @Test
    fun `serialize round trip keeps bridges`() {
        val b = twoIsland().newBoard()
        b.add(0, 1)
        b.add(0, 1)
        val s = b.serialize()

        val b2 = twoIsland().newBoard()
        assertTrue(b2.deserialize(s))
        assertEquals(2, b2.count(0, 1))
        assertTrue(b2.isSolved())
    }

    @Test
    fun `deserialize rejects bridges that are not adjacent`() {
        // 0 号岛在 (0,0)、1 号岛在 (3,2)、2 号岛在 (0,2)：
        // 0 和 1 既不同行也不同列，不可能有桥
        val b = totalPuzzle().newBoard()
        assertFalse("斜着/隔着的桥必须拒收", b.deserialize("0-1-1"))
    }

    @Test
    fun `deserialize rejects count out of range`() {
        val b = twoIsland().newBoard()
        assertFalse(b.deserialize("0-1-3"))
        assertFalse(b.deserialize("0-1-0"))
    }

    @Test
    fun `deserialize rejects overfilled island`() {
        val b = twoIsland().newBoard()
        // 0 号岛只要 2 座，这里给 3 座
        b.deserialize("0-1-2")
        assertFalse("超出数字的存档必须拒收", b.deserialize("0-1-2,0-1-1"))
    }

    @Test
    fun `deserialize rejects garbage`() {
        val b = twoIsland().newBoard()
        assertFalse(b.deserialize("abc"))
        assertFalse(b.deserialize("0-1"))
        assertFalse(b.deserialize("99-1-1"))
    }

    @Test
    fun `solver finds the single solution`() {
        val p = twoIsland()
        assertEquals(1, Bridges.Solver.countSolutions(p, 2))
    }

    @Test
    fun `solver reports multiple solutions`() {
        // 四个岛摆成矩形、数字都是 3 和 3 —— 横向连和纵向连都合规则，
        // 这是数桥最经典的多解题型。求解器必须报 2 而不是 1。
        val p = Bridges.Puzzle(
            5, 5,
            listOf(
                Bridges.Puzzle.Island(1, 1, 3),
                Bridges.Puzzle.Island(3, 1, 3),
                Bridges.Puzzle.Island(3, 4, 3),
                Bridges.Puzzle.Island(1, 4, 3)
            )
        )
        assertEquals(
            "这题应该恰好两种解，求解器要能发现",
            2,
            Bridges.Solver.countSolutions(p, 3)
        )
    }

    /**
     * 三个岛摆成「L 形」但互不相邻的组合：0 在 (0,0)、1 在 (3,2)、2 在 (0,2)。
     * 0 和 1 既不同行也不同列，专用它验「非直连的桥必须拒收」。
     */
    private fun totalPuzzle(): Bridges.Puzzle = Bridges.Puzzle(
        5, 5,
        listOf(
            Bridges.Puzzle.Island(0, 0, 2),
            Bridges.Puzzle.Island(3, 2, 4),
            Bridges.Puzzle.Island(0, 2, 2)
        )
    )

    @Test
    fun `every shipped puzzle has exactly one solution`() {
        // 这条是本文件的重点。34 道题全过一遍，任何一道多解都要在 CI 上炸掉。
        var checked = 0
        for ((li, level) in BridgesPuzzles.LEVELS.withIndex()) {
            for ((pi, p) in level.withIndex()) {
                val n = Bridges.Solver.countSolutions(p, 2)
                assertEquals("第 $li 档第 ${pi + 1} 题不是唯一解（解数 $n）", 1, n)
                checked++
            }
        }
        assertTrue("题库不该是空的", checked >= 20)
    }

    @Test
    fun `every island number is reachable`() {
        // 一个岛的数字如果大于"它所有候选桥都连双桥"的和，这题永远解不开。
        // 生成器有 bug 时这是最容易被漏掉的一种废题。
        for (level in BridgesPuzzles.LEVELS) {
            for (p in level) {
                for (i in 0 until p.n) {
                    var room = 0
                    for (j in 0 until p.n) {
                        if (i != j && p.clearLine(i, j)) room += 2
                    }
                    assertTrue(
                        "岛 ${p.islands[i].key} 要 ${p.islands[i].need} 座桥，最多只能连 $room 座",
                        p.islands[i].need <= room
                    )
                }
            }
        }
    }

    @Test
    fun `puzzle sizes match the board labels`() {
        // 档位名写 7×7，题面却是 9×9 —— 榜会串档，而且用户看到的尺寸是假的
        assertEquals(BridgesPuzzles.LEVELS.size, BridgesPuzzles.levelNames.size)
        assertEquals(
            listOf("7×7", "8×8", "9×9"),
            BridgesPuzzles.levelNames
        )
        for ((i, name) in BridgesPuzzles.levelNames.withIndex()) {
            val size = name.substringBefore('×').toInt()
            for (p in BridgesPuzzles.LEVELS[i]) {
                assertEquals("$name 档里的题尺寸不对", size, p.rows)
                assertEquals("$name 档里的题尺寸不对", size, p.cols)
            }
        }
    }

    @Test
    fun `islands are inside the grid and unique`() {
        for (level in BridgesPuzzles.LEVELS) {
            for (p in level) {
                val seen = HashSet<String>()
                for (isl in p.islands) {
                    assertTrue("岛 ${isl.key} 越界", isl.r in 0 until p.rows && isl.c in 0 until p.cols)
                    assertTrue("岛 ${isl.key} 重复", seen.add(isl.key))
                    assertTrue("岛的数字必须在 1..8：${isl.need}", isl.need in 1..8)
                }
            }
        }
    }

    @Test
    fun `generator produces solvable puzzles`() {
        // 生成器不参与游戏运行时，但它决定题库质量。
        // 造出来的题必须真的可解 —— 骨架是生成树，理论上必然可解，
        // 这条测试防的是"改生成逻辑时把树弄断了"。
        val gen = Bridges.Generator(kotlin.random.Random(7))
        var ok = 0
        repeat(4) {
            val p = gen.generate(7, 7, 10)
            if (p != null) {
                assertNotNull(p)
                assertEquals("生成的题必须唯一解", 1, Bridges.Solver.countSolutions(p, 2))
                ok++
            }
        }
        assertTrue("生成器一道题都没造出来", ok >= 1)
    }

    @Test
    fun `board is registered`() {
        val g = Games.byId(Games.ID_BRIDGES)
        assertNotNull("数桥没注册到 Games", g)
        g!!
        assertEquals(Games.Cat.PUZZLE, g.cat)
        assertTrue("数桥必须有玩法说明", Games.rulesOf(Games.ID_BRIDGES).isNotEmpty())
        assertEquals(
            BridgesPuzzles.levelNames,
            g.boards.map { it.label }
        )
        assertEquals(
            listOf("bridges/0", "bridges/1", "bridges/2"),
            Games.keysOf(g)
        )
    }
}
