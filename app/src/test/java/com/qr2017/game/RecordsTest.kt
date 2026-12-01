package com.qr2017.game

import com.qr2017.game.core.Records
import com.qr2017.game.core.ScoreEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordsTest {

    private fun e(v: Int, t: Long) = ScoreEntry(v, t)

    @Test
    fun `parse handles empty and null`() {
        assertEquals(emptyList<ScoreEntry>(), Records.parse(null))
        assertEquals(emptyList<ScoreEntry>(), Records.parse(""))
        assertEquals(emptyList<ScoreEntry>(), Records.parse("   "))
    }

    @Test
    fun `parse skips dirty rows instead of dropping everything`() {
        // 一条坏记录不该让玩家丢掉其余几条 —— 这是"宁可少一条也别整份丢"的取舍。
        val list = Records.parse("100,1000;garbage;200,2000;abc,def;300,3000")
        assertEquals(3, list.size)
        assertEquals(listOf(100, 200, 300), list.map { it.value })
    }

    @Test
    fun `parse rejects negative values and timestamps`() {
        val list = Records.parse("-5,1000;100,0;200,2000")
        assertEquals(1, list.size)
        assertEquals(200, list.single().value)
    }

    @Test
    fun `format roundtrip`() {
        val list = listOf(e(100, 1_000L), e(50, 2_000L))
        val raw = Records.format(list)
        assertEquals(list, Records.parse(raw))
    }

    @Test
    fun `higher score sorts first by default`() {
        val list = listOf(e(50, 1L), e(300, 2L), e(100, 3L))
        val sorted = Records.sorted(list, lowerIsBetter = false)
        assertEquals(listOf(300, 100, 50), sorted.map { it.value })
    }

    @Test
    fun `lower is better for time based games`() {
        // 扫雷比用时，越短越好
        val list = listOf(e(120, 1L), e(45, 2L), e(80, 3L))
        val sorted = Records.sorted(list, lowerIsBetter = true)
        assertEquals(listOf(45, 80, 120), sorted.map { it.value })
    }

    @Test
    fun `same score puts earlier run first`() {
        // 不定这条的话，同分两条的先后取决于排序稳定性，
        // 玩家会看到同一局在第 3 和第 4 名之间跳。
        val list = listOf(e(100, 500L), e(100, 100L))
        val sorted = Records.sorted(list, lowerIsBetter = false)
        assertEquals(100L, sorted[0].at)
        assertEquals(500L, sorted[1].at)
    }

    @Test
    fun `add rejects zero and negative`() {
        assertEquals(emptyList<ScoreEntry>(), Records.add(emptyList(), 0, 1L, false))
        assertEquals(emptyList<ScoreEntry>(), Records.add(emptyList(), -3, 1L, false))
    }

    @Test
    fun `add keeps at most ten and drops the worst`() {
        var list = emptyList<ScoreEntry>()
        // 从 1 到 15 依次加入，最后应该只剩 6..15
        for (i in 1..15) list = Records.add(list, i, i.toLong(), lowerIsBetter = false)
        assertEquals(Records.MAX, list.size)
        assertEquals(15, list.first().value)
        assertEquals(6, list.last().value)
    }

    @Test
    fun `add into full board keeps better score`() {
        var list = emptyList<ScoreEntry>()
        for (i in 1..10) list = Records.add(list, i * 10, i.toLong(), lowerIsBetter = false)
        // 榜满（10..100），加一个 5 分应该被挤出去
        list = Records.add(list, 5, 99L, lowerIsBetter = false)
        assertEquals(Records.MAX, list.size)
        assertFalse(list.any { it.value == 5 })
        // 加一个 95 分应该进榜，挤掉 10
        list = Records.add(list, 95, 100L, lowerIsBetter = false)
        assertTrue(list.any { it.value == 95 })
        assertFalse(list.any { it.value == 10 })
    }

    @Test
    fun `qualifies compares against the tail not the champion`() {
        // 这条是给一个真 bug 留的：原先写的是跟 best() 比，
        // 那等于问"能不能超过冠军"，比冠军差的都会被误判成进不了榜。
        var list = emptyList<ScoreEntry>()
        for (i in 1..10) list = Records.add(list, i * 10, i.toLong(), lowerIsBetter = false)
        // 榜是 10..100
        assertTrue("比榜尾 10 高就该能进", Records.qualifies(list, 50, false))
        assertTrue("等于榜尾也能进", Records.qualifies(list, 10, false))
        assertFalse("低于榜尾进不了", Records.qualifies(list, 9, false))
        assertFalse("0 分永远不记", Records.qualifies(list, 0, false))
    }

    @Test
    fun `qualifies for time based compares the right way`() {
        var list = emptyList<ScoreEntry>()
        for (i in 1..10) list = Records.add(list, i * 10, i.toLong(), lowerIsBetter = true)
        // 榜是 10..100 秒
        assertTrue("60 秒比榜尾 100 秒快，能进", Records.qualifies(list, 60, true))
        assertFalse("150 秒比榜尾慢，进不了", Records.qualifies(list, 150, true))
    }

    @Test
    fun `not full always qualifies`() {
        val list = listOf(e(500, 1L))
        assertTrue(Records.qualifies(list, 1, false))
    }

    @Test
    fun `rank requires exact value and time match`() {
        val list = listOf(e(100, 10L), e(100, 20L), e(50, 30L))
        // 同分时必须靠时间区分，否则会标到别人的记录上
        assertEquals(1, Records.rankOf(list, 100, 10L))
        assertEquals(2, Records.rankOf(list, 100, 20L))
        assertEquals(3, Records.rankOf(list, 50, 30L))
        assertEquals(0, Records.rankOf(list, 999, 1L))
    }

    @Test
    fun `best on empty is zero`() {
        assertEquals(0, Records.best(emptyList(), false))
        assertEquals(0, Records.best(emptyList(), true))
    }
}