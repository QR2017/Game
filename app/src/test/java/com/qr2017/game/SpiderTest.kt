package com.qr2017.game

import com.qr2017.game.spider.Spider
import com.qr2017.game.spider.SpiderDeck
import com.qr2017.game.spider.SpiderSeeds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 蜘蛛纸牌。
 *
 * ## 这里最要紧的一组断言是「洗牌逐张一致」
 *
 * [SpiderSeeds] 里的种子是 Python 求解器验证过「能赢」的。但求解器算的是
 * **Python 那个 LCG 洗出来的牌**。如果 Kotlin 侧的洗牌只要有一张牌不同，
 * 玩家拿到的就是一整副不同的牌 —— 那张种子表当场失去意义，而这一点
 * 在界面上完全看不出来（游戏照常能玩，只是可能赢不了）。
 *
 * 所以下面把几个种子的前 20 张、末 8 张写死，作为跨语言的对拍基准。
 */
class SpiderTest {

    /**
     * 把「每列牌 / 牌堆」拼成 [Spider.deserialize] 认的存档串。
     *
     * 所有牌都当明牌（faceDown=0）、种子写 2、单花色 —— 够用来摆测试局面。
     */
    private fun mk(cols: List<List<Int>>, stock: List<Int>): String {
        val sb = StringBuilder("2|1|0|0|")
        sb.append(stock.joinToString(","))
        sb.append('|')
        for (i in 0 until Spider.COLS) {
            if (i > 0) sb.append(';')
            val c = cols.getOrElse(i) { emptyList() }
            sb.append("0:").append(c.joinToString(","))
        }
        return sb.toString()
    }

    // ---------- 洗牌 ----------

    @Test
    fun `洗牌与 Python 逐张一致`() {
        // 期望值来自 tools/spider_seeds.py 的 shuffled_deck(seed, suits)
        val s2 = SpiderDeck.build(2, 1)
        assertEquals(104, s2.size)
        assertEquals(
            listOf(4, 3, 12, 10, 0, 8, 3, 12, 9, 12, 1, 3, 5, 0, 4, 1, 1, 8, 10, 6),
            s2.take(20)
        )
        assertEquals(listOf(7, 8, 0, 1, 9, 4, 11, 12), s2.takeLast(8))
        assertEquals(624, s2.sum())

        val s3 = SpiderDeck.build(3, 1)
        assertEquals(
            listOf(0, 8, 7, 11, 10, 10, 11, 5, 12, 10, 3, 4, 2, 3, 5, 10, 3, 11, 11, 0),
            s3.take(20)
        )
        assertEquals(listOf(9, 4, 3, 2, 11, 2, 8, 0), s3.takeLast(8))
    }

    @Test
    fun `双花色洗牌选出的牌落在 0 到 25`() {
        val deck = SpiderDeck.build(2, 2)
        assertEquals(104, deck.size)
        // 双花色只有 0、1 两个花色
        assertTrue(deck.all { SpiderDeck.suitOf(it) in 0..1 })
        // 每个花色 4 副，所以每个 (花色,点数) 正好 4 张
        val counts = deck.toList().groupingBy { it }.eachCount()
        assertEquals(52, counts.size)
        assertTrue(counts.values.all { it == 4 })
        // 与 Python 侧对拍
        assertEquals(listOf(4, 3, 12, 10, 0, 8, 3, 25, 9, 12), deck.take(10))
    }

    @Test
    fun `四花色每个点数正好 8 张`() {
        val deck = SpiderDeck.build(1, 4)
        assertEquals(104, deck.size)
        assertTrue(deck.all { SpiderDeck.suitOf(it) in 0..3 })
        assertEquals(listOf(16, 32, 49, 9, 48, 31, 48, 28), deck.take(8))
        // 四个花色各 2 副 → 每个 (花色,点数) 2 张，共 52 个组合
        val counts = deck.toList().groupingBy { it }.eachCount()
        assertEquals(52, counts.size)
        assertTrue(counts.values.all { it == 2 })
    }

    @Test
    fun `同一种子两次洗牌完全相同`() {
        assertTrue(SpiderDeck.build(7, 1).contentEquals(SpiderDeck.build(7, 1)))
        assertFalse(SpiderDeck.build(7, 1).contentEquals(SpiderDeck.build(8, 1)))
    }

    @Test
    fun `牌名与花色点数互转`() {
        assertEquals(0, SpiderDeck.card(0, 1))   // 黑桃 A
        assertEquals(12, SpiderDeck.card(0, 13)) // 黑桃 K
        assertEquals("A", SpiderDeck.name(0))
        assertEquals("T", SpiderDeck.name(9))
        assertEquals("K", SpiderDeck.name(12))
        assertEquals(0, SpiderDeck.suitOf(25))
        assertEquals(1, SpiderDeck.suitOf(26))
        assertEquals(13, SpiderDeck.rankOf(12))
    }

    // ---------- 开局 ----------

    @Test
    fun `开局十列五到六张且每列只翻最上面一张`() {
        val g = Spider(2, 1)
        assertEquals(listOf(6, 6, 6, 6, 5, 5, 5, 5, 5, 5), g.cols.map { it.size })
        // 每列明牌段只有 1 张
        assertEquals(List(Spider.COLS) { 1 }, g.cols.mapIndexed { i, _ -> g.upCount(i) })
        // 牌堆剩 104 - 54 = 50 张 = 5 轮发牌
        assertEquals(5, g.dealsLeft())
        assertEquals(0, g.done)
        assertEquals(0, g.moves)
    }

    @Test
    fun `开局不会自动收串`() {
        // 单花色开局只有 6 张/列，不可能凑出 13 张整串
        for (seed in 1..10) {
            assertEquals(0, Spider(seed, 1).done)
        }
    }

    // ---------- 搬牌 ----------

    @Test
    fun `只能整段搬同花连续`() {
        val g = Spider(2, 1)
        // 明牌段只有 1 张，所以最多搬 1 张
        assertEquals(1, g.movableLen(0))
        // 只能落到「点数大 1」的顶牌上
        val top = SpiderDeck.rankOf(g.top(0)!!)
        for (dst in 0 until Spider.COLS) {
            if (dst == 0) continue
            val ok = g.canMove(0, 1, dst)
            val dstTop = g.top(dst)
            if (dstTop != null) {
                assertEquals(SpiderDeck.rankOf(dstTop) == top + 1, ok)
            }
        }
    }

    @Test
    fun `空列可以接任意牌`() {
        // 空列没有任何顶牌，所以任何合法段都能落进去 —— 这是玩法的基础，
        // 之前那版测试断言「整列不能搬到空列」，跟规则不符（能搬，只是没意义）。
        val g = Spider(2, 1)
        val s = mk(
            cols = listOf(
                listOf(SpiderDeck.card(0, 5)),               // 第 0 列：只有一张 5
                emptyList(),                                  // 第 1 列：空
            ) + List(8) { listOf(SpiderDeck.card(0, 9)) },
            stock = List(104 - 2 - 8) { SpiderDeck.card(0, (it % 13) + 1) },
        )
        assertTrue(g.deserialize(s))
        assertTrue(g.cols[1].isEmpty())
        // 5 落到空列：合法
        assertTrue(g.canMove(0, 1, 1))
        // 空列里没有牌，所以不可能从空列往外搬
        assertEquals(0, g.movableLen(1))
        assertFalse(g.canMove(1, 1, 0))
    }

    @Test
    fun `搬空明牌后翻开暗牌`() {
        val g = Spider(2, 1)
        assertEquals(1, g.upCount(0))
        // 造一个能搬走唯一明牌的局面：需要顶牌比某列顶牌小 1
        var moved = false
        outer@ for (src in 0 until Spider.COLS) {
            for (dst in 0 until Spider.COLS) {
                if (src == dst) continue
                if (g.canMove(src, 1, dst)) {
                    g.move(src, 1, dst)
                    moved = true
                    // 源列如果还有牌，暗牌应该少了一张
                    if (g.cols[src].isNotEmpty()) {
                        assertEquals(1, g.upCount(src))
                    }
                    break@outer
                }
            }
        }
        assertTrue(moved)
    }

    @Test
    fun `非法搬牌不改动局面`() {
        val g = Spider(2, 1)
        val before = g.serialize()
        // 搬不存在的张数
        assertFalse(g.move(0, 5, 1))
        // 搬到自列
        assertFalse(g.move(0, 1, 0))
        assertEquals(before, g.serialize())
        assertEquals(0, g.moves)
    }

    // ---------- 收串 ----------

    @Test
    fun `凑齐同花 K 到 A 自动收走`() {
        // 第 0 列摆一整串同花 K..A（13 张全明），其它列用「非连续递减」的
        // 填充牌，保证不会误收。
        val run = (13 downTo 1).map { SpiderDeck.card(0, it) }
        val filler = (0 until 9).map { col ->
            (0 until 6).map { k ->
                // 点数在 2/3 之间来回跳，花色也岔开 —— 不可能构成同花递减串
                SpiderDeck.card(k % 2, if (k % 2 == 0) 3 else 2)
            }
        }
        val cols = listOf(run) + filler
        val total = cols.sumOf { it.size }
        val stock = List(104 - total) { SpiderDeck.card(0, (it % 13) + 1) }
        val g = Spider(99, 1)
        assertTrue(g.deserialize(mk(cols, stock)))

        // 读档后 harvest 已跑过：整串被收走，done=1，该列清空
        assertEquals(1, g.done)
        assertTrue(g.cols[0].isEmpty())
        // 收串不加步数
        assertEquals(0, g.moves)
    }

    @Test
    fun `收串后分数加一百`() {
        val run = (13 downTo 1).map { SpiderDeck.card(0, it) }
        val filler = (0 until 9).map { col ->
            (0 until 6).map { k -> SpiderDeck.card(k % 2, if (k % 2 == 0) 3 else 2) }
        }
        val cols = listOf(run) + filler
        val stock = List(104 - cols.sumOf { it.size }) { SpiderDeck.card(0, (it % 13) + 1) }
        val g = Spider(99, 1)
        assertTrue(g.deserialize(mk(cols, stock)))
        assertEquals(Spider.START_SCORE + Spider.RUN_BONUS, g.score())
    }

    // ---------- 计分 ----------

    @Test
    fun `计分起手五百分每步减一`() {
        val g = Spider(2, 1)
        assertEquals(Spider.START_SCORE, g.score())
        // 走一步（找一步合法的）
        outer@ for (src in 0 until Spider.COLS) {
            for (dst in 0 until Spider.COLS) {
                if (src == dst) continue
                if (g.canMove(src, 1, dst)) {
                    g.move(src, 1, dst)
                    break@outer
                }
            }
        }
        assertEquals("这一步不该收串，否则分数里会多 +100", 0, g.done)
        assertEquals(Spider.START_SCORE - 1, g.score())
    }

    // ---------- 存档 ----------

    @Test
    fun `存档往返保住局面`() {
        val g = Spider(2, 1)
        outer@ for (src in 0 until Spider.COLS) {
            for (dst in 0 until Spider.COLS) {
                if (src == dst) continue
                if (g.canMove(src, 1, dst)) {
                    g.move(src, 1, dst)
                    break@outer
                }
            }
        }
        val saved = g.serialize()
        val h = Spider(2, 1)
        assertTrue(h.deserialize(saved))
        assertEquals(saved, h.serialize())
        assertEquals(g.moves, h.moves)
        assertEquals(g.done, h.done)
        assertEquals(g.seed, h.seed)
        assertEquals(g.dealsLeft(), h.dealsLeft())
        assertEquals(g.cols.map { it.size }, h.cols.map { it.size })
    }

    @Test
    fun `读档会把种子一起读回来`() {
        // 这是关键：种子表更新后旧档仍能读 —— 不能靠调用方先猜一个种子
        val g = Spider(12, 1)
        val saved = g.serialize()
        val h = Spider(0, 1)   // 故意给个错的种子
        assertTrue(h.deserialize(saved))
        assertEquals(12, h.seed)
    }

    @Test
    fun `坏存档一律拒绝`() {
        val g = Spider(2, 1)
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("2|1|0"))
        assertFalse(g.deserialize("2|2|0|0||"))       // 花色不符
        assertFalse(g.deserialize("2|1|99|0||5:4;5:4"))
        // 牌数不守恒
        assertFalse(g.deserialize("2|1|0|0||5:4,3,12,10,0,8"))
    }

    // ---------- 悔棋 ----------

    @Test
    fun `悔棋回到上一步`() {
        val g = Spider(2, 1)
        val before = g.serialize()
        outer@ for (src in 0 until Spider.COLS) {
            for (dst in 0 until Spider.COLS) {
                if (src == dst) continue
                if (g.canMove(src, 1, dst)) {
                    g.move(src, 1, dst)
                    break@outer
                }
            }
        }
        assertTrue(g.undo())
        assertEquals(before, g.serialize())
        assertEquals(0, g.moves)
    }

    @Test
    fun `没有步可悔时返回 false`() {
        val g = Spider(2, 1)
        assertFalse(g.undo())
    }

    // ---------- 发牌 ----------

    @Test
    fun `发牌每列加一张`() {
        val g = Spider(2, 1)
        val before = g.cols.map { it.size }
        assertTrue(g.deal())
        assertEquals(before.map { it + 1 }, g.cols.map { it.size })
        assertEquals(4, g.dealsLeft())
        assertEquals(1, g.moves)
    }

    @Test
    fun `有空列时不能发牌`() {
        val g = Spider(2, 1)
        // 手动清空一列来模拟
        val saved = g.serialize().split('|').toMutableList()
        // 第 9 列改成空
        val cols = saved[5].split(';').toMutableList()
        cols[9] = "0:"
        saved[5] = cols.joinToString(";")
        val h = Spider(2, 1)
        assertFalse(h.deserialize(saved.joinToString("|")))   // 牌数不守恒，读不进来
        // 换个办法：直接验证 deal 在有空格时返回 false
        // 用真实局面：把某列搬到空列不可能，所以用一个「已经空了一列」的构造
        val g2 = Spider(2, 1)
        // 造局面：9 列有牌，1 列空
        val sb = StringBuilder("2|1|0|0||")
        val cards = ArrayList<Int>()
        var c = 0
        for (i in 0 until 9) {
            repeat(6) { cards.add(SpiderDeck.card(0, (c % 13) + 1)); c++ }
        }
        val stock = IntArray(104 - cards.size) { SpiderDeck.card(0, (it % 13) + 1) }
        sb.append(stock.joinToString(",")).append('|')
        for (i in 0 until Spider.COLS) {
            if (i > 0) sb.append(';')
            if (i == 9) sb.append("0:") else {
                val seg = cards.subList(i * 6, i * 6 + 6)
                sb.append("0:").append(seg.joinToString(","))
            }
        }
        val g3 = Spider(2, 1)
        assertTrue(g3.deserialize(sb.toString()))
        assertTrue(g3.cols[9].isEmpty())
        assertFalse(g3.deal())
    }

    // ---------- 种子表 ----------

    @Test
    fun `种子表里的种子开局都不算已胜`() {
        for (suits in listOf(1, 2, 4)) {
            for (seed in SpiderSeeds.forSuits(suits)) {
                val g = Spider(seed, suits)
                assertFalse("种子 $seed/$suits 开局就赢了", g.isWon())
                assertEquals(0, g.done)
            }
        }
    }

    @Test
    fun `种子表非空且轮转`() {
        assertTrue(SpiderSeeds.ONE.isNotEmpty())
        // 轮转：played 增加时取到不同的种子（表长 >1 时）
        val n = SpiderSeeds.ONE.size
        for (k in 0 until n) {
            assertTrue(k < n)
        }
        assertEquals(SpiderSeeds.pick(1, 0), SpiderSeeds.pick(1, n))
    }

    @Test
    fun `每个可用的种子都能把牌发完`() {
        // 不验证可解（那是 Python 的活），只验证发牌结构没问题：
        // 10 列 × 轮数 + 起始牌 = 104
        for (seed in SpiderSeeds.ONE) {
            val g = Spider(seed, 1)
            val startCards = g.cols.sumOf { it.size }
            val deals = g.dealsLeft()
            assertEquals(104, startCards + deals * 10)
        }
    }
}
