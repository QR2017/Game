package com.qr2017.game

import com.qr2017.game.chess.Chess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 国际象棋规则层测试。
 *
 * 坐标：**r = 0 是黑方底线（最上面）**，白方 r = 7 在下面。
 * 白兵向上走（r 减小）。
 *
 * 重点验三处最容易写错的：
 * 1. **逼和是和棋**（不是输）—— 与中国象棋正好相反
 * 2. **王车易位**不能从将军里逃出来
 * 3. **吃过路兵**只有紧接的那一步有效
 */
class ChessTest {

    private fun idx(r: Int, c: Int) = r * Chess.COLS + c

    /**
     * 只摆指定棋子，两个王放在 (7,4) 和 (0,4)。
     *
     * 国际象棋**没有"王不能照面"这条规则**，两个王同列相安无事
     * （中国象棋里那是非法的）。这里正好利用这一点简化摆子。
     */
    private fun empty(vararg pieces: Triple<Int, Int, Int>): Chess {
        val g = Chess()
        g.board.fill(0)
        g.board[idx(7, 4)] = Chess.KING
        g.board[idx(0, 4)] = -Chess.KING
        for ((r, c, v) in pieces) g.board[idx(r, c)] = v
        return g
    }

    private fun targetsOf(g: Chess, from: Int): Set<Int> = g.targetsFrom(from).toSet()

    @Test
    fun `开局白方先手且各十六子`() {
        val g = Chess()
        assertEquals(Chess.WHITE, g.turn)
        assertEquals(16, g.count(Chess.WHITE))
        assertEquals(16, g.count(Chess.BLACK))
        assertFalse("开局不该有将军", g.isInCheck(Chess.WHITE))
    }

    @Test
    fun `兵开局能走一格或两格`() {
        val g = Chess()
        val t = targetsOf(g, idx(6, 0))
        assertTrue("走一格", t.contains(idx(5, 0)))
        assertTrue("走两格", t.contains(idx(4, 0)))
    }

    @Test
    fun `兵走过之后只能走一格`() {
        val g = empty()
        g.board[idx(5, 0)] = Chess.PAWN
        val t = targetsOf(g, idx(5, 0))
        assertTrue("一格", t.contains(idx(4, 0)))
        assertFalse("不再能两格", t.contains(idx(3, 0)))
    }

    @Test
    fun `兵不能斜走吃空`() {
        val g = empty()
        g.board[idx(5, 4)] = Chess.PAWN
        val t = targetsOf(g, idx(5, 4))
        assertFalse("前面没人不能斜走", t.contains(idx(4, 3)))
        assertFalse(t.contains(idx(4, 5)))
    }

    @Test
    fun `兵能斜吃`() {
        val g = empty()
        g.board[idx(5, 4)] = Chess.PAWN
        g.board[idx(4, 3)] = -Chess.PAWN
        val t = targetsOf(g, idx(5, 4))
        assertTrue("能斜吃", t.contains(idx(4, 3)))
    }

    @Test
    fun `兵被正面挡住走不了`() {
        val g = empty()
        g.board[idx(5, 4)] = Chess.PAWN
        g.board[idx(4, 4)] = -Chess.PAWN
        val t = targetsOf(g, idx(5, 4))
        assertFalse("正面被挡", t.contains(idx(4, 4)))
        assertEquals("一步也走不了", 0, t.size)
    }

    @Test
    fun `兵到底线必须升变`() {
        val g = empty()
        g.board[idx(1, 0)] = Chess.PAWN
        val moves = g.legalMoves().filter { g.fromOf(it) == idx(1, 0) }
        // 4 种升变 + 直走一格（升变占据），所以正好 4 条
        assertEquals("应该有四种升变可选", 4, moves.size)
        val promos = moves.map { g.promoOf(it) }.toSet()
        assertEquals(
            setOf(Chess.QUEEN, Chess.ROOK, Chess.BISHOP, Chess.KNIGHT),
            promos
        )
    }

    @Test
    fun `升变后真的变成后`() {
        val g = empty()
        g.board[idx(1, 0)] = Chess.PAWN
        g.turn = Chess.WHITE
        assertTrue(g.move(idx(1, 0), idx(0, 0), Chess.QUEEN))
        assertEquals("升变成白后", Chess.QUEEN, g.at(idx(0, 0)))
    }

    @Test
    fun `马走日字且能跳过其他子`() {
        val g = empty()
        g.board[idx(4, 4)] = Chess.KNIGHT
        // 周围围满自己的兵，马照样能跳出去
        for (d in intArrayOf(-1, 0, 1)) {
            for (e in intArrayOf(-1, 0, 1)) {
                if (d == 0 && e == 0) continue
                g.board[idx(4 + d, 4 + e)] = Chess.PAWN
            }
        }
        val t = targetsOf(g, idx(4, 4))
        assertTrue("西北", t.contains(idx(2, 3)))
        assertTrue("东北", t.contains(idx(2, 5)))
        assertTrue("西南", t.contains(idx(6, 3)))
        assertTrue("东南", t.contains(idx(6, 5)))
    }

    @Test
    fun `车走直线不能穿子`() {
        val g = empty()
        g.board[idx(4, 0)] = Chess.ROOK
        g.board[idx(4, 3)] = -Chess.PAWN
        val t = targetsOf(g, idx(4, 0))
        assertTrue("能吃到挡路的子", t.contains(idx(4, 3)))
        assertFalse("不能越过", t.contains(idx(4, 4)))
    }

    @Test
    fun `象只能走同色格`() {
        val g = empty()
        g.board[idx(4, 0)] = Chess.BISHOP   // (4+0) 偶数 = 浅色
        val t = targetsOf(g, idx(4, 0))
        for (to in t) {
            val r = to / Chess.COLS
            val c = to % Chess.COLS
            assertEquals("象必须落在同色格", 0, (r + c) % 2)
        }
    }

    @Test
    fun `后能走直线也能走斜线`() {
        val g = empty()
        g.board[idx(4, 4)] = Chess.QUEEN
        val t = targetsOf(g, idx(4, 4))
        assertTrue("直线", t.contains(idx(4, 0)))
        assertTrue("斜线", t.contains(idx(0, 0)))
    }

    // ---------- 王车易位 ----------

    @Test
    fun `王翼易位`() {
        val g = empty()
        g.board[idx(7, 4)] = Chess.KING
        g.board[idx(7, 7)] = Chess.ROOK
        // 清空 f1 g1
        g.board[idx(7, 5)] = 0
        g.board[idx(7, 6)] = 0
        // 手动给易位权利（empty() 没设）
        g.setCastlingForTest(0b0001)  // 白王翼

        val t = targetsOf(g, idx(7, 4))
        assertTrue("应该能王翼易位", t.contains(idx(7, 6)))
    }

    @Test
    fun `中间有子不能易位`() {
        val g = empty()
        g.board[idx(7, 7)] = Chess.ROOK
        g.board[idx(7, 6)] = Chess.BISHOP   // 挡住
        g.setCastlingForTest(0b0001)
        val t = targetsOf(g, idx(7, 4))
        assertFalse("g1 被占", t.contains(idx(7, 6)))
    }

    @Test
    fun `被将军时不能易位`() {
        val g = empty()
        g.board[idx(7, 7)] = Chess.ROOK
        g.setCastlingForTest(0b0001)
        // 黑车正对白王，白王被将军
        g.board[idx(0, 4)] = 0
        g.board[idx(0, 3)] = -Chess.KING
        g.board[idx(3, 4)] = -Chess.ROOK

        assertTrue("白王应该被将军", g.isInCheck(Chess.WHITE))
        val t = targetsOf(g, idx(7, 4))
        assertFalse("被将军时不能易位", t.contains(idx(7, 6)))
    }

    @Test
    fun `王不能穿过被攻击的格子`() {
        val g = empty()
        g.board[idx(7, 7)] = Chess.ROOK
        g.setCastlingForTest(0b0001)
        g.board[idx(0, 4)] = 0
        g.board[idx(0, 3)] = -Chess.KING
        // 黑车控制 f1（王要经过的那一格），但不攻击 e1（王起点的位置）
        g.board[idx(3, 5)] = -Chess.ROOK
        g.board[idx(4, 5)] = 0
        // 确认 e1 没被将军
        assertFalse("e1 不该被将军", g.isInCheck(Chess.WHITE))

        val t = targetsOf(g, idx(7, 4))
        assertFalse("王不能经过被攻击的 f1", t.contains(idx(7, 6)))
    }

    // ---------- 吃过路兵 ----------

    @Test
    fun `吃过路兵`() {
        val g = empty()
        g.board[idx(3, 4)] = Chess.PAWN     // 白兵在 r=3
        g.board[idx(3, 3)] = -Chess.PAWN    // 黑兵刚走两格到这里（从 r=1 到 r=3）
        // epSquare 是**刚走两格那方兵身后那一格** —— 黑兵从 r=1 到 r=3，
        // 身后是 r=2，也就是白兵斜吃过去会落脚的格子。
        // 写成 idx(3,3) 就变成“黑兵站的那格”，白兵永远吃不到。
        g.setEpForTest(idx(2, 3))
        g.turn = Chess.WHITE

        val t = targetsOf(g, idx(3, 4))
        assertTrue("应该能吃路过的那颗", t.contains(idx(2, 3)))
        assertTrue("真的走这步", g.move(idx(3, 4), idx(2, 3)))
        assertEquals("黑兵应该被吃掉", 0, g.at(idx(3, 3)))
        assertEquals("白兵走到目标格", Chess.PAWN, g.at(idx(2, 3)))
    }

    @Test
    fun `没有吃过路兵机会时不能斜走空位`() {
        val g = empty()
        g.board[idx(3, 4)] = Chess.PAWN
        g.board[idx(3, 3)] = -Chess.PAWN
        // 不设 epSquare
        g.turn = Chess.WHITE
        val t = targetsOf(g, idx(3, 4))
        assertFalse("过了一手就不能再吃", t.contains(idx(2, 3)))
    }

    // ---------- 将军 / 将死 / 逼和 ----------

    @Test
    fun `被将军识别`() {
        val g = empty()
        g.board[idx(0, 4)] = 0
        g.board[idx(0, 0)] = -Chess.KING
        g.board[idx(3, 4)] = -Chess.ROOK    // 正对白王
        assertTrue(g.isInCheck(Chess.WHITE))
    }

    @Test
    fun `被牵制的子不能动`() {
        val g = empty()
        // 白王在 (7,4)，白车在 (5,4)，黑车在 (0,4) 正对着
        g.board[idx(0, 4)] = -Chess.ROOK
        g.board[idx(5, 4)] = Chess.ROOK
        g.turn = Chess.WHITE
        // 白车横走就露出白王 → 不能离开 c=4 这一列。
        // 但**沿列上下移动仍然是合法的**（仍然挡在中间），
        // 写成“一步也不能走”是错的：车还能退到 (6,4) 呢。
        val t = targetsOf(g, idx(5, 4))
        assertTrue(
            "被牵制的车不能横走：${t.map { it % 8 }.distinct()}",
            t.all { it % 8 == 4 }
        )
        assertTrue("沿列上下仍可走", t.contains(idx(6, 4)))
        assertFalse("不能横走", t.contains(idx(5, 0)))
    }

    @Test
    fun `将死就结束`() {
        // 黑王被逼到角落 a8，白后 b7 贴身将军、白王 c6 保护后
        // （白王换成“离得远”也行，但那样黑王就能吃后了，不是将死）
        val g = empty()
        g.board.fill(0)
        g.board[idx(0, 0)] = -Chess.KING    // 黑王 a8
        g.board[idx(1, 1)] = Chess.QUEEN    // 白后 b7 —— 贴身在将军
        g.board[idx(2, 2)] = Chess.KING     // 白王 c6 —— 护住 b7，黑王吃不掉
        g.turn = Chess.BLACK

        assertTrue("黑王被将军", g.isInCheck(Chess.BLACK))
        assertEquals("黑王无处可走", 0, g.legalMoves().size)
    }

    @Test
    fun `逼和是和棋不是输`() {
        // **这是与国际象棋和中国象棋最容易写反的一条**：
        // 黑王没被将军，但一步也走不了 → 和棋（不是黑输）
        val g = empty()
        g.board.fill(0)
        g.board[idx(0, 0)] = -Chess.KING    // 黑王 a8
        // 白后必须在 **b6** 而不是 c6：c6 和 a8 在同一条斜线上，那就是将军了，
        // 而逼和的前提正是“没被将军却一步也走不了”。
        g.board[idx(2, 1)] = Chess.QUEEN    // 白后 b6 —— 控住 a7/b8/b7，但不将军
        g.board[idx(7, 4)] = Chess.KING
        g.turn = Chess.BLACK

        assertFalse("不该被将军", g.isInCheck(Chess.BLACK))
        assertEquals("一步也走不了", 0, g.legalMoves().size)

        // 走完这一步（白方刚下的这步），结果应该是和棋
        val h = empty()
        h.board.fill(0)
        h.board[idx(0, 0)] = -Chess.KING
        h.board[idx(7, 4)] = Chess.KING
        h.board[idx(5, 1)] = Chess.QUEEN    // 白后在 b3
        h.turn = Chess.WHITE
        assertTrue("白后走到 b6 造成逼和", h.move(idx(5, 1), idx(2, 1)))
        assertTrue("逼和必须是和棋", h.draw)
        assertEquals("不能判成任何一方赢", 0, h.winner)
    }

    @Test
    fun `子力不足判和`() {
        val g = empty()
        // 只剩两个王 —— 谁都将不死
        val moves = g.legalMoves()
        assertTrue("有子可动", moves.size > 0)
        // 走一步后应该判和
        assertTrue(g.move(g.fromOf(moves[0]), g.toOf(moves[0])))
        assertTrue("只剩两王应判和", g.draw)
    }

    // ---------- 走棋与存档 ----------

    @Test
    fun `走棋后轮换`() {
        val g = Chess()
        assertEquals(Chess.WHITE, g.turn)
        assertTrue(g.move(idx(6, 4), idx(4, 4)))
        assertEquals(Chess.BLACK, g.turn)
    }

    @Test
    fun `不能走对方的子`() {
        val g = Chess()
        assertFalse("白方不能动黑子", g.move(idx(1, 0), idx(2, 0)))
    }

    @Test
    fun `不能走非法着法`() {
        val g = Chess()
        assertFalse("兵不能横着走", g.move(idx(6, 0), idx(6, 1)))
    }

    @Test
    fun `AI 三档都给出合法着法`() {
        for (level in 0..2) {
            val g = Chess()
            val m = g.aiMove(level, Chess.WHITE)
            assertTrue("第 $level 档该有着法", m >= 0)
            assertTrue(
                "第 $level 档的着法必须合法",
                g.move(g.fromOf(m), g.toOf(m), maxOf(g.promoOf(m), 1))
            )
        }
    }

    @Test
    fun `AI 会吃掉白送的后`() {
        val g = empty()
        g.board[idx(4, 4)] = Chess.KNIGHT
        g.board[idx(6, 5)] = -Chess.QUEEN   // 白送
        g.turn = Chess.WHITE
        val m = g.aiMove(1, Chess.WHITE)
        assertEquals("应该吃后", idx(6, 5), g.toOf(m))
    }

    @Test
    fun `存档读档往返一致`() {
        val g = Chess()
        g.move(idx(6, 4), idx(4, 4))
        val s = g.serialize()
        val h = Chess()
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
    }

    @Test
    fun `坏存档不崩`() {
        val g = Chess()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|0"))
        assertFalse(g.deserialize("1|0|0|0|0|0|0|" + "0".repeat(64)))
    }

    @Test
    fun `缺王的存档不接收`() {
        val g = Chess()
        val parts = g.serialize().split("|")
        val cells = parts[7].toCharArray()
        for (i in cells.indices) if (cells[i] == 'F') cells[i] = '0'
        val broken = parts.take(7).joinToString("|") + "|" + String(cells)
        assertFalse("缺白王应该拒收", g.deserialize(broken))
    }

    @Test
    fun `着法编解码往返`() {
        val g = Chess()
        val m = g.encode(idx(6, 4), idx(4, 4))
        assertEquals(idx(6, 4), g.fromOf(m))
        assertEquals(idx(4, 4), g.toOf(m))
        assertEquals(0, g.promoOf(m))

        val pm = g.encode(idx(1, 0), idx(0, 0), Chess.QUEEN)
        assertEquals(Chess.QUEEN, g.promoOf(pm))
        assertNotEquals(m, pm)
    }
}
