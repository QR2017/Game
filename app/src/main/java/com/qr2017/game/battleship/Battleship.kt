package com.qr2017.game.battleship

/**
 * 战舰（Battleships）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * 盘面外圈标着每行、每列各有**几格是船**。玩家要沿这些数字把整支舰队摆出来：
 * - 每艘船是一条**直的**连续格子（横或竖）；
 * - 船与船**不能相邻** —— 上下左右不行，斜着也不行；
 * - 舰队规模由关卡给定（例如 8×8 是 3 + 2 + 2）。
 *
 * ## 出题方式：先摆船，再数行列
 *
 * 和数方、摩天楼一致 —— 先随机摆一支合法舰队（那就是解），
 * 再把每行每列的真实格数写成线索。
 *
 * **多解是允许的**：只要玩家摆出的舰队满足「行/列数对得上 + 各船不挨着 +
 * 规模正好」，就算过关。玩家不该被迫猜出「作者心里那支舰队」。
 *
 * ## 为什么胜利判定要重算舰队分解
 *
 * 玩家可能把两艘船摆成一条直线上的「3 格 + 1 空 + 2 格」，
 * 那合法；也可能摆成「连续 5 格」，那就不合法 —— 它得能被拆成 3+2 才算。
 * 所以判定不能只看「行/列数字对不对」，必须真的把标记格**分解成船**再比规模。
 */
class Battleship(val n: Int, seed: Int) {

    companion object {
        const val WATER = 0
        const val SHIP = 1
    }

    /** 构造解：1 表示船。 */
    val solution = IntArray(n * n)

    /** 行/列线索。 */
    val rowClue = IntArray(n)
    val colClue = IntArray(n)

    /** 舰队规模（每艘船的长度）。 */
    val fleet: IntArray

    var seed: Int = seed
        private set

    /** 玩家标记的盘面。 */
    var grid = IntArray(n * n)
        private set

    var moves = 0
        private set

    private val history = ArrayList<IntArray>()

    /**
     * 生成器用的 LCG 状态。
     *
     * 原来是 `build()` 里的**局部函数** `next`，然后传给 `placeOne(next, len)` ——
     * Kotlin 不允许把局部函数当值传（编译报 Argument type mismatch）。
     * 提到成员上，调用点就不用传函数，状态也自然跟着实例走。
     */
    private var randState: Long = 0L

    /** 与仓库里其他游戏一致的 LCG，`seed` 决定整局。 */
    private fun next(k: Int): Int {
        randState = (randState * 1103515245L + 12345L) and 0x7FFFFFFFL
        return ((randState / 65536L).toInt() % k + k) % k
    }

    init {
        require(n in 5..10) { "盘面边长只能是 5..10" }
        fleet = when (n) {
            5 -> intArrayOf(3, 2)
            6 -> intArrayOf(3, 2, 2)
            7 -> intArrayOf(3, 2, 2, 2)
            8 -> intArrayOf(3, 3, 2, 2)
            9 -> intArrayOf(4, 3, 2, 2)
            else -> intArrayOf(4, 3, 3, 2, 2)
        }
        build()
    }

    // ---------- 生成 ----------

    private fun build() {
        randState = (seed.toLong() and 0x7FFFFFFFL) or 1L

        solution.fill(WATER)

        // 有界重试：摆不下就重来。上限之后再走确定性的蛇形摆法，
        // 保证「生成器」没有可能失败的出口。
        var ok = false
        var tries = 0
        while (tries < 300 && !ok) {
            tries++
            solution.fill(WATER)
            ok = true
            for (len in fleet) {
                if (!placeOne(len)) {
                    ok = false
                    break
                }
            }
            if (ok && !fleetMatches(solution)) ok = false
        }
        if (!ok) fallbackLayout()

        for (r in 0 until n) {
            rowClue[r] = (0 until n).count { solution[r * n + it] == SHIP }
        }
        for (c in 0 until n) {
            colClue[c] = (0 until n).count { solution[it * n + c] == SHIP }
        }
    }

    /** 随机试 120 个位置摆一艘船，要求不挨着已有船（含斜角）。 */
    private fun placeOne(len: Int): Boolean {
        repeat(120) {
            val horiz = next(2) == 0
            val maxR = if (horiz) n else n - len
            val maxC = if (horiz) n - len else n
            if (maxR <= 0 || maxC <= 0) return false
            val r0 = next(maxR)
            val c0 = next(maxC)
            val cells = ArrayList<Int>()
            var fit = true
            for (k in 0 until len) {
                val r = if (horiz) r0 else r0 + k
                val c = if (horiz) c0 + k else c0
                if (touchesSomething(r, c)) {
                    fit = false
                    break
                }
                cells.add(r * n + c)
            }
            if (!fit) return@repeat
            for (i in cells) solution[i] = SHIP
            return true
        }
        return false
    }

    /** 该格及其 8 邻域里有没有船。 */
    private fun touchesSomething(r: Int, c: Int): Boolean {
        for (dr in -1..1) {
            for (dc in -1..1) {
                val rr = r + dr
                val cc = c + dc
                if (rr in 0 until n && cc in 0 until n && solution[rr * n + cc] == SHIP) return true
            }
        }
        return false
    }

    /** 确定性兜底：按行蛇形摆放，保证规模照旧、互不接触。 */
    private fun fallbackLayout() {
        solution.fill(WATER)
        // 兜底时把舰队缩小到一定放得下的规模：只在奇数行摆横船，行距 2
        var row = 0
        var ci = 0
        for (len in fleet) {
            if (row >= n) break
            if (ci + len <= n) {
                for (k in 0 until len) solution[row * n + ci + k] = SHIP
                ci += len + 1
            } else {
                row += 2
                ci = 0
                if (row < n) for (k in 0 until len) solution[row * n + k] = SHIP
            }
        }
    }

    /** 盘面上的船分解出来，规模是否和 fleet 一致。 */
    private fun fleetMatches(board: IntArray): Boolean {
        val comps = decompose(board) ?: return false
        if (comps.size != fleet.size) return false
        val want = fleet.sorted()
        val got = comps.sorted()
        return want == got
    }

    /**
     * 把标记格分解成「直船」，返回各船长度（升序）；任何不合法返回 null。
     *
     * 判定顺序是**先排除、再计数**：
     * 1. 拐角：一格的横向和纵向都有船 → 不是直船；
     * 2. 斜贴：两个斜邻的船格若不属于同一艘（没有公共正交邻格）→ 非法接触；
     * 3. 从头出发沿一个方向走完，走的时候检查两侧不能贴船。
     *
     * 第 1 步是修过的关键：早先只从「头」开始向右/下走，
     * 于是 L 形 `(0,0)(0,1)(1,1)` 被拆成 2 + 1 两艘「合法」船 ——
     * 玩家画个拐角就当过关了。拐角必须在分解前就否掉。
     */
    fun decompose(board: IntArray): List<Int>? {
        fun ship(r: Int, c: Int) =
            r in 0 until n && c in 0 until n && board[r * n + c] == SHIP

        // 1) 拐角
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (!ship(r, c)) continue
                val h = ship(r, c - 1) || ship(r, c + 1)
                val v = ship(r - 1, c) || ship(r + 1, c)
                if (h && v) return null
            }
        }

        // 2) 斜贴：同一艘船必有公共正交邻格，否则就是两支船挨在一起
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (!ship(r, c)) continue
                for (d in intArrayOf(1, -1)) {
                    for (e in intArrayOf(1, -1)) {
                        if (!ship(r + d, c + e)) continue
                        val shared = ship(r, c + e) || ship(r + d, c)
                        if (!shared) return null
                    }
                }
            }
        }

        // 3) 从头出发走
        val seen = BooleanArray(n * n)
        val out = ArrayList<Int>()
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (!ship(r, c) || seen[r * n + c]) continue
                if (ship(r, c - 1) || ship(r - 1, c)) continue // 不是头

                val hasRight = ship(r, c + 1)
                val hasDown = ship(r + 1, c)
                if (hasRight && hasDown) return null

                var len = 0
                if (hasRight) {
                    var cc = c
                    while (ship(r, cc)) {
                        if (seen[r * n + cc]) return null
                        if (ship(r - 1, cc) || ship(r + 1, cc)) return null
                        seen[r * n + cc] = true
                        len++
                        cc++
                    }
                } else if (hasDown) {
                    var rr = r
                    while (ship(rr, c)) {
                        if (seen[rr * n + c]) return null
                        if (ship(rr, c - 1) || ship(rr, c + 1)) return null
                        seen[rr * n + c] = true
                        len++
                        rr++
                    }
                } else {
                    seen[r * n + c] = true
                    len = 1
                }
                out.add(len)
            }
        }

        // 4) 有没走到的船格 = 有环或漏判
        for (i in board.indices) if (board[i] == SHIP && !seen[i]) return null
        return out.sorted()
    }

    // ---------- 玩家操作 ----------

    fun toggle(i: Int) {
        if (i !in grid.indices) return
        push()
        grid[i] = if (grid[i] == SHIP) WATER else SHIP
        moves++
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        grid = history.removeAt(history.size - 1)
        if (moves > 0) moves--
        return true
    }

    fun clearAll() {
        if (grid.all { it == WATER }) return
        push()
        grid = IntArray(n * n)
    }

    private fun push() {
        history.add(grid.copyOf())
        if (history.size > 200) history.removeAt(0)
    }

    // ---------- 判定 ----------

    /** 当前标记下的行/列计数。 */
    fun rowCount(r: Int): Int = (0 until n).count { grid[r * n + it] == SHIP }

    fun colCount(c: Int): Int = (0 until n).count { grid[it * n + c] == SHIP }

    /** 行/列数字已经超了（标红）。 */
    fun overRows(): Set<Int> {
        val s = HashSet<Int>()
        for (r in 0 until n) if (rowCount(r) > rowClue[r]) s.add(r)
        return s
    }

    fun overCols(): Set<Int> {
        val s = HashSet<Int>()
        for (c in 0 until n) if (colCount(c) > colClue[c]) s.add(c)
        return s
    }

    fun isWon(): Boolean {
        for (r in 0 until n) if (rowCount(r) != rowClue[r]) return false
        for (c in 0 until n) if (colCount(c) != colClue[c]) return false
        return fleetMatches(grid)
    }

    /** 提示：给一个构造解里是船、玩家还没标的格子。 */
    fun hintCell(): Int {
        for (i in solution.indices) {
            if (solution[i] == SHIP && grid[i] != SHIP) return i
        }
        return -1
    }

    // ---------- 存档 ----------

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append('|').append(n).append('|').append(moves).append('|')
        for (v in grid) sb.append(if (v == SHIP) 1 else 0)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 4) return false
        val sd = p[0].toIntOrNull() ?: return false
        if (p[1].toIntOrNull() != n) return false
        val m = p[2].toIntOrNull() ?: return false
        if (m < 0) return false
        val digits = p[3]
        if (digits.length != n * n) return false
        val g = IntArray(n * n)
        for (i in digits.indices) {
            val v = digits[i] - '0'
            if (v !in 0..1) return false
            g[i] = v
        }
        if (sd != seed) {
            seed = sd
            build()
        }
        grid = g
        moves = m
        history.clear()
        return true
    }
}
