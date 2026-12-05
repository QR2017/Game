package com.qr2017.game

import com.qr2017.game.ataxx.Ataxx
import com.qr2017.game.pipes.Pipes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 接水管 + 同化棋的规则层测试。
 *
 * 两个都**不碰 Android**（纯 Kotlin），所以能在 JVM 单测里直接跑。
 * 这正是把规则和 View 分开的目的：0.2.2 中国跳棋把几何写进 View 私有 companion，
 * 结果「画歪了测试也拦不住」。
 */
class PipesAtaxxTest {

    // ==================== 接水管 ====================

    @Test
    fun `每个盘面至少有一条边`() {
        for (seed in 0L until 30L) {
            val g = Pipes(5, seed)
            for (i in 0 until 25) {
                assertTrue("种子 $seed 第 $i 格没有管道", g.mask(i) != 0)
            }
        }
    }

    @Test
    fun `未转乱时一定已解`() {
        // 生成树直接就是解；scramble 一定会转乱，所以这里手工转回去验证
        for (seed in 0L until 20L) {
            val g = Pipes(5, seed)
            for (i in 0 until 25) g.rot[i] = 0
            assertTrue("种子 $seed 原样不算解", g.isSolved())
        }
    }

    @Test
    fun `生成的乱局必有解`() {
        for (seed in 0L until 40L) {
            for (size in 4..7) {
                val g = Pipes(size, seed, if (size >= 6) 0.2 else 0.0)
                assertFalse("种子 $seed 的 ${size}×$size 开局就是解", g.isSolved())
                // 把每格转回去 = 恢复生成时的形状
                for (i in 0 until size * size) g.rot[i] = 0
                assertTrue("种子 $seed 的 ${size}×$size 还原后不是解", g.isSolved())
            }
        }
    }

    @Test
    fun `开口不能落到界外——开局即检测得出`() {
        val g = Pipes(4, 7L)
        g.rot.fill(0)
        assertTrue(g.isSolved())
        // 把左上角的管子硬转一下，必然对不上墙
        g.turn(g.index(0, 0))
        assertFalse(g.isSolved())
    }

    @Test
    fun `旋转换算 90 度四次回到原样`() {
        for (m in 1..15) {
            assertEquals(m, Pipes.rotate(m, 4))
            assertEquals(m, Pipes.rotate(m, 0))
            assertEquals(Pipes.rot90(m), Pipes.rotate(m, 1))
            // 周期 4：转 3 次 = 转 7 次。
            // ⚠ 我第一版写的是 rotate(m,3) == rotate(m,5)，那是拿 3 次比 1 次
            //（5 mod 4 = 1），CI 报 expected:<8> but was:<2> —— 错的是断言，不是代码。
            assertEquals(Pipes.rotate(m, 3), Pipes.rotate(m, 7))
            assertEquals(Pipes.rotate(m, 1), Pipes.rotate(m, 5))
        }
    }

    @Test
    fun `直管只有两种朝向 弯管四种 十字一种`() {
        assertEquals(2, Pipes.distinctRotations(Pipes.N or Pipes.S))
        assertEquals(2, Pipes.distinctRotations(Pipes.E or Pipes.W))
        assertEquals(4, Pipes.distinctRotations(Pipes.N or Pipes.E))
        assertEquals(1, Pipes.distinctRotations(Pipes.N or Pipes.E or Pipes.S or Pipes.W))
        // 三通转四次才回来
        assertEquals(4, Pipes.distinctRotations(Pipes.N or Pipes.E or Pipes.S))
    }

    @Test
    fun `转一下加步数 撤销减回来`() {
        val g = Pipes(5, 11L)
        val before = g.moves
        g.turn(3)
        assertEquals(before + 1, g.moves)
        assertTrue(g.undo())
        assertEquals(before, g.moves)
        // 撤到空为止
        while (g.undo()) { /* 耗光 */ }
        assertFalse(g.undo())
    }

    @Test
    fun `存档往返保真`() {
        for (seed in 0L until 15L) {
            val g = Pipes(6, seed, 0.15)
            g.turn(4); g.turn(9); g.turn(4)
            val s = g.serialize()
            val h = Pipes(6, seed, 0.15)
            assertTrue("种子 $seed 读档失败", h.deserialize(s))
            assertEquals(g.moves, h.moves)
            assertEquals(s, h.serialize())
            // 旋转状态也要一致，否则玩家看到的是另一道题
            for (i in 0 until 36) assertEquals(g.rot[i], h.rot[i])
        }
    }

    @Test
    fun `存档拒绝坏数据`() {
        val g = Pipes(5, 3L)
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("5|3|0.0|0|"))
        assertFalse(g.deserialize("6|3|0.0|0|0000000000000000000000000"))  // 边长不符
        assertFalse(g.deserialize("5|3|0.0|0|0000000000000000000000009"))  // 非法数字
        assertFalse(g.deserialize("5|4|0.0|0|0000000000000000000000000"))  // 种子不符
    }

    @Test
    fun `接通格数不超过总数`() {
        for (seed in 0L until 20L) {
            val g = Pipes(6, seed, 0.2)
            val n = g.connectedCells()
            assertTrue(n in 0..36)
            if (g.isSolved()) assertEquals(36, n)
        }
    }

    @Test
    fun `环很多时也一定能解回`() {
        // loopRatio 高的时候管道会有多条通路，判定只看开口是否对上
        for (seed in 0L until 20L) {
            val g = Pipes(5, seed, 0.5)
            for (i in 0 until 25) g.rot[i] = 0
            assertTrue("种子 $seed 加环后还原不是解", g.isSolved())
        }
    }

    // ==================== 同化棋 ====================

    @Test
    fun `开局四角各一子 红先`() {
        val g = Ataxx()
        // 标准 Ataxx 开局是**四角**各一颗（红左上/右下、蓝右上/左下）。
        // 原来是"正中对角两颗"，先手一手就能吃完对方，见下面那条开局测试。
        assertEquals(2, g.count(Ataxx.P1))
        assertEquals(2, g.count(Ataxx.P2))
        assertEquals(Ataxx.P1, g.turn)
        assertEquals(4, g.at.count { it != Ataxx.EMPTY })
        assertFalse(g.isOver)
    }

    // ==================== 同化棋：开局不许一手定胜负 ====================
    //
    // 0.2.25 之前这里摆的是「正中对角两颗」((2,2) 红 / (3,3) 蓝)，
    // 两颗子只隔一个对角 —— **先手第一手就能把对方同化光**，
    // 15 种着法里有 5 种直接清盘。玩家看到的是「谁先手谁赢」
    // 「选了后手，AI 赢完重开还是立刻赢，切不回来」。
    //
    // 上面那条「开局两子 红先」**红灯不了**这个错：它只数子数，
    // 不管这局还能不能下。所以必须有一条专门断言"开局不是残局"。

    @Test
    fun `开局第一手不可能把对方吃光`() {
        val g = Ataxx()
        val moves = g.movesFor(Ataxx.P1)
        assertTrue("开局应该有很多着法可选", moves.size >= 8)
        for (m in moves) {
            val c = g.copy()
            c.move(m[0], m[1])
            assertFalse(
                "开局第一手就把对方清盘了（${
                    m[0] / Ataxx.SIZE},${m[0] % Ataxx.SIZE} -> ${
                    m[1] / Ataxx.SIZE},${m[1] % Ataxx.SIZE}）—— 开局摆得太近",
                c.isOver && c.count(Ataxx.P2) == 0
            )
        }
    }

    @Test
    fun `开局四角各一颗 双方距离足够远`() {
        val g = Ataxx()
        val n = Ataxx.SIZE - 1
        assertEquals(Ataxx.P1, g.at[0])                    // (0,0)
        assertEquals(Ataxx.P1, g.at[n * Ataxx.SIZE + n])   // (n,n)
        assertEquals(Ataxx.P2, g.at[n])                    // (0,n)
        assertEquals(Ataxx.P2, g.at[n * Ataxx.SIZE])       // (n,0)
    }

    @Test
    fun `先手后手都能正常展开 不会几手就结束`() {
        // 双方都只走"随机合法步"，一局应该有相当长度。
        // 这是"能玩"的底线：开局摆错时这条会直接掉到 1 手。
        for (first in listOf(Ataxx.P1, Ataxx.P2)) {
            val g = Ataxx()
            if (first == Ataxx.P2) {
                // 模拟"玩家选后手"：先手方(AI)先走一跳
                val m = g.movesFor(Ataxx.P1).first()
                g.move(m[0], m[1])
            }
            var plies = 0
            val rnd = kotlin.random.Random(7)
            while (!g.isOver && plies < 200) {
                val ms = g.legal()
                if (ms.isEmpty()) break
                val m = ms[rnd.nextInt(ms.size)]
                g.move(m[0], m[1])
                plies++
            }
            assertTrue("执${if (first == Ataxx.P1) "先" else "后"}手时整局只走了 $plies 手，开局有问题", plies > 20)
        }
    }

    @Test
    fun `落点周围的敌子全部变阵营`() {
        val g = Ataxx()
        g.newGame()
        // 手工摆一个局面：红子在(3,3)，蓝子在(3,4)(4,4)
        g.at.fill(Ataxx.EMPTY)
        g.at[3 * Ataxx.SIZE + 3] = Ataxx.P1
        g.at[3 * Ataxx.SIZE + 4] = Ataxx.P2
        g.at[4 * Ataxx.SIZE + 4] = Ataxx.P2
        // 红从 (3,3) 跳到 (5,3)？不相邻。改走一步到 (3,3)→(4,3)？已占。
        // 用 (3,3) 走到 (3,3) 不行，改为红子在 (2,3) 走到 (3,3)… 但 (3,3) 被占。
        // 直接把红子放到 (2,4)，走一步到 (3,4)？被蓝占。换：红子在 (4,3)，走到 (3,3)。
        g.at[3 * Ataxx.SIZE + 3] = Ataxx.EMPTY
        g.at[4 * Ataxx.SIZE + 3] = Ataxx.P1
        val flipped = g.move(4 * Ataxx.SIZE + 3, 3 * Ataxx.SIZE + 3)
        // (3,3) 周围 8 格里 (3,4)=蓝、(4,4)=蓝 都要变红
        assertEquals(2, flipped)
        assertEquals(Ataxx.P1, g.at[3 * Ataxx.SIZE + 4])
        assertEquals(Ataxx.P1, g.at[4 * Ataxx.SIZE + 4])
        assertEquals(0, g.count(Ataxx.P2))
    }

    @Test
    fun `跳两格合法 跳到一格非法`() {
        val g = Ataxx()
        g.at.fill(Ataxx.EMPTY)
        g.at[0] = Ataxx.P1              // (0,0)
        g.at[Ataxx.SIZE * Ataxx.SIZE - 1] = Ataxx.P2
        assertEquals(-1, g.move(0, 3))               // (0,3) 太远
        assertEquals(-1, g.move(0, Ataxx.SIZE + 2))  // (1,2) 马步，不合法
        val f = g.move(0, 2)                          // (0,2) 跳两格
        assertTrue("跳两格应当合法", f >= 0)
        assertEquals(Ataxx.P1, g.at[2])
    }

    @Test
    fun `对角跳两格合法 马步不合法`() {
        // (0,0) → (2,2) 是沿对角跳两格，合法
        val g = Ataxx()
        g.at.fill(Ataxx.EMPTY)
        g.at[0] = Ataxx.P1
        g.at[Ataxx.SIZE * Ataxx.SIZE - 1] = Ataxx.P2
        assertTrue("对角跳两格应当合法", g.move(0, 2 * Ataxx.SIZE + 2) >= 0)
        assertEquals(Ataxx.P1, g.at[2 * Ataxx.SIZE + 2])

        // (0,0) → (1,2) 是马步，不是直线 → 非法
        val h = Ataxx()
        h.at.fill(Ataxx.EMPTY)
        h.at[0] = Ataxx.P1
        h.at[Ataxx.SIZE * Ataxx.SIZE - 1] = Ataxx.P2
        assertEquals("马步不应合法", -1, h.move(0, Ataxx.SIZE + 2))
        assertEquals("马步不应合法", -1, h.move(0, 2 * Ataxx.SIZE + 1))
    }

    @Test
    fun `子数只增不减 且至少加一`() {
        // 同化棋的核心不变量：**相邻格是复制**，所以每走一步盘上子数至少 +1
        // （距离2 跳跃是移动，子数不变，但会吃掉周围敌子 → 仍然是变子的过程）
        //
        // 这条断言第一版被我写成 `now == prev || now == prev`（恒真），
        // 把「两种走法都当移动」这个真 bug 滤掉了。现在改成真能抓错的。
        val g = Ataxx()
        // 初始子数要从盘面数，不能写死 —— 开局从"两颗"改成"四角四颗"时，
        // 写死的 2 会让整条断言从第一步就错（而且报错信息会指向"复制没生效"，
        // 把人引到完全错误的方向）。
        var prev = g.at.count { it != Ataxx.EMPTY }
        var steps = 0
        var sawCopy = false
        while (!g.isOver && steps < 80) {
            val mv = g.aiMove(2, g.turn) ?: break
            val from = mv[0]
            val to = mv[1]
            val adj = maxOf(
                kotlin.math.abs(from / Ataxx.SIZE - to / Ataxx.SIZE),
                kotlin.math.abs(from % Ataxx.SIZE - to % Ataxx.SIZE)
            ) == 1
            g.move(from, to)
            val now = g.at.count { it != Ataxx.EMPTY }
            if (adj) {
                sawCopy = true
                assertEquals("相邻格是复制，子数应当 +1（第 $steps 步）", prev + 1, now)
            } else {
                assertEquals("跳两格是移动，子数应当不变（第 $steps 步）", prev, now)
            }
            prev = now
            steps++
        }
        assertTrue("模拟里没出现过复制走法，AI 只用跳？", sawCopy)
    }

    @Test
    fun `相邻格落子原格留子`() {
        val g = Ataxx()
        g.at.fill(Ataxx.EMPTY)
        g.at[0] = Ataxx.P1
        g.at[Ataxx.SIZE * Ataxx.SIZE - 1] = Ataxx.P2
        assertEquals(0, g.move(0, 1))
        assertEquals("原格应当还留着子", Ataxx.P1, g.at[0])
        assertEquals(Ataxx.P1, g.at[1])
        assertEquals(2, g.count(Ataxx.P1))
    }

    @Test
    fun `跳两格原格空出`() {
        val g = Ataxx()
        g.at.fill(Ataxx.EMPTY)
        g.at[0] = Ataxx.P1
        g.at[Ataxx.SIZE * Ataxx.SIZE - 1] = Ataxx.P2
        assertEquals(0, g.move(0, 2))
        assertEquals("跳跃应当空出原格", Ataxx.EMPTY, g.at[0])
        assertEquals(Ataxx.P1, g.at[2])
        assertEquals(1, g.count(Ataxx.P1))
    }

    @Test
    fun `一方无子即结束`() {
        val g = Ataxx()
        g.at.fill(Ataxx.EMPTY)
        g.at[0] = Ataxx.P1
        g.at[2] = Ataxx.P2      // (0,2)
        // 红在 (0,0)，跳到 (0,2) 的位置被占；改走 (0,1)，然后吃 (0,2)
        assertTrue(g.move(0, 1) >= 1)
        assertEquals(0, g.count(Ataxx.P2))
        assertTrue(g.isOver)
        assertEquals(Ataxx.P1, g.winner)
    }

    @Test
    fun `AI 总能给出合法步`() {
        for (lv in 0..3) {
            val g = Ataxx()
            repeat(30) {
                if (g.isOver) return@repeat
                val mv = g.aiMove(lv, g.turn)
                if (mv == null) return@repeat
                assertTrue("lv$lv AI 给了非法步", g.move(mv[0], mv[1]) >= 0)
            }
        }
    }

    @Test
    fun `搜索档不输给随机档`() {
        // 用 depth 2（普通档）而不是 depth 4 跑对奕：
        // 困难档一轮要展开几万个节点，8 轮 × 几十手会拖垮 CI；
        // 这条测的是「搜索确实起作用」，depth 2 就足以区分。
        var wins = 0
        val rounds = 4
        repeat(rounds) {
            val g = Ataxx()
            var guard = 0
            while (!g.isOver && guard < 120) {
                val lv = if (g.turn == Ataxx.P1) 2 else 0
                val mv = g.aiMove(lv, g.turn) ?: break
                g.move(mv[0], mv[1])
                guard++
            }
            if (g.winner == Ataxx.P1) wins++
        }
        assertTrue("搜索档 $wins/$rounds 胜随机档，太少", wins >= 3)
    }

    @Test
    fun `同化棋存档往返保真`() {
        val g = Ataxx()
        repeat(6) {
            val mv = g.aiMove(2, g.turn) ?: return@repeat
            g.move(mv[0], mv[1])
        }
        val s = g.serialize()
        val h = Ataxx()
        assertTrue("读档失败", h.deserialize(s))
        assertEquals(s, h.serialize())
        assertEquals(g.turn, h.turn)
        assertEquals(g.count(Ataxx.P1), h.count(Ataxx.P1))
        assertEquals(g.moves1, h.moves1)
    }

    @Test
    fun `同化棋存档拒绝坏数据`() {
        val g = Ataxx()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|false|0|0|0|-1|"))
        assertFalse(g.deserialize("9|false|0|0|0|-1|00000000000000000000000000000000000000000000000"))
        assertFalse(g.deserialize("1|false|0|0|0|-1|" + "0".repeat(Ataxx.CELLS)))  // 全空
    }

    @Test
    fun `AI 落子后步数正确累加`() {
        val g = Ataxx()
        val mv = g.aiMove(1, Ataxx.P1)!!
        assertEquals(0, g.moves1)
        g.move(mv[0], mv[1])
        assertEquals(1, g.moves1)
        assertEquals(0, g.moves2)
        assertEquals(Ataxx.P2, g.turn)
    }

    @Test
    fun `在游戏列表里注册了且能用`() {
        val pipes = Games.byId(Games.ID_PIPES)
        assertNotNull("接水管没注册", pipes)
        assertTrue("接水管没标 ready", pipes!!.ready)
        assertTrue("接水管应当进排行榜", Games.withRecords.any { it.id == Games.ID_PIPES })

        val ataxx = Games.byId(Games.ID_ATAXX)
        assertNotNull("同化棋没注册", ataxx)
        assertTrue(ataxx!!.ready)
        assertTrue("同化棋应当在动脑/对弈分类", ataxx.cat == Games.Cat.BOARD)
        // 三档 AI 各一份榜
        assertEquals(3, ataxx.boards.size)
    }

    @Test
    fun `玩法说明都写了`() {
        assertTrue(Games.rulesOf(Games.ID_PIPES).size >= 5)
        assertTrue(Games.rulesOf(Games.ID_ATAXX).size >= 5)
    }

    @Test
    fun `接水管成绩是过关数 越多越好`() {
        val info = Games.byId(Games.ID_PIPES)!!
        assertFalse("过关数越多越好", info.lowerIsBetter)
        assertEquals("关", info.unit)
    }
}
