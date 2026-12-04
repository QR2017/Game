package com.qr2017.game

import com.qr2017.game.gomoku.Gomoku
import com.qr2017.game.gomoku.GomokuLanAdapter
import com.qr2017.game.net.LanProto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 局域网对战的协议与五子棋适配层。
 *
 * 这里能测的都测了，**测不到的必须写清楚**：
 * 真正的 socket 收发、UDP 广播、断线重连本仓库没有测（要开端口，
 * CI 环境里也不稳）。那些只能靠真机两台跑一遍。
 * 所以这套测试的价值不是"联机没问题"，而是"协议解析和重放不会悄悄错"。
 *
 * 为什么重放测试值得单独写：联机最恶心的 bug 是**两边局面不一致**，
 * 而且不报错 —— 一个人看到自己赢了、另一个还在下。只要重放是确定性的，
 * 这种分叉就不可能发生。
 */
class LanTest {

    // ---------- 协议 ----------

    @Test
    fun `every message survives encode then parse`() {
        val msgs = listOf(
            LanProto.Msg.Hello(LanProto.VERSION, "gomoku"),
            LanProto.Msg.Welcome(1),
            LanProto.Msg.Sync(listOf("7,7", "8,8")),
            LanProto.Msg.Move("7,7"),
            LanProto.Msg.Err("还没轮到你"),
            LanProto.Msg.Bye("对手离开了"),
            LanProto.Msg.Full,
            LanProto.Msg.Ping,
            LanProto.Msg.Pong
        )
        for (m in msgs) {
            val back = LanProto.parse(LanProto.encode(m))
            assertEquals("${m::class.simpleName} 编解码不一致", m, back)
        }
    }

    @Test
    fun `empty sync is legal and means new game`() {
        // 开局和重开都发 SYNC 0。把它当错误的话，重开永远同步不过来
        val m = LanProto.parse("SYNC 0")
        assertEquals(LanProto.Msg.Sync(emptyList()), m)

        // 反过来：编码空列表不能编成 "SYNC " 这种带空格的残缺串
        assertEquals("SYNC 0", LanProto.encode(LanProto.Msg.Sync(emptyList())))
    }

    @Test
    fun `sync with wrong token count is rejected`() {
        // 数量对不上就是坏包。半懂不懂地重放比直接断线危险得多
        assertNull(LanProto.parse("SYNC 3 7,7 8,8"))
        assertNull(LanProto.parse("SYNC -1"))
        assertNull(LanProto.parse("SYNC"))
    }

    @Test
    fun `garbage is rejected instead of guessed`() {
        assertNull(LanProto.parse(""))
        assertNull(LanProto.parse("   "))
        assertNull(LanProto.parse("WHAT 1 2"))
        assertNull(LanProto.parse("WELCOME abc"))
        assertNull(LanProto.parse("HELLO 1"))
    }

    @Test
    fun `err keeps spaces in reason`() {
        // 拒绝原因是中文短句，中间可能有空格；split(' ') 之后要拼回去
        val m = LanProto.parse("ERR 这步 不合法") as LanProto.Msg.Err
        assertEquals("这步 不合法", m.reason)
    }

    // ---------- 五子棋适配层 ----------

    @Test
    fun `token is row comma col`() {
        val a = GomokuLanAdapter()
        assertTrue(a.play("7,7"))
        assertEquals(Gomoku.BLACK, a.game.at(7, 7))
        assertTrue(a.play("7,8"))
        assertEquals(Gomoku.WHITE, a.game.at(7, 8))
    }

    @Test
    fun `bad token never touches the board`() {
        val a = GomokuLanAdapter()
        a.play("7,7")
        val before = a.game.serialize()

        for (bad in listOf("", "7", "7,7,7", "a,b", "-1,0", "0,15", "15,0", " ", "7,")) {
            assertFalse("应拒绝：$bad", a.play(bad))
        }
        assertEquals("非法 token 改了局面", before, a.game.serialize())
    }

    @Test
    fun `replay rebuilds the exact same position`() {
        val src = GomokuLanAdapter()
        val moves = listOf("7,7", "7,8", "8,8", "8,9", "9,9")
        for (t in moves) assertTrue(src.play(t))

        val dst = GomokuLanAdapter()
        assertTrue(dst.replayAll(moves))
        assertEquals(src.game.serialize(), dst.game.serialize())
    }

    @Test
    fun `replay failure leaves the old position untouched`() {
        val a = GomokuLanAdapter()
        a.play("7,7")

        // 第二条就重复落子 → 整体失败，但不能把上面那步也弄丢
        assertFalse(a.replayAll(listOf("9,9", "9,9")))
        assertEquals("失败的重放不该动真身", Gomoku.BLACK, a.game.at(7, 7))
        assertEquals(Gomoku.EMPTY, a.game.at(9, 9))
        assertEquals(1, a.game.movesOfBlack)
    }

    @Test
    fun `winner maps to seat not color`() {
        val a = GomokuLanAdapter()
        // 黑连成五个（座位 0）
        for (i in 0 until 5) {
            a.play("${i},0")   // 黑
            if (i < 4) a.play("${i},1")  // 白
        }
        assertTrue(a.isOver())
        assertFalse(a.isDraw())
        assertEquals(0, a.winnerSeat())
    }

    @Test
    fun `no winner yet is minus one`() {
        val a = GomokuLanAdapter()
        assertEquals(-1, a.winnerSeat())
        assertFalse(a.isOver())
    }

    @Test
    fun `copyFrom does not alias the source`() {
        // 拷过去之后改原局，副本不能跟着变 —— 否则"临时局搬进真身"等于没搬
        val src = Gomoku()
        src.place(7, 7)
        val dst = Gomoku()
        dst.copyFrom(src)
        src.place(0, 0)
        assertEquals(Gomoku.BLACK, dst.at(7, 7))
        assertEquals(Gomoku.EMPTY, dst.at(0, 0))
    }

    // ---------- 注册表 ----------

    @Test
    fun `lan entry exists but is not a scored game`() {
        val info = Games.byId(Games.ID_LAN)!!
        assertTrue("局域网入口要能点进去", info.ready)
        assertFalse("联机局不记成绩，不能进排行榜", Games.withRecords.any { it.id == Games.ID_LAN })
        assertTrue("要能在首页看到", Games.all.any { it.id == Games.ID_LAN })
        assertTrue("需要玩法说明", Games.rulesOf(Games.ID_LAN).size >= 3)
    }
}
