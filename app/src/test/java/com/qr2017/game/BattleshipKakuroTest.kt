package com.qr2017.game

import com.qr2017.game.battleship.Battleship
import com.qr2017.game.kakuro.Kakuro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.1.46 新增两个游戏的规则层测试。
 *
 * 共同点还是「每局现生成」：测的重点不是某一道题，而是
 * **生成器产出的题一定自洽且一定可解**。
 */
class BattleshipKakuroTest {

    // ==================== 战舰 ====================

    /** 每一档生成的舰队必须能被分解回原规模，否则「作者心中有解、玩家判不出胜」。 */
    @Test
    fun `战舰各档构造解分解后规模与舰队一致`() {
        for (n in 5..10) {
            for (seed in listOf(1, 2, 3, 99, 123456)) {
                val g = Battleship(n, seed)
                val d = g.decompose(g.solution)
                assertNotNull("$n×$n seed=$seed 的构造解必须能分解", d)
                assertEquals("$n×$n seed=$seed 船型", g.fleet.sorted(), d!!)
            }
        }
    }

    /** 行列线索必须等于解里真实的行列船格数，否则玩家按数字摆对了也判错。 */
    @Test
    fun `战舰线索由构造解算出`() {
        for (n in 5..10) {
            val g = Battleship(n, 777 + n)
            for (r in 0 until n) {
                val want = (0 until n).count { g.solution[r * n + it] == Battleship.SHIP }
                assertEquals("第 $r 行线索", want, g.rowClue[r])
            }
            for (c in 0 until n) {
                val want = (0 until n).count { g.solution[it * n + c] == Battleship.SHIP }
                assertEquals("第 $c 列线索", want, g.colClue[c])
            }
        }
    }

    /** 舰队不能相邻，含斜角 —— 这是规则本身，生成器必须守住。 */
    @Test
    fun `战舰生成的船互不斜贴`() {
        // 斜贴的定义：两格斜邻，却没有公共的正交邻格（不同一艘船）。
        // 同一条船的相邻格可能出现在别人的斜角上 —— 那是合法的，所以不能简单地
        // 断言「任何斜邻都是错的」。直接借 decompose 的判定：它返回非 null
        // 就说明盘面上没有任何非法接触。
        for (n in 5..10) {
            for (seed in listOf(7, 20240, 88888)) {
                val g = Battleship(n, seed)
                assertNotNull("$n×$n seed=$seed 生成出来的舰队不该有非法接触", g.decompose(g.solution))
            }
        }
    }

    /** 拐角、斜贴、连成一条太长都必须判非法，否则玩家画个 L 就过关。 */
    @Test
    fun `战舰非法形状一律不认`() {
        val n = 5
        fun board(vararg cells: Int): IntArray = IntArray(n * n).also { a ->
            for (i in cells) a[i] = Battleship.SHIP
        }
        // L 形：横 2 + 竖 1 拐角
        assertNull("L 形必须非法", Battleship(n, 1).decompose(board(0, 1, n)))
        // 斜贴：(1,1) 与 (2,2)
        assertNull("斜贴必须非法", Battleship(n, 1).decompose(board(n + 1, 2 * n + 2)))
        // 合法：横 3 格
        assertEquals(listOf(3), Battleship(n, 1).decompose(board(n + 1, n + 2, n + 3)))
        // 合法：两根 2 格，隔一行
        assertEquals(listOf(2, 2), Battleship(n, 1).decompose(board(n + 1, n + 2, 3 * n + 1, 3 * n + 2)))
    }

    @Test
    fun `战舰摆上构造解即判胜`() {
        val n = 7
        val g = Battleship(n, 4242)
        assertFalse(g.isWon())
        for (i in g.solution.indices) if (g.solution[i] == Battleship.SHIP) g.toggle(i)
        assertTrue(g.isWon())
    }

    @Test
    fun `战舰少摆一格不算赢`() {
        val n = 6
        val g = Battleship(n, 5150)
        var skipped = false
        for (i in g.solution.indices) {
            if (g.solution[i] != Battleship.SHIP) continue
            if (!skipped) {
                skipped = true
                continue
            }
            g.toggle(i)
        }
        assertFalse("少一格不该判胜", g.isWon())
    }

    @Test
    fun `战舰提示只给还没标的船格`() {
        val g = Battleship(6, 9)
        repeat(5) {
            val i = g.hintCell()
            if (i < 0) return@repeat
            assertEquals("提示必须是解里的船格", Battleship.SHIP, g.solution[i])
            assertEquals("提示不能是已标过的格", Battleship.WATER, g.grid[i])
            g.toggle(i)
        }
    }

    @Test
    fun `战舰步数超了线索会标红`() {
        val n = 5
        val g = Battleship(n, 3)
        // 把某一行全标上。行线索最多 n，若线索 < n 就必然超。
        // 挑一行线索确实 < n 的（构造解里总会有这种行，但不能假设是哪一行）。
        val r = (0 until n).firstOrNull { g.rowClue[it] < n }
        assertNotNull("$n×$n 里应当有一行线索 < $n", r)
        for (c in 0 until n) if (g.grid[r!! * n + c] == Battleship.WATER) g.toggle(r * n + c)
        assertTrue("第 $r 行标满后线索应超", r in g.overRows())
    }

    @Test
    fun `战舰存档往返`() {
        val g = Battleship(8, 31337)
        g.toggle(0); g.toggle(9); g.toggle(19)
        val s = g.serialize()
        val h = Battleship(8, 0)
        assertTrue(h.deserialize(s))
        assertEquals(g.seed, h.seed)
        assertEquals(g.grid.toList(), h.grid.toList())
        assertEquals(g.moves, h.moves)
        assertEquals(g.rowClue.toList(), h.rowClue.toList())
    }

    @Test
    fun `战舰撤销回到上一步`() {
        val g = Battleship(6, 11)
        g.toggle(0)
        g.toggle(1)
        assertEquals(2, g.moves)
        assertTrue(g.undo())
        assertEquals(Battleship.WATER, g.grid[1])
        assertTrue(g.undo())
        assertEquals(Battleship.WATER, g.grid[0])
        assertFalse(g.undo())
    }

    // ==================== 数谜 ====================

    /** 每段内 1..9 互不相同，且和等于线索 —— 这是「一定有解」的根据。 */
    @Test
    fun `数谜每段无重复且和等于线索`() {
        for ((cols, rows) in listOf(6 to 6, 8 to 8, 10 to 10)) {
            for (seed in listOf(1, 2, 3, 500, 9090)) {
                val g = Kakuro(cols, rows, seed)
                for (run in g.allRuns()) {
                    val idx = IntArray(run.len) {
                        if (run.horizontal) run.start + it else run.start + it * cols
                    }
                    val vals = idx.map { g.solution[it] }
                    assertEquals("${cols}x$rows seed=$seed 段内不能重复", run.len, vals.toSet().size)
                    val clue = if (run.horizontal) g.hSum[run.start - 1] else g.vSum[run.start - cols]
                    assertEquals("${cols}x$rows seed=$seed 段和", clue, vals.sum())
                }
            }
        }
    }

    /** 线索必须挂在黑格上，否则界面上一个数字都看不到（这是修过的坑）。 */
    @Test
    fun `数谜线索都写在黑格上`() {
        val cols = 8
        val rows = 8
        val g = Kakuro(cols, rows, 12345)
        for (run in g.allRuns()) {
            val clueIdx = if (run.horizontal) run.start - 1 else run.start - cols
            assertTrue("线索格 $clueIdx 必须合法", clueIdx >= 0)
            assertEquals("线索格 $clueIdx 必须是黑格", Kakuro.WALL, g.kind[clueIdx])
        }
    }

    /** 每个白格必须同时属于一个横段和一段竖段，否则玩家没有约束可依。 */
    @Test
    fun `数谜每个白格都在横纵各一段里`() {
        val cols = 7
        val rows = 7
        val g = Kakuro(cols, rows, 555)
        val inH = HashSet<Int>()
        val inV = HashSet<Int>()
        for (run in g.allRuns()) {
            for (k in 0 until run.len) {
                val i = if (run.horizontal) run.start + k else run.start + k * cols
                if (run.horizontal) inH.add(i) else inV.add(i)
            }
        }
        for (i in 0 until cols * rows) {
            if (g.kind[i] != Kakuro.CELL) continue
            assertTrue("白格 $i 不在横段里", i in inH)
            assertTrue("白格 $i 不在竖段里", i in inV)
        }
    }

    @Test
    fun `数谜填上构造解即判胜`() {
        val g = Kakuro(6, 6, 2468)
        assertFalse(g.isWon())
        g.fillSolution()
        assertTrue(g.isWon())
    }

    /** 段和超过目标要标红，且标红的是「线索那一格」，界面才画得对。 */
    @Test
    fun `数谜超和目标会标红线索格`() {
        val cols = 6
        val rows = 6
        val g = Kakuro(cols, rows, 3030)
        val run = g.allRuns().firstOrNull { it.len >= 2 }!!
        val clueIdx = if (run.horizontal) run.start - 1 else run.start - cols
        // 把第一格填成 9，若原本和已经接近上限就可能超；直接构造一个必超的情形：
        // 把整段都填 9 —— 段长 >= 2 时和必 >= 18，而合法段内不重复的最大和是 9+8=17 级数。
        for (k in 0 until run.len) {
            val i = if (run.horizontal) run.start + k else run.start + k * cols
            g.setAt(i, 9)
        }
        assertTrue("应标红线索格 $clueIdx", clueIdx in g.badRuns())
    }

    @Test
    fun `数谜段内重复会标红`() {
        val cols = 6
        val rows = 6
        val g = Kakuro(cols, rows, 606)
        val run = g.allRuns().first { it.len >= 2 }
        val a = if (run.horizontal) run.start else run.start
        val b = if (run.horizontal) run.start + 1 else run.start + cols
        g.setAt(a, 5)
        g.setAt(b, 5)
        val bad = g.badCells()
        assertTrue("$a 应标红", a in bad)
        assertTrue("$b 应标红", b in bad)
    }

    @Test
    fun `数谜点一下是循环`() {
        val g = Kakuro(6, 6, 909)
        // 找一个白格
        val i = (0 until 36).first { g.kind[it] == Kakuro.CELL }
        assertEquals(0, g.grid[i])
        for (v in 1..9) {
            g.cycle(i)
            assertEquals(v, g.grid[i])
        }
        g.cycle(i)
        assertEquals(0, g.grid[i])
    }

    @Test
    fun `数谜点黑格不生效`() {
        val g = Kakuro(6, 6, 12)
        val wall = (0 until 36).first { g.kind[it] == Kakuro.WALL }
        g.cycle(wall)
        assertEquals(0, g.grid[wall])
        assertEquals(0, g.moves)
    }

    @Test
    fun `数谜存档往返`() {
        val g = Kakuro(8, 8, 4321)
        g.fillSolution()
        val s = g.serialize()
        val h = Kakuro(8, 8, 0)
        assertTrue(h.deserialize(s))
        assertEquals(g.seed, h.seed)
        assertEquals(g.grid.toList(), h.grid.toList())
        assertEquals(g.kind.toList(), h.kind.toList())
        assertEquals(g.hSum.toList(), h.hSum.toList())
    }

    @Test
    fun `数谜存档写错尺寸读不回来`() {
        val g = Kakuro(6, 6, 1)
        val s = g.serialize()
        val h = Kakuro(8, 8, 0)
        assertFalse("尺寸不符必须拒收", h.deserialize(s))
    }

    // ==================== 注册表 ====================

    @Test
    fun `两个新游戏都在注册表里且有规则`() {
        for (id in listOf(Games.ID_BATTLESHIP, Games.ID_KAKURO)) {
            val info = Games.all.firstOrNull { it.id == id }
            assertNotNull("$id 没注册", info)
            assertTrue("$id 没写玩法说明", Games.rulesOf(id).size >= 3)
            assertTrue("$id ready 应为 true", info!!.ready)
            assertTrue("$id 应有榜单", info.boards.isNotEmpty())
        }
    }

    @Test
    fun `两个新游戏榜单档位数与界面一致`() {
        assertEquals(3, Games.BATTLESHIP_BOARDS.size)
        assertEquals(3, Games.KAKURO_BOARDS.size)
        assertEquals(listOf("6×6", "8×8", "10×10"), Games.BATTLESHIP_BOARDS.map { it.label })
        assertEquals(listOf("6×6", "8×8", "10×10"), Games.KAKURO_BOARDS.map { it.label })
    }
}
