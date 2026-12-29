package com.qr2017.game

import com.qr2017.game.core.Cards
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 扑克编码的显示层：`Cards.name` 把 0..12 的点数还原成牌面记号。
 *
 * 花色序 0♠ 1♥ 2♣ 3♦（**2 是黑色**），点数 0..12 对应 A..K。
 * 这里只守「编码 → 名字」这一段，各牌桌的规则由各自游戏的测试负责。
 */
class CardsTest {

    @Test
    fun `十点显示为 10 而不是 T`() {
        // 扑克记号里 10 是 T，但那是牌局记录/代码的写法。
        // 看到一张 T，不知道是什么牌。
        // rank 10 对应 0..51 中每个花色的第 9 张（点数 10）
        for (suit in 0..3) {
            val card = suit * 13 + 9
            assertEquals("花色 $suit 的 10", "10", Cards.name(card))
        }
    }

    @Test
    fun `牌面点数覆盖全部 13 个点`() {
        val got = (0..12).map { Cards.name(it) }
        assertEquals(
            listOf("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"),
            got
        )
    }
}
