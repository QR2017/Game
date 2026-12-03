package com.qr2017.game.spider

/**
 * 蜘蛛纸牌规则层。纯 Kotlin，不碰 Android。
 *
 * ## 牌的表示
 *
 * 一张牌压成一个 Int：`花色 * 13 + (点数 - 1)`，点数 1..13（1=A，13=K）。
 * 花色 0..3。不用对象 —— 104 张牌每步都要复制状态，对象分配会让撤销和存档变慢。
 *
 * ## 为什么洗牌要自己写 LCG
 *
 * 蜘蛛纸牌每局随机发牌，没有固定题目可离线验唯一解。但「发到一手死牌」
 * 是真实问题：玩家打半小时发现怎么都赢不了，那是 bug 级体验。
 *
 * 解法是**只发行验证过可解的种子**：`tools/spider_seed_search.py` 用 DFS
 * 求解器把每个种子跑一遍，赢过的才写进 [SpiderSeeds]。所以 App 里
 * **必须能逐张复现 Python 洗出来的那副牌** —— 用 `Random` 是不行的
 * （JVM 与 CPython 的实现不同，同种子出不同牌），必须自己写 LCG。
 *
 * LCG 参数与 Python 侧逐位一致：
 * `state = (state * 1103515245 + 12345) & 0x7FFFFFFF`
 */
object SpiderDeck {

    /** 一副牌的张数。 */
    const val DECK_SIZE = 104

    fun card(suit: Int, rank: Int): Int = suit * 13 + (rank - 1)

    fun suitOf(card: Int): Int = card / 13

    fun rankOf(card: Int): Int = card % 13 + 1

    /**
     * 牌面点数文字。10 写成 "10" 而不是扑克记号里的 "T" ——
     * 牌面是给人看的，用户 2026-12-03 看到「T」不知道是什么牌。
     * 与 [com.qr2017.game.core.Cards.name] 保持同一套写法。
     */
    fun name(card: Int): String {
        val r = rankOf(card)
        return when (r) {
            1 -> "A"
            11 -> "J"
            12 -> "Q"
            13 -> "K"
            else -> r.toString()
        }
    }

    /**
     * 按种子造一副 104 张的牌。
     *
     * 构造顺序与 Python 完全一致：花色外层、副数中层、点数内层（1..13），
     * 然后从末尾做 Fisher-Yates。
     *
     * @param suits 1 / 2 / 4 个花色。每个花色 `8 / suits` 副。
     */
    fun build(seed: Int, suits: Int): IntArray {
        require(suits == 1 || suits == 2) { "花色数只能是 1/2（四花色已不做），收到 $suits" }
        val copies = 8 / suits
        val deck = IntArray(DECK_SIZE)
        var k = 0
        for (s in 0 until suits) {
            repeat(copies) {
                for (rank in 1..13) deck[k++] = card(s, rank)
            }
        }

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
}

/**
 * 一局蜘蛛纸牌。
 *
 * 规则（标准 Windows 版口径）：
 * - 10 列，初始 4 列 6 张、6 列 5 张，每列只有最上面一张翻开；
 * - 只能整体搬走**同花且连续递减**的一段，落到空列或点数大 1 的牌上；
 * - 搬空一列的明牌后，下面那张暗牌自动翻开；
 * - 凑出完整同花 K..A 整串自动收走，收满 8 串即胜；
 * - 牌堆每次发 10 张（每列一张），**有空列时不允许发**。
 *
 * ## 成绩
 *
 * 用 Windows 版的那套计分：起手 500 分，每走一步 -1，每收一串 +100。
 * 分数越高越好。这不是「步数越少越好」——蜘蛛纸牌的步数被发牌次数
 * 和拆串时机左右，拿步数排名会让「故意拖」比「打得干净」更占便宜。
 */
class Spider(seed: Int, val suits: Int) {

    companion object {
        const val COLS = 10
        const val START_SCORE = 500
        const val RUN_BONUS = 100
        const val RUN_LEN = 13

        /** 收满 8 串即胜。 */
        const val RUNS_TO_WIN = 8
    }

    /** 每列的点数序列，末尾是顶牌。 */
    val cols: Array<ArrayList<Int>> = Array(COLS) { ArrayList() }

    /** 每列底部有多少张扣着。 */
    val faceDown = IntArray(COLS)

    /** 牌堆，末尾是下一张要发的。 */
    private var stock: IntArray

    /** 已收走的串数。 */
    var done = 0
        private set

    var moves = 0
        private set

    /**
     * 这一手牌用的种子。存档和界面都要它 —— 没有种子就复现不出牌。
     *
     * 之所以是 `var`：读档时局面是存档里恢复的，种子也得跟着存档走，
     * 不能由调用方先猜一个再校验（那样只要种子表更新过，旧档就全部读不出来）。
     */
    var seed: Int = seed
        private set

    /**
     * 撤销栈：每步存一份**完整局面快照**，不是「反向操作」。
     *
     * 为什么不存反向操作：收串是自动发生的，一步搬牌可能连带收掉 1~2 串，
     * 撤销时得把收走的 13 张牌按原顺序塞回列里，还要把翻开的暗牌扣回去 ——
     * 任何一处算错，玩家看到的牌就跟原来不一样了（这种 bug 极难发现）。
     * 快照只有 10 列 + 牌堆共 104 个 Int，几百步也就几十 KB，不值得省。
     */
    private val history = ArrayList<Snapshot>()

    private class Snapshot(
        val cols: Array<ArrayList<Int>>,
        val faceDown: IntArray,
        val stock: IntArray,
        val done: Int,
        val moves: Int,
    )

    init {
        val deck = SpiderDeck.build(seed, suits)
        var k = 0
        for (i in 0 until COLS) {
            val n = if (i < 4) 6 else 5
            repeat(n) { cols[i].add(deck[k++]) }
            faceDown[i] = n - 1
        }
        stock = deck.copyOfRange(k, SpiderDeck.DECK_SIZE)
        harvest()
    }

    // ---------- 查询 ----------

    /** 第 i 列明牌段长度。 */
    fun upCount(i: Int): Int = cols[i].size - faceDown[i]

    fun isUpEmpty(i: Int): Boolean = upCount(i) <= 0

    fun top(i: Int): Int? = cols[i].lastOrNull()

    /** 牌堆还剩几轮可发。 */
    fun dealsLeft(): Int = stock.size / COLS

    fun score(): Int = START_SCORE - moves + done * RUN_BONUS

    fun isWon(): Boolean = done >= RUNS_TO_WIN

    /**
     * 第 i 列末尾能整体搬走多少张（**同花且连续递减**）。
     *
     * 只在明牌段里数 —— 暗牌不能动，这是蜘蛛纸牌的核心约束。
     */
    fun movableLen(i: Int): Int {
        val up = upCount(i)
        if (up <= 0) return 0
        val list = cols[i]
        var n = 1
        var idx = list.size - 2
        // 不越过明牌段的下界
        while (idx >= faceDown[i]) {
            val lower = list[idx]
            val higher = list[idx + 1]
            if (SpiderDeck.suitOf(lower) == SpiderDeck.suitOf(higher) &&
                SpiderDeck.rankOf(lower) == SpiderDeck.rankOf(higher) + 1
            ) n++ else break
            idx--
        }
        return n
    }

    /**
     * 能不能把 src 列末尾 count 张搬到 dst。
     *
     * 目标为空列，或者目标顶牌点数正好比被搬那段的**头部**大 1（不限花色）。
     */
    fun canMove(src: Int, count: Int, dst: Int): Boolean {
        if (src == dst) return false
        if (src !in 0 until COLS || dst !in 0 until COLS) return false
        if (count <= 0 || count > upCount(src)) return false
        if (count > movableLen(src)) return false
        val dstTop = top(dst) ?: return true
        val head = cols[src][cols[src].size - count]
        return SpiderDeck.rankOf(dstTop) == SpiderDeck.rankOf(head) + 1
    }

    // ---------- 操作 ----------

    /** 搬牌。非法返回 false，状态不变。 */
    fun move(src: Int, count: Int, dst: Int): Boolean {
        if (!canMove(src, count, dst)) return false
        pushSnapshot()
        applyMove(src, count, dst)
        moves++

        // 收串不加步数：那是自动发生的，算进步数会让"故意拆串"有收益
        harvest()
        return true
    }

    private fun pushSnapshot() {
        history.add(
            Snapshot(
                Array(COLS) { ArrayList(cols[it]) },
                faceDown.copyOf(),
                stock.copyOf(),
                done,
                moves,
            )
        )
    }

    private fun applyMove(src: Int, count: Int, dst: Int) {
        val from = cols[src]
        val seg = from.subList(from.size - count, from.size).toList()
        repeat(count) { from.removeAt(from.size - 1) }
        cols[dst].addAll(seg)
        flipIfNeeded(src)
    }

    /** 明牌段被搬空后翻开下面那张暗牌。 */
    private fun flipIfNeeded(i: Int) {
        if (cols[i].size == faceDown[i] && faceDown[i] > 0) {
            faceDown[i]--
        }
    }

    /**
     * 收走所有完整的同花 K..A。
     *
     * 只检查**明牌段末尾**的 13 张 —— 暗牌里就算凑齐了也不能收，
     * 因为它还没翻开。
     */
    private fun harvest() {
        var changed = true
        while (changed) {
            changed = false
            for (i in 0 until COLS) {
                val list = cols[i]
                if (list.size < RUN_LEN) continue
                val start = list.size - RUN_LEN
                if (start < faceDown[i]) continue
                val tail = list.subList(start, list.size)
                val suit = SpiderDeck.suitOf(tail[0])
                var ok = SpiderDeck.rankOf(tail[0]) == 13
                var r = 13
                for (c in tail) {
                    if (SpiderDeck.suitOf(c) != suit || SpiderDeck.rankOf(c) != r) {
                        ok = false
                        break
                    }
                    r--
                }
                if (!ok) continue

                repeat(RUN_LEN) { list.removeAt(list.size - 1) }
                done++
                flipIfNeeded(i)
                changed = true
            }
        }
    }

    /**
     * 发一轮牌（每列一张）。
     *
     * **有空列时不允许发** —— 这是标准规则，也是这道题的关键约束：
     * 空列意味着玩家还能腾挪，发牌会把暗牌全埋进去。
     */
    fun deal(): Boolean {
        if (stock.size < COLS) return false
        if ((0 until COLS).any { cols[it].isEmpty() }) return false

        pushSnapshot()
        repeat(COLS) { i ->
            cols[i].add(stock[stock.size - 1])
            stock = stock.copyOfRange(0, stock.size - 1)
        }
        moves++
        harvest()
        return true
    }

    /** 撤销一步。没有可撤销的步返回 false。 */
    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val snap = history.removeAt(history.size - 1)
        for (i in 0 until COLS) {
            cols[i].clear()
            cols[i].addAll(snap.cols[i])
            faceDown[i] = snap.faceDown[i]
        }
        stock = snap.stock
        done = snap.done
        moves = snap.moves
        return true
    }

    // ---------- 存档 ----------

    /**
     * `seed|suits|done|moves|牌堆|每列（暗牌数:牌,牌,…）`
     *
     * 存档必须带 seed 和 suits —— 没有它们，读回来的局面跟种子表对不上，
     * 「这一手是验证过可解的」这个前提就没了。
     */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(suits).append('|')
        sb.append(done).append('|').append(moves).append('|')
        sb.append(stock.joinToString(","))
        sb.append('|')
        for (i in 0 until COLS) {
            if (i > 0) sb.append(';')
            sb.append(faceDown[i]).append(':')
            sb.append(cols[i].joinToString(","))
        }
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val parts = s.split('|')
        if (parts.size != 6) return false
        val savedSeed = parts[0].toIntOrNull() ?: return false
        if (parts[1].toIntOrNull() != suits) return false
        val d = parts[2].toIntOrNull() ?: return false
        val m = parts[3].toIntOrNull() ?: return false
        if (d < 0 || d > RUNS_TO_WIN || m < 0) return false

        val st = if (parts[4].isEmpty()) IntArray(0) else
            parts[4].split(',').map { it.toIntOrNull() ?: return false }.toIntArray()

        val colParts = parts[5].split(';')
        if (colParts.size != COLS) return false

        val newCols = Array(COLS) { ArrayList<Int>() }
        val newFd = IntArray(COLS)
        for (i in 0 until COLS) {
            val seg = colParts[i].split(':')
            if (seg.size != 2) return false
            val fd = seg[0].toIntOrNull() ?: return false
            val cards = if (seg[1].isEmpty()) emptyList() else
                seg[1].split(',').map { it.toIntOrNull() ?: return false }
            if (fd < 0 || fd > cards.size) return false
            newCols[i].addAll(cards)
            newFd[i] = fd
        }

        // 牌数必须守恒：列里 + 牌堆 = 104 - 收走的串数 * 13
        val total = newCols.sumOf { it.size } + st.size
        if (total != SpiderDeck.DECK_SIZE - d * RUN_LEN) return false

        for (i in 0 until COLS) {
            cols[i].clear()
            cols[i].addAll(newCols[i])
            faceDown[i] = newFd[i]
        }
        stock = st
        done = d
        moves = m
        seed = savedSeed
        history.clear()
        // 读回来的局面必须满足「已收的串都收干净了」这个不变量。
        // 正常存档本来就满足，这里补一刀是为了让构造出来的局面也归一到同一口径
        // （测试会用它来摆「K..A 已就位」的局面）。
        harvest()
        return true
    }
}
