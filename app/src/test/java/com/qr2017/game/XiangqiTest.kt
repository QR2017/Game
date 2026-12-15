package com.qr2017.game

import com.qr2017.game.xiangqi.Xiangqi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 中国象棋规则层测试。
 *
 * 重点验这几条：蹩马腿、塞象眼、炮架、象不过河、兵过河才能横走、
 * 飞将、困毙算输。
 *
 * 坐标约定：**r = 0 是最上面（黑方底线）**，红方 r = 9 在最下面。
 * 写测试时最容易把红黑方向搞反 —— 红兵往上走是 r 减小。
 */
class XiangqiTest {

    private fun idx(r: Int, c: Int) = r * Xiangqi.COLS + c

    /**
     * 只摆指定棋子，两个帅放在**不同列**。
     *
     * 一开始两个帅都放第 4 列，结果开局就是「飞将」——
     * 红方一直处于被将军状态，`targetsFrom` 把几乎所有着法都过滤成空，
     * 一整组测试等于什么都没验。
     *
     * 黑将改放 (0,0)：**不在九宫里是故意的**。只要黑将落在 3~5 列，
     * 红帅走到那列就会「飞将」，测红帅活动范围时总是少一个格。
     */
    private fun empty(vararg pieces: Triple<Int, Int, Int>): Xiangqi {
        val g = Xiangqi()
        g.board.fill(0)
        g.board[idx(9, 4)] = Xiangqi.KING          // 红帅
        g.board[idx(0, 0)] = -Xiangqi.KING         // 黑将（不在九宫，也不与红帅同列）
        for ((r, c, v) in pieces) g.board[idx(r, c)] = v
        return g
    }

    private fun targetsOf(g: Xiangqi, from: Int): Set<Int> = g.targetsFrom(from).toSet()

    @Test
    fun `开局红方先手且各十六子`() {
        val g = Xiangqi()
        assertEquals(Xiangqi.RED, g.turn)
        assertEquals(16, g.count(Xiangqi.RED))
        assertEquals(16, g.count(Xiangqi.BLACK))
    }

    @Test
    fun `帅只能在九宫内走`() {
        val g = empty()
        // 红帅在 (9,4)，九宫是 r 7..9, c 3..5
        val t = targetsOf(g, idx(9, 4))
        assertTrue("能往上", t.contains(idx(8, 4)))
        assertFalse("不能出宫（列）", t.contains(idx(9, 2)))
        assertEquals("九宫内只有三个落点", 3, t.size)
    }

    @Test
    fun `帅在宫中四向都能走`() {
        val g = empty()
        g.board[idx(9, 4)] = 0
        g.board[idx(8, 4)] = Xiangqi.KING
        val t = targetsOf(g, idx(8, 4))
        assertTrue(t.contains(idx(7, 4)))
        assertTrue(t.contains(idx(9, 4)))
        assertTrue(t.contains(idx(8, 3)))
        assertTrue(t.contains(idx(8, 5)))
    }

    @Test
    fun `仕只走斜线且不出宫`() {
        val g = empty()
        g.board[idx(8, 4)] = Xiangqi.ADVISOR
        val t = targetsOf(g, idx(8, 4))
        assertTrue(t.contains(idx(9, 3)))
        assertTrue(t.contains(idx(9, 5)))
        assertTrue(t.contains(idx(7, 3)))
        assertTrue(t.contains(idx(7, 5)))
        assertFalse("仕不能直走", t.contains(idx(8, 3)))
    }

    @Test
    fun `象不能过河`() {
        val g = empty()
        g.board[idx(9, 2)] = 0
        g.board[idx(7, 2)] = Xiangqi.ELEPHANT   // 红相在河界这边
        val t = targetsOf(g, idx(7, 2))
        assertTrue("能往自己半场走", t.contains(idx(5, 0)))
        // (5,4) 也在自己半场（r=5 是红方半场边界）
        assertTrue(t.contains(idx(5, 4)))
        // 再往上 (3,x) 就是过河了
        assertFalse("不能过河", t.contains(idx(3, 4)))
    }

    @Test
    fun `塞象眼走不了`() {
        val g = empty()
        g.board[idx(9, 2)] = 0
        g.board[idx(7, 2)] = Xiangqi.ELEPHANT
        g.board[idx(6, 1)] = Xiangqi.PAWN       // 塞住通往 (5,0) 的象眼
        val t = targetsOf(g, idx(7, 2))
        assertFalse("象眼被塞住", t.contains(idx(5, 0)))
        assertTrue("另一条路没塞", t.contains(idx(5, 4)))
    }

    @Test
    fun `马走日字`() {
        val g = empty()
        g.board[idx(5, 4)] = Xiangqi.HORSE
        val t = targetsOf(g, idx(5, 4))
        assertTrue(t.contains(idx(3, 3)))
        assertTrue(t.contains(idx(3, 5)))
        assertTrue(t.contains(idx(7, 3)))
        assertTrue(t.contains(idx(7, 5)))
        assertTrue(t.contains(idx(4, 2)))
        assertTrue(t.contains(idx(6, 2)))
        assertFalse("不是日字", t.contains(idx(4, 4)))
    }

    @Test
    fun `蹩马腿`() {
        val g = empty()
        g.board[idx(5, 4)] = Xiangqi.HORSE
        g.board[idx(4, 4)] = Xiangqi.PAWN       // 正上方有一子 → 蹩住上方的两个落点
        val t = targetsOf(g, idx(5, 4))
        assertFalse("向上被蹩", t.contains(idx(3, 3)))
        assertFalse("向上被蹩", t.contains(idx(3, 5)))
        assertTrue("向下不受影响", t.contains(idx(7, 3)))
    }

    @Test
    fun `车走直线任意距离`() {
        val g = empty()
        g.board[idx(5, 0)] = Xiangqi.CHARIOT
        val t = targetsOf(g, idx(5, 0))
        assertTrue("一路到底", t.contains(idx(5, 8)))
        assertTrue("竖向", t.contains(idx(0, 0)))
    }

    @Test
    fun `车不能穿过棋子`() {
        val g = empty()
        g.board[idx(5, 0)] = Xiangqi.CHARIOT
        g.board[idx(5, 3)] = -Xiangqi.PAWN      // 挡住
        val t = targetsOf(g, idx(5, 0))
        assertTrue("能吃到挡路的子", t.contains(idx(5, 3)))
        assertFalse("不能穿过去", t.contains(idx(5, 4)))
    }

    @Test
    fun `炮走子不隔子`() {
        val g = empty()
        g.board[idx(5, 0)] = Xiangqi.CANNON
        val t = targetsOf(g, idx(5, 0))
        assertTrue("空路能走", t.contains(idx(5, 4)))
    }

    @Test
    fun `炮吃子必须隔一个炮架`() {
        val g = empty()
        g.board[idx(5, 0)] = Xiangqi.CANNON
        g.board[idx(5, 3)] = Xiangqi.PAWN       // 炮架
        g.board[idx(5, 5)] = -Xiangqi.CHARIOT   // 目标
        val t = targetsOf(g, idx(5, 0))
        assertTrue("隔一个子能打到", t.contains(idx(5, 5)))
        assertFalse("炮架本身不能吃", t.contains(idx(5, 3)))
        assertFalse("不能越过目标", t.contains(idx(5, 6)))
    }

    @Test
    fun `没有炮架时炮不能吃子`() {
        val g = empty()
        g.board[idx(5, 0)] = Xiangqi.CANNON
        g.board[idx(5, 4)] = -Xiangqi.PAWN
        val t = targetsOf(g, idx(5, 0))
        assertFalse("没炮架吃不了", t.contains(idx(5, 4)))
    }

    @Test
    fun `两个炮架也打不到`() {
        val g = empty()
        g.board[idx(5, 0)] = Xiangqi.CANNON
        g.board[idx(5, 2)] = Xiangqi.PAWN
        g.board[idx(5, 3)] = Xiangqi.PAWN       // 第二个子
        g.board[idx(5, 5)] = -Xiangqi.CHARIOT
        val t = targetsOf(g, idx(5, 0))
        assertFalse("隔两个子打不到", t.contains(idx(5, 5)))
    }

    @Test
    fun `兵只能向前`() {
        val g = empty()
        g.board[idx(6, 0)] = Xiangqi.PAWN       // 红兵未过河（r=6）
        val t = targetsOf(g, idx(6, 0))
        assertTrue("能向前（r 减小）", t.contains(idx(5, 0)))
        assertFalse("不能后退", t.contains(idx(7, 0)))
        assertFalse("没过河不能横走", t.contains(idx(6, 1)))
    }

    @Test
    fun `兵过河后可以横走`() {
        val g = empty()
        g.board[idx(4, 4)] = Xiangqi.PAWN       // r=4 已过河
        val t = targetsOf(g, idx(4, 4))
        assertTrue("能向前", t.contains(idx(3, 4)))
        assertTrue("能横走", t.contains(idx(4, 3)))
        assertTrue("能横走", t.contains(idx(4, 5)))
        assertFalse("仍不能后退", t.contains(idx(5, 4)))
    }

    @Test
    fun `黑卒方向相反`() {
        val g = empty()
        // 黑卒过河 = **r >= 5**（黑方自己半场是 r <= 4，往下走才过河）
        g.board[idx(5, 0)] = -Xiangqi.PAWN
        g.turn = Xiangqi.BLACK
        val t = targetsOf(g, idx(5, 0))
        assertTrue("黑卒向下", t.contains(idx(6, 0)))
        assertFalse("不能回头", t.contains(idx(4, 0)))
        assertTrue("过河能横走", t.contains(idx(5, 1)))
    }

    @Test
    fun `飞将_两帅照面时中间必须隔子`() {
        val g = empty()
        // 清掉中间的子和两个帅之间的所有子，让它们照面
        g.board.fill(0)
        g.board[idx(9, 4)] = Xiangqi.KING
        g.board[idx(0, 4)] = -Xiangqi.KING
        assertTrue("两帅照面应被识别", g.kingsFacing())
        assertTrue("照面等于被将军", g.isInCheck(Xiangqi.RED))
    }

    @Test
    fun `飞将_中间有子就不算照面`() {
        val g = empty()
        g.board.fill(0)
        g.board[idx(9, 4)] = Xiangqi.KING
        g.board[idx(0, 4)] = -Xiangqi.KING
        g.board[idx(5, 4)] = Xiangqi.PAWN
        assertFalse("中间有子不照面", g.kingsFacing())
    }

    @Test
    fun `被将军时只能应将`() {
        // 红帅被黑车照着，红方唯一能走的就是把车挡掉或者挪帅
        val g = empty()
        g.board[idx(7, 4)] = -Xiangqi.CHARIOT   // 黑车正对红帅
        g.board[idx(5, 0)] = Xiangqi.HORSE      // 一匹马，救不了驾
        g.turn = Xiangqi.RED

        assertTrue("红方应该处于被将军状态", g.isInCheck(Xiangqi.RED))
        // 那匹马无论怎么走都解不了将军，所以它一步也走不了
        assertEquals("无关的子不该能动", 0, g.targetsFrom(idx(5, 0)).size)
        // 帅必须躲开那一列
        val kingTargets = g.targetsFrom(idx(9, 4))
        assertFalse("不能往上顶着车", kingTargets.contains(idx(8, 4)))
        assertTrue("应该能往左右躲", kingTargets.contains(idx(9, 3)))
    }

    @Test
    fun `困毙也算输`() {
        // 黑将**没被将军**，但三个能去的格子全被封死 —— 这才是困毙
        // （国际象棋里这叫逼和，中国象棋里直接判负）
        val g = empty()
        g.board.fill(0)
        g.board[idx(0, 4)] = -Xiangqi.KING
        g.board[idx(9, 4)] = Xiangqi.KING
        g.board[idx(5, 4)] = Xiangqi.PAWN      // 挡住两帅照面，否则算被将军
        g.board[idx(1, 3)] = Xiangqi.CHARIOT   // 封 (0,3)
        g.board[idx(1, 5)] = Xiangqi.CHARIOT   // 封 (0,5)，同时封 (1,4)
        g.turn = Xiangqi.BLACK

        assertFalse("这时候不算被将军", g.isInCheck(Xiangqi.BLACK))
        assertEquals("黑将无处可走", 0, g.legalMoves().size)
    }

    @Test
    fun `吃子后轮换`() {
        val g = empty()
        g.board[idx(5, 0)] = Xiangqi.CHARIOT
        g.board[idx(5, 3)] = -Xiangqi.PAWN
        assertEquals(Xiangqi.RED, g.turn)
        assertTrue(g.move(idx(5, 0), idx(5, 3)))
        assertEquals(Xiangqi.BLACK, g.turn)
    }

    @Test
    fun `AI 三档都给出合法着法`() {
        for (level in 0..2) {
            val g = Xiangqi()
            val m = g.aiMove(level, Xiangqi.RED)
            assertTrue("第 $level 档该有着法", m >= 0)
            assertTrue(
                "第 $level 档的着法必须合法",
                g.move(m / Xiangqi.CELLS, m % Xiangqi.CELLS)
            )
        }
    }

    @Test
    fun `AI 会吃掉白送的车`() {
        val g = empty()
        g.board[idx(5, 0)] = Xiangqi.CHARIOT
        g.board[idx(5, 5)] = -Xiangqi.CHARIOT   // 白送
        // **必须给黑方留一步活棋**。不给的话黑将本来就无处可走，
        // 所有着法搜出来都是「将死」同分，AI 挑哪个都对，
        // 这条测试就验不到「它愿不愿意吃车」了。
        g.board[idx(5, 8)] = -Xiangqi.PAWN
        g.turn = Xiangqi.RED
        val m = g.aiMove(1, Xiangqi.RED)
        assertEquals("应该吃车", idx(5, 5), m % Xiangqi.CELLS)
    }

    @Test
    fun `存档读档往返一致`() {
        val g = Xiangqi()
        g.move(idx(6, 0), idx(5, 0))
        val s = g.serialize()
        val h = Xiangqi()
        assertTrue(h.deserialize(s))
        assertEquals(s, h.serialize())
        assertEquals(g.turn, h.turn)
        assertEquals(g.plies, h.plies)
    }

    @Test
    fun `坏存档不崩`() {
        val g = Xiangqi()
        assertFalse(g.deserialize(""))
        assertFalse(g.deserialize("1|0"))
        assertFalse(g.deserialize("1|0|0|0|0|" + "0".repeat(90)))
    }

    @Test
    fun `缺帅的存档不接收`() {
        val g = Xiangqi()
        val s = g.serialize()
        val parts = s.split("|")
        val cells = parts[5].toCharArray()
        // 把红帅抹掉
        for (i in cells.indices) if (cells[i] == 'A') cells[i] = '0'
        val broken = parts[0] + "|" + parts[1] + "|" + parts[2] + "|" +
            parts[3] + "|" + parts[4] + "|" + String(cells)
        assertFalse("缺帅应该拒收", g.deserialize(broken))
    }

    /**
     * 双人同屏的「自由走子」：不强制解将。
     *
     * 用户 2026-12-15 报的问题 —— 两个人同屏下棋，被将军时规则层把所有
     * 不解将的着法都滤掉了，看起来像「我想走别的，但它不让我走」。
     * 正式比赛必须解将，朋友之间随手一盘不该被规则按住。
     *
     * 但放开之后必须靠「吃将即胜」收口，否则会出现帅被吃了棋还在下。
     */
    @Test
    fun `自由走子不强制解将 吃将即胜`() {
        // 红车在 (5,0)，顺着第 0 列直视黑将 (0,0) —— 黑方处于被将军状态。
        // 黑车放在 (5,4)，它可以横着走到 (5,3)，但那一步**不解将**。
        val g = empty(Triple(5, 0, Xiangqi.CHARIOT), Triple(5, 4, -Xiangqi.CHARIOT))
        g.turn = Xiangqi.BLACK

        // 严格模式：只能走解将的着法，横走一步仍在将军里 → 不合法
        assertFalse("严格模式必须解将", g.targetsFrom(idx(5, 4)).contains(idx(5, 3)))

        g.freeMove = true
        assertTrue("自由走子应允许不解将", g.targetsFrom(idx(5, 4)).contains(idx(5, 3)))

        // 走完这一手局面继续（不因为「没解将」而终局）
        assertTrue(g.move(idx(5, 4), idx(5, 3)))
        assertEquals("该轮到红方", Xiangqi.RED, g.turn)
        assertEquals("还没结束", 0, g.winner)
    }

    @Test
    fun `自由走子吃掉对方帅就赢`() {
        // 红车紧贴黑将 (0,0)，轮到红方
        val g = empty(Triple(1, 0, Xiangqi.CHARIOT))
        g.turn = Xiangqi.RED
        g.freeMove = true

        val king = idx(0, 0)
        assertTrue("黑将就在正上方一格", g.targetsFrom(idx(1, 0)).contains(king))
        assertTrue(g.move(idx(1, 0), king))
        assertEquals("吃将即胜", Xiangqi.RED, g.winner)
        assertTrue(g.isOver)
    }
}
