package com.qr2017.game.twentyfour

/**
 * 24 点规则层。纯 Kotlin，不碰 Android。
 *
 * ## 为什么用分数而不是 Double
 *
 * `4 / (1 - 5/6)` 这类解必须精确等于 24。用 Double 会因为
 * `1 - 5/6 = 0.16666666666666663` 得到 23.999999999999986，
 * 判等写成 `== 24.0` 就会把正确的解判成错的。玩家会以为游戏坏了。
 *
 * 所以内部一律用 [Frac]（分子/分母），约分后比较。
 *
 * ## 题目必须可解
 *
 * 每道题都用 [solvable] 穷举验证过 —— 四张牌的所有运算组合。
 * 出一手怎么算都到不了 24 的题，玩家会算到怀疑自己。
 */
object TwentyFour {

    /** 精确分数。分母恒为正，且已约分。 */
    data class Frac(val num: Int, val den: Int) {

        init {
            require(den != 0) { "分母不能为 0" }
        }

        fun plus(o: Frac) = of(num * o.den + o.num * den, den * o.den)
        fun minus(o: Frac) = of(num * o.den - o.num * den, den * o.den)
        fun times(o: Frac) = of(num * o.num, den * o.den)

        /** 除以 0 返回 null —— 界面上要能提示"不能这么算"。 */
        fun div(o: Frac): Frac? = if (o.num == 0) null else of(num * o.den, den * o.num)

        fun is24(): Boolean = num == 24 * den

        override fun toString(): String = if (den == 1) "$num" else "$num/$den"

        companion object {
            fun of(n: Int, d: Int): Frac {
                require(d != 0)
                var a = n
                var b = d
                if (b < 0) { a = -a; b = -b }
                val g = gcd(kotlin.math.abs(a), b).coerceAtLeast(1)
                return Frac(a / g, b / g)
            }

            fun of(n: Int) = Frac(n, 1)

            private fun gcd(x: Int, y: Int): Int {
                var a = x
                var b = y
                while (b != 0) {
                    val t = a % b
                    a = b
                    b = t
                }
                return a
            }
        }
    }

    /**
     * 四张牌能不能算出 24。
     *
     * 穷举「任取两数 → 六种运算（加减乘、两个方向的除）→ 递归」。
     * 4 个数只有很少的组合，穷举代价可以忽略。
     */
    fun solvable(cards: List<Int>): Boolean =
        solve(listOf(cards.map { Frac.of(it) })) != null

    /**
     * 求一个解（给「提示」用）。返回操作序列的字符串，无解返回 null。
     *
     * 每步记成 `a 运算 b = c`，按玩家实际能照着点的顺序排列。
     */
    fun solution(cards: List<Int>): String? {
        val start = cards.map { Frac.of(it) }
        val path = ArrayList<String>()
        return if (solveOnce(start, path)) path.joinToString(" → ") else null
    }

    private fun solve(states: List<List<Frac>>): List<Frac>? {
        val empty = ArrayList<String>()
        for (s in states) {
            if (solveOnce(s, empty)) return s
        }
        return null
    }

    /** 递归：还剩一个数且等于 24 即成功；否则任取两数做一次运算继续。 */
    private fun solveOnce(vals: List<Frac>, path: MutableList<String>): Boolean {
        if (vals.size == 1) return vals[0].is24()
        for (i in vals.indices) {
            for (j in vals.indices) {
                if (i == j) continue
                val a = vals[i]
                val b = vals[j]
                val results = listOfNotNull(
                    (a.plus(b)) to "+",
                    (a.minus(b)) to "-",
                    (a.times(b)) to "×",
                    a.div(b)?.let { it to "÷" },
                )
                for ((r, op) in results) {
                    val next = ArrayList<Frac>(vals.size - 1)
                    for (k in vals.indices) {
                        if (k != i && k != j) next.add(vals[k])
                    }
                    next.add(r)
                    path.add("$a $op $b = $r")
                    if (solveOnce(next, path)) return true
                    path.removeAt(path.size - 1)
                }
            }
        }
        return false
    }

    /**
     * 出一道**保证可解**的题。
     *
     * 先随机抽 4 张，用 [solvable] 验证；不可解就换。1..13 里绝大多数组合都可解，
     * 但确实存在死题（例如 1 1 1 1），所以必须验证而不是假设。
     */
    fun newPuzzle(rng: kotlin.random.Random = kotlin.random.Random.Default): IntArray {
        var guard = 0
        while (guard < 500) {
            guard++
            val cards = IntArray(4) { rng.nextInt(1, 14) }
            if (solvable(cards.toList())) return cards
        }
        // 理论上到不了这里；兜底给一手已知可解的题
        return intArrayOf(4, 1, 8, 7)
    }
}
