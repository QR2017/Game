package com.qr2017.game.klondike

import com.qr2017.game.core.Cards
import kotlin.random.Random

/**
 * 纸牌接龙（Klondike）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则口径（与求解器 `tools/card_seed_search.py` 一致）
 *
 * - 7 列，第 i 列 i+1 张，**只有最上面一张明牌**；
 * - 其余 24 张进牌堆，每次翻 **1 张**到废牌堆；
 * - 牌堆翻完了可以把废牌堆整体倒回去重洗，**次数不限**；
 * - 列之间只能搬「降序 + 交替颜色」的整段；空列只能放 K（或 K 开头的段）；
 * - 基础堆按花色从 A 收到 K。
 *
 * 翻 3 张的变体更难、也更看运气；翻 1 张 + 无限重洗是「能靠思考赢」的口径，
 * 所以求解器验证的是这一套，App 也必须是这一套，否则「验证过可解」就不成立。
 *
 * ## 为什么带种子
 *
 * 同空当接龙：只发求解器真赢过的种子，避免发出死局。
 */
class Klondike(seed: Int, private val rng: Random = Random.Default) {

    companion object {
        const val COLS = 7

        /** 求解器验证过可解的种子。用 tools/card_seed_search.py klondike 重新生成。 */
        val SEEDS = intArrayOf(2, 5, 6, 9, 10, 11)
    }

    /** 每列：`faceDown` 张暗牌 + 其余明牌。 */
    val cols: Array<ArrayList<Int>> = Array(COLS) { ArrayList() }

    /** 每列底部扣着几张。 */
    val faceDown = IntArray(COLS)

    /** 牌堆，末尾是下一张要翻的。 */
    private var stock = ArrayList<Int>()

    /** 废牌堆，末尾是顶牌。 */
    val waste = ArrayList<Int>()

    /** 每种花色已收到第几张。 */
    val found = IntArray(4)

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
        val deck = Cards.shuffle(seed)
        var k = 0
        for (i in 0 until COLS) {
            val n = i + 1
            repeat(n) { cols[i].add(deck[k++]) }
            faceDown[i] = n - 1
        }
        for (j in k until 52) stock.add(deck[j])
        // 从牌堆顶开始翻，所以取末尾
    }

    // ---------- 查询 ----------

    fun upCount(col: Int): Int = cols[col].size - faceDown[col]

    private fun nextOf(suit: Int): Int {
        val n = found[suit]
        return if (n >= 13) -1 else suit * 13 + n
    }

    fun isWon(): Boolean = found.sum() == 52

    /** 列末尾能整体搬走的张数（降序 + 交替颜色）。 */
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

    /** 翻牌：牌堆 → 废牌堆；牌堆空则把废牌堆倒回去。 */
    fun draw(): Boolean {
        push()
        if (stock.isEmpty()) {
            if (waste.isEmpty()) {
                history.removeAt(history.size - 1)
                return false
            }
            // 倒回去：废牌堆顶变牌堆底，顺序反转
            val rev = ArrayList(waste)
            rev.reverse()
            stock = rev
            waste.clear()
            moves++
            return true
        }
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
        if (nextOf(Cards.suit(c)) != c) return false
        push()
        waste.removeAt(waste.size - 1)
        found[Cards.suit(c)]++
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
        if (nextOf(Cards.suit(top)) != top) return false
        push()
        cols[src].removeAt(cols[src].size - 1)
        found[Cards.suit(top)]++
        flipIfNeeded(src)
        moves++
        autoCollect()
        return true
    }

    /** 明牌段搬空后翻开下面那张暗牌。 */
    private fun flipIfNeeded(col: Int) {
        if (cols[col].size == faceDown[col] && faceDown[col] > 0) {
            faceDown[col]--
        }
    }

    /** 自动收 A 与接得上的顺子（不计步数，理由同空当接龙）。 */
    private fun autoCollect() {
        var changed = true
        while (changed) {
            changed = false
            for (i in 0 until COLS) {
                if (upCount(i) <= 0) continue
                val top = cols[i].last()
                if (nextOf(Cards.suit(top)) == top) {
                    cols[i].removeAt(cols[i].size - 1)
                    found[Cards.suit(top)]++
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
        val savedSeed = p[0].toIntOrNull() ?: return false
        val m = p[1].toIntOrNull() ?: return false
        if (m < 0) return false

        val nf = p[2].split(',').map { it.toIntOrNull() ?: return false }
        if (nf.size != 4 || nf.any { it < 0 || it > 13 }) return false

        fun parseList(str: String): List<Int>? {
            if (str.isEmpty()) return emptyList()
            return str.split(',').map { val v = it.toIntOrNull() ?: return null; if (v !in 0 until 52) return null; v }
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
                seg[1].split(',').map { val v = it.toIntOrNull() ?: return false; if (v !in 0 until 52) return false; v }
            if (fd < 0 || fd > cards.size) return false
            newCols[i].addAll(cards)
            newFd[i] = fd
        }

        // 牌数守恒 + 不重复
        val all = newCols.flatMap { it } + ns + nw
        if (all.size + nf.sum() != 52) return false
        if (all.toSet().size != all.size) return false

        for (i in 0 until COLS) {
            cols[i].clear(); cols[i].addAll(newCols[i]); faceDown[i] = newFd[i]
        }
        stock = ArrayList(ns)
        waste.clear(); waste.addAll(nw)
        // 同空当接龙：`nf` 是 List<Int>，先 toIntArray 才能 copyInto
        nf.toIntArray().copyInto(found)
        moves = m
        seed = savedSeed
        history.clear()
        return true
    }
}
