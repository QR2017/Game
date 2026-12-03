package com.qr2017.game.dots

import kotlin.random.Random

/**
 * 点格棋（Dots and Boxes）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * ## 棋盘
 *
 * `rows × cols` 个格子，对应 `(rows+1) × (cols+1)` 个点。
 * 玩家轮流在两个相邻点之间画一条线：
 * - **横线** 共 `(rows+1) * cols` 条，编号 `h[r][c]` → 下标 `r * cols + c`
 * - **竖线** 共 `rows * (cols+1)` 条，编号 `v[r][c]` → 下标 `r * (cols+1) + c`
 *
 * 画完一条线后，如果某个格子四条边都齐了，**这个格子归画线的人**，
 * 而且**必须继续画**（再走一步）。这是点格棋的精髓：
 * 一次吃格会连锁，所以「送对方吃」和「自己吃多少」都是战术。
 *
 * ## 胜负
 *
 * 格子全部归属后，**格数多者胜**，一样多是和棋。
 *
 * ## AI
 *
 * 三档：
 * - 简单：随机画一条能画的线。
 * - 普通：能立刻吃格就吃；否则挑「不会给对方送格」的线。
 * - 困难：在普通基础上再看一层 —— 如果无路可走（所有线都会送格），
 *   挑送得最少的那条。点格棋的残局是纯计算，深度 2 就够明显强于普通。
 */
class Dots(
    val rows: Int = 4,
    val cols: Int = 4,
    private val rng: Random = Random.Default
) {

    companion object {
        const val NONE = 0
        const val P1 = 1
        const val P2 = 2

        fun other(who: Int) = if (who == P1) P2 else P1
    }

    /** 横线是否已画。长度 `(rows+1) * cols`。 */
    val h = BooleanArray((rows + 1) * cols)

    /** 竖线是否已画。长度 `rows * (cols+1)`。 */
    val v = BooleanArray(rows * (cols + 1))

    /** 每个格子归谁。长度 `rows * cols`。 */
    val box = IntArray(rows * cols)

    var turn = P1
        private set

    /** 双方各吃了几格。 */
    var score1 = 0
        private set
    var score2 = 0
        private set

    /** 双方各画了几条线（成绩用）。 */
    var lines1 = 0
        private set
    var lines2 = 0
        private set

    var winner = 0
        private set

    /** 格子是否全部归属。 */
    val allTaken: Boolean get() = box.all { it != NONE }

    val isOver: Boolean get() = winner != 0

    fun hIndex(r: Int, c: Int) = r * cols + c
    fun vIndex(r: Int, c: Int) = r * (cols + 1) + c

    fun hAt(r: Int, c: Int): Boolean =
        r in 0..rows && c in 0 until cols && h[hIndex(r, c)]

    fun vAt(r: Int, c: Int): Boolean =
        r in 0 until rows && c in 0..cols && v[vIndex(r, c)]

    /** 某格四条边齐了没。 */
    fun boxComplete(r: Int, c: Int): Boolean =
        hAt(r, c) && hAt(r + 1, c) && vAt(r, c) && vAt(r, c + 1)

    fun reset() {
        h.fill(false)
        v.fill(false)
        box.fill(NONE)
        turn = P1
        score1 = 0
        score2 = 0
        lines1 = 0
        lines2 = 0
        winner = 0
    }

    // ---------- 画线 ----------

    /**
     * 画一条横线。返回**这一手吃掉的格数**，-1 表示非法。
     *
     * 吃格后不换手（继续画），只有没吃到才换手。
     */
    fun drawH(r: Int, c: Int): Int {
        if (isOver) return -1
        if (r !in 0..rows || c !in 0 until cols) return -1
        val i = hIndex(r, c)
        if (h[i]) return -1
        h[i] = true
        if (turn == P1) lines1++ else lines2++
        return afterDraw(r, c, isH = true)
    }

    /** 画一条竖线。语义同 [drawH]。 */
    fun drawV(r: Int, c: Int): Int {
        if (isOver) return -1
        if (r !in 0 until rows || c !in 0..cols) return -1
        val i = vIndex(r, c)
        if (v[i]) return -1
        v[i] = true
        if (turn == P1) lines1++ else lines2++
        return afterDraw(r, c, isH = false)
    }

    /**
     * 画完线后的结算：(r,c) 这条线会影响哪几个格子。
     *
     * 横线 r 上方是格子 (r-1,c)、下方是 (r,c)；
     * 竖线 c 左边是 (r,c-1)、右边是 (r,c)。
     */
    private fun afterDraw(r: Int, c: Int, isH: Boolean): Int {
        val affected = ArrayList<Pair<Int, Int>>(2)
        if (isH) {
            if (r - 1 >= 0) affected.add((r - 1) to c)
            if (r < rows) affected.add(r to c)
        } else {
            if (c - 1 >= 0) affected.add(r to (c - 1))
            if (c < cols) affected.add(r to c)
        }

        var gained = 0
        for ((br, bc) in affected) {
            if (box[br * cols + bc] != NONE) continue
            if (!boxComplete(br, bc)) continue
            box[br * cols + bc] = turn
            gained++
            if (turn == P1) score1++ else score2++
        }

        if (gained == 0) {
            turn = other(turn)
        }
        // 吃到格 → 不换手，继续画；全部归位则收尾
        if (allTaken) finish()
        return gained
    }

    private fun finish() {
        winner = when {
            score1 > score2 -> P1
            score2 > score1 -> P2
            else -> 0
        }
    }

    /** 还有没有线可画。 */
    fun hasMove(): Boolean = h.any { !it } || v.any { !it }

    /**
     * 所有合法着法：`intArrayOf(isH(1/0), r, c)`。
     */
    fun legalMoves(): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (r in 0..rows) for (c in 0 until cols) {
            if (!h[hIndex(r, c)]) out.add(intArrayOf(1, r, c))
        }
        for (r in 0 until rows) for (c in 0..cols) {
            if (!v[vIndex(r, c)]) out.add(intArrayOf(0, r, c))
        }
        return out
    }

    /**
     * 这一手能吃几格（不真正落子，只试算）。
     */
    fun gainOf(mv: IntArray): Int {
        val (isH, r, c) = mv
        val affected = ArrayList<Pair<Int, Int>>(2)
        if (isH == 1) {
            if (r - 1 >= 0) affected.add((r - 1) to c)
            if (r < rows) affected.add(r to c)
        } else {
            if (c - 1 >= 0) affected.add(r to (c - 1))
            if (c < cols) affected.add(r to c)
        }
        var n = 0
        for ((br, bc) in affected) {
            if (box[br * cols + bc] != NONE) continue
            // 假设这条线已画
            val ok = completesIf(br, bc, isH == 1, r, c)
            if (ok) n++
        }
        return n
    }

    /** 假设 (r,c) 这条线已画，(br,bc) 格是否齐了。 */
    private fun completesIf(br: Int, bc: Int, isH: Boolean, r: Int, c: Int): Boolean {
        fun hasH(rr: Int, cc: Int) = (isH && rr == r && cc == c) || hAt(rr, cc)
        fun hasV(rr: Int, cc: Int) = (!isH && rr == r && cc == c) || vAt(rr, cc)
        return hasH(br, bc) && hasH(br + 1, bc) && hasV(br, bc) && hasV(br, bc + 1)
    }

    /**
     * 这一手会不会给对方送格：画完后有任一格变成「只差一条边」，
     * 对方下一手就能吃掉它。
     */
    fun givesAway(mv: IntArray): Boolean {
        val (isH, r, c) = mv
        // 试画
        val hi = if (isH == 1) hIndex(r, c) else -1
        val vi = if (isH == 0) vIndex(r, c) else -1
        if (hi >= 0) h[hi] = true else v[vi] = true

        val affected = ArrayList<Pair<Int, Int>>(2)
        if (isH == 1) {
            if (r - 1 >= 0) affected.add((r - 1) to c)
            if (r < rows) affected.add(r to c)
        } else {
            if (c - 1 >= 0) affected.add(r to (c - 1))
            if (c < cols) affected.add(r to c)
        }
        var away = false
        for ((br, bc) in affected) {
            if (box[br * cols + bc] != NONE) continue
            if (boxComplete(br, bc)) continue
            // 差一条边 = 对方能吃
            if (edgesOf(br, bc) == 3) { away = true; break }
        }
        // 还原
        if (hi >= 0) h[hi] = false else v[vi] = false
        return away
    }

    /** 某格已画了几条边。 */
    private fun edgesOf(r: Int, c: Int): Int {
        var n = 0
        if (hAt(r, c)) n++
        if (hAt(r + 1, c)) n++
        if (vAt(r, c)) n++
        if (vAt(r, c + 1)) n++
        return n
    }

    // ---------- AI ----------

    /**
     * AI 着法。返回 `intArrayOf(isH, r, c)`，没得画返回 null。
     *
     * @param level 0 简单 / 1 普通 / 2 困难
     */
    fun aiMove(level: Int, who: Int = turn): IntArray? {
        if (isOver) return null
        val moves = legalMoves()
        if (moves.isEmpty()) return null
        if (level == 0) return moves[rng.nextInt(moves.size)]

        // 能吃就吃（多吃优先）。点格棋里吃格不换手，所以这一步永远是最优。
        val eating = moves.filter { gainOf(it) > 0 }
        if (eating.isNotEmpty()) {
            return eating.maxByOrNull { gainOf(it) }
        }

        // 吃不到：优先挑不送格的
        val safe = moves.filter { !givesAway(it) }
        if (safe.isNotEmpty()) {
            return safe[rng.nextInt(safe.size)]
        }

        // 全都要送格（残局）。困难档挑送得最少的；
        // 普通档就随便挑，简单档已经返回过了。
        if (level >= 2) {
            return moves.minByOrNull { sentCount(it) }
        }
        return moves[rng.nextInt(moves.size)]
    }

    /**
     * 试画这一手，数一共给对手留了多少个「差一边」的格子。
     *
     * 越小越好。这是「送得最少」的量化。
     */
    fun sentCount(mv: IntArray): Int {
        val (isH, r, c) = mv
        val hi = if (isH == 1) hIndex(r, c) else -1
        val vi = if (isH == 0) vIndex(r, c) else -1
        if (hi >= 0) h[hi] = true else v[vi] = true
        var n = 0
        for (br in 0 until rows) for (bc in 0 until cols) {
            if (box[br * cols + bc] != NONE) continue
            if (boxComplete(br, bc)) continue
            if (edgesOf(br, bc) == 3) n++
        }
        if (hi >= 0) h[hi] = false else v[vi] = false
        return n
    }

    // ---------- 存档 ----------

    /** `turn|s1|s2|l1|l2|winner|横线串|竖线串|格子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(score1).append('|').append(score2).append('|')
        sb.append(lines1).append('|').append(lines2).append('|').append(winner).append('|')
        for (b in h) sb.append(if (b) '1' else '0')
        sb.append('|')
        for (b in v) sb.append(if (b) '1' else '0')
        sb.append('|')
        for (b in box) sb.append(b)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 9) return false
        val t = p[0].toIntOrNull() ?: return false
        val s1 = p[1].toIntOrNull() ?: return false
        val s2 = p[2].toIntOrNull() ?: return false
        val l1 = p[3].toIntOrNull() ?: return false
        val l2 = p[4].toIntOrNull() ?: return false
        val w = p[5].toIntOrNull() ?: return false
        if (t != P1 && t != P2) return false
        if (w != 0 && w != P1 && w != P2) return false
        if (s1 < 0 || s2 < 0 || l1 < 0 || l2 < 0) return false

        if (p[6].length != h.size) return false
        if (p[7].length != v.size) return false
        if (p[8].length != box.size) return false

        val nh = BooleanArray(h.size)
        for ((i, ch) in p[6].withIndex()) nh[i] = when (ch) { '1' -> true; '0' -> false; else -> return false }
        val nv = BooleanArray(v.size)
        for ((i, ch) in p[7].withIndex()) nv[i] = when (ch) { '1' -> true; '0' -> false; else -> return false }
        val nb = IntArray(box.size)
        var c1 = 0; var c2 = 0
        for ((i, ch) in p[8].withIndex()) {
            nb[i] = when (ch) { '0' -> NONE; '1' -> P1; '2' -> P2; else -> return false }
            if (nb[i] == P1) c1++
            if (nb[i] == P2) c2++
        }
        if (c1 != s1 || c2 != s2) return false

        nh.copyInto(h); nv.copyInto(v); nb.copyInto(box)
        turn = t; score1 = s1; score2 = s2; lines1 = l1; lines2 = l2; winner = w
        return true
    }
}
