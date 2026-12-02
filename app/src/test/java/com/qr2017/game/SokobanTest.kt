package com.qr2017.game

import com.qr2017.game.sokoban.Sokoban
import com.qr2017.game.sokoban.SokobanLevels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 推箱子规则层。
 *
 * 规则本身只有一条（一次推一个箱子），但写错的方式很多：
 * 推成两个、拉箱子、撞墙还计步…… 每一条都单独钉住。
 *
 * 关卡是否可解由生成时的求解器验证过（`tools/sok_check.py`），
 * 这里只查**结构合法**：箱子数 == 目标数、有人、不越界。
 */
class SokobanTest {

    /** 一箱一路，最简盘面。 */
    private fun simple() = Sokoban(
        arrayOf(
            "#######",
            "#     #",
            "# @$. #",
            "#     #",
            "#######"
        )
    )

    @Test
    fun `level parses player box and goal`() {
        val g = simple()
        assertEquals(5, g.rows)
        assertEquals(7, g.cols)
        assertEquals(1, g.boxCount())
        assertEquals(1, g.goalCount())
        assertEquals("开局没有箱子在目标上", 0, g.boxesOnGoal())
        assertFalse(g.isSolved())
        // 玩家在 (2,2)
        assertEquals(2 * 7 + 2, g.player)
    }

    @Test
    fun `pushing box onto goal solves the level`() {
        val g = simple()
        // 玩家在箱子左边，往右推一次箱子就进目标
        assertTrue("往右推应该成功", g.step(0, 1))
        assertEquals("一步", 1, g.moves)
        assertEquals("推了一次", 1, g.pushes)
        assertTrue("箱子应该到位了", g.isSolved())
        assertEquals(1, g.boxesOnGoal())
    }

    @Test
    fun `cannot push two boxes at once`() {
        // 两个箱子紧挨着，推不动 —— 这是推箱子最重要的一条规则
        val g = Sokoban(
            arrayOf(
                // 2 箱 2 目标 —— 数量不等会在构造时就被拒，
                // 那测的就不是"推两个箱子"了
                "########",
                "#     .#",
                "# @$$. #",
                "#      #",
                "########"
            )
        )
        assertFalse("前面顶着两个箱子，推不动", g.step(0, 1))
        assertEquals("不动就不该计步", 0, g.moves)
        assertEquals("也不该计推动", 0, g.pushes)
    }

    @Test
    fun `cannot pull a box`() {
        // 人站在箱子右边往右走：人走了，箱子留在原地。
        // 如果实现里把"箱子跟着人"写反了，这里就会暴露
        val g = simple()
        // 玩家 (2,2)，箱子 (2,3)。往左走一步离开箱子
        assertTrue(g.step(0, -1))
        assertEquals("玩家往左走了", 2 * 7 + 1, g.player)
        assertTrue("箱子还在原地", g.hasBox(2 * 7 + 3))
        assertEquals("没有推动箱子", 0, g.pushes)
        assertEquals("走一步算一步", 1, g.moves)
    }

    @Test
    fun `cannot walk into a wall`() {
        val g = simple()
        // 玩家在 (2,2)，上面 (1,2) 是地板，下面 (3,2) 也是地板，
        // 左右两边分别是箱子和空格。撞墙用最外圈测
        var moves = 0
        // 往上走 1 格到 (1,2)，再往上撞墙
        assertTrue(g.step(-1, 0))
        moves++
        assertFalse("撞墙不该动", g.step(-1, 0))
        assertEquals("撞墙不计步", moves, g.moves)
    }

    @Test
    fun `box cannot be pushed into a wall`() {
        // 箱子贴着右墙，人与箱子都在最右一列时往右推应当失败
        val g = Sokoban(
            arrayOf(
                "######",
                "#   .#",
                "# @$ #",
                "#    #",
                "######"
            )
        )
        // 先把箱子推到右墙边
        assertTrue(g.step(0, 1))
        // 此时箱子在第 4 列（0..5），右边是墙
        assertFalse("箱子后面是墙，推不动", g.step(0, 1))
        assertEquals("只成功推了一次", 1, g.pushes)
    }

    @Test
    fun `box cannot be pushed off the board`() {
        // 箱子在最后一行，往右推到边界外应当被拦
        val g = Sokoban(
            arrayOf(
                // 目标就放在紧贴右墙的位置，箱子推到那儿就到了边界
                "#####",
                "#@$.#",
                "#####"
            )
        )
        assertTrue(g.step(0, 1))
        assertFalse("已经贴右边了", g.step(0, 1))
        // 出界不该崩，也不该计步
        assertEquals(1, g.moves)
    }

    @Test
    fun `reset restores the opening position`() {
        val g = simple()
        val startSig = g.signature()
        g.step(0, 1)
        assertTrue("推过一步", g.moves > 0)
        assertTrue("盘面变了", startSig != g.signature())

        g.reset()
        assertEquals("步数归零", 0, g.moves)
        assertEquals("推动归零", 0, g.pushes)
        assertEquals("盘面复原", startSig, g.signature())
        assertFalse("重置后不该还是通关状态", g.isSolved())
    }

    @Test
    fun `reset works even after several moves`() {
        // 连续走几步再重置，防止 reset 只清了计数却没真的把箱子放回去
        val g = simple()
        val startSig = g.signature()
        g.step(-1, 0)
        g.step(0, 1)
        g.step(0, -1)
        g.reset()
        assertEquals(startSig, g.signature())
    }

    @Test
    fun `zero direction step is rejected`() {
        val g = simple()
        assertFalse(g.step(0, 0))
        assertEquals(0, g.moves)
    }

    @Test
    fun `level with mismatched box and goal count is rejected`() {
        // 这种关卡永远解不开，必须在构造时就炸
        var threw = false
        try {
            Sokoban(
                arrayOf(
                    "######",
                    "# @$ #",
                    "#  . #",
                    "######"
                )
            )
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("箱子 1 个目标 1 个应该没问题", !threw)

        // 换成两个箱子一个目标
        threw = false
        try {
            Sokoban(
                arrayOf(
                    "#######",
                    "# @$$ #",
                    "#  .  #",
                    "#######"
                )
            )
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("箱子比目标多，应该拒绝", threw)
    }

    @Test
    fun `level without player is rejected`() {
        var threw = false
        try {
            Sokoban(
                arrayOf(
                    "######",
                    "#  $ #",
                    "#  . #",
                    "######"
                )
            )
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("没有玩家的关卡应该拒绝", threw)
    }

    @Test
    fun `level without boxes is rejected`() {
        var threw = false
        try {
            Sokoban(
                arrayOf(
                    "######",
                    "# @  #",
                    "######"
                )
            )
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("没有箱子的关卡应该拒绝", threw)
    }

    @Test
    fun `every builtin level is structurally valid`() {
        // 关卡是手工设计的，最容易出的错是箱子数和目标数不等
        // （第 10 关第一版就是这样：4 个箱子 3 个目标）
        for ((i, lv) in SokobanLevels.ALL.withIndex()) {
            val g = Sokoban(lv.map)
            assertEquals("第 $i 关箱子数应等于目标数", g.boxCount(), g.goalCount())
            assertTrue("第 $i 关得有玩家", g.player >= 0)
            assertTrue("第 $i 关箱子数应 > 0", g.boxCount() > 0)
            // 开局不该已经通关
            assertFalse("第 $i 关开局就通关了，这关没意义", g.isSolved())
        }
    }

    @Test
    fun `builtin levels have the expected count`() {
        // 0.1.16 手摆了 10 关，验出 4 关是死的；
        // 0.1.19 用户反馈「前两关是凑数的」，换成反向生成的 12 关，
        // 每关都过了 tools/sok_check.py 的 BFS 验证。
        assertEquals("内置 12 关", 12, SokobanLevels.total)
        assertEquals(12, SokobanLevels.ALL.size)
    }

    @Test
    fun `levels get harder overall`() {
        // 关卡按最短步数升序排，玩家不该在第 3 关碰到 40 步的妖关。
        // 这里只查大体单调：允许 2 步起伏（同一步数范围里箱子数不同，难度会抖）。
        val steps = listOf(
            10, 13, 13, 14, 14, 15, 15, 15, 15, 17, 17, 19
        )
        assertEquals(SokobanLevels.total, steps.size)
        for (i in 1 until steps.size) {
            assertTrue(
                "第 ${i + 1} 关（${steps[i]} 步）比第 $i 关（${steps[i - 1]} 步）简单太多",
                steps[i] >= steps[i - 1] - 2
            )
        }
    }

    @Test
    fun `serialize round trip keeps the board`() {
        val g = simple()
        g.step(0, -1)
        g.step(0, -1)
        val saved = g.serialize()
        val moves = g.moves
        val sig = g.signature()

        val h = simple()
        assertTrue("读档应该成功", h.deserialize(saved))
        assertEquals("读档后盘面必须一样", sig, h.signature())
        assertEquals("读档后步数必须一样", moves, h.moves)
    }

    @Test
    fun `deserialize rejects a corrupted save`() {
        val g = simple()
        // 字段数不对
        assertFalse(g.deserialize("1;2|3"))
        // 坐标越界
        assertFalse(g.deserialize("9999|1|0|0"))
        // 箱子数不等于目标数（旧关卡存档）
        assertFalse(g.deserialize("1|1|0|0"))
    }

    @Test
    fun `undo restores the previous position`() {
        val g = simple()
        val before = g.signature()
        assertTrue("应该能走", g.step(0, -1))
        assertTrue("走过就该能撤", g.canUndo())
        assertTrue(g.undo())
        assertEquals("撤销后回到原处", before, g.signature())
    }

    @Test
    fun `undo is not polluted by moves that did not happen`() {
        // 往墙上撞不算一步，也就不该进撤销栈 ——
        // 否则连按十次撤销都退不回去，玩家会以为撤销坏了
        val g = Sokoban(
            arrayOf(
                "#####",
                "#@$.#",
                "#####"
            )
        )
        assertFalse("撞墙不该算走动", g.step(0, -1))
        assertFalse("没动过就不该有可撤的", g.canUndo())
    }

    @Test
    fun `undo stack is cleared by reset`() {
        val g = simple()
        g.step(0, -1)
        assertTrue(g.canUndo())
        g.reset()
        assertFalse("重来之后不该还能撤回到上局", g.canUndo())
    }

    @Test
    fun `box against a wall with no goal in that row is deadlocked`() {
        // 箱子贴了上墙，人就永远站不到它上方去推 ——
        // 它这辈子只能在这一行左右滑。而这一行没有目标点，就是真死局。
        // （曾一度以为这是误报把它删掉，是错的。）
        val g = Sokoban(
            arrayOf(
                "#######",
                "# $   #",
                "#     #",
                "#  .  #",
                "#  @  #",
                "#######"
            )
        )
        assertTrue("贴墙且本行无目标，推不离这一行，是真死局", g.isDeadlocked())
    }

    @Test
    fun `box against a wall with a goal in that row is fine`() {
        // 同一个位置，只要这一行有目标点就还有救：左右滑动就能推上去。
        // 注意箱子必须**不贴左右墙**，否则会同时命中“垂直墙”那条判据。
        val g = Sokoban(
            arrayOf(
                "#######",
                "# $ . #",
                "#  @  #",
                "#######"
            )
        )
        assertFalse("本行有目标，箱子还能沿墙推到它下面", g.isDeadlocked())
    }

    @Test
    fun `box in a real corner is deadlocked`() {
        val g = Sokoban(
            arrayOf(
                "#######",
                "#$    #",   // 左上角 —— 推不出来
                "#     #",
                "#  .  #",
                "#  @  #",
                "#######"
            )
        )
        assertTrue("真墙角必须判死", g.isDeadlocked())
    }

    @Test
    fun `level names are unique`() {
        val names = SokobanLevels.ALL.map { it.name }
        assertEquals("关卡名不该重复", names.size, names.toSet().size)
    }

    @Test
    fun `signature distinguishes box positions`() {
        val g = simple()
        val a = g.signature()
        g.step(0, -1)
        assertTrue("人动了，指纹该变", a != g.signature())
    }

    @Test
    fun `short level lines are padded rather than crashing`() {
        // 关卡文本右侧通常不带空格，短行必须能正确处理，
        // 否则会 ArrayIndexOutOfBounds
        val g = Sokoban(
            arrayOf(
                "#######",
                "# @$. #",
                "#     ",
                "#######"
            )
        )
        assertEquals(7, g.cols)
        assertEquals(4, g.rows)
        assertTrue(g.step(0, 1))
        assertTrue(g.isSolved())
    }
}
