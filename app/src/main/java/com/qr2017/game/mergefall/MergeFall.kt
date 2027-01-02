package com.qr2017.game.mergefall

/**
 * 「爱合成」规则层。纯 Kotlin，不碰 Android，全部可单测。
 *
 * ## 盘面方向（这段必须先读，写反了一整局都是错的）
 *
 * **5 列 × 9 行**：屏幕上是 5 条竖着的列，每列 9 个格位。
 * 行与行之间**不画分隔线** —— 一列看起来是连续的一条，玩家只看到 5 列。
 *
 * 每列里第 0 行是**最上面**，第 `rows-1` 行是**最下面**（也就是数字进来的那一头）。
 * 数字从下面推进来，整列往上顶；推满 9 个之后再推，最上面那颗被挤掉。
 *
 * 合完之后往回收（用户原话「下面的上移」）：空位沉到下面，剩下的数字贴着顶部排。
 * 所以一列永远是「上面密、下面空」，下一颗从下面的空位推进来。
 *
 * ⚠ 方向被改反过一次（0.2.64 改成"贴底堆叠"），细节见 [push]。
 *
 * ## 合并规则
 *
 * 上下左右**连成一片的相同数字**一起合，结果是 `v * 2^(个数-1)`：
 * 两个 2 合 4，三个 2 合 8，四个 2 合 16。合并结果留在**落点那一格**
 * （新推进来的那颗所在的格子），然后重排。
 *
 * 合出的新数可能又和邻居相同 —— 继续合，直到盘上再没有相邻的同值。这叫连锁。
 *
 * ## 淘汰
 *
 * 记住全场出现过的最大值 [maxEver]。候补**底档** [minTile] 跟着它走：
 * `maxEver / CULL_DIV`（`CULL_DIV = 8192`）向下取到 2 的幂，最低 2。
 * 抬档的瞬间，盘上所有比它小的数字**直接清掉**，然后重排。
 *
 * 为什么是 8192 而不是 8：候补顶档被定在 `maxEver / 256`（小 8 档），
 * 共 6 档 → 底档 = 顶档 / 2^5 = `maxEver / 8192`。两条规则必须同口径。
 *
 * 实际手感：最大数到 32K 之前底档一直是 2，之后才一级级抬。
 *
 * ## 结束
 *
 * 盘满 45 格（5×9）**不是**结束条件：满着也能推，只是顶上一颗会掉。
 * 只有「全满 + 两个候补放到任何一列都合不出东西」才结束。
 */
class MergeFall(
    val cols: Int = COLS,
    val rows: Int = ROWS,
    private val rng: kotlin.random.Random = kotlin.random.Random.Default,
    scripted: ArrayDeque<Long>? = null
) {

    /** 发牌脚本。开局 [reset] 就会取走两张，所以中途要钉死后续发什么得用 [useScript] 重新灌。 */
    private var scripted: ArrayDeque<Long>? = scripted

    companion object {
        const val COLS = 5
        const val ROWS = 9
        const val EMPTY = 0L

        /** 开局的最小档。 */
        const val START_MIN = 2L

        /**
         * 淘汰速度：`maxEver / CULL_DIV` 就是候补最底档（`minTile`）。
         *
         * ⚠ 原来这里是 8（最大数到 8 倍就抬一档）。用户 2027-01-02 定的新口径是
         * 「候补顶档比全场最大数小 8 档（小 256 倍）+ 最多 6 档」，
         * 顶档 `/256` 往下数 6 档 → 底档 `/8192`。两条要同时成立，
         * 淘汰必须跟着改成 8192，否则底档（/8）比顶档（/256）还大，直接矛盾。
         */
        const val CULL_DIV = 8192L

        /** 数值上限。再往上 Long 就要溢出了，且屏幕上也放不下。 */
        private const val CAP = 4611686018427387904L // 2^62

        /** 候补最多铺开几档（用户 2027-01-02 定：最多 6 档）。 */
        private const val MAX_TIERS = 6

        /**
         * 候补顶档比全场最大数**小 8 档**（即小 256 倍）。
         *
         * 用户 2027-01-02 明确：「候补区的最大数字比已合成最大数字小 256 倍，
         * 也就是小 8 档」。这条保证候补永远落后于盘面 8 档 ——
         * 玩家得靠自己往上爬，不能靠发牌直接拿到接近顶格的数。
         */
        private const val TIER_GAP = 8

        /** 候补起步档数：开局只有 2 和 4。 */
        private const val MIN_TIERS = 2

        /**
         * 各档的权重（%），下标 0 是最小档。和 = 100。
         *
         * 越小的档越常见，但**相邻档之间只差一档**，不会出现
         * 「七成都是同一个数」那种“不像随机”的手感。
         */
        private val TIER_WEIGHTS = intArrayOf(28, 23, 18, 14, 10, 7)

        // 数字缩写（2048 → 2K）是公共能力，放在 core/NumberLabel 里 ——
        // 2048 和这个游戏都要用同一套口径，各写一份迟早会不一致。

        /** 不大于 n 的最大的 2 的幂。 */
        fun pow2Floor(n: Long): Long = if (n < 2) 1L else java.lang.Long.highestOneBit(n)

        /** `v` 连上 `n` 个同值时合出来的数。溢出就封顶，不许回绕成负数。 */
        fun grow(v: Long, n: Int): Long {
            if (v <= EMPTY || n < 2) return v
            val shift = n - 1
            if (shift >= 62) return CAP
            val nv = v shl shift
            // 左移溢出后 `ushr` 还原不回去 —— 这个检查比 `nv <= 0` 可靠
            if (nv <= 0 || (nv ushr shift) != v) return CAP
            return if (nv > CAP) CAP else nv
        }
    }

    /** `g[c][r]`，第 0 行在最上面，0 表示空格。 */
    private val g: Array<LongArray> = Array(cols) { LongArray(rows) }

    /** 当前分数（每次合并加的是**合出来的那个数**）。 */
    var score: Long = 0L
        private set

    /** 全场出现过的最大值，决定 [minTile]。 */
    var maxEver: Long = 0L
        private set

    /** 候补里的最小档。 */
    var minTile: Long = START_MIN
        private set

    /** 结束标记。 */
    var over: Boolean = false
        private set

    /** 已经落了几手。存档判断「是不是一笔没动」用。 */
    var moves: Int = 0
        private set

    /**
     * 锤子数量。**刷新全场最大值奖励一把，可以攒着**。
     *
     * 用在哪：敲掉盘上任意一颗不想要的棋子，不参与合并、不加分。
     * 上限是防止存档被改出一个荒唐值；正常一局十几把已经很多了。
     */
    var hammers: Int = 0
        private set

    /** 锤子上限。攒到这么多就不再给了，免得玩家靠攒锤子躺过难关。 */
    private val maxHammers = 99

    /**
     * 候补队列：`cand[0]` 是下一颗要落子的，`cand[1]` 是后面那颗。
     *
     * **不能由玩家挑**（用户 2027-01-02 明确）—— 跟俄罗斯方块一样，
     * 系统按顺序发，玩家只能决定往哪一列放。以前两格都能点、能互相切换，
     * 等于把「发牌」变成了一道选择题。
     */
    private val cand = LongArray(2)

    init {
        reset()
    }

    fun at(c: Int, r: Int): Long = g[c][r]

    /** 第 [i] 格候补。`0` 是接下来要落的那颗。 */
    fun candidate(i: Int): Long = cand[i]

    /**
     * 测试用：当前 `maxEver` 下候补会铺开的档位（从小到大）。
     *
     * 生产代码不调 —— 但档位规则是用户逐条定死的，必须能被精确断言，
     * 不能靠「多抽几次看看出现哪些值」那种间接且会随局面变化的办法。
     */
    fun tierValues(): List<Long> {
        val n = tierCount()
        val out = ArrayList<Long>(n)
        var v = minTile
        for (i in 0 until n) {
            out.add(v)
            if (v >= CAP / 2) break
            v *= 2
        }
        return out
    }

    /**
     * 测试用：重新灌发牌脚本。
     *
     * 为什么不能只靠构造参数：开局 [reset] 要发两张候补，脚本头两个值当场就被取走了。
     * 「摆一个盘面再从中间接着走」的测试，如果不重新灌，第二步拿到的是随机数，
     * 断言就会时红时绿。生产代码不调这个。
     */
    fun useScript(vararg v: Long) {
        scripted = ArrayDeque(v.toList())
    }

    // ---------- 开局 ----------

    fun reset() {
        for (c in 0 until cols) java.util.Arrays.fill(g[c], EMPTY)
        score = 0L
        maxEver = 0L
        minTile = START_MIN
        over = false
        moves = 0
        hammers = 0
        cand[0] = pick()
        cand[1] = pick()
    }

    /**
     * 发一个候补数字：**多档加权随机**。
     *
     * 用户要求「跟俄罗斯方块一样随机」—— 也就是说两张卡应该是两个独立抽出来的数，
     * 而不是同一个数反复出现。
     *
     * ## 以前为什么不像随机
     *
     * 老写法只有两档：`minTile` 七成、`minTile * 2` 三成。于是两张卡有
     * 0.7² + 0.3² = **58%** 的概率完全一样 —— 玩家连点几下都在推同一个数，
     * 看起来就是「根本是固定的」。
     *
     * ## 现在的取法（用户 2027-01-02 定的口径）
     *
     * 从 `minTile` 起往上铺 [MIN_TIERS]..[MAX_TIERS] 档，按 [TIER_WEIGHTS] 加权抽一个。
     *
     * - **开局只有 2 和 4** 两档；
     * - 随着 `maxEver` 变大，档数一档一档加上来，**最多 6 档**；
     * - 顶档固定比全场最大数**小 8 档**（小 256 倍），见 [TIER_GAP]。
     *
     * 相邻档权重只差几档，所以「小数字偏多」和「不会老出同一个数」同时成立。
     */
    private fun pick(): Long {
        scripted?.removeFirstOrNull()?.let { return it }
        val tiers = tierCount()
        var total = 0
        for (i in 0 until tiers) total += TIER_WEIGHTS[i]
        var roll = rng.nextInt(total)
        var v = minTile
        for (i in 0 until tiers) {
            if (roll < TIER_WEIGHTS[i]) return v.coerceAtMost(CAP)
            roll -= TIER_WEIGHTS[i]
            // 再往上翻就要溢出 CAP 了，直接停在最高档
            if (v >= CAP / 2) return CAP
            v *= 2
        }
        return minTile
    }

    /**
     * 候补要铺开几档（[MIN_TIERS]..[MAX_TIERS]）。
     *
     * 顶档 = `maxEver / 2^[TIER_GAP]` = 最大数 / 256，从 `minTile` 往下数到它为止。
     * 一局刚开始 `maxEver` 还是 0，就只给 2 和 4 两档 —— 上手不能一上来就见到大数。
     */
    private fun tierCount(): Int {
        if (maxEver <= 0L) return MIN_TIERS
        // 先除再乘，避免 maxEver 接近 CAP 时溢出
        val top = maxEver shr TIER_GAP
        var n = 1
        var t = minTile
        while (n < MAX_TIERS && t <= CAP / 2 && t * 2 <= top) {
            t *= 2
            n++
        }
        return if (n < MIN_TIERS) MIN_TIERS else n
    }

    // ---------- 落子 ----------

    /**
     * 把队首候补推进第 [col] 列，然后队列左移一格、末尾补一颗新的。
     *
     * 落子用的是 `cand[0]` —— 玩家没有选择权，只能决定坎哪一列。
     *
     * @return 是否真的落了子（`over` 或列号非法返回 false）。
     */
    fun place(col: Int): Boolean {
        if (over || col !in 0 until cols) return false
        val lr = push(col, cand[0])
        resolve(col, lr)
        cand[0] = cand[1]
        cand[1] = pick()
        moves++
        over = computeOver()
        return true
    }

    /**
     * 从下面推进一颗，返回它落在第几行（列里现在有几颗，它就落在第几行）。
     *
     * ## 数字贴顶，空位沉底
     *
     * 第 0 行是最上面，第 `rows-1` 行是最下面。列里的数字**贴着顶部堆叠**，
     * 空位永远留在下面 ——「从下面推进来」= 把这颗接在栈尾，整列往上顶一格。
     *
     * 接完超过 `rows` 颗时，栈头那颗（第 0 行、最早放进来的）被挤掉 ——
     * 挤掉不算输，这是玩法的一部分。
     *
     * ⚠ 这里被改成「贴着底部堆叠」过一次（0.2.64），玩家立刻报
     * 「也没有位移到最上面」—— 数字积在下面、上面空一片，跟这个游戏的
     * 长相完全不同。改方向时**以用户看到的为准**，不要凭"从下往上推"字面推断。
     */
    private fun push(c: Int, v: Long): Int {
        val col = g[c]
        // stack 按**从上到下**取，尾部是最新的那颗
        val stack = ArrayList<Long>(rows + 1)
        for (i in 0 until rows) if (col[i] != EMPTY) stack.add(col[i])
        stack.add(v)
        if (stack.size > rows) stack.removeAt(0)
        for (i in 0 until rows) col[i] = if (i < stack.size) stack[i] else EMPTY
        return stack.size - 1
    }

    /**
     * 合并 + 连锁 + 淘汰，直到盘面稳定。
     *
     * @param lc 落点列
     * @param lr 落点行（合并结果优先留在这里）
     * @return 这一手有没有发生过合并
     */
    private fun resolve(lc: Int, lr: Int): Boolean {
        var merged = false
        var guard = 0
        var row = lr
        // 连锁**只从落点出发**：合出来的数正好和它的邻居相等，才算下一轮。
        //
        // 这里曾经写成「落点没得合就 findAnyGroup() 扫全盘」——
        // 结果是往第 3 列丢一颗，第 1 列和第 5 列上毫不相干的相同数字自己合掉了，
        // 玩家看到的就是「小数字莫名其妙没了」。
        // 远处那些格子他根本没碰，凭什么动它。
        //
        // ## 每合一次就收拢一次（"没有连续合成"就是缺这一步）
        //
        // 合并会把组里几颗清空、只留一颗，**留下空洞**。贴着顶部排的列里，
        // 空洞下方那颗和结果之间隔着一格空白 —— 上下左右不通，连不出第二组。
        // 于是「合出 8，上面还有一颗 8」这种最常见的连锁永远不发生。
        //
        // 所以每合一次立刻 [repack]，结果掉到第 0 行（贴顶），上面那颗紧挨着它，
        // 下一轮就能继续合 —— 这才是玩家要的连续合成。
        //
        // 每次合并至少吃掉两颗、只留一颗，所以循环一定收敛；
        // guard 只是逻辑写错时不把界面卡死。
        while (guard++ < 1000) {
            val grp = groupAt(lc, row)
            if (grp.size < 2) break
            mergeGroup(grp, row * cols + lc)
            merged = true
            repack()
            // 收拢之后这一列剩下的数字全部贴着顶部，结果就在最下面那颗
            row = countIn(lc) - 1
            if (row < 0) break
        }
        // 收拢（repack）会改变行列位置，可能把两颗同值**顶到同一行相邻**。
        // 这一步专门处理那种局面 —— 用户报「一行有连在一起的两个 64K 居然没合成」，
        // 根因就是上一轮只从落点往外连锁，别处凑成的同值没人管。
        if (sweepMerge()) merged = true
        // 淘汰放在最后做一次，保证"一手最多抬一档"。
        // cull 会清掉小数字再 repack，可能又凑出新的相邻同值 → 再扫一遍。
        if (cull()) {
            if (sweepMerge()) merged = true
        }
        return merged
    }

    /**
     * 全盘扫一遍：**任何**上下左右相邻的同值都合成掉，直到盘面没有可合为止。
     *
     * ## 为什么必须有这一步
     *
     * 连锁只从落点出发是对的（否则玩家没碰的地方会自己变，见 [resolve] 的注释），
     * 但**收拢和淘汰会移动棋子**：两列各自往上收，原本一上一低的两颗同值
     * 可能正好被顶到同一行、左右相邻。那时它们确实挨在一起、按规则就该合，
     * 可落点附近早就没得合了，没人去看它们 —— 玩家看到的就是「明明连着却不合」。
     *
     * 所以一手棋的收尾要补一次全局清扫。正常局面下这一步什么都不做
     * （因为每一步结束时盘面都是"没有相邻同值"的状态），它只在收拢/淘汰
     * 把棋子挪到一起时才生效。
     *
     * @return 有没有合过。
     */
    private fun sweepMerge(): Boolean {
        var any = false
        var guard = 0
        // 每次合并至少少一颗，45 格的盘最多也就几十次；guard 只防逻辑写错死循环
        while (guard++ < 500) {
            var found: List<Int>? = null
            outer@ for (c in 0 until cols) {
                for (r in 0 until rows) {
                    if (g[c][r] == EMPTY) continue
                    val grp = groupAt(c, r)
                    if (grp.size >= 2) {
                        found = grp
                        break@outer
                    }
                }
            }
            val grp = found ?: break
            mergeGroup(grp, grp[0])
            any = true
            repack()
        }
        return any
    }

    /** 和 (c,r) 上下左右连通且数值相同的所有格子，编码成 `r * cols + c`。 */
    private fun groupAt(c: Int, r: Int): List<Int> {
        if (c !in 0 until cols || r !in 0 until rows) return emptyList()
        val v = g[c][r]
        if (v == EMPTY) return emptyList()
        val start = r * cols + c
        val seen = HashSet<Int>()
        val out = ArrayList<Int>()
        val q = ArrayDeque<Int>()
        q.addLast(start)
        seen.add(start)
        while (q.isNotEmpty()) {
            val k = q.removeFirst()
            out.add(k)
            val cc = k % cols
            val rr = k / cols
            for (d in DIRS) {
                val nc = cc + d[0]
                val nr = rr + d[1]
                if (nc !in 0 until cols || nr !in 0 until rows) continue
                if (g[nc][nr] != v) continue
                val nk = nr * cols + nc
                if (seen.add(nk)) q.addLast(nk)
            }
        }
        return out
    }

    /**
     * 合成一颗。`prefer` 是落点（`r * cols + c`），不在组里就取组里最靠上的那格。
     *
     * **这里不 cull**：淘汰挪到 [resolve] 收尾做一次，保证一手最多抬一档。
     * 但 repack 由 [resolve] 每合一次调一次 —— 不收拢就连锁不起来。
     */
    private fun mergeGroup(cells: List<Int>, prefer: Int) {
        val k0 = cells[0]
        val v = g[k0 % cols][k0 / cols]
        val nv = grow(v, cells.size)
        for (k in cells) g[k % cols][k / cols] = EMPTY
        val tgt = if (prefer >= 0 && cells.contains(prefer)) prefer else k0
        g[tgt % cols][tgt / cols] = nv
        score += nv
        if (nv > maxEver) {
            maxEver = nv
            // 刷新全场最大值 → 奖励一把锤子，可以攒着一次用几把
            if (hammers < maxHammers) hammers++
        }
    }

    // ---------- 重排与淘汰 ----------

    /**
     * 每列都把数字贴着**顶部**排，空位沉到下面（用户原话「下面的上移」）。
     *
     * 和 [push] 同一个重力方向，两边必须一致。合并会留下空洞，全靠这一步收拢。
     */
    private fun repack() {
        for (c in 0 until cols) {
            val tiles = ArrayList<Long>(rows)
            for (r in 0 until rows) if (g[c][r] != EMPTY) tiles.add(g[c][r])
            for (r in 0 until rows) g[c][r] = if (r < tiles.size) tiles[r] else EMPTY
        }
    }

    /** 第 [c] 列现在有几颗（贴顶排，所以最下面那颗就在 `数量-1` 行）。 */
    private fun countIn(c: Int): Int {
        var n = 0
        for (r in 0 until rows) if (g[c][r] != EMPTY) n++
        return n
    }

    /**
     * 抬一档最小数并把更小的清掉。**一手棋最多抬一档**。
     *
     * ## 为什么必须限一档
     *
     * 早期版本一次多合会把 maxEver 直接顶上去好几档，于是同一步里
     * `minTile` 连抬三次（2 → 4 → 8 → 16），盘上所有小数字一次性被清空。
     * 玩家看到的就是「明显小数字也没了」—— 合并本身是好事，不该有这种副作用。
     *
     * 限一档之后，一手棋最多清掉一档小数字，节奏是玩家能跟上的。
     * 下一手还会继续尝试往上抬（`minTile` 已经落后于 maxEver），所以不会漏掉。
     *
     * @return 档位有没有真的抬起来。
     */
    private fun cull(): Boolean {
        val want = maxOf(START_MIN, pow2Floor(maxEver / CULL_DIV))
        if (want <= minTile) return false
        minTile = minTile * 2
        var removed = false
        for (c in 0 until cols) {
            for (r in 0 until rows) {
                val v = g[c][r]
                if (v != EMPTY && v < minTile) {
                    g[c][r] = EMPTY
                    removed = true
                }
            }
        }
        if (removed) repack()
        return true
    }

    // ---------- 结束判定 ----------

    /**
     * 结束 = 盘面全满 **且** 两个候补推进任何一列都合不出东西。
     *
     * 「全满」必须一起判：满着照样能推（顶上一颗掉出去），
     * 所以单纯满了不能算死。
     */
    private fun computeOver(): Boolean {
        for (c in 0 until cols) {
            for (r in 0 until rows) if (g[c][r] == EMPTY) return false
        }
        for (i in 0..1) {
            val v = cand[i]
            for (c in 0 until cols) if (wouldMerge(c, v)) return false
        }
        return true
    }

    /** 在副本上推一手，看会不会合出东西。真实盘面不动。 */
    private fun wouldMerge(c: Int, v: Long): Boolean {
        val sim = simCopy()
        val lr = sim.push(c, v)
        return sim.resolve(c, lr)
    }

    /** 复刻一个同样尺寸、同样盘面的临时实例，用于推演。用独立的随机源，不扰动本局的发牌。 */
    private fun simCopy(): MergeFall {
        val s = MergeFall(cols, rows, kotlin.random.Random(0))
        for (c in 0 until cols) System.arraycopy(g[c], 0, s.g[c], 0, rows)
        s.score = score
        s.maxEver = maxEver
        s.minTile = minTile
        s.cand[0] = cand[0]
        s.cand[1] = cand[1]
        return s
    }

    // ---------- 锤子 ----------

    /**
     * 用一把锤子敲掉 `(c, r)` 那颗棋。
     *
     * ## 为什么敲掉之后要重排但**不合并**
     *
     * 锤子是「我主动清掉一个碍事的东西」，不是「顺便再合一把」。
     * 敲完自动合的话，玩家敲掉一颗 2 结果旁边两颗 4 自己合了，
     * 会觉得工具不受自己控制。所以这里只挖空 + 贴顶重排。
     *
     * 敲掉之后盘面可能从满变不满，`over` 要重算 —— 否则玩家敲开一格
     * 却还是死局弹窗。
     *
     * @return 真的敲掉了（没锤子 / 格子是空的 / 坐标非法 返回 false）。
     */
    fun smash(c: Int, r: Int): Boolean {
        if (hammers <= 0) return false
        if (c !in 0 until cols || r !in 0 until rows) return false
        if (g[c][r] == EMPTY) return false
        g[c][r] = EMPTY
        hammers--
        repack()
        over = computeOver()
        moves++
        return true
    }

    // ---------- 存档 ----------

    /**
     * 格式：`MF3|cols|rows|score|maxEver|minTile|hammers|0|候选1,候选2|列0/列1/.../列N`
     *
     * 列里放的是**从上往下**的非零值，逗号分隔，空格子直接省略。
     * 全空列就是空串 —— `"a//b".split('/')` 在 Kotlin 里保留中间的空段，读得回来。
     *
     * 第 8 段（原「当前选中哪个候补」）现在恒为 `0`，纯粹为了保住段数：
     * 0.2.67 起候补不能手动选，两格改成顺序队列，这个字段已经没有意义。
     * 留着它只为了让手上正在玩的 MF3 存档不作废。
     *
     * 从 MF2 升到 MF3 是为了装 `hammers`（锤子）。**老存档直接不认**，
     * 由上层开新局 —— 那时候锤子还不存在，硬读出来等于给玩家白送或白扣道具。
     */
    fun serialize(): String {
        val sb = StringBuilder("MF3")
        sb.append('|').append(cols).append('|').append(rows)
        sb.append('|').append(score).append('|').append(maxEver).append('|').append(minTile)
        sb.append('|').append(hammers)
        sb.append("|0")   // 原 active 段，恒 0，只为保住段数（见上方格式说明）
        sb.append('|').append(cand[0]).append(',').append(cand[1])
        sb.append('|')
        for (c in 0 until cols) {
            if (c > 0) sb.append('/')
            // 按行位置写：空行留成空串。错开一格也要原样存回去。
            // 曾经只写非零值（跳过空格），结果底部堆叠的一列读回来变成顶部对齐，
            // 一读档整列数字就跳到顶上 —— 看着跟"存档坏了"一样。
            var lastFilled = -1
            for (r in 0 until rows) if (g[c][r] != EMPTY) lastFilled = r
            // 末尾的空格不用写（读档时会补 0）
            val sbCol = StringBuilder()
            for (r in 0..lastFilled) {
                if (r > 0) sbCol.append(',')
                val v = g[c][r]
                if (v != EMPTY) sbCol.append(v)
            }
            sb.append(sbCol)
        }
        return sb.toString()
    }

    /** 读档。尺寸对不上、字段坏了一律返回 false，由调用方开新局。 */
    fun deserialize(s: String): Boolean {
        val parts = s.split('|')
        // 9 个头部字段 + 1 个把所有列用 `/` 连起来的字段 = 10 段。
        // 这里曾经写成 `8 + cols`，于是任何合法存档都读不回来（cols=5 时要求 13 段）。
        if (parts.size != 10 || parts[0] != "MF3") return false
        if (parts[1].toIntOrNull() != cols || parts[2].toIntOrNull() != rows) return false
        val sc = parts[3].toLongOrNull() ?: return false
        val me = parts[4].toLongOrNull() ?: return false
        val mt = parts[5].toLongOrNull() ?: return false
        val hm = parts[6].toIntOrNull() ?: return false
        val ac = parts[7].toIntOrNull() ?: return false
        if (sc < 0 || me < 0 || mt < 2 || hm < 0 || ac !in 0..1) return false

        val cv = parts[8].split(',')
        if (cv.size != 2) return false
        val c0 = cv[0].toLongOrNull() ?: return false
        val c1 = cv[1].toLongOrNull() ?: return false
        if (c0 <= 0 || c1 <= 0) return false

        val colsData = parts[9].split('/')
        if (colsData.size != cols) return false
        val loaded = Array(cols) { LongArray(rows) }
        for (c in 0 until cols) {
            val raw = colsData[c]
            if (raw.isBlank()) continue
            val vals = raw.split(',')
            if (vals.size > rows) return false
            for ((r, t) in vals.withIndex()) {
                // 空串 = 这一行是空格（见 serialize 按位置写）
                if (t.isBlank()) continue
                val v = t.trim().toLongOrNull() ?: return false
                if (v <= 0) return false
                loaded[c][r] = v
            }
        }

        for (c in 0 until cols) System.arraycopy(loaded[c], 0, g[c], 0, rows)
        score = sc
        maxEver = me
        minTile = mt
        hammers = hm.coerceIn(0, maxHammers)
        // `ac`（原 active 段）读到了但不用：候补现在是顺序队列，没有选中态
        cand[0] = c0
        cand[1] = c1
        moves = 1 // 有盘面就说明走过的路不止一步，这里只要「非空」
        over = computeOver()
        return true
    }

    private val DIRS = arrayOf(intArrayOf(0, -1), intArrayOf(0, 1), intArrayOf(-1, 0), intArrayOf(1, 0))

    /** 盘上一共有多少颗。测试和推演用。 */
    fun tileCount(): Int {
        var n = 0
        for (c in 0 until cols) for (r in 0 until rows) if (g[c][r] != EMPTY) n++
        return n
    }
}
