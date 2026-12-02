package com.qr2017.game.freecell

import com.qr2017.game.core.Cards

/**
 * 空当接龙（FreeCell）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * 8 列、4 个空闲单元（free cell）、4 个基础堆。发牌时前 4 列 7 张、后 4 列 6 张，
 * **全部明牌** —— 这是空当接龙和纸牌接龙最大的区别，没有随机翻牌的运气成分，
 * 所以它几乎是「纯解谜」，也正因如此每一手都值得验证可解。
 *
 * 搬运张数的上限是它唯一的特殊规则：
 * `(空闲单元数 + 1) * 2^(空列数)`，如果目标本身是空列要扣掉那一列 ——
 * 否则会算得比实际能搬的多，玩家点了没反应，像 bug。
 *
 * ## 为什么带种子
 *
 * 随机发牌会发出死局。这里只发 `tools/card_seed_search.py` 求解器真赢过的种子，
 * 与蜘蛛纸牌同一口径。没有种子就复现不出那一手牌，所以存档必须带它。
 */
class FreeCell(seed: Int) {

    companion object {
        const val COLS = 8
        const val CELLS = 4

        /**
         * 求解器验证过可解的种子。**不要手改**，改就用
         * `python3 tools/card_seed_search.py freecell --count N` 重新跑。
         */
        val SEEDS = intArrayOf(1, 4, 6, 7, 9, 10)
    }

    /** 每列的点数序列，末尾是顶牌。空当接龙没有暗牌，全是明的。 */
    val cols: Array<ArrayList<Int>> = Array(COLS) { ArrayList() }

    /** 4 个空闲单元，-1 表示空。 */
    val cells = IntArray(CELLS) { -1 }

    /** 每种花色（下标 = 花色）已经收到第几张。0 = 还没收，13 = 收齐。 */
    val found = IntArray(4)

    var moves = 0
        private set

    var seed: Int = seed
        private set

    /** 撤销：整局面快照。52 张牌的快照很小，比写反向操作可靠得多。 */
    private val history = ArrayList<Snapshot>()

    private class Snapshot(
        val cols: Array<ArrayList<Int>>,
        val cells: IntArray,
        val found: IntArray,
        val moves: Int,
    )

    init {
        val deck = Cards.shuffle(seed)
        var k = 0
        for (i in 0 until COLS) {
            val n = if (i < 4) 7 else 6
            repeat(n) { cols[i].add(deck[k++]) }
        }
        // 自动收：A 一上来就能进基础堆（标准玩法允许，且不自动收会让开局很啰嗦）
        autoCollect()
    }

    // ---------- 查询 ----------

    fun freeCells(): Int = cells.count { it < 0 }

    fun emptyCols(): Int = cols.count { it.isEmpty() }

    /**
     * 一次能搬几张。
     *
     * @param targetEmpty 目标列是不是空的 —— 空列自己也算「缓冲」，但你把牌搬过去
     *   就把它填上了，所以算容量时必须扣掉它，否则会高估。
     */
    fun maxMove(targetEmpty: Boolean): Int {
        val e = (emptyCols() - if (targetEmpty) 1 else 0).coerceAtLeast(0)
        return (freeCells() + 1) shl e
    }

    /** 基础堆上该花色接下来要的那张（已收齐返回 -1）。 */
    private fun nextOf(suit: Int): Int {
        val n = found[suit]
        return if (n >= 13) -1 else suit * 13 + n
    }

    /** 这一列末尾能整体搬走多少张（降序且**交替颜色**）。 */
    fun movableLen(col: Int): Int {
        val list = cols[col]
        if (list.isEmpty()) return 0
        var n = 1
        var idx = list.size - 2
        while (idx >= 0) {
            val lower = list[idx]
            val higher = list[idx + 1]
            if (Cards.rank(lower) == Cards.rank(higher) + 1 &&
                Cards.isRed(lower) != Cards.isRed(higher)
            ) n++ else break
            idx--
        }
        return n
    }

    /** 牌 card 能不能落到这一列顶上。 */
    fun fitsOnCol(card: Int, col: Int): Boolean {
        val top = cols[col].lastOrNull() ?: return true
        return Cards.rank(card) == Cards.rank(top) - 1 && Cards.isRed(card) != Cards.isRed(top)
    }

    fun canMoveColToCol(src: Int, count: Int, dst: Int): Boolean {
        if (src == dst || src !in 0 until COLS || dst !in 0 until COLS) return false
        if (count <= 0 || count > movableLen(src)) return false
        if (count > maxMove(cols[dst].isEmpty())) return false
        return fitsOnCol(cols[src][cols[src].size - count], dst)
    }

    fun isWon(): Boolean = found.sum() == 52

    // ---------- 操作 ----------

    fun moveColToCol(src: Int, count: Int, dst: Int): Boolean {
        if (!canMoveColToCol(src, count, dst)) return false
        push()
        val from = cols[src]
        val seg = from.subList(from.size - count, from.size).toList()
        repeat(count) { from.removeAt(from.size - 1) }
        cols[dst].addAll(seg)
        moves++
        autoCollect()
        return true
    }

    /** 列顶一张 → 空闲单元。 */
    fun moveColToCell(src: Int, cell: Int): Boolean {
        if (src !in 0 until COLS || cell !in 0 until CELLS) return false
        if (cols[src].isEmpty() || cells[cell] >= 0) return false
        push()
        cells[cell] = cols[src].removeAt(cols[src].size - 1)
        moves++
        return true
    }

    /** 空闲单元 → 列。 */
    fun moveCellToCol(cell: Int, dst: Int): Boolean {
        if (cell !in 0 until CELLS || dst !in 0 until COLS) return false
        val c = cells[cell]
        if (c < 0 || !fitsOnCol(c, dst)) return false
        push()
        cells[cell] = -1
        cols[dst].add(c)
        moves++
        autoCollect()
        return true
    }

    /** 列顶 → 基础堆。 */
    fun moveColToFoundation(src: Int): Boolean {
        if (src !in 0 until COLS) return false
        val top = cols[src].lastOrNull() ?: return false
        if (nextOf(Cards.suit(top)) != top) return false
        push()
        cols[src].removeAt(cols[src].size - 1)
        found[Cards.suit(top)]++
        moves++
        autoCollect()
        return true
    }

    /** 空闲单元 → 基础堆。 */
    fun moveCellToFoundation(cell: Int): Boolean {
        if (cell !in 0 until CELLS) return false
        val c = cells[cell]
        if (c < 0 || nextOf(Cards.suit(c)) != c) return false
        push()
        cells[cell] = -1
        found[Cards.suit(c)]++
        moves++
        autoCollect()
        return true
    }

    /**
     * 自动把可以安全收的牌收进基础堆。
     *
     * 只收「花色下一张」—— 也就是 A 和已经接着的顺子。不做那种
     * 「某花色已收到 N-2、场上另一张 N-1 在空闲单元」的复杂推断，
     * 那种自动收会替玩家做决定，偶尔反而是错的。
     */
    private fun autoCollect() {
        var changed = true
        while (changed) {
            changed = false
            for (i in 0 until COLS) {
                val top = cols[i].lastOrNull() ?: continue
                if (nextOf(Cards.suit(top)) == top) {
                    cols[i].removeAt(cols[i].size - 1)
                    // 自动收**不计步数**：它不是玩家的操作，计进去会让
                    // 「牌越顺反而步数越多」这种反直觉的排名出现
                    found[Cards.suit(top)]++
                    changed = true
                }
            }
            for (k in 0 until CELLS) {
                val c = cells[k]
                if (c >= 0 && nextOf(Cards.suit(c)) == c) {
                    cells[k] = -1
                    found[Cards.suit(c)]++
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
        }
        s.cells.copyInto(cells)
        s.found.copyInto(found)
        moves = s.moves
        return true
    }

    private fun push() {
        history.add(
            Snapshot(
                Array(COLS) { ArrayList(cols[it]) },
                cells.copyOf(),
                found.copyOf(),
                moves,
            )
        )
    }

    /** 还有没有着法可走 —— 判断死局用。 */
    fun hasAnyMove(): Boolean {
        // 能进基础堆
        for (i in 0 until COLS) {
            val top = cols[i].lastOrNull() ?: continue
            if (nextOf(Cards.suit(top)) == top) return true
        }
        for (k in 0 until CELLS) {
            val c = cells[k]
            if (c >= 0 && nextOf(Cards.suit(c)) == c) return true
        }
        if (freeCells() > 0) return true
        // 列间搬
        for (src in 0 until COLS) {
            val max = movableLen(src)
            if (max <= 0) continue
            for (dst in 0 until COLS) {
                if (src == dst) continue
                if (!fitsOnCol(cols[src][cols[src].size - 1], dst)) continue
                if (cols[dst].isEmpty() && cols[src].size == 1) continue
                return true
            }
        }
        return false
    }

    // ---------- 存档 ----------

    /** `seed|moves|found|每列(逗号)|单元(逗号,-1空)` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(moves).append('|')
        sb.append(found.joinToString(",")).append('|')
        for (i in 0 until COLS) {
            if (i > 0) sb.append(';')
            sb.append(cols[i].joinToString(","))
        }
        sb.append('|').append(cells.joinToString(","))
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        val savedSeed = p[0].toIntOrNull() ?: return false
        val m = p[1].toIntOrNull() ?: return false
        if (m < 0) return false

        val nf = p[2].split(',').map { it.toIntOrNull() ?: return false }
        if (nf.size != 4 || nf.any { it < 0 || it > 13 }) return false

        val colParts = p[3].split(';')
        if (colParts.size != COLS) return false
        val newCols = Array(COLS) { ArrayList<Int>() }
        for (i in 0 until COLS) {
            if (colParts[i].isEmpty()) continue
            for (t in colParts[i].split(',')) {
                val c = t.toIntOrNull() ?: return false
                if (c !in 0 until 52) return false
                newCols[i].add(c)
            }
        }

        val nc = p[4].split(',').map { it.toIntOrNull() ?: return false }
        if (nc.size != CELLS || nc.any { it < -1 || it > 51 }) return false

        // 牌数守恒：列 + 单元 + 已收 = 52，且不能重复
        val all = newCols.flatMap { it } + nc.filter { it >= 0 }
        if (all.size + nf.sum() != 52) return false
        if (all.toSet().size != all.size) return false

        for (i in 0 until COLS) {
            cols[i].clear()
            cols[i].addAll(newCols[i])
        }
        // `nf` / `nc` 是 List<Int>，`copyInto` 只存在于数组上 ——
        // 先 toIntArray 再用，和仓库其它地方一致
        nc.toIntArray().copyInto(cells)
        nf.toIntArray().copyInto(found)
        moves = m
        seed = savedSeed
        history.clear()
        return true
    }
}
