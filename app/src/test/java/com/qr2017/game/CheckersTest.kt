package com.qr2017.game

import com.qr2017.game.checkers.Checkers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 中国跳棋规则。
 *
 * 棋盘 121 洞、邻接靠公式现算，所以第一组测试校验**几何自洽**：
 * 洞数、坐标唯一、邻接对称、度数分布。表错了玩家看到的是「明明能跳却跳不了」。
 */
class CheckersTest {

    // ---------- 几何 ----------

    @Test
    fun `共 121 个洞且坐标唯一`() {
        assertEquals(121, Checkers.HOLE.size)
        val set = HashSet<Pair<Int, Int>>()
        for (h in Checkers.HOLE) {
            assertTrue("重复坐标 ${h.toList()}", set.add(h[0] to h[1]))
        }
        assertEquals(121, set.size)
    }

    @Test
    fun `每行洞数与星形一致`() {
        val expect = listOf(1, 2, 3, 4, 13, 12, 11, 10, 9, 10, 11, 12, 13, 4, 3, 2, 1)
        val actual = IntArray(17)
        for (h in Checkers.HOLE) actual[h[1]]++
        assertEquals(expect, actual.toList())
    }

    @Test
    fun `邻接关系双向对称`() {
        for (h in 0 until Checkers.HOLES) {
            for (q in Checkers.ADJ[h]) {
                assertTrue("$h -> $q 但 $q 的邻接里没有 $h", Checkers.ADJ[q].contains(h))
            }
        }
    }

    @Test
    fun `邻接满足六角公式 dx2方加三倍dr方等于四`() {
        for (h in 0 until Checkers.HOLES) {
            val x1 = Checkers.HOLE[h][0]
            val r1 = Checkers.HOLE[h][1]
            for (q in Checkers.ADJ[h]) {
                val dx = Checkers.HOLE[q][0] - x1
                val dr = Checkers.HOLE[q][1] - r1
                assertEquals("$h-$q 不满足公式", 4, dx * dx + 3 * dr * dr)
            }
        }
    }

    @Test
    fun `绘制坐标让每个邻洞等距`() {
        // 棋盘能不能画对，取决于 View 用哪两个常量把 (x2, 行) 变成像素。
        // 2026-12-03 中国跳棋在手机上「全挤左边、很小」，就是因为：
        //   ① 横向跨度当成了 24（x2 明明是双倍坐标，除以 2 后只有 12）→ 缩放砍半；
        //   ② 居中按 24 算 → 内容只到屏幕中线；
        //   ③ 行间距用了 1/0.866 = 1.1547 而不是 √3/2 → 星形纵向拉长 33%。
        // 这里用与 View 同一套公式算像素，确认所有邻洞真的等距 ——
        // 只把常量改回旧值，这条就会红。
        val scale = 50f
        fun px(h: Int) = Checkers.HOLE[h][0] / 2f * scale
        fun py(h: Int) = Checkers.HOLE[h][1] * Checkers.ROW_STEP * scale

        // 横向跨度常量必须真的覆盖所有洞（否则算居中时会偏）
        val maxX = Checkers.HOLE.maxOf { it[0] / 2f }
        val maxR = Checkers.HOLE.maxOf { it[1].toFloat() }
        assertEquals("横向跨度常量与真实坐标不符", maxX, Checkers.SPAN_X, 1e-4f)
        assertEquals("行跨度常量与真实坐标不符", maxR, Checkers.SPAN_ROWS, 1e-4f)

        // 一行里两洞的实际间距，就是"列间距"
        val col = px(2) - px(1)                 // 洞 1 (11,1) → 洞 2 (13,1)，dx2 = 2
        assertEquals("两洞的 px 必须相差一个列间距", scale, col, 1e-3f)
        val row = Checkers.ROW_STEP * scale      // 行间距
        assertEquals("行间距不是列间距的 √3/2", kotlin.math.sqrt(3f) / 2f * col, row, 1e-2f)

        // 312 组邻洞的距离必须完全一致（横、斜都一样远）
        val ds = HashSet<Long>()
        var pairs = 0
        for (h in 0 until Checkers.HOLES) {
            for (q in Checkers.ADJ[h]) {
                if (q < h) continue
                pairs++
                val dx = px(q) - px(h)
                val dy = py(q) - py(h)
                ds.add(Math.round(dx * dx + dy * dy).toLong())
            }
        }
        assertEquals("邻洞对数不对", 312, pairs)
        assertEquals("邻洞间距不统一：$ds", 1, ds.size)
    }

    @Test
    fun `邻接表没有漏项`() {
        // 对每个洞，按公式穷举所有满足条件的洞，必须和 ADJ 完全一致
        for (h in 0 until Checkers.HOLES) {
            val x1 = Checkers.HOLE[h][0]
            val r1 = Checkers.HOLE[h][1]
            val expect = ArrayList<Int>()
            for (q in 0 until Checkers.HOLES) {
                if (q == h) continue
                val dx = Checkers.HOLE[q][0] - x1
                val dr = Checkers.HOLE[q][1] - r1
                if (dx * dx + 3 * dr * dr == 4) expect.add(q)
            }
            assertEquals("洞 $h 邻接不完整", expect.sorted(), Checkers.ADJ[h].toList().sorted())
        }
    }

    @Test
    fun `两个三角各十个洞且互不相邻`() {
        assertEquals(10, Checkers.TOP.size)
        assertEquals(10, Checkers.BOTTOM.size)
        for (t in Checkers.TOP) {
            for (b in Checkers.BOTTOM) {
                assertFalse("$t 与 $b 不该相邻", Checkers.ADJ[t].contains(b))
            }
        }
    }

    @Test
    fun `距离表与 BFS 一致`() {
        // 用邻接表重跑 BFS，和常量表对拍
        fun bfs(targets: IntArray): IntArray {
            val d = IntArray(Checkers.HOLES) { 999 }
            val q = ArrayDeque<Int>()
            for (t in targets) { d[t] = 0; q.addLast(t) }
            while (q.isNotEmpty()) {
                val u = q.removeFirst()
                for (v in Checkers.ADJ[u]) {
                    if (d[v] == 999) { d[v] = d[u] + 1; q.addLast(v) }
                }
            }
            return d
        }
        assertTrue(bfs(Checkers.TOP).contentEquals(Checkers.DIST_TO_TOP))
        assertTrue(bfs(Checkers.BOTTOM).contentEquals(Checkers.DIST_TO_BOTTOM))
    }

    // ---------- 开局 ----------

    @Test
    fun `开局双方各十子在各自三角`() {
        val g = Checkers()
        for (h in Checkers.BOTTOM) assertEquals(Checkers.P1, g.at[h])
        for (h in Checkers.TOP) assertEquals(Checkers.P2, g.at[h])
        assertEquals(10, g.at.count { it == Checkers.P1 })
        assertEquals(10, g.at.count { it == Checkers.P2 })
        assertEquals(Checkers.P1, g.turn)
    }

    @Test
    fun `开局无人获胜`() {
        val g = Checkers()
        assertFalse(g.isOver)
        assertEquals(0, g.progress(Checkers.P1))
        assertEquals(0, g.progress(Checkers.P2))
    }

    // ---------- 走子 ----------

    @Test
    fun `可以走到相邻空点`() {
        val g = Checkers()
        // 111 号洞（下角顶点）的邻接里应有空点
        val d = g.destinations(111)
        assertTrue("111 应有落点", d.isNotEmpty())
        val to = d.keys.first()
        assertTrue(g.move(111, to))
        assertEquals(Checkers.P1, g.at[to])
        assertEquals(Checkers.EMPTY, g.at[111])
    }

    @Test
    fun `不能走到占位洞`() {
        val g = Checkers()
        // 111 与 112? 先找一个相邻且被占的洞
        val occupied = Checkers.ADJ[111].firstOrNull { g.at[it] != Checkers.EMPTY }
        if (occupied != null) {
            assertFalse(g.move(111, occupied))
        }
    }

    @Test
    fun `可以跳过相邻的棋子落到空洞`() {
        // 手工构造：0 号洞有 P1，1 号洞有 P2，2 号洞空 → 1 是 0 的邻居，2 是 1 的邻居？
        val g = Checkers()
        val s = CharArray(121) { '0' }
        // 取一条已知共线的三点：找 h 和它的邻居 n，再看 n 沿同方向的下一个
        val h = 60
        val n = Checkers.ADJ[h].first()
        val dx = Checkers.HOLE[n][0] - Checkers.HOLE[h][0]
        val dr = Checkers.HOLE[n][1] - Checkers.HOLE[h][1]
        val nx = Checkers.HOLE[n][0] + dx
        val nr = Checkers.HOLE[n][1] + dr
        val land = (0 until Checkers.HOLES).firstOrNull {
            Checkers.HOLE[it][0] == nx && Checkers.HOLE[it][1] == nr
        }
        assertNotNull("找不到跳跃落点", land)
        s[h] = '1'
        s[n] = '2'
        val g2 = Checkers()
        assertTrue(g2.deserialize("1|0|0|0|" + String(s)))
        assertEquals("应能跳到 $land", land, g2.jumpLanding(h, n))
        assertTrue(g2.move(h, land!!))
        assertEquals(Checkers.P1, g2.at[land])
        assertEquals(Checkers.EMPTY, g2.at[h])
        // 被跳的子不消失（跳棋不吃子）
        assertEquals(Checkers.P2, g2.at[n])
    }

    @Test
    fun `可以跳过自己的棋子`() {
        // 中国跳棋允许跳过任意棋子（含自己的），这是与西洋跳棋最大的区别
        val g = Checkers()
        val s = CharArray(121) { '0' }
        val h = 60
        val n = Checkers.ADJ[h].first()
        val dx = Checkers.HOLE[n][0] - Checkers.HOLE[h][0]
        val dr = Checkers.HOLE[n][1] - Checkers.HOLE[h][1]
        val land = (0 until Checkers.HOLES).firstOrNull {
            Checkers.HOLE[it][0] == Checkers.HOLE[n][0] + dx &&
                Checkers.HOLE[it][1] == Checkers.HOLE[n][1] + dr
        }
        assertNotNull("找不到跳跃落点", land)
        s[h] = '1'
        s[n] = '1'   // 自己的子挡在中间
        val g2 = Checkers()
        assertTrue(g2.deserialize("1|0|0|0|" + String(s)))
        assertTrue("应能跳过自己的子到 $land", g2.jumpDestinations(h).contains(land))
        assertTrue(g2.move(h, land!!))
        assertEquals(Checkers.P1, g2.at[land])
        assertEquals(Checkers.P1, g2.at[n])   // 被跳过的子不动
    }

    @Test
    fun `连跳可以一次走很远`() {
        val g = Checkers()
        // 构造一条棋盘上的直线通路：60 -> 邻居 -> 再下一个 -> ...
        val s = CharArray(121) { '0' }
        val path = ArrayList<Int>()
        var cur = 60
        // 沿同一个六角方向走 4 步
        val dir = Checkers.ADJ[60].first()
        val dx = Checkers.HOLE[dir][0] - Checkers.HOLE[60][0]
        val dr = Checkers.HOLE[dir][1] - Checkers.HOLE[60][1]
        var x = Checkers.HOLE[60][0]
        var r = Checkers.HOLE[60][1]
        for (step in 0 until 5) {
            val idx = (0 until Checkers.HOLES).firstOrNull {
                Checkers.HOLE[it][0] == x && Checkers.HOLE[it][1] == r
            }
            if (idx == null) break
            path.add(idx)
            x += dx
            r += dr
        }
        if (path.size < 4) return  // 该方向不够长就跳过
        s[path[0]] = '1'
        // 中间隔一个子、隔一个空，形成连跳
        for (i in 1 until path.size - 1 step 2) s[path[i]] = '2'
        val g2 = Checkers()
        assertTrue(g2.deserialize("1|0|0|0|" + String(s)))
        val dests = g2.jumpDestinations(path[0])
        assertTrue("连跳应能到达远端 ${path.last()}", dests.contains(path.last()))
    }

    @Test
    fun `跳的落点必须为空`() {
        val g = Checkers()
        val s = CharArray(121) { '0' }
        val h = 60
        val n = Checkers.ADJ[h].first()
        val dx = Checkers.HOLE[n][0] - Checkers.HOLE[h][0]
        val dr = Checkers.HOLE[n][1] - Checkers.HOLE[h][1]
        val land = (0 until Checkers.HOLES).firstOrNull {
            Checkers.HOLE[it][0] == Checkers.HOLE[n][0] + dx &&
                Checkers.HOLE[it][1] == Checkers.HOLE[n][1] + dr
        }
        if (land == null) return
        s[h] = '1'
        s[n] = '2'
        s[land] = '2'   // 落点被占
        val g2 = Checkers()
        assertTrue(g2.deserialize("1|0|0|0|" + String(s)))
        assertFalse("落点被占不该能跳", g2.jumpDestinations(h).contains(land))
    }

    // ---------- 胜利 ----------

    @Test
    fun `十子全部进入对面三角即胜`() {
        // 摆 9 颗在 TOP，第 10 颗放在 TOP[9] 的邻点上，走进去就该判胜。
        // 依赖几何：9 号洞在 (15,3)，17 号洞在 (14,4)，dx=1 dr=1 → 1+3=4 相邻。
        val s = CharArray(121) { '0' }
        for (i in 0 until 9) s[Checkers.TOP[i]] = '1'
        s[17] = '1'
        s[120] = '2'
        val g = Checkers()
        assertTrue(g.deserialize("1|0|0|0|" + String(s)))
        assertEquals(9, g.progress(Checkers.P1))
        assertFalse(g.isOver)
        assertTrue("17 应能走到 9", g.move(17, 9))
        assertTrue(g.isOver)
        assertEquals(Checkers.P1, g.winner)
        assertEquals(10, g.progress(Checkers.P1))
    }

    @Test
    fun `进度与距离计算正确`() {
        val g = Checkers()
        // 开局 P1 全在 BOTTOM，到 TOP 的距离应等于 DIST_TO_TOP[BOTTOM]
        val expect = Checkers.BOTTOM.sumOf { Checkers.DIST_TO_TOP[it] }
        assertEquals(expect, g.totalDistance(Checkers.P1))
        val expect2 = Checkers.TOP.sumOf { Checkers.DIST_TO_BOTTOM[it] }
        assertEquals(expect2, g.totalDistance(Checkers.P2))
    }

    // ---------- AI ----------

    @Test
    fun `AI 不改变盘面`() {
        val g = Checkers()
        val before = g.serialize()
        for (lv in 0..2) {
            val mv = g.aiMove(lv, g.turn)
            assertNotNull("level=$lv 没有着法", mv)
            assertEquals("level=$lv 改变了盘面", before, g.serialize())
        }
    }

    @Test
    fun `AI 返回的着法合法`() {
        val g = Checkers()
        repeat(10) {
            if (g.isOver) return
            val mv = g.aiMove(1, g.turn) ?: return
            assertTrue("AI 走了非法着法 ${mv.toList()}", g.move(mv[0], mv[1]))
        }
    }

    @Test
    fun `AI 会优先靠近目标`() {
        val g = Checkers()
        val before = g.totalDistance(Checkers.P1)
        val mv = g.aiMove(1, Checkers.P1)!!
        g.move(mv[0], mv[1])
        assertTrue(
            "AI 这一步应缩短到目标的距离（$before → ${g.totalDistance(Checkers.P1)}）",
            g.totalDistance(Checkers.P1) < before
        )
    }

    // ---------- 存档 ----------

    @Test
    fun `存档读档往返一致`() {
        val g = Checkers()
        val mv = g.aiMove(1, Checkers.P1)!!
        g.move(mv[0], mv[1])
        val s = g.serialize()
        val h = Checkers()
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
    }

    @Test
    fun `非法存档被拒绝`() {
        val g = Checkers()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|0|0|0"))
        // 盘面长度不对
        assertFalse(g.deserialize("1|0|0|0|0101"))
        // 某方超过 10 颗
        val tooMany = "1".repeat(11) + "0".repeat(110)
        assertFalse(g.deserialize("1|0|0|0|$tooMany"))
    }
}
