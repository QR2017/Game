package com.qr2017.game.doubleklondike

import com.qr2017.game.core.Cards

/**
 * 双牌接龙（Double Klondike）。
 *
 * 和纸牌接龙是同一套规则，区别只有两处：
 *
 * - **两副牌 104 张**，所以 9 列（第 i 列 i+1 张，共 45 张）；
 * - **基础堆 8 个**（每种花色两垛，各从 A 收到 K）。
 *
 * 其余照旧：列内降序 + 红黑交替，空列只收 K，每次翻 1 张到废牌堆，
 * 废牌堆用完了可以整体倒回去重来，次数不限。
 *
 * 难度在于牌多了一倍、列多两列、而空位只有 9 个 —— 同样的牌，
 * 腾挪空间比单副小得多。
 *
 * 牌号 0..103：高 52 位区分两副牌，但**同名牌花色点数必须相同**，
 * 否则搬牌时会出现「两张 A♠ 点数不一样」的怪事。
 */
class DoubleKlondike(seed: Int) {

    companion object {
        const val COLS = 9
        const val TOTAL = Cards.DOUBLE_DECK_SIZE

        /** 每种花色两垛基础堆，下标 = 花色 * 2 + 第几垛。 */
        const val FOUND_PILES = 8
    }

    /** 每列：前面 `faceDown` 张是暗牌，后面是明牌。 */
    val cols: Array<ArrayList<Int>> = Array(COLS) { ArrayList() }

    val faceDown = IntArray(COLS)

    private var stock = ArrayList<Int>()

    /** 废牌堆，末尾是顶牌。 */
    val waste = ArrayList<Int>()

    /** 每垛基础堆已收到第几张（0..13）。下标见 [FOUND_PILES]。 */
    val found = IntArray(FOUND_PILES)

    var moves = 0
        private set

    var seed: Int = seed
        private set

    private val history = ArrayList<Snapshot>()

    private class Snapshot(
        val cols: Array<ArrayList<Int>>,
        val faceDown: IntArray,
        val stock: ArrayList<Int>,
        val waste: ArrayList<Int>,
        val found: IntArray,
        val moves: Int,
    )

    init {
        val deck = Cards.shuffleDouble(seed)
        var k = 0
        for (i in 0 until COLS) {
            val n = i + 1
            repeat(n) { cols[i].add(deck[k++]) }
            faceDown[i] = n - 1
        }
        for (j in k until TOTAL) stock.add(deck[j])
    }

    // ---------- 查询 ----------

    fun upCount(col: Int): Int = cols[col].size - faceDown[col]

    /** 这垛基础堆下一张要收什么牌；-1 表示这垛已收满。 */
    private fun nextOfPile(pile: Int): Int {
        val suit = pile / 2
        val n = found[pile]
        return if (n >= 13) -1 else suit * 13 + n
    }

    fun isWon(): Boolean = found.sum() == TOTAL

    /** 某花色两垛里，能收 card 的那一垛。 */
    fun pileFor(card: Int): Int {
        val suit = Cards.suit(card)
        for (p in 0 until FOUND_PILES) {
            if (p / 2 != suit) continue
            if (nextOfPile(p) == card % Cards.DECK_SIZE) return p
        }
        return -1
    }

    /** 列末尾能整体搬走的张数（降序 + 红黑交替）。 */
    fun movableLen(col: Int): Int {
        val list = cols[col]
        val up = upCount(col)
        if (up <= 0) return 0
        var n = 1
        var idx = list.size - 2
        while (idx >= faceDown[col]) {
            val lower = list[idx]
            val higher = list[idx + 1]
            if (Cards.rank(lower) == Cards.rank(higher) + 1 &&
                Cards.isRed(lower) != Cards.isRed(higher)
            ) n++ else break
            idx--
        }
        return n
    }

    /** 牌 card 能不能落到这一列顶（空列只收 K）。 */
    fun fitsOnCol(card: Int, col: Int): Boolean {
        val top = cols[col].lastOrNull() ?: return Cards.rank(card) == 13
        return Cards.rank(card) == Cards.rank(top) - 1 && Cards.isRed(card) != Cards.isRed(top)
    }

    fun canMoveColToCol(src: Int, count: Int, dst: Int): Boolean {
        if (src == dst || src !in 0 until COLS || dst !in 0 until COLS) return false
        if (count <= 0 || count > movableLen(src)) return false
        return fitsOnCol(cols[src][cols[src].size - count], dst)
    }

    // ---------- 操作 ----------

    fun draw(): Boolean {
        if (stock.isEmpty()) {
            if (waste.isEmpty()) return false
            push()
            // 废牌堆整体倒回牌堆：顶牌变底牌
            val rev = ArrayList(waste)
            rev.reverse()
            stock = rev
            waste.clear()
            moves++
            return true
        }
        push()
        waste.add(stock.removeAt(stock.size - 1))
        moves++
        return true
    }

    fun moveWasteToCol(dst: Int): Boolean {
        val c = waste.lastOrNull() ?: return false
        if (!fitsOnCol(c, dst)) return false
        push()
        waste.removeAt(waste.size - 1)
        cols[dst].add(c)
        moves++
        autoCollect()
        return true
    }

    fun moveWasteToFoundation(): Boolean {
        val c = waste.lastOrNull() ?: return false
        val p = pileFor(c)
        if (p < 0) return false
        push()
        waste.removeAt(waste.size - 1)
        found[p]++
        moves++
        autoCollect()
        return true
    }

    fun moveColToCol(src: Int, count: Int, dst: Int): Boolean {
        if (!canMoveColToCol(src, count, dst)) return false
        push()
        val from = cols[src]
        val seg = from.subList(from.size - count, from.size).toList()
        repeat(count) { from.removeAt(from.size - 1) }
        cols[dst].addAll(seg)
        flipIfNeeded(src)
        moves++
        autoCollect()
        return true
    }

    fun moveColToFoundation(src: Int): Boolean {
        if (upCount(src) <= 0) return false
        val top = cols[src].last()
        val p = pileFor(top)
        if (p < 0) return false
        push()
        cols[src].removeAt(cols[src].size - 1)
        found[p]++
        flipIfNeeded(src)
        moves++
        autoCollect()
        return true
    }

    private fun flipIfNeeded(col: Int) {
        if (cols[col].size == faceDown[col] && faceDown[col] > 0) faceDown[col]--
    }

    /**
     * 自动收牌。
     *
     * 两副牌里 A 各两张，所以「能收就收」不会出现单副那种「收早了卡住花色」的问题 ——
     * 每垛基础堆都只认自己那一种花色。不计步数，理由同纸牌接龙。
     */
    private fun autoCollect() {
        var changed = true
        while (changed) {
            changed = false
            for (i in 0 until COLS) {
                if (upCount(i) <= 0) continue
                val top = cols[i].last()
                val p = pileFor(top)
                if (p >= 0) {
                    cols[i].removeAt(cols[i].size - 1)
                    found[p]++
                    flipIfNeeded(i)
                    changed = true
                }
            }
        }
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val s = history.removeAt(history.size - 1)
        for (i in 0 until COLS) {
            cols[i].clear()
            cols[i].addAll(s.cols[i])
            faceDown[i] = s.faceDown[i]
        }
        stock = ArrayList(s.stock)
        waste.clear()
        waste.addAll(s.waste)
        s.found.copyInto(found)
        moves = s.moves
        return true
    }

    private fun push() {
        history.add(
            Snapshot(
                Array(COLS) { ArrayList(cols[it]) },
                faceDown.copyOf(),
                ArrayList(stock),
                ArrayList(waste),
                found.copyOf(),
                moves,
            )
        )
    }

    fun dealsLeft(): Int = stock.size

    // ---------- 存档 ----------

    /** `seed|moves|found|牌堆|废牌堆|每列(暗牌数:牌,…)` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(moves).append('|')
        sb.append(found.joinToString(",")).append('|')
        sb.append(stock.joinToString(",")).append('|')
        sb.append(waste.joinToString(",")).append('|')
        for (i in 0 until COLS) {
            if (i > 0) sb.append(';')
            sb.append(faceDown[i]).append(':').append(cols[i].joinToString(","))
        }
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 6) return false
        val sd = p[0].toIntOrNull() ?: return false
        val m = p[1].toIntOrNull() ?: return false
        if (m < 0) return false

        val nf = p[2].split(',').map { it.toIntOrNull() ?: return false }
        if (nf.size != FOUND_PILES || nf.any { it < 0 || it > 13 }) return false
        // 同花色两垛加起来不能超过 13（拿不走牌，只会重复收到同一垛）
        for (suit in 0 until 4) {
            if (nf[suit * 2] + nf[suit * 2 + 1] > 13) return false
        }

        fun parseList(str: String): List<Int>? {
            if (str.isEmpty()) return emptyList()
            return str.split(',').map {
                val v = it.toIntOrNull() ?: return null
                if (v !in 0 until TOTAL) return null
                v
            }
        }
        val ns = parseList(p[3]) ?: return false
        val nw = parseList(p[4]) ?: return false

        val colParts = p[5].split(';')
        if (colParts.size != COLS) return false
        val newCols = Array(COLS) { ArrayList<Int>() }
        val newFd = IntArray(COLS)
        for (i in 0 until COLS) {
            val seg = colParts[i].split(':')
            if (seg.size != 2) return false
            val fd = seg[0].toIntOrNull() ?: return false
            val cards = if (seg[1].isEmpty()) emptyList() else
                seg[1].split(',').map {
                    val v = it.toIntOrNull() ?: return false
                    if (v !in 0 until TOTAL) return false
                    v
                }
            if (fd < 0 || fd > cards.size) return false
            newCols[i].addAll(cards)
            newFd[i] = fd
        }

        // 牌数守恒 + 不重复。两副牌有重复点数，但**牌号**必须唯一。
        val all = newCols.flatMap { it } + ns + nw
        if (all.size + nf.sum() != TOTAL) return false
        if (all.toSet().size != all.size) return false

        for (i in 0 until COLS) {
            cols[i].clear(); cols[i].addAll(newCols[i]); faceDown[i] = newFd[i]
        }
        stock = ArrayList(ns)
        waste.clear(); waste.addAll(nw)
        nf.toIntArray().copyInto(found)
        moves = m
        seed = sd
        history.clear()
        return true
    }
}
