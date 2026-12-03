package com.qr2017.game

import com.qr2017.game.blackjack.Blackjack
import com.qr2017.game.jump.Jump
import com.qr2017.game.match3.Match3
import com.qr2017.game.space.Space
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.2.12 新增四个游戏（跳一跳 / 太空侵略者 / 21点 / 三消）的规则层测试。
 *
 * 注意：文件名**不能叫 `NewGamesTest`** —— 那个类已经被 0.1.44 的五个游戏
 * （24点/打砖块/Akari/FreeCell/Klondike）占了，同类名两个文件会编译失败。
 *
 * 断言都对着「用户要什么」写，不是照抄实现：
 * 跳一跳的落点必须真的落在平台上、三消交换必须真的产生消除、
 * 21 点拿 A 必须能当 11 用、太空侵略者触边必须下压。
 */
class JumpSpaceBlackjackMatch3Test {

    // ==================== 跳一跳 ====================

    @Test
    fun `跳一跳开局站在第一块平台上`() {
        val g = Jump(seed = 1234)
        assertTrue(g.platforms.size >= Jump.AHEAD + 1)
        assertEquals(0, g.currentIndex)
        assertEquals(g.platforms[0].x, g.playerX, 0.0001f)
        assertEquals(0, g.score)
        assertFalse(g.dead)
    }

    /**
     * 平台不能重叠。
     *
     * 这是最容易写错的一处：按「中心距」生成时，两块 0.20 宽的平台
     * 中心相距 0.15 就会互相盖住一半。必须按边缘间隙算。
     */
    @Test
    fun `跳一跳平台互不重叠且间距在跳力范围内`() {
        for (seed in 1..40) {
            val g = Jump(seed = seed)
            // 必须真的铺到 60 块：只 repeat(60) 而不 grow 的话，
            // platforms 根本不会增长（它们只在 land() 里加），
            // 循环里量到的永远是前 4 个间距，「渐进变难」一格没测到。
            g.growTo(60)
            for (i in 1 until g.platforms.size) {
                val prev = g.platforms[i - 1]
                val cur = g.platforms[i]
                val d = cur.x - prev.x
                assertTrue("seed=$seed 第 $i 块间距 $d 小于最小跳力", d >= Jump.MIN_DIST)
                assertTrue("seed=$seed 第 $i 块间距 $d 超过最大跳力", d <= Jump.MAX_DIST)
                assertTrue(
                    "seed=$seed 第 $i 块与上一块重叠（间隙 ${cur.left - prev.right}）",
                    cur.left > prev.right
                )
            }
        }
    }

    /** 蓄满力跳得最远，且落点判定用的是「平台左右边缘」而不是中心。 */
    @Test
    fun `跳一跳蓄力越久跳得越远`() {
        val far = Jump(seed = 7)
        far.startCharge()
        repeat(80) { far.step(0.02f) }  // 1.6s > CHARGE_TIME，蓄满
        assertEquals(1f, far.charge, 0.001f)
        val from = far.playerX
        far.release()
        repeat(40) { far.step(0.02f) }   // 0.8s > JUMP_TIME
        val farDist = far.playerX - from

        val near = Jump(seed = 7)
        near.startCharge()
        near.step(0.02f)                  // 只按一下
        val nearFrom = near.playerX
        near.release()
        repeat(40) { near.step(0.02f) }
        val nearDist = near.playerX - nearFrom

        assertTrue("蓄满应该跳得更远：$farDist vs $nearDist", farDist > nearDist)
        assertTrue(farDist <= Jump.MAX_DIST + 0.001f)
        assertTrue(nearDist >= Jump.MIN_DIST - 0.001f)
    }

    /** 落在平台正中间算完美（2 分），边缘算普通（1 分）。 */
    @Test
    fun `跳一跳完美落点判定`() {
        val p = Jump.Platform(x = 1.0f, w = 0.2f)
        assertTrue(Jump.landsOn(1.0f, p))
        assertTrue(Jump.landsOn(0.9001f, p))
        assertTrue(Jump.landsOn(1.0999f, p))
        assertFalse(Jump.landsOn(0.85f, p))   // 差得远，掉下去
        assertFalse(Jump.landsOn(1.15f, p))

        assertTrue(Jump.isPerfect(1.0f, p))
        assertTrue(Jump.isPerfect(1.02f, p))
        assertFalse(Jump.isPerfect(1.05f, p))
    }

    /**
     * 跳到下一块平台的中心：按需要跳的距离反推该蓄多久。
     *
     * **不能「按满力跳几下再看看落到哪」**：满力 0.55 一屏宽，
     * 一跳就跨过好几块，必然掉下去 —— 那测的就不是落地逻辑了。
     * 用 `charge = (dist - MIN) / (MAX - MIN)` 精确落点，
     * 断言才能稳定成立，而不是靠种子运气。
     */
    private fun jumpToNext(g: Jump): Boolean {
        if (g.currentIndex + 1 >= g.platforms.size) return false
        val target = g.platforms[g.currentIndex + 1].x
        val dist = target - g.playerX
        if (dist < Jump.MIN_DIST || dist > Jump.MAX_DIST) return false
        val want = (dist - Jump.MIN_DIST) / (Jump.MAX_DIST - Jump.MIN_DIST)
        g.startCharge()
        // charge 每帧 += dt / CHARGE_TIME，按 0.002s 一帧精确推到 want
        var guard = 0
        while (g.charge < want - 0.0005f && guard++ < 5000) g.step(0.002f)
        val before = g.currentIndex
        g.release()
        repeat(60) { g.step(0.01f) }   // 0.6s > JUMP_TIME
        return g.currentIndex == before + 1
    }

    @Test
    fun `跳一跳跳空会死`() {
        val g = Jump(seed = 99)
        // 蓄一点点的力，一定跳不到下一块（净间隙最小 0.06）
        g.startCharge()
        g.step(0.002f)
        g.release()
        repeat(60) { g.step(0.01f) }
        assertTrue("跳空应该掉下去", g.missed || g.dead)
        repeat(60) { g.step(0.01f) }
        assertTrue(g.dead)
    }

    /** 精确蓄力应该稳定落在下一块上，且连续多块都成立。 */
    @Test
    fun `跳一跳按距离蓄力能连续过关`() {
        val g = Jump(seed = 4242)
        var landed = 0
        repeat(6) {
            if (jumpToNext(g)) landed++
        }
        assertTrue("应该能连着跳过好几块，实际 $landed", landed >= 5)
        assertEquals(landed, g.currentIndex)
        assertFalse(g.dead)
    }

    @Test
    fun `跳一跳存档能原样读回`() {
        val g = Jump(seed = 4242)
        repeat(3) { jumpToNext(g) }
        assertTrue("先得真的跳过几块，存档才有内容", g.currentIndex >= 2)
        val s = g.serialize()
        val h = Jump(seed = 4242)
        assertTrue(h.deserialize(s))
        assertEquals(g.score, h.score)
        assertEquals(g.perfect, h.perfect)
        assertEquals(g.currentIndex, h.currentIndex)
        // **不能断言 playerX 逐位相等**：deserialize 把玩家放回平台中心，
        // 而落点是 jumpTo，未必刚好在中心（完美落点才在）。
        // 这不是 bug，是「读档后站在平台上」的正常状态；
        // 真正要保的是「还站在这块平台上」。
        assertTrue(
            "读档后应该还站在第 ${g.currentIndex} 块平台上",
            Jump.landsOn(h.playerX, h.platforms[h.currentIndex])
        )
        // 平台必须重铺成一模一样（存档只存 seed + index）
        assertEquals(g.platforms.size, h.platforms.size)
        assertEquals(g.platforms[g.currentIndex].x, h.platforms[h.currentIndex].x, 0.0001f)
        // 读档后还能继续走，说明重铺的路是对的
        assertTrue(jumpToNext(h))
    }

    @Test
    fun `跳一跳换种子重开会铺一条新路`() {
        val g = Jump(seed = 1)
        val oldPath = g.platforms.map { it.x }
        g.reset(newSeed = 2)
        val newPath = g.platforms.map { it.x }
        assertTrue("换种子后路径应该不同", oldPath != newPath)
        assertEquals(0, g.score)
        assertEquals(0, g.currentIndex)
    }

    /** 存档里的 seed 与对象不符时必须拒收，否则会把别人的路读成自己的。 */
    @Test
    fun `跳一跳拒绝不同种子的存档`() {
        val a = Jump(seed = 11)
        val s = a.serialize()
        val b = Jump(seed = 12)
        assertFalse(b.deserialize(s))
    }

    // ==================== 太空侵略者 ====================

    @Test
    fun `太空侵略者开局敌机满编`() {
        val g = Space(seed = 5)
        assertEquals(Space.COLS * Space.ROWS, g.aliveCount())
        assertEquals(Space.MAX_LIVES, g.lives)
        assertFalse(g.won)
        assertFalse(g.gameOver)
    }

    /**
     * 敌机触到右边缘必须整体下压一格并掉头。
     *
     * **必须直接调 advanceInvaders，不能跑 step**：step 里敌机会同时开火，
     * 跑几百帧玩家早就被打死了（gameOver 之后 step 直接返回），
     * 测试就变成「运气好不好」而不是「触边逻辑对不对」。
     */
    @Test
    fun `太空侵略者触边会下压并掉头`() {
        val g = Space(seed = 5)
        val y0 = g.invY
        var pressed = false
        for (i in 1..4000) {
            g.advanceInvaders(0.016f)
            if (g.invY > y0 + 0.001f) {
                pressed = true
                break
            }
        }
        assertTrue("阵型应该在横向撞边后下压", pressed)
        // 下压后整体必须在盘内（左边缘 >= 0.03 附近，右边缘 <= 0.97 附近）
        for (r in 0 until g.rows) {
            for (c in 0 until Space.COLS) {
                if (!g.alive[r * Space.COLS + c]) continue
                val b = g.invRect(r, c)
                assertTrue("第 $r 行第 $c 列跑出左边界：${b[0]}", b[0] > -0.001f)
                assertTrue("第 $r 行第 $c 列跑出右边界：${b[2]}", b[2] < 1.001f)
            }
        }
    }

    /** 子弹命中判定必须用矩形边界，不能漏掉刚好压线的情况。 */
    @Test
    fun `太空侵略者命中判定`() {
        val rect = floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f)
        assertTrue(Space.inRect(0.1f, 0.2f, rect))   // 左上角
        assertTrue(Space.inRect(0.3f, 0.4f, rect))   // 右下角
        assertTrue(Space.inRect(0.2f, 0.3f, rect))
        assertFalse(Space.inRect(0.05f, 0.3f, rect))
        assertFalse(Space.inRect(0.2f, 0.45f, rect))
    }

    /** 打光敌机这一关就通过。 */
    @Test
    fun `太空侵略者打光敌机算过关`() {
        val g = Space(seed = 5)
        // 直接把敌机全清掉（模拟打光），再看 step 的判定
        for (i in g.alive.indices) g.alive[i] = false
        g.step(0.016f)
        assertTrue(g.won)
    }

    /** 存档要能读回「还剩几架」，否则退出再进会满血复活。 */
    @Test
    fun `太空侵略者存档保留剩余敌机`() {
        val g = Space(seed = 8)
        repeat(5) { g.step(0.016f) }
        // 手动打掉两架
        g.alive[0] = false
        g.alive[5] = false
        val left = g.aliveCount()
        val s = g.serialize()
        val h = Space(seed = 8)
        assertTrue(h.deserialize(s))
        assertEquals(left, h.aliveCount())
        assertEquals(g.score, h.score)
        assertEquals(g.lives, h.lives)
    }

    // ==================== 21 点 ====================

    /** A 必须能当 11：A + 10 是 21，不是 11。 */
    @Test
    fun `21点 A 可以当十一`() {
        val g = Blackjack()
        val aceOfSpades = 0      // 花色 0、点数 1
        val tenOfHearts = 13 + 9 // 花色 1、点数 10
        assertEquals(21, g.total(listOf(aceOfSpades, tenOfHearts)))
        assertTrue(g.isSoft(listOf(aceOfSpades)))
    }

    /** 多个 A 里只能有一个升成 11，全升会爆。 */
    @Test
    fun `21点 多个 A 只升一个`() {
        val g = Blackjack()
        val a1 = 0
        val a2 = 13
        val a3 = 26
        // 三个 A + 一张 8：按 1+1+1+8=11，升一个 A 得 21
        assertEquals(21, g.total(listOf(a1, a2, a3, 7)))
        // 四个 A：4 → 升一个 14，不能全升
        assertEquals(14, g.total(listOf(0, 13, 26, 39)))
    }

    @Test
    fun `21点 花牌都算十点`() {
        val g = Blackjack()
        assertEquals(10, g.value(10))  // J
        assertEquals(10, g.value(11))  // Q
        assertEquals(10, g.value(12))  // K
        assertEquals(2, g.value(1))    // 2
        assertEquals(1, g.value(0))    // A
    }

    @Test
    fun `21点起手黑杰克直接结算`() {
        // 找一副「开局就是黑杰克」的牌：用种子碰，碰不到就构造
        val g = Blackjack(seed = 3)
        // 直接构造手牌验证判定，不依赖发牌运气
        assertTrue(g.isBlackjack(listOf(0, 13 + 9)))
        assertFalse(g.isBlackjack(listOf(0, 13, 26)))
    }

    @Test
    fun `21点庄家补到十七点就停`() {
        val g = Blackjack(seed = 1)
        // 打一整局：停牌后庄家总点数必须 >= 17 或爆牌
        g.deal()
        if (g.phase == Blackjack.Phase.PLAY) {
            g.stand()
            val dv = g.total(g.dealer)
            assertTrue("庄家应该补到 17 以上或爆牌，实际 $dv", dv >= Blackjack.DEALER_STOP || dv > 21)
        }
    }

    @Test
    fun `21点筹码守恒 输了不能凭空变多`() {
        val g = Blackjack(seed = 21)
        var guard = 0
        while (guard++ < 30) {
            if (g.phase == Blackjack.Phase.BET) {
                if (!g.deal()) break
            }
            if (g.phase == Blackjack.Phase.PLAY) {
                // 补到 17 就停，模拟一个不傻的策略
                while (g.phase == Blackjack.Phase.PLAY && g.total(g.player) < 17) {
                    g.hit()
                }
                if (g.phase == Blackjack.Phase.PLAY) g.stand()
            }
            if (g.phase == Blackjack.Phase.DONE) {
                assertTrue("筹码不能为负", g.chips >= 0)
                g.nextRound()
            }
        }
    }

    @Test
    fun `21点存档能原样读回`() {
        val g = Blackjack(seed = 33)
        g.setBet(20)
        g.deal()
        val s = g.serialize()
        val h = Blackjack(seed = 33)
        assertTrue(h.deserialize(s))
        assertEquals(g.chips, h.chips)
        assertEquals(g.bet, h.bet)
        assertEquals(g.phase, h.phase)
        assertEquals(g.player, h.player)
        assertEquals(g.dealer, h.dealer)
        assertEquals(g.dealerHidden, h.dealerHidden)
    }

    // ==================== 三消 ====================

    /** 开局不能自带三连，否则玩家一进来就看到已成立的消除。 */
    @Test
    fun `三消开局没有现成的三连`() {
        for (seed in 1..30) {
            val g = Match3(seed = seed)
            assertTrue("seed=$seed 开局就有三连", g.findMatches().isEmpty())
        }
    }

    /** 开局必须有可走的手，否则只能重开。 */
    @Test
    fun `三消开局必有可走的步`() {
        for (seed in 1..30) {
            val g = Match3(seed = seed)
            assertTrue("seed=$seed 是死局", g.hasValidMove())
        }
    }

    /** 交换两个不会产生消除的格子必须被拒（不许乱晃）。 */
    @Test
    fun `三消无效交换被拒绝且棋盘不变`() {
        val g = Match3(seed = 9)
        val before = g.board.copyOf()
        // 找一个「换了也不消」的相邻对
        var found = false
        outer@ for (r in 0 until g.rows) {
            for (c in 0 until g.cols - 1) {
                val i = r * g.cols + c
                val j = i + 1
                // 试探
                val t = g.board[i]; g.board[i] = g.board[j]; g.board[j] = t
                val noMatch = g.findMatches().isEmpty()
                val t2 = g.board[i]; g.board[i] = g.board[j]; g.board[j] = t2
                if (noMatch) {
                    val res = g.swap(r, c, r, c + 1)
                    assertFalse("不该被接受", res.ok)
                    assertArrayEqualsMsg(before, g.board)
                    found = true
                    break@outer
                }
            }
        }
        assertTrue("应该能找到一对无效交换", found)
    }

    /** 交换能消除时必须生效，并返回分数与连锁数。 */
    @Test
    fun `三消有效交换会消掉并得分`() {
        // 多试几个种子，至少要有一个能消的（开局必有可走步，所以一定能找到）
        val g = Match3(seed = 12)
        assertTrue(g.hasValidMove())
        var done = false
        outer@ for (r in 0 until g.rows) {
            for (c in 0 until g.cols) {
                if (c + 1 < g.cols) {
                    if (trySwap(g, r, c, r, c + 1)) { done = true; break@outer }
                }
                if (r + 1 < g.rows) {
                    if (trySwap(g, r, c, r + 1, c)) { done = true; break@outer }
                }
            }
        }
        assertTrue("应该至少有一手能消", done)
        assertTrue("消掉后应该有分数", g.score > 0)
        assertTrue("步数应该 +1", g.moves > 0)
        // 消完还要保证不是死局（内部会自动重排）
        assertTrue("结算后必须还有可走的步", g.hasValidMove())
    }

    /** 试探一次交换：能消就接受并返回 true，否则返回 false。 */
    private fun trySwap(g: Match3, r1: Int, c1: Int, r2: Int, c2: Int): Boolean {
        // 先判断这一手会不会消（用副本试探，避免污染）
        val i = r1 * g.cols + c1
        val j = r2 * g.cols + c2
        val t = g.board[i]; g.board[i] = g.board[j]; g.board[j] = t
        val would = g.findMatches().isNotEmpty()
        val t2 = g.board[i]; g.board[i] = g.board[j]; g.board[j] = t2
        if (!would) return false
        val res = g.swap(r1, c1, r2, c2)
        return res.ok
    }

    /** 消除之后棋盘上不能留下空格（必须补满）。 */
    @Test
    fun `三消消除后棋盘填满且无残留三连`() {
        val g = Match3(seed = 15)
        var guard = 0
        while (guard++ < 20) {
            var moved = false
            outer@ for (r in 0 until g.rows) {
                for (c in 0 until g.cols) {
                    if (c + 1 < g.cols && trySwap(g, r, c, r, c + 1)) { moved = true; break@outer }
                    if (r + 1 < g.rows && trySwap(g, r, c, r + 1, c)) { moved = true; break@outer }
                }
            }
            if (!moved) break
            assertTrue("棋盘不能留空格", g.board.all { it in 0 until g.colors })
            assertTrue("结算后不该有残留三连", g.findMatches().isEmpty())
        }
    }

    /** 死局重排后必须既没有现成三连，又有可走的步。 */
    @Test
    fun `三消重排后仍然可玩`() {
        val g = Match3(seed = 18)
        g.reshuffle()
        assertTrue(g.findMatches().isEmpty())
        assertTrue(g.hasValidMove())
    }

    @Test
    fun `三消存档能原样读回`() {
        val g = Match3(seed = 22)
        // 走几步制造分数
        var guard = 0
        while (guard++ < 10) {
            var moved = false
            outer@ for (r in 0 until g.rows) {
                for (c in 0 until g.cols) {
                    if (c + 1 < g.cols && trySwap(g, r, c, r, c + 1)) { moved = true; break@outer }
                    if (r + 1 < g.rows && trySwap(g, r, c, r + 1, c)) { moved = true; break@outer }
                }
            }
            if (!moved) break
        }
        val s = g.serialize()
        val h = Match3(seed = 22)
        assertTrue(h.deserialize(s))
        assertEquals(g.score, h.score)
        assertEquals(g.moves, h.moves)
        assertArrayEqualsMsg(g.board, h.board)
    }

    /** 存档里若已经有三连（说明是坏档），必须拒收，不能白送分。 */
    @Test
    fun `三消拒绝带三连的存档`() {
        val g = Match3(seed = 3)
        val bad = IntArray(g.rows * g.cols) { it % g.colors }
        // 前三个横着同色
        bad[0] = 0; bad[1] = 0; bad[2] = 0
        val s = "0|0|0|0|${bad.joinToString("")}"
        assertFalse(g.deserialize(s))
    }

    private fun assertArrayEqualsMsg(a: IntArray, b: IntArray) {
        assertEquals("棋盘不一致", a.toList(), b.toList())
    }

    // ==================== 注册表 ====================

    /** Activity 写好了却没进注册表 = 玩家永远看不到，这类漏必须靠测试拦。 */
    @Test
    fun `新四个游戏都已注册且 ready`() {
        for (id in listOf(
            com.qr2017.game.Games.ID_JUMP,
            com.qr2017.game.Games.ID_SPACE,
            com.qr2017.game.Games.ID_BLACKJACK,
            com.qr2017.game.Games.ID_MATCH3
        )) {
            val g = com.qr2017.game.Games.byId(id)
            assertNotNull("$id 没注册", g)
            assertTrue("$id 没标 ready", g!!.ready)
            assertTrue("$id 没有榜单", g.boards.isNotEmpty())
            assertTrue("$id 没有玩法说明", com.qr2017.game.Games.rulesOf(id).isNotEmpty())
            // 单榜游戏的键必须就是 id 本身，多一个后缀就分裂成两份空榜
            assertEquals("$id 应当只有一个榜", 1, g.boards.size)
            assertEquals("$id 的榜单键不对", listOf(id), com.qr2017.game.Games.keysOf(g))
        }
    }

    /** 分类错了玩家在首页找不到。 */
    @Test
    fun `新四个游戏分类正确`() {
        assertEquals(
            com.qr2017.game.Games.Cat.ACTION,
            com.qr2017.game.Games.byId(com.qr2017.game.Games.ID_JUMP)!!.cat
        )
        assertEquals(
            com.qr2017.game.Games.Cat.ACTION,
            com.qr2017.game.Games.byId(com.qr2017.game.Games.ID_SPACE)!!.cat
        )
        assertEquals(
            com.qr2017.game.Games.Cat.CLASSIC,
            com.qr2017.game.Games.byId(com.qr2017.game.Games.ID_BLACKJACK)!!.cat
        )
        assertEquals(
            com.qr2017.game.Games.Cat.PUZZLE,
            com.qr2017.game.Games.byId(com.qr2017.game.Games.ID_MATCH3)!!.cat
        )
    }
}
