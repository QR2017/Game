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
 * 满盘还能合就不算结束。这些都不是从实现反推的，是从玩法反推的。
 *
 * ## 盘面方向（和实现同一套坐标）
 *
 * **5 列 × 9 行**，`g[列][行]`，第 0 行是**最上面**，第 8 行是最下面。
 *
 * 数字**贴着顶部堆叠，空位沉在下面**：新数字接在栈尾，整列往上顶一格；
 * 推满 9 格再推，最上面那颗（最早的）被挤掉。合并后的空洞也往上收，
 * 这就是用户说的「下面的上移」。
 *
 * ⚠ 这个方向被改反过一次（0.2.64 改成"贴底"），玩家立刻报
 * 「也没有位移到最上面」—— 数字全积在下面，跟这游戏该有的样子完全不同。
 * 所以测试里每一条位置断言都同时在钉这个方向。
 *
 * ## 摆盘面的两个坑（都踩过）
 *
 * 1. `boardOf` 的每个列表是**从上往下**写的，省略的算空格。
 * 2. 连通是**全方向**的：旁边一列摆了个同值，它会和落点那列连成一片一起合掉。
 *    断言差得莫名其妙时，先看旁边几列有没有多摆。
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
        hammers: Int = 0,
        script: List<Long>? = null
    ): MergeFall {
        val g = MergeFall()
        val sb = StringBuilder("MF3")
        sb.append("|5|9")
        sb.append('|').append(score).append('|').append(maxEver).append('|').append(minTile)
        sb.append('|').append(hammers)
        sb.append("|0|").append(cand.first).append(',').append(cand.second).append('|')
        for (c in 0 until 5) {
            if (c > 0) sb.append('/')
            sb.append((cols.getOrNull(c) ?: emptyList()).filter { it > 0 }.joinToString(","))
        }
        assertTrue("测试盘面本身要能读回来", g.deserialize(sb.toString()))
        // 脚本要在读档**之后**灌：构造函数里开局那一次会把头两个值吃掉
        if (script != null) g.useScript(*script.toLongArray())
        return g
    }

    private fun column(g: MergeFall, c: Int) = (0 until g.rows).map { g.at(c, it) }

    private fun occupied(g: MergeFall) =
        (0 until g.cols).flatMap { c -> column(g, c) }.filter { it > 0 }

    /** 9 个 0，开头填上给定值。写断言时比一堆 0 好读。 */
    private fun top(vararg vals: Long): List<Long> {
        val a = MutableList(9) { 0L }
        for ((i, v) in vals.withIndex()) a[i] = v
        return a
    }

    // ==================== 尺寸 ====================

    @Test
    fun `棋盘是 5 列 9 行`() {
        val g = MergeFall()
        assertEquals(5, g.cols)
        assertEquals(9, g.rows)
        assertEquals(45, g.cols * g.rows)
    }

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

    // ==================== 候补发牌 ====================

    @Test
    fun `开局候补只有 2 和 4`() {
        // 用户 2027-01-02：「刚开始时只有 2 和 4」。
        // 以前会一上来就给到 16，四个档位一起出。
        val g = MergeFall(5, 9, kotlin.random.Random(3))
        val allowed = setOf(2L, 4L)
        repeat(200) {
            g.reset()
            assertTrue("开局候补出了 ${g.candidate(0)}", g.candidate(0) in allowed)
            assertTrue("开局候补出了 ${g.candidate(1)}", g.candidate(1) in allowed)
        }
    }

    @Test
    fun `档位随最大数一档一档增加 最多 6 档`() {
        // 「后面慢慢增加候选数量」+「最多 6 档」。
        // 用 tierValues() 精确断言，不靠“多抽几次看出现哪些值”那种间接算法。
        fun tierSizes(minTile: Long, maxEver: Long) =
            boardOf(cand = 2L to 2L, maxEver = maxEver, minTile = minTile).tierValues()

        assertEquals("开局就 2 档：2/4", listOf(2L, 4L), tierSizes(2, 0))
        assertEquals("最大 1024 时档位没长出来", listOf(2L, 4L), tierSizes(2, 1024))
        assertEquals("最大 4096 → 4 档", listOf(2L, 4L, 8L, 16L), tierSizes(2, 4096))
        assertEquals("最大 16384 → 6 档（封顶）", listOf(2L, 4L, 8L, 16L, 32L, 64L), tierSizes(2, 16384))
        assertEquals("最大再大也只 6 档", 6, tierSizes(2, 1L shl 40).size)
    }

    @Test
    fun `候补顶档比最大数小 8 档 也就是小 256 倍`() {
        // 用户 2027-01-02：「候补区的最大数字比已合成最大数字小 256 倍，也就是小 8 档」。
        // 稳态（minTile 已经跟上 maxEver/8192）时，顶档正好 = maxEver/256。
        for (maxEver in listOf(32768L, 65536L, 131072L, 524288L, 1048576L)) {
            val minTile = maxEver / 8192
            val top = boardOf(cand = 2L to 2L, maxEver = maxEver, minTile = minTile)
                .tierValues().last()
            assertEquals("最大 $maxEver 的顶档不对", maxEver / 256, top)
        }
        // 而且顶档不会超过上限 —— 只对**可能出现的状态**断言：
        // minTile 由 maxEver 决定（= maxEver/8192，下限 2），不存在 minTile 追过头的情况。
        for (maxEver in listOf(1024L, 8192L, 65536L, 524288L)) {
            val minTile = maxOf(2L, maxEver / 8192)
            val top = boardOf(cand = 2L to 2L, maxEver = maxEver, minTile = minTile)
                .tierValues().last()
            assertTrue(
                "maxEver=$maxEver 时顶档 $top 超过了 ${maxEver / 256}",
                top <= maxOf(4L, maxEver / 256)
            )
        }
    }

    @Test
    fun `候补按顺序出牌 落的永远是队首那颗`() {
        // 用户 2027-01-02 明确：像俄罗斯方块一样系统按顺序发，不能自己挑。
        // 盘上先垫一颗 8，候补排队（8, 16）：落的那颗必须是 8（8+8=16）。
        val g = boardOf(listOf(8), cand = 8L to 16L, script = listOf(32L))
        assertEquals("队首是 8", 8L, g.candidate(0))
        assertEquals("后面是 16", 16L, g.candidate(1))

        g.place(0)
        assertEquals("落的应该是队首那颗 8", 16L, g.score)
        assertEquals(top(16L), column(g, 0))
        // 队列左移：原来的第二个变成队首，末尾补一颗新的（脚本给的 32）
        assertEquals("队首变成 16", 16L, g.candidate(0))
        assertEquals("末尾补了 32", 32L, g.candidate(1))
    }

    @Test
    fun `候补队列左移后不会重复发同一颗`() {
        val g = boardOf(emptyList(), cand = 2L to 4L, script = listOf(8L, 16L))
        g.place(0)
        assertEquals(4L, g.candidate(0))
        assertEquals(8L, g.candidate(1))
        g.place(1)
        assertEquals(8L, g.candidate(0))
        assertEquals(16L, g.candidate(1))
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
        assertTrue(MergeFall.grow(1L shl 60, 4) > 0)
    }

    // ==================== 重力方向（回归点） ====================

    @Test
    fun `空列推入落在最上面一行`() {
        // 「也没有位移到最上面」就是这么来的：0.2.64 把重力改成了贴底，
        // 推进来的数字积在屏幕最下面，上面一片空 —— 看着跟没动一样。
        val g = game(8, 8, 8)
        g.place(3)
        assertEquals(top(8L), column(g, 3))
    }

    @Test
    fun `数字从下面推进来 满 9 格后最上面那颗被挤掉`() {
        val g = boardOf(
            listOf(2, 4, 8, 16, 32, 64, 128, 256, 512),
            cand = 1024L to 1024L
        )
        g.place(0)
        // 整列往上顶一格，新的 1024 接在栈尾，最早的 2 被挤出去
        assertEquals(
            listOf(4L, 8L, 16L, 32L, 64L, 128L, 256L, 512L, 1024L),
            column(g, 0)
        )
    }

    // ==================== 合并 ====================

    @Test
    fun `两个相同的数合起来`() {
        val g = game(2, 2, 2, 2)
        g.place(4)
        assertEquals(top(2L), column(g, 4))
        g.place(4)
        assertEquals(top(4L), column(g, 4))
        assertEquals(4L, g.score)
    }

    @Test
    fun `三个相同的数一次合出 8 不是先合 4 再合 4`() {
        // 用户明确说的：「3 个 2 会直接合成 8」
        val g = boardOf(listOf(2, 2), cand = 2L to 2L)
        g.place(0)
        assertEquals(8L, g.score)
        assertEquals(top(8L), column(g, 0))
        assertEquals(listOf(8L), occupied(g))
    }

    @Test
    fun `连锁只从落点出发 远处的同值不会被顺手合掉`() {
        // 早期版本「落点没得合就扫全盘找一对」，于是往第 0 列丢一颗，
        // 别的列上两个 2 自己合成了 4 —— 玩家根本没碰它们，
        // 看到的就是「小数字莫名其妙没了」。
        val g = boardOf(listOf(4), listOf(2, 2), cand = 4L to 4L, maxEver = 4)
        g.place(0)
        assertEquals("只合了落点那一组 4+4", 8L, g.score)
        assertEquals(top(8L), column(g, 0))
        assertEquals("第 1 列原封不动", top(2L, 2L), column(g, 1))
    }

    @Test
    fun `连续合成 合出来的数和上面同值就接着合`() {
        // 用户报的「没有连续合成」：合出 8 之后上面正好有一颗 8，
        // 但中间隔着空洞、上下不相邻，于是永远不再合。
        // 现在每合一次就收拢一次，8 掉到第 0 行，和上面的 8 挨着 → 16。
        //
        // 盘面（第 0 列，从上往下）：32, 8, 8；推入一颗 8。
        val g = boardOf(listOf(32, 8, 8), cand = 8L to 8L, maxEver = 32)
        g.place(0)
        assertEquals("8+8+8 先合 32，再和上面的 32 合 64", top(64L), column(g, 0))
        assertEquals("32 + 64", 96L, g.score)
    }

    @Test
    fun `合出来的新数和邻居相等时继续连锁`() {
        // 三颗 4 + 推入一颗 4 = 一组 4 颗 → 4 * 2^3 = 32，一次到底
        val g = boardOf(listOf(4, 4, 4), cand = 4L to 4L, maxEver = 4)
        g.place(0)
        assertEquals(32L, g.score)
        assertEquals(top(32L), column(g, 0))
    }

    @Test
    fun `合出来的数留在落点那一格`() {
        // 先垫一颗 4，再连推两个 8：合出来的 16 应该留在落点（最下面），
        // 4 被收拢到它上面一格 —— 这就是「留在落点那格」
        val g = boardOf(
            emptyList(), emptyList(), listOf(4L),   // 4 摆在第 2 列
            cand = 8L to 8L, script = listOf(8L)
        )
        g.place(2)
        g.place(2)
        assertEquals(top(4L, 16L), column(g, 2))
        assertEquals(16L, g.score)
    }

    // ==================== 重排 ====================

    @Test
    fun `合并后的空洞往下收 数字贴着顶部`() {
        val g = boardOf(listOf(2, 2), cand = 2L to 2L)
        g.place(0)
        assertEquals(top(8L), column(g, 0))
    }

    // ==================== 淘汰 ====================

    @Test
    fun `最大数涨到最小数的 8192 倍就抬一档`() {
        // 档位口径用户 2027-01-02 定了：候补顶档 = 最大数/256，共 6 档
        // → 底档 = 最大数/256/2^5 = 最大数/8192。
        // 所以做出 32768 时（32768/8192 = 4）才抬到 4。
        val g = boardOf(listOf(16384), cand = 16384L to 16384L, maxEver = 16384)
        g.place(0)
        assertEquals(32768L, g.maxEver)
        assertEquals(4L, g.minTile)
    }

    @Test
    fun `抬档时盘上更小的数被清掉`() {
        val g = boardOf(listOf(2, 16384), cand = 16384L to 16384L, maxEver = 16384)
        g.place(0)
        assertEquals(4L, g.minTile)
        assertFalse("淘汰之后不该还有 2：${occupied(g)}", occupied(g).any { it == 2L })
    }

    @Test
    fun `一手棋最多抬一档 不会连环清光小数字`() {
        // 早期版本一次多合把 maxEver 直接顶高好几档，同一步里 minTile 连抬
        // 2→4→8→16，盘上小数字一次性被清空 —— 玩家反馈「明显小数字也没了」。
        //
        // 这里 maxEver 从 16384 跳到 32768，按公式该抬到 4；只允许抬一档 → 4。
        // 再往上走（比如一手直接合到 131072）也只是 2 → 4。
        val g = boardOf(
            listOf(16384), listOf(2), cand = 16384L to 16384L, maxEver = 16384
        )
        g.place(0)
        assertEquals(32768L, g.maxEver)
        assertEquals("一手只抬一档：2 → 4", 4L, g.minTile)
        assertFalse(occupied(g).any { it == 2L })
    }

    @Test
    fun `最大数没到最小数的 8192 倍不抬档`() {
        val g = boardOf(listOf(16), cand = 16L to 16L)
        g.place(0)
        assertEquals(32L, g.maxEver)
        // 32/8192 = 0，取到 2 的幂再夹到下限 2，所以还是不抬
        assertEquals(2L, g.minTile)
    }

    // ==================== 结束 ====================

    @Test
    fun `满盘但还能合就不算结束`() {
        // 满盘时推入接在栈尾（第 8 行），所以「还能合」必须是**每一列最下面那颗**
        // 与左右邻居同值 —— 贴顶排法下，新数字只挨着本列最下面那颗和左右两列最下面那颗。
        val g = boardOf(
            listOf(4L, 8L, 16L, 32L, 64L, 128L, 256L, 512L, 2L),
            listOf(8L, 16L, 32L, 64L, 128L, 256L, 512L, 1024L, 4096L),
            listOf(16L, 32L, 64L, 128L, 256L, 512L, 1024L, 2048L, 8192L),
            listOf(32L, 64L, 128L, 256L, 512L, 1024L, 2048L, 4096L, 16384L),
            listOf(64L, 128L, 256L, 512L, 1024L, 2048L, 4096L, 8192L, 32768L),
            cand = 2L to 2L, maxEver = 32768
        )
        assertEquals(45, occupied(g).size)
        assertFalse("底行有 2，推进一颗 2 就能合，不该判死", g.over)
    }

    @Test
    fun `满盘且两个候补放哪都没得合才算结束`() {
        val dead = deadBoard()
        assertEquals(45, occupied(dead).size)
        assertTrue("满盘 + 没得合，应该判死", dead.over)
    }

    /**
     * 一个已验证的死局盘面：45 格全满、没有任何可合的组合。
     *
     * 构造办法：45 个值**两两不同**（2^1 .. 2^45），那样不可能有任何两组相同，
     * 候选 2/4 推进去只会落在第 8 行，与左右邻居也不同值。
     *
     * ⚠ 以前这里用的是「每列递增、底行两两不同」的盘面 —— 那盘面其实是活的：
     * 推入会把整列往上顶一格，上面就可能有同值被顶到相邻行。加入全盘清扫后
     * 那些盘面立刻合出了一大片，测试当场抗议。真死局必须从根本上无同值。
     */
    private fun deadBoard(hammers: Int = 0) = boardOf(
        (0 until 9).map { 1L shl (it + 1) },
        (0 until 9).map { 1L shl (it + 10) },
        (0 until 9).map { 1L shl (it + 19) },
        (0 until 9).map { 1L shl (it + 28) },
        (0 until 9).map { 1L shl (it + 37) },
        cand = 2L to 4L, maxEver = 1L shl 45, hammers = hammers
    )

    @Test
    fun `相邻同值不管出现在哪都要合 收拢后也算`() {
        // 用户报：「一行有连在一起的两个 64K，居然没合成」。
        // 原因：连锁只从落点出发是对的（别处不能自己变），但**收拢和淘汰会移动棋子**，
        // 可能把两颗同值顶到同一行相邻 —— 那时它们确实挨在一起、按规则就该合。
        // 所以一手棋收尾要补一次全盘清扫。
        val k = 65536L
        // 两列各一颗 64K、贴顶后水平相邻；往空列推一颗，谁都没碰它
        val g = boardOf(listOf(k), listOf(k), cand = 4L to 4L, maxEver = k, minTile = 8)
        g.place(2)
        assertEquals("两个 64K 必须合出 128K", k * 2, g.maxEver)
        assertEquals("盘上不该还剩 64K", 0, occupied(g).count { it == k })
    }

    @Test
    fun `三颗同值连成一片一次合到 4 倍`() {
        val k = 65536L
        val g = boardOf(listOf(k), listOf(k), listOf(k), cand = 4L to 4L, maxEver = k, minTile = 8)
        g.place(3)
        assertEquals(k * 4, g.maxEver)
    }

    @Test
    fun `没满盘永远不算结束`() {
        val g = boardOf(listOf(2), cand = 2L to 2L)
        assertFalse(g.over)
    }

    // ==================== 锤子 ====================

    @Test
    fun `刷新最大数字奖励一把锤子 可以累计`() {
        // 第 1 列别再摆 2 —— 它会和落点那颗**水平相邻**，连成三颗一起合出 8
        val g = boardOf(listOf(2), cand = 2L to 2L, hammers = 0)
        g.place(0)   // 2 + 2 = 4，刷新最大值
        assertEquals(4L, g.maxEver)
        assertEquals("刷新最大值给一把", 1, g.hammers)

        val h = boardOf(listOf(4), cand = 4L to 4L, maxEver = 4, hammers = 1)
        h.place(0)   // 4 + 4 = 8，又刷新一次
        assertEquals(8L, h.maxEver)
        assertEquals("第二次刷新再给一把，累计到 2", 2, h.hammers)
    }

    @Test
    fun `没刷新最大数字不给锤子`() {
        val g = boardOf(listOf(2, 2), cand = 2L to 2L, maxEver = 64, hammers = 0)
        g.place(0)
        assertEquals("合出 4 没超过历史最大 64", 64L, g.maxEver)
        assertEquals(0, g.hammers)
    }

    @Test
    fun `锤子敲掉一颗棋 数量减一 上面的整体上移`() {
        val g = boardOf(listOf(2, 4, 8), cand = 2L to 2L, hammers = 2)
        assertTrue(g.smash(0, 1))   // 敲掉中间的 4
        assertEquals(1, g.hammers)
        // 2 和 8 贴着顶部补位，**相对顺序不变**（2 仍在上）
        assertEquals(top(2L, 8L), column(g, 0))
    }

    @Test
    fun `锤子敲掉之后不自动合并`() {
        // 敲棋是「主动清掉一颗」，不是「顺便再合一把」。
        // 否则玩家敲掉一颗、旁边两颗 4 自己合了，会觉得工具不受控制。
        val g = boardOf(listOf(4, 4, 8), cand = 2L to 2L, hammers = 1)
        val before = g.score
        assertTrue(g.smash(0, 2))   // 敲掉 8
        assertEquals(before, g.score)
        assertEquals("两颗 4 必须原样留着", top(4L, 4L), column(g, 0))
    }

    @Test
    fun `没锤子敲不动 空格子敲不动`() {
        val g = boardOf(listOf(2), cand = 2L to 2L, hammers = 0)
        assertFalse("没锤子不许敲", g.smash(0, 0))

        val h = boardOf(listOf(2), cand = 2L to 2L, hammers = 3)
        assertFalse("空格子不该消耗锤子", h.smash(1, 0))
        assertEquals(3, h.hammers)
    }

    @Test
    fun `锤子能把死局敲活`() {
        val g = deadBoard(hammers = 1)
        assertTrue(g.over)
        assertTrue(g.smash(0, 4))
        assertFalse("敲开一格就不该再是死局", g.over)
        assertEquals("只少了一颗", 44, occupied(g).size)
    }

    @Test
    fun `锤子数量能存能读`() {
        val g = boardOf(listOf(8), cand = 8L to 8L, hammers = 3)
        val h = MergeFall()
        assertTrue(h.deserialize(g.serialize()))
        assertEquals(3, h.hammers)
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
        assertEquals(g.hammers, h.hammers)
        assertEquals(g.candidate(0), h.candidate(0))
        assertEquals(g.candidate(1), h.candidate(1))
        for (c in 0 until 5) assertEquals(column(g, c), column(h, c))
    }

    @Test
    fun `空列和中间空档能原样读回来`() {
        // 全空列（`//`）和只占顶部两格，这两种最容易在读档时错位
        val g = boardOf(listOf(8), emptyList(), listOf(16, 32), cand = 2L to 2L)
        val h = MergeFall()
        assertTrue(h.deserialize(g.serialize()))
        assertEquals(top(8L), column(h, 0))
        assertEquals(List(9) { 0L }, column(h, 1))
        assertEquals(top(16L, 32L), column(h, 2))
    }

    @Test
    fun `坏存档不认 由上层开新局`() {
        for (bad in listOf(
            "", "garbage",
            "MF1|5|9|0|0|2|0|2,2|",
            "MF2|5|9|0|0|2|0|2,2|",   // 0.2.62 及以前的格式，没有锤子段
            "MF3|9|5|0|0|2|0|0|2,2|", // 旧尺寸（9 列 5 行），必须拒
            "MF3|4|9|0|0|2|0|0|2,2|", // 列数对不上
            "MF3|5|9|-1|0|2|0|0|2,2|", // 负分
            "MF3|5|9|0|0|2|-1|0|2,2|", // 锤子数不能是负的
            "MF3|5|9|0|0|2|0|0|2,0|"  // 候补为 0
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
        assertEquals(top(16L), column(h, 0))
    }
}
