package com.qr2017.game

import com.qr2017.game.game2048.ScoreEntry
import com.qr2017.game.game2048.Scores
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 排行榜逻辑测试。
 *
 * 这两件事手写排行榜最容易错：
 * ① 同分时排序不稳定，用户看到同一局在名次里跳来跳去；
 * ② 榜满后把**新纪录**挤掉，而不是挤掉最后一名。
 */
class ScoresTest {

    @Test
    fun `higher score ranks first`() {
        val l = Scores.add(emptyList(), 100, 1L)
        val l2 = Scores.add(l, 500, 2L)
        assertEquals(listOf(500, 100), l2.map { it.score })
    }

    @Test
    fun `same score keeps earlier one ahead`() {
        // 同分时先达成的排前面。只比分数的话，顺序取决于排序是否稳定，
        // 会出现"同一局一会儿第 3 一会儿第 4"。
        val a = Scores.add(emptyList(), 300, 1000L)
        val b = Scores.add(a, 300, 2000L)
        assertEquals(listOf(1000L, 2000L), b.map { it.at })
    }

    @Test
    fun `board caps at ten`() {
        var list = emptyList<ScoreEntry>()
        for (i in 1..15) list = Scores.add(list, i * 10, i.toLong())
        assertEquals(Scores.MAX, list.size)
        // 留下的应该是分数最高的 10 条：150..60
        assertEquals(150, list.first().score)
        assertEquals(60, list.last().score)
    }

    @Test
    fun `new high score pushes out the lowest not the newcomer`() {
        var list = emptyList<ScoreEntry>()
        for (i in 1..10) list = Scores.add(list, i * 10, i.toLong())
        // 来了一条 999，应该把最小的 10 挤掉
        val after = Scores.add(list, 999, 99L)
        assertEquals(999, after.first().score)
        assertEquals(Scores.MAX, after.size)
        assertFalse(after.any { it.score == 10 })
    }

    @Test
    fun `low score does not enter a full board`() {
        var list = emptyList<ScoreEntry>()
        for (i in 1..10) list = Scores.add(list, i * 10, i.toLong())
        val after = Scores.add(list, 5, 99L)
        assertEquals(Scores.MAX, after.size)
        assertFalse(after.any { it.score == 5 })
    }

    @Test
    fun `zero score is never recorded`() {
        // 开局立刻重开不该占榜
        assertTrue(Scores.add(emptyList(), 0, 1L).isEmpty())
        assertFalse(Scores.qualifies(emptyList(), 0))
    }

    @Test
    fun `qualifies when board has room`() {
        val list = Scores.add(emptyList(), 100, 1L)
        assertTrue(Scores.qualifies(list, 1))
    }

    @Test
    fun `qualifies needs to beat the last when full`() {
        var list = emptyList<ScoreEntry>()
        for (i in 1..10) list = Scores.add(list, i * 10, i.toLong())
        val lowest = list.last().score      // 10
        assertFalse(Scores.qualifies(list, lowest))       // 打平不算上榜
        assertTrue(Scores.qualifies(list, lowest + 1))
    }

    @Test
    fun `parse roundtrip`() {
        var list = emptyList<ScoreEntry>()
        list = Scores.add(list, 100, 111L)
        list = Scores.add(list, 200, 222L)
        val text = Scores.format(list)
        val back = Scores.parse(text)
        assertEquals(list, back)
    }

    @Test
    fun `parse survives garbage`() {
        // 存档坏了不能让游戏崩，能读几条读几条
        assertTrue(Scores.parse(null).isEmpty())
        assertTrue(Scores.parse("").isEmpty())
        assertTrue(Scores.parse("abc").isEmpty())
        assertEquals(1, Scores.parse("100,1;坏数据;200").size)
        // 负数分数不要
        assertTrue(Scores.parse("-5,1").isEmpty())
    }

    @Test
    fun `rank of an entry`() {
        val l = Scores.add(Scores.add(emptyList(), 500, 1L), 300, 2L)
        assertEquals(1, Scores.rankOf(l, 500, 1L))
        assertEquals(2, Scores.rankOf(l, 300, 2L))
        assertEquals(0, Scores.rankOf(l, 999, 9L))
    }
}