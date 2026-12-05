package com.qr2017.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 榜单键的拼接。
 *
 * 这类逻辑最容易出的错不是崩溃，而是**写和读拼出不同的字符串** ——
 * 表现是"成绩记了，排行榜上却没有"，而且完全不报错，很难查。
 * 所以把契约定成测试。
 */
class GamesTest {

    @Test
    fun `single board game uses plain id as key`() {
        val g = Games.byId(Games.ID_2048)!!
        assertEquals("2048", Games.key(g.id, g.boards.first()))
        assertEquals(listOf("2048"), Games.keysOf(g))
    }

    @Test
    fun `multi board game separates each board`() {
        val g = Games.byId(Games.ID_MINES)!!
        assertEquals(3, g.boards.size)
        assertEquals(listOf("minesweeper/0", "minesweeper/1", "minesweeper/2"), Games.keysOf(g))
    }

    @Test
    fun `board keys are all distinct`() {
        // 键撞了就会两个难度共用一个榜，玩家会觉得"成绩乱了"
        val all = Games.all.flatMap { Games.keysOf(it) }
        assertEquals("所有榜单键必须唯一", all.size, all.toSet().size)
    }

    @Test
    fun `every ready game has at least one board`() {
        for (g in Games.withRecords) {
            assertTrue("${g.name} 没有榜单分组", g.boards.isNotEmpty())
        }
    }

    @Test
    fun `klotski has one board per layout`() {
        // 12 种布局最少步数从 24 到 117，混在一个榜里没意义
        val g = Games.byId(Games.ID_KLOTSKI)!!
        assertEquals(com.qr2017.game.klotski.KlotskiLayouts.total, g.boards.size)
        assertEquals("klotski/0", Games.keysOf(g).first())
    }

    @Test
    fun `sokoban has one board per level`() {
        val g = Games.byId(Games.ID_SOKOBAN)!!
        assertEquals(com.qr2017.game.sokoban.SokobanLevels.total, g.boards.size)
    }

    @Test
    fun `puzzle15 has one board per size`() {
        val g = Games.byId(Games.ID_PUZZLE15)!!
        assertEquals(3, g.boards.size)
        assertEquals(listOf("puzzle15/0", "puzzle15/1", "puzzle15/2"), Games.keysOf(g))
        assertEquals("3×3", g.boards.first().label)
    }

    @Test
    fun `ai games separate each difficulty`() {
        // 简单档 10 步赢和困难档 60 步赢不能同榜，否则简单档必然霸榜
        for (id in listOf(Games.ID_GOMOKU, Games.ID_OTHELLO)) {
            val g = Games.byId(id)!!
            assertEquals("$id 应有三个难度档", 3, g.boards.size)
            assertEquals(listOf("简单", "普通", "困难"), g.boards.map { it.label })
            assertEquals(listOf("$id/0", "$id/1", "$id/2"), Games.keysOf(g))
        }
    }

    @Test
    fun `new board games are registered in the board category`() {
        // 斗兽棋、西洋跳棋、中国象棋都是两人对弈，必须落在「对弈」分类下，
        // 否则首页会把它们混进动脑区，用户找不着
        for (id in listOf(
            Games.ID_JUNGLE, Games.ID_DRAUGHTS, Games.ID_XIANGQI, Games.ID_CHESS,
            Games.ID_ARMY, Games.ID_CONNECT6, Games.ID_QUORIDOR, Games.ID_SANTORINI,
            Games.ID_BANQI, Games.ID_TICTACTOE, Games.ID_HEX, Games.ID_AMAZONS,
            Games.ID_PENTAGO
        )) {
            val g = Games.byId(id)
            assertTrue("$id 没注册", g != null)
            assertEquals("$id 应在对弈分类", Games.Cat.BOARD, g!!.cat)
            assertEquals("$id 应有三个难度档", 3, g.boards.size)
            assertEquals(listOf("$id/0", "$id/1", "$id/2"), Games.keysOf(g))
        }
    }

    /**
     * 新棋类的榜单键不能和老的撞。
     *
     * 撞了不会崩，但两个游戏的成绩会混进同一个榜 —— 这种错很安静，
     * 只有用户发现「我的六子棋记录里怎么有五子棋成绩」才会暴露。
     */
    @Test
    fun `新棋类的榜单键互不冲突`() {
        val ids = listOf(
            Games.ID_CONNECT6, Games.ID_QUORIDOR, Games.ID_SANTORINI, Games.ID_ARMY,
            Games.ID_BANQI, Games.ID_TICTACTOE, Games.ID_HEX, Games.ID_AMAZONS,
            Games.ID_PENTAGO
        )
        val keys = ids.flatMap { id -> Games.keysOf(Games.byId(id)!!) }
        assertEquals("榜单键有重复：$keys", keys.size, keys.toSet().size)
    }

    @Test
    fun `minesweeper boards match activity difficulty count`() {
        // 扫雷界面里的 levels 有三档，榜单分组也必须是三档。
        // 多一档会出现永远空的榜，少一档会有一段成绩无处可存。
        val g = Games.byId(Games.ID_MINES)!!
        assertEquals(3, g.boards.size)
        assertEquals("初级", g.boards[0].label)
        assertEquals("中级", g.boards[1].label)
        assertEquals("高级", g.boards[2].label)
    }

    @Test
    fun `every playable game has rules`() {
        // 玩家点不出规则说明的三个原因里，"新游戏忘了写"是最容易发生的：
        // 代码能跑、能玩、CI 全绿，就是没人知道怎么玩。
        // 这里把它变成编译期之后立刻会红的错误。
        val missing = Games.all.filter { it.ready && Games.rulesOf(it.id).isEmpty() }
        assertEquals("这些游戏没有玩法说明：${missing.map { it.id }}", 0, missing.size)
    }

    @Test
    fun `rules are structured in sections`() {
        // 0.2.23 改成分段式：目标 / 怎么玩 / 怎么算赢 / 小贴士。
        //
        // 原来的形状是一列平铺短句、每句卡 44 字，那个形状只够写"电报体" ——
        // 玩家的反馈是"太简陋、看不懂"。问题不在句子不够精炼，
        // 而在没有结构：目标、操作、胜负、反直觉的点全混成一列。
        //
        // 所以这里断言的重点从"够短"变成"分得清层次"。
        for (g in Games.all) {
            val book = Games.ruleBook(g.id)
            if (book.isEmpty()) continue

            assertTrue("${g.id} 说明段落太少（${book.size} 段），至少 3 段", book.size >= 3)
            assertTrue("${g.id} 说明段落太多（${book.size} 段），该合并了", book.size <= 6)

            // 第一段必须是「目标」：没玩过的人第一眼要知道自己要干什么
            assertEquals("${g.id} 第一段必须是「目标」", "目标", book[0].title)

            for (sec in book) {
                assertTrue("${g.id} 有空的段落标题", sec.title.isNotBlank())
                assertTrue("${g.id} 的「${sec.title}」段没有内容", sec.lines.isNotEmpty())
                for (line in sec.lines) {
                    assertTrue("${g.id} 有空行", line.isNotBlank())
                    // 54 字：弹窗可滚动，但一句超过这个长度就是没断句
                    assertTrue(
                        "${g.id} 有超长说明（${line.length} 字）：$line",
                        line.length <= 54
                    )
                    // `**` 必须成对，否则会原样上屏（旧版就是这个 bug）
                    assertEquals(
                        "${g.id} 的 ** 加粗标记没配对：$line",
                        0, countUnpairedBold(line)
                    )
                }
            }
        }
    }

    @Test
    fun `every playable game explains how to win`() {
        // 「怎么算赢」是玩家最需要、旧文案最常省略的一段。
        // 斗兽棋只写了"鼠能吃象"，一个字没提"进对方兽穴即胜" ——
        // 这类缺失光靠试错推不出来，玩家会以为游戏坏了。
        //
        // 唯一豁免是联机：它不是一款棋，是一个"开房 + 选棋"的入口，
        // 本身没有胜负条件（胜负由房主选的那种棋决定）。
        // 所以它写的是「准备 / 开房 / 能玩什么」，不能强求「怎么算赢」。
        for (g in Games.all) {
            if (g.id == Games.ID_LAN) continue
            val book = Games.ruleBook(g.id)
            if (book.isEmpty()) continue
            val titles = book.map { it.title }
            assertTrue(
                "${g.id} 没有「怎么算赢」这一段（现有：$titles）",
                titles.any { it.contains("算赢") }
            )
        }
    }

    /** 落单的 `**` 有几处。0 表示成对。 */
    private fun countUnpairedBold(s: String): Int = if (s.count { it == '*' } % 2 == 0) 0 else 1

    // ==================== 加粗解析 ====================

    @Test
    fun `没有星号时原样返回一段`() {
        val segs = com.qr2017.game.core.Rules.boldSegments("大子吃小子，同级同归于尽")
        assertEquals(1, segs.size)
        assertEquals("大子吃小子，同级同归于尽", segs[0].first)
        assertFalse("没有星号就不该加粗", segs[0].second)
    }

    @Test
    fun `成对的星号被解析成加粗且不残留`() {
        val segs = com.qr2017.game.core.Rules.boldSegments("**鼠能吃象**，但象不能吃鼠")
        assertEquals(2, segs.size)
        assertEquals("鼠能吃象", segs[0].first)
        assertTrue("反直觉的那句必须加粗", segs[0].second)
        assertEquals("，但象不能吃鼠", segs[1].first)
        assertFalse(segs[1].second)
        // 关键：拼回去不能还有星号 —— 旧版就是带着 ** 上屏的
        val joined = segs.joinToString("") { it.first }
        assertFalse("加粗标记不能残留到文字里", joined.contains("*"))
    }

    @Test
    fun `一段里多处加粗都能认出来`() {
        val segs = com.qr2017.game.core.Rules.boldSegments("**甲**和**乙**都要")
        assertEquals(4, segs.size)
        assertEquals("甲", segs[0].first)
        assertTrue(segs[0].second)
        assertEquals("和", segs[1].first)
        assertFalse(segs[1].second)
        assertEquals("乙", segs[2].first)
        assertTrue(segs[2].second)
        assertEquals("都要", segs[3].first)
        assertFalse(segs[3].second)
    }

    @Test
    fun `落单的星号不会吞掉后半句`() {
        // 宁可少加粗一处，也不能让玩家看不到内容
        val segs = com.qr2017.game.core.Rules.boldSegments("**地雷只有工兵能挖，其他子碰雷同归")
        val joined = segs.joinToString("") { it.first }
        assertTrue("后半句必须还在", joined.contains("其他子碰雷同归"))
        assertFalse("不能因为格式错就吞内容", joined.isEmpty())
    }

    @Test
    fun `规则文案里的加粗都能被解析干净`() {
        // 这是最实际的一条：所有真实文案拼回文字后都不该残留星号。
        // 落单的星号虽然不会崩，但会原样上屏 —— 用户看到的就是 `**xxx`。
        for (g in Games.all) {
            for (sec in Games.ruleBook(g.id)) {
                for (line in sec.lines) {
                    val joined = com.qr2017.game.core.Rules.boldSegments(line)
                        .joinToString("") { it.first }
                    assertFalse(
                        "${g.id} 的文案渲染后仍残留星号：$line",
                        joined.contains("*")
                    )
                    // 拼回去不能丢字（除了被吃掉的 4 个星号）
                    assertEquals(
                        "${g.id} 的文案解析后丢了内容：$line",
                        line.replace("**", ""), joined
                    )
                }
            }
        }
    }
}
