package com.qr2017.game

import org.junit.Assert.assertEquals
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
            Games.ID_ARMY, Games.ID_CONNECT6, Games.ID_QUORIDOR, Games.ID_SANTORINI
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
            Games.ID_CONNECT6, Games.ID_QUORIDOR, Games.ID_SANTORINI, Games.ID_ARMY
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
    fun `rules are short enough to read`() {
        // 每条一行、整屏能看完。写得像说明书就没人看了。
        //
        // 上限不设成一个很紧的数字：棋子类（斗兽棋、象棋）每条都是一条独立规则，
        // 卡到 5 条就只能删掉“鼠能吃象”这种真正反直觉的条目 ——
        // 那些恰恰是玩家唯一需要的。只卡单行长度，不卡条数上限那么紧。
        for (g in Games.all) {
            val r = Games.rulesOf(g.id)
            if (r.isEmpty()) continue
            assertTrue("${g.id} 的规则条目太少，至少 3 条", r.size >= 3)
            assertTrue("${g.id} 的规则太多（${r.size} 条），该合并了", r.size <= 10)
            for (line in r) {
                assertTrue("${g.id} 有超长规则（${line.length} 字）：$line", line.length <= 44)
            }
        }
    }
}
