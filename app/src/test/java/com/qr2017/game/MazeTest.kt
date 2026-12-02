package com.qr2017.game

import com.qr2017.game.maze.Maze
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 走迷宫规则层。
 *
 * 递归回溯挖出来的必然是一棵生成树，所以两条性质**必须**成立：
 * 1. 全图连通（任意两格之间有路）—— 否则会出现走不到的死区；
 * 2. 无环（任意两格之间恰有一条路）—— 这是生成树与随机撒墙的关键区别。
 *
 * 这两条任何一条破了，说明挖墙代码写坏了，而不是"运气不好"。
 */
class MazeTest {

    @Test
    fun `generated maze is fully connected`() {
        for (seed in 1..20) {
            val m = Maze(12, Random(seed))
            assertTrue("种子 $seed 的迷宫不连通", m.fullyConnected())
        }
    }

    @Test
    fun `all sizes connected`() {
        for (size in listOf(6, 10, 18, 24, 30)) {
            val m = Maze(size, Random(size * 13))
            assertTrue("$size×$size 不连通", m.fullyConnected())
            assertEquals("起点默认左上", 0, m.playerR * size + m.playerC)
            assertEquals("终点默认右下", size * size - 1, m.endR * size + m.endC)
        }
    }

    @Test
    fun `outer wall is sealed`() {
        val m = Maze(10, Random(5))
        for (c in 0 until 10) {
            assertTrue("顶边 [$c] 漏了", m.at(0 * 10 + c, Maze.N))
            assertTrue("底边 [$c] 漏了", m.at(9 * 10 + c, Maze.S))
        }
        for (r in 0 until 10) {
            assertTrue("左边 [$r] 漏了", m.at(r * 10 + 0, Maze.W))
            assertTrue("右边 [$r] 漏了", m.at(r * 10 + 9, Maze.E))
        }
    }

    @Test
    fun `walls are symmetric`() {
        // A 说东边通，B 就得说西边通。不对称 = 玩家能穿墙
        val m = Maze(12, Random(9))
        for (r in 0 until 12) {
            for (c in 0 until 12) {
                val i = r * 12 + c
                if (c < 11) {
                    assertEquals(
                        "($r,$c) 的东墙与 (${r},${c + 1}) 的西墙不一致",
                        m.at(i, Maze.E), m.at(i + 1, Maze.W)
                    )
                }
                if (r < 11) {
                    assertEquals(
                        "($r,$c) 的南墙与 (${r + 1},$c) 的北墙不一致",
                        m.at(i, Maze.S), m.at(i + 12, Maze.N)
                    )
                }
            }
        }
    }

    @Test
    fun `maze is a tree so edges equal cells minus one`() {
        // 生成树：n 个格子恰好 n-1 条通道。多了是环，少了是不连通
        val size = 10
        val m = Maze(size, Random(21))
        var edges = 0
        for (r in 0 until size) for (c in 0 until size) {
            val i = r * size + c
            if (c < size - 1 && !m.at(i, Maze.E)) edges++
            if (r < size - 1 && !m.at(i, Maze.S)) edges++
        }
        assertEquals("通道数应为 $(${size * size} - 1)", size * size - 1, edges)
    }

    @Test
    fun `shortest path reaches the end`() {
        for (seed in 1..10) {
            val m = Maze(12, Random(seed))
            val d = m.shortestPath()
            assertTrue("种子 $seed 走不到终点（shortestPath=$d）", d > 0)
            // 12×12 的生成树最短路不可能超过 143
            assertTrue("路径长度 $d 不合理", d <= 143)
        }
    }

    @Test
    fun `player starts at start and steps count`() {
        val m = Maze(10, Random(3))
        assertEquals(m.startR, m.playerR)
        assertEquals(m.startC, m.playerC)
        assertEquals(0, m.steps)
        assertFalse(m.atEnd)
        assertTrue("起点应该被标记为已访问", m.visited[0])
    }

    @Test
    fun `move respects walls`() {
        val m = Maze(10, Random(4))
        // 从上左角出发，北和西一定有墙（外圈）
        assertFalse("不能往北出界", m.move(Maze.N))
        assertFalse("不能往西出界", m.move(Maze.W))
        assertEquals(0, m.steps)
    }

    @Test
    fun `walking shortest path reaches end`() {
        // 用 BFS 走一遍，验证 move() 跟 shortestPath() 用的是同一套墙
        val m = Maze(8, Random(42))
        val size = 8
        val dist = IntArray(size * size) { -1 }
        val prev = IntArray(size * size) { -1 }
        val q = ArrayDeque<Int>()
        dist[0] = 0
        q.add(0)
        val dr = intArrayOf(-1, 0, 1, 0)
        val dc = intArrayOf(0, 1, 0, -1)
        while (q.isNotEmpty()) {
            val cur = q.removeFirst()
            val r = cur / size
            val c = cur % size
            for (d in 0 until 4) {
                if (m.at(cur, d)) continue
                val nr = r + dr[d]
                val nc = c + dc[d]
                if (nr !in 0 until size || nc !in 0 until size) continue
                val n = nr * size + nc
                if (dist[n] >= 0) continue
                dist[n] = dist[cur] + 1
                prev[n] = cur
                q.add(n)
            }
        }
        val goal = size * size - 1
        assertTrue("终点必须可达", dist[goal] > 0)
        assertEquals("shortestPath 与 BFS 不一致", dist[goal], m.shortestPath())

        // 倒推路径，再正着走
        val path = ArrayList<Int>()
        var cur = goal
        while (cur != 0) {
            path.add(cur)
            cur = prev[cur]
        }
        path.reverse()
        for (next in path) {
            val r = next / size
            val c = next % size
            val d = when {
                r < m.playerR -> Maze.N
                r > m.playerR -> Maze.S
                c > m.playerC -> Maze.E
                else -> Maze.W
            }
            assertTrue("沿最短路走却撞墙", m.move(d))
        }
        assertTrue("按最短路走完却没到终点", m.atEnd)
        assertEquals("步数应等于最短距离", dist[goal], m.steps)
    }

    @Test
    fun `serialize roundtrip`() {
        val m = Maze(12, Random(77))
        m.move(Maze.E)
        m.move(Maze.S)
        val s = m.serialize()

        val h = Maze(12)
        assertTrue(h.deserialize(s))
        assertEquals(m.steps, h.steps)
        assertEquals(m.playerR, h.playerR)
        assertEquals(m.playerC, h.playerC)
        for (i in m.walls.indices) assertEquals("第 $i 格墙", m.walls[i], h.walls[i])
        // 读档后仍连通
        assertTrue(h.fullyConnected())
        assertEquals("读档后最短路应一致", m.shortestPath(), h.shortestPath())
    }

    @Test
    fun `deserialize rejects corrupt data`() {
        val m = Maze(12)
        assertFalse("字段不够", m.deserialize("12|0|0"))
        assertFalse("尺寸不符", m.deserialize("10|0|0|0|" + "f".repeat(100)))
        assertFalse("墙串长度不对", m.deserialize("12|0|0|0|ff"))
        assertFalse("非法十六进制", m.deserialize("12|0|0|0|" + "g".repeat(144)))
        assertFalse("玩家越界", m.deserialize("12|0|99|0|" + "f".repeat(144)))
        assertFalse("负步数", m.deserialize("12|-5|0|0|" + "f".repeat(144)))
        // 全墙（没通道）—— 墙对称但玩家一步都走不了，仍算结构合法，
        // 所以这里只验证真正非法的：外圈有洞
        val noTop = "f".repeat(144).toCharArray()
        noTop[5] = '7'   // 第 0 行第 5 格去掉北墙
        assertFalse("外圈漏风", m.deserialize("12|0|0|0|" + String(noTop)))
    }

    @Test
    fun `asymmetric walls rejected`() {
        // 手工造一个「A 说东通、B 说西不通」的 6×6
        val size = 6
        val cells = IntArray(size * size) { 0b1111 }
        // 拆掉 (0,0) 的东墙，但不拆 (0,1) 的西墙
        cells[0] = cells[0] and (1 shl Maze.E).inv()
        val s = "6|0|0|0|" + cells.joinToString("") { it.toString(16) }
        val m = Maze(6)
        assertFalse("不对称墙应被拒绝", m.deserialize(s))
    }

    @Test
    fun `size out of range rejected`() {
        for (bad in listOf(5, 31)) {
            var threw = false
            try {
                Maze(bad)
            } catch (e: IllegalArgumentException) {
                threw = true
            }
            assertTrue("$bad 应被拒绝", threw)
        }
    }
}