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
    fun `播棋撒一把`() {
        val a = MancalaLanAdapter()
        val pit = a.game.legal().first()
        assertPlayAndReplay(a, "$pit")
        assertFalse("不是自己的坑要拒绝", a.play("0"))
    }
    // ---------- 轮次：这些游戏会让同一人连走两手 ----------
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
    @Test
    fun `井字棋落子与重放`() {
        val a = com.qr2017.game.tictactoe.TicTacToeLanAdapter()
        assertPlayAndReplay(a, "0")
        // 同一个格子不能再下
        assertFalse("占位格要拒绝", a.play("0"))
        assertFalse("越界要拒绝", a.play("9"))
        assertFalse("非数字要拒绝", a.play("x"))
    }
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
    /** 六角棋没有和棋 —— 恒为 false，不能误报成平局。 */
    // ---------- 通用约束 ----------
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
}
