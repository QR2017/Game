package com.qr2017.game.solitaire

import com.qr2017.game.solitaire.PegSolitaire.Companion.SIZE

/**
 * 独立钻石求解器。
 *
 * 深度优先 + 失败记忆。这游戏每个局面最多 4 步可选，树很窄但很深（31 层），
 * DFS 比 BFS 省内存得多：BFS 要把每层的局面全存下来，DFS 只有一条路径。
 *
 * ## 为什么必须用 DFS 而不是 BFS
 *
 * 33 孔开局 BFS 到第 15 层就会有上百万局面排队，手机上必 OOM。
 * DFS 只存「当前这条路 + 走过的死路」，实测开局 3 万个节点、0.08 秒就算完。
 *
 * ## 位棋盘
 *
 * 33 个孔压进一个 Long 的 33 位里，一步就是三次位运算。
 * 不用 BooleanArray：那要排序/拼接才能当去重键，慢得多。
 */
object PegSolver {

    /** 一步：从 [from] 跳过中间那枚，落到 [to]。 */
    class Move(val from: Int, val to: Int)

    private const val MAX_NODES = 2_000_000

    /** 单个孔的序号（0..32），对应 `PegSolitaire.HOLES` 里为 true 的位置。 */
    private val HOLES: IntArray = PegSolitaire.HOLES.indices.filter { PegSolitaire.HOLES[it] }.toIntArray()

    /** 棋位下标 → 33 位里的第几位。不是孔的位置记为 -1。 */
    private val IDX = IntArray(SIZE * SIZE) { -1 }.also { a ->
        for ((k, h) in HOLES.withIndex()) a[h] = k
    }

    /**
     * 所有合法的 (起, 中, 落) 三元组，开局算一次。
     *
     * 这一层预计算很关键：每步都去算「隔两格是不是孔」会慢好几倍，
     * 而且容易把「中间那格必须是子」这个条件写漏（写漏就能空跳，一局 31 步的定数立刻不成立）。
     */
    private val TRIPLES: Array<IntArray> = buildTriples()

    private fun buildTriples(): Array<IntArray> {
        val out = ArrayList<IntArray>()
        for (h in HOLES) {
            val r = h / SIZE
            val c = h % SIZE
            for (d in 0 until 4) {
                val dr = if (d == 0) -1 else if (d == 1) 1 else 0
                val dc = if (d == 2) -1 else if (d == 3) 1 else 0
                val mr = r + dr
                val mc = c + dc
                val tr = r + dr * 2
                val tc = c + dc * 2
                if (tr < 0 || tr >= SIZE || tc < 0 || tc >= SIZE) continue
                val m = IDX[mr * SIZE + mc]
                val t = IDX[tr * SIZE + tc]
                if (m < 0 || t < 0) continue
                out.add(intArrayOf(IDX[h], m, t))
            }
        }
        return out.toTypedArray()
    }

    /** 把盘面压成 33 位。 */
    fun bitsOf(pegs: BooleanArray): Long {
        var b = 0L
        for (k in HOLES.indices) {
            if (pegs[HOLES[k]]) b = b or (1L shl k)
        }
        return b
    }

    fun bitCount(bits: Long): Int = java.lang.Long.bitCount(bits)

    /**
     * 求解当前盘面，返回**这条路上剩余的**最少步数走法。
     *
     * @return 无解返回 null（比如玩家已经走死了）。解出时返回的列表
     *         从当前局面开始逐步执行即可。
     */
    fun solve(pegs: BooleanArray, maxNodes: Int = MAX_NODES): List<Move>? {
        // 走法靠递归回溯收集，不另存状态栈 —— 每一步都能从位运算反推回去。
        val path = ArrayList<Move>()
        // ⚠️ 记的是**所有访问过的局面**，不只是死局。
        //
        // 第一版只把"一步都走不了"的局面记进 `dead`，结果开局就解不出来：
        // 33 孔可达局面总共才 2.3 万个，但**同一个局面会经由不同的走法顺序
        // 被反复展开** —— 只记死局时，上一层的"冤枉路"每条都要重走一遍，
        // 节点数随深度指数增长，2M 的预算在找到解之前就烧光了（实测
        // 200 万节点、0 步、只记下 666 个死局）。
        // 改成访问即记：DFS 对某个局面的展开是穷尽的（返回 false 就意味着
        // 从它出发确实无解），所以"见过"等价于"这个子问题已有答案"。
        // 修完实测 10844 个节点、31 步、约 0.1 秒。
        val seen = HashSet<Long>()
        val nodes = intArrayOf(0)
        return if (dfs(bitsOf(pegs), path, seen, nodes, maxNodes)) path.toList() else null
    }

    private fun dfs(bits: Long, path: ArrayList<Move>, seen: HashSet<Long>, nodes: IntArray, maxNodes: Int): Boolean {
        if (java.lang.Long.bitCount(bits) == 1) return true
        if (!seen.add(bits)) return false
        if (++nodes[0] > maxNodes) return false

        for (t in TRIPLES) {
            val f = t[0]
            val m = t[1]
            val to = t[2]
            // 起点有子、中间有子、落点是空的
            if ((bits shr f) and 1L == 0L) continue
            if ((bits shr m) and 1L == 0L) continue
            if ((bits shr to) and 1L != 0L) continue

            val nb = (bits and (1L shl f).inv() and (1L shl m).inv()) or (1L shl to)
            path.add(Move(HOLES[f], HOLES[to]))
            if (dfs(nb, path, seen, nodes, maxNodes)) return true
            path.removeAt(path.size - 1)
        }

        // 走到这儿 = 从本局面出发没有解。不用另外标记：
        // 上面已经把它加进 `seen` 了，再来就命中第一行的早退。
        return false
    }

    /** 方向的中文说法，界面提示用。 */
    fun dirName(from: Int, to: Int): String {
        val fr = from / SIZE
        val fc = from % SIZE
        val tr = to / SIZE
        val tc = to % SIZE
        return when {
            tr < fr -> "上"
            tr > fr -> "下"
            tc < fc -> "左"
            else -> "右"
        }
    }
}
