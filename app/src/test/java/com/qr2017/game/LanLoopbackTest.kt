package com.qr2017.game

import com.qr2017.game.gomoku.Gomoku
import com.qr2017.game.gomoku.GomokuLanAdapter
import com.qr2017.game.net.LanClient
import com.qr2017.game.net.LanHost
import com.qr2017.game.net.LanSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 真 socket 回环对打：本机开房、本机加入，走真实的 TCP 45771。
 *
 * ## 为什么这个测试比协议单测重要
 *
 * 0.2.13 发出去后的第一条反馈是「能看到房间，但进不去」。协议解析、
 * 重放逻辑全是对的 —— 坏的是**连接本身**。而原来那套测试里，
 * `LanHost` 和 `LanClient` 一行都没被执行过。它们只依赖 `java.net`，
 * 完全可以在 JVM 里对打，却没有测。这就是「测了协议，没测连接」。
 *
 * 所以这里只回答一个问题：**两头能不能真的握手、落子、同步、放座位。**
 *
 * ## 线程模型必须照着生产写
 *
 * 生产里 `post` 是 `Handler(mainLooper)`，所有 adapter 调用都在主线程，
 * 所以 `tokens` 只有一条线程碰。测试如果直接 `{ it.run() }`，
 * 回调就跑在网络读线程上，和测试线程改同一个 `ArrayList` ——
 * 那种测试会偶发失败，而且是"跑十次挂一次"的偶发，比不测更浪费时间。
 *
 * 所以每个会话配一个**单线程执行器**充当主线程：连 `sendMove` 也提交进去，
 * 保证所有状态变更按生产里的顺序串行发生。
 *
 * ## 回调里不做断言
 *
 * 回调抛出的异常会被网络线程吞掉，测试照样"通过"。所以回调只记录事件，
 * 断言全部放在测试线程上做。
 */
class LanLoopbackTest {

    private val closers = ArrayList<() -> Unit>()

    @After
    fun tearDown() {
        for (c in closers) {
            try { c() } catch (_: Exception) {}
        }
        closers.clear()
        // 让端口回到可绑定状态，否则下一个用例 bind 会撞 TIME_WAIT
        Thread.sleep(200)
    }

    /** 一个"主线程" + 事件记录。 */
    private class Peer {
        val exec = Executors.newSingleThreadExecutor()
        val events = Events()
        val post: (Runnable) -> Unit = { r -> exec.execute(r) }

        /** 在主线程上跑一段并等它结束 —— 相当于用户点了一下。 */
        fun onMain(block: () -> Unit) {
            // 这里必须写 lambda 字面量：Kotlin 的 SAM 转换只对字面量生效，
            // 直接 submit(block) 传一个 ()->Unit 变量是类型不匹配，编译不过。
            exec.submit { block() }.get(5, TimeUnit.SECONDS)
        }

        fun shutdown() {
            exec.shutdownNow()
        }
    }

    private class Events : LanSession.Listener {
        val errors = CopyOnWriteArrayList<String>()
        val moves = CopyOnWriteArrayList<String>()
        val peerLeft = CopyOnWriteArrayList<String>()
        @Volatile var readySeat = -1
        @Volatile var peerTrying = false
        val readyLatch = CountDownLatch(1)
        val moveLatch = CountDownLatch(1)

        override fun onPeerTrying() {
            peerTrying = true
        }

        override fun onReady(seat: Int) {
            readySeat = seat
            readyLatch.countDown()
        }

        override fun onMove(token: String, seat: Int) {
            moves.add(token)
            moveLatch.countDown()
        }

        /** 换先后手时收到的新座位。房主自己换座也会回调，所以两侧都要记。 */
        val seatChanges = CopyOnWriteArrayList<Int>()

        override fun onSeatChanged(seat: Int) {
            seatChanges.add(seat)
        }

        override fun onPeerLeft(reason: String) {
            peerLeft.add(reason)
        }

        override fun onError(message: String) {
            errors.add(message)
        }
    }

    private fun await(latch: CountDownLatch, timeoutMs: Long = 10_000): Boolean =
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)

    /** 轮询等某个条件成立，避免 sleep 固定时长。 */
    private fun waitUntil(timeoutMs: Long = 10_000, cond: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (cond()) return true
            Thread.sleep(20)
        }
        return cond()
    }

    @Test
    fun `client connects, handshake works, and both sides agree on every move`() {
        val hostPeer = Peer()
        val hostAdapter = GomokuLanAdapter()
        val host = LanHost(hostAdapter, hostPeer.post, hostPeer.events)
        closers.add { host.close(); hostPeer.shutdown() }
        host.start()

        val cliPeer = Peer()
        val cliAdapter = GomokuLanAdapter()
        val client = LanClient("127.0.0.1", cliAdapter, cliPeer.post, cliPeer.events)
        closers.add { client.close(); cliPeer.shutdown() }
        client.start()

        // 1. 握手：客户端拿到后手座位
        assertTrue(
            "客户端 10 秒内没连上。主机错误=${hostPeer.events.errors}，客户端错误=${cliPeer.events.errors}",
            await(cliPeer.events.readyLatch)
        )
        assertEquals("客户端应该坐后手", 1, cliPeer.events.readySeat)
        assertTrue("主机应该知道有人来连了", hostPeer.events.peerTrying)
        assertTrue("握手不该报错：${cliPeer.events.errors}", cliPeer.events.errors.isEmpty())

        // 2. 主机（黑，先手）落子 → 客户端收到并落到同一格
        hostPeer.onMain { host.sendMove("7,7") }
        assertTrue(
            "主机走了棋，客户端没收到。客户端错误=${cliPeer.events.errors}",
            await(cliPeer.events.moveLatch)
        )
        assertEquals(listOf("7,7"), cliPeer.events.moves)
        assertEquals("客户端局面没跟上", Gomoku.BLACK, cliAdapter.game.at(7, 7))

        // 3. 客户端（白）落子 → 主机收到并落到同一格
        cliPeer.onMain { client.sendMove("7,8") }
        assertTrue(
            "主机没收到对方那一步。客户端错误=${cliPeer.events.errors}",
            waitUntil { hostPeer.events.moves.size >= 2 }
        )
        assertEquals(listOf("7,7", "7,8"), hostPeer.events.moves)
        assertEquals("主机局面没跟上", Gomoku.WHITE, hostAdapter.game.at(7, 8))

        // 客户端是"等回声才落子"的，所以它那边要晚一步。
        // 不等就比对局面，会偶发地比到"客户端还没收到 echo"的中间态 ——
        // 那种失败只在慢机器上出现，最难查。
        assertTrue(
            "客户端没收到自己那步的回声。客户端错误=${cliPeer.events.errors}",
            waitUntil { cliPeer.events.moves.size >= 2 }
        )

        // 双方棋盘必须完全一致 —— 这是联机唯一不能错的东西
        assertEquals("两边局面分叉了", hostAdapter.game.serialize(), cliAdapter.game.serialize())
    }

    @Test
    fun `second client is told the room is full`() {
        val hostPeer = Peer()
        val host = LanHost(GomokuLanAdapter(), hostPeer.post, hostPeer.events)
        closers.add { host.close(); hostPeer.shutdown() }
        host.start()

        val firstPeer = Peer()
        val first = LanClient("127.0.0.1", GomokuLanAdapter(), firstPeer.post, firstPeer.events)
        closers.add { first.close(); firstPeer.shutdown() }
        first.start()
        assertTrue("第一个客户端没连上", await(firstPeer.events.readyLatch))

        // 第二个人来：必须明确被拒，不能默默占着座位
        val secondPeer = Peer()
        val second = LanClient("127.0.0.1", GomokuLanAdapter(), secondPeer.post, secondPeer.events)
        closers.add { second.close(); secondPeer.shutdown() }
        second.start()

        assertTrue(
            "第二个人应该收到「房间满了」，实际错误=${secondPeer.events.errors}",
            waitUntil { secondPeer.events.errors.isNotEmpty() }
        )
        assertTrue(
            "提示应该说明房间满了，实际=${secondPeer.events.errors}",
            secondPeer.events.errors.any { it.contains("满") }
        )
        assertTrue("第二个人不该拿到座位", secondPeer.events.readySeat < 0)
    }

    @Test
    fun `seat is released after peer leaves so a new player can join`() {
        val hostPeer = Peer()
        val host = LanHost(GomokuLanAdapter(), hostPeer.post, hostPeer.events)
        closers.add { host.close(); hostPeer.shutdown() }
        host.start()

        // 第一个人连上再走人
        val firstPeer = Peer()
        val first = LanClient("127.0.0.1", GomokuLanAdapter(), firstPeer.post, firstPeer.events)
        closers.add { first.close(); firstPeer.shutdown() }
        first.start()
        assertTrue("第一个人没连上", await(firstPeer.events.readyLatch))
        first.close()

        // 等主机把座位放掉。
        // 不放的话就是「房间一直能搜到，但谁都进不去，只能重开 App」。
        assertTrue("主机没有察觉第一个人离开", waitUntil { !host.hasPeer() })

        val secondPeer = Peer()
        val second = LanClient("127.0.0.1", GomokuLanAdapter(), secondPeer.post, secondPeer.events)
        closers.add { second.close(); secondPeer.shutdown() }
        second.start()

        assertTrue(
            "第一个人走后第二个人进不来（座位没释放）。错误=${secondPeer.events.errors}",
            await(secondPeer.events.readyLatch)
        )
        assertEquals(1, secondPeer.events.readySeat)
    }

    @Test
    fun `closing the host tells the client instead of leaving it hanging`() {
        val hostPeer = Peer()
        val host = LanHost(GomokuLanAdapter(), hostPeer.post, hostPeer.events)
        closers.add { host.close(); hostPeer.shutdown() }
        host.start()

        val cliPeer = Peer()
        val client = LanClient("127.0.0.1", GomokuLanAdapter(), cliPeer.post, cliPeer.events)
        closers.add { client.close(); cliPeer.shutdown() }
        client.start()
        assertTrue("客户端没连上", await(cliPeer.events.readyLatch))

        // 主机退出：客户端必须收到提示，而不是永远停在"对手思考中"
        hostPeer.onMain { host.close() }
        assertTrue(
            "主机关了，客户端没有任何反应（会一直卡着）。" +
                "peerLeft=${cliPeer.events.peerLeft} errors=${cliPeer.events.errors}",
            waitUntil {
                cliPeer.events.peerLeft.isNotEmpty() ||
                    cliPeer.events.errors.isNotEmpty() ||
                    !client.hasSeat()
            }
        )
    }

    // -------------------------------------------------------- 先后手

    /**
     * 房主选「我后手」时，座位必须真的反过来。
     *
     * 原来房主写死坐 0（先手），客人永远后手 —— 用户报的「联机没法换先后手」
     * 就是这里。协议字段本来就有（`WELCOME <seat>`），只是主机永远发 1。
     */
    @Test
    fun `房主选后手时客人坐先手`() {
        val hostPeer = Peer()
        val hostAdapter = GomokuLanAdapter()
        val host = LanHost(hostAdapter, hostPeer.post, hostPeer.events, initialSeat = 1)
        closers.add { host.close(); hostPeer.shutdown() }
        host.start()

        val cliPeer = Peer()
        val cliAdapter = GomokuLanAdapter()
        val client = LanClient("127.0.0.1", cliAdapter, cliPeer.post, cliPeer.events)
        closers.add { client.close(); cliPeer.shutdown() }
        client.start()

        assertTrue(
            "没连上。主机=${hostPeer.events.errors} 客机=${cliPeer.events.errors}",
            await(cliPeer.events.readyLatch)
        )
        assertEquals("房主选后手 → 客人应当是先手", 0, cliPeer.events.readySeat)

        // 轮到谁必须跟着座位走：客人是先手，客人先落子应该能成功
        cliPeer.onMain { client.sendMove("7,7") }
        assertTrue(
            "客人（先手）落子失败。错误=${cliPeer.events.errors}",
            waitUntil { hostAdapter.game.at(7, 7) == Gomoku.BLACK }
        )

        // 房主此时是后手，轮到他 —— 主机这边落子应当成功
        hostPeer.onMain { host.sendMove("7,8") }
        assertTrue(
            "房主（后手）第二步落子失败。错误=${hostPeer.events.errors}",
            waitUntil { cliAdapter.game.at(7, 8) == Gomoku.WHITE }
        )
        assertEquals("两边局面分叉了", hostAdapter.game.serialize(), cliAdapter.game.serialize())
    }

    /**
     * 开局前换先后手：对面必须收到新座位并重新对齐。
     *
     * 只改主机自己的 `mySeat` 而不通知对面，对面会一直按旧座位判
     * 「轮到我了吗」—— 表现是「对面走完了，我这还显示等对方」。
     */
    @Test
    fun `开局前换先后手对面会收到新座位`() {
        val hostPeer = Peer()
        val host = LanHost(GomokuLanAdapter(), hostPeer.post, hostPeer.events)
        closers.add { host.close(); hostPeer.shutdown() }
        host.start()

        val cliPeer = Peer()
        val cliAdapter = GomokuLanAdapter()
        val client = LanClient("127.0.0.1", cliAdapter, cliPeer.post, cliPeer.events)
        closers.add { client.close(); cliPeer.shutdown() }
        client.start()
        assertTrue("没连上", await(cliPeer.events.readyLatch))
        assertEquals("默认客人后手", 1, cliPeer.events.readySeat)

        // 房主让出先手
        hostPeer.onMain { host.setSeat(1) }
        assertTrue(
            "对面没收到换座通知。seatChanges=${cliPeer.events.seatChanges}",
            waitUntil { cliPeer.events.seatChanges.contains(0) }
        )
        assertEquals("房主自己也要收到回调", 1, hostPeer.events.seatChanges.lastOrNull() ?: -1)

        // 换完之后客人（现在是先手）落子必须能成功
        cliPeer.onMain { client.sendMove("8,8") }
        assertTrue(
            "换座后客人落子被拒。错误=${cliPeer.events.errors}",
            waitUntil { cliAdapter.game.at(8, 8) == Gomoku.BLACK }
        )
    }

    /** 走了子就不许换先后手 —— 否则局面和"该谁走"会立刻对不上。 */
    @Test
    fun `走子之后不许换先后手`() {
        val hostPeer = Peer()
        val host = LanHost(GomokuLanAdapter(), hostPeer.post, hostPeer.events)
        closers.add { host.close(); hostPeer.shutdown() }
        host.start()

        val cliPeer = Peer()
        val client = LanClient("127.0.0.1", GomokuLanAdapter(), cliPeer.post, cliPeer.events)
        closers.add { client.close(); cliPeer.shutdown() }
        client.start()
        assertTrue("没连上", await(cliPeer.events.readyLatch))

        hostPeer.onMain { host.sendMove("7,7") }
        assertTrue("主机第一步没走成", waitUntil { host.playedMoves() == 1 })

        var ok = true
        hostPeer.onMain { ok = host.setSeat(1) }
        assertTrue("一步走完之后不该允许换座", !ok)
        assertEquals("座位不该变", 0, host.mySeatNow())
    }

}
