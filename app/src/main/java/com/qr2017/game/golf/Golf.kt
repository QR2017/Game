package com.qr2017.game.golf

import com.qr2017.game.core.Cards

/**
 * 高尔夫纸牌。
 *
 * 全游戏只有一条规则：**只能接点数相邻的牌**（A↔2↔3…↔Q↔K↔A，首尾循环），
 * 不分颜色、不分花色。7 列各 5 张（只有最后一张明牌），剩下 17 张做牌堆，
 * 一次翻 1 张到废牌堆；废牌堆顶可以接着往列上放。
 *
 * 目的只有一个：**把 7 列全部清空**。
 *
 * 这是四个纸牌里最轻松的一个 —— 没有决策深度，纯看牌序和取舍。
 * 成绩记**用时（秒）**，与另外三个纸牌口径一致；运气成分大，所以数字本身不必当真。
 */
class Golf(seed: Int) {

    companion object {
        const val COLS = 7
        const val START_CARDS = 5
        const val TOTAL = 52
    }

    /** 每列 5 张，末尾是明牌。 */
    val cols: Array<ArrayList<Int>> = Array(COLS) { ArrayList() }

    /** 每列底部扣着几张（开局 4 张）。 */
    val faceDown = IntArray(COLS)

    private var stock = ArrayList<Int>()

    val waste = ArrayList<Int>()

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
        val moves: Int,
    )

    init {
        val deck = Cards.shuffle(seed)
        var k = 0
        for (i in 0 until COLS) {
            repeat(START_CARDS) { cols[i].add(deck[k++]) }
            faceDown[i] = START_CARDS - 1
        }
        for (j in k until TOTAL) stock.add(deck[j])
    }

    // ---------- 查询 ----------

    fun upCount(col: Int): Int = cols[col].size - faceDown[col]

    fun isWon(): Boolean = cols.all { it.isEmpty() }

    fun dealsLeft(): Int = stock.size

    /** 点数相邻（首尾相接：K↔A）。 */
    fun adjacent(a: Int, b: Int): Boolean {
        val d = kotlin.math.abs(Cards.rank(a) - Cards.rank(b))
        return d == 1 || d == 12
    }

    /**
     * 一张牌能不能落到这一列顶。
     *
     * 这里**只看被放上去的那张**：接龙方向是「废牌堆/别列顶牌 → 本列顶」，
     * 所以判据是「来的牌与本列顶牌相邻」。
     */
    fun fits(card: Int, col: Int): Boolean {
        val top = cols[col].lastOrNull() ?: return false
        return adjacent(card, top)
    }

    /** 有没有任何一步可走。 */
    fun hasMove(): Boolean {
        if (stock.isNotEmpty()) return true
        val w = waste.lastOrNull()
        if (w != null) for (i in 0 until COLS) if (fits(w, i)) return true
        for (a in 0 until COLS) {
            if (upCount(a) <= 0) continue
            val card = cols[a].last()
            for (b in 0 until COLS) if (a != b && fits(card, b)) return true
        }
        return false
    }

    // ---------- 操作 ----------

    fun draw(): Boolean {
        if (stock.isEmpty()) {
            if (waste.isEmpty()) return false
            // 高尔夫是**牌堆翻完就结束**，不像接龙能无限重洗 ——
            // 重洗等于无限次机会，一局能拖很久，也不像高尔夫本来的节奏。
            return false
        }
        push()
        waste.add(stock.removeAt(stock.size - 1))
        moves++
        return true
    }

    fun moveWasteToCol(dst: Int): Boolean {
        val c = waste.lastOrNull() ?: return false
        if (!fits(c, dst)) return false
        push()
        waste.removeAt(waste.size - 1)
        cols[dst].add(c)
        moves++
        flipIfNeeded(dst)
        return true
    }

    fun moveColToCol(src: Int, dst: Int): Boolean {
        if (src == dst || upCount(src) <= 0) return false
        val c = cols[src].last()
        if (!fits(c, dst)) return false
        push()
        cols[src].removeAt(cols[src].size - 1)
        cols[dst].add(c)
        moves++
        flipIfNeeded(src)
        return true
    }

    private fun flipIfNeeded(col: Int) {
        if (cols[col].size == faceDown[col] && faceDown[col] > 0) faceDown[col]--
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
                moves,
            )
        )
    }

    // ---------- 存档 ----------

    /** `seed|moves|牌堆|废牌堆|每列(暗牌数:牌,…)` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(moves).append('|')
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
        if (p.size != 5) return false
        val sd = p[0].toIntOrNull() ?: return false
        val m = p[1].toIntOrNull() ?: return false
        if (m < 0) return false

        fun parseList(str: String): List<Int>? {
            if (str.isEmpty()) return emptyList()
            return str.split(',').map {
                val v = it.toIntOrNull() ?: return null
                if (v !in 0 until TOTAL) return null
                v
            }
        }
        val ns = parseList(p[2]) ?: return false
        val nw = parseList(p[3]) ?: return false

        val colParts = p[4].split(';')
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
            // 不许「暗牌数 > 总张数」；也不许 0 张却有暗牌
            if (fd < 0 || fd > cards.size) return false
            if (cards.isEmpty() && fd > 0) return false
            newCols[i].addAll(cards)
            newFd[i] = fd
        }

        // 牌数守恒 + 不重复（清空列会让总数变少，但 52 张一直都在）
        val all = newCols.flatMap { it } + ns + nw
        if (all.size != TOTAL) return false
        if (all.toSet().size != all.size) return false

        for (i in 0 until COLS) {
            cols[i].clear(); cols[i].addAll(newCols[i]); faceDown[i] = newFd[i]
        }
        stock = ArrayList(ns)
        waste.clear(); waste.addAll(nw)
        moves = m
        seed = sd
        history.clear()
        return true
    }
}
