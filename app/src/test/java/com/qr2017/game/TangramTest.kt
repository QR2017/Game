package com.qr2017.game

import com.qr2017.game.tangram.Tangram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 七巧板。
 *
 * ## 这里守的是什么
 *
 * 拼图游戏的错法很特别：**画歪了、面积算错了，游戏照样能玩** ——
 * 玩家只会觉得「怎么拼都拼不上」，然后卸载。
 *
 * 所以下面这组断言全部围绕**几何本身**：
 * 面积合计是不是 64、目标解能不能被 `current()` 精确还原、
 * 旋转四次是否回到原形、判定是不是按顶点**集合**而不是序列。
 *
 * 这些数字都是先在半格整数坐标系里用 Python 穷举求解验证过的
 * （恰好一个解），不是照着 Kotlin 自己的输出抄的。
 */
class TangramTest {

    /**
     * 纯**形状**指纹：把当前顶点平移回左上角再取 key，位置不参与。
     *
     * 为什么要它：`rotate`/`mirror` 末尾会 `clampInside`，
     * 块贴着右边时转一下会被拉回来 —— **位置变了，形状没变**。
     * 用含位置的 key 去断言"转四次回原形"，测的其实是"位置也回原形"，
     * 那不是旋转该保证的事（CI run 47066109571 就红在这）。
     */
    private fun shape(g: Tangram, i: Int): String = Tangram.key(Tangram.norm(g.current(i)))

    // ==================== 几何常量 ====================

    @Test
    fun `七块面积合计恰好等于正方形`() {
        var sum = 0
        for (i in 0 until Tangram.N) {
            val a2 = Tangram.area2(Tangram.SOLUTION[i])
            assertTrue("第 $i 块面积不该为 0（顶点顺序错了会退化）", a2 > 0)
            sum += a2
        }
        // area2 是两倍面积：64 的面积对应 128
        assertEquals("七块必须正好铺满 8×8", Tangram.AREA * 2, sum)
    }

    @Test
    fun `每块的面积比例对得上`() {
        // 大三角 16、中三角 8、正方形 8、平行四边形 8、小三角 4
        val expect = intArrayOf(32, 32, 16, 16, 16, 8, 8)
        for (i in 0 until Tangram.N) {
            assertEquals("第 $i 块（${Tangram.NAMES[i]}）面积不对", expect[i], Tangram.area2(Tangram.SOLUTION[i]))
        }
    }

    @Test
    fun `所有顶点都是 0 到 8 的整数`() {
        // 整点是整个实现的地基：有了它，旋转就是 (x,y)→(-y,x)，不需要浮点容差
        for (i in 0 until Tangram.N) {
            for (p in Tangram.SOLUTION[i]) {
                assertTrue("第 $i 块顶点 x=${p[0]} 越界", p[0] in 0..Tangram.SIZE)
                assertTrue("第 $i 块顶点 y=${p[1]} 越界", p[1] in 0..Tangram.SIZE)
            }
        }
    }

    // ==================== 目标解可还原 ====================

    /**
     * **最关键的一条**：把某块设成「不转不翻 + 平移到目标最小顶点」，
     * `current()` 必须精确还原目标顶点集合。
     *
     * 这条不过，说明 `current()` 里的归一化或旋转有 bug，
     * 而那种 bug 的表现是「玩家明明摆对了却不算」。
     */
    @Test
    fun `恒等变换加目标偏移能精确还原每一块`() {
        val g = Tangram()
        for (i in 0 until Tangram.N) {
            val target = Tangram.SOLUTION[i]
            val mx = target.minOf { it[0] }
            val my = target.minOf { it[1] }
            g.px[i] = mx
            g.py[i] = my
            g.rot[i] = 0
            g.flip[i] = false
            assertEquals(
                "第 $i 块（${Tangram.NAMES[i]}）还原失败",
                Tangram.key(target),
                Tangram.key(g.current(i))
            )
        }
    }

    /** 七块全摆对，`isPlaced` 全为真。 */
    @Test
    fun `七块都摆对时判定为已完成`() {
        val g = Tangram()
        for (i in 0 until Tangram.N) {
            val t = Tangram.SOLUTION[i]
            g.px[i] = t.minOf { it[0] }
            g.py[i] = t.minOf { it[1] }
            g.rot[i] = 0
            g.flip[i] = false
        }
        assertTrue("七块都摆对了应当通关", g.solved)
        assertEquals(7, g.placedCount())
        for (i in 0 until Tangram.N) assertTrue("第 $i 块应已归位", g.isPlaced(i))
    }

    /**
     * 通关判据是「七块全对」，不是「有一块对」。
     *
     * 直接验不变量 `solved == (placedCount == 7)` —— 比构造一个
     * 「恰好只对一块」的局面更稳（打散是随机的，硬凑容易碰巧别的块也对）。
     */
    @Test
    fun `通关当且仅当七块全归位`() {
        val g = Tangram()
        // 不变量恒成立 —— 不依赖"打散后恰好没有块归位"这种运气
        assertEquals("solved 必须等价于 placedCount==7", g.solved, g.placedCount() == 7)

        // 七块全部摆到目标位
        for (i in 0 until Tangram.N) {
            val t = Tangram.SOLUTION[i]
            g.px[i] = t.minOf { it[0] }
            g.py[i] = t.minOf { it[1] }
            g.rot[i] = 0
            g.flip[i] = false
        }
        assertEquals("七块全摆对，placedCount 应为 7", 7, g.placedCount())
        assertTrue("七块全摆对必须通关", g.solved)

        // 把任意一块挪开一个半格 → 立刻不算通关
        g.px[0] = (g.px[0] + 1).coerceAtMost(Tangram.SIZE)
        assertFalse("挪开一块就不该通关", g.solved)
        assertTrue("placedCount 必须同步降下来", g.placedCount() < 7)
    }

    // ==================== 变换 ====================

    /**
     * 转四次回到原形。
     *
     * **直接改 `rot`，不走 `rotate()`** —— 后者在块转到归位位置时会锁住
     * （`isPlaced` 为真就返回 false），于是「转四次」只转三次就到头了。
     * 锁定是交互层的事，单测 `已归位的块锁住不能再动` 管；这里只验朝向数学。
     */
    @Test
    fun `转四次回到原形`() {
        val g = Tangram()
        for (i in 0 until Tangram.N) {
            val before = shape(g, i)
            repeat(4) { g.rot[i] = (g.rot[i] + 1) % 4 }
            assertEquals("第 $i 块转四次应回原形（比形状，不比位置）", before, shape(g, i))
        }
    }

    /** 翻转两次回到原形。同样直接改 `flip`，理由见 `转四次回到原形`。 */
    @Test
    fun `翻转两次回到原形`() {
        val g = Tangram()
        for (i in 0 until Tangram.N) {
            val before = shape(g, i)
            g.flip[i] = !g.flip[i]
            g.flip[i] = !g.flip[i]
            assertEquals("第 $i 块翻转两次应回原形（比形状，不比位置）", before, shape(g, i))
        }
    }

    /**
     * 平行四边形有手性：**旋转到不了的形状，翻转能到**。
     *
     * 这一条是判定「七巧板是不是完整实现了」的分水岭 ——
     * 少了 flip，平行四边形有一半摆法永远拼不上，玩家会卡死在那儿。
     */
    @Test
    fun `平行四边形必须能翻转`() {
        val g = Tangram()
        val i = 4
        val rotOnly = HashSet<String>()
        // **先清 flip** —— shuffle() 随机过它，若碰巧是 true，
        // 下面四个"旋转"形状全是镜像后的，再翻转自然就落进集合里了
        g.flip[i] = false
        // 四个朝向各取一次**形状**指纹（直接赋值，别让锁定打断）
        for (k in 0..3) {
            g.rot[i] = k
            rotOnly.add(shape(g, i))
        }
        // 翻过来之后，能到旋转到不了的形状
        g.flip[i] = true
        g.rot[i] = 0
        val flipped = shape(g, i)
        assertFalse("平行四边形翻过来以后应当与四个旋转形状都不同", flipped in rotOnly)
    }

    // ==================== 交互约束 ====================

    /**
     * 归位的块要锁住，否则玩家一拖就把拼好的一角碰歪了。
     *
     * 归位判定是实时算的（没有缓存），直接改字段再验即可。
     */
    @Test
    fun `已归位的块锁住不能再动`() {
        val g = Tangram()
        val i = 0
        val t = Tangram.SOLUTION[i]
        g.px[i] = t.minOf { it[0] }
        g.py[i] = t.minOf { it[1] }
        g.rot[i] = 0
        g.flip[i] = false
        assertTrue("前置条件：这块应当已归位", g.isPlaced(i))

        val before = g.serialize()
        assertFalse("已归位的块不该被 moveTo 改动", g.moveTo(i, 0, 0))
        assertFalse("已归位的块不该被 rotate 改动", g.rotate(i))
        assertFalse("已归位的块不该被 mirror 改动", g.mirror(i))
        assertEquals("三次操作都不该改变状态", before, g.serialize())
    }

    @Test
    fun `移动会被夹在画布内`() {
        val g = Tangram()
        val i = 0
        // 往右下猛推，顶点必须还在 0..SIZE 内
        g.moveTo(i, 999, 999)
        for (p in g.current(i)) {
            assertTrue("x=${p[0]} 跑出画布", p[0] in 0..Tangram.SIZE)
            assertTrue("y=${p[1]} 跑出画布", p[1] in 0..Tangram.SIZE)
        }
        // 往左上猛推
        g.moveTo(i, -999, -999)
        for (p in g.current(i)) {
            assertTrue("x=${p[0]} 跑出去了", p[0] in 0..Tangram.SIZE)
            assertTrue("y=${p[1]} 跑出去了", p[1] in 0..Tangram.SIZE)
        }
    }

    @Test
    fun `打散后不会是已通关状态`() {
        // 连做 20 次，一次都不能一开始就是解
        repeat(20) {
            val g = Tangram()
            assertFalse("打散后不该是已完成状态", g.solved)
        }
    }

    @Test
    fun `打散后每块顶点都在画布内`() {
        repeat(200) {
            val g = Tangram()
            for (i in 0 until Tangram.N) {
                for (p in g.current(i)) {
                    assertTrue("第 $i 块 x=${p[0]} 出界（${g.serialize()}）", p[0] in 0..Tangram.SIZE)
                    assertTrue("第 $i 块 y=${p[1]} 出界（${g.serialize()}）", p[1] in 0..Tangram.SIZE)
                }
            }
        }
    }

    // ==================== 存档 ====================

    @Test
    fun `存档往返`() {
        val g = Tangram()
        g.rotate(0)
        g.mirror(4)
        g.moveTo(2, 3, 5)
        val s = g.serialize()
        val h = Tangram()
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
        assertEquals(g.placedCount(), h.placedCount())
    }

    @Test
    fun `存档拒绝坏数据`() {
        val g = Tangram()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1,2|3,4|0,1|0,0"))
        assertFalse(g.deserialize("0,0,0,0,0,0,0|0,0,0,0,0,0,0|9,0,0,0,0,0,0|0,0,0,0,0,0,0"))
    }

    /** 还原目标解存档后，必须立刻判定为已完成。 */
    @Test
    fun `读入已完成的存档仍判定为完成`() {
        val g = Tangram()
        for (i in 0 until Tangram.N) {
            val t = Tangram.SOLUTION[i]
            g.px[i] = t.minOf { it[0] }
            g.py[i] = t.minOf { it[1] }
            // 打散会把 rot/flip 也随机掉，只摆位置不算解
            g.rot[i] = 0
            g.flip[i] = false
        }
        val s = g.serialize()
        val h = Tangram()
        assertTrue(h.deserialize(s))
        assertTrue("读进来应当仍是已完成", h.solved)
    }
}
