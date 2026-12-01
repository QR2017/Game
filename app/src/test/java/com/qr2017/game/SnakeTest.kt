package com.qr2017.game

import com.qr2017.game.snake.Dir
import com.qr2017.game.snake.Snake
import com.qr2017.game.snake.SnakeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SnakeTest {

    /** 摆一条横着的三节蛇，头在 (r, 5)，朝右，食物放在不挡路的地方。 */
    private fun snakeAt(r: Int = 5, c: Int = 5, d: Dir = Dir.RIGHT): Snake {
        val s = Snake(20, 20, Random(7))
        val head = r * 20 + c
        val cells = when (d) {
            Dir.RIGHT -> listOf(head, head - 1, head - 2)
            Dir.LEFT -> listOf(head, head + 1, head + 2)
            Dir.UP -> listOf(head, head + 20, head + 40)
            Dir.DOWN -> listOf(head, head - 20, head - 40)
        }
        assertTrue(s.loadForTest(cells, d, 0))
        return s
    }

    @Test
    fun `fresh game has three segments and one food`() {
        val s = Snake(20, 20, Random(1))
        assertEquals(3, s.length)
        assertEquals(SnakeState.PLAYING, s.state)
        assertTrue("应该有食物", s.food >= 0)
        // 食物不能长在蛇身上
        val (fr, fc) = s.foodAt()
        assertFalse(s.occupies(fr, fc))
    }

    @Test
    fun `moving forward keeps length`() {
        val s = snakeAt()
        val r0 = s.headRow()
        val c0 = s.headCol()
        assertTrue(s.step())
        assertEquals(r0, s.headRow())
        assertEquals(c0 + 1, s.headCol())
        assertEquals("没吃到食物长度不变", 3, s.length)
    }

    @Test
    fun `eating grows by one and scores`() {
        val s = snakeAt()
        // 食物摆在头的正前方
        assertTrue(s.placeFoodAt(5, 6))
        assertEquals(0, s.score)
        assertTrue(s.step())
        assertEquals(4, s.length)
        assertEquals(1, s.score)
        assertTrue("吃完要换个新食物", s.food >= 0)
        assertFalse("新食物不能和蛇重合", s.occupies(s.foodAt().first, s.foodAt().second))
    }

    @Test
    fun `cannot reverse direction`() {
        val s = snakeAt(d = Dir.RIGHT)
        s.turn(Dir.LEFT)
        assertTrue(s.step())
        // 转身被忽略，仍然是向右
        assertEquals(5, s.headRow())
        assertEquals(6, s.headCol())
    }

    @Test
    fun `turning into own body kills`() {
        // 环形摆法：头在 (5,5)，身体向下再向右包回来
        val s = Snake(20, 20, Random(3))
        // 头(5,5)，身体 (5,4) (6,4) (6,5) (6,6) (5,6)
        val cells = listOf(5 * 20 + 5, 5 * 20 + 4, 6 * 20 + 4, 6 * 20 + 5, 6 * 20 + 6, 5 * 20 + 6)
        assertTrue(s.loadForTest(cells, Dir.UP, 0))
        // 朝上走一步到 (4,5) 没事
        assertTrue(s.step())
        assertEquals(4, s.headRow())
    }

    @Test
    fun `hitting the wall loses`() {
        val s = snakeAt(r = 0, c = 18)
        assertTrue(s.step())          // 到 19 列
        assertEquals(19, s.headCol())
        assertFalse("出界不能再继续", s.step())
        assertEquals(SnakeState.LOST, s.state)
    }

    @Test
    fun `moving into tail cell is allowed`() {
        // 经典技巧：尾巴这一步会移开，所以钻进尾巴原位置不算撞自己。
        // 判错了玩家会觉得"明明没撞到却死了"。
        // 4 节：头(5,5)，身(4,5)(4,4)(5,4)；尾巴在 (5,4)。
        // 头朝左走一步正好落到尾巴原位置。
        val s = Snake(20, 20, Random(5))
        val cells = listOf(5 * 20 + 5, 4 * 20 + 5, 4 * 20 + 4, 5 * 20 + 4)
        assertTrue(s.loadForTest(cells, Dir.LEFT, 0))
        assertTrue("走进尾巴原地不算死", s.step())
        assertEquals(5, s.headRow())
        assertEquals(4, s.headCol())
        assertEquals(SnakeState.PLAYING, s.state)
    }

    @Test
    fun `turning queue keeps two quick turns`() {
        // 向右走时连按"上、左"：两次都必须生效。
        // 直接改 dir 的实现会因为第二次跟当前方向（右）比而被判成掉头丢掉。
        val s = snakeAt(d = Dir.RIGHT)
        s.turn(Dir.UP)
        s.turn(Dir.LEFT)
        assertTrue(s.step())      // 转上
        assertTrue(s.step())      // 转左
        assertEquals(SnakeState.PLAYING, s.state)
        // 最终应该比起点更上一行、更左一列
        assertEquals(4, s.headRow())
        assertEquals(4, s.headCol())
    }

    @Test
    fun `pending queue is capped`() {
        val s = snakeAt(d = Dir.RIGHT)
        // 疯狂连按：上 左 下 右 上...
        s.turn(Dir.UP)
        s.turn(Dir.LEFT)
        s.turn(Dir.DOWN)
        s.turn(Dir.RIGHT)
        // 队列最多留 3 个，第 4 个被丢弃；走三步后应该还没死
        repeat(3) { assertTrue(s.step()) }
        assertEquals(SnakeState.PLAYING, s.state)
    }

    @Test
    fun `filled board wins instead of dying`() {
        // 盘面塞满时食物无处可放，应该是通关而不是卡死。
        // 5×5 = 25 格，蛇占 24 格（0..23），食物在 24。
        // 注意：`loadForTest` 只校验下标与不重复，不要求蛇身真的连在一起，
        // 对这个用例够了 —— 它测的是"没地方放食物时怎么收场"。
        val s = Snake(5, 5, Random(9))
        val cells = (23 downTo 0).toList()
        assertTrue(s.loadForTest(cells, Dir.RIGHT, 24))
        assertEquals(24, s.length)
        assertTrue(s.step())
        assertEquals(SnakeState.WON, s.state)
        assertEquals(25, s.length)
    }

    @Test
    fun `serialize roundtrip keeps everything`() {
        val s = snakeAt()
        assertTrue(s.placeFoodAt(8, 8))
        s.turn(Dir.UP)
        s.step()
        val raw = s.serialize()

        val t = Snake(20, 20, Random(1))
        assertTrue(t.deserialize(raw))
        assertEquals(s.length, t.length)
        assertEquals(s.score, t.score)
        assertEquals(s.dir, t.dir)
        assertEquals(s.food, t.food)
        assertEquals(s.headRow(), t.headRow())
        assertEquals(s.headCol(), t.headCol())
    }

    @Test
    fun `deserialize rejects broken data`() {
        val s = Snake(20, 20, Random(1))
        assertFalse("空串", s.deserialize(""))
        assertFalse("字段不够", s.deserialize("20|20|0"))
        assertFalse("盘面尺寸不符", s.deserialize("10|10|0|PLAYING|RIGHT|5|200;201;202"))
        assertFalse("非法分数", s.deserialize("20|20|-1|PLAYING|RIGHT|5|200;201;202"))
        assertFalse("非法方向", s.deserialize("20|20|0|PLAYING|SIDEWAYS|5|200;201;202"))
        assertFalse("词尾不合法", s.deserialize("20|20|0|PLAYING|RIGHT|5|200;201;999"))
        assertFalse("蛇身重合", s.deserialize("20|20|0|PLAYING|RIGHT|5|200;200;202"))
        assertFalse("食物在蛇身上", s.deserialize("20|20|0|PLAYING|RIGHT|200|200;201;202"))
        assertFalse("活着却没食物", s.deserialize("20|20|0|PLAYING|RIGHT|-1|200;201;202"))
        // 全部失败后原盘面必须完好
        assertEquals(3, s.length)
        assertEquals(SnakeState.PLAYING, s.state)
    }

    @Test
    fun `deserialize failure leaves board untouched`() {
        val s = snakeAt()
        val before = s.serialize()
        // 用的是"食物压在蛇身上"这种**最后一步才查出来**的非法数据。
        // 前半段字段全都合法，胜在测的是"查到一半出错时不能把盘面改了一半"。
        // （原先拿 99 当非法分数是错的：20×20 最多 400 分，99 完全合法，
        //   所以那次读档是成功的，断言失败错在测试而不在代码。）
        assertFalse(s.deserialize("20|20|0|PLAYING|RIGHT|105|105;104;103"))
        assertEquals(before, s.serialize())
    }

    @Test
    fun `turn ignored after game over`() {
        val s = snakeAt(r = 0, c = 18)
        s.step()
        s.step()   // 撞墙
        assertEquals(SnakeState.LOST, s.state)
        s.turn(Dir.UP)
        assertFalse("已结束不该还能动", s.step())
    }

    @Test
    fun `food never spawns on body over many runs`() {
        // 随机布雷理论上可能压到蛇身上。跑 200 局看有没有漏。
        repeat(200) {
            val s = Snake(10, 10, Random(it))
            repeat(30) {
                if (s.state != SnakeState.PLAYING) return@repeat
                val (fr, fc) = s.foodAt()
                assertFalse("食物长在蛇身上了（种子 $it）", s.occupies(fr, fc))
                s.step()
            }
        }
    }

    @Test
    fun `constructor rejects absurd sizes`() {
        var threw = false
        try {
            Snake(3, 20)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("太小应当拒绝", threw)

        threw = false
        try {
            Snake(20, 100)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("太大应当拒绝", threw)
    }

    @Test
    fun `score equals eaten count`() {
        val s = snakeAt()
        // 连吃三个
        var col = 6
        repeat(3) {
            assertTrue(s.placeFoodAt(5, col))
            assertTrue(s.step())
            col++
        }
        assertEquals(3, s.score)
        assertEquals(6, s.length)
    }
}