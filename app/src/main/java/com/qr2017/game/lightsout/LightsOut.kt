package com.qr2017.game.lightsout

import kotlin.random.Random

/**
 * 关灯游戏（Lights Out）规则层。纯 Kotlin，不碰 Android。
 *
 * 点一格，**它自己和上下左右**一起翻转，全灭即胜。
 *
 * ## 为什么这里的关卡生成比别的游戏严谨
 *
 * 关灯游戏有个坑：**随机撒灯可能根本解不开**。
 * 因为每一步都是「翻转十字」，所有翻转的异或组合只覆盖一部分状态 ——
 * 5×5 上只有 1/4 的盘面可解，其他都是死局。
 *
 * 所以生成方式是从「全灭」开始**倒着点**：每个动作都是可逆的（点两次等于没点），
 * 从全灭倒推出来的盘面，必然能正着点回去。这和推箱子是同一个思路。
 *
 * 另外 5×5 上还有一个著名的性质：**解不唯一**，最少步数的解和任意解可能差很多步。
 * 所以成绩只记「步数」，而不是"最少只需要几步"——那要跑一遍线性代数，
 * 对一个休闲游戏来说不值得。
 */
class LightsOut(
    val size: Int = 5,
    private val rng: Random = Random.Default
) {

    init {
        require(size in 3..7) { "盘面 $size×$size 不在 3~7 之间" }
    }

    /** true = 亮着。按行展开。 */
    val lights = BooleanArray(size * size)

    var moves = 0
        private set

    init {
        reset()
    }

    /** 全灭。 */
    fun reset() {
        lights.fill(false)
        moves = 0
    }

    fun isSolved(): Boolean = lights.none { it }

    private fun litCount(): Int = lights.count { it }

    /** 还亮着几盏。界面用它显示进度 —— 比"步数"更能说明离胜利多远。 */
    fun remaining(): Int = litCount()

    /** 点一下：自己 + 上下左右一起翻转。 */
    fun tap(r: Int, c: Int) {
        if (r !in 0 until size || c !in 0 until size) return
        flip(r, c)
        flip(r - 1, c)
        flip(r + 1, c)
        flip(r, c - 1)
        flip(r, c + 1)
            moves++
    }

    private fun flip(r: Int, c: Int) {
        if (r in 0 until size && c in 0 until size) {
            val i = r * size + c
            lights[i] = !lights[i]
        }
    }

    /**
     * 打乱。**从全灭倒着点**，所以必然可解。
     *
     * 每格最多点一次就够（点两次等于没点），但那样太规律 ——
     * 出来的图形会偏向某种"每格最多翻一次"的稀疏样式。
     * 所以随机点上几次，偶尔重复也允许。
     */
    fun scramble(taps: Int = size * size) {
        var guard = 0
        do {
            reset()
            repeat(taps) {
                tap(rng.nextInt(size), rng.nextInt(size))
            }
            moves = 0
            guard++
            // 随机点了半天还是全灭（概率极低），重来
        } while (isSolved() && guard < 8)

        // 打乱步数不计入玩家成绩
        moves = 0
    }

    /** 有没有一次性解决的可能（一次点灭全部）—— 给"提示"用。 */
    fun hint(): Pair<Int, Int>? {
        val snapshot = lights.copyOf()
        val savedMoves = moves
        for (r in 0 until size) {
            for (c in 0 until size) {
                tap(r, c)
                val done = isSolved()
                lights.indices.forEach { lights[it] = snapshot[it] }
                moves = savedMoves
                if (done) return r to c
            }
        }
        return null
    }

    // ---------- 存档 ----------

    /** `size|moves|格子串（1 亮 0 灭）` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(moves).append('|')
        for (v in lights) sb.append(if (v) '1' else '0')
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 3) return false
        if (p[0].toIntOrNull() != size) return false
        val m = p[1].toIntOrNull() ?: return false
        if (m < 0) return false
        val cells = p[2]
        if (cells.length != size * size) return false

        val parsed = BooleanArray(size * size)
        for ((i, ch) in cells.withIndex()) {
            parsed[i] = when (ch) {
                '1' -> true
                '0' -> false
                else -> return false
            }
        }
        parsed.copyInto(lights)
        moves = m
        return true
    }

    /**
     * 从某个盘面出发，还能不能解开。
     *
     * 用「追灯法」（chase lights）：第一行随便定，之后每一行必须把上一行的灯全灭，
     * 推到最后一层再看是否全灭。第一行有 2^size 种可能，5×5 就是 32 种，
     * 全部试一遍就能判定 —— 这是关灯游戏的经典解法，比 BFS 快得多。
     *
     * 测试拿它来验证「scramble 出来的盘一定可解」。
     */
    fun solvable(): Boolean {
        for (mask in 0 until (1 shl size)) {
            val b = lights.copyOf()
            // 按 mask 决定第一行点哪些
            for (c in 0 until size) {
                if ((mask shr c) and 1 == 1) {
                    b[0 * size + c] = !b[0 * size + c]
                    if (c > 0) b[0 * size + c - 1] = !b[0 * size + c - 1]
                    if (c < size - 1) b[0 * size + c + 1] = !b[0 * size + c + 1]
                    if (size > 1) b[1 * size + c] = !b[1 * size + c]
                }
            }
            // 之后每一行：上一行还亮的格子，必须在下一行同一列点一下
            for (r in 1 until size) {
                for (c in 0 until size) {
                    if (!b[(r - 1) * size + c]) continue
                    b[r * size + c] = !b[r * size + c]
                    if (c > 0) b[r * size + c - 1] = !b[r * size + c - 1]
                    if (c < size - 1) b[r * size + c + 1] = !b[r * size + c + 1]
                    if (r < size - 1) b[(r + 1) * size + c] = !b[(r + 1) * size + c]
                }
            }
            if (b.none { it }) return true
        }
        return false
    }

    /** 最少步数，用追灯法枚举 2^size 种首行，取最小。解不开返回 -1。 */
    fun minMoves(): Int {
        var best = -1
        for (mask in 0 until (1 shl size)) {
            val b = lights.copyOf()
            var count = 0
            for (c in 0 until size) {
                if ((mask shr c) and 1 == 1) {
                    count++
                    b[0 * size + c] = !b[0 * size + c]
                    if (c > 0) b[0 * size + c - 1] = !b[0 * size + c - 1]
                    if (c < size - 1) b[0 * size + c + 1] = !b[0 * size + c + 1]
                    if (size > 1) b[1 * size + c] = !b[1 * size + c]
                }
            }
            for (r in 1 until size) {
                for (c in 0 until size) {
                    if (!b[(r - 1) * size + c]) continue
                    count++
                    b[r * size + c] = !b[r * size + c]
                    if (c > 0) b[r * size + c - 1] = !b[r * size + c - 1]
                    if (c < size - 1) b[r * size + c + 1] = !b[r * size + c + 1]
                    if (r < size - 1) b[(r + 1) * size + c] = !b[(r + 1) * size + c]
                }
            }
            if (b.none { it }) {
                if (best < 0 || count < best) best = count
            }
        }
        return best
    }
}