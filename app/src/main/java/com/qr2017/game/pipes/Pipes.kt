package com.qr2017.game.pipes

import kotlin.random.Random

/**
 * 接水管（Net / Pipes）。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * 每格是一段管道，点一下顺时针转 90°。**所有开口都必须接上邻居**：
 * 不许有开口对着墙，也不许自己的开口对着对方的实心边。
 * 全部接上就过关。
 *
 * ## 为什么这个游戏能「无限关卡」
 *
 * 推箱子、华容道那些必须人工设计题面，题库买完就没了。
 * 接水管属于**生成一个合法解 → 随机转乱**就能出题的类型：
 *
 * 1. 在网格上随机生成一棵生成树（每格至少一条边）
 * 2. 按概率再加一些「环」边，让盘面不是纯树 —— 纯树解起来单调
 * 3. 每格按它在树里的边算出管道形状，然后**每格随机转 0~3 下**
 *
 * 因为「原样转回去」本身就是解，**任意一开始的乱局必有解**，
 * 永远不会出现推箱子那种「这局根本解不开」。
 * 这和关灯（从全灭倒着点）、数桥（造生成树）是同一个思路。
 *
 * ## 判定为什么不是「和原图一样」
 *
 * 树里带环之后，管道可能拼成另一张同样合法的网络。
 * 玩家问的是「水管通没通」，不是「你有没有猜中我的原图」，
 * 所以判定只看**开口是否两两对上**，不看是否等于生成时的样子。
 */
class Pipes(
    /** 边长。 */
    val size: Int,
    /** 生成种子。同一个种子生成同一道题（存档只存种子 + 旋转状态）。 */
    val seed: Long,
    /** 加环的比例。0 = 纯生成树。 */
    val loopRatio: Double = 0.0
) {

    companion object {
        /** 四个方向，用位表示。顺时针：北 → 东 → 南 → 西。 */
        const val N = 1
        const val E = 2
        const val S = 4
        const val W = 8

        val DIRS = intArrayOf(N, E, S, W)

        fun opposite(d: Int): Int = when (d) {
            N -> S
            E -> W
            S -> N
            else -> E
        }

        /** 顺时针转 90°：北→东、东→南、南→西、西→北。 */
        fun rot90(m: Int): Int = ((m shl 1) or (m ushr 3)) and 0xF

        /** 转 [times] 次（每次 90°）。 */
        fun rotate(m: Int, times: Int): Int {
            var v = m
            var k = times and 3
            while (k-- > 0) v = rot90(v)
            return v
        }

        /** 形状有几个互不相同的朝向：十字 1，直管 2，弯管 4。 */
        fun distinctRotations(m: Int): Int {
            var v = rot90(m)
            var n = 1
            while (v != m) {
                v = rot90(v)
                n++
            }
            return n
        }
    }

    /** 生成时的管道形状（每格的「标准朝向」）。 */
    private val shape = IntArray(size * size)

    /** 每格当前转了几下（0~3）。 */
    val rot = IntArray(size * size)

    /** 玩家一共转了多少下。 */
    var moves = 0
        private set

    /** 撤销用的历史：每次转的是哪一格。 */
    private val history = ArrayList<Int>()

    init {
        require(size in 3..9) { "盘面 $size×$size 不在 3~9 之间" }
        build()
        scramble()
    }

    fun index(r: Int, c: Int): Int = r * size + c

    fun rowOf(i: Int): Int = i / size
    fun colOf(i: Int): Int = i % size

    /** 某格在某方向的邻居；出界返回 -1。 */
    fun neighbor(i: Int, d: Int): Int {
        val r = rowOf(i)
        val c = colOf(i)
        return when (d) {
            N -> if (r > 0) i - size else -1
            S -> if (r < size - 1) i + size else -1
            W -> if (c > 0) i - 1 else -1
            E -> if (c < size - 1) i + 1 else -1
            else -> -1
        }
    }

    /** 某格当前（转过之后）的开口。 */
    fun mask(i: Int): Int = rotate(shape[i], rot[i])

    /** 当前是否全部接通。 */
    fun isSolved(): Boolean {
        for (i in shape.indices) {
            val m = mask(i)
            if (m == 0) return false
            for (d in DIRS) {
                if (m and d == 0) continue
                val j = neighbor(i, d)
                if (j < 0) return false                       // 开口对着墙
                if (mask(j) and opposite(d) == 0) return false // 对门没接
            }
        }
        return true
    }

    /** 已经接好的格子数（给界面显示进度，也算个软提示）。 */
    fun connectedCells(): Int {
        var n = 0
        for (i in shape.indices) {
            val m = mask(i)
            if (m == 0) continue
            var ok = true
            for (d in DIRS) {
                if (m and d == 0) continue
                val j = neighbor(i, d)
                if (j < 0 || mask(j) and opposite(d) == 0) { ok = false; break }
            }
            if (ok) n++
        }
        return n
    }

    /** 顺时针转一格。返回这一格转完后的开口。 */
    fun turn(i: Int): Int {
        if (i !in rot.indices) return 0
        rot[i] = (rot[i] + 1) and 3
        moves++
        history.add(i)
        return mask(i)
    }

    /** 撤销一步。 */
    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val i = history.removeAt(history.size - 1)
        rot[i] = (rot[i] + 3) and 3
        moves = (moves - 1).coerceAtLeast(0)
        return true
    }

    /**
     * 重新转乱。
     *
     * 和构造时调用的是同一段：随机给每格 0~3，**转到不是解为止**。
     * 极少数形状（比如全是十字）转不出差别，这时退回不去动它 ——
     * 十字本身任何朝向都算接好，不构成可玩的题，构造期会再重生成。
     */
    fun scramble(rng: Random = Random(seed xor 0x5DEECE66DL)) {
        history.clear()
        moves = 0
        var tries = 0
        do {
            for (i in rot.indices) rot[i] = rng.nextInt(4)
            tries++
        } while (isSolved() && tries < 40)
    }

    // ---------- 生成 ----------

    private fun build() {
        val rng = Random(seed)
        val n = size * size

        // ① 随机生成树：从随机格出发做随机 DFS
        val visited = BooleanArray(n)
        val stack = IntArray(n)
        var sp = 0
        val start = rng.nextInt(n)
        stack[sp++] = start
        visited[start] = true
        // 边收集在邻接位里，直接累加进 shape
        shape.fill(0)

        while (sp > 0) {
            val cur = stack[sp - 1]
            // 收集未访问的邻居，随机挑一个
            val cand = ArrayList<Int>(4)
            for (d in DIRS) {
                val j = neighbor(cur, d)
                if (j >= 0 && !visited[j]) cand.add(d)
            }
            if (cand.isEmpty()) {
                sp--
                continue
            }
            val d = cand[rng.nextInt(cand.size)]
            val j = neighbor(cur, d)
            shape[cur] = shape[cur] or d
            shape[j] = shape[j] or opposite(d)
            visited[j] = true
            if (sp < n) stack[sp++] = j
        }

        // ② 加环：只考虑还没连的相邻对，按概率加
        if (loopRatio > 0.0) {
            for (i in 0 until n) {
                for (d in intArrayOf(E, S)) {
                    val j = neighbor(i, d)
                    if (j < 0) continue
                    if (shape[i] and d != 0) continue
                    if (rng.nextDouble() < loopRatio) {
                        shape[i] = shape[i] or d
                        shape[j] = shape[j] or opposite(d)
                    }
                }
            }
        }
    }

    // ---------- 存档 ----------

    /**
     * `边长|种子|环比例|步数|每格旋转数字`
     *
     * **不存形状**：形状由种子确定性生成，存了反而多一份可能不一致的数据。
     * 只要种子和旋转状态对上，局面就是同一个。
     */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(seed).append('|').append(loopRatio)
            .append('|').append(moves).append('|')
        for (v in rot) sb.append(v and 3)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        if (p[0].toIntOrNull() != size) return false
        if (p[1].toLongOrNull() != seed) return false
        if (p[2].toDoubleOrNull() != loopRatio) return false
        val m = p[3].toIntOrNull() ?: return false
        if (m < 0) return false
        val digits = p[4]
        if (digits.length != rot.size) return false
        for ((i, ch) in digits.withIndex()) {
            if (ch !in '0'..'3') return false
            rot[i] = ch - '0'
        }
        moves = m
        history.clear()
        return true
    }
}
