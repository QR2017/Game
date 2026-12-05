package com.qr2017.game.pyramid

import com.qr2017.game.core.Cards

/**
 * 金字塔纸牌。
 *
 * 28 张摆成 7 行三角：第 r 行 r+1 张，被它下面两张（左下、右下）压住时不能动。
 * **两张点数相加等于 13 就能一起消掉**，K（13）单独消。其余 24 张进牌堆，
 * 一次翻 1 张到废牌堆，牌堆空了就把废牌堆整体倒回去重来，次数不限。
 *
 * 消完台面 28 张即通关 —— 牌堆里剩几张不影响。
 *
 * 这里**不预先筛「可解种子」**：带无限重洗之后无解概率很低，而且真撞上时
 * 玩家换一局就行。与其谎称验证过，不如把规则老实用在能验证的地方。
 */
class Pyramid(seed: Int) {

    companion object {
        const val ROWS = 7
        const val PYR = 28
        const val TOTAL = 52

        /** (行, 列) → 台面下标。行 0 只有 1 张，行 6 有 7 张。 */
        fun idx(r: Int, c: Int): Int = r * (r + 1) / 2 + c

        /**
         * 绘制顺序（先画的在前）。
         *
         * 规则层是**下面两张压住上面那张**（[isCovered]），所以画的时候必须
         * **塔尖先画、底行后画** —— 后画的盖在上面，才和"被压住"的方向一致。
         * 反过来（底行先画、塔尖后画）会让塔尖盖住底下两行，
         * 玩家看到能动的牌和实际能动的那张正好相反（0.2.31 就是这么错的）。
         *
         * 这个顺序是**几何**决定的，与牌面无关，所以做成纯函数给 View 用，
         * 并在单测里断言「压人的那张一定后画」——
         * 视觉顺序这种错，静态检查看不出来，只有断言能拦。
         */
        fun paintOrder(): IntArray = IntArray(PYR) { it }
    }

    /** 台面 28 个位置；-1 表示已消掉。 */
    val pyr = IntArray(PYR)

    /** 牌堆，末尾是下一张要翻的。 */
    private var stock = ArrayList<Int>()

    /** 废牌堆，末尾是顶牌。 */
    val waste = ArrayList<Int>()

    var moves = 0
        private set

    var seed: Int = seed
        private set

    private val history = ArrayList<Snapshot>()

    private class Snapshot(
        val pyr: IntArray,
        val stock: ArrayList<Int>,
        val waste: ArrayList<Int>,
        val moves: Int,
    )

    init {
        val deck = Cards.shuffle(seed)
        for (i in 0 until PYR) pyr[i] = deck[i]
        for (j in PYR until TOTAL) stock.add(deck[j])
    }

    // ---------- 查询 ----------

    /** 还剩几张台面牌。 */
    fun left(): Int = pyr.count { it >= 0 }

    /** pos 的行、列。 */
    fun rowCol(pos: Int): Pair<Int, Int> {
        var r = 0
        while (r < ROWS - 1 && pos >= idx(r + 1, 0)) r++
        return r to (pos - idx(r, 0))
    }

    /** 被下面两张压着就不能动。 */
    fun isCovered(r: Int, c: Int): Boolean {
        if (r >= ROWS - 1) return false
        return pyr[idx(r + 1, c)] >= 0 || pyr[idx(r + 1, c + 1)] >= 0
    }

    fun isFree(pos: Int): Boolean {
        if (pos !in 0 until PYR) return false
        if (pyr[pos] < 0) return false
        val rc = rowCol(pos)
        return !isCovered(rc.first, rc.second)
    }

    fun isWon(): Boolean = left() == 0

    fun dealsLeft(): Int = stock.size

    /** 还有没有能走的一步（用来判「走不下去了」）。 */
    fun hasMove(): Boolean {
        if (stock.isNotEmpty()) return true
        val w = waste.lastOrNull()
        if (w != null) {
            if (Cards.rank(w) == 13) return true
            for (p in 0 until PYR) {
                if (isFree(p) && Cards.rank(pyr[p]) + Cards.rank(w) == 13) return true
            }
        }
        for (a in 0 until PYR) {
            if (!isFree(a)) continue
            if (Cards.rank(pyr[a]) == 13) return true
            for (b in a + 1 until PYR) {
                if (isFree(b) && Cards.rank(pyr[a]) + Cards.rank(pyr[b]) == 13) return true
            }
        }
        return false
    }

    // ---------- 操作 ----------

    fun draw(): Boolean {
        if (stock.isEmpty()) {
            if (waste.isEmpty()) return false
            push()
            // 倒回去：废牌堆顶变牌堆底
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

    /** 台面上两张牌配对。 */
    fun pair(a: Int, b: Int): Boolean {
        if (a == b || !isFree(a) || !isFree(b)) return false
        if (Cards.rank(pyr[a]) + Cards.rank(pyr[b]) != 13) return false
        push()
        pyr[a] = -1
        pyr[b] = -1
        moves++
        return true
    }

    /** 台面上的 K 单独消。 */
    fun takeKing(pos: Int): Boolean {
        if (!isFree(pos) || Cards.rank(pyr[pos]) != 13) return false
        push()
        pyr[pos] = -1
        moves++
        return true
    }

    /** 废牌堆顶与台面一张牌配成 13。 */
    fun pairWithWaste(pos: Int): Boolean {
        if (!isFree(pos)) return false
        val w = waste.lastOrNull() ?: return false
        if (Cards.rank(w) + Cards.rank(pyr[pos]) != 13) return false
        push()
        pyr[pos] = -1
        waste.removeAt(waste.size - 1)
        moves++
        return true
    }

    /** 废牌堆顶是 K，单独消。 */
    fun takeWasteKing(): Boolean {
        val w = waste.lastOrNull() ?: return false
        if (Cards.rank(w) != 13) return false
        push()
        waste.removeAt(waste.size - 1)
        moves++
        return true
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val s = history.removeAt(history.size - 1)
        s.pyr.copyInto(pyr)
        stock = ArrayList(s.stock)
        waste.clear()
        waste.addAll(s.waste)
        moves = s.moves
        return true
    }

    private fun push() {
        history.add(
            Snapshot(
                pyr.copyOf(),
                ArrayList(stock),
                ArrayList(waste),
                moves,
            )
        )
    }

    // ---------- 存档 ----------

    /** `seed|moves|台面|牌堆|废牌堆` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(moves).append('|')
        sb.append(pyr.joinToString(",")).append('|')
        sb.append(stock.joinToString(",")).append('|')
        sb.append(waste.joinToString(","))
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        val sd = p[0].toIntOrNull() ?: return false
        val m = p[1].toIntOrNull() ?: return false
        if (m < 0) return false

        val np = p[2].split(',').map { it.toIntOrNull() ?: return false }
        if (np.size != PYR) return false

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

        // 台面上的牌要么 -1，要么是合法牌号
        for (v in np) if (v != -1 && v !in 0 until TOTAL) return false

        // 牌数守恒 + 不重复。这是发牌时就定死的：台面 28 + 牌堆 + 废牌堆 = 52。
        val all = np.filter { it >= 0 } + ns + nw
        if (all.size != TOTAL) return false
        if (all.toSet().size != all.size) return false

        np.toIntArray().copyInto(pyr)
        stock = ArrayList(ns)
        waste.clear()
        waste.addAll(nw)
        moves = m
        seed = sd
        history.clear()
        return true
    }
}
