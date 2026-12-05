package com.qr2017.game.hex

import kotlin.random.Random

/**
 * Hex（六角棋）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 11×11 菱形棋盘。**先手（座位 0）要把上下两条边连起来，后手（1）连左右两条边。**
 *
 * ## 为什么这游戏永远分得出胜负
 *
 * 六角棋有个数学结论（Hex 定理）：**棋盘填满时，必然恰好一方连通**，
 * 不存在和棋，也不存在"两边都连上"。所以本类里没有 draw 字段 ——
 * 不是懒得写，是这个状态在规则上不可能出现。
 *
 * 代价是：**棋盘填满前也可能已经分出胜负**，所以每次落子都要判连通。
 *
 * ## 邻接为什么是六个方向
 *
 * 六边形格子平铺时，每个格子有六个邻居。用 (r,c) 菱形坐标表示，
 * 邻居是 `(r,c±1)`、`(r±1,c)`、`(r-1,c+1)`、`(r+1,c-1)`。
 * 这一组**不是**八邻域减去两角就能凑出来的，写错一个方向就会出现
 * 「明明连上了却判没连上」—— 所以六个方向在这里写死成常量。
 */
class Hex(val size: Int = 11, private val rng: Random = Random.Default) {

    companion object {
        const val EMPTY = 0

        /** 先手：连接上下（r 方向）。 */
        const val SOUTH = 1

        /** 后手：连接左右（c 方向）。 */
        const val EAST = 2

        /**
         * 六个邻居方向。
         *
         * 必须六个都给全：`(a,b)` 与 `(b,a)` 不是一回事 ——
         * 菱形坐标里 `(r-1,c+1)` 是"左上"，`(r+1,c-1)` 是"右下"，
         * 少一个方向就会在某个角上判不出连通。
         */
        val DIRS: Array<IntArray> = arrayOf(
            intArrayOf(-1, 0), intArrayOf(1, 0),
            intArrayOf(0, -1), intArrayOf(0, 1),
            intArrayOf(-1, 1), intArrayOf(1, -1)
        )
    }

    val board = IntArray(size * size)

    /** 先手是 [SOUTH]。 */
    var turn = SOUTH
        private set

    var winner = 0
        private set

    var moves = 0
        private set

    val isOver: Boolean get() = winner != 0

    /** 六角棋没有和棋，这个字段只是为了让联机接口统一。 */
    val draw: Boolean get() = false

    fun at(r: Int, c: Int): Int =
        if (r in 0 until size && c in 0 until size) board[r * size + c] else -1

    fun isEmpty(r: Int, c: Int): Boolean = at(r, c) == EMPTY

    fun reset() {
        board.fill(EMPTY)
        turn = SOUTH
        winner = 0
        moves = 0
    }

    fun copyFrom(o: Hex) {
        require(o.size == size) { "棋盘尺寸不一致" }
        o.board.copyInto(board)
        turn = o.turn
        winner = o.winner
        moves = o.moves
    }

    /** 落子。越界 / 占位 / 已结束都拒绝。 */
    fun place(r: Int, c: Int): Boolean {
        if (isOver) return false
        if (r !in 0 until size || c !in 0 until size) return false
        val i = r * size + c
        if (board[i] != EMPTY) return false

        board[i] = turn
        moves++
        if (connected(turn)) {
            winner = turn
            return true
        }
        turn = if (turn == SOUTH) EAST else SOUTH
        return true
    }

    fun remove(r: Int, c: Int) {
        if (r !in 0 until size || c !in 0 until size) return
        val i = r * size + c
        if (board[i] == EMPTY) return
        board[i] = EMPTY
        moves--
    }

    fun giveTurnBack() {
        turn = if (turn == SOUTH) EAST else SOUTH
    }

    /**
     * [who] 的一侧是否已经连到另一侧。
     *
     * 用 BFS 从自己的一条边出发 —— 不用并查集的原因：这里只需要判连通，
     * BFS 写起来短、也不用维护额外结构，121 格的开销可以忽略。
     */
    fun connected(who: Int): Boolean {
        val seen = BooleanArray(size * size)
        val q = IntArray(size * size)
        var head = 0
        var tail = 0

        // 起点：自己那一侧的边
        for (k in 0 until size) {
            val idx = if (who == SOUTH) k else k * size
            if (board[idx] == who && !seen[idx]) {
                seen[idx] = true
                q[tail++] = idx
            }
        }

        while (head < tail) {
            val i = q[head++]
            val r = i / size
            val c = i % size
            // 到达对侧即连通
            if (who == SOUTH && r == size - 1) return true
            if (who == EAST && c == size - 1) return true
            for (d in DIRS) {
                val rr = r + d[0]
                val cc = c + d[1]
                if (rr !in 0 until size || cc !in 0 until size) continue
                val j = rr * size + cc
                if (seen[j] || board[j] != who) continue
                seen[j] = true
                q[tail++] = j
            }
        }
        return false
    }

    // ---------- AI ----------

    /**
     * 六角棋的估值：**两边各自"还差几格连通"**。
     *
     * 这是六角棋最经典也最有效的启发式 —— 不需要搜索树：
     * 我落一子让「我的距离」减一、同时常常让「对手的距离」加一，
     * 差值直接就是这一手的价值。
     *
     * 用 0-1 BFS 算：走自己已经占的格子权重 0，走空格权重 1，
     * 对手的格子不可通行。得到的数就是"还要再落几颗才能通"。
     */
    private fun distance(who: Int): Int {
        val INF = 1_000
        val dist = IntArray(size * size) { INF }
        val dq = IntArray(size * size * 4)
        var head = size * size * 2
        var tail = head

        val foe = if (who == SOUTH) EAST else SOUTH
        for (k in 0 until size) {
            val idx = if (who == SOUTH) k else k * size
            if (board[idx] == foe) continue
            dist[idx] = 0
            dq[tail++] = idx
        }

        while (head < tail) {
            val i = dq[head++]
            val d = dist[i]
            val r = i / size
            val c = i % size
            for (dir in DIRS) {
                val rr = r + dir[0]
                val cc = c + dir[1]
                if (rr !in 0 until size || cc !in 0 until size) continue
                val j = rr * size + cc
                if (board[j] == foe) continue
                val w = if (board[j] == who) 0 else 1
                if (d + w < dist[j]) {
                    dist[j] = d + w
                    if (w == 0) {
                        // 权重 0 的边放队首，保证 0-1 BFS 正确
                        head--
                        dq[head] = j
                    } else {
                        dq[tail++] = j
                    }
                }
            }
        }

        var best = INF
        for (k in 0 until size) {
            val idx = if (who == SOUTH) (size - 1) * size + k else k * size + (size - 1)
            if (dist[idx] < best) best = dist[idx]
        }
        return best
    }

    /**
     * AI 落子。返回格子下标，无处可下返回 -1。
     *
     * @param level 0 简单 / 1 普通 / 2 困难
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        if (isOver) return -1
        val empties = ArrayList<Int>(size * size)
        for (i in 0 until size * size) if (board[i] == EMPTY) empties.add(i)
        if (empties.isEmpty()) return -1

        // 能一手连通就直接连通（三档都会，否则简单档赢得太假）
        for (i in empties) {
            board[i] = who
            val win = connected(who)
            board[i] = EMPTY
            if (win) return i
        }

        val foe = if (who == SOUTH) EAST else SOUTH
        if (level == 0) {
            // 简单：在已有棋子旁边随便挑一个
            val near = empties.filter { i -> hasNeighborStone(i) }
            val pool = if (near.isNotEmpty()) near else empties
            return pool[rng.nextInt(pool.size)]
        }

        // 普通/困难共用同一套估值，区别是困难档额外看「对手一步成杀」的区域
        val scored = ArrayList<Pair<Int, Int>>(empties.size)
        for (i in empties) {
            board[i] = who
            val myD = distance(who)
            val foeD = distance(foe)
            board[i] = EMPTY
            // 核心：把对手的距离推远、把自己的距离拉近
            var score = foeD * 3 - myD * 4
            if (level >= 2) {
                // 困难：额外看重「这一手是否让对手出现最短通路」
                board[i] = who
                if (distance(foe) <= 1) score += 50
                board[i] = EMPTY
            }
            scored.add(i to score + rng.nextInt(3))
        }
        scored.sortByDescending { it.second }
        return scored.first().first
    }

    private fun hasNeighborStone(i: Int): Boolean {
        val r = i / size
        val c = i % size
        for (d in DIRS) {
            if (at(r + d[0], c + d[1]) != EMPTY && at(r + d[0], c + d[1]) != -1) return true
        }
        return false
    }

    // ---------- 存档 ----------

    /** `size|turn|winner|moves|格子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(turn).append('|')
        sb.append(winner).append('|').append(moves).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        if (p[0].toIntOrNull() != size) return false
        val t = p[1].toIntOrNull() ?: return false
        val w = p[2].toIntOrNull() ?: return false
        val m = p[3].toIntOrNull() ?: return false
        if (t != SOUTH && t != EAST) return false
        if (w != 0 && w != SOUTH && w != EAST) return false
        if (m < 0 || m > size * size) return false

        val cells = p[4]
        if (cells.length != size * size) return false
        val parsed = IntArray(size * size)
        var n = 0
        for ((i, ch) in cells.withIndex()) {
            val v = when (ch) {
                '0' -> EMPTY
                '1' -> SOUTH
                '2' -> EAST
                else -> return false
            }
            parsed[i] = v
            if (v != EMPTY) n++
        }
        if (n != m) return false

        parsed.copyInto(board)
        turn = t
        winner = w
        moves = m
        return true
    }
}
