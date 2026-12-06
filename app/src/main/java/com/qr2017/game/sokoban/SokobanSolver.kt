package com.qr2017.game.sokoban

import java.util.ArrayDeque

/**
 * 推箱子的「下一步」求解器。
 *
 * **只回答第一步**，不给整条解法 —— 给全解等于替玩家玩了。
 *
 * 搜索用 BFS，所以找到的第一步一定在某条最短路径上；
 * 每一步都记着「从起点迈出的第一脚是哪一步」，找到解就直接返回它，
 * 不需要回溯父指针链（省一个数组，也就少一处可能写错的地方）。
 *
 * 关卡都很小（8×7 ~ 11×10，2~4 个箱子），实测最多几万个状态，
 * 手机上单线程算得动。但仍然是**有上限的**：算不出来就老实说算不出来，
 * 绝不能返回一条没验证过的路。
 */
object SokobanSolver {

    /** 搜索节点上限。超了就放弃，返回 null。 */
    const val MAX_NODES = 200_000

    /**
     * 求解器的输入快照。
     *
     * 故意用不可变数组（`BooleanArray` / `IntArray` 传进来就约定不再改），
     * 因为求解跑在后台线程，而玩家可能同时在按方向键。
     * 直接读 [Sokoban] 的 `boxes`（可变 HashSet）会抛并发修改异常。
     */
    class Board(
        val rows: Int,
        val cols: Int,
        val walls: BooleanArray,
        val goals: BooleanArray,
        val boxes: IntArray,
        val player: Int
    ) {
        val cells: Int get() = rows * cols
    }

    /**
     * 提示的一步。
     *
     * @param dir [UP]/[DOWN]/[LEFT]/[RIGHT]
     * @param pushing 这一步是不是在推箱子
     */
    class Step(val dir: Int, val pushing: Boolean) {
        /** 给提示条显示的人话。 */
        val text: String
            get() = if (pushing) {
                "把面前那个箱子往${dirName(dir)}推一格"
            } else {
                "先往${dirName(dir)}走一步"
            }
    }

    const val UP = 0
    const val DOWN = 1
    const val LEFT = 2
    const val RIGHT = 3

    private val DR = intArrayOf(-1, 1, 0, 0)
    private val DC = intArrayOf(0, 0, -1, 1)

    /** 方向 → 行增量。测试要把提示原样喂回 [Sokoban.step] 验合法性。 */
    fun drOf(d: Int): Int = DR[d.coerceIn(0, 3)]

    fun dcOf(d: Int): Int = DC[d.coerceIn(0, 3)]

    fun dirName(d: Int): String = when (d) {
        UP -> "上"
        DOWN -> "下"
        LEFT -> "左"
        else -> "右"
    }

    /**
     * 算下一步。
     *
     * @return 第一步；已经解完（不需要走）、关卡太大、或预算耗尽时返回 null。
     */
    fun nextStep(board: Board): Step? {
        // 位图打包要求格子数不超过 128（两个 Long）。关卡固定都很小，
        // 超了说明关卡表被改过 —— 宁可没提示，也不能算错。
        if (board.cells > 128) return null
        if (isSolved(board)) return null

        val walls = board.walls
        val goals = board.goals
        val deadCells = deadSquares(board)

        fun idx(r: Int, c: Int) = r * board.cols + c
        fun row(i: Int) = i / board.cols
        fun col(i: Int) = i % board.cols
        fun inb(r: Int, c: Int) = r in 0 until board.rows && c in 0 until board.cols

        val start = pack(board.boxes)
        // seen 里存「箱子布局 + 玩家位置」—— 只存箱子布局会误判：
        // 同样的箱子位置，人站在箱子左边和右边，能走的下一步完全不同。
        val seen = HashSet<State>()
        val queue = ArrayDeque<LongArray>()   // [b0, b1, player, firstDir, firstPush]
        queue.add(longArrayOf(start[0], start[1], board.player.toLong(), -1L, 0L))
        seen.add(State(start[0], start[1], board.player))

        var nodes = 0
        while (queue.isNotEmpty()) {
            if (++nodes > MAX_NODES) return null
            // poll() 在 Kotlin 眼里是可空类型（Java 平台类型），
            // 循环条件已保证非空，这里显式收窄，省掉 5 条可空调用警告
            val cur = queue.poll() ?: break
            val b0 = cur[0]
            val b1 = cur[1]
            val player = cur[2].toInt()
            val firstDir = cur[3].toInt()
            val firstPush = cur[4] == 1L

            val pr = row(player)
            val pc = col(player)
            for (d in 0..3) {
                val nr = pr + DR[d]
                val nc = pc + DC[d]
                if (!inb(nr, nc)) continue
                val next = idx(nr, nc)
                if (walls[next]) continue

                var nb0 = b0
                var nb1 = b1
                var pushing = false
                if (hasBox(b0, b1, next)) {
                    val br = nr + DR[d]
                    val bc = nc + DC[d]
                    if (!inb(br, bc)) continue
                    val beyond = idx(br, bc)
                    if (walls[beyond]) continue
                    if (hasBox(b0, b1, beyond)) continue          // 两个箱子顶着
                    if (isDead(beyond, deadCells)) continue        // 推进死角，这一步注定白走
                    pushing = true
                    // 箱子从 next 挪到 beyond（位图里换一位）
                    if (next < 64) nb0 = nb0 and (1L shl next).inv() else nb1 = nb1 and (1L shl (next - 64)).inv()
                    if (beyond < 64) nb0 = nb0 or (1L shl beyond) else nb1 = nb1 or (1L shl (beyond - 64))
                }

                val fd = if (firstDir < 0) d else firstDir
                val fp = if (firstDir < 0) pushing else firstPush

                // 到了就直接交差 —— BFS 保证这是最短的那条路的第一步
                if (isSolvedBits(nb0, nb1, goals, board.cells)) {
                    return Step(fd, fp)
                }

                val k = State(nb0, nb1, next)
                if (!seen.add(k)) continue
                queue.add(longArrayOf(nb0, nb1, next.toLong(), fd.toLong(), if (fp) 1L else 0L))
            }
        }
        return null
    }

    // ---------- 内部工具 ----------

    private fun pack(boxes: IntArray): LongArray {
        var b0 = 0L
        var b1 = 0L
        for (b in boxes) {
            if (b < 64) b0 = b0 or (1L shl b) else b1 = b1 or (1L shl (b - 64))
        }
        return longArrayOf(b0, b1)
    }

    private fun hasBox(b0: Long, b1: Long, i: Int): Boolean =
        if (i < 64) (b0 ushr i) and 1L == 1L else (b1 ushr (i - 64)) and 1L == 1L

    /**
     * 去重键。
     *
     * **必须精确，不能拿哈希凑**。曾想过把「两个位图 + 位置」乘质数异或成
     * 一个 Long，但一碰撞就会把没搜过的状态当成搜过了 —— 结果要么
     * 「明明有解却说算不出来」，要么更糟：剪掉通往解的那一支。
     * 位图占 128 位，压不进一个 Long 就是压不进，老老实实存结构。
     */
    private data class State(val b0: Long, val b1: Long, val player: Int)

    private fun isSolved(board: Board): Boolean =
        board.boxes.all { board.goals[it] }

    private fun isSolvedBits(b0: Long, b1: Long, goals: BooleanArray, cells: Int): Boolean {
        for (i in 0 until cells) {
            if (!goals[i]) continue
            // 目标点上没箱子 → 没解完
            val has = if (i < 64) (b0 ushr i) and 1L == 1L else (b1 ushr (i - 64)) and 1L == 1L
            if (!has) return false
        }
        // 箱子数 == 目标数（构造时已保证），所以目标全占 = 全解完
        return true
    }

    /**
     * 算出「推进去就再也出不来」的格子。
     *
     * 两类：
     *  1. 墙角 —— 上下(or 左右)两面都是墙，箱子塞进去只能左右/上下动不了，回不了头；
     *  2. 贴着一面墙且这面墙所在的整行/整列没有目标点 —— 箱子只能沿墙滑，永远碰不到目标。
     *
     * 只对**非目标格**生效：目标格上推死是好事（那是目的地）。
     * 这是可证的死局，不是猜测，所以拿来剪枝不会剪掉真解。
     */
    private fun deadSquares(board: Board): BooleanArray {
        val dead = BooleanArray(board.cells)
        val walls = board.walls
        val goals = board.goals
        val rows = board.rows
        val cols = board.cols

        fun wallAt(r: Int, c: Int): Boolean =
            r !in 0 until rows || c !in 0 until cols || walls[r * cols + c]

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val i = r * cols + c
                if (walls[i] || goals[i]) continue

                val up = wallAt(r - 1, c)
                val down = wallAt(r + 1, c)
                val left = wallAt(r, c - 1)
                val right = wallAt(r, c + 1)

                // 墙角
                if ((up || down) && (left || right)) {
                    dead[i] = true
                    continue
                }
                // 贴墙且这一行/列没有目标
                if (up || down) {
                    var any = false
                    for (cc in 0 until cols) if (goals[r * cols + cc]) {
                        any = true
                        break
                    }
                    if (!any) dead[i] = true
                }
                if (left || right) {
                    var any = false
                    for (rr in 0 until rows) if (goals[rr * cols + c]) {
                        any = true
                        break
                    }
                    if (!any) dead[i] = true
                }
            }
        }
        return dead
    }

    private fun isDead(i: Int, dead: BooleanArray): Boolean = i in dead.indices && dead[i]
}
