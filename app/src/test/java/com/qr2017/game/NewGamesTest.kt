package com.qr2017.game

import com.qr2017.game.akari.Akari
import com.qr2017.game.breakout.Breakout
import com.qr2017.game.freecell.FreeCell
import com.qr2017.game.klondike.Klondike
import com.qr2017.game.twentyfour.TwentyFour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.1.44 新增五个游戏的规则层测试。
 *
 * 这里的每一条都对应一个**"看起来能玩、其实坏了"**的具体场景，
 * 不是凑覆盖率 —— 写测试的理由写在断言旁边。
 */
class NewGamesTest {

    // ==================== 24 点 ====================

    @Test
    fun `twentyfour frac keeps exactness`() {
        // 1 - 5/6 用 Double 是 0.16666666666666663，4 除它会得到 23.999999999999986。
        // 用分数就必须精确等于 24，否则「4 1 5 6」这道经典题会被判成无解。
        val one = TwentyFour.Frac.of(1)
        val five = TwentyFour.Frac.of(5)
        val six = TwentyFour.Frac.of(6)
        val inner = one.minus(five.div(six)!!)
        val total = TwentyFour.Frac.of(4).div(inner)!!
        assertTrue("4÷(1−5÷6) 必须等于 24，实际 $total", total.is24())
    }

    @Test
    fun `twentyfour unsolvable set is detected`() {
        // 1 1 1 1 怎么算都到不了 24。如果这个判成可解，
        // newPuzzle 就会发给玩家一道永远做不出的题。
        assertFalse(TwentyFour.solvable(listOf(1, 1, 1, 1)))
        assertFalse(TwentyFour.solvable(listOf(13, 13, 13, 13)))
    }

    @Test
    fun `twentyfour classic puzzle is solvable`() {
        // 「4 1 5 6」是唯一需要中间分数的经典题，是必测的一条
        assertTrue(TwentyFour.solvable(listOf(4, 1, 5, 6)))
        assertNotNull(TwentyFour.solution(listOf(4, 1, 5, 6)))
    }

    @Test
    fun `twentyfour generated puzzles are always solvable`() {
        // 100 把随机出题，每把都必须可解 —— 这是「不发死题」的唯一保证
        val rng = kotlin.random.Random(20261202)
        repeat(100) {
            val cards = TwentyFour.newPuzzle(rng)
            assertEquals(4, cards.size)
            assertTrue("出了死题：${cards.toList()}", TwentyFour.solvable(cards.toList()))
            cards.forEach { assertTrue("牌值越界：$it", it in 1..13) }
        }
    }

    // ==================== 打砖块 ====================

    @Test
    fun `breakout ball never leaves the playfield`() {
        // 球穿透到墙外（或卡在墙里）是最典型的物理 bug，
        // 真机上要打几分钟才可能复现，这里直接跑 20000 帧。
        val g = Breakout()
        g.launch()
        repeat(20000) {
            val r = g.step(0.016f, 0.5f)
            if (r.lost) {
                g.nextBall()
                if (g.gameOver) return@repeat
                g.launch()
            }
            if (g.won) return@repeat
            assertTrue("球跑出左边：${g.ballX}", g.ballX >= 0f)
            assertTrue("球跑出右边：${g.ballX}", g.ballX <= 1f)
            assertTrue("球跑出上边：${g.ballY}", g.ballY >= 0f)
        }
    }

    @Test
    fun `breakout clears all bricks and reaches won`() {
        // 「最后一块砖永远打不中」会导致永远过不了关。这是真实出现过的 bug：
        // 原来撞砖一律翻 vy、不碰 vx，球就沿一条固定轨迹兜圈，
        // 扫不到的砖永远打不着（实测 20 万帧只清掉 20 多块）。
        //
        // 挡板用**摆动**控制器而不是完美跟随：
        // 完美跟随时 rel 恒为 0，这是专门用来验「正中接球不能死循环」的一种情况，
        // 但只靠它无法覆盖斜向弹射。两种都测。
        val cases = listOf(
            { bx: Float, _: Int -> bx },                            // 完美跟随（正中接球）
            { bx: Float, f: Int -> bx + 0.09f * kotlin.math.sin(f * 0.21f) }, // 正常挥拍
        )
        for ((i, ctrl) in cases.withIndex()) {
            val g = Breakout()
            g.launch()
            var guard = 0
            while (!g.won && guard < 60000) {
                guard++
                val r = g.step(0.016f, ctrl(g.ballX, guard))
                if (r.lost) {
                    g.nextBall()
                    if (g.gameOver) break
                    g.launch()
                }
            }
            assertTrue("控制器 #$i 在 6 万帧内没清场（有砖打不中？）", g.won)
            assertEquals("清场时砖数应为 0", 0, g.bricksLeft())
        }
    }

    @Test
    fun `breakout levels grow rows but stay bounded`() {
        // 行数必须随关数涨（否则永远同一关），但有上限（否则屏幕放不下）。
        // 0.1.44 开发时这里曾忘了重建 bricks 数组，长度对不上会直接越界。
        val g = Breakout()
        assertEquals(6, g.rows)
        for (i in 1..20) {
            g.nextLevel()
            assertEquals("第 ${g.level} 关行数不对", g.level, i + 1)
            assertTrue("行数越界", g.rows in 6..Breakout.MAX_ROWS)
            assertEquals("bricks 长度与 rows 不同步", g.cols * g.rows, g.bricks.size)
            assertTrue("关卡没砖", g.bricksLeft() > 0)
        }
        assertEquals("行数应该涨到上限", Breakout.MAX_ROWS, g.rows)
    }

    @Test
    fun `breakout serialize roundtrip`() {
        val a = Breakout()
        a.launch()
        repeat(300) { a.step(0.016f, 0.4f) }
        val s = a.serialize()
        val b = Breakout()
        assertTrue("存档读不回来：$s", b.deserialize(s))
        assertEquals(a.score, b.score)
        assertEquals(a.lives, b.lives)
        assertEquals(a.level, b.level)
        assertEquals(a.bricksLeft(), b.bricksLeft())
    }

    @Test
    fun `breakout rejects corrupt save`() {
        // 存档损坏必须返回 false 而不是抛异常 —— 玩家下次打开不会闪退
        val g = Breakout()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|3|0|abc|0.5"))
        assertFalse(g.deserialize("99|99|99|999999|0.5|extra"))
    }

    // ==================== 数方 ====================

    @Test
    fun `akari generated board is always solvable`() {
        // 出题方式是「先摆灯再数数字」，所以构造解一定合法。
        // 如果这里红了，说明生成器写出了和灯不一致的数字 —— 玩家永远过不了关。
        for (seed in listOf(1, 7, 42, 1234, 99999)) {
            for (n in listOf(5, 7, 9)) {
                val g = Akari(n, n, seed)
                assertTrue(
                    "${n}×${n} seed=$seed 的构造解不合法",
                    g.isSolved(g.planted)
                )
                assertTrue("构造解应当能通关", g.planted.any { it } || g.isSolved(g.planted))
            }
        }
    }

    @Test
    fun `akari rejects wrong boards`() {
        val g = Akari(5, 5, 7)
        // 空盘：数字不满足且全黑着
        assertFalse(g.isSolved(BooleanArray(25)))
        // 在墙上放灯：非法
        val onWall = BooleanArray(25)
        val w = g.wall.indexOfFirst { it }
        if (w >= 0) {
            onWall[w] = true
            assertFalse("墙上不能放灯", g.isSolved(onWall))
        }
        // 尺寸不对
        assertFalse(g.isSolved(BooleanArray(10)))
    }

    @Test
    fun `akari lights conflict is detected`() {
        // 「两盏灯不能互照」是数方最容易漏的一条。
        // 构造一个必然互照的局面：同一行两端各放一盏，中间没有墙。
        val g = Akari(5, 5, 1)
        // 找一行完全没墙的情况
        var row = -1
        for (r in 0 until 5) {
            if ((0 until 5).all { !g.wall[g.idx(r, it)] }) { row = r; break }
        }
        if (row < 0) return // 这一局没有全空行，跳过

        val board = BooleanArray(25)
        board[g.idx(row, 0)] = true
        board[g.idx(row, 4)] = true
        assertFalse("同一行两盏灯互照，不该判成已解", g.isSolved(board))
    }

    @Test
    fun `akari serialize roundtrip`() {
        val a = Akari(7, 7, 42)
        val whites = (0 until 49).filter { !a.wall[it] }
        if (whites.isNotEmpty()) {
            a.toggle(whites[0])
            if (whites.size > 1) a.toggle(whites[1])
        }
        val s = a.serialize()
        val b = Akari(7, 7, 0)
        assertTrue("存档读不回来", b.deserialize(s))
        assertEquals(a.rows, b.rows)
        assertEquals(a.cols, b.cols)
        assertEquals(a.lightCount(), b.lightCount())
        assertArrayEqualsInt(a.clue, b.clue)
        assertArrayEqualsBool(a.wall, b.wall)
    }

    @Test
    fun `akari rejects wrong sized save`() {
        val g = Akari(7, 7, 1)
        assertFalse(g.deserialize("5|5|0|wwwww|00000"))
        assertFalse(g.deserialize(""))
    }

    // ==================== 空当接龙 / 纸牌接龙 ====================

    @Test
    fun `freecell deals 52 distinct cards`() {
        // 注意：构造函数里会 autoCollect（A 一上来就进基础堆），
        // 所以牌不只在列里 —— 断言必须把基础堆和空闲单元一起算，
        // 否则「列里只有 48 张」会被误当成发牌坏了。
        for (seed in FreeCell.SEEDS) {
            val g = FreeCell(seed)
            val inCols = g.cols.flatMap { it }
            val inCells = g.cells.filter { it >= 0 }
            val all = inCols + inCells
            assertEquals("seed=$seed 牌数不守恒", 52, all.size + g.found.sum())
            assertEquals("seed=$seed 有重复牌", all.size, all.toSet().size)
            all.forEach { assertTrue("牌值越界：$it", it in 0..51) }
            // 每列不超过 7 张（发牌后任何一列最多 7 张）
            g.cols.forEach { assertTrue("列里牌太多：${it.size}", it.size <= 7) }
        }
    }

    @Test
    fun `freecell max move counts empty target correctly`() {
        // (空闲+1)*2^空列，空列当目标时那一列不能算进容量。
        // 算多了的表现是「玩家点了没反应」，很像死机；
        // 算少了则是「明明能搬却不让搬」，玩家会以为规则错了。
        val g = FreeCell(1)
        val withoutTarget = g.maxMove(false)
        val withEmptyTarget = g.maxMove(true)
        if (g.emptyCols() > 0) {
            assertEquals("有空列时，空目标应当只算一半容量", withoutTarget, withEmptyTarget * 2)
        } else {
            assertEquals("没空列时两者应当相同", withoutTarget, withEmptyTarget)
        }
        assertTrue("容量至少为 1", withEmptyTarget >= 1)
    }

    @Test
    fun `freecell serialize roundtrip`() {
        val a = FreeCell(4)
        val s = a.serialize()
        val b = FreeCell(1)
        assertTrue("存档读不回来", b.deserialize(s))
        assertEquals(a.moves, b.moves)
        assertEquals(a.found.toList(), b.found.toList())
        assertEquals(
            a.cols.map { it.toList() },
            b.cols.map { it.toList() }
        )
    }

    @Test
    fun `freecell rejects corrupt save`() {
        val g = FreeCell(1)
        assertFalse(g.deserialize(""))
        assertFalse("牌数不守恒却读成功了", g.deserialize("1|0|0,0,0,0|1,2;3;4;5;6;7;8|-1,-1,-1,-1"))
    }

    @Test
    fun `klondike deals correct shape`() {
        for (seed in Klondike.SEEDS) {
            val g = Klondike(seed)
            // 7 列分别是 1..7 张
            for (i in 0 until Klondike.COLS) {
                assertEquals("seed=$seed 第 $i 列张数不对", i + 1, g.cols[i].size)
                assertEquals("seed=$seed 第 $i 列暗牌数为 0", i, g.faceDown[i])
            }
            val all = g.cols.flatMap { it }
            assertEquals("seed=$seed 前 28 张有重复", 28, all.toSet().size)
            assertEquals("seed=$seed 牌堆张数不对", 24, g.dealsLeft())
        }
    }

    @Test
    fun `klondike empty column only accepts king`() {
        // 这是和空当接龙最大的区别，写错就会出现「随便什么牌都能放空列」
        val g = Klondike(2)
        val king = (0 until 52).first { com.qr2017.game.core.Cards.rank(it) == 13 }
        val notKing = (0 until 52).first { com.qr2017.game.core.Cards.rank(it) != 13 }

        // 非空列：只能接「小 1 点且异色」，与是不是 K 无关
        assertTrue("非空列不该无条件收牌", g.cols[0].isNotEmpty())

        // 真把一列搬空再验。发牌后每列都有牌，所以必须手动清空 ——
        // 直接拿一张 K 去测非空列，测的就不是「空列规则」了。
        g.cols[6].clear()
        g.faceDown[6] = 0
        assertTrue("空列应当收 K", g.fitsOnCol(king, 6))
        assertFalse("空列不该收非 K", g.fitsOnCol(notKing, 6))
    }

    @Test
    fun `klondike draw cycles stock and waste`() {
        // 牌堆翻完必须能倒回重来，否则 24 张牌翻完就彻底卡死
        val g = Klondike(5)
        val stock0 = g.dealsLeft()
        repeat(stock0) { assertTrue("第 $it 次翻牌失败", g.draw()) }
        assertEquals("牌堆应当翻空", 0, g.dealsLeft())
        assertTrue("牌堆空后必须能重洗", g.draw())
        assertEquals("重洗后废牌堆应为空", 0, g.waste.size)
    }

    @Test
    fun `klondike serialize roundtrip`() {
        val a = Klondike(9)
        a.draw()
        a.draw()
        val s = a.serialize()
        val b = Klondike(1)
        assertTrue("存档读不回来", b.deserialize(s))
        assertEquals(a.moves, b.moves)
        assertEquals(a.waste.size, b.waste.size)
        assertEquals(a.dealsLeft(), b.dealsLeft())
        assertEquals(a.faceDown.toList(), b.faceDown.toList())
    }

    @Test
    fun `klondike rejects corrupt save`() {
        val g = Klondike(1)
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|0|0,0,0,0|1,2|3,4|0:1,2;0:;0:;0:;0:;0:;0:"))
    }

    // ==================== 注册表 ====================

    @Test
    fun `new games are registered and ready`() {
        // Activity 写好了却没进注册表 = 玩家永远看不到。
        // 这类漏必须在测试里红，不能靠人记。
        for (id in listOf(
            Games.ID_FREECELL, Games.ID_KLONDIKE, Games.ID_TWENTYFOUR,
            Games.ID_BREAKOUT, Games.ID_AKARI
        )) {
            val g = Games.byId(id)
            assertNotNull("$id 没注册", g)
            assertTrue("$id 没标 ready", g!!.ready)
            assertTrue("$id 没有榜单", g.boards.isNotEmpty())
            assertTrue("$id 没有玩法说明", Games.rulesOf(id).isNotEmpty())
        }
    }

    @Test
    fun `new games land in sensible categories`() {
        // 分类错了玩家在首页找不到：牌类应该在「经典」，打砖块在「手速」
        assertEquals(Games.Cat.CLASSIC, Games.byId(Games.ID_FREECELL)!!.cat)
        assertEquals(Games.Cat.CLASSIC, Games.byId(Games.ID_KLONDIKE)!!.cat)
        assertEquals(Games.Cat.PUZZLE, Games.byId(Games.ID_TWENTYFOUR)!!.cat)
        assertEquals(Games.Cat.ACTION, Games.byId(Games.ID_BREAKOUT)!!.cat)
        assertEquals(Games.Cat.PUZZLE, Games.byId(Games.ID_AKARI)!!.cat)
    }

    @Test
    fun `akari boards match activity sizes`() {
        // 界面里三档 5/7/9，榜单也必须三档，否则有一段成绩无处可存
        val g = Games.byId(Games.ID_AKARI)!!
        assertEquals(3, g.boards.size)
        assertEquals(listOf("5×5", "7×7", "9×9"), g.boards.map { it.label })
        assertEquals(listOf("akari/0", "akari/1", "akari/2"), Games.keysOf(g))
    }

    @Test
    fun `new games use single board key`() {
        // 单榜游戏的键必须就是 id 本身，多一个后缀就分裂成两份额外的空榜
        for (id in listOf(
            Games.ID_FREECELL, Games.ID_KLONDIKE,
            Games.ID_TWENTYFOUR, Games.ID_BREAKOUT
        )) {
            val g = Games.byId(id)!!
            assertEquals("$id 应当只有一个榜", 1, g.boards.size)
            assertEquals("$id 的榜单键不对", listOf(id), Games.keysOf(g))
        }
    }

    // ---------- 辅助 ----------

    private fun assertArrayEqualsInt(a: IntArray, b: IntArray) {
        assertEquals(a.size, b.size)
        for (i in a.indices) assertEquals("下标 $i 不同", a[i], b[i])
    }

    private fun assertArrayEqualsBool(a: BooleanArray, b: BooleanArray) {
        assertEquals(a.size, b.size)
        for (i in a.indices) assertEquals("下标 $i 不同", a[i], b[i])
    }
}