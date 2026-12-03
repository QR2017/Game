package com.qr2017.game.match3

import kotlin.random.Random

/**
 * 三消（Match-3）的规则层。纯 Kotlin，不碰 Android。
 *
 * ## 三条不能妥协的约束
 *
 * 1. **开局不能自带三连** —— 否则玩家一进来就看到已成立的消除，白送分。
 * 2. **必须保证「至少有一个可走的手」** —— 否则死局，玩家只能重开。
 *    每次连锁结算完都要检查，没有就重排（不是重开，分数保留）。
 * 3. **交换必须真的产生消除才算数** —— 否则玩家可以随手乱晃换格子，
 *    三消的「每一步都要想」就没了。
 *
 * ## 为什么用一维数组 + 下标运算
 *
 * 8×8 的二维数组在 Kotlin 里是 `Array<IntArray>`，每格两次解引用。
 * 重力/消除/连锁在一帧内要扫十几遍棋盘，一维 `IntArray` 只算一次下标，
 * 在 1 核机器上差别是能感觉到的。
 */
class Match3(
    val rows: Int = 8,
    val cols: Int = 8,
    val colors: Int = 6,
    seed: Int = 0,
) {

    companion object {
        /** 必须消掉几个才算一手牌。 */
        const val MIN_RUN = 3

        /** 每消一颗的基础分。 */
        const val BASE_SCORE = 10

        /** 连锁倍率上限（第 n 连 ×(n)，封顶 5 倍，防止分数爆炸）。 */
        const val MAX_CASCADE = 5
    }

    /** 棋盘：0..colors-1 是颜色，-1 表示「待补充的空格」。 */
    var board = IntArray(rows * cols) { -1 }
        private set

    var score = 0
        private set

    /** 已走的手数。 */
    var moves = 0
        private set

    /** 最大连锁次数（一次交换引发的最长连环），玩家晒图用。 */
    var bestCascade = 0
        private set

    /** 重排过几次（死局时自动重排）。 */
    var reshuffles = 0
        private set

    private var rng = Random(seed)

    init {
        fillInitial()
    }

    private fun idx(r: Int, c: Int) = r * cols + c

    private fun colorAt(r: Int, c: Int): Int =
        if (r !in 0 until rows || c !in 0 until cols) -1 else board[idx(r, c)]

    /**
     * 铺一个可玩的开局。
     *
     * 逐格随机但**跳过会立刻成三连的颜色**（往左看两格、往上look两格），
     * 铺完再检查有没有可走的手，没有就整盘重铺。
     * 这样既不会自带消除，也保证进游戏第一眼能动。
     */
    private fun fillInitial() {
        var guard = 0
        do {
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    var tries = 0
                    while (true) {
                        val v = rng.nextInt(colors)
                        // 左边两格同色 → 会成三连
                        val leftTwo = c >= 2 &&
                            colorAt(r, c - 1) == v && colorAt(r, c - 2) == v
                        val upTwo = r >= 2 &&
                            colorAt(r - 1, c) == v && colorAt(r - 2, c) == v
                        if (!leftTwo && !upTwo) {
                            board[idx(r, c)] = v
                            break
                        }
                        // 理论上最多卡几次，给个保险避免死循环
                        if (++tries > colors * 4) {
                            board[idx(r, c)] = v
                            break
                        }
                    }
                }
            }
            guard++
        } while (!hasValidMove() && guard < 50)

        if (!hasValidMove()) reshuffle()
        score = 0
        moves = 0
        bestCascade = 0
    }

    /** 找出所有属于 `MIN_RUN` 以上连线的格子下标。 */
    fun findMatches(): Set<Int> {
        val out = HashSet<Int>()

        // 横向
        for (r in 0 until rows) {
            var c = 0
            while (c < cols) {
                val v = board[idx(r, c)]
                var e = c
                while (e + 1 < cols && board[idx(r, e + 1)] == v) e++
                if (v >= 0 && e - c + 1 >= MIN_RUN) {
                    for (k in c..e) out.add(idx(r, k))
                }
                c = e + 1
            }
        }

        // 纵向
        for (c in 0 until cols) {
            var r = 0
            while (r < rows) {
                val v = board[idx(r, c)]
                var e = r
                while (e + 1 < rows && board[idx(e + 1, c)] == v) e++
                if (v >= 0 && e - r + 1 >= MIN_RUN) {
                    for (k in r..e) out.add(idx(k, c))
                }
                r = e + 1
            }
        }
        return out
    }

    /** 交换两格（必须相邻）。只在会产生消除时才生效。 */
    fun swap(r1: Int, c1: Int, r2: Int, c2: Int): SwapResult {
        if (!adjacent(r1, c1, r2, c2)) return SwapResult(ok = false)
        val i = idx(r1, c1)
        val j = idx(r2, c2)
        swapRaw(i, j)

        // 交换后必须真有消除，否则撤回 —— 这是「乱晃换格子」的门槛
        if (findMatches().isEmpty()) {
            swapRaw(i, j)
            return SwapResult(ok = false)
        }

        moves++
        val cleared = resolveAll()
        val gain = cleared.second
        score += gain

        // 结算完可能死局：自动重排，分数不动
        var reshuffled = false
        if (!hasValidMove()) {
            reshuffle()
            reshuffled = true
        }
        return SwapResult(
            ok = true,
            cleared = cleared.first,
            gain = gain,
            cascade = cleared.third,
            reshuffled = reshuffled,
        )
    }

    private fun swapRaw(i: Int, j: Int) {
        val t = board[i]
        board[i] = board[j]
        board[j] = t
    }

    fun adjacent(r1: Int, c1: Int, r2: Int, c2: Int): Boolean {
        if (r1 !in 0 until rows || c1 !in 0 until cols) return false
        if (r2 !in 0 until rows || c2 !in 0 until cols) return false
        return Math.abs(r1 - r2) + Math.abs(c1 - c2) == 1
    }

    /**
     * 反复「消除 → 下落 → 补充」直到没有新的三连。
     *
     * 返回 `(总消掉颗数, 总得分, 连锁次数)`。
     * 连锁倍率按第几轮算：第 1 轮 ×1、第 2 轮 ×2……封顶 [MAX_CASCADE]。
     */
    private fun resolveAll(): Triple<Int, Int, Int> {
        var totalCleared = 0
        var totalGain = 0
        var cascade = 0

        while (true) {
            val m = findMatches()
            if (m.isEmpty()) break
            cascade++
            val mult = cascade.coerceAtMost(MAX_CASCADE)
            totalCleared += m.size
            totalGain += m.size * BASE_SCORE * mult
            for (i in m) board[i] = -1
            collapse()
        }
        if (cascade > bestCascade) bestCascade = cascade
        return Triple(totalCleared, totalGain, cascade)
    }

    /** 让空格上面的方块掉下来，最上面补新块。 */
    private fun collapse() {
        for (c in 0 until cols) {
            // 从底往上压实：写指针指向「下一个可放的位置」
            var write = rows - 1
            for (r in rows - 1 downTo 0) {
                val v = board[idx(r, c)]
                if (v >= 0) {
                    board[idx(write, c)] = v
                    if (write != r) board[idx(r, c)] = -1
                    write--
                }
            }
            // 上面剩下的空格补新颜色
            for (r in write downTo 0) {
                board[idx(r, c)] = rng.nextInt(colors)
            }
        }
    }

    /**
     * 是否存在至少一个「交换后能消除」的相邻对。
     *
     * 用试探交换实现（换完立刻换回），比手推所有形状简单且不会漏。
     * 8×8 有 112 个相邻对，每对两次扫描，总共不到 2 万次比较 —— 可以接受。
     */
    fun hasValidMove(): Boolean {
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (c + 1 < cols) {
                    val i = idx(r, c)
                    val j = idx(r, c + 1)
                    swapRaw(i, j)
                    val ok = findMatches().isNotEmpty()
                    swapRaw(i, j)
                    if (ok) return true
                }
                if (r + 1 < rows) {
                    val i = idx(r, c)
                    val j = idx(r + 1, c)
                    swapRaw(i, j)
                    val ok = findMatches().isNotEmpty()
                    swapRaw(i, j)
                    if (ok) return true
                }
            }
        }
        return false
    }

    /**
     * 死局重排。
     *
     * **保留现有颜色多寡**（只是重新分布），这样不会突然冒出玩家没见过的配色分布；
     * 而且要保证重排后没有立刻成立的三连（不然白送分），也没有死局。
     */
    fun reshuffle() {
        val flat = board.filter { it >= 0 }.toMutableList()
        var guard = 0
        do {
            for (i in flat.indices.reversed()) {
                val j = rng.nextInt(i + 1)
                val t = flat[i]
                flat[i] = flat[j]
                flat[j] = t
            }
            for (i in flat.indices) board[i] = flat[i]
            guard++
        } while ((findMatches().isNotEmpty() || !hasValidMove()) && guard < 100)
        reshuffles++
    }

    data class SwapResult(
        val ok: Boolean,
        /** 消掉多少颗。 */
        val cleared: Int = 0,
        /** 这次交换得多少分。 */
        val gain: Int = 0,
        /** 连锁了几轮。 */
        val cascade: Int = 0,
        /** 是否触发了死局重排。 */
        val reshuffled: Boolean = false,
    )

    // ---------- 存档 ----------

    /** `score|moves|bestCascade|reshuffles|棋盘` */
    fun serialize(): String =
        "$score|$moves|$bestCascade|$reshuffles|${board.joinToString("")}"

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        val sc = p[0].toIntOrNull() ?: return false
        val mv = p[1].toIntOrNull() ?: return false
        val bc = p[2].toIntOrNull() ?: return false
        val rs = p[3].toIntOrNull() ?: return false
        val bd = p[4]
        if (sc < 0 || mv < 0 || bc < 0 || rs < 0) return false
        if (bd.length != rows * cols) return false
        if (bd.any { it < '0' || it > '9' }) return false

        val arr = IntArray(rows * cols) { bd[it] - '0' }
        if (arr.any { it !in 0 until colors }) return false
        // 存档里不该带已完成的三连（否则读回来的瞬间就白送一次得分）
        if (findMatchesOn(arr).isNotEmpty()) return false

        board = arr
        score = sc
        moves = mv
        bestCascade = bc
        reshuffles = rs
        if (!hasValidMove()) reshuffle()
        return true
    }

    /** 与 [findMatches] 同逻辑，但作用在任意数组上（读档校验用）。 */
    private fun findMatchesOn(a: IntArray): Set<Int> {
        val out = HashSet<Int>()
        for (r in 0 until rows) {
            var c = 0
            while (c < cols) {
                val v = a[idx(r, c)]
                var e = c
                while (e + 1 < cols && a[idx(r, e + 1)] == v) e++
                if (v >= 0 && e - c + 1 >= MIN_RUN) for (k in c..e) out.add(idx(r, k))
                c = e + 1
            }
        }
        for (c in 0 until cols) {
            var r = 0
            while (r < rows) {
                val v = a[idx(r, c)]
                var e = r
                while (e + 1 < rows && a[idx(e + 1, c)] == v) e++
                if (v >= 0 && e - r + 1 >= MIN_RUN) for (k in r..e) out.add(idx(k, c))
                r = e + 1
            }
        }
        return out
    }
}
