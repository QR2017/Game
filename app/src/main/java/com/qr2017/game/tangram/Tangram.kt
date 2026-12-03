package com.qr2017.game.tangram

/**
 * 七巧板。纯 Kotlin，不碰 Android。
 *
 * ## 坐标系
 *
 * 目标正方形边长 **8 个半格**（= 4 个标准单位）。所有顶点都是 **0..8 的整数**，
 * 旋转 90° 就是 `(x, y) → (-y, x)`，**整数进去整数出来** ——
 * 这一点是整个实现的地基：判定不需要浮点容差，不会出现"看着对齐了但差 0.3"。
 *
 * ## 七块
 *
 * ```
 *  0────────8  ← y=0
 *  │＼    ／│
 *  │  ＼／  │
 *  │  ／＼  │
 *  │／    ＼│
 *  0────────8  ← y=8
 * ```
 *
 * 面积：两个大三角各 16、中三角 8、正方形 8、平行四边形 8、两个小三角各 4，
 * 合计 **64 = 8×8**，正好铺满。
 *
 * ## 目标解是解出来的，不是手摆的
 *
 * 手写坐标第一次算出来面积只有 15，还有一块退化成了一条线 —— 肉眼看不出。
 * 后来用穷举求解器（枚举旋转/镜像 + 半格放置 + Sutherland–Hodgman 求交面积）
 * 证明**恰好一个解**，再拿它当基准。
 *
 * ## 判定
 *
 * 每块的状态是「平移 + 旋转 + 翻转」。判定"这块归位了"=
 * **当前顶点集合与目标顶点集合完全相同**（排序后逐个比较）。
 * 顶点顺序会随旋转/翻转变化，所以比的是集合，不是序列。
 */
class Tangram {

    companion object {
        /** 边长（半格数）。 */
        const val SIZE = 8

        /** 块数。 */
        const val N = 7

        /** 总格数，测试验守恒用。 */
        const val AREA = SIZE * SIZE

        /**
         * 每块的目标顶点，半格整数坐标，**y 向下**。
         *
         * 面积按顶点顺序的鞋带公式算：16 / 16 / 8 / 8 / 8 / 4 / 4 = 64。
         */
        val SOLUTION: List<List<IntArray>> = listOf(
            // 0 大三角（上）：斜边贴 y=0，直角在 (4,4)
            listOf(intArrayOf(0, 0), intArrayOf(8, 0), intArrayOf(4, 4)),
            // 1 大三角（右）：斜边贴 x=8
            listOf(intArrayOf(8, 0), intArrayOf(8, 8), intArrayOf(4, 4)),
            // 2 中三角（左下）
            listOf(intArrayOf(0, 8), intArrayOf(4, 8), intArrayOf(0, 4)),
            // 3 正方形（中间，转了 45°）
            listOf(intArrayOf(0, 4), intArrayOf(2, 2), intArrayOf(4, 4), intArrayOf(2, 6)),
            // 4 平行四边形（右下）
            listOf(intArrayOf(2, 6), intArrayOf(6, 6), intArrayOf(8, 8), intArrayOf(4, 8)),
            // 5 小三角（中下）
            listOf(intArrayOf(6, 6), intArrayOf(2, 6), intArrayOf(4, 4)),
            // 6 小三角（左上）
            listOf(intArrayOf(0, 4), intArrayOf(0, 0), intArrayOf(2, 2))
        )

        /** 每块的名字，界面拿来显示"哪块还没放好"。 */
        val NAMES: List<String> = listOf(
            "大三角", "大三角", "中三角", "正方形", "平行四边形", "小三角", "小三角"
        )

        /** 归一化：平移到最左上的顶点为 (0,0)。**不排序**，顶点顺序必须保留。 */
        fun norm(pts: List<IntArray>): List<IntArray> {
            val mx = pts.minOf { it[0] }
            val my = pts.minOf { it[1] }
            return pts.map { intArrayOf(it[0] - mx, it[1] - my) }
        }

        /** 顶点集合的指纹，用于判定"是否与目标重合"。 */
        fun key(pts: List<IntArray>): String =
            pts.map { "${it[0]},${it[1]}" }.sorted().joinToString(";")

        /** 鞋带公式，返回两倍面积（整数，不会有精度问题）。 */
        fun area2(pts: List<IntArray>): Int {
            var s = 0
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                s += a[0] * b[1] - b[0] * a[1]
            }
            return kotlin.math.abs(s)
        }
    }

    /** 每块的平移（半格）。 */
    val px = IntArray(N)
    val py = IntArray(N)

    /** 每块转了几个 90°。 */
    val rot = IntArray(N)

    /** 每块是否镜像过。只有平行四边形有手性，其余翻不翻都一样。 */
    val flip = BooleanArray(N)

    var moves = 0
        private set

    /**
     * 是否七块全归位。
     *
     * **不做缓存**。以前有个 `placedCache` + `solved` 字段，只在 `refresh()` 里更新，
     * 而 `refresh()` 只有 moveTo/rotate/mirror/shuffle/deserialize 会调 ——
     * 任何"直接改 px/rot 再断言"的路径（测试就是）拿到的都是过期值。
     * 一次判定是 7 个小数组的排序比较，实时算的量级完全可以接受，
     * 而缓存不同步是会咬人的（CI run 47066109571 红了一片就因为这个）。
     */
    val solved: Boolean get() = (0 until N).all { isPlaced(it) }

    private val targets: List<String> = SOLUTION.map { key(it) }

    /** 每块的本地形状 = 目标形状归一化。旋转/翻转都作用在它身上。 */
    private val local: List<List<IntArray>> = SOLUTION.map { norm(it) }

    init {
        shuffle()
    }

    /**
     * 打散：位置随机散开、朝向随机。
     *
     * 用 do-while 而不是「撞了就递归调自己」—— 递归版在理论上无限，
     * 而这里换个写法是零成本的。
     */
    fun shuffle() {
        val rnd = java.util.Random()
        do {
            for (i in 0 until N) {
                rot[i] = rnd.nextInt(4)
                flip[i] = rnd.nextBoolean()
                // **先定朝向再算包围盒**：大三角转 90° 后从 8×4 变 4×8，
                // 按转之前的包围盒放，y 能到 12 —— 块直接生到画布外面去了
                val pts = localFor(i)
                val w = pts.maxOf { it[0] }
                val h = pts.maxOf { it[1] }
                px[i] = if (w >= SIZE) 0 else rnd.nextInt(SIZE - w + 1)
                py[i] = if (h >= SIZE) 0 else rnd.nextInt(SIZE - h + 1)
            }
            // 开局正好是解的概率极低，但真要发生就没得玩了
        } while ((0 until N).all { isPlaced(it) })
        moves = 0
    }

    /** 某块当前的绝对顶点。 */
    fun current(i: Int): List<IntArray> {
        var t = local[i]
        if (flip[i]) t = t.map { intArrayOf(-it[0], it[1]) }
        repeat(rot[i].mod(4)) {
            t = t.map { p -> intArrayOf(-p[1], p[0]) }
        }
        t = norm(t)
        return t.map { intArrayOf(it[0] + px[i], it[1] + py[i]) }
    }

    /** 这块归位了吗。 */
    fun isPlaced(i: Int): Boolean = key(current(i)) == targets[i]

    fun placedCount(): Int = (0 until N).count { isPlaced(it) }

    // ---------- 操作 ----------

    /**
     * 移动一块。位置会被夹到画布内（顶点不能出界）。
     *
     * @return 位置是否真的变了
     */
    fun moveTo(i: Int, x: Int, y: Int): Boolean {
        if (i !in 0 until N) return false
        if (isPlaced(i)) return false         // 已归位的锁定，避免手抖碰歪
        val pts = localFor(i)
        val w = pts.maxOf { it[0] }
        val h = pts.maxOf { it[1] }
        val nx = x.coerceIn(0, SIZE - w)
        val ny = y.coerceIn(0, SIZE - h)
        if (nx == px[i] && ny == py[i]) return false
        px[i] = nx
        py[i] = ny
        moves++
        return true
    }

    /** 之后要按"当前朝向"算包围盒，用它而不是本地形状的原始包围盒。 */
    private fun localFor(i: Int): List<IntArray> = norm(current(i))

    /** 转 90°。已归位的块不动。 */
    fun rotate(i: Int): Boolean {
        if (i !in 0 until N || isPlaced(i)) return false
        rot[i] = (rot[i] + 1) % 4
        clampInside(i)
        moves++
        return true
    }

    /** 镜像。 */
    fun mirror(i: Int): Boolean {
        if (i !in 0 until N || isPlaced(i)) return false
        flip[i] = !flip[i]
        clampInside(i)
        moves++
        return true
    }

    /** 旋转/翻转后包围盒会变，可能跑出画布 —— 拉回来。 */
    private fun clampInside(i: Int) {
        val pts = localFor(i)
        val w = pts.maxOf { it[0] }
        val h = pts.maxOf { it[1] }
        px[i] = px[i].coerceIn(0, SIZE - w)
        py[i] = py[i].coerceIn(0, SIZE - h)
    }

    /** 点(i) 是否落在某块内 —— 界面判断"我点到的是哪一块"。 */
    fun hitTest(x: Float, y: Float): Int {
        // 从后往前：后画的在上面
        for (i in N - 1 downTo 0) {
            if (insidePoly(current(i), x, y)) return i
        }
        return -1
    }

    private fun insidePoly(pts: List<IntArray>, x: Float, y: Float): Boolean {
        var inside = false
        var j = pts.size - 1
        for (i in pts.indices) {
            val xi = pts[i][0].toFloat(); val yi = pts[i][1].toFloat()
            val xj = pts[j][0].toFloat(); val yj = pts[j][1].toFloat()
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    // ---------- 存档 ----------

    /** `px|py|rot|flip` 四组，每组 7 个。 */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(px.joinToString(",")).append('|')
        sb.append(py.joinToString(",")).append('|')
        sb.append(rot.joinToString(",")).append('|')
        sb.append((0 until N).joinToString(",") { if (flip[it]) "1" else "0" })
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 4) return false
        fun nums(str: String): IntArray? {
            val parts = str.split(',')
            if (parts.size != N) return null
            val out = IntArray(N)
            for ((i, v) in parts.withIndex()) out[i] = v.toIntOrNull() ?: return null
            return out
        }
        val nx = nums(p[0]) ?: return false
        val ny = nums(p[1]) ?: return false
        val nr = nums(p[2]) ?: return false
        val nf = nums(p[3]) ?: return false
        for (i in 0 until N) {
            if (nr[i] !in 0..3) return false
            if (nf[i] !in 0..1) return false
            if (nx[i] !in -SIZE..SIZE || ny[i] !in -SIZE..SIZE) return false
        }
        nx.copyInto(px); ny.copyInto(py); nr.copyInto(rot)
        for (i in 0 until N) flip[i] = nf[i] == 1
        // 存档里的块可能因为旋转后越界，读进来后统一夹一次
        for (i in 0 until N) clampInside(i)
        return true
    }
}
