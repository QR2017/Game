package com.qr2017.game

import com.qr2017.game.connect6.Connect6
import com.qr2017.game.quoridor.Quoridor
import com.qr2017.game.santorini.Santorini
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 六子棋 / 步步围 / 圣托里尼 三款新棋的规则层。
 *
 * 全是纯 Kotlin，不碰 Android，所以能在 JVM 单测里直接跑。
 * 编译在 CI 上做（容器 1 核，本地跑 Gradle 会 OOM 打挂网关）。
 *
 * 这些用例刻意只依赖**规则层公开接口**，不动 View —— View 在 JVM 单测里
 * 实例化不了（`Canvas`/`Paint` 都要 Android 运行时），碰了就是白费。
 */
class NewBoardGamesTest {

    // ==================== 六子棋 ====================

    @Test
    fun `六子棋黑先只落一子`() {
        val g = Connect6()
        assertEquals("开局轮到黑", Connect6.BLACK, g.turn)
        assertEquals("首手只落一颗", 1, g.stonesLeft)
        assertTrue(g.place(9, 9))
        assertEquals("落完该换白", Connect6.WHITE, g.turn)
        assertEquals("之后每回合两颗", 2, g.stonesLeft)
    }

    /**
     * 一回合两颗不换手 —— 联机时最容易判错的地方。
     *
     * 如果哪一层偷懒数着法奇偶，这一步之后就会认为「该对方了」。
     */
    @Test
    fun `六子棋一回合两颗不换手`() {
        val g = Connect6()
        assertTrue(g.place(9, 9))          // 黑 1/1 → 换白
        assertTrue(g.place(0, 0))          // 白 1/2
        assertEquals("白还有一颗", 1, g.stonesLeft)
        assertEquals("还是白的回合", Connect6.WHITE, g.turn)
        assertTrue("白应该还能下", g.isMyTurnSeat(1))
        assertFalse("黑这时候不该能下", g.isMyTurnSeat(0))
        assertTrue(g.place(0, 1))          // 白 2/2 → 换黑
        assertEquals("白落满两颗换黑", Connect6.BLACK, g.turn)
        assertEquals(2, g.stonesLeft)
    }

    @Test
    fun `六子棋连成六子判胜`() {
        val g = Connect6()
        for (c in 0..4) g.board[5 * g.size + c] = Connect6.BLACK
        assertTrue(g.place(5, 5))
        assertEquals(Connect6.BLACK, g.winner)
        assertTrue(g.isOver)
        assertEquals("终局后配额清零", 0, g.stonesLeft)
    }

    /** 五子棋里五连就赢，这里五连**不算** —— 差一个就是差一个。 */
    @Test
    fun `六子棋五连不算赢`() {
        val g = Connect6()
        for (c in 0..3) g.board[5 * g.size + c] = Connect6.BLACK
        assertTrue(g.place(5, 4))
        assertEquals("五连不该判胜", 0, g.winner)
        assertFalse(g.isOver)
    }

    /** 四个方向都要能判胜，不能只测横的。 */
    @Test
    fun `六子棋斜向连六也判胜`() {
        val g = Connect6()
        assertTrue(g.place(0, 0))      // 黑 1 颗 → 换白
        assertTrue(g.place(3, 3))
        assertTrue(g.place(4, 4))
        assertTrue(g.place(1, 0))      // 黑 2、3
        assertTrue(g.place(2, 0))
        assertTrue(g.place(5, 5))
        assertTrue(g.place(6, 6))
        assertTrue(g.place(0, 1))      // 黑 4、5
        assertTrue(g.place(0, 2))
        assertTrue(g.place(7, 7))      // 白 5 连
        assertEquals("白已五连", 5, g.countRun(7, 7, Connect6.WHITE))
        assertTrue("白应能斜向补到六连", g.place(8, 8))
        assertEquals(Connect6.WHITE, g.winner)
    }

    @Test
    fun `六子棋占位和越界都拒绝`() {
        val g = Connect6()
        assertTrue(g.place(0, 0))
        assertFalse("占位不能下", g.place(0, 0))
        assertFalse("负数越界", g.place(-1, 0))
        assertFalse("上界越界", g.place(0, g.size))
    }

    @Test
    fun `六子棋存档往返`() {
        val g = Connect6()
        g.place(9, 9)
        g.place(0, 0)
        val h = Connect6()
        assertTrue(h.deserialize(g.serialize()))
        assertEquals(g.turn, h.turn)
        assertEquals(g.stonesLeft, h.stonesLeft)
        assertEquals(g.placed, h.placed)
        for (i in g.board.indices) assertEquals("格 $i", g.board[i], h.board[i])
    }

    @Test
    fun `六子棋存档拒绝坏数据`() {
        val g = Connect6()
        assertFalse("段数不对", g.deserialize("1|2|3"))
        assertFalse("尺寸不对", g.deserialize("15|1|2|0|0|1|0|" + "0".repeat(225)))
        assertFalse("格子串长度不对", g.deserialize("19|1|2|0|0|1|0|01"))
        // 声明白 2 颗，实际一颗都没有 —— 计数对不上必须拒绝
        assertFalse("子数对不上", g.deserialize("19|1|2|0|0|1|2|" + "0".repeat(360) + "1"))
    }

    /**
     * 对手已经五连（差一颗成六）时必须堵。
     *
     * 这里顺手把黑子摆得**不连片**，否则黑自己也有五连、
     * AI 会去连自己的 —— 那是对的，但会让这条用例测不到「堵」。
     */
    @Test
    fun `六子棋 AI 会堵对手的六连`() {
        val g = Connect6()
        // 黑 1 + 2 + 2 = 5 颗，散在四角
        assertTrue(g.place(0, 0))
        assertTrue(g.place(5, 1))
        assertTrue(g.place(5, 2))
        assertTrue(g.place(10, 0))
        assertTrue(g.place(12, 0))
        assertTrue(g.place(5, 3))
        assertTrue(g.place(5, 4))
        assertTrue(g.place(0, 18))
        assertTrue(g.place(12, 18))
        assertTrue(g.place(5, 5))
        assertTrue(g.place(15, 15))
        assertEquals("轮到黑", Connect6.BLACK, g.turn)
        assertEquals("白已五连", 5, g.countRun(5, 3, Connect6.WHITE))

        val m = g.aiMove(2, Connect6.BLACK)
        assertTrue("AI 该堵在 (5,0) 或 (5,6)，实际 $m", m == 5 * 19 + 0 || m == 5 * 19 + 6)
    }

    @Test
    fun `六子棋 AI 会直接连六取胜`() {
        val g = Connect6()
        assertTrue(g.place(5, 0))
        assertTrue(g.place(0, 0))
        assertTrue(g.place(0, 1))
        assertTrue(g.place(5, 1))
        assertTrue(g.place(5, 2))
        assertTrue(g.place(0, 2))
        assertTrue(g.place(0, 3))
        assertTrue(g.place(5, 3))
        assertTrue(g.place(5, 4))
        assertTrue(g.place(15, 0))
        assertTrue(g.place(15, 1))
        assertEquals("轮到黑", Connect6.BLACK, g.turn)

        val m = g.aiMove(0, Connect6.BLACK)
        assertEquals("能连六就一定要连", 5 * 19 + 5, m)
    }

    // ==================== 步步围 ====================

    @Test
    fun `步步围开局两子都在正中`() {
        val g = Quoridor()
        assertEquals(Quoridor.startCell(Quoridor.P0), g.pawn[Quoridor.P0])
        assertEquals(Quoridor.startCell(Quoridor.P1), g.pawn[Quoridor.P1])
        assertEquals("先手在下", 8, Quoridor.rowOf(g.pawn[Quoridor.P0]))
        assertEquals("后手在上", 0, Quoridor.rowOf(g.pawn[Quoridor.P1]))
        assertEquals(Quoridor.WALLS, g.wallsLeft[0])
        assertEquals(Quoridor.WALLS, g.wallsLeft[1])
    }

    @Test
    fun `步步围走到对方底线即胜`() {
        val g = Quoridor()
        // 手工摆成「先手差一步就到顶」
        val p0 = Quoridor.idxOf(1, 4)
        val p1 = Quoridor.idxOf(8, 0)
        assertTrue(
            g.deserialize(
                "1|0|-1|20|10|10|$p0|$p1|" + "0".repeat(64) + "|" + "0".repeat(64)
            )
        )
        assertFalse(g.isOver)
        assertTrue("再走一格就该赢", g.movePawn(Quoridor.idxOf(0, 4)))
        assertTrue(g.isOver)
        assertEquals(Quoridor.P0, g.winner)
        assertEquals(21, g.plies)
    }

    @Test
    fun `步步围后手走到自己底线也判胜`() {
        val g = Quoridor()
        val p0 = Quoridor.idxOf(4, 0)
        val p1 = Quoridor.idxOf(7, 4)
        assertTrue(
            g.deserialize(
                "1|1|-1|30|9|10|$p0|$p1|" + "0".repeat(64) + "|" + "0".repeat(64)
            )
        )
        assertTrue(g.movePawn(Quoridor.idxOf(8, 4)))
        assertEquals(Quoridor.P1, g.winner)
    }

    /**
     * 把对手彻底封死的墙必须被拒。
     *
     * 这是 Quoridor 唯一一条「有全局性质」的规则，也是新手最容易漏的：
     * 只看「这块墙的位置有没有重叠」，不查连通性，就能一路砌过去把人闷死。
     */
    @Test
    fun `步步围封死对手的墙必须被拒`() {
        val g = Quoridor()
        g.pawn[Quoridor.P0] = Quoridor.idxOf(4, 4)
        // 北、南、东三面先砌好（直接写数组，绕过槽位检查，只留西面给 placeWall 试）
        g.hWall[3 * 8 + 3] = true   // 北：压在 3/4 行之间，覆盖第 3、4 列
        g.hWall[4 * 8 + 4] = true   // 南：压在 4/5 行之间，覆盖第 4、5 列
        g.vWall[4 * 8 + 4] = true   // 东：压在 4/5 列之间，覆盖第 4、5 行

        assertTrue("西面还通着，能走到顶", g.distanceToGoal(Quoridor.P0) > 0)
        assertFalse("最后一堵墙会把 P0 闷死，必须拒", g.placeWall(false, 4, 3))
        assertTrue("被拒后双方都还得有路", g.bothConnected())
        assertEquals("被拒不该扣墙", Quoridor.WALLS, g.wallsLeft[Quoridor.P0])
        assertEquals("被拒不该算一手", 0, g.plies)

        // 手工补上西面，确认四面围死之后 BFS 真的报「无路」
        g.vWall[4 * 8 + 3] = true
        assertEquals(-1, g.distanceToGoal(Quoridor.P0))
        assertFalse(g.bothConnected())
    }

    @Test
    fun `步步围放墙会扣墙并换手`() {
        val g = Quoridor()
        assertTrue(g.placeWall(true, 3, 3))
        assertEquals(Quoridor.WALLS - 1, g.wallsLeft[Quoridor.P0])
        assertEquals(Quoridor.WALLS, g.wallsLeft[Quoridor.P1])
        assertEquals("放完换人", Quoridor.P1, g.turn)
        assertEquals(1, g.plies)
        assertTrue(g.hWall[3 * 8 + 3])
    }

    @Test
    fun `步步围重叠与交叉的墙都放不下`() {
        val g = Quoridor()
        assertTrue(g.placeWall(true, 3, 3))
        assertTrue(g.movePawn(g.pawnTargets(g.turn).first()))   // 换回先手
        assertEquals(Quoridor.P0, g.turn)
        assertFalse("同一格重复放", g.placeWall(true, 3, 3))
        assertFalse("同坐标的十字交叉", g.placeWall(false, 3, 3))
        assertFalse("相邻格重叠（横墙 (3,2) 与 (3,3) 共用一列）", g.placeWall(true, 3, 2))
        assertFalse("越界槽位", g.placeWall(true, 8, 0))
    }

    @Test
    fun `步步围墙用完就不能再放`() {
        val g = Quoridor()
        // 把先手剩下的墙直接清零，模拟「墙用光了」
        g.wallsLeft[Quoridor.P0] = 0
        assertFalse("没墙了不该能放", g.placeWall(true, 3, 3))
    }

    @Test
    fun `步步围跳过对手`() {
        val g = Quoridor()
        g.pawn[0] = Quoridor.idxOf(4, 4)
        g.pawn[1] = Quoridor.idxOf(3, 4)
        val targets = g.pawnTargets(0)
        assertTrue("应该能跳过对手到 (2,4)", targets.contains(Quoridor.idxOf(2, 4)))
        assertFalse("不能落在对手身上", targets.contains(Quoridor.idxOf(3, 4)))
    }

    @Test
    fun `步步围存档往返`() {
        val g = Quoridor()
        assertTrue(g.placeWall(true, 3, 3))
        assertTrue(g.movePawn(g.pawnTargets(g.turn).first()))
        val h = Quoridor()
        assertTrue(h.deserialize(g.serialize()))
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
        assertEquals(g.winner, h.winner)
        assertEquals(g.pawn[0], h.pawn[0])
        assertEquals(g.pawn[1], h.pawn[1])
        assertEquals(g.wallsLeft[0], h.wallsLeft[0])
        for (i in 0 until 64) {
            assertTrue("h$i 不一致", g.hWall[i] == h.hWall[i])
            assertTrue("v$i 不一致", g.vWall[i] == h.vWall[i])
        }
    }

    @Test
    fun `步步围 token 三种形态`() {
        val g = Quoridor()
        val to = g.pawnTargets(0).first()
        assertTrue(g.play("p${Quoridor.rowOf(to)},${Quoridor.colOf(to)}"))
        assertEquals(Quoridor.P1, g.turn)
        assertTrue(g.play("h5,5"))
        assertEquals(Quoridor.WALLS - 1, g.wallsLeft[Quoridor.P1])
        assertFalse("未知前缀", g.play("x1,2"))
        assertFalse("段数不对", g.play("p1"))
        assertFalse("走不合法", g.play("p0,0"))
    }

    // ==================== 圣托里尼 ====================

    @Test
    fun `圣托里尼开局四工人各就各位`() {
        val g = Santorini()
        assertEquals(2, g.workerCells(Santorini.P0).size)
        assertEquals(2, g.workerCells(Santorini.P1).size)
        for (i in 0 until Santorini.CELLS) assertEquals("开局全平地 $i", 0, g.height[i])
        assertEquals(Santorini.P0, g.turn)
        assertEquals(0, g.plies)
    }

    @Test
    fun `圣托里尼从二层走到三层即胜`() {
        val g = Santorini()
        val from = g.workerCells(Santorini.P0).first()
        val to = g.moveTargets(from).first()
        // 工人站在第 2 层，落点是第 3 层 —— 这是唯一的胜利形态
        g.height[from] = 2
        g.height[to] = Santorini.WIN_LEVEL
        assertTrue(g.play(from, to, -1))
        assertEquals(Santorini.P0, g.winner)
        assertTrue(g.isOver)
    }

    @Test
    fun `圣托里尼只能升高一层`() {
        val g = Santorini()
        val from = g.workerCells(Santorini.P0).first()
        val to = g.moveTargets(from).first()
        g.height[to] = 2   // 自己在第 0 层，不能一步上 2 层
        assertFalse("不能一步升两层", g.moveTargets(from).contains(to))
        g.height[to] = 1
        assertTrue("升一层可以", g.moveTargets(from).contains(to))
    }

    @Test
    fun `圣托里尼穹顶不能站也不能再造`() {
        val g = Santorini()
        val from = g.workerCells(Santorini.P0).first()
        val to = g.moveTargets(from).first()
        g.height[to] = Santorini.DOME
        assertFalse("穹顶不可进入", g.moveTargets(from).contains(to))
        assertFalse("穹顶不能再加高", g.buildTargets(from).contains(to))
    }

    @Test
    fun `圣托里尼非胜利手必须带合法建造点`() {
        val g = Santorini()
        val from = g.workerCells(Santorini.P0).first()
        val to = g.moveTargets(from).first()
        assertFalse("缺建造点应整手作废", g.play(from, to, -1))
        // 作废要完全回滚：工人还在原处，手数不动，轮次不变
        var pos = -1
        for (i in 0 until Santorini.CELLS) if (g.worker[i] == 0) pos = i
        assertEquals("工人必须回原位", from, pos)
        assertEquals("手数不该增加", 0, g.plies)
        assertEquals("轮次不该变", Santorini.P0, g.turn)
        for (i in 0 until Santorini.CELLS) assertEquals("楼层不该变 $i", 0, g.height[i])
    }

    @Test
    fun `圣托里尼建造让高度加一`() {
        val g = Santorini()
        val from = g.workerCells(Santorini.P0).first()
        val to = g.moveTargets(from).first()
        val b = g.buildTargets(to).first()
        val before = g.height[b]
        assertTrue(g.play(from, to, b))
        assertEquals(before + 1, g.height[b])
        assertEquals("工人已经挪走", -1, g.worker[from])
        assertEquals(Santorini.P1, g.turn)
    }

    @Test
    fun `圣托里尼对手无路可走就判负`() {
        val g = Santorini()
        sealAll(g, Santorini.P1)
        assertFalse("P1 应已无路", g.hasMove(Santorini.P1))
        assertTrue("P0 还有路", g.hasMove(Santorini.P0))
    }

    /** 把某一方的两个工人四周全封成穹顶。 */
    private fun sealAll(g: Santorini, seat: Int) {
        for (cell in g.workerCells(seat)) {
            val r = cell / Santorini.SIZE
            val c = cell % Santorini.SIZE
            for (dr in -1..1) for (dc in -1..1) {
                if (dr == 0 && dc == 0) continue
                val rr = r + dr
                val cc = c + dc
                if (rr !in 0 until Santorini.SIZE || cc !in 0 until Santorini.SIZE) continue
                val i = rr * Santorini.SIZE + cc
                if (g.worker[i] < 0) g.height[i] = Santorini.DOME
            }
        }
    }

    @Test
    fun `圣托里尼存档往返`() {
        val g = Santorini()
        val from = g.workerCells(Santorini.P0).first()
        val to = g.moveTargets(from).first()
        val b = g.buildTargets(to).first()
        assertTrue(g.play(from, to, b))
        val h = Santorini()
        assertTrue(h.deserialize(g.serialize()))
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
        assertEquals(g.winner, h.winner)
        for (i in 0 until Santorini.CELLS) {
            assertEquals("h$i", g.height[i], h.height[i])
            assertEquals("w$i", g.worker[i], h.worker[i])
        }
    }

    @Test
    fun `圣托里尼存档拒绝丢掉工人`() {
        val g = Santorini()
        val parts = g.serialize().split('|').toMutableList()
        // 把两个 P0 工人抹掉 —— 四个工人必须一个不少
        parts[4] = parts[4].replace('0', '.').replace('1', '.')
        assertFalse("工人少一个就该拒绝", g.deserialize(parts.joinToString("|")))
    }

    @Test
    fun `圣托里尼存档拒绝坏楼层`() {
        val g = Santorini()
        val parts = g.serialize().split('|').toMutableList()
        val hs = parts[3].toCharArray()
        hs[0] = '7'          // 超过穹顶
        parts[3] = String(hs)
        assertFalse("楼层超上限应拒绝", g.deserialize(parts.joinToString("|")))
    }

    @Test
    fun `圣托里尼 AI 会直接登顶`() {
        val g = Santorini()
        // 必须先把工人抬到第 2 层，才可能一步踩上第 3 层 ——
        // 0 层直接跳 3 层是不合法的（一次只能升一层）。
        val from = g.workerCells(Santorini.P0).first()
        g.height[from] = 2
        val to = g.moveTargets(from).first()
        g.height[to] = Santorini.WIN_LEVEL

        val mv = g.aiMove(2, Santorini.P0)!!
        assertEquals("AI 必须抓一步登顶", to, mv[1])
        assertEquals("胜利手不带建造", -1, mv[2])
    }

    @Test
    fun `圣托里尼 AI 无路可走返回 null`() {
        val g = Santorini()
        sealAll(g, Santorini.P0)
        assertNull("P0 无路，AI 该返回 null", g.aiMove(2, Santorini.P0))
    }

    /**
     * 0.2.22 的崩溃防线：任何合法高度算出来的台阶下标都不能越界。
     *
     * 真机表现是「圣托里尼突然退回游戏页」—— 进程被
     * ArrayIndexOutOfBoundsException 打死，系统重新拉起 App。
     * 当时 View 里 `for (t in 0 until h)` + `if (t >= DOME)` 而 TIER 只有 3 档，
     * 4 层的穹顶格子读到 TIER[3] 就崩。穹顶在正常对局里必然出现（AI 会主动封顶堵人），
     * 所以这不是罕见 corner case，是每局迟早会踩到的。
     */
    @Test
    fun `圣托里尼任何高度都画得出台阶`() {
        val g = Santorini()
        for (h in 0..Santorini.DOME) {
            val slots = Santorini.tierSlots(h)
            for (t in slots) {
                assertTrue(
                    "高度 $h 的台阶下标 $t 越界（调色板只有 ${Santorini.STONE_TIERS} 档）",
                    t in 0 until Santorini.STONE_TIERS
                )
            }
        }
    }

    @Test
    fun `圣托里尼台阶档数等于穹顶前的高度数`() {
        // 1/2/3 层各一档颜色，4 层是穹顶单独一种画法
        assertEquals(3, Santorini.STONE_TIERS)
        val g = Santorini()
        assertEquals("平地不画台阶", 0, Santorini.tierSlots(0).count())
        assertEquals(1, Santorini.tierSlots(1).count())
        assertEquals(3, Santorini.tierSlots(3).count())
        // 穹顶那格台阶只画到底，不会多画
        assertEquals(3, Santorini.tierSlots(Santorini.DOME).count())
    }

    @Test
    fun `圣托里尼穹顶判定`() {
        val g = Santorini()
        assertFalse(Santorini.isDome(0))
        assertFalse(Santorini.isDome(Santorini.WIN_LEVEL))
        assertTrue(Santorini.isDome(Santorini.DOME))
    }

    /**
     * 真打一整局，每走一手都验一次「当前所有格子的台阶都能画」。
     *
     * 上面那条只测了 0..4 五个静态值；这条是把真实对局跑一遍 ——
     * 只要哪一手造出了绘制层算不出来的高度，这里就红。
     */
    @Test
    fun `圣托里尼整局中每一步都画得出台阶`() {
        val g = Santorini()
        var guard = 0
        while (!g.isOver && guard++ < 400) {
            val mv = g.aiMove(2, g.turn) ?: break
            assertTrue("AI 给的手必须合法", g.play(mv[0], mv[1], mv[2]))
            for (i in 0 until Santorini.CELLS) {
                val h = g.height[i]
                assertTrue("高度 $h 超范围", h in 0..Santorini.DOME)
                for (t in Santorini.tierSlots(h)) {
                    assertTrue("第 $i 格高度 $h 画到第 $t 档 → 越界", t < Santorini.STONE_TIERS)
                }
            }
        }
        assertTrue("这一局应该真的下完了", g.isOver || guard >= 400)
    }

    /** 别人的回合不许插手。 */
    @Test
    fun `圣托里尼 AI 不该替对手出手`() {
        val g = Santorini()
        assertNull("轮到 P0 时问 P1 应得 null", g.aiMove(2, Santorini.P1))
    }
}
