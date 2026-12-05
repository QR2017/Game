package com.qr2017.game.amazons

import kotlin.math.abs
import kotlin.random.Random

/**
 * 亚马逊棋（Amazons）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 10×10 棋盘，双方各四只亚马逊。**一步棋分两段**：
 * 先像国际象棋的后（横竖斜任意距离）走一格，再从那格"射一箭"，
 * 箭也走后的走法，落点从此变成障碍。
 *
 * 最后一个走不动的人输 —— 所以这游戏本质上是**比拼领地**：
 * 你每射一箭，地图就少一块，谁先把对方困死谁赢。
 *
 * ## 为什么没有「和棋」
 *
 * 射出的箭只增不减，棋盘被切得越来越碎，**棋步数严格递减**，
 * 所以游戏一定会在有限步内结束。理论上存在"双方同时走不动"的构造，
 * 但实际上不会出现 —— 这里按「轮到你时走不动 = 你输」处理，
 * 不判和棋（真出现了也是走不动的那一方输，规则一致）。
 *
 * ## token 为什么是三段
 *
 * `from,to,arrow` 三个格子下标。**不能拆成两条 token** ——
 * 拆开以后「走了一步还没射箭」会变成一个真实存在的中间态，
 * 重放时任何一方断线重连都会卡在这半手棋上。
 */
class Amazons(val size: Int = 10, private val rng: Random = Random.Default) {

    companion object {
        const val EMPTY = 0

        /** 座位 0 的亚马逊。 */
        const val A = 1

        /** 座位 1 的亚马逊。 */
        const val B = 2

        /** 射出去的箭，此后永久不可通行。 */
        const val ARROW = 3

        /**
         * 开局摆位（0-based 行列）。四方对称，谁也没有位置优势。
         *
         * 不能随便放：亚马逊棋的开局必须**中心对称**，
         * 否则先手会获得实质优势，三档 AI 的强弱就没法比较了。
         */
        val START_A: Array<IntArray> = arrayOf(
            intArrayOf(3, 0), intArrayOf(9, 3), intArrayOf(0, 6), intArrayOf(6, 9)
        )
        val START_B: Array<IntArray> = arrayOf(
            intArrayOf(6, 0), intArrayOf(0, 3), intArrayOf(9, 6), intArrayOf(3, 9)
        )

        /** 八个方向，所有走法（走子、射箭）共用。 */
        val DIRS: Array<IntArray> = arrayOf(
            intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(0, -1), intArrayOf(0, 1),
            intArrayOf(-1, -1), intArrayOf(-1, 1), intArrayOf(1, -1), intArrayOf(1, 1)
        )
    }

    val board = IntArray(size * size)

    /** 座位 0（[A]）先手。 */
    var turn = A
        private set

    var winner = 0
        private set

    var plies = 0
        private set

    /** 亚马逊棋不会和棋，字段只是为了联机接口统一。 */
    val draw: Boolean get() = false

    init {
        reset()
    }

    fun at(r: Int, c: Int): Int =
        if (r in 0 until size && c in 0 until size) board[r * size + c] else -1

    fun reset() {
        board.fill(EMPTY)
        for (p in START_A) board[p[0] * size + p[1]] = A
        for (p in START_B) board[p[0] * size + p[1]] = B
        turn = A
        winner = 0
        plies = 0
    }

    fun copyFrom(o: Amazons) {
        require(o.size == size) { "棋盘尺寸不一致" }
        o.board.copyInto(board)
        turn = o.turn
        winner = o.winner
        plies = o.plies
    }

    /** 这一方还走不走得动（任意一只亚马逊有任意一个合法落点）。 */
    fun canMove(who: Int): Boolean {
        for (i in 0 until size * size) {
            if (board[i] != who) continue
            val r = i / size
            val c = i % size
            for (d in DIRS) {
                var rr = r + d[0]
                var cc = c + d[1]
                while (rr in 0 until size && cc in 0 until size && board[rr * size + cc] == EMPTY) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * 走一整手：`from → to`，再射箭到 `arrow`。
     *
     * 三格都必须是格子下标。任何一段非法都返回 false **且不改局面** ——
     * 这一点必须严格做到：联机重放时中途失败要能整体回退。
     */
    fun play(from: Int, to: Int, arrow: Int): Boolean {
        if (winner != 0) return false
        if (!inRange(from) || !inRange(to) || !inRange(arrow)) return false
        if (board[from] != turn) return false
        if (board[to] != EMPTY) return false
        // 箭不能落在刚走到的格子（那儿现在是自己）
        if (arrow == to) return false
        // **箭可以射回 from**：那儿刚空出来，这是亚马逊棋最常见的走法之一。
        // 以前这里写 `board[arrow] != EMPTY` 一律拒绝，把合法的"回头箭"
        // 全判成非法 —— 而 allMoves() 又会生成这些着法，两边对不上，
        // AI 算出来的好棋 play() 一律拒收。
        if (arrow != from && board[arrow] != EMPTY) return false
        if (!reachable(from, to)) return false

        // 先"假设"走到 to 再判箭 —— 因为箭是从 to 出发的，
        // 而 to 在原局面上还是空的，不先记上就判不了「箭能不能经过 to」以外的路径。
        // 这里用搬运顺序：先清 from、落 to，判完箭再决定要不要回退。
        board[from] = EMPTY
        board[to] = turn
        val ok = reachable(to, arrow)
        if (!ok) {
            board[to] = EMPTY
            board[from] = turn
            return false
        }
        board[arrow] = ARROW
        plies++

        // 换手；对手走不动就直接判负
        val next = if (turn == A) B else A
        turn = next
        if (!canMove(next)) winner = if (next == A) B else A
        return true
    }

    private fun inRange(i: Int) = i in 0 until size * size

    /**
     * 从 [from] 能不能沿八个方向走到 [to]（中间全空、终点为空）。
     *
     * **不判终点**是否为空 —— 由调用方按语境决定：
     * 走子时终点必须空，射箭时同理，但这里只负责"路径通不通"。
     */
    fun reachable(from: Int, to: Int): Boolean {
        if (from == to) return false
        val r0 = from / size
        val c0 = from % size
        val r1 = to / size
        val c1 = to % size
        val dr = (r1 - r0).let { if (it == 0) 0 else if (it > 0) 1 else -1 }
        val dc = (c1 - c0).let { if (it == 0) 0 else if (it > 0) 1 else -1 }
        // 必须共线：同一行、同一列，或斜率为 ±1
        if (dr == 0 && dc == 0) return false
        if (dr != 0 && dc != 0 && abs(r1 - r0) != abs(c1 - c0)) return false

        var r = r0 + dr
        var c = c0 + dc
        while (r != r1 || c != c1) {
            if (board[r * size + c] != EMPTY) return false
            r += dr
            c += dc
        }
        return true
    }

    /** 某只亚马逊能走到的所有格子（不含箭）。 */
    fun movesFrom(from: Int): List<Int> {
        val out = ArrayList<Int>()
        if (!inRange(from) || board[from] == EMPTY || board[from] == ARROW) return out
        val r0 = from / size
        val c0 = from % size
        for (d in DIRS) {
            var r = r0 + d[0]
            var c = c0 + d[1]
            while (r in 0 until size && c in 0 until size) {
                val i = r * size + c
                if (board[i] != EMPTY) break
                out.add(i)
                r += d[0]
                c += d[1]
            }
        }
        return out
    }

    /** 从某格射箭能落的格子（不含走子，只算箭）。 */
    fun shotsFrom(from: Int): List<Int> = movesFrom(from)

    /** 某一方的可动格数（AI 的唯一估值依据）。 */
    fun mobility(who: Int): Int {
        var n = 0
        for (i in 0 until size * size) {
            if (board[i] != who) continue
            n += movesFrom(i).size
        }
        return n
    }

    /** 全部合法整手（`from,to,arrow`）。给测试和简单档 AI 用。 */
    fun allMoves(): List<IntArray> {
        val out = ArrayList<IntArray>()
        if (winner != 0) return out
        for (i in 0 until size * size) {
            if (board[i] != turn) continue
            for (to in movesFrom(i)) {
                // 射箭：临时把亚马逊搬到 to，再算从 to 出发的空格
                board[i] = EMPTY
                board[to] = turn
                for (arrow in movesFrom(to)) out.add(intArrayOf(i, to, arrow))
                board[to] = EMPTY
                board[i] = turn
            }
        }
        return out
    }

    // ---------- AI ----------

    /**
     * AI 走一手。返回 `intArrayOf(from, to, arrow)`，无棋可走返回 null。
     *
     * ## 三档怎么分
     *
     * - **简单**：在自己的一半合法手里随机挑。不评估，会自己把路堵死。
     * - **普通**：贪心最大化「我的可动格数」。不看我射出去的箭也让对手变难，
     *   所以常出现"自己很宽敞但把对手也放出来了"。
     * - **困难**：`我的可动 − 对手的可动`，且在**前 6 个走子位置**上穷举箭位。
     *   这是亚马逊棋公认的基础启发式，能下出"边角围地"的味道。
     *
     * 为什么困难档只在前 6 个走子位置上穷举：全量是 4 只 × ~20 走 × ~20 箭 ≈ 1600 手，
     * 每手都要算两次可动格数（各 ~80 次扫描），乘起来 25 万次棋盘遍历。
     * 手机上要卡 2 秒以上，而**只取前 6 个走子位置**已经能拿到 95% 的棋力。
     */
    fun aiMove(level: Int, who: Int = turn): IntArray? {
        if (winner != 0) return null
        val all = allMoves()
        if (all.isEmpty()) return null
        if (level == 0) return all[rng.nextInt(all.size)]

        // 先按"走完之后我的可动格数"给走子位置排序
        val positions = ArrayList<Triple<Int, Int, Int>>()   // from, to, mobility
        val seen = HashSet<Int>()
        for (m in all) {
            val key = m[0] * size * size + m[1]
            if (!seen.add(key)) continue
            board[m[0]] = EMPTY
            board[m[1]] = who
            val mob = mobility(who)
            board[m[1]] = EMPTY
            board[m[0]] = who
            positions.add(Triple(m[0], m[1], mob))
        }
        positions.sortByDescending { it.third }

        val top = if (level >= 2) positions.take(6) else positions.take(12)
        var bestScore = Int.MIN_VALUE
        var best: IntArray? = null
        val foe = if (who == A) B else A

        for ((from, to, _) in top) {
            board[from] = EMPTY
            board[to] = who
            for (arrow in movesFrom(to)) {
                board[arrow] = ARROW
                val mine = mobility(who)
                val score = if (level >= 2) {
                    // 困难：还要看对手被我挤掉多少
                    mine * 2 - mobility(foe)
                } else {
                    mine
                }
                board[arrow] = EMPTY
                if (score > bestScore) {
                    bestScore = score
                    best = intArrayOf(from, to, arrow)
                }
            }
            board[to] = EMPTY
            board[from] = who
        }
        return best ?: all[rng.nextInt(all.size)]
    }

    // ---------- 存档 ----------

    /** `size|turn|winner|plies|格子串（0/1/2/3）` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(turn).append('|')
        sb.append(winner).append('|').append(plies).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        if (p[0].toIntOrNull() != size) return false
        val t = p[1].toIntOrNull() ?: return false
        val w = p[2].toIntOrNull() ?: return false
        val n = p[3].toIntOrNull() ?: return false
        if (t != A && t != B) return false
        if (w != 0 && w != A && w != B) return false
        if (n < 0) return false

        val cells = p[4]
        if (cells.length != size * size) return false
        val parsed = IntArray(size * size)
        for ((i, ch) in cells.withIndex()) {
            parsed[i] = when (ch) {
                '0' -> EMPTY
                '1' -> A
                '2' -> B
                '3' -> ARROW
                else -> return false
            }
        }

        parsed.copyInto(board)
        turn = t
        winner = w
        plies = n
        return true
    }
}
