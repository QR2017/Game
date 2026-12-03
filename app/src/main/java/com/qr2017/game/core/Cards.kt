package com.qr2017.game.core

/**
 * 一副扑克牌的基础约定，空当接龙与纸牌接龙共用。
 *
 * 一张牌压成一个 Int：`花色 * 13 + (点数 - 1)`，所以取值范围是 0..51。
 * 花色 0 黑桃、1 红心、2 梅花、3 方块。
 *
 * ## 为什么洗牌要自己写 LCG
 *
 * 这两个游戏都是随机发牌，而随机发牌会发出**死局**。解法与蜘蛛纸牌一致：
 * 只发 Python 求解器真赢过的种子（见 `tools/card_seed_search.py`）。
 * 那就要求 App 能**逐张复现** Python 洗出来的那副牌 ——
 * `java.util.Random` 与 CPython 同种子出不同牌，必须自己写 LCG。
 *
 * 参数与 Python 侧逐位一致：
 * `state = (state * 1103515245 + 12345) & 0x7FFFFFFF`
 */
object Cards {

    const val DECK_SIZE = 52

    /** 两副牌（双牌接龙用）。牌号 0..103，高 52 位区分第一副/第二副。 */
    const val DOUBLE_DECK_SIZE = 104

    /** 花色。对 0..103 都成立（先按 52 取模，所以两副牌的同名牌花色一致）。 */
    fun suit(c: Int): Int = (c % DECK_SIZE) / 13

    fun rank(c: Int): Int = c % DECK_SIZE % 13 + 1

    fun isRed(c: Int): Boolean = suit(c) == 1 || suit(c) == 3

    /**
     * 牌面点数文字。
     *
     * 10 写成 "10" 而不是扑克记号里的 "T"：这是给人看的牌面，
     * 不是牌局记录。「T」是桥牌/代码里的记法，普通玩家（用户 2026-12-03 反馈）
     * 看到金字塔牌里的 T 不知道是什么牌。
     */
    fun name(c: Int): String {
        val r = rank(c)
        return when (r) {
            1 -> "A"
            11 -> "J"
            12 -> "Q"
            13 -> "K"
            else -> r.toString()
        }
    }

    /** 0..51 的一副牌，顺序为花色外层、点数内层。 */
    fun build(): IntArray = IntArray(DECK_SIZE) { it }

    /**
     * 按种子洗牌，与 Python 的 `shuffle(seed)` 逐位一致。
     *
     * 构造顺序是花色外层、点数内层，然后从末尾做 Fisher-Yates。
     */
    fun shuffle(seed: Int): IntArray {
        val deck = build()
        var st = (seed.toLong() and 0x7FFFFFFFL)
        for (i in DECK_SIZE - 1 downTo 1) {
            st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
            val j = (st % (i + 1)).toInt()
            val t = deck[i]
            deck[i] = deck[j]
            deck[j] = t
        }
        return deck
    }

    /** 两副牌（0..103），洗牌算法与 [shuffle] 同一条 LCG。 */
    fun shuffleDouble(seed: Int): IntArray {
        val deck = IntArray(DOUBLE_DECK_SIZE) { it }
        var st = (seed.toLong() and 0x7FFFFFFFL)
        for (i in DOUBLE_DECK_SIZE - 1 downTo 1) {
            st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
            val j = (st % (i + 1)).toInt()
            val t = deck[i]
            deck[i] = deck[j]
            deck[j] = t
        }
        return deck
    }
}
