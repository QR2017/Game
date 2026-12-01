package com.qr2017.game.link

import kotlin.random.Random

/**
 * 连连看规则层。纯 Kotlin，不碰 Android。
 *
 * 判定「两张牌能不能连」的规则：**路径最多拐两个弯**（3 段），
 * 且中途只能走空格。路径允许绕到棋盘外面 ——
 * 这是标准规则，不加这条的话边上的牌几乎都连不上。
 *
 * 实现上把棋盘往外扩一圈空位（+1 padding），
 * 于是"绕外面"和"走内部空地"变成同一套判定，不用写两遍。
 */
class LinkGame(
    val rows: Int,
    val cols: Int,
    symbolKinds: Int = 16,
    rng: Random = Random.Default,
    /**
     * 只给测试用：跳过发牌和"必须成对"的校验，盘面由 [forTesting] 直接填。
     *
     * 为什么需要这个口子：`canLink` 是这游戏唯一的复杂逻辑，而测它要能摆出
     * 任意形状的盘面 —— 包括 3×3 这种奇数盘（真实的局永远不会是奇数，
     * 但"三个格子的连通"是很自然的测试形状）。
     */
    private val skipDeal: Boolean = false
) {
    init {
        require(rows >= 2 && cols >= 2) { "棋盘至少 2×2" }
        if (!skipDeal) {
            require((rows * cols) % 2 == 0) { "格子数必须是偶数，否则配不成对" }
            require(symbolKinds >= 2) { "至少要有两种花色" }
            require(symbolKinds <= rows * cols / 2) { "花色数不能超过对数" }
        }
    }

    /** 带一圈 padding 的尺寸。真棋子位于 1..rows / 1..cols。 */
    private val w = cols + 2
    private val h = rows + 2

    /** 0 = 空，>0 = 花色编号。padding 区永远是 0。 */
    private val board = IntArray(w * h)

    val pairCount: Int = rows * cols / 2

    /** 已消掉的对数。 */
    var cleared = 0
        private set

    /** 当前第一张选中的牌（内部下标），-1 表示没选。 */
    var firstPick: Int = -1
        private set

    /** 判定失败时短暂保留的第二张，界面延时后调 [clearPicks]。 */
    var secondPick: Int = -1
        private set

    /**
     * 最近一次成功配对的两个格子（内部下标），给界面画连线用。
     *
     * 让规则层记下来，而不是让界面自己推：**配对成功时 firstPick 已经被清成 -1**，
     * 界面再想知道是哪两张，只能自己存一份 —— 那就是把状态复制到两处，
     * 迟早有一处忘了更新。
     */
    var lastMatched: Pair<Int, Int>? = null
        private set

    private val kinds = symbolKinds

    init {
        if (!skipDeal) deal(rng)
    }

    // ---------- 坐标换算 ----------

    /** 内部扁平下标 → 带 padding 的数组下标。 */
    private fun pad(i: Int): Int {
        val r = i / cols
        val c = i % cols
        return (r + 1) * w + (c + 1)
    }

    private fun rowOfPad(p: Int) = p / w
    private fun colOfPad(p: Int) = p % w

    /** 这一格（带 padding 坐标）能不能走：必须是空且在数组内。 */
    private fun freeAt(r: Int, c: Int): Boolean {
        if (r < 0 || r >= h || c < 0 || c >= w) return false
        return board[r * w + c] == 0
    }

    // ---------- 发牌 ----------

    private fun deal(rng: Random) {
        // 每对两张同花色，铺满棋盘
        val bag = ArrayList<Int>(rows * cols)
        for (i in 0 until pairCount) {
            val s = (i % kinds) + 1
            bag.add(s)
            bag.add(s)
        }
        // Fisher-Yates
        for (i in bag.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = bag[i]
            bag[i] = bag[j]
            bag[j] = t
        }
        board.fill(0)
        for ((i, s) in bag.withIndex()) board[pad(i)] = s
        cleared = 0
        firstPick = -1
        secondPick = -1
        lastMatched = null
        // 发完牌必须先确认有解，否则玩家一开局就是死局
        ensurePlayable(rng)
    }

    // ---------- 查询 ----------

    fun symbolAt(i: Int): Int {
        if (i !in 0 until rows * cols) return 0
        return board[pad(i)]
    }

    fun isCleared(i: Int): Boolean = i in 0 until rows * cols && board[pad(i)] == 0

    fun remaining(): Int = rows * cols - cleared * 2

    fun isClearedAll(): Boolean = cleared == pairCount

    // ---------- 连线判定 ----------

    /** 同一行上 (c1, c2) 之间（不含端点）是否全空。 */
    private fun clearH(r: Int, c1: Int, c2: Int): Boolean {
        val from = minOf(c1, c2) + 1
        val to = maxOf(c1, c2)
        for (c in from until to) if (!freeAt(r, c)) return false
        return true
    }

    /** 同一列上 (r1, r2) 之间（不含端点）是否全空。 */
    private fun clearV(c: Int, r1: Int, r2: Int): Boolean {
        val from = minOf(r1, r2) + 1
        val to = maxOf(r1, r2)
        for (r in from until to) if (!freeAt(r, c)) return false
        return true
    }

    /**
     * 两个位置能不能连通（最多两个弯）。
     *
     * 参数是**内部下标**。两张牌本身不算障碍 —— 判定的是"从 A 出发到 B"，
     * 所以端点要排除在占用检查之外。
     */
    fun canLink(a: Int, b: Int): Boolean {
        if (a == b) return false
        if (a !in 0 until rows * cols || b !in 0 until rows * cols) return false
        if (symbolAt(a) == 0 || symbolAt(a) != symbolAt(b)) return false

        val pa = pad(a)
        val pb = pad(b)
        val r1 = rowOfPad(pa)
        val c1 = colOfPad(pa)
        val r2 = rowOfPad(pb)
        val c2 = colOfPad(pb)

        // 0 弯：同行或同列且中间全空
        if (r1 == r2 && clearH(r1, c1, c2)) return true
        if (c1 == c2 && clearV(c1, r1, r2)) return true

        // 1 弯：两个候选拐点
        if (freeAt(r1, c2) && clearH(r1, c1, c2) && clearV(c2, r1, r2)) return true
        if (freeAt(r2, c1) && clearV(c1, r1, r2) && clearH(r2, c1, c2)) return true

        // 2 弯：竖向中转列 + 横向中转行
        // 跳过 c==c1 / c==c2 的情形 —— 那是 1 弯，上面已经判过，
        // 不跳过的话会把"端点自己"当成空地，产生假连通
        for (c in 0 until w) {
            if (c == c1 || c == c2) continue
            if (!freeAt(r1, c) || !freeAt(r2, c)) continue
            if (clearH(r1, c1, c) && clearV(c, r1, r2) && clearH(r2, c2, c)) return true
        }
        for (r in 0 until h) {
            if (r == r1 || r == r2) continue
            if (!freeAt(r, c1) || !freeAt(r, c2)) continue
            if (clearV(c1, r1, r) && clearH(r, c1, c2) && clearV(c2, r2, r)) return true
        }
        return false
    }

    // ---------- 交互 ----------

    enum class Result {
        /** 什么都没发生（越界、空格、已消）。 */
        IGNORED,
        /** 选中了第一张。 */
        SELECTED,
        /** 点的是已选中的那张，取消选择。 */
        DESELECTED,
        /** 两张连上了，已消掉。 */
        MATCHED,
        /** 两张连不上，界面延时后调 clearPicks。 */
        MISMATCH
    }

    fun pick(i: Int): Result {
        if (i !in 0 until rows * cols) return Result.IGNORED
        if (symbolAt(i) == 0) return Result.IGNORED
        // 判定失败的两张还亮着，此时不接受新点击，否则会变成三张同时选中
        if (secondPick >= 0) return Result.IGNORED

        if (firstPick < 0) {
            firstPick = i
            return Result.SELECTED
        }
        if (firstPick == i) {
            firstPick = -1
            return Result.DESELECTED
        }

        val a = firstPick
        if (canLink(a, i)) {
            board[pad(a)] = 0
            board[pad(i)] = 0
            cleared++
            lastMatched = a to i
            firstPick = -1
            secondPick = -1
            return Result.MATCHED
        }
        secondPick = i
        return Result.MISMATCH
    }

    /** 界面延时后调用，把两张失败的牌取消高亮。 */
    fun clearPicks() {
        firstPick = -1
        secondPick = -1
    }

    // ---------- 死局 ----------

    /** 找出任意一对能连的牌，返回内部下标对；没有返回 null。 */
    fun findPair(): Pair<Int, Int>? {
        // 按花色分组再两两试 —— 只在同花色之间才可能连上，
        // 全部两两试会把判定次数乘上花色数
        val groups = HashMap<Int, ArrayList<Int>>()
        for (i in 0 until rows * cols) {
            val s = symbolAt(i)
            if (s == 0) continue
            groups.getOrPut(s) { ArrayList() }.add(i)
        }
        for ((_, list) in groups) {
            for (x in list.indices) {
                for (y in x + 1 until list.size) {
                    if (canLink(list[x], list[y])) return list[x] to list[y]
                }
            }
        }
        return null
    }

    fun hasMove(): Boolean = findPair() != null

    /**
     * 重排剩下的牌。
     *
     * 连连看必须有这个：牌是随机分布的，玩到一半完全可能"剩下的几张互相都连不上"，
     * 那不是玩家的问题，是发牌的问题。重排而不是判负 —— 判负太粗暴了。
     */
    fun shuffle(rng: Random = Random.Default) {
        val cells = ArrayList<Int>()
        val symbols = ArrayList<Int>()
        for (i in 0 until rows * cols) {
            val s = symbolAt(i)
            if (s != 0) {
                cells.add(pad(i))
                symbols.add(s)
            }
        }
        if (cells.isEmpty()) return
        for (i in symbols.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = symbols[i]
            symbols[i] = symbols[j]
            symbols[j] = t
        }
        for ((k, p) in cells.withIndex()) board[p] = symbols[k]
        firstPick = -1
        secondPick = -1
    }

    /**
     * 保证有牌可走。没得走就重排，最多试 [maxTries] 次。
     *
     * 理论上可能存在"怎么重排都连不上"的极端盘面（比如只剩两张同花色牌
     * 但被彼此堵死 —— 实际不会，两张同花色牌总能连上，
     * 因为中间没别的牌了）。所以这里的上限只是防御性写法。
     */
    fun ensurePlayable(rng: Random = Random.Default, maxTries: Int = 50) {
        if (isClearedAll()) return
        var tries = 0
        while (!hasMove() && tries < maxTries) {
            shuffle(rng)
            tries++
        }
    }

    /** 盘面指纹，给存档或测试用。 */
    fun signature(): String =
        (0 until rows * cols).joinToString("") { symbolAt(it).toString() }

    /** 连点两张的快捷方式，测试里少写一行。 */
    fun pick(a: Int, b: Int): Result {
        val r1 = pick(a)
        if (r1 != Result.SELECTED) return r1
        return pick(b)
    }

    companion object {
        /**
         * 用指定盘面造一局，只给测试用。
         *
         * 为什么要这个口子：随机发牌没法测「这个特定形状能不能连」，
         * 而 canLink 恰恰是这游戏唯一复杂的逻辑。没有它，
         * 测试只能断言"随机的某对能连"，等于没测。
         *
         * 0 表示空格。不走 deal()，所以不会触发 ensurePlayable 重排。
         */
        fun forTesting(rows: Int, cols: Int, cells: IntArray): LinkGame {
            require(cells.size == rows * cols) {
                "盘面 ${cells.size} 格，棋盘 ${rows}x${cols} 需要 ${rows * cols} 格"
            }
            val g = LinkGame(rows, cols, 2, Random(0), skipDeal = true)
            g.board.fill(0)
            for (i in cells.indices) {
                if (cells[i] != 0) g.board[g.pad(i)] = cells[i]
            }
            g.cleared = 0
            g.firstPick = -1
            g.secondPick = -1
            g.lastMatched = null
            return g
        }
    }
}
