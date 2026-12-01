package com.qr2017.game

import com.qr2017.game.game2048.Board2048
import com.qr2017.game.game2048.Dir
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 2048 规则测试。
 *
 * 这里每一条都对应一个「在手机上要滑几百次才可能撞见」的错误。
 * 抽成纯 Kotlin 就是为了能这样一对一钉死。
 */
class Board2048Test {

    /**
     * 造盘面。**行数必须等于列数** —— 只写一行 `intArrayOf(2,4,2,4)`
     * 会被当成 1x4 而报错。测单行行为时要把其余三行补满。
     */
    private fun board(vararg rows: IntArray) =
        Board2048.fromRows(rows.map { it.toList() }, Random(7))

    /** 一行带三行全空的盘面，只关心第一行时用。 */
    private fun row1(vararg v: Int): Board2048 {
        val empty = intArrayOf(0, 0, 0, 0)
        return Board2048.fromRows(
            listOf(v.toList(), empty.toList(), empty.toList(), empty.toList()),
            Random(7)
        )
    }

    private fun rows(b: Board2048) = b.toRows()

    // ---------- 基本移动 ----------

    @Test
    fun `left compresses without merging different values`() {
        val b = row1(2, 0, 4, 0)
        b.move(Dir.LEFT)
        assertEquals(listOf(2, 4, 0, 0), rows(b)[0])
    }

    @Test
    fun `two equal tiles merge and score is their sum`() {
        val b = row1(2, 2, 0, 0)
        val r = b.move(Dir.LEFT)
        assertEquals(listOf(4, 0, 0, 0), rows(b)[0])
        assertEquals(4, r.gained)
        assertEquals(4, b.score)
    }

    @Test
    fun `a tile merges only once per move`() {
        // [2,2,2,2] 不能一路滚成 8。正确结果是 [4,4]。
        // 少了"本步已合并"标记就会变成 [8]，这是 2048 最经典的实现错误。
        val b = row1(2, 2, 2, 2)
        val r = b.move(Dir.LEFT)
        assertEquals(listOf(4, 4, 0, 0), rows(b)[0])
        assertEquals(8, r.gained)
    }

    @Test
    fun `three equal tiles merge the leading pair only`() {
        // [2,2,2,0] → [4,2,0,0]，不是 [2,4,0,0]
        val b = row1(2, 2, 2, 0)
        b.move(Dir.LEFT)
        assertEquals(listOf(4, 2, 0, 0), rows(b)[0])
    }

    @Test
    fun `merged tile cannot merge again in same move`() {
        // [4,2,2,0] → [4,4,0,0]。左边那个 4 不能被后面新合出来的 4 吃掉。
        val b = row1(4, 2, 2, 0)
        b.move(Dir.LEFT)
        assertEquals(listOf(4, 4, 0, 0), rows(b)[0])
    }

    @Test
    fun `right pushes to the far edge and merges from the right`() {
        val b = row1(2, 2, 4, 0)
        b.move(Dir.RIGHT)
        // 从右侧开始配对：4 先贴到最右边，两个 2 合并成 4 落在它左边。
        assertEquals(listOf(0, 0, 4, 4), rows(b)[0])
    }

    @Test
    fun `right merges the pair nearest the right edge first`() {
        // [2,2,2,0] → [0,0,2,4]：最靠右的那两个 2 先合并
        val b = row1(2, 2, 2, 0)
        b.move(Dir.RIGHT)
        assertEquals(listOf(0, 0, 2, 4), rows(b)[0])
    }

    @Test
    fun `up and down work column-wise`() {
        val b = board(
            intArrayOf(2, 0, 0, 0),
            intArrayOf(2, 0, 0, 0),
            intArrayOf(4, 0, 0, 0),
            intArrayOf(0, 0, 0, 0)
        )
        b.move(Dir.UP)
        val r = rows(b)
        assertEquals(listOf(4, 0, 0, 0), r[0])
        assertEquals(listOf(4, 0, 0, 0), r[1])
        assertEquals(listOf(0, 0, 0, 0), r[2])
    }

    @Test
    fun `down merges toward the bottom`() {
        val b = board(
            intArrayOf(2, 0, 0, 0),
            intArrayOf(2, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0)
        )
        b.move(Dir.DOWN)
        val r = rows(b)
        assertEquals(listOf(0, 0, 0, 0), r[2])
        assertEquals(listOf(4, 0, 0, 0), r[3])
    }

    // ---------- 无效移动 ----------

    @Test
    fun `blocked move changes nothing and does not spawn`() {
        // 已经贴左边且相邻都不相等 → 左移是无效操作，不能白白冒出一块新方块。
        val b = row1(2, 4, 2, 4)
        val before = rows(b)
        val r = b.move(Dir.LEFT)
        assertFalse(r.changed)
        assertNull(r.spawned)
        assertEquals(before, rows(b))
        assertEquals(0, r.gained)
    }

    @Test
    fun `moving merges spawns exactly one new tile`() {
        // 这一条要测生成，所以显式开 spawnOnMove
        val b = Board2048.fromRows(
            listOf(
                listOf(2, 2, 0, 0), listOf(0, 0, 0, 0),
                listOf(0, 0, 0, 0), listOf(0, 0, 0, 0)
            ),
            Random(7), spawnOnMove = true
        )
        val r = b.move(Dir.LEFT)
        assertTrue(r.changed)
        assertNotNull(r.spawned)
        // 4 + 新块 = 2 块
        assertEquals(2, b.tiles.size)
    }

    // ---------- 结束判定 ----------

    @Test
    fun `game over when full and no adjacent equals`() {
        val b = board(
            intArrayOf(2, 4, 2, 4),
            intArrayOf(4, 2, 4, 2),
            intArrayOf(2, 4, 2, 4),
            intArrayOf(4, 2, 4, 2)
        )
        assertFalse(b.canMove())
    }

    /**
     * 死盘能存能读，但走不动 —— 这就是「每次打开都是失败局面」的根子。
     *
     * `deserialize` 只校验格式，不校验可玩性（它不该管这个）。
     * 而 `onPause` 会把死局原样存下来，于是下次 `restore()` 读出来一个
     * 走不动的盘面，玩家一打开就是"输了"，而且怎么滑都没反应。
     *
     * 这条断言钉的是：**读档成功 != 能接着玩**。
     * 所以 restore() 里必须再问一句 canMove()。
     */
    @Test
    fun `dead board round trips through save and restore but cannot move`() {
        val b = board(
            intArrayOf(2, 4, 2, 4),
            intArrayOf(4, 2, 4, 2),
            intArrayOf(2, 4, 2, 4),
            intArrayOf(4, 2, 4, 2)
        )
        assertFalse("前提：这是个死盘", b.canMove())

        val saved = b.serialize()
        val fresh = Board2048(4)
        assertTrue("死盘照样能读进来", fresh.deserialize(saved))
        assertFalse("读进来之后仍然走不动 —— 所以 restore 必须自己判一次", fresh.canMove())
    }

    @Test
    fun `not over when full but a pair is adjacent`() {
        // 只差一对相邻的 2 —— 这种情况最容易写成"满了就结束"
        val b = board(
            intArrayOf(2, 4, 2, 4),
            intArrayOf(4, 2, 4, 2),
            intArrayOf(2, 4, 2, 4),
            intArrayOf(4, 2, 2, 4)
        )
        assertTrue(b.canMove())
    }

    @Test
    fun `not over when an empty cell exists`() {
        val b = row1(2, 4, 2, 4)
        assertTrue(b.canMove())
    }

    // ---------- 胜利 ----------

    @Test
    fun `win fires once and never again`() {
        val b = row1(1024, 1024, 0, 0)
        val r = b.move(Dir.LEFT)
        assertTrue(r.won)
        assertTrue(b.winAnnounced)
        // 再合出一个 2048 不该再弹
        val b2 = row1(2048, 1024, 1024, 0)
        b2.move(Dir.LEFT)
        assertFalse(b2.move(Dir.LEFT).won)
    }

    // ---------- 存档 ----------

    @Test
    fun `serialize roundtrip keeps board score and nextid`() {
        val b = row1(2, 2, 4, 0)
        b.move(Dir.LEFT)
        val s = b.serialize()
        val score = b.score
        val rs = rows(b)

        val c = Board2048(4)
        assertTrue(c.deserialize(s))
        assertEquals(rs, rows(c))
        assertEquals(score, c.score)
    }

    @Test
    fun `deserialize rejects garbage without breaking board`() {
        val b = row1(2, 4, 0, 0)
        val before = rows(b)
        assertFalse(b.deserialize("完全不是存档"))
        assertFalse(b.deserialize("1|0"))
        assertFalse(b.deserialize("1|0|1|1:2:9:9"))   // 越界
        assertFalse(b.deserialize("1|0|1|1:0:0:0"))    // 值不能是 0
        // 坏存档不能把好盘面污染掉
        assertEquals(before, rows(b))
    }

    @Test
    fun `deserialize rejects two tiles on same cell`() {
        val b = Board2048(4)
        // 两个 id 抢同一格：必须整份拒绝，不能只放进去一半
        assertFalse(b.deserialize("0|0|3|1:2:0:0;2:4:0:0"))
        assertEquals(0, b.tiles.size)
    }

    @Test
    fun `snapshot and restore undo a move`() {
        val b = row1(2, 2, 0, 0)
        val snap = b.snapshot()
        b.move(Dir.LEFT)
        assertEquals(listOf(4, 0, 0, 0), rows(b)[0].let { listOf(it[0], it[1], it[2], it[3]) })
        b.restore(snap)
        assertEquals(listOf(2, 2, 0, 0), rows(b)[0])
        assertEquals(0, b.score)
    }

    @Test
    fun `restore keeps next id so new tiles do not collide`() {
        val b = row1(2, 2, 0, 0)
        val snap = b.snapshot()
        b.move(Dir.LEFT)
        b.move(Dir.LEFT)
        // 回到快照后再生成，id 不能被已删掉的方块复用
        b.restore(snap)
        val used = b.tiles.map { it.id }.toSet()
        val t = b.spawn()
        assertTrue(t == null || t.id !in used)
    }

    // ---------- 动画数据 ----------

    @Test
    fun `slides describe every tile that changed position`() {
        val b = row1(2, 0, 0, 4)
        val r = b.move(Dir.LEFT)
        // 2 原地不动（不需滑），4 从第 4 列滑到第 2 列
        assertEquals(1, r.slides.size)
        val s = r.slides[0]
        assertEquals(4, s.value)
        assertEquals(3, s.fromC)
        assertEquals(1, s.toC)
        assertFalse(s.vanish)
    }

    @Test
    fun `merged tile is reported as vanishing toward survivor`() {
        val b = row1(2, 2, 0, 0)
        val r = b.move(Dir.LEFT)
        // 被吃掉的那块 vanish=true，且指向活下来的那块
        val dead = r.slides.first { it.vanish }
        val alive = b.tiles.first { it.value == 4 }
        assertEquals(alive.id, dead.toId)
    }

    // ---------- 随机生成 ----------

    @Test
    fun `spawn only produces 2 or 4`() {
        val b = Board2048(4, Random(3))
        repeat(200) {
            val t = b.spawn() ?: return@repeat
            assertTrue("生成了 ${t.value}", t.value == 2 || t.value == 4)
        }
    }

    @Test
    fun `spawn returns null when board is full`() {
        val b = board(
            intArrayOf(2, 4, 2, 4),
            intArrayOf(4, 2, 4, 2),
            intArrayOf(2, 4, 2, 4),
            intArrayOf(4, 2, 4, 2)
        )
        assertNull(b.spawn())
    }

    @Test
    fun `spawn never overwrites an existing tile`() {
        val b = Board2048(4, Random(11))
        var count = 0
        // 依次填满，每次都断言总数只增不减
        while (true) {
            val t = b.spawn() ?: break
            count++
            assertEquals(count, b.tiles.size)
            assertEquals(count, b.tiles.map { it.id }.toSet().size)
        }
        assertEquals(16, count)
    }
}
