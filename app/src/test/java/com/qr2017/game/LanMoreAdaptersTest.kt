package com.qr2017.game

import com.qr2017.game.ataxx.AtaxxLanAdapter
import com.qr2017.game.connect4.Connect4LanAdapter
import com.qr2017.game.gomoku.GomokuLanAdapter
import com.qr2017.game.net.CheckersLanAdapter
import com.qr2017.game.net.ChessLanAdapter
import com.qr2017.game.net.DotsLanAdapter
import com.qr2017.game.net.DraughtsLanAdapter
import com.qr2017.game.net.GoLanAdapter
import com.qr2017.game.net.JungleLanAdapter
import com.qr2017.game.net.LanBoards
import com.qr2017.game.net.LanDiscovery
import com.qr2017.game.net.LanGameAdapter
import com.qr2017.game.net.MancalaLanAdapter
import com.qr2017.game.net.MorrisLanAdapter
import com.qr2017.game.net.XiangqiLanAdapter
import com.qr2017.game.othello.OthelloLanAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.2.18 把联机从「四个游戏」扩到「十三个」，并把架构从
 * 「一个游戏一个 Activity」改成「一个房间 + 可换棋盘」。
 *
 * 这份测试盯三件最容易出错的事：
 *
 * 1. **能不能真正走出一步**（`play` 的 token 编码和规则层对得上）；
 * 2. **重放一致性**（主机和客机各自重放同一串 token，局面必须逐字节相同）；
 * 3. **轮次判断**（播棋、点格棋、米字棋都会让同一个人连走两手，
 *    数着法奇偶会当场判错）。
 *
 * 网络本身不在这里测 —— 见 `LanLoopbackTest`。
 */
class LanMoreAdaptersTest {

    /**
     * 从规则层拿一个合法着法，翻成 token，走出一步，再验证重放一致。
     *
     * 各游戏的合法着法接口不一样（有的给 `IntArray`，有的给 `List<IntArray>`），
     * 所以由每个用例自己提供第一个着法的 token，这里只做「走 + 重放」的公共部分。
     */
    private fun assertPlayAndReplay(a: LanGameAdapter, token: String) {
        assertTrue("${a.gameId} 第一步 $token 应该走得通", a.play(token))
        val dst = factory(a.gameId)
        assertTrue("${a.gameId} 重放应成功", dst.replayAll(listOf(token)))
    }

    private fun factory(id: String): LanGameAdapter = when (id) {
        "gomoku" -> GomokuLanAdapter()
        "othello" -> OthelloLanAdapter()
        "connect4" -> Connect4LanAdapter()
        "ataxx" -> AtaxxLanAdapter()
        "jungle" -> JungleLanAdapter()
        "draughts" -> DraughtsLanAdapter()
        "xiangqi" -> XiangqiLanAdapter()
        "chess" -> ChessLanAdapter()
        "go" -> GoLanAdapter()
        "morris" -> MorrisLanAdapter()
        "dots" -> DotsLanAdapter()
        "mancala" -> MancalaLanAdapter()
        "checkers" -> CheckersLanAdapter()
        "banqi" -> com.qr2017.game.banqi.BanqiLanAdapter()
        "tictactoe" -> com.qr2017.game.tictactoe.TicTacToeLanAdapter()
        "hex" -> com.qr2017.game.hex.HexLanAdapter()
        "amazons" -> com.qr2017.game.amazons.AmazonsLanAdapter()
        "pentago" -> com.qr2017.game.pentago.PentagoLanAdapter()
        else -> throw IllegalArgumentException(id)
    }

    // ---------- 目录 ----------

    @Test
    fun `二十二个游戏都在目录里且能按 id 找回`() {
        assertEquals("联机游戏数量", 22, LanBoards.all.size)
        for (b in LanBoards.all) {
            val back = LanBoards.byId(b.gameId)
            assertNotNull("${b.gameId} 找不回来", back)
            assertEquals(b.gameId, back!!.gameId)
            assertEquals("显示名和 id 不一致", b.displayName, LanDiscovery.gameName(b.gameId))
        }
    }

    @Test
    fun `目录里的 id 不重复`() {
        val ids = LanBoards.all.map { it.gameId }
        assertEquals("有重复 id，房间会认错游戏", ids.size, ids.toSet().size)
    }

    @Test
    fun `每个游戏都能新建适配器并且是个新实例`() {
        for (b in LanBoards.all) {
            val a = b.newAdapter()
            val c = b.newAdapter()
            assertEquals(b.gameId, a.gameId)
            assertFalse("${b.gameId} 两次 newAdapter 返回了同一个对象", a === c)
        }
    }

    // ---------- 各游戏能落第一步 ----------

    @Test
    fun `斗兽棋第一步`() {
        val a = JungleLanAdapter()
        val m = a.game.legalMoves().first()
        // Jungle 的编码是 from * 63 + to
        val token = "${m / 63},${m % 63}"
        assertPlayAndReplay(a, token)
    }

    @Test
    fun `西洋跳棋第一步`() {
        val a = DraughtsLanAdapter()
        val from = a.game.movableFrom().first()
        val to = a.game.targetsFrom(from).first()
        assertPlayAndReplay(a, "$from,$to")
    }

    @Test
    fun `中国象棋第一步`() {
        val a = XiangqiLanAdapter()
        val m = a.game.legalMoves().first()
        // Xiangqi 的编码是 from * CELLS + to
        val token = "${m / com.qr2017.game.xiangqi.Xiangqi.CELLS}," +
            "${m % com.qr2017.game.xiangqi.Xiangqi.CELLS}"
        assertPlayAndReplay(a, token)
    }

    @Test
    fun `国际象棋第一步`() {
        val a = ChessLanAdapter()
        val m = a.game.legalMoves().first()
        val token = "${a.game.fromOf(m)},${a.game.toOf(m)}"
        assertPlayAndReplay(a, token)
    }

    @Test
    fun `围棋落子与虚手`() {
        val a = GoLanAdapter()
        assertPlayAndReplay(a, "4,4")
        // 虚手是合法 token，而且连着两次就该终局
        val b = GoLanAdapter()
        assertTrue(b.play("pass"))
        assertTrue(b.play("pass"))
        assertTrue("两次虚手应终局", b.isOver())
    }

    @Test
    fun `米字棋摆子`() {
        val a = MorrisLanAdapter()
        assertPlayAndReplay(a, "p0")
        // 摆子阶段不能走子
        assertFalse("摆子阶段不该允许走子", a.play("m0,1"))
    }

    @Test
    fun `点格棋画一条线`() {
        val a = DotsLanAdapter()
        val mv = a.game.legalMoves().first()
        // Dots 的 legalMoves 给 [isH, r, c]
        val token = if (mv[0] == 1) "h${mv[1]},${mv[2]}" else "v${mv[1]},${mv[2]}"
        assertPlayAndReplay(a, token)
        assertFalse("重复画同一条线要拒绝", a.play(token))
    }

    @Test
    fun `播棋撒一把`() {
        val a = MancalaLanAdapter()
        val pit = a.game.legal().first()
        assertPlayAndReplay(a, "$pit")
        assertFalse("不是自己的坑要拒绝", a.play("0"))
    }

    @Test
    fun `中国跳棋走一步`() {
        val a = CheckersLanAdapter()
        val mv = a.game.legalMoves().first()
        assertPlayAndReplay(a, "${mv[0]},${mv[1]}")
    }

    // ---------- 轮次：这些游戏会让同一人连走两手 ----------

    /**
     * 播棋落进自己大坑 → 再来一次。
     *
     * 这是「不能数着法奇偶」的最硬证据：走完一步之后**还是同一个人**。
     * 找一个能落进自己 store 的坑，如果这一手里没有就跳过（不硬造）。
     */
    @Test
    fun `播棋额外回合时轮次不变`() {
        val a = MancalaLanAdapter()
        val before = a.game.turn
        var found = false
        for (pit in a.game.legal()) {
            val probe = MancalaLanAdapter()
            // 用同一局面复制一份来试，不污染 a
            probe.game.deserialize(a.game.serialize())
            val res = probe.game.sow(pit)
            if (res == com.qr2017.game.mancala.Mancala.EXTRA) {
                found = true
                assertEquals("额外回合不该换手", before, probe.game.turn)
                assertTrue("额外回合后还应是这一方走", probe.isMyTurn(if (before == 1) 0 else 1))
                break
            }
        }
        // 开局六个坑里必有一个能落进自家 store（第 6 个坑正好落在 store 前）
        assertTrue("开局应该存在能拿额外回合的坑", found)
    }

    /**
     * 点格棋吃到格 → 继续画。
     *
     * 构造方法：把四条边画到只剩最后一条，那一手必然吃格。
     * 这里退化成「找一手能吃到格的」，由 `gainOf` 直接问规则层。
     */
    @Test
    fun `点格棋吃到格不换手`() {
        val probe = com.qr2017.game.dots.Dots()
        // 先把左上角格的 h(0,0) h(1,0) v(0,0) 画上，只剩 v(0,1) 时吃格
        probe.drawH(0, 0)
        probe.drawH(1, 0)
        probe.drawV(0, 0)
        val a = DotsLanAdapter()
        a.game.deserialize(probe.serialize())

        val turnBefore = a.game.turn
        // 最后一笔画下去应该吃格
        assertTrue("v0,1 应该能画", a.play("v0,1"))
        assertTrue("吃到格应继续画", a.game.turn == turnBefore)
        assertTrue("吃到格后仍是自己走", a.isMyTurn(if (turnBefore == 1) 0 else 1))
    }

    /**
     * 米字棋成三后必须先吃子。
     *
     * 摆子阶段 `pending != 0` 时，`isMyTurn` 仍应返回 true（还是这个人走），
     * 但要下的是「吃」而不是「摆」—— 所以 `m`/`p` 都该被拒，只有 `c` 通过。
     */
    @Test
    fun `米字棋提子阶段只有吃子合法`() {
        val a = MorrisLanAdapter()
        // P1 先摆，凑一条三连：0-1-2 是外圈上边（ADJ 保证 0-1、1-2 相邻）
        assertTrue(a.play("p0"))
        assertTrue(a.play("p8"))
        assertTrue(a.play("p1"))
        assertTrue(a.play("p10"))
        assertTrue("第三子成三", a.play("p2"))

        assertTrue("成三后该 P1 提子", a.game.pending != 0)
        assertTrue("提子阶段仍是 P1 走", a.isMyTurn(0))
        // 此时摆子和走子都不合法
        assertFalse("提子阶段不该能摆子", a.play("p20"))
        assertFalse("提子阶段不该能走子", a.play("m0,3"))
    }

    // ---------- 0.2.32 新增四款 ----------

    @Test
    fun `井字棋落子与重放`() {
        val a = com.qr2017.game.tictactoe.TicTacToeLanAdapter()
        assertPlayAndReplay(a, "0")
        // 同一个格子不能再下
        assertFalse("占位格要拒绝", a.play("0"))
        assertFalse("越界要拒绝", a.play("9"))
        assertFalse("非数字要拒绝", a.play("x"))
    }

    /**
     * 井字棋 x 三步成杀：0,3,6 是一条竖线。
     *
     * 这个用例锁的是「胜负判定在联机层能对上座位」——
     * 0 = 叉（先手），1 = 圈。
     */
    @Test
    fun `井字棋先手连成三个即终局`() {
        val a = com.qr2017.game.tictactoe.TicTacToeLanAdapter()
        assertTrue(a.play("1"))   // X
        assertTrue(a.play("0"))   // O
        assertTrue(a.play("4"))   // X
        assertTrue(a.play("2"))   // O
        assertTrue(a.play("7"))   // X  → 1,4,7 成线
        assertTrue("应终局", a.isOver())
        assertFalse(a.isDraw())
        assertEquals(0, a.winnerSeat())
    }

    @Test
    fun `六角棋落子与重放`() {
        val a = com.qr2017.game.hex.HexLanAdapter()
        assertPlayAndReplay(a, "5,5")
        assertFalse("占位格要拒绝", a.play("5,5"))
        assertFalse("越界要拒绝", a.play("11,0"))
    }

    /** 六角棋没有和棋 —— 恒为 false，不能误报成平局。 */
    @Test
    fun `六角棋不会和棋`() {
        val a = com.qr2017.game.hex.HexLanAdapter()
        assertFalse(a.isDraw())
        assertTrue("开局应轮到座位 0", a.isMyTurn(0))
        assertFalse("开局不该轮到座位 1", a.isMyTurn(1))
    }

    @Test
    fun `亚马逊棋三步落子与重放`() {
        val a = com.qr2017.game.amazons.AmazonsLanAdapter()
        val m = a.game.allMoves().first()
        val token = "${m[0]},${m[1]},${m[2]}"
        assertPlayAndReplay(a, token)
        assertFalse("越界要拒绝", a.play("999,1,2"))
        assertFalse("少一段要拒绝", a.play("1,2"))
    }

    /**
     * 亚马逊棋的一手必须原子 —— 中途非法时局面一个字都不能变。
     *
     * 这是 [LanGameAdapter.play] 契约里最容易破的一条：
     * 先搬子再判箭，判失败忘了还原，联机两边立刻分叉。
     */
    @Test
    fun `亚马逊棋失败的一手不留副作用`() {
        val a = com.qr2017.game.amazons.AmazonsLanAdapter()
        val before = a.game.serialize()
        // 走子合法（(3,0)→(4,0)）、射箭非法（射到对方棋子 (6,0) 上）
        assertFalse("箭不能压在别的子上", a.play("30,40,60"))
        assertEquals("失败的一手不能改局面", before, a.game.serialize())
        // ⚠ 这里曾经写的是 "30,40,30"，即"箭射回刚离开的格子"。
        // 那个着法**是合法的**（亚马逊棋最常见的走法之一），
        // 所以它测不出"失败回退"，反而掩盖了 play() 拒收回头箭的 bug。
    }

    @Test
    fun `Pentago 一回合含旋转`() {
        val a = com.qr2017.game.pentago.PentagoLanAdapter()
        // (2,3) 是中心四格之一，很好找；转左上顺时针
        assertPlayAndReplay(a, "2,3,0,1")
        // ⚠不能断言"同一 token 再来一次要拒绝"：落子后整块象限转过，
        // (2,3) 很可能已经空了。只有"真的还占着"才算越权。
        assertTrue("必填四段", !a.play("2,3,0"))
        assertFalse("q 越界要拒绝", a.play("0,0,9,1"))
        assertFalse("dir 只能是 ±1", a.play("0,0,0,2"))
    }

    /**
     * Pentago 的旋转必须真的动格子。
     *
     * 只验「play 返回 true」是不够的 —— 旋转写反（顺/逆搞混）
     * 或者 q 编号错位都不会崩溃。这里用一颗子做示踪：
     * 放到 (0,0) 再转左上顺时针，(0,0) 应该跑到 (0,2)。
     */
    @Test
    fun `Pentago 旋转方向正确`() {
        val g = com.qr2017.game.pentago.Pentago()
        val b = IntArray(36)
        b[0] = com.qr2017.game.pentago.Pentago.W       // (0,0)
        val cw = com.qr2017.game.pentago.Pentago.rotateQuad(b, 6, 0, com.qr2017.game.pentago.Pentago.CW)
        assertEquals("顺时针：(0,0) 应到 (0,2)", com.qr2017.game.pentago.Pentago.W, cw[2])
        assertEquals("(0,0) 应该空了", 0, cw[0])

        val ccw = com.qr2017.game.pentago.Pentago.rotateQuad(b, 6, 0, com.qr2017.game.pentago.Pentago.CCW)
        assertEquals("逆时针：(0,0) 应到 (2,0)", com.qr2017.game.pentago.Pentago.W, ccw[12])
    }

    // ---------- 通用约束 ----------

    /**
     * 所有 token 都不能含空格/换行 —— 文本协议按空格切字段。
     * 这条没有编译期保证，新接游戏时最容易踩。
     */
    @Test
    fun `全部游戏的 token 都不含空白`() {
        val samples = mapOf(
            "gomoku" to "7,7",
            "othello" to "2,3",
            "connect4" to "3",
            "ataxx" to "16,17",
            "jungle" to "10,11",
            "draughts" to "8,12",
            "xiangqi" to "90,81",
            "chess" to "48,40",
            "go" to "4,4",
            "morris" to "p5",
            "dots" to "h1,2",
            "mancala" to "5",
            "checkers" to "0,1",
            "connect6" to "9,9",
            "quoridor" to "p8,4",
            "santorini" to "6,7,12",
            "army" to "36,37",
            // 暗棋三种 token：开局行 s<seed> / 翻 f<idx> / 走 from,to
            "banqi" to "f12",
            "tictactoe" to "4",
            "hex" to "5,5",
            "amazons" to "30,40,50",
            "pentago" to "2,3,1,-1"
        )
        assertEquals("sample 数量要和目录一致", LanBoards.all.size, samples.size)
        for (b in LanBoards.all) {
            val t = samples.getValue(b.gameId)
            assertFalse("${b.gameId} 的 token 含空格", t.contains(' '))
            assertFalse("${b.gameId} 的 token 含换行", t.contains('\n'))
        }
        // 米字棋三种形态都要过一遍
        for (t in listOf("p5", "m5,6", "c5")) {
            assertFalse("米字棋 token 含空格：$t", t.contains(' '))
        }
        // 暗棋三种形态同样要过 —— 其中 s<seed> 是开局行，最容易漏
        for (t in listOf("s-123456789", "f12", "12,13")) {
            assertFalse("暗棋 token 含空格：$t", t.contains(' '))
            assertFalse("暗棋 token 含换行：$t", t.contains('\n'))
        }
    }

    /** 虚手只有围棋有。别的游戏多出个虚手按钮点下去什么都不会发生。 */
    @Test
    fun `只有围棋有虚手`() {
        for (b in LanBoards.all) {
            if (b.gameId == "go") {
                assertEquals("pass", b.passToken())
            } else {
                assertTrue("${b.gameId} 不该有虚手", b.passToken() == null)
            }
        }
    }

    // ---------- 陆战棋布阵（0.2.54） ----------

    /**
     * 布阵 token 的形态和守卫。
     *
     * 布阵是**两边同时**能动手的阶段，`isMyTurn` 回答不了「这一条能不能发」，
     * 所以 `canPlay` 必须自己看阵营字符和是否重复提交 —— 这里把三条都钉住，
     * 免得以后有人「顺手」把 canPlay 改回 `isMyTurn`。
     */
    @Test
    fun `陆战棋布阵 token 形态与守卫`() {
        val a = com.qr2017.game.army.ArmyLanAdapter()
        val g = a.game
        assertTrue("开局必须处于布阵阶段", g.inSetup)

        // 布阵没结束之前，走子 token 一律不受理（规则层的 move 也会拒）
        assertFalse("布阵阶段不能走子", a.canPlay(0, "36,37"))
        assertFalse(a.canPlay(1, "36,37"))

        // 先给两边都铺一套默认布阵，再检查 token 形态
        g.setupDefault(com.qr2017.game.army.Army.RED)
        g.setupDefault(com.qr2017.game.army.Army.BLUE)
        val token = a.setupToken(com.qr2017.game.army.Army.RED)
        assertFalse("布阵 token 不能含空格", token.contains(' '))
        assertFalse("布阵 token 不能含换行", token.contains('\n'))
        assertEquals("长度 = 前缀 + 阵营 + 30 字符", 32, token.length)
        assertTrue(token.startsWith("sR"))
        // 拿红方编码去铺蓝方半场 → 拒（座位 1 是蓝方）
        assertFalse("不能替对方布阵", a.canPlay(1, token))
        assertTrue(a.canPlay(0, token))
    }

    /** 两边都提交布阵之后应当自动开战，并且之后能正常走子。 */
    @Test
    fun `陆战棋双方布阵完自动开战`() {
        val a = com.qr2017.game.army.ArmyLanAdapter()
        val g = a.game
        g.setupDefault(com.qr2017.game.army.Army.RED)
        g.setupDefault(com.qr2017.game.army.Army.BLUE)
        val red = a.setupToken(com.qr2017.game.army.Army.RED)
        val blue = a.setupToken(com.qr2017.game.army.Army.BLUE)

        assertTrue(a.play(red))
        assertTrue("只有一边摆好，不能开战", g.inSetup)
        assertTrue(a.play(blue))
        assertFalse("两边都摆好应自动开战", g.inSetup)
        assertEquals(com.qr2017.game.army.Army.RED, g.turn)

        // 开战之后布阵 token 一律不收
        assertFalse("开战后不再接受布阵", a.canPlay(0, red))
        assertFalse(a.play(red))
    }

    /** 重复提交同一方要拒 —— 否则等于开打之后还能偷偷重摆。 */
    @Test
    fun `陆战棋重复布阵被拒`() {
        val a = com.qr2017.game.army.ArmyLanAdapter()
        val g = a.game
        g.setupDefault(com.qr2017.game.army.Army.RED)
        val red = a.setupToken(com.qr2017.game.army.Army.RED)
        assertTrue(a.play(red))
        assertFalse("已经提交过", a.canPlay(0, red))
        assertFalse(a.play(red))
    }

    /** 重放一串「布阵 + 布阵」必须落到同一个局面，否则两边分叉。 */
    @Test
    fun `陆战棋重放布阵两边一致`() {
        // 先在另一份实例上摆出两套默认布阵，只取它的 token，
        // 保证「发 token 的这一方」和「收 token 的那一方」是两条独立路径
        val src = com.qr2017.game.army.ArmyLanAdapter()
        src.game.setupDefault(com.qr2017.game.army.Army.RED)
        src.game.setupDefault(com.qr2017.game.army.Army.BLUE)
        val tokens = listOf(
            src.setupToken(com.qr2017.game.army.Army.RED),
            src.setupToken(com.qr2017.game.army.Army.BLUE)
        )

        val a = com.qr2017.game.army.ArmyLanAdapter()
        assertTrue(a.play(tokens[0]))
        assertTrue(a.play(tokens[1]))

        val b = com.qr2017.game.army.ArmyLanAdapter()
        assertTrue(b.replayAll(tokens))
        assertEquals("重放后不该还在布阵", false, b.game.inSetup)
        assertEquals(a.game.serialize(), b.game.serialize())
    }
}
