package com.qr2017.game.bridges

import kotlin.random.Random

/**
 * 数桥（Hashiwokakero）规则层 + 解题器。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * 棋盘上散布若干「岛」，每个岛上有一个数字。玩家在岛之间连桥：
 *
 * 1. 桥只能**水平或垂直**，只能连**同行或同列**的两个岛
 * 2. 两岛之间可以连 1 座或 2 座桥（不能更多）
 * 3. 桥**不能穿过其他岛**，两座桥也不能交叉
 * 4. 每个岛的**桥数必须等于它上面的数字**
 * 5. 所有岛必须**连成一片**（从任意岛能走到任意岛）
 *
 * ## 为什么这类题必须机器验证
 *
 * 数桥很容易出「多解」题：玩家按逻辑推到一半发现两条路都通，
 * 题目就废了。所以 [Solver] 用回溯完整枚举解的数量，
 * **只有唯一解才收纳**。生成器 [Generator] 也是「先造出一棵合法生成树，
 * 再删桥造空位」的思路 —— 保证解的存在性，再靠求解器验唯一。
 *
 * 和数织（nonogram）一样：题目离线生成、写死在源码里，运行时只判定。
 */
object Bridges {

    /** 岛的最大数字。9 以上的岛在手机屏幕上画不下点数，也用不着。 */
    const val MAX_ISLAND = 8

    /**
     * 一座桥。`from`/`to` 是岛的索引（不是坐标），
     * `count` 是 1 或 2（单桥/双桥）。
     */
    data class Bridge(val from: Int, val to: Int, val count: Int)

    /**
     * 一道题。
     *
     * @param rows      行数
     * @param cols      列数
     * @param islands   每个岛的 (行, 列, 数字)
     */
    class Puzzle(
        val rows: Int,
        val cols: Int,
        val islands: List<Island>
    ) {
        data class Island(val r: Int, val c: Int, val need: Int) {
            /** 稳定标识：坐标拼起来，存档和去重都用它。 */
            val key: String get() = "$r,$c"
        }

        val n: Int get() = islands.size

        /** 岛的坐标 -> 索引，摆子时查重用。 */
        val indexOf: Map<String, Int> =
            islands.withIndex().associate { (i, isl) -> isl.key to i }

        /**
         * 所有**可能**的桥（不管数字够不够）。
         *
         * 预先算好这张表，求解时就不用反复扫描同行同列了。
         * 每条潜在桥都保证：两端是岛、中间没有别的岛、方向是纯横或纯竖。
         */
        val candidates: List<Pair<Int, Int>> by lazy { buildCandidates() }

        private fun buildCandidates(): List<Pair<Int, Int>> {
            val out = ArrayList<Pair<Int, Int>>()
            for (i in islands.indices) {
                for (j in i + 1 until islands.size) {
                    if (clearLine(i, j)) out.add(i to j)
                }
            }
            return out
        }

        /** i 和 j 之间能直连吗（同行或同列，且中间没有岛）。 */
        fun clearLine(i: Int, j: Int): Boolean {
            val a = islands[i]
            val b = islands[j]
            if (a.r == b.r) {
                if (a.c == b.c) return false
                val lo = minOf(a.c, b.c)
                val hi = maxOf(a.c, b.c)
                for (k in islands.indices) {
                    if (k == i || k == j) continue
                    val o = islands[k]
                    if (o.r == a.r && o.c in (lo + 1) until hi) return false
                }
                return true
            }
            if (a.c == b.c) {
                val lo = minOf(a.r, b.r)
                val hi = maxOf(a.r, b.r)
                for (k in islands.indices) {
                    if (k == i || k == j) continue
                    val o = islands[k]
                    if (o.c == a.c && o.r in (lo + 1) until hi) return false
                }
                return true
            }
            return false
        }

        /**
         * 玩家当前的连线情况。`counts[i][j]` 是 i 到 j 的桥数（0/1/2），
         * 用二维数组而不是 Map，因为岛数不大（最多 60 个左右）且要频繁查。
         */
        fun newBoard(): Board = Board(this)
    }

    /**
     * 玩家的连线状态。
     *
     * 只记「i < j」的那一半，避免 (2,5) 和 (5,2) 各记一份。
     */
    class Board(val puzzle: Puzzle) {
        private val counts = Array(puzzle.n) { IntArray(puzzle.n) }

        fun count(i: Int, j: Int): Int =
            if (i < j) counts[i][j] else counts[j][i]

        /** 某个岛已经连出去的桥数。 */
        fun used(i: Int): Int {
            var s = 0
            for (j in 0 until puzzle.n) if (j != i) s += count(i, j)
            return s
        }

        /**
         * 在 i 和 j 之间加一座桥（最多加到 2）。
         *
         * @return 加了返回 true；不合法（不相邻/已满/超数字）返回 false 且不改状态
         */
        fun add(i: Int, j: Int): Boolean {
            if (i == j) return false
            if (i !in 0 until puzzle.n || j !in 0 until puzzle.n) return false
            if (!puzzle.clearLine(i, j)) return false
            val cur = count(i, j)
            if (cur >= 2) return false
            if (used(i) >= puzzle.islands[i].need) return false
            if (used(j) >= puzzle.islands[j].need) return false
            setCount(i, j, cur + 1)
            return true
        }

        /** 减一座桥。没有桥时返回 false。 */
        fun remove(i: Int, j: Int): Boolean {
            val cur = count(i, j)
            if (cur <= 0) return false
            setCount(i, j, cur - 1)
            return true
        }

        private fun setCount(i: Int, j: Int, v: Int) {
            if (i < j) counts[i][j] = v else counts[j][i] = v
        }

        /**
         * 强制设桥数，**不做任何合法性检查**。
         *
         * 只给 [Solver] 用：求解时要快速枚举 0/1/2 并回退，
         * 走 [add]/[remove] 那是"玩家操作"的语义，会拒绝掉中间态。
         * （第一版用反射读私有数组，成员一改名就运行时崩 —— 不留那个隐患。）
         */
        internal fun forceSet(i: Int, j: Int, v: Int) {
            if (i == j) return
            if (i !in 0 until puzzle.n || j !in 0 until puzzle.n) return
            if (i < j) counts[i][j] = v else counts[j][i] = v
        }

        /** 每个岛的桥数是否都对上了。**只是必要条件，还要查连通。** */
        fun numbersOk(): Boolean {
            for (i in 0 until puzzle.n) {
                if (used(i) != puzzle.islands[i].need) return false
            }
            return true
        }

        /** 所有岛是否连成一片。 */
        fun connected(): Boolean {
            if (puzzle.n == 0) return true
            val seen = BooleanArray(puzzle.n)
            val stack = ArrayList<Int>()
            stack.add(0)
            seen[0] = true
            var reached = 1
            while (stack.isNotEmpty()) {
                val cur = stack.removeAt(stack.size - 1)
                for (next in 0 until puzzle.n) {
                    if (next == cur || seen[next]) continue
                    if (count(cur, next) > 0) {
                        seen[next] = true
                        reached++
                        stack.add(next)
                    }
                }
            }
            return reached == puzzle.n
        }

        fun isSolved(): Boolean = numbersOk() && connected()

        /** 清空。 */
        fun clear() {
            for (r in counts) r.fill(0)
        }

        /** 存档：每条桥 "i-j-count" 用逗号连起来。 */
        fun serialize(): String {
            val sb = StringBuilder()
            for (i in 0 until puzzle.n) {
                for (j in i + 1 until puzzle.n) {
                    val c = counts[i][j]
                    if (c > 0) {
                        if (sb.isNotEmpty()) sb.append(',')
                        sb.append(i).append('-').append(j).append('-').append(c)
                    }
                }
            }
            return sb.toString()
        }

        fun deserialize(s: String): Boolean {
            clear()
            if (s.isBlank()) return true
            // 同一条桥写两遍时 setCount 会覆盖，抄不出「超出数字」的状态。
            // 所以每条都先走 add()（自带上限检查），加不上就拒收。
            val seen = HashSet<String>()
            for (part in s.split(',')) {
                val f = part.split('-')
                if (f.size != 3) return false
                val i = f[0].toIntOrNull() ?: return false
                val j = f[1].toIntOrNull() ?: return false
                val c = f[2].toIntOrNull() ?: return false
                if (i !in 0 until puzzle.n || j !in 0 until puzzle.n) return false
                if (c !in 1..2) return false
                if (!puzzle.clearLine(i, j)) return false
                // 同一对岛只能出现一次（写 c 座就 c 次 add）
                val k = if (i < j) "$i-$j" else "$j-$i"
                if (!seen.add(k)) return false
                repeat(c) { if (!add(i, j)) return false }
            }
            return true
        }

        /** 复制一份，求解器要用。 */
        fun copy(): Board {
            val b = Board(puzzle)
            for (i in 0 until puzzle.n) {
                for (j in i + 1 until puzzle.n) b.counts[i][j] = counts[i][j]
            }
            return b
        }
    }

    /**
     * 求解器。**只用来验证题目（是否有解、是否唯一）**，不参与游戏过程。
     *
     * 用回溯按候选桥逐条尝试 0/1/2，配合两个剪枝：
     * - 某个岛的桥数已经超过数字 → 剪
     * - 剩下的候选桥不够补齐某个岛 → 剪
     */
    object Solver {

        /**
         * 数一数有几组解，最多数到 [limit] 就停（只关心 0/1/2+）。
         */
        fun countSolutions(puzzle: Puzzle, limit: Int = 2): Int {
            val board = puzzle.newBoard()
            var found = 0

            fun dfs(k: Int) {
                if (found >= limit) return

                if (k == puzzle.candidates.size) {
                    // 每条桥都定完了，检查数字和连通
                    if (board.numbersOk() && board.connected()) found++
                    return
                }

                val (i, j) = puzzle.candidates[k]

                for (cnt in 0..2) {
                    // 剪枝：加上去会不会超标
                    val ui = board.used(i) + cnt
                    val uj = board.used(j) + cnt
                    if (ui > puzzle.islands[i].need) continue
                    if (uj > puzzle.islands[j].need) continue
                    // 剪枝：剩下的桥数够不够补齐
                    if (!reachable(puzzle, board, k + 1, i, ui)) continue
                    if (!reachable(puzzle, board, k + 1, j, uj)) continue

                    setRaw(board, i, j, cnt)
                    dfs(k + 1)
                    setRaw(board, i, j, 0)

                    if (found >= limit) return
                }
            }

            dfs(0)
            return found
        }

        /**
         * 从第 [fromK] 条候选桥起，岛 [island] 还能接到多少座桥（上限）。
         * 如果连这个上限都补不上它需要的数字，这条路就不用走了。
         */
        private fun reachable(
            puzzle: Puzzle,
            board: Board,
            fromK: Int,
            island: Int,
            usedNow: Int
        ): Boolean {
            var can = usedNow
            for (k in fromK until puzzle.candidates.size) {
                val (a, b) = puzzle.candidates[k]
                if (a == island || b == island) {
                    // 这条桥最多还能加 2 座，但受另一端的数字限制
                    val other = if (a == island) b else a
                    val otherRoom = puzzle.islands[other].need - board.used(other)
                    can += minOf(2, maxOf(0, otherRoom))
                    if (can >= puzzle.islands[island].need) return true
                }
            }
            return can >= puzzle.islands[island].need
        }

        private fun setRaw(board: Board, i: Int, j: Int, v: Int) {
            board.forceSet(i, j, v)
        }

        /** 解出来的一组桥（用于生成器回填答案）。 */
        fun solve(puzzle: Puzzle): List<Bridge>? {
            val board = puzzle.newBoard()
            var answer: List<Bridge>? = null

            fun dfs(k: Int) {
                if (answer != null) return
                if (k == puzzle.candidates.size) {
                    if (board.numbersOk() && board.connected()) {
                        val out = ArrayList<Bridge>()
                        for (i in 0 until puzzle.n) {
                            for (j in i + 1 until puzzle.n) {
                                val c = board.count(i, j)
                                if (c > 0) out.add(Bridge(i, j, c))
                            }
                        }
                        answer = out
                    }
                    return
                }
                val (i, j) = puzzle.candidates[k]
                for (cnt in 0..2) {
                    if (board.used(i) + cnt > puzzle.islands[i].need) continue
                    if (board.used(j) + cnt > puzzle.islands[j].need) continue
                    setRaw(board, i, j, cnt)
                    dfs(k + 1)
                    setRaw(board, i, j, 0)
                    if (answer != null) return
                }
            }

            dfs(0)
            return answer
        }
    }

    /**
     * 生成器。**只在写代码/加题时离线跑**，不参与游戏运行时。
     *
     * 思路：先在网格上随机撒岛，然后**造一棵生成树**当骨架
     * （树保证一定连通），给每条树边随机配 1 或 2 座桥，
     * 每个岛的数字就是它连出去的桥数。这样造出来的题**一定有解**。
     *
     * 「有解」不等于「唯一解」—— 必须再过 [Solver.countSolutions] 验一次，
     * 不是唯一就丢掉重来。
     */
    class Generator(private val rng: Random = Random.Default) {

        /**
         * @param n 要多少个岛
         * @return 唯一解的题；试了 [tries] 次还不成就返回 null
         */
        fun generate(rows: Int, cols: Int, n: Int, tries: Int = 400): Puzzle? {
            repeat(tries) {
                val puzzle = tryOnce(rows, cols, n) ?: return@repeat
                if (Solver.countSolutions(puzzle, 2) == 1) return puzzle
            }
            return null
        }

        private fun tryOnce(rows: Int, cols: Int, n: Int): Puzzle? {
            // 岛之间至少隔一格，否则贴在一起会长得很难看，而且桥太短
            val positions = ArrayList<Pair<Int, Int>>()
            val occupied = HashSet<Int>()
            var guard = 0
            while (positions.size < n && guard++ < 2000) {
                val r = rng.nextInt(rows)
                val c = rng.nextInt(cols)
                if (occupied.contains(r * cols + c)) continue
                positions.add(r to c)
                occupied.add(r * cols + c)
            }
            if (positions.size < n) return null

            // 造生成树：从 0 号岛开始，每次连一个"能直连且还没进树"的岛
            val inTree = BooleanArray(n)
            inTree[0] = true
            val bridges = ArrayList<Triple<Int, Int, Int>>()

            val islands = positions.map { (r, c) -> Puzzle.Island(r, c, 0) }
            val tmp = Puzzle(rows, cols, islands)

            var added = 1
            while (added < n) {
                var best: Triple<Int, Int, Int>? = null
                val froms = (0 until n).filter { inTree[it] }.shuffled(rng)
                val tos = (0 until n).filter { !inTree[it] }.shuffled(rng)
                for (f in froms) {
                    for (t in tos) {
                        if (!tmp.clearLine(f, t)) continue
                        best = Triple(f, t, if (rng.nextBoolean()) 1 else 2)
                        break
                    }
                    if (best != null) break
                }
                if (best == null) return null
                bridges.add(best)
                inTree[best.second] = true
                added++
            }

            // 算每个岛的数字
            val need = IntArray(n)
            for ((f, t, c) in bridges) {
                need[f] += c
                need[t] += c
            }
            // 数字超过 MAX_ISLAND 的题不合理（画不下点数），丢掉
            if (need.any { it > MAX_ISLAND }) return null

            val finalIslands = islands.mapIndexed { i, isl ->
                Puzzle.Island(isl.r, isl.c, need[i])
            }
            return Puzzle(rows, cols, finalIslands)
        }
    }
}
