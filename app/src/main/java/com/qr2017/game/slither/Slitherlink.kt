package com.qr2017.game.slither

/**
 * 数回（Slitherlink）规则层。纯 Kotlin，不碰 Android。
 *
 * 盘面是 `w × h` 个格子的点阵：`(h+1) × (w+1)` 个点。
 * 玩家沿格线画线，目标是画出一条**闭合的单环**，且：
 *
 * - 有数字的格子，它四条边里正好有这么多条线；
 * - 每个点上的线数为 **0 或 2**（不能有断头，也不能三岔）；
 * - 全盘只能有 **一个** 环（画成两个套着的圈不算）。
 *
 * ## 边的编号
 *
 * 边分两类，各自连续编号，别混：
 * - 水平边 `h(r,c)`：连接点 `(r,c)` 与 `(r,c+1)`，`r ∈ 0..h`、`c ∈ 0..w-1`
 * - 垂直边 `v(r,c)`：连接点 `(r,c)` 与 `(r+1,c)`，`r ∈ 0..h-1`、`c ∈ 0..w`
 *
 * ## 为什么不用 [Puzzle] 直接当游戏状态
 *
 * [Puzzle] 是出题器产出的**常量**（题目 + 答案环），被打进包体；
 * 而游戏状态是玩家一笔一笔改的，还要存档、要撤销。
 * 两者混在一起，删一题就得动存档格式。
 */
class Slitherlink(val w: Int, val h: Int, puzzle: Puzzle) {

    /**
     * 一道题。**由 tools/slither_gen.py 生成**，`clues` 只放有数字的格。
     *
     * `solution` 是出题器搜出来的那条答案环（边下标）。游戏本身用不到它，
     * 只有测试拿它验证「判定逻辑和出题器的解定义一致」——
     * 两边各写一套谁也不知道哪个对，必须拿真实答案跑一遍 `isSolved()`。
     */
    class Puzzle(
        val w: Int,
        val h: Int,
        val clues: List<Clue>,
        val solution: List<Int> = emptyList()
    )

    /** 一条线索：格 `(r,c)` 必须有 `n` 条边在环上。 */
    class Clue(val r: Int, val c: Int, val n: Int)

    companion object {
        /** 空白。 */
        const val EMPTY = 0

        /** 画了线。 */
        const val LINE = 1

        /** 打了叉（玩家标记「这条肯定不是」）。只影响显示，不参与判定。 */
        const val CROSS = 2
    }

    /** 水平边的条数。 */
    val hEdgeCount: Int = (h + 1) * w

    /** 垂直边的条数。 */
    val vEdgeCount: Int = h * (w + 1)

    /** 总边数。 */
    val edgeCount: Int = hEdgeCount + vEdgeCount

    /** 每条边的状态：[EMPTY] / [LINE] / [CROSS]。水平边在前。 */
    val edges = IntArray(edgeCount)

    /** 线索表：`r*w+c` → 数字。没数字的格不在表里。 */
    private val clueAt = IntArray(w * h) { -1 }

    /** 操作步数。每改一条边算一步。 */
    var moves = 0
        private set

    /** 撤销栈，只存 `edgeIndex * 4 + 旧状态`。 */
    private val history = ArrayList<Int>()

    /**
     * 答案环上的边。
     *
     * 只有**生成器验证过唯一解**的题才有（`tools/slither_gen.py` 里
     * `_unique()` 不过就不收）。空集表示这道题没带答案 —— 那时提示不可用，
     * 绝不能瞎猜一条边丢给玩家。
     */
    private val answerEdges: Set<Int> = puzzle.solution.toSet()

    init {
        require(w in 2..12 && h in 2..12) { "盘面 ${w}×${h} 不在 2~12 之间" }
        for (c in puzzle.clues) {
            require(c.r in 0 until h && c.c in 0 until w) { "线索 (${c.r},${c.c}) 越界" }
            require(c.n in 0..3) { "线索数字 ${c.n} 不在 0~3 之间" }
            clueAt[c.r * w + c.c] = c.n
        }
    }

    // ---------- 提示 ----------

    /**
     * 提示的三种结果。
     *
     * 和别的游戏不一样，数回的提示要能说清**「你画错了」**——
     * 这游戏的难点恰恰是把某条边画上之后接连推错一大片，
     * 只告诉「该画哪条」而不指出错的那条，玩家会越改越乱。
     */
    sealed class Hint {
        /** 这一条画错了，应该改成 [target]（[EMPTY] 或 [CROSS]）。 */
        class Wrong(val edge: Int, val target: Int) : Hint()

        /** 这一条该画上线。 */
        class Draw(val edge: Int) : Hint()

        /** 已经完成。 */
        object Done : Hint()

        /** 这道题没带答案，或者答案本身不自洽 —— 给不出提示。 */
        object Unavailable : Hint()
    }

    fun hint(): Hint {
        if (answerEdges.isEmpty()) return Hint.Unavailable
        if (isSolved()) return Hint.Done

        // 先找「画错的线」：答上不该有线的地方画了线。
        // 必须先纠正错误再谈下一步，否则提示会在错的基础上继续加线。
        for (i in 0 until edgeCount) {
            if (edges[i] == LINE && i !in answerEdges) return Hint.Wrong(i, EMPTY)
        }
        // 再找「该画但没画的」。
        for (i in 0 until edgeCount) {
            if (i in answerEdges && edges[i] != LINE) return Hint.Draw(i)
        }
        // 答案全画上了却没过判定 —— 只可能是别的地方还有问题
        return Hint.Unavailable
    }

    // ---------- 边编号 ----------

    /** 水平边下标。`r ∈ 0..h`、`c ∈ 0..w-1`。 */
    fun hIndex(r: Int, c: Int): Int = r * w + c

    /** 垂直边下标。`r ∈ 0..h-1`、`c ∈ 0..w`。 */
    fun vIndex(r: Int, c: Int): Int = hEdgeCount + r * (w + 1) + c

    fun isHEdge(i: Int): Boolean = i < hEdgeCount

    /** 边的两个端点。水平边返回 `(r,c)-(r,c+1)`，垂直边返回 `(r,c)-(r+1,c)`。 */
    fun dots(i: Int): Pair<Pair<Int, Int>, Pair<Int, Int>> {
        if (i < hEdgeCount) {
            val r = i / w
            val c = i % w
            return (r to c) to (r to c + 1)
        }
        val k = i - hEdgeCount
        val r = k / (w + 1)
        val c = k % (w + 1)
        return (r to c) to (r + 1 to c)
    }

    /** 格 `(r,c)` 的四条边，顺序：上 下 左 右。 */
    fun cellEdges(r: Int, c: Int): IntArray = intArrayOf(
        hIndex(r, c), hIndex(r + 1, c), vIndex(r, c), vIndex(r, c + 1)
    )

    fun clueOf(r: Int, c: Int): Int = clueAt[r * w + c]

    /** 这一格有没有线索数字。 */
    fun hasClue(r: Int, c: Int): Boolean = clueAt[r * w + c] >= 0

    // ---------- 操作 ----------

    /**
     * 点一下：空白 → 线 → 叉 → 空白。
     *
     * 三态而不是两态，是因为数回的推理大量依赖「这条肯定不是」
     * —— 只给两态的话，玩家得自己在脑子里记哪些排除了。
     */
    fun cycle(i: Int): Boolean {
        if (i !in 0 until edgeCount) return false
        val old = edges[i]
        val next = when (old) {
            EMPTY -> LINE
            LINE -> CROSS
            else -> EMPTY
        }
        edges[i] = next
        moves++
        history.add(i * 4 + old)
        return true
    }

    /**
     * 右键/长按：只在「空白 ↔ 叉」之间切，跳过线。
     * 用于快速标注排除项，不打断正在画的线。
     */
    fun mark(i: Int): Boolean {
        if (i !in 0 until edgeCount) return false
        val old = edges[i]
        val next = if (old == CROSS) EMPTY else CROSS
        if (old == LINE) return false
        edges[i] = next
        moves++
        history.add(i * 4 + old)
        return true
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        val code = history.removeAt(history.size - 1)
        edges[code / 4] = code % 4
        moves--
        return true
    }

    fun clearAll() {
        edges.fill(EMPTY)
        moves = 0
        history.clear()
    }

    // ---------- 判定 ----------

    /** 某点的线边数。 */
    fun dotDegree(r: Int, c: Int): Int {
        var n = 0
        if (c > 0 && edges[hIndex(r, c - 1)] == LINE) n++
        if (c < w && edges[hIndex(r, c)] == LINE) n++
        if (r > 0 && edges[vIndex(r - 1, c)] == LINE) n++
        if (r < h && edges[vIndex(r, c)] == LINE) n++
        return n
    }

    /** 某格已经画了几条线。 */
    fun cellLineCount(r: Int, c: Int): Int =
        cellEdges(r, c).count { edges[it] == LINE }

    /**
     * 已经画下的线里，有没有**违反线索数字**的格。
     *
     * 只用于界面上的「这格错了」提示（红色），不用于胜负判定 ——
     * 玩家画到一半数字不对是常态，不能因此判负。
     */
    fun clueViolated(r: Int, c: Int): Boolean {
        val n = clueAt[r * w + c]
        if (n < 0) return false
        val drawn = cellLineCount(r, c)
        if (drawn > n) return true
        // 还剩多少空边可以画
        val free = cellEdges(r, c).count { edges[it] != LINE }
        return drawn + free < n
    }

    /** 有任意一格已经确定违反线索 —— 给界面画红框用。 */
    fun anyClueViolated(): Boolean {
        for (r in 0 until h) for (c in 0 until w) {
            if (clueViolated(r, c)) return true
        }
        return false
    }

    /** 全部线索都满足（只检查数字，不看环的形态）。 */
    fun allCluesSatisfied(): Boolean {
        for (r in 0 until h) for (c in 0 until w) {
            val n = clueAt[r * w + c]
            if (n >= 0 && cellLineCount(r, c) != n) return false
        }
        return true
    }

    /**
     * 是否完成：线索全满足 + 每个点线数 0/2 + 恰好一个环。
     *
     * 三条缺一不可。特别是最后一条 —— 只查度数的话，
     * 「两个不相交的圈」也能通过，而那是错解。
     */
    fun isSolved(): Boolean {
        if (!allCluesSatisfied()) return false

        // 每个点线数只能是 0 或 2
        for (r in 0..h) for (c in 0..w) {
            val d = dotDegree(r, c)
            if (d != 0 && d != 2) return false
        }

        // 恰好一个环
        val lineEdges = (0 until edgeCount).filter { edges[it] == LINE }
        if (lineEdges.isEmpty()) return false

        val adj = HashMap<Pair<Int, Int>, MutableList<Pair<Int, Int>>>()
        for (i in lineEdges) {
            val (a, b) = dots(i)
            adj.getOrPut(a) { ArrayList() }.add(b)
            adj.getOrPut(b) { ArrayList() }.add(a)
        }
        val start = adj.keys.first()
        val seen = HashSet<Pair<Int, Int>>()
        val stack = ArrayDeque<Pair<Int, Int>>()
        seen.add(start)
        stack.addLast(start)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            for (nb in adj[cur] ?: emptyList()) {
                if (seen.add(nb)) stack.addLast(nb)
            }
        }
        return seen.size == adj.size
    }

    /** 已经画了多少条线。界面显示进度用。 */
    fun lineCount(): Int = edges.count { it == LINE }

    // ---------- 存档 ----------

    /** `w|h|步数|边状态串（0/1/2 每边一字符）` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(w).append('|').append(h).append('|').append(moves).append('|')
        for (v in edges) sb.append(v)
        return sb.toString()
    }

    /**
     * 读档。
     *
     * 宽高对不上直接拒绝 —— 存档可能来自另一道题（用户切档时旧档还在）。
     * 这种情况不能"尽量恢复"，否则线会画到别的题的格线上。
     */
    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 4) return false
        if (p[0].toIntOrNull() != w) return false
        if (p[1].toIntOrNull() != h) return false
        val m = p[2].toIntOrNull() ?: return false
        if (m < 0) return false
        val body = p[3]
        if (body.length != edgeCount) return false

        val parsed = IntArray(edgeCount)
        for ((i, ch) in body.withIndex()) {
            parsed[i] = when (ch) {
                '0' -> EMPTY
                '1' -> LINE
                '2' -> CROSS
                else -> return false
            }
        }
        parsed.copyInto(edges)
        moves = m
        // 存档不保留撤销栈：跨会话撤销会让「步数」和盘面对不上。
        history.clear()
        return true
    }
}
