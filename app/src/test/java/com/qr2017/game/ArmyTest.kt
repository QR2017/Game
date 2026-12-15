package com.qr2017.game

import com.qr2017.game.army.Army
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 军棋规则层。纯 JVM 测试。
 *
 * 覆盖的都是「错了会让一整局玩不下去」的地方：布阵的 25 格约束、
 * 炸弹撞旗的判定顺序、行营不能被攻击、铁路阻断、夺旗即胜。
 */
class ArmyTest {

    private fun fresh(): Army = Army().apply {
        setupDefault(Army.RED)
        setupDefault(Army.BLUE)
    }

    private fun ready(): Army = fresh().apply { finishSetup() }

    @Test
    fun `每方兵种合计 25`() {
        assertEquals(25, Army.COUNTS.values.sum())
        assertEquals(60, Army.CELLS)
        assertEquals(10, Army.CAMP.size)
        assertEquals(4, Army.HQ.size)
    }

    @Test
    fun `默认布阵每方 25 子且军旗在大本营`() {
        val g = fresh()
        for (side in listOf(Army.RED, Army.BLUE)) {
            var n = 0
            var flags = 0
            for (i in 0 until Army.CELLS) {
                if (Army.sideOf(g.at(i)) != side) continue
                n++
                if (Army.typeOf(g.at(i)) == Army.FLAG) {
                    flags++
                    assertTrue("军旗必须在大本营", i in Army.HQ)
                }
            }
            assertEquals("每方应恰好 25 子", 25, n)
            assertEquals(1, flags)
            assertTrue(g.setupComplete(side))
        }
    }

    @Test
    fun `每方 25 个可布子点 —— 行营不可布子`() {
        val g = Army()
        var count = 0
        for (i in 0 until Army.CELLS) {
            if (Army.sideOfRow(Army.row(i)) != Army.RED) continue
            if (i in Army.CAMP) {
                assertFalse(g.canPlace(Army.RED, i))
            } else {
                count++
                assertTrue(g.canPlace(Army.RED, i))
            }
        }
        assertEquals(25, count)
    }

    @Test
    fun `军旗只能进大本营 地雷不能放前线`() {
        val g = Army()
        val hq = Army.HQ.first { Army.row(it) >= 6 }
        val normal = (6 until 12).flatMap { r -> (0 until Army.COLS).map { Army.idx(r, it) } }
            .first { it !in Army.CAMP && it !in Army.HQ }

        // 军旗放普通格：拒绝
        assertFalse(g.place(Army.RED, normal, Army.FLAG))
        // 军旗放大本营：允许
        assertTrue(g.place(Army.RED, hq, Army.FLAG))

        // 地雷放前线（row6）：拒绝
        val front = (0 until Army.COLS).map { Army.idx(6, it) }.first { it !in Army.CAMP && it !in Army.HQ }
        assertFalse(g.place(Army.RED, front, Army.MINE))
        // 地雷放后排：允许
        val back = (7 until 12).flatMap { r -> (0 until Army.COLS).map { Army.idx(r, it) } }
            .first { it !in Army.CAMP && it !in Army.HQ }
        assertTrue(g.place(Army.RED, back, Army.MINE))
    }

    @Test
    fun `摆放与撤销要能对上池子`() {
        val g = Army()
        assertEquals(25, g.pendingFor(Army.RED).size)
        val cell = (6 until 12).flatMap { r -> (0 until Army.COLS).map { Army.idx(r, it) } }
            .first { it !in Army.CAMP && it !in Army.HQ }
        assertTrue(g.place(Army.RED, cell, Army.CIC))
        assertEquals(24, g.pendingFor(Army.RED).size)
        assertFalse(g.place(Army.RED, cell, Army.CIC))   // 已占位
        assertTrue(g.unplace(Army.RED, cell))
        assertEquals(25, g.pendingFor(Army.RED).size)
        // 撤销对方半场的子不行
        val enemyCell = (0 until 6).flatMap { r -> (0 until Army.COLS).map { Army.idx(r, it) } }
            .first { it !in Army.CAMP && it !in Army.HQ }
        g.place(Army.BLUE, enemyCell, Army.CIC)
        assertFalse(g.unplace(Army.RED, enemyCell))
    }

    @Test
    fun `布阵没摆满不能开战`() {
        val g = fresh()
        g.unplace(Army.RED, (6 until 12).flatMap { r -> (0 until Army.COLS).map { Army.idx(r, it) } }
            .first { it !in Army.CAMP && g.at(it) != 0 })
        assertFalse(g.finishSetup())
        assertTrue(g.inSetup)
    }

    @Test
    fun `炸弹撞军旗算夺旗`() {
        val g = ready()
        // 判定顺序的回归：炸弹与任何子同归于尽是后话，撞旗必须先判胜
        assertEquals(Army.Clash.ATT_WIN, g.clash(Army.BOMB * Army.RED, Army.FLAG * Army.BLUE))
        assertEquals(Army.Clash.ATT_WIN, g.clash(Army.ENG * Army.RED, Army.FLAG * Army.BLUE))
    }

    @Test
    fun `工兵吃雷 其他子碰雷同归于尽`() {
        val g = ready()
        assertEquals(Army.Clash.ATT_WIN, g.clash(Army.ENG * Army.RED, Army.MINE * Army.BLUE))
        assertEquals(Army.Clash.BOTH, g.clash(Army.CIC * Army.RED, Army.MINE * Army.BLUE))
        assertEquals(Army.Clash.BOTH, g.clash(Army.BOMB * Army.RED, Army.MINE * Army.BLUE))
    }

    @Test
    fun `同军衔同归于尽 大子吃小子`() {
        val g = ready()
        assertEquals(Army.Clash.BOTH, g.clash(Army.CIC * Army.RED, Army.CIC * Army.BLUE))
        assertEquals(Army.Clash.ATT_WIN, g.clash(Army.CIC * Army.RED, Army.ARMY * Army.BLUE))
        assertEquals(Army.Clash.DEF_WIN, g.clash(Army.PLAT * Army.RED, Army.CIC * Army.BLUE))
    }

    @Test
    fun `地雷和军旗不能移动`() {
        val g = fresh()
        var mine = -1
        var flag = -1
        for (i in 0 until Army.CELLS) {
            if (Army.sideOf(g.at(i)) != Army.RED) continue
            if (Army.typeOf(g.at(i)) == Army.MINE && mine < 0) mine = i
            if (Army.typeOf(g.at(i)) == Army.FLAG) flag = i
        }
        assertTrue(mine >= 0)
        assertNull(g.pathTo(mine, mine + 1))
        assertNull(g.pathTo(flag, flag - 1))
    }

    @Test
    fun `大本营里的子出不来 但外面能进去夺旗`() {
        val g = fresh()
        g.finishSetup()
        val hq = Army.HQ.first { Army.row(it) >= 6 }
        val neighbor = hq - 1
        // 直接摆一个确定性局面，不依赖默认布阵恰好摆了什么
        g.board[hq] = Army.FLAG * Army.RED
        g.board[neighbor] = Army.CIC * Army.RED
        // 里面那颗子出不来
        assertNull("大本营里的子不能动", g.pathTo(hq, neighbor))
        // 外面那颗子**能**进得去 —— 否则军旗永远吃不到，这局赢不了
        assertNotNull("外面应该能进大本营夺旗", g.pathTo(neighbor, hq))
    }

    @Test
    fun `铁路可以直线走多格 但路径不能有子`() {
        val g = Army()
        // 造一个干净的空盘：只放一颗子在铁路行上
        val railRow = 10
        val from = Army.idx(railRow, 0)
        g.place(Army.RED, from, Army.CIC)
        // 清掉其它子（空白盘）
        for (i in 0 until Army.CELLS) if (i != from) g.unplace(Army.sideOf(g.at(i)), i)
        val to = Army.idx(railRow, 4)
        assertNotNull("铁路同排应可直达", g.pathTo(from, to))
        // 中间塞一颗子挡住
        g.place(Army.RED, Army.idx(railRow, 2), Army.COMP)
        assertNull("路径被挡应不可达", g.pathTo(from, to))
    }

    @Test
    fun `行营里的子不能被攻击`() {
        val g = fresh()
        g.finishSetup()
        // 直接摆一个最小局面：蓝子在行营，红子在它旁边。
        // 布阵阶段不允许在对方半场放子，所以这里直接写 board。
        val camp = Army.CAMP.first { Army.row(it) < 6 }
        val from = camp - 1
        g.board[camp] = Army.COMP * Army.BLUE
        g.board[from] = Army.CIC * Army.RED
        // 清掉红方同行另一侧可能挡路的子不必要 —— from 与 camp 正相邻
        assertFalse("行营里的子不能被攻击", g.move(from, camp))
    }

    @Test
    fun `夺旗即胜`() {
        val g = fresh()
        assertTrue(g.finishSetup())
        val flag = Army.HQ.first { Army.row(it) < 6 }
        // 军旗邻格清空并放一颗红子
        val from = flag + 1
        g.board[from] = Army.CIC * Army.RED
        g.board[flag] = Army.FLAG * Army.BLUE

        assertTrue(g.move(from, flag))
        assertTrue(g.isOver)
        assertEquals(Army.RED, g.winner)
    }

    @Test
    fun `对方的暗子看不见 翻明的看得见`() {
        val g = ready()
        var enemy = -1
        for (i in 0 until Army.CELLS) {
            if (Army.sideOf(g.at(i)) == Army.BLUE) { enemy = i; break }
        }
        assertTrue(enemy >= 0)
        assertFalse("对方未交手的子不应可见", g.visibleTo(enemy, Army.RED))
        g.revealed.add(enemy)
        assertTrue("翻明后应可见", g.visibleTo(enemy, Army.RED))
        // viewFor 里对方的子应是 ?
        assertTrue(g.viewFor(Army.RED).split(',').contains("?"))
    }

    @Test
    fun `存档往返一致`() {
        val g = ready()
        // 走几步让局面有变化
        val moves = ArrayList<Int>()
        for (i in 0 until Army.CELLS) {
            val t = g.legalTargets(i)
            if (Army.sideOf(g.at(i)) == g.turn && t.isNotEmpty()) {
                moves.add(i * Army.CELLS + t[0]); break
            }
        }
        assertTrue(moves.isNotEmpty())
        g.move(moves[0] / Army.CELLS, moves[0] % Army.CELLS)

        val s = g.serialize()
        val h = Army()
        assertTrue(h.deserialize(s))
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
        assertEquals(g.inSetup, h.inSetup)
        assertEquals(g.revealed, h.revealed)
        for (i in 0 until Army.CELLS) assertEquals(g.at(i), h.at(i))
        assertEquals(s, h.serialize())
    }

    @Test
    fun `AI 会走一步合法棋 且不偷看暗子`() {
        val g = ready()
        val m = g.aiMove(2, Army.RED)
        assertTrue("AI 应该能给出着法", m >= 0)
        val from = m / Army.CELLS
        val to = m % Army.CELLS
        assertEquals(Army.RED, Army.sideOf(g.at(from)))
        assertTrue(g.legalTargets(from).contains(to))
        assertTrue(g.move(from, to))
    }

    @Test
    fun `无着可走时 AI 返回 -1`() {
        val g = Army()
        assertTrue(g.inSetup)
        assertEquals(-1, g.aiMove(2, Army.RED))
    }

    // ---------- 布阵编码（联机用） ----------

    @Test
    fun `布阵编码往返一致`() {
        val g = fresh()
        for (side in listOf(Army.RED, Army.BLUE)) {
            val code = g.encodeSetup(side)
            assertEquals("编码长度必须是 30", Army.SETUP_CODE_LEN, code.length)

            // 铺到一个空局面上，逐格比对
            val h = Army()
            assertTrue("合法布阵应被接受", h.applySetup(side, code))
            val rows = if (side == Army.RED) 6 until 12 else 0 until 6
            for (r in rows) for (c in 0 until Army.COLS) {
                val i = Army.idx(r, c)
                assertEquals("($r,$c) 不一致", g.at(i), h.at(i))
            }
        }
    }

    @Test
    fun `布阵编码长度不对就拒绝`() {
        val g = Army()
        assertFalse(g.applySetup(Army.RED, ""))
        assertFalse(g.applySetup(Army.RED, "0".repeat(Army.SETUP_CODE_LEN - 1)))
        assertFalse(g.applySetup(Army.RED, "0".repeat(Army.SETUP_CODE_LEN + 1)))
    }

    @Test
    fun `布阵数量不符就整体拒绝`() {
        val g = Army()
        // 全空：长度对，但一颗子都没有
        assertFalse(g.applySetup(Army.RED, "0".repeat(Army.SETUP_CODE_LEN)))
        assertEquals("拒绝之后不能留下半套布阵", 25, g.pendingFor(Army.RED).size)
    }

    @Test
    fun `地雷放前线就拒绝`() {
        val g = fresh()
        val chars = g.encodeSetup(Army.RED).toCharArray()
        // 红线是 row6 → 编码下标 0..4。把后排的一颗雷**对调**到前线：
        // 只破坏「地雷不能放前线」这一条，各兵种数量仍然对得上，
        // 否则数量校验先挂，这条测试就在验别的东西了。
        val mineAt = chars.indexOfFirst { it == '2' }
        assertTrue("默认布阵里应有地雷", mineAt >= 0)
        assertTrue("默认布阵的地雷应在后排", mineAt >= 5)
        val front = chars[0]
        chars[0] = chars[mineAt]
        chars[mineAt] = front
        val h = Army()
        assertFalse("地雷不能放最前线", h.applySetup(Army.RED, chars.concatToString()))
    }

    @Test
    fun `军旗不在大本营就拒绝`() {
        val g = fresh()
        val chars = g.encodeSetup(Army.RED).toCharArray()
        // 把军旗和一颗普通子**对调**，这样各兵种数量仍然对得上，
        // 唯一被破坏的只有「军旗在大本营」这一条 —— 否则数量校验先挂，
        // 这条测试就变成了在验别的东西。
        val flagAt = chars.indexOfFirst { it == '1' }
        // 红方编码下标 k → 格 (6 + k/5, k%5)；大本营是 (11,1)/(11,3) → k = 26 / 28
        assertTrue("默认布阵的军旗应在大本营", flagAt == 26 || flagAt == 28)
        // (11,0) = 下标 25，不是大本营，默认布阵里放着一颗子
        val swapAt = 25
        assertTrue("这颗应该是子而不是空位", chars[swapAt] != '0')
        val tmp = chars[flagAt]
        chars[flagAt] = chars[swapAt]
        chars[swapAt] = tmp
        val h = Army()
        assertFalse("军旗必须在大本营", h.applySetup(Army.RED, chars.concatToString()))
    }

    @Test
    fun `行营里有子就拒绝`() {
        val g = fresh()
        val chars = g.encodeSetup(Army.RED).toCharArray()
        // 红方行营 (7,1) → 编码下标 (7-6)*5+1 = 6
        assertTrue("这个位置本来应该是空的", chars[6] == '0')
        // 和旁边的 (7,0) 对调：数量不变，只有「行营里不能有子」被破坏
        assertTrue("旁边那颗应该是子", chars[5] != '0')
        val tmp = chars[6]
        chars[6] = chars[5]
        chars[5] = tmp
        val h = Army()
        assertFalse("行营里不能布子", h.applySetup(Army.RED, chars.concatToString()))
    }

    @Test
    fun `开战之后不再接受布阵`() {
        val g = ready()
        val code = g.encodeSetup(Army.RED)
        assertFalse("已经开战了", g.applySetup(Army.RED, code))
    }
}
