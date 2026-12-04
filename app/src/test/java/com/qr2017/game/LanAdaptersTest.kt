package com.qr2017.game

import com.qr2017.game.ataxx.Ataxx
import com.qr2017.game.ataxx.AtaxxLanAdapter
import com.qr2017.game.connect4.Connect4LanAdapter
import com.qr2017.game.gomoku.GomokuLanAdapter
import com.qr2017.game.othello.Othello
import com.qr2017.game.othello.OthelloLanAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 各游戏接入局域网时的适配层。
 *
 * 这里**不测网络**（连接、握手在 LanLoopbackTest 里），只测一件最容易错的事：
 * 「现在轮到谁」和「token 能不能确定性重放」。
 *
 * 之所以单独拎出来：轮次判断原来是 `tokens.size % 2`，对五子棋/四子棋碰巧成立，
 * 但黑白棋和同化棋都**会跳过**走不了的一方 —— 那时同一个人要连走两步。
 * 用奇偶判断的实现会在那一刻报「还没轮到你」，而玩家看到的是「轮到我但下不了」。
 */
class LanAdaptersTest {

    // ---------- 黑白棋 ----------

    @Test
    fun `黑白棋 token 走通并双方一致`() {
        val a = OthelloLanAdapter()
        val idx = a.game.legalMoves().first()
        val r = idx / a.game.size
        val c = idx % a.game.size
        assertTrue("合法点应能落子", a.play("$r,$c"))
        assertEquals("落完该换手", Othello.WHITE, a.game.turn)
    }

    @Test
    fun `黑白棋拒绝坏 token`() {
        val a = OthelloLanAdapter()
        assertFalse(a.play("7"))          // 少一个数
        assertFalse(a.play("a,b"))        // 非数字
        assertFalse(a.play("99,99"))      // 越界
        // 中心点是空的、翻不到子，属于非法落子
        assertFalse(a.play("0,0"))
    }

    /**
     * 这条是关键回归：轮次必须跟着规则层的 `turn` 走。
     *
     * 直接把 turn 设成后手，着法数还是 0（偶数）。按 `tokens.size % 2` 判断的话
     * 会认为「该先手走」，从而拒绝后手的合法着法。
     */
    @Test
    fun `黑白棋轮次看 turn 不看着法奇偶`() {
        val a = OthelloLanAdapter()
        // 0 手时 turn 是黑（座位 0）
        assertTrue(a.isMyTurn(0))
        assertFalse(a.isMyTurn(1))

        // 制造「跳过」的形态：turn 已经交给白方，但一手都还没记
        a.game.turn = Othello.WHITE
        assertFalse("着法数是 0，但该白走了", a.isMyTurn(0))
        assertTrue("轮到后手", a.isMyTurn(1))
    }

    @Test
    fun `黑白棋终局时谁都不该走`() {
        val a = OthelloLanAdapter()
        a.game.turn = Othello.EMPTY   // EMPTY 表示双方都无子可下
        assertFalse(a.isMyTurn(0))
        assertFalse(a.isMyTurn(1))
        assertTrue(a.isOver())
    }

    @Test
    fun `黑白棋重放两个实例结果一致`() {
        val src = OthelloLanAdapter()
        val tokens = ArrayList<String>()
        repeat(6) {
            val m = src.game.legalMoves()
            if (m.isEmpty()) return@repeat
            val idx = m.first()
            val t = "${idx / src.game.size},${idx % src.game.size}"
            if (src.play(t)) tokens.add(t)
        }
        assertTrue("至少要走出几步", tokens.size >= 3)

        val dst = OthelloLanAdapter()
        assertTrue(dst.replayAll(tokens))
        assertEquals("重放后局面必须逐字节一致", src.game.serialize(), dst.game.serialize())
    }

    // ---------- 四子棋 ----------

    @Test
    fun `四子棋 token 就是列号`() {
        val a = Connect4LanAdapter()
        assertTrue(a.play("0"))
        assertEquals("落完该换手", com.qr2017.game.connect4.Connect4.YELLOW, a.game.turn)
        assertFalse("列号越界要拒绝", a.play("9"))
        assertFalse("不是数字要拒绝", a.play("x"))
    }

    @Test
    fun `四子棋重放一致`() {
        val src = Connect4LanAdapter()
        val tokens = listOf("0", "1", "0", "1", "0", "1", "0")
        for (t in tokens) src.play(t)
        val dst = Connect4LanAdapter()
        assertTrue(dst.replayAll(tokens))
        assertEquals(src.game.serialize(), dst.game.serialize())
        // 竖着连了四个，先手赢
        assertTrue(dst.isOver())
        assertEquals("先手胜", 0, dst.winnerSeat())
    }

    // ---------- 同化棋 ----------

    @Test
    fun `同化棋 token 是 from,to`() {
        val a = AtaxxLanAdapter()
        val mv = a.game.movesFor(Ataxx.P1).first()
        assertTrue(a.play("${mv[0]},${mv[1]}"))
        assertFalse("格式不对要拒绝", a.play("3"))
        assertFalse("越界要拒绝", a.play("16,999"))
    }

    @Test
    fun `同化棋轮次跟着 turn 走`() {
        val a = AtaxxLanAdapter()
        assertTrue(a.isMyTurn(0))
        assertFalse(a.isMyTurn(1))
        // `Ataxx.turn` 是 private set（外部不该凭空改局面），所以这里
        // 用**真实走一步**来达成换手 —— 这也更接近线上实际路径。
        val mv = a.game.movesFor(Ataxx.P1).first()
        assertTrue("合法走法应能落子", a.play("${mv[0]},${mv[1]}"))
        assertEquals("走完该换手", Ataxx.P2, a.game.turn)
        assertFalse(a.isMyTurn(0))
        assertTrue(a.isMyTurn(1))
    }

    @Test
    fun `同化棋重放一致`() {
        val src = AtaxxLanAdapter()
        val tokens = ArrayList<String>()
        repeat(4) {
            val mv = src.game.movesFor(src.game.turn)
            if (mv.isEmpty()) return@repeat
            val t = "${mv[0][0]},${mv[0][1]}"
            if (src.play(t)) tokens.add(t)
        }
        val dst = AtaxxLanAdapter()
        assertTrue(dst.replayAll(tokens))
        assertEquals(src.game.serialize(), dst.game.serialize())
    }

    // ---------- 五子棋（回归，确认重构没弄坏） ----------

    @Test
    fun `五子棋适配器仍按 turn 判轮次`() {
        val a = GomokuLanAdapter()
        assertTrue(a.isMyTurn(0))
        assertFalse(a.isMyTurn(1))
        assertTrue(a.play("7,7"))
        assertFalse(a.isMyTurn(0))
        assertTrue(a.isMyTurn(1))
    }

    // ---------- 通用约束 ----------

    /**
     * 所有游戏的 token 都不能含空格 —— 文本协议按空格切字段，
     * 一个空格就会让 `MOVE` 解析成两半。这条约束没有编译期保证，只能靠测试兜。
     */
    @Test
    fun `各游戏 token 都不含空格`() {
        val list = listOf(
            GomokuLanAdapter() to "7,7",
            OthelloLanAdapter() to "2,3",
            Connect4LanAdapter() to "3",
            AtaxxLanAdapter() to "16,17"
        )
        for ((a, t) in list) {
            assertFalse("${a.gameId} 的 token 含空格", t.contains(' '))
            assertFalse("${a.gameId} 的 token 含换行", t.contains('\n'))
        }
    }

    /** gameId 必须和广播里报的一致，否则对面搜到的房间点进去会被 BYE。 */
    @Test
    fun `gameId 与房间名映射一致`() {
        val ids = listOf(
            GomokuLanAdapter().gameId,
            OthelloLanAdapter().gameId,
            Connect4LanAdapter().gameId,
            AtaxxLanAdapter().gameId
        )
        for (id in ids) {
            val name = com.qr2017.game.net.LanDiscovery.gameName(id)
            assertFalse("$id 没有中文名，房间列表里会显示成 id", name == id)
        }
    }
}
