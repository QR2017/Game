package com.qr2017.game.guessnumber

/**
 * 猜数字（Bulls & Cows）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * 电脑出一个各位数字互不相同的 n 位数，玩家每次猜一个同格式的数，
 * 电脑回答 `A` 和 `B`：
 * - **A（Bulls）**：数字对、位置也对；
 * - **B（Cows）**：数字对、位置不对。
 *
 * 例如谜底 1234、猜 1324 → A=2 B=2。
 *
 * ## 为什么要校验输入
 *
 * 玩家手滑猜出 `1122` 这种有重复数字的数，如果直接算 A/B，结果会
 * 变得没法推理（同一个数字算两次），玩家会以为这游戏讲不通。
 * 所以非法输入一律先拒掉并说明原因，不进历史。
 */
class GuessNumber(val digits: Int, seed: Int) {

    companion object {
        /** 最多记多少条猜测历史（再多界面放不下）。 */
        const val MAX_HISTORY = 12
    }

    /** 谜底。 */
    val secret = IntArray(digits)

    var seed: Int = seed
        private set

    /** 猜过的记录。 */
    val guesses = ArrayList<Guess>()

    var solved = false
        private set

    /** 一步 A/B。 */
    data class Guess(val text: String, val a: Int, val b: Int)

    /** 输入是否合法；不合法时给出原因。 */
    sealed class Check {
        object Ok : Check()
        data class Bad(val reason: String) : Check()
    }

    init {
        require(digits in 3..5) { "位数只能是 3、4、5" }
        build(seed)
    }

    private fun build(sd: Int) {
        val pool = (0..9).toMutableList()
        var st = (sd.toLong() and 0x7FFFFFFFL) or 1L
        fun next(k: Int): Int {
            st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
            return ((st / 65536L).toInt() % k + k) % k
        }
        for (i in 0 until digits) {
            // 首位不允许是 0，否则「0123」读起来像三位数
            val from = if (i == 0) 1 else 0
            val j = from + next(pool.size - from)
            val v = pool.removeAt(j)
            secret[i] = v
        }
        guesses.clear()
        solved = false
    }

    /** 当前这局用了多少次（猜中那次也算）。 */
    fun attempts(): Int = guesses.size

    fun check(input: String): Check {
        val t = input.trim()
        if (t.length != digits) return Check.Bad("要猜 $digits 位数字")
        if (t.any { it !in '0'..'9' }) return Check.Bad("只能填数字")
        if (t[0] == '0') return Check.Bad("首位不能是 0")
        if (t.toSet().size != digits) return Check.Bad("各位数字不能重复")
        return Check.Ok
    }

    /**
     * 提交一次猜测。输入不合法返回 null（调用方负责提示原因）。
     */
    fun submit(input: String): Guess? {
        if (solved) return null
        if (check(input) !is Check.Ok) return null
        val t = input.trim()
        var a = 0
        var b = 0
        for (i in 0 until digits) {
            val d = t[i] - '0'
            if (d == secret[i]) {
                a++
            } else if (secret.contains(d)) {
                b++
            }
        }
        val g = Guess(t, a, b)
        guesses.add(g)
        if (guesses.size > MAX_HISTORY) guesses.removeAt(0)
        if (a == digits) solved = true
        return g
    }

    /** 提示：返回一个还没用过的数字（帮助玩家缩小范围）。 */
    fun hintDigit(): Int {
        val used = HashSet<Int>()
        for (g in guesses) for (ch in g.text) used.add(ch - '0')
        for (d in 0 until 10) if (d !in used) return d
        return secret[0]
    }

    // ---------- 存档 ----------

    /** `seed|digits|solved|每条猜测(文本,A,B 用;和,分隔)` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(digits).append('|').append(if (solved) 1 else 0).append('|')
        sb.append(guesses.joinToString(";") { "${it.text},${it.a},${it.b}" })
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 4) return false
        val sd = p[0].toIntOrNull() ?: return false
        if (p[1].toIntOrNull() != digits) return false
        val sv = p[2].toIntOrNull() ?: return false
        if (sv !in 0..1) return false

        seed = sd
        build(sd)
        if (p[3].isNotEmpty()) {
            for (part in p[3].split(';')) {
                val f = part.split(',')
                if (f.size != 3) return false
                val text = f[0]
                val a = f[1].toIntOrNull() ?: return false
                val b = f[2].toIntOrNull() ?: return false
                if (check(text) !is Check.Ok) return false
                if (a !in 0..digits || b !in 0..digits) return false
                guesses.add(Guess(text, a, b))
            }
        }
        solved = sv == 1
        return true
    }
}
