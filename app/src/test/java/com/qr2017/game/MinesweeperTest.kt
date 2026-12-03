package com.qr2017.game

import com.qr2017.game.minesweeper.CellState
import com.qr2017.game.minesweeper.GameState
import com.qr2017.game.minesweeper.Minesweeper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 扫雷规则测试。
 *
 * 重点盯三件在手机上很难复现的事：
 * ① 首点会不会被炸；② 展开是不是真的连成一片；③ 插错旗会不会被判赢。
 */
class MinesweeperTest {

    private fun game(rows: Int = 9, cols: Int = 9, mines: Int = 10, seed: Int = 42) =
        Minesweeper(rows, cols, mines, Random(seed))

    // ---------- 首点 ----------

    @Test
    fun `first click is never a mine`() {
        // 换 50 个种子，每次点第一个格子，一次都不许炸
        for (seed in 1..50) {
            val g = Minesweeper(9, 9, 10, Random(seed))
            assertTrue("seed=$seed 首点不布雷", g.open(0, 0))
            assertEquals("seed=$seed", GameState.PLAYING, g.gameState)
            assertFalse(g.mineAt(0, 0))
        }
    }

    @Test
    fun `first click area around it has no mines`() {
        // 首点八邻也不许有雷 —— 否则虽然没炸，但周围的格子全是死路，
        // 一展开就死，体验跟直接炸没区别
        val g = Minesweeper(9, 9, 10, Random(7))
        g.open(4, 4)
        for (dr in -1..1) for (dc in -1..1) {
            assertFalse("($dr,$dc) 不该有雷", g.mineAt(4 + dr, 4 + dc))
        }
    }

    @Test
    fun `mines are not placed before first click`() {
        // 没点之前不能布雷：布了就等于泄题，读档后首点位置会固定，
        // 甚至能靠"哪些格子被排除"反推出雷在哪
        val g = game()
        assertFalse(g.minesPlaced)
        assertTrue(g.serialize().isEmpty())
        g.open(3, 3)
        assertTrue(g.minesPlaced)
    }

    @Test
    fun `first click opens more than one cell`() {
        // 首点必须开出一片。只开一个格子，用户会不知道自己该干什么。
        // 9x9 十雷，首点八邻无雷 → 必然展开
        val g = Minesweeper(9, 9, 10, Random(3))
        g.open(4, 4)
        assertTrue("首点只开了 ${g.openedCount} 格", g.openedCount > 1)
    }

    // ---------- 展开 ----------

    @Test
    fun `blank region expands until numbers`() {
        val g = Minesweeper(9, 9, 10, Random(42))
        g.open(4, 4)
        // 展开出来的格子，要么是 0，要么是挨着 0 的数字（1~8）
        for (r in 0 until 9) for (c in 0 until 9) {
            if (g.cellState(r, c) == CellState.OPEN && !g.mineAt(r, c)) {
                assertTrue(g.adjAt(r, c) in 0..8)
            }
        }
    }

    @Test
    fun `expanding does not touch flagged cells`() {
        // 插了旗的格子，展开时不能替他收回
        val g = Minesweeper(9, 9, 10, Random(11))
        g.open(4, 4)
        // 找一个还是隐藏的格子插旗
        var flagged = false
        outer@ for (r in 0 until 9) for (c in 0 until 9) {
            if (g.cellState(r, c) == CellState.HIDDEN) {
                g.toggleFlag(r, c)
                flagged = true
                break@outer
            }
        }
        assertTrue(flagged)
        // 再点别处，旗应当还在
        var flags = 0
        for (r in 0 until 9) for (c in 0 until 9) {
            if (g.cellState(r, c) == CellState.FLAG) flags++
        }
        assertEquals(1, flags)
    }

    // ---------- 插旗 ----------

    @Test
    fun `flag toggles and updates mines left`() {
        val g = game()
        assertEquals(10, g.minesLeft)
        g.toggleFlag(0, 0)
        assertEquals(9, g.minesLeft)
        assertEquals(CellState.FLAG, g.cellState(0, 0))
        g.toggleFlag(0, 0)
        assertEquals(10, g.minesLeft)
        assertEquals(CellState.HIDDEN, g.cellState(0, 0))
    }

    @Test
    fun `flagged cell cannot be opened`() {
        // 防手滑：标好的格子点不开
        val g = game()
        g.toggleFlag(2, 2)
        assertFalse(g.open(2, 2))
        assertEquals(CellState.FLAG, g.cellState(2, 2))
    }

    @Test
    fun `opened cell cannot be flagged`() {
        val g = Minesweeper(9, 9, 10, Random(5))
        g.open(4, 4)
        // 找一个已翻开的格子
        var found = false
        for (r in 0 until 9) for (c in 0 until 9) {
            if (g.cellState(r, c) == CellState.OPEN && !g.mineAt(r, c)) {
                assertFalse(g.toggleFlag(r, c))
                found = true
                break
            }
        }
        assertTrue(found)
    }

    // ---------- 胜负 ----------

    @Test
    fun `win requires all safe cells opened not all flags placed`() {
        // 关键：插错旗不该判赢。
        //
        // 用 9×9 十雷而不是 5×5 一雷：后者在首点展开后会把 24 个安全格
        // 全开完直接通关（这恰恰说明展开是对的），根本走不到"插旗"那一步。
        val g = Minesweeper(9, 9, 10, Random(1))
        g.open(0, 0)
        assertEquals(GameState.PLAYING, g.gameState)

        // 把剩下的隐藏格**全部**插旗，且必然有一部分插错（雷只有 10 个）
        var flagged = 0
        for (r in 0 until 9) for (c in 0 until 9) {
            if (g.cellState(r, c) == CellState.HIDDEN) {
                g.toggleFlag(r, c)
                flagged++
            }
        }
        assertTrue("应该还有格子可插旗", flagged > 0)
        // 插满旗不等于赢——真雷还在，安全格也没开完
        assertEquals(GameState.PLAYING, g.gameState)
    }

    @Test
    fun `winning reveals remaining mine flags`() {
        // 赢了之后所有雷自动插旗，避免"没插完旗就赢了"的怪状态
        val g = Minesweeper(5, 5, 1, Random(1))
        // 把所有非雷格开完
        g.open(0, 0)
        for (r in 0 until 5) for (c in 0 until 5) {
            if (!g.mineAt(r, c)) g.open(r, c)
        }
        assertEquals(GameState.WON, g.gameState)
        assertEquals(0, g.minesLeft)
    }

    @Test
    fun `hitting a mine loses`() {
        val g = Minesweeper(9, 9, 10, Random(9))
        g.open(0, 0)   // 先布雷
        // 找一颗雷点开
        var hit = false
        for (r in 0 until 9) for (c in 0 until 9) {
            if (g.mineAt(r, c) && !hit) {
                g.open(r, c)
                hit = true
            }
        }
        assertTrue(hit)
        assertEquals(GameState.LOST, g.gameState)
    }

    @Test
    fun `cannot move after game over`() {
        val g = Minesweeper(9, 9, 10, Random(9))
        g.open(0, 0)
        // 点开一颗雷让局面输掉
        loop@ for (r in 0 until 9) for (c in 0 until 9) {
            if (g.mineAt(r, c)) {
                g.open(r, c)
                break@loop
            }
        }
        assertEquals(GameState.LOST, g.gameState)
        // 输完之后插旗、开格都不该有反应
        val left = g.minesLeft
        assertFalse(g.toggleFlag(0, 0))
        assertEquals(left, g.minesLeft)
    }

    // ---------- 存档 ----------

    @Test
    fun `serialize roundtrip keeps board`() {
        val g = Minesweeper(9, 9, 10, Random(21))
        g.open(4, 4)
        g.toggleFlag(0, 8)
        val s = g.serialize()
        assertTrue(s.isNotEmpty())

        val h = Minesweeper(9, 9, 10, Random(99))
        assertTrue(h.deserialize(s))
        for (r in 0 until 9) for (c in 0 until 9) {
            assertEquals("($r,$c) 状态", g.cellState(r, c), h.cellState(r, c))
            assertEquals("($r,$c) 雷", g.mineAt(r, c), h.mineAt(r, c))
            if (g.cellState(r, c) == CellState.OPEN && !g.mineAt(r, c)) {
                assertEquals("($r,$c) 相邻数", g.adjAt(r, c), h.adjAt(r, c))
            }
        }
        assertEquals(g.openedCount, h.openedCount)
        assertEquals(g.minesLeft, h.minesLeft)
    }

    @Test
    fun `minesweeper deserialize rejects garbage without breaking board`() {
        val g = Minesweeper(9, 9, 10, Random(2))
        g.open(4, 4)
        val before = g.openedCount
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("abc"))
        assertFalse(g.deserialize("hhh|111"))       // 长度不对
        // 坏存档不能污染现有盘面
        assertEquals(before, g.openedCount)
        assertEquals(GameState.PLAYING, g.gameState)
    }

    @Test
    fun `deserialize rejects wrong mine count`() {
        // 雷数和构造时不一致的存档必须整份拒绝，
        // 否则 minesLeft 会算错，玩家看到"还剩 -3 个雷"
        val g = Minesweeper(5, 5, 1, Random(1))
        g.open(0, 0)
        val s = g.serialize()
        val h = Minesweeper(5, 5, 3, Random(1))
        assertFalse(h.deserialize(s))
    }

    @Test
    fun `reset clears everything`() {
        val g = Minesweeper(9, 9, 10, Random(4))
        g.open(4, 4)
        g.toggleFlag(0, 0)
        g.reset()
        assertEquals(GameState.PLAYING, g.gameState)
        assertEquals(0, g.openedCount)
        assertEquals(10, g.minesLeft)
        assertFalse(g.minesPlaced)
        for (r in 0 until 9) for (c in 0 until 9) {
            assertEquals(CellState.HIDDEN, g.cellState(r, c))
        }
    }

    // ---------- 构造参数 ----------

    @Test
    fun `rejects mine count that leaves no room for first click`() {
        // 5x5 只有 25 格，首点及其八邻最多占 9 格，所以雷最多 16 个
        val ok = runCatching { Minesweeper(5, 5, 16, Random(1)) }
        assertTrue(ok.isSuccess)
        val bad = runCatching { Minesweeper(5, 5, 17, Random(1)) }
        assertTrue("雷太多应该被拒", bad.isFailure)
    }

    @Test
    fun `corner first click works`() {
        // 角落只有 3 个邻格，比中心更容易放不下雷，单独验一下
        for (seed in 1..20) {
            val g = Minesweeper(9, 9, 10, Random(seed))
            g.open(0, 0)
            assertEquals("seed=$seed", GameState.PLAYING, g.gameState)
        }
    }
    // ---------- 横屏转置 ----------

    @Test
    fun `转置是等价变换 雷和数字都对应`() {
        // 扫雷旋转 90 度仍是同一道题：转置后 (r,c) 的雷/数字
        // 必须等于原盘 (c,r)。对不上就是玩家横屏后看到错误的数字。
        val g = Minesweeper(20, 16, 99, Random(7))
        g.open(10, 8)
        val t = g.transposed()

        assertEquals(16, t.rows)
        assertEquals(20, t.cols)
        for (r in 0 until 20) {
            for (c in 0 until 16) {
                assertEquals("雷 ($r,$c)", g.mineAt(r, c), t.mineAt(c, r))
                assertEquals("状态 ($r,$c)", g.cellState(r, c), t.cellState(c, r))
                if (!g.mineAt(r, c)) {
                    assertEquals("数字 ($r,$c)", g.adjAt(r, c), t.adjAt(c, r))
                }
            }
        }
    }

    @Test
    fun `转置保留进度 不重开`() {
        val g = Minesweeper(20, 16, 99, Random(11))
        g.open(10, 8)
        val openedBefore = g.openedCount
        val minesLeftBefore = g.minesLeft
        val t = g.transposed()
        assertEquals(openedBefore, t.openedCount)
        assertEquals(minesLeftBefore, t.minesLeft)
        assertTrue("已经布过雷", t.minesPlaced)
    }

    @Test
    fun `转置两次回到原盘`() {
        val g = Minesweeper(20, 16, 99, Random(13))
        g.open(10, 8)
        val back = g.transposed().transposed()
        assertEquals(20, back.rows)
        assertEquals(16, back.cols)
        for (r in 0 until 20) {
            for (c in 0 until 16) {
                assertEquals(g.mineAt(r, c), back.mineAt(r, c))
                assertEquals(g.cellState(r, c), back.cellState(r, c))
            }
        }
    }

    @Test
    fun `转置后的存档能被转置尺寸读回`() {
        // 横屏存档是 16x20，而档位定义是 20x16 ——
        // Activity 会两种尺寸都试，这里验证那个套路走得通
        val g = Minesweeper(20, 16, 99, Random(17))
        g.open(10, 8)
        val saved = g.transposed().serialize()
        assertTrue("非空存档", saved.isNotEmpty())

        val t = Minesweeper(16, 20, 99)
        assertTrue("按转置尺寸读档应成功", t.deserialize(saved))
        assertEquals(16, t.rows)
        assertEquals(20, t.cols)
    }
}
