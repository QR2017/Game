package com.qr2017.game.blackjack

import kotlin.random.Random

/**
 * 21 点（Blackjack）的规则层。纯 Kotlin，不碰 Android。
 *
 * ## 为什么 A 要能同时算 1 和 11
 *
 * 「软手」（soft hand）是 21 点唯一的规则难点。A 既可以算 11 也可以算 1，
 * 而且**同一手牌里多个 A 只有一个是 11**（两个 A 都算 11 就 22 爆了）。
 * 所以总点数必须写成「先全按 1 算，再看有没有 A 能提升 10 而不爆」——
 * 不是简单地把 A 当 11 累加。
 *
 * ## 为什么 A 的计数要写成一个函数
 *
 * 玩家能看到的总点数与「是不是软牌」必须**永远一致**。写成两处会在补牌后
 * 一处更新一处忘 —— 表现是「显示 12 点，实际能当 22 点用」。
 */
class Blackjack(seed: Int = 0) {

    companion object {
        const val ACE = 1
        const val JACK = 11
        const val QUEEN = 12
        const val KING = 13

        /** 庄家在 17 点停牌（不管软硬）—— 这是最常见的赌场规则。 */
        const val DEALER_STOP = 17

        /** 黑杰克赔率 3:2，即赢一局拿 1.5 倍注。 */
        const val BLACKJACK_PAY = 1.5f

        const val START_CHIPS = 100

        const val MIN_BET = 5
        const val MAX_BET = 50

        /** 牌堆剩这么少就换新牌堆。 */
        const val RESHUFFLE_AT = 15
    }

    /** 点数（A=1, J/Q/K=10）。 */
    fun value(card: Int): Int = when (val r = card % 13 + 1) {
        1 -> 1
        in 11..13 -> 10
        else -> r
    }

    /**
     * 一手牌的总点数。
     *
     * 先把所有 A 当 1 算，然后**逐个把 A 改成 11**，只要不超 21 就改。
     * 因为最多四个 A，这一步最多循环 4 次，但保证「多个 A 只有一个升 11」。
     */
    fun total(hand: List<Int>): Int {
        var sum = hand.sumOf { value(it) }
        var aces = hand.count { it % 13 + 1 == ACE }
        while (aces > 0 && sum + 10 <= 21) {
            sum += 10
            aces--
        }
        return sum
    }

    /** 软牌：有一个 A 当 11 用（此时总点数没超过 21）。 */
    fun isSoft(hand: List<Int>): Boolean {
        val hard = hand.sumOf { value(it) }
        return total(hand) > hard
    }

    fun isBlackjack(hand: List<Int>): Boolean = hand.size == 2 && total(hand) == 21

    fun busted(hand: List<Int>): Boolean = total(hand) > 21

    // ---------- 牌堆 ----------

    private var rng = Random(seed)

    /** 洗好的牌堆（0..51 展开成 4 副更容易出连号，扑克牌两副就够）。 */
    private var deck = ArrayList<Int>()

    private fun buildDeck(): ArrayList<Int> {
        val d = ArrayList<Int>(52)
        for (i in 0 until 52) d.add(i)
        // Fisher-Yates，用规则层自己的 Random（种子可存档）
        for (i in d.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = d[i]
            d[i] = d[j]
            d[j] = t
        }
        return d
    }

    private fun draw(): Int {
        if (deck.size < RESHUFFLE_AT) deck = buildDeck()
        return deck.removeAt(deck.size - 1)
    }

    // ---------- 状态 ----------

    val player = ArrayList<Int>()
    val dealer = ArrayList<Int>()

    var chips = START_CHIPS
        private set

    /** 当前注。 */
    var bet = MIN_BET
        private set

    /** 还没翻开庄家的第二张牌。 */
    var dealerHidden = true
        private set

    /** `BET` 下注中 / `PLAY` 玩家决策 / `DONE` 已结算。 */
    enum class Phase { BET, PLAY, DONE }

    var phase = Phase.BET
        private set

    enum class Result { NONE, WIN, LOSE, PUSH, BLACKJACK }

    var result = Result.NONE
        private set

    /** 一局的唯一标识，界面用它判断「是不是新的一局」。 */
    var round = 0
        private set

    init {
        deck = buildDeck()
    }

    fun setBet(v: Int) {
        if (phase != Phase.BET) return
        // 筹码不够一手时必须直接不动：`coerceIn(5, 3)` 的 min > max
        // 会抛 IllegalArgumentException，玩家输剩几枚筹码就闪退。
        if (chips < MIN_BET) return
        bet = v.coerceIn(MIN_BET, minOf(MAX_BET, chips))
    }

    /** 加/减注。 */
    fun changeBet(delta: Int) {
        setBet(bet + delta)
    }

    /** 开局：下注、发四张牌（闲一张明一张，庄一张明一张暗）。 */
    fun deal(): Boolean {
        if (phase != Phase.BET) return false
        if (chips < MIN_BET) return false
        bet = bet.coerceIn(MIN_BET, minOf(MAX_BET, chips))

        player.clear()
        dealer.clear()
        result = Result.NONE
        dealerHidden = true
        round++

        chips -= bet
        player.add(draw())
        dealer.add(draw())
        player.add(draw())
        dealer.add(draw())

        // 起手黑杰克：直接结算（庄家也黑杰克就平局）
        if (isBlackjack(player)) {
            dealerHidden = false
            // **不要让庄家补牌**：玩家已经是黑杰克，庄家只有两张，
            // 有 21 才是平局，否则就是玩家按 1.5 倍赔。
            // 原来这里有 dealerPlayOut()，庄家 16 点会被补到 17+N，
            // 虽然结算结果不变（仍不是黑杰克），但玩家会看到
            // 「我黑杰克，庄家却抓了一堆牌」，像作弊。
            val dv = total(dealer)
            when {
                isBlackjack(dealer) -> {
                    chips += bet
                    result = Result.PUSH
                }
                else -> {
                    chips += (bet * (1f + BLACKJACK_PAY)).toInt()
                    result = Result.BLACKJACK
                }
            }
            phase = Phase.DONE
            return true
        }

        phase = Phase.PLAY
        return true
    }

    /** 要牌。返回是否还活着（没爆）。 */
    fun hit(): Boolean {
        if (phase != Phase.PLAY) return false
        player.add(draw())
        if (busted(player)) {
            dealerHidden = false
            result = Result.LOSE
            phase = Phase.DONE
            return false
        }
        if (total(player) == 21) {
            // 21 点自动停牌，省一次点击
            stand()
            return true
        }
        return true
    }

    /** 停牌：庄家补到 17 点以上，然后结算。 */
    fun stand() {
        if (phase != Phase.PLAY) return
        dealerHidden = false
        dealerPlayOut()
        settle()
        phase = Phase.DONE
    }

    /** 直接投降/认输（本局输掉赌注，不加不减）。 */
    fun giveUp() {
        if (phase != Phase.PLAY) return
        dealerHidden = false
        result = Result.LOSE
        phase = Phase.DONE
    }

    private fun dealerPlayOut() {
        while (total(dealer) < DEALER_STOP) dealer.add(draw())
    }

    private fun settle() {
        val pv = total(player)
        val dv = total(dealer)
        result = when {
            dv > 21 -> {
                chips += bet * 2
                Result.WIN
            }
            pv > dv -> {
                chips += bet * 2
                Result.WIN
            }
            pv == dv -> {
                chips += bet
                Result.PUSH
            }
            else -> Result.LOSE
        }
    }

    /** 结算后回到下注阶段。 */
    fun nextRound() {
        if (phase != Phase.DONE) return
        phase = Phase.BET
        result = Result.NONE
        player.clear()
        dealer.clear()
        dealerHidden = true
        // 破产补足：不然输光之后只能退出游戏，太狠
        if (chips < MIN_BET) chips = START_CHIPS
        bet = minOf(bet, maxOf(MIN_BET, minOf(MAX_BET, chips)))
    }

    // ---------- 存档 ----------

    /** `chips|bet|phase|deck顺序|闲家|庄家` */
    fun serialize(): String {
        val ph = when (phase) {
            Phase.BET -> 0
            Phase.PLAY -> 1
            Phase.DONE -> 2
        }
        return "$chips|$bet|$ph|${deck.joinToString(",")}|" +
            "${player.joinToString(",")}|${dealer.joinToString(",")}|" +
            "${if (dealerHidden) 1 else 0}|${result.name}|$round"
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 9) return false
        val ch = p[0].toIntOrNull() ?: return false
        val bt = p[1].toIntOrNull() ?: return false
        val ph = p[2].toIntOrNull() ?: return false
        val dk = parseInts(p[3]) ?: return false
        val pl = parseInts(p[4]) ?: return false
        val dl = parseInts(p[5]) ?: return false
        val hid = p[6].toIntOrNull() ?: return false
        val rs = runCatching { Result.valueOf(p[7]) }.getOrNull() ?: return false
        val rd = p[8].toIntOrNull() ?: return false

        if (ch < 0 || bt < 0 || ph !in 0..2) return false
        if (pl.any { it !in 0..51 } || dl.any { it !in 0..51 } || dk.any { it !in 0..51 }) return false

        chips = ch
        bet = bt
        phase = when (ph) {
            0 -> Phase.BET
            1 -> Phase.PLAY
            else -> Phase.DONE
        }
        deck = ArrayList(dk)
        player.clear(); player.addAll(pl)
        dealer.clear(); dealer.addAll(dl)
        dealerHidden = hid == 1
        result = rs
        round = rd
        return true
    }

    private fun parseInts(s: String): List<Int>? {
        if (s.isEmpty()) return emptyList()
        return s.split(',').map { it.toIntOrNull() ?: return null }
    }
}