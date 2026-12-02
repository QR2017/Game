package com.qr2017.game.solitaire

import kotlin.math.abs

/**
 * 独立钻石（Peg Solitaire）规则层。纯 Kotlin，不碰 Android。
 *
 * 33 孔英文十字盘：7×7 方格去掉四角各 2×2 的 16 格，剩 33 孔。
 * 开局只有**正中心**是空的，其余 32 孔都有子。
 *
 * 一条规则：一枚子跳过**相邻**的一枚，落到另一侧的空孔里，被跳过的那枚被吃掉。
 * 只能横竖跳，不能斜跳。
 *
 * ## 为什么成绩记「用时」而不是「步数」
 *
 * 33 孔从 32 枚吃到 1 枚，每步**必然**只吃掉一枚 —— 所以任何一次成功都是
 * 恰好 31 步。步数是常量，拿它排名没有意义。
 * 能区分的只有用时，以及有没有做到「完美」（最后那枚停在正中心）。
 *
 * ## 这个游戏不需要「随机生成」
 *
 * 经典 33 孔开局是固定的、且已知可解（几百年前就被人解出来了），
 * 不需要像数织/数桥那样每次验证。所以只有一局、一个榜。
 */
class PegSolitaire {

    companion object {
        const val SIZE = 7

        /** 正中心的孔位下标。 */
        const val CENTER = 3 * SIZE + 3

        /**
         * 33 个孔位。7×7 方格，四角各挖掉 2×2。
         *
         * 判据写成 `r in 2..4 || c in 2..4`：中间三行整行保留、中间三列整列保留，
         * 两者并起来正好是十字，角上那 16 格自然被排除。
         */
        val HOLES: BooleanArray = BooleanArray(SIZE * SIZE) { i ->
            val r = i / SIZE
            val c = i % SIZE
            r in 2..4 || c in 2..4
        }

        /** 孔的总数，测试用来钉住「盘面没画错」。 */
        val HOLE_COUNT: Int = HOLES.count { it }

        /** 四个方向：上 下 左 右。跳两格。 */
        private val DR = intArrayOf(-1, 1, 0, 0)
        private val DC = intArrayOf(0, 0, -1, 1)
    }

    /** true = 这一孔有子。按行展开。 */
    val pegs = BooleanArray(SIZE * SIZE)

    var moves = 0
        private set

    /** 上一步的起点/终点，界面画高亮用。-1 表示还没有。 */
    var lastFrom = -1
        private set
    var lastTo = -1
        private set

    /** 走法栈，只存 `from * 100 + to`。悔棋用。 */
    private val history = ArrayList<Int>()

    init {
        reset()
    }

    /** 回到经典开局：中心空，其余全满。 */
    fun reset() {
        for (i in pegs.indices) pegs[i] = HOLES[i]
        pegs[CENTER] = false
        moves = 0
        lastFrom = -1
        lastTo = -1
        history.clear()
    }

    fun isHole(idx: Int): Boolean = idx in HOLES.indices && HOLES[idx]

    fun at(idx: Int): Boolean = idx in pegs.indices && pegs[idx]

    /** 还剩几枚。 */
    fun pegsLeft(): Int = pegs.count { it }

    fun isSolved(): Boolean = pegsLeft() == 1

    /** 完美：只剩一枚，且正好在正中心。 */
    fun isPerfect(): Boolean = isSolved() && pegs[CENTER]

    /**
     * `from` 上的子能不能跳到 `to`。
     *
     * 四个条件缺一不可：两点都是孔、起点有子、终点是空孔、中间那格有子。
     * **中间那格必须是子**——这是「跳过」的字面含义，
     * 少了这条就能空跳，一局 31 步的定数立刻不成立。
     */
    fun canMove(from: Int, to: Int): Boolean {
        if (!isHole(from) || !isHole(to)) return false
        if (!pegs[from] || pegs[to]) return false

        val fr = from / SIZE
        val fc = from % SIZE
        val tr = to / SIZE
        val tc = to % SIZE
        val dr = tr - fr
        val dc = tc - fc

        // 必须同行或同列，且正好隔两格
        if (dr != 0 && dc != 0) return false
        if (abs(dr) + abs(dc) != 2) return false

        val mid = ((fr + tr) / 2) * SIZE + (fc + tc) / 2
        return isHole(mid) && pegs[mid]
    }

    /** `from` 这枚子能跳到的所有位置。 */
    fun targetsFrom(from: Int): List<Int> {
        if (!isHole(from) || !pegs[from]) return emptyList()
        val out = ArrayList<Int>(4)
        val fr = from / SIZE
        val fc = from % SIZE
        for (d in 0 until 4) {
            val tr = fr + DR[d] * 2
            val tc = fc + DC[d] * 2
            if (tr !in 0 until SIZE || tc !in 0 until SIZE) continue
            val to = tr * SIZE + tc
            if (canMove(from, to)) out.add(to)
        }
        return out
    }

    /** 走一步。非法返回 false，状态不变。 */
    fun move(from: Int, to: Int): Boolean {
        if (!canMove(from, to)) return false
        val fr = from / SIZE
        val fc = from % SIZE
        val tr = to / SIZE
        val tc = to % SIZE
        val mid = ((fr + tr) / 2) * SIZE + (fc + tc) / 2

        pegs[from] = false
        pegs[mid] = false
        pegs[to] = true
        moves++
        lastFrom = from
        lastTo = to
        history.add(from * 100 + to)
        return true
    }

    /** 悔一步。没有可悔的返回 false。 */
    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val code = history.removeAt(history.size - 1)
        val from = code / 100
        val to = code % 100
        val fr = from / SIZE
        val fc = from % SIZE
        val tr = to / SIZE
        val tc = to % SIZE
        val mid = ((fr + tr) / 2) * SIZE + (fc + tc) / 2

        pegs[to] = false
        pegs[mid] = true
        pegs[from] = true
        moves--
        lastFrom = if (history.isEmpty()) -1 else history[history.size - 1] / 100
        lastTo = if (history.isEmpty()) -1 else history[history.size - 1] % 100
        return true
    }

    /** 还有没有合法的走法。没有就说明这局走死了。 */
    fun hasMove(): Boolean {
        for (i in pegs.indices) {
            if (!pegs[i]) continue
            if (targetsFrom(i).isNotEmpty()) return true
        }
        return false
    }

    // ---------- 存档 ----------

    /** `步数|33 位 0/1` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(moves).append('|')
        for (v in pegs) sb.append(if (v) '1' else '0')
        return sb.toString()
    }

    /**
     * 读档。
     *
     * 校验写得比别处松一点：只检查长度和字符，**不检查「这个局面是不是真能走到」**。
     * 存档是自己写的，不是外部输入；真出现非法局面，`hasMove()` 会立刻暴露。
     */
    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 2) return false
        val m = p[0].toIntOrNull() ?: return false
        if (m < 0) return false
        val bits = p[1]
        if (bits.length != SIZE * SIZE) return false

        val parsed = BooleanArray(SIZE * SIZE)
        for ((i, ch) in bits.withIndex()) {
            parsed[i] = when (ch) {
                '1' -> true
                '0' -> false
                else -> return false
            }
        }
        parsed.copyInto(pegs)
        moves = m
        // 存档不保留走法栈：悔棋只能在本次会话内用。
        // 跨会话悔棋会把「用了几步」和「盘面」对不上，不如不给。
        history.clear()
        lastFrom = -1
        lastTo = -1
        return true
    }
}
