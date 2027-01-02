package com.qr2017.game

import com.qr2017.game.core.NumberLabel
import com.qr2017.game.mergefall.MergeFall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「爱合成」规则层测试。
 *
 * 断言写的是**玩家看到的东西**：3 个 2 合出 8、做出 32 之后盘上不再有 2、
 * 满盘但还能合就不算结束。这些都不是从实现反推的，是从玩法反推的。
 *
 * ## 盘面方向（和实现同一套坐标）
 *
 * 每列 5 格，第 0 行是**最上面**。列里的数字贴着顶部连成一段，空位沉到下面；
 * 新数字从下面推进来，整列往上顶，满 5 格再推就把第 0 行那颗挤掉。
 * 合并之后整列继续往顶部靠拢，所以空位永远在最下面。
 */
class MergeFallTest {

    /** 用固定发牌：前两个是开局候补，之后每落一手取一个。 */
    private fun game(vararg script: Long) = MergeFall(scripted = ArrayDeque(script.toList()))

    /**
     * 摆一个盘面。`cols` 里每列是**从上往下**的值，省略的算空格。
     *
     * `script` 给后续补发用 —— 候补是"用掉一个立刻补一个"，
     * 不钉死的话第二条断言就要看随机数，测试会时红时绿。
     */
    private fun boardOf(
        vararg cols: List<Long>,
        cand: Pair<Long, Long> = 2L to 2L,
        maxEver: Long = 0,
        minTile: Long = 2,
        score: Long = 0,
        script: List<Long>? = null
    ): MergeFall {
        val g = MergeFall()
        val sb = StringBuilder("MF2")
        sb.append("|9|5")
        sb.append('|').append(score).append('|').append(maxEver).append('|').append(minTile)
        sb.append("|0|").append(cand.first).append(',').append(cand.second).append('|')
        for (c in 0 until 9) {
            if (c > 0) sb.append('/')
            sb.append((cols.getOrNull(c) ?: emptyList()).filter { it > 0 }.joinToString(","))
        }
        assertTrue("测试盘面本身要能读回来", g.deserialize(sb.toString()))
        // 脚本要在读档**之后**灌：构造函数里开局那一次会把头两个值吃掉
        if (script != null) g.useScript(*script.toLongArray())
        return g
    }

    private fun column(g: MergeFall, c: Int) = (0 until g.rows).map { g.at(c, it) }

    // ==================== 数字缩写 ====================

    @Test
    fun `2048 显示成 2K`() {
        assertEquals("2K", NumberLabel.short(2048))
        assertEquals("1K", NumberLabel.short(1024))
        assertEquals("1.5K", NumberLabel.short(1536))
        assertEquals("1M", NumberLabel.short(1024L * 1024))
        assertEquals("2M", NumberLabel.short(2048L * 1024))
        assertEquals("512", NumberLabel.short(512))
        assertEquals("0", NumberLabel.short(0))
    }

    // ==================== 合并公式 ====================

    @Test
    fun `合并公式是 n 个相同数变成 2 的 n-1 次方倍`() {
        assertEquals(4L, MergeFall.grow(2, 2))
        // 用户举的例子：3 个 2 直接合成 8
        assertEquals(8L, MergeFall.grow(2, 3))
        assertEquals(16L, MergeFall.grow(2, 4))
        assertEquals(64L, MergeFall.grow(16, 3))
    }

    @Test
    fun `合并不会溢出成负数`() {
        // 超大数再合几个 Long 会溢成负数 —— 负分会让分数排序彻底乱掉
        assertTrue(MergeFall.grow(1L shl 60, 4) > 0)
    }

    // ==================== 推入与挤顶 ====================

    @Test
    fun `数字从下面推进来 满 5 格后最上面那颗被挤掉`() {
        val g = boardOf(listOf(2, 4, 8, 16, 32), cand = 64L to 64L)
        g.place(0)
        // 整列往上顶一格，新的 64 落在最下面，最早的 2 掉出去
        assertEquals(listOf(4L, 8L, 16L, 32L, 64L), column(g, 0))
    }

    @Test
    fun `空列推入落在顶部 空位沉在下面`() {
        val g = game(8, 8, 8)
        g.place(3)
        // 「从下面推上来」+「空位沉到最底部」两条合起来就是这个结果：
        // 整列往顶部靠拢，所以第一颗在最上面一行
        assertEquals(8L, g.at(3, 0))
        assertEquals(MergeFall.EMPTY, g.at(3, 4))
    }

    // ==================== 合并 ====================

    @Test
    fun `两个相同的数合起来`() {
        val g = game(2, 2, 2, 2)
        g.place(4)
        assertEquals(2L, g.at(4, 0))
        g.place(4)
        assertEquals(4L, g.at(4, 0))
        assertEquals(4L, g.score)
    }

    @Test
    fun `三个相同的数一次合出 8 不是先合 4 再合 4`() {
        // 用户明确说的：「3 个 2 会直接合成 8」
        val g = boardOf(listOf(2, 2, 2), cand = 64L to 64L)
        g.place(8)
        assertEquals(8L, g.score)
        val left = (0 until 9).flatMap { c -> column(g, c) }.filter { it > 0 }
        assertEquals(listOf(8L, 64L), left.sorted())
    }

    @Test
    fun `连锁合并且新数继续和邻居合`() {
        // 2 2 4 + 推入 4 → 两个 4 合 8，剩下两个 2 再合 4
        val g = boardOf(listOf(2, 2, 4), cand = 4L to 4L, maxEver = 4)
        g.place(0)
        // 8（落点合出来的）+ 4（两个 2 收尾合出来的）
        assertEquals(12L, g.score)
        assertEquals(listOf(4L, 8L, 0L, 0L, 0L), column(g, 0))
    }

    @Test
    fun `合出来的数留在落点那一格`() {
        // 先垫一颗 4，再连推两个 8：合出来的 16 应该留在 4 的**下面**，
        // 而不是跳到上面去 —— 「留着落点那格」就是这么体现的
        val g = boardOf(
            emptyList(), emptyList(), listOf(4L),   // 4 摆在第 2 列
            cand = 8L to 8L, script = listOf(8L)
        )
        g.place(2)
        g.place(2)
        assertEquals(4L, g.at(2, 0))
        assertEquals(16L, g.at(2, 1))
    }

    // ==================== 重排 ====================

    @Test
    fun `合并后的空洞沉到下面 数字贴着顶部`() {
        val g = boardOf(listOf(2, 2, 8), cand = 64L to 64L)
        g.place(0)
        // 两个 2 合成 4，剩下的往上贴：4、8、64 占满上面三格
        assertEquals(listOf(4L, 8L, 64L, 0L, 0L), column(g, 0))
    }

    // ==================== 淘汰 ====================

    @Test
    fun `最大数涨到 8 倍就抬一档最小数`() {
        // 做出 32 → 32/8 = 4 → 候补最小出 4
        val g = boardOf(listOf(16), cand = 16L to 16L)
        g.place(0)
        assertEquals(32L, g.maxEver)
        assertEquals(4L, g.minTile)
    }

    @Test
    fun `抬档时盘上更小的数被清掉`() {
        val g = boardOf(listOf(2, 16), listOf(2), cand = 16L to 16L)
        g.place(0)
        assertEquals(4L, g.minTile)
        val all = (0 until 9).flatMap { c -> column(g, c) }.filter { it > 0 }
        assertFalse("淘汰之后不该还有 2：$all", all.any { it == 2L })
    }

    @Test
    fun `最大数没到 8 倍不抬档`() {
        val g = boardOf(listOf(4), cand = 4L to 4L)
        g.place(0)
        assertEquals(8L, g.maxEver)
        // 8/8 = 1，取到 2 的幂再夹到下限 2，所以还是不抬
        assertEquals(2L, g.minTile)
    }

    // ==================== 结束 ====================

    @Test
    fun `满盘但还能合就不算结束`() {
        val g = boardOf(
            listOf(2, 2, 2, 2, 2), listOf(4, 8, 16, 32, 64),
            listOf(2, 2, 2, 2, 2), listOf(4, 8, 16, 32, 64),
            listOf(2, 2, 2, 2, 2), listOf(4, 8, 16, 32, 64),
            listOf(2, 2, 2, 2, 2), listOf(4, 8, 16, 32, 64),
            listOf(2, 2, 2, 2, 2),
            cand = 8L to 8L
        )
        assertFalse("满盘但盘上有相邻同值，不该判死", g.over)
    }

    @Test
    fun `满盘且两个候补放哪都没得合才算结束`() {
        // 奇偶列错开一档，竖着递增 —— 45 格没有任何相邻同值，
        // 候补 2 和 4 推进去也立刻被顶掉，合不出东西
        val even = listOf(2L, 4L, 8L, 16L, 32L)
        val odd = listOf(512L, 1024L, 2048L, 4096L, 8192L)
        val g = boardOf(
            even, odd, even, odd, even, odd, even, odd, even,
            // 候补不能比淘汰线还小 —— 真实局面不会出现，这里也别摆出来
            cand = 1024L to 2048L, maxEver = 8192, minTile = 1024
        )
        assertEquals(45, (0 until 9).sumOf { c -> column(g, c).count { it > 0 } })
        assertTrue("满盘 + 没得合，应该判死", g.over)
    }

    @Test
    fun `没满盘永远不算结束`() {
        val g = boardOf(listOf(2), cand = 2L to 2L)
        assertFalse(g.over)
    }

    // ==================== 存档 ====================

    @Test
    fun `存档读回来盘面分数候补都一样`() {
        val g = game(4, 8, 16, 32, 64)
        g.place(0)
        g.place(1)
        g.place(0)

        val h = MergeFall()
        assertTrue(h.deserialize(g.serialize()))
        assertEquals(g.score, h.score)
        assertEquals(g.maxEver, h.maxEver)
        assertEquals(g.minTile, h.minTile)
        assertEquals(g.candidate(0), h.candidate(0))
        assertEquals(g.candidate(1), h.candidate(1))
        for (c in 0 until 9) assertEquals(column(g, c), column(h, c))
    }

    @Test
    fun `空列和中间空档能原样读回来`() {
        // 全空列（`//`）和只占顶部两格，这两种最容易在读档时错位
        val g = boardOf(listOf(8), emptyList(), listOf(16, 32), cand = 2L to 2L)
        val h = MergeFall()
        assertTrue(h.deserialize(g.serialize()))
        assertEquals(listOf(8L, 0L, 0L, 0L, 0L), column(h, 0))
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L), column(h, 1))
        assertEquals(listOf(16L, 32L, 0L, 0L, 0L), column(h, 2))
    }

    @Test
    fun `坏存档不认 由上层开新局`() {
        for (bad in listOf(
            "", "garbage", "MF1|9|5|0|0|2|0|2,2|",
            "MF2|8|5|0|0|2|0|2,2|",   // 列数对不上
            "MF2|9|5|-1|0|2|0|2,2|",   // 负分
            "MF2|9|5|0|0|2|0|2,0|"     // 候补为 0
        )) {
            assertFalse("坏存档不该被接受：$bad", MergeFall().deserialize(bad))
        }
    }

    @Test
    fun `读档后能接着落子`() {
        val g = boardOf(listOf(8), cand = 8L to 8L)
        val h = MergeFall()
        assertTrue(h.deserialize(g.serialize()))
        h.place(0)
        assertEquals(16L, h.score)
    }
}
