package com.qr2017.game.maze

import kotlin.random.Random

/**
 * 走迷宫的规则层。纯 Kotlin，不碰 Android。
 *
 * 格子是 `size × size`，**每格记四面墙**，墙存在就过不去。
 *
 * ## 生成方式：递归回溯（DFS 挖通）
 *
 * 从起点开始，随机挑一个没访问过的邻格，拆掉中间的墙走过去，走到死路就回溯。
 * 这样挖出来的是**一棵生成树** —— 任意两格之间恰有一条通路，
 * 所以迷宫必然可解，而且不会出现"绕一圈回到原地"的环。
 *
 * 这和推箱子/关灯是同一个原则：**先保证有解，再谈难度**。
 * 随机撒墙的迷宫有一半是走不通的。
 */
class Maze(
    val size: Int = 12,
    private val rng: Random = Random.Default
) {

    companion object {
        /** 墙的四个方向，按「上右下左」顺时针。 */
        const val N = 0
        const val E = 1
        const val S = 2
        const val W = 3

        private val DR = intArrayOf(-1, 0, 1, 0)
        private val DC = intArrayOf(0, 1, 0, -1)
    }

    init {
        require(size in 6..30) { "迷宫边长 $size 不在 6~30 之间" }
    }

    /**
     * 每格 4 个 bit 表示四面墙，1 = 有墙。
     * `walls[r * size + c]`。
     */
    val walls = IntArray(size * size) { 0b1111 }

    var startR = 0
        private set
    var startC = 0
        private set
    var endR = size - 1
        private set
    var endC = size - 1
        private set

    /** 玩家位置。 */
    var playerR = 0
        private set
    var playerC = 0
        private set

    var steps = 0
        private set

    /** 走过的格子，用来画足迹 —— 没有足迹的话回不了头也看不出来。 */
    val visited = BooleanArray(size * size)

    init {
        generate()
    }

    fun at(i: Int, dir: Int): Boolean = (walls[i] shr dir) and 1 == 1

    private fun setWall(i: Int, dir: Int, on: Boolean) {
        walls[i] = if (on) walls[i] or (1 shl dir) else walls[i] and (1 shl dir).inv()
    }

    /** 拆掉 a 与 b 之间的墙（两个方向都要拆）。 */
    private fun carve(ar: Int, ac: Int, br: Int, bc: Int) {
        val dir = when {
            br == ar - 1 -> N
            br == ar + 1 -> S
            bc == ac + 1 -> E
            else -> W
        }
        val a = ar * size + ac
        val b = br * size + bc
        setWall(a, dir, false)
        setWall(b, (dir + 2) % 4, false)
    }

    /** 用递归回溯挖迷宫。递归深度最大 size²，12×12 = 144 层，栈够。 */
    fun generate() {
        walls.fill(0b1111)
        val seen = BooleanArray(size * size)
        // 显式栈，避免 size 调到 30 时 900 层递归
        val stack = ArrayList<Int>(size * size)

        startR = 0
        startC = 0
        endR = size - 1
        endC = size - 1

        val start = 0
        seen[start] = true
        stack.add(start)

        while (stack.isNotEmpty()) {
            val cur = stack.last()
            val r = cur / size
            val c = cur % size

            // 收集所有没访问过的邻居
            val cand = ArrayList<Int>(4)
            for (d in 0 until 4) {
                val nr = r + DR[d]
                val nc = c + DC[d]
                if (nr !in 0 until size || nc !in 0 until size) continue
                if (!seen[nr * size + nc]) cand.add(nr * size + nc)
            }

            if (cand.isEmpty()) {
                stack.removeAt(stack.size - 1)
            } else {
                val next = cand[rng.nextInt(cand.size)]
                carve(r, c, next / size, next % size)
                seen[next] = true
                stack.add(next)
            }
        }

        resetPlayer()
    }

    fun resetPlayer() {
        playerR = startR
        playerC = startC
        steps = 0
        visited.fill(false)
        visited[playerR * size + playerC] = true
    }

    val atEnd: Boolean get() = playerR == endR && playerC == endC

    /** 往某方向走一步。有墙/越界返回 false。 */
    fun move(dir: Int): Boolean {
        val i = playerR * size + playerC
        if (at(i, dir)) return false
        val nr = playerR + DR[dir]
        val nc = playerC + DC[dir]
        if (nr !in 0 until size || nc !in 0 until size) return false
        playerR = nr
        playerC = nc
        steps++
        visited[nr * size + nc] = true
        return true
    }

    /**
     * 从玩家位置到终点的最短路径长度（BFS）。
     *
     * 两用：① 界面显示"还差几步"，比单纯给个计时更有方向感；
     * ② 测试验证迷宫可解 —— 生成树必然连通，但代码改坏了得有人抓。
     */
    fun shortestPath(): Int {
        if (atEnd) return 0
        val dist = IntArray(size * size) { -1 }
        val q = ArrayDeque<Int>()
        val s = playerR * size + playerC
        dist[s] = 0
        q.add(s)
        while (q.isNotEmpty()) {
            val cur = q.removeFirst()
            val r = cur / size
            val c = cur % size
            for (d in 0 until 4) {
                if (at(cur, d)) continue
                val nr = r + DR[d]
                val nc = c + DC[d]
                if (nr !in 0 until size || nc !in 0 until size) continue
                val n = nr * size + nc
                if (dist[n] >= 0) continue
                dist[n] = dist[cur] + 1
                if (nr == endR && nc == endC) return dist[n]
                q.add(n)
            }
        }
        return -1
    }

    /** 整张迷宫任意两格都连通吗。测试用。 */
    fun fullyConnected(): Boolean {
        val seen = BooleanArray(size * size)
        val q = ArrayDeque<Int>()
        q.add(0)
        seen[0] = true
        var n = 1
        while (q.isNotEmpty()) {
            val cur = q.removeFirst()
            val r = cur / size
            val c = cur % size
            for (d in 0 until 4) {
                if (at(cur, d)) continue
                val nr = r + DR[d]
                val nc = c + DC[d]
                if (nr !in 0 until size || nc !in 0 until size) continue
                val k = nr * size + nc
                if (seen[k]) continue
                seen[k] = true
                n++
                q.add(k)
            }
        }
        return n == size * size
    }

    // ---------- 存档 ----------

    /** `size|steps|pr|pc|墙串(每格两位十六进制)` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(steps).append('|')
        sb.append(playerR).append('|').append(playerC).append('|')
        for (w in walls) sb.append(w.toString(16))
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        if (p[0].toIntOrNull() != size) return false
        val st = p[1].toIntOrNull() ?: return false
        val pr = p[2].toIntOrNull() ?: return false
        val pc = p[3].toIntOrNull() ?: return false
        if (st < 0) return false
        if (pr !in 0 until size || pc !in 0 until size) return false

        val ws = p[4]
        if (ws.length != size * size) return false
        val parsed = IntArray(size * size)
        for ((i, ch) in ws.withIndex()) {
            val v = ch.digitToIntOrNull(16) ?: return false
            // 只有低 4 位有意义，高过 4 的说明档坏了
            if (v > 0b1111) return false
            parsed[i] = v
        }
        // 墙必须对称：A 说东边没墙，B 就得说西边没墙。不对称的档会让人卡在墙里
        for (r in 0 until size) {
            for (c in 0 until size) {
                val i = r * size + c
                // 上邻
                if (r > 0) {
                    val up = (r - 1) * size + c
                    if (((parsed[i] shr N) and 1) != ((parsed[up] shr S) and 1)) return false
                }
                // 左邻
                if (c > 0) {
                    val lf = r * size + c - 1
                    if (((parsed[i] shr W) and 1) != ((parsed[lf] shr E) and 1)) return false
                }
            }
        }
        // 外圈必须有墙，否则玩家能走出边界
        for (c in 0 until size) {
            if (!at(parsed, 0 * size + c, N)) return false
            if (!at(parsed, (size - 1) * size + c, S)) return false
        }
        for (r in 0 until size) {
            if (!at(parsed, r * size + 0, W)) return false
            if (!at(parsed, r * size + size - 1, E)) return false
        }

        parsed.copyInto(walls)
        steps = st
        playerR = pr
        playerC = pc
        visited.fill(false)
        visited[pr * size + pc] = true
        return true
    }

    private fun at(arr: IntArray, i: Int, dir: Int) = (arr[i] shr dir) and 1 == 1
}
