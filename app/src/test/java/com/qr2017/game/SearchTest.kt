package com.qr2017.game

import com.qr2017.game.core.Search
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页搜索。
 *
 * 界面层在 JVM 单测里跑不起来，所以把判断逻辑抽进 [Search] 再测 ——
 * 搜索写错的代价是「明明有这个游戏，怎么搜都搜不到」，
 * 用户不会报告，他只会觉得这个搜索不好用。
 */
class SearchTest {

    private val all = Games.all

    @Test
    fun `空查询不返回任何结果`() {
        // 空查询时界面走的是正常首页（置顶/最近/分类），不能冒出 53 条"命中"
        assertTrue(Search.hits(all, "").isEmpty())
        assertTrue(Search.hits(all, "   ").isEmpty())
    }

    @Test
    fun `按名字搜得到`() {
        val hits = Search.hits(all, "象棋")
        assertTrue("中国象棋应命中", hits.any { it.id == Games.ID_XIANGQI })
        assertTrue("国际象棋应命中", hits.any { it.id == Games.ID_CHESS })
    }

    @Test
    fun `名字里没有关键词的能靠描述兜住`() {
        // 步步围、圣托里尼的名字里都没有"棋"字，只靠描述里那个"棋"
        val hits = Search.hits(all, "棋")
        assertTrue("步步围应命中", hits.any { it.id == Games.ID_QUORIDOR })
        assertTrue("圣托里尼应命中", hits.any { it.id == Games.ID_SANTORINI })
        assertTrue("陆战棋应命中", hits.any { it.id == Games.ID_ARMY })
    }

    @Test
    fun `按分类名搜得到整组`() {
        val hits = Search.hits(all, "动脑")
        assertTrue("动脑组不该是空的", hits.isNotEmpty())
        assertTrue("命中的都该在动脑分类", hits.all { it.cat == Games.Cat.PUZZLE })
    }

    @Test
    fun `忽略首尾空白`() {
        val a = Search.hits(all, "数独")
        val b = Search.hits(all, "  数独  ")
        assertEquals(a.map { it.id }, b.map { it.id })
        assertTrue(a.isNotEmpty())
    }

    @Test
    fun `联机入口不进搜索结果`() {
        // 它已经独立成一个 tab，再出现在搜索里就是两处入口
        assertFalse(Search.hits(all, "联机").any { it.id == Games.ID_LAN })
        assertFalse(Search.hits(all, "局域网").any { it.id == Games.ID_LAN })
    }

    @Test
    fun `没做的游戏不出现`() {
        // ready=false 的点进去只会弹"还在做"，搜出来等于给人挖坑
        assertTrue(Search.hits(all, "").all { it.ready })
        val notReady = all.filter { !it.ready }.map { it.name }
        for (name in notReady) {
            assertFalse("$name 没做完不该被搜到", Search.hits(all, name).any { !it.ready })
        }
    }

    @Test
    fun `搜不到时返回空列表而不是全部`() {
        assertTrue(Search.hits(all, "这个游戏肯定不存在").isEmpty())
    }
}