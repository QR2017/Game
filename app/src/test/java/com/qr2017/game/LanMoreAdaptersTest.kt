package com.qr2017.game

import com.qr2017.game.connect4.Connect4LanAdapter
import com.qr2017.game.gomoku.GomokuLanAdapter
import com.qr2017.game.net.ChessLanAdapter
import com.qr2017.game.net.DraughtsLanAdapter
import com.qr2017.game.net.GoLanAdapter
import com.qr2017.game.net.JungleLanAdapter
import com.qr2017.game.net.LanBoards
import com.qr2017.game.net.LanDiscovery
import com.qr2017.game.net.LanGameAdapter
import com.qr2017.game.net.MancalaLanAdapter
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
        "jungle" -> JungleLanAdapter()
        "draughts" -> DraughtsLanAdapter()
        "xiangqi" -> XiangqiLanAdapter()
        "chess" -> ChessLanAdapter()
        "go" -> GoLanAdapter()
        "mancala" -> MancalaLanAdapter()
        "banqi" -> com.qr2017.game.banqi.BanqiLanAdapter()
        "tictactoe" -> com.qr2017.game.tictactoe.TicTacToeLanAdapter()
        else -> throw IllegalArgumentException(id)
    }

    // ---------- 目录 ----------

    @Test
    fun `十二个游戏都在目录里且能按 id 找回`() {
        assertEquals("联机游戏数量", 12, LanBoards.all.size)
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
    @Test
    @Test
    fun `播棋撒一把`() {
        val a = MancalaLanAdapter()
        val pit = a.game.legal().first()
        assertPlayAndReplay(a, "$pit")
        assertFalse("不是自己的坑要拒绝", a.play("0"))
    }

    @Test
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
    /**
     * 米字棋成三后必须先吃子。
     *
     * 摆子阶段 `pending != 0` 时，`isMyTurn` 仍应返回 true（还是这个人走），
     * 但要下的是「吃」而不是「摆」—— 所以 `m`/`p` 都该被拒，只有 `c` 通过。
     */
    @Test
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
    /** 六角棋没有和棋 —— 恒为 false，不能误报成平局。 */
    @Test
    @Test
    /**
     * 亚马逊棋的一手必须原子 —— 中途非法时局面一个字都不能变。
     *
     * 这是 [LanGameAdapter.play] 契约里最容易破的一条：
     * 先搬子再判箭，判失败忘了还原，联机两边立刻分叉。
     */
    @Test
    @Test
    /**
     * Pentago 的旋转必须真的动格子。
     *
     * 只验「play 返回 true」是不够的 —— 旋转写反（顺/逆搞混）
     * 或者 q 编号错位都不会崩溃。这里用一颗子做示踪：
     * 放到 (0,0) 再转左上顺时针，(0,0) 应该跑到 (0,2)。
     */
    @Test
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
            "jungle" to "10,11",
            "draughts" to "8,12",
            "xiangqi" to "90,81",
            "chess" to "48,40",
            "go" to "4,4",
            "mancala" to "5",
            "connect6" to "9,9",
            // 暗棋三种 token：开局行 s<seed> / 翻 f<idx> / 走 from,to
            "banqi" to "f12",
            "tictactoe" to "4",
            "pentago" to "2,3,1,-1"
        )
        assertEquals("sample 数量要和目录一致", LanBoards.all.size, samples.size)
        for (b in LanBoards.all) {
            val t = samples.getValue(b.gameId)
            assertFalse("${b.gameId} 的 token 含空格", t.contains(' '))
            assertFalse("${b.gameId} 的 token 含换行", t.contains('\n'))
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

    /**
     * 布阵 token 的形态和守卫。
     *
     * 布阵是**两边同时**能动手的阶段，`isMyTurn` 回答不了「这一条能不能发」，
     * 所以 `canPlay` 必须自己看阵营字符和是否重复提交 —— 这里把三条都钉住，
     * 免得以后有人「顺手」把 canPlay 改回 `isMyTurn`。
     */
    @Test
    /** 两边都提交布阵之后应当自动开战，并且之后能正常走子。 */
    @Test
    /** 重复提交同一方要拒 —— 否则等于开打之后还能偷偷重摆。 */
    @Test
    /** 重放一串「布阵 + 布阵」必须落到同一个局面，否则两边分叉。 */
    @Test
}
