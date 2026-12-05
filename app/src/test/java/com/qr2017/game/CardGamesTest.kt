package com.qr2017.game

import com.qr2017.game.core.Cards
import com.qr2017.game.doubleklondike.DoubleKlondike
import com.qr2017.game.golf.Golf
import com.qr2017.game.pyramid.Pyramid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 三个纸牌：金字塔、高尔夫、双牌接龙。
 *
 * ## 三个游戏最容易错的地方各不相同
 *
 * - **金字塔**：`isCovered` 用的是**行、列**而不是下标，行 6 没有下一行，
 *   越界会直接崩；而且「被压住」判定错了的表现是「明明能点的牌点不动」。
 * - **高尔夫**：首尾循环（K 接 A）只写 `abs(a-b)==1` 会把 K↔A 判死，
 *   而这一对恰恰是高夫牌里最常走的一步。
 * - **双牌接龙**：两副牌意味着**同一个点数有 8 张**，`suit` 必须对 52 取模，
 *   否则第二副牌的花色会算到 0..3 之外，基础堆永远收不进去。
 */
class CardGamesTest {

    // ==================== 金字塔 ====================

    /** 台面下标按行铺开：行 r 有 r+1 张。 */
    @Test
    fun `金字塔按行铺开 28 个位置`() {
        assertEquals(28, Pyramid.PYR)
        assertEquals(0, Pyramid.idx(0, 0))
        assertEquals(1, Pyramid.idx(1, 0))
        assertEquals(3, Pyramid.idx(2, 0))
        assertEquals(6, Pyramid.idx(3, 0))
        assertEquals(27, Pyramid.idx(6, 6))
        // 每一行的最后一格 + 1 == 下一行第一格
        for (r in 0 until 6) {
            assertEquals(Pyramid.idx(r + 1, 0), Pyramid.idx(r, r) + 1)
        }
    }

    /**
     * 绘制顺序必须和「谁压谁」一致：**压人的那张要后画**。
     *
     * 0.2.31 的 bug 就是这里反了 —— 塔尖最后画，于是它盖住了底下两行，
     * 玩家看到的「被压住的牌」和实际能动的牌正好相反。
     * 这种错静态检查看不出来（括号、继承、调色板全对），只有断言能拦。
     */
    @Test
    fun `金字塔压人的那张一定后画`() {
        val order = Pyramid.paintOrder()
        assertEquals("绘制顺序要覆盖全部 28 格", Pyramid.PYR, order.size)
        assertEquals("每格都要画一次", Pyramid.PYR, order.toSet().size)

        val rank = IntArray(Pyramid.PYR)
        order.forEachIndexed { i, pos -> rank[pos] = i }

        // 对每一格：它若被下面两张压住，那两张必须画在它之后
        var covered = 0
        for (r in 0 until Pyramid.ROWS - 1) {
            for (c in 0..r) {
                val me = Pyramid.idx(r, c)
                for (below in intArrayOf(Pyramid.idx(r + 1, c), Pyramid.idx(r + 1, c + 1))) {
                    covered++
                    assertTrue(
                        "第 $r 行第 $c 张被下面那张压着，就必须比它先画",
                        rank[me] < rank[below],
                    )
                }
            }
        }
        // 行 0~5 每格都有两个下邻：1+2+3+4+5+6 = 21 格，共 42 对
        assertEquals("上下相邻的对数", 21 * 2, covered)
    }

    /** 行 6 是底行，上面没东西压，永远可点 —— 这里最容易越界。 */
    @Test
    fun `金字塔底行永远可以点`() {
        val g = Pyramid(1)
        for (c in 0..6) {
            assertTrue("底行第 $c 张应可点", g.isFree(Pyramid.idx(6, c)))
        }
    }

    /** 上面两张只要还有一张没消，这张就动不了。 */
    @Test
    fun `金字塔被压住就点不动`() {
        val g = Pyramid(1)
        val top = Pyramid.idx(0, 0)
        val left = Pyramid.idx(1, 0)
        assertFalse("塔尖下面两张都在，塔尖应被压住", g.isFree(top))
        // 消掉左边那张（随便配，只要能消）
        g.pyr[left] = -1
        assertFalse("还剩右边一张压着，仍然不能点", g.isFree(top))
        g.pyr[Pyramid.idx(1, 1)] = -1
        assertTrue("两张都消了，塔尖可点", g.isFree(top))
    }

    /** 点和为 13；K 单消；余数不对不给消。 */
    @Test
    fun `金字塔配对只看点数之和`() {
        val g = Pyramid(7)
        val a = Pyramid.idx(6, 0)
        val b = Pyramid.idx(6, 1)
        // 摆成 4 和 9
        g.pyr[a] = 0 * 13 + 3      // 点数 4
        g.pyr[b] = 1 * 13 + 8      // 点数 9
        assertEquals(13, Cards.rank(g.pyr[a]) + Cards.rank(g.pyr[b]))
        assertTrue(g.pair(a, b))
        assertEquals(-1, g.pyr[a])
        assertEquals(-1, g.pyr[b])
    }

    @Test
    fun `金字塔和不为 13 不能配`() {
        val g = Pyramid(7)
        val a = Pyramid.idx(6, 0)
        val b = Pyramid.idx(6, 1)
        g.pyr[a] = 0 * 13 + 3      // 4
        g.pyr[b] = 1 * 13 + 7      // 8
        assertFalse(g.pair(a, b))
        assertTrue(g.pyr[a] >= 0)
    }

    @Test
    fun `金字塔 K 单消且非 K 不行`() {
        val g = Pyramid(7)
        val a = Pyramid.idx(6, 0)
        g.pyr[a] = 2 * 13 + 12     // K
        assertTrue(g.takeKing(a))
        assertEquals(-1, g.pyr[a])

        val b = Pyramid.idx(6, 1)
        g.pyr[b] = 2 * 13 + 11     // Q
        assertFalse("Q 不能单消", g.takeKing(b))
    }

    /** 牌堆翻完要把废牌堆整体倒回来，且倒回来时顶牌变底牌。 */
    @Test
    fun `金字塔牌堆空了把废牌堆倒回来`() {
        val g = Pyramid(3)
        var guard = 0
        while (g.dealsLeft() > 0 && guard++ < 100) g.draw()
        assertEquals("24 张应该都翻完了", 0, g.dealsLeft())
        val drawn = g.waste.size
        assertTrue("应该翻出过牌", drawn > 0)
        assertTrue(g.draw())
        assertEquals("倒回来以后牌堆张数应等于刚才废牌堆的张数", drawn, g.dealsLeft())
        assertTrue("废牌堆应被清空", g.waste.isEmpty())
        // 顺序（顶牌压到底）由 stock 私有，测试只验「又能翻了」
        assertTrue("倒回来以后应该还能继续翻", g.draw())
    }

    @Test
    fun `金字塔存档往返`() {
        val g = Pyramid(11)
        g.draw(); g.draw()
        val s = g.serialize()
        val h = Pyramid(99)
        assertTrue(h.deserialize(s))
        assertEquals(g.moves, h.moves)
        assertEquals(g.dealsLeft(), h.dealsLeft())
        assertEquals(g.left(), h.left())
        assertEquals(s, h.serialize())
    }

    @Test
    fun `金字塔悔棋退回上一步`() {
        val g = Pyramid(5)
        val before = g.serialize()
        g.draw()
        assertTrue(g.undo())
        assertEquals(before, g.serialize())
    }

    // ==================== 高尔夫 ====================

    /** 首尾循环：K 接 A 是合法的一步，别用 abs 判死。 */
    @Test
    fun `高尔夫点数首尾循环`() {
        val g = Golf(1)
        val k = 0 * 13 + 12   // K
        val a = 0 * 13 + 0    // A
        assertTrue("K 和 A 相邻", g.adjacent(k, a))
        assertTrue("A 和 K 相邻", g.adjacent(a, k))
        val two = 0 * 13 + 1
        assertTrue("A 和 2 相邻", g.adjacent(a, two))
        assertFalse("K 和 Q 之外不相邻", g.adjacent(k, 0 * 13 + 10))
    }

    @Test
    fun `高尔夫不分颜色也不分花色`() {
        val g = Golf(1)
        // 黑桃 5 和红心 4
        assertTrue(g.adjacent(0 * 13 + 4, 2 * 13 + 3))
        // 同花色相邻也可以
        assertTrue(g.adjacent(0 * 13 + 4, 0 * 13 + 5))
    }

    @Test
    fun `高尔夫开局 7 列各 5 张且只有顶上一张明牌`() {
        val g = Golf(2)
        assertEquals(7, Golf.COLS)
        for (i in 0 until Golf.COLS) {
            assertEquals("第 $i 列应有 5 张", 5, g.cols[i].size)
            assertEquals("第 $i 列应有 4 张扣着", 4, g.faceDown[i])
            assertEquals("第 $i 列明牌 1 张", 1, g.upCount(i))
        }
        assertEquals("52 - 35 = 17 张做牌堆", 17, g.dealsLeft())
    }

    @Test
    fun `高尔夫清空 7 列才算赢`() {
        val g = Golf(2)
        assertFalse(g.isWon())
        for (i in 0 until Golf.COLS) {
            g.cols[i].clear()
            g.faceDown[i] = 0
        }
        assertTrue(g.isWon())
    }

    @Test
    fun `高尔夫存档往返`() {
        val g = Golf(4)
        g.draw(); g.draw(); g.draw()
        val s = g.serialize()
        val h = Golf(77)
        assertTrue(h.deserialize(s))
        assertEquals(g.moves, h.moves)
        assertEquals(g.dealsLeft(), h.dealsLeft())
        assertEquals(s, h.serialize())
    }

    @Test
    fun `高尔夫悔棋退回上一步`() {
        val g = Golf(6)
        val before = g.serialize()
        g.draw()
        assertTrue(g.undo())
        assertEquals(before, g.serialize())
    }

    // ==================== 双牌接龙 ====================

    /** 两副牌 = 104 张，9 列，8 垛基础堆。 */
    @Test
    fun `双牌接龙开局规模`() {
        val g = DoubleKlondike(1)
        assertEquals(104, DoubleKlondike.TOTAL)
        assertEquals(9, DoubleKlondike.COLS)
        assertEquals(8, DoubleKlondike.FOUND_PILES)
        // 1+2+…+9 = 45 张在列上
        var onCols = 0
        for (i in 0 until DoubleKlondike.COLS) onCols += g.cols[i].size
        assertEquals(45, onCols)
        assertEquals("104 - 45 = 59 张做牌堆", 59, g.dealsLeft())
        // 每列只有顶上一张明牌
        for (i in 0 until DoubleKlondike.COLS) {
            assertEquals("第 $i 列应只有 1 张明牌", 1, g.upCount(i))
        }
    }

    /**
     * **两副牌时 `suit` 必须对 52 取模** —— 否则第二副的牌花色会算成 4..7，
     * `pileFor` 永远返回 -1，基础堆一张也收不进去，而界面上完全看不出来。
     */
    @Test
    fun `双牌接龙花色对 52 取模`() {
        for (v in 0 until DoubleKlondike.TOTAL) {
            val s = Cards.suit(v)
            assertTrue("第 $v 张的花色 $s 必须在 0..3", s in 0..3)
        }
        // 0 和 52 是同一张牌（黑桃 A）
        assertEquals(Cards.suit(0), Cards.suit(52))
        assertEquals(Cards.rank(0), Cards.rank(52))
    }

    /** 每种花色两垛，A 各能收到两垛里的第一垛。 */
    @Test
    fun `双牌接龙每花色两垛基础堆`() {
        val g = DoubleKlondike(1)
        val aceOfSpade = 0
        val p = g.pileFor(aceOfSpade)
        assertTrue("黑桃 A 应该能收", p >= 0)
        assertTrue("应落在黑桃那两垛之一", p / 2 == 0)
        // 收进去以后，同花色第二张 A 应该去另一垛
        g.found[p] = 1
        val p2 = g.pileFor(aceOfSpade)
        assertTrue("第二张黑桃 A 应去另一垛", p2 >= 0 && p2 != p)
    }

    /** 列间搬牌：降序 + 红黑交替。 */
    @Test
    fun `双牌接龙列间只能搬降序红黑交替`() {
        val g = DoubleKlondike(1)
        // 清空两列自己摆
        for (i in 0 until DoubleKlondike.COLS) {
            g.cols[i].clear()
            g.faceDown[i] = 0
        }
        // 第 0 列：红 8 上面压黑 7（合法的一段）
        g.cols[0].add(1 * 13 + 7)   // 红心 8
        g.cols[0].add(0 * 13 + 6)   // 黑桃 7
        assertEquals("整段可搬 2 张", 2, g.movableLen(0))

        // 同色降序不算（红心 8 压红心 7）
        g.cols[1].add(1 * 13 + 7)   // 红心 8
        g.cols[1].add(1 * 13 + 6)   // 红心 7
        assertEquals("同色只能搬 1 张", 1, g.movableLen(1))

        // 升序不算
        g.cols[2].add(0 * 13 + 6)   // 黑桃 7
        g.cols[2].add(1 * 13 + 7)   // 红心 8（上面反而大）
        assertEquals("升序只能搬 1 张", 1, g.movableLen(2))
    }

    @Test
    fun `双牌接龙空列只收 K`() {
        val g = DoubleKlondike(1)
        for (i in 0 until DoubleKlondike.COLS) {
            g.cols[i].clear()
            g.faceDown[i] = 0
        }
        val king = 0 * 13 + 12
        val queen = 0 * 13 + 11
        assertTrue("空列能收 K", g.fitsOnCol(king, 0))
        assertFalse("空列不能收 Q", g.fitsOnCol(queen, 0))
    }

    @Test
    fun `双牌接龙列顶必须小一点且异色`() {
        val g = DoubleKlondike(1)
        for (i in 0 until DoubleKlondike.COLS) {
            g.cols[i].clear()
            g.faceDown[i] = 0
        }
        g.cols[0].add(1 * 13 + 7)   // 红心 8
        // 黑桃 7 能压上去
        assertTrue(g.fitsOnCol(0 * 13 + 6, 0))
        // 红心 7 同色不行
        assertFalse(g.fitsOnCol(1 * 13 + 6, 0))
        // 梅花 7（黑）可以
        assertTrue(g.fitsOnCol(2 * 13 + 6, 0))
        // 红心 9 比 8 大，不行
        assertFalse(g.fitsOnCol(1 * 13 + 8, 0))
    }

    @Test
    fun `双牌接龙存档往返`() {
        val g = DoubleKlondike(8)
        g.draw(); g.draw(); g.draw()
        val s = g.serialize()
        val h = DoubleKlondike(123)
        assertTrue(h.deserialize(s))
        assertEquals(g.moves, h.moves)
        assertEquals(g.dealsLeft(), h.dealsLeft())
        for (i in 0 until DoubleKlondike.FOUND_PILES) {
            assertEquals("第 $i 垛基础堆", g.found[i], h.found[i])
        }
        assertEquals(s, h.serialize())
    }

    @Test
    fun `双牌接龙悔棋退回上一步`() {
        val g = DoubleKlondike(9)
        val before = g.serialize()
        g.draw()
        assertTrue(g.undo())
        assertEquals(before, g.serialize())
    }

    /** 104 张收满 8 垛（每垛 13 张）才算通关。 */
    @Test
    fun `双牌接龙收满 8 垛才赢`() {
        val g = DoubleKlondike(1)
        assertFalse(g.isWon())
        for (i in 0 until DoubleKlondike.FOUND_PILES) g.found[i] = 13
        assertTrue(g.isWon())
        // 少一张都不算
        g.found[3] = 12
        assertFalse(g.isWon())
    }
    @Test
    fun `十点显示为 10 而不是 T`() {
        // 扑克记号里 10 是 T，但那是牌局记录/代码的写法。
        // 牌面上给玩家看必须是 "10" —— 用户 2026-12-03 在金字塔纸牌里
        // 看到一张 T，不知道是什么牌。
        // rank 10 对应 0..51 中每个花色的第 9 张（点数 10）
        for (suit in 0..3) {
            val card = suit * 13 + 9
            assertEquals("花色 $suit 的 10", "10", Cards.name(card))
        }
    }

    @Test
    fun `牌面点数覆盖全部 13 个点`() {
        val got = (0..12).map { Cards.name(it) }
        assertEquals(
            listOf("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"),
            got
        )
    }
}
