package com.qr2017.game.snake

import kotlin.random.Random

enum class Dir { UP, DOWN, LEFT, RIGHT }

enum class SnakeState { PLAYING, WON, LOST }

/**
 * 贪吃蛇规则层。不碰任何 Android 类，才能用一行断言钉死行为。
 *
 * 蛇身用打包的下标（`r * cols + c`）而不是坐标对：一条 400 节的蛇
 * 用 Pair 就是 400 个对象，每帧还要遍历；用 Int 一个数组搞定。
 */
class Snake(val cols: Int = 20, val rows: Int = 20, private val rng: Random = Random.Default) {

    private val cells = cols * rows

    /** 蛇身，头在 index 0。 */
    private val body = ArrayList<Int>(cells)

    var dir: Dir = Dir.RIGHT
        private set

    var score = 0
        private set

    var state = SnakeState.PLAYING
        private set

    /** 食物的打包下标；-1 表示盘面已满。 */
    var food = -1
        private set

    /**
     * 待执行的转向队列。
     *
     * 为什么要队列而不是直接改 [dir]：一个 tick 内玩家可能连划两下
     * （座位颠一下就两次触摸事件）。直接改的话，「向右走时先按上再按左」
     * 会因为两次都基于"当前朝右"判断而丢掉左转，或者更糟 ——
     * 让蛇在中途掉头撞上自己。
     *
     * 队列还有个附带好处：连点三下不会攒成一堆拐弯，回来时蛇自己撞死。
     */
    // Kotlin 自带的 ArrayDeque（**不是 java.util.ArrayDeque**）：
    // 后者不支持下标访问也没有 removeAt，而这里两样都要用。
    // kotlin.collections.ArrayDeque 是纯 Kotlin 实现，任何 API 级别都可用。
    private val pending = ArrayDeque<Dir>()

    init {
        require(cols in 5..60) { "列数必须在 5..60 之间" }
        require(rows in 5..60) { "行数必须在 5..60 之间" }

        // 三节横放在中间，头朝右。跟诺基亚一样，一进游戏就能往前走。
        val r = rows / 2
        val c = cols / 2
        body.add(r * cols + c)
        body.add(r * cols + c - 1)
        body.add(r * cols + c - 2)
        spawnFood()
    }

    val length: Int get() = body.size

    /** 头所在的行列。 */
    fun headRow(): Int = body[0] / cols
    fun headCol(): Int = body[0] % cols

    /** 蛇身某一节的行列，index 0 是头。 */
    fun bodyAt(index: Int): Pair<Int, Int> {
        val v = body[index]
        return (v / cols) to (v % cols)
    }

    fun occupies(r: Int, c: Int): Boolean = (r * cols + c) in body

    fun foodAt(): Pair<Int, Int> = (food / cols) to (food % cols)

    /**
     * 请求转向。反向和同向都会被忽略。
     *
     * 校验用的是**队列末尾**而不是当前方向：连划「上、左」时，
     * 左转要跟"上"比（合法），跟当前方向"右"比就会被误判成掉头。
     */
    fun turn(d: Dir) {
        if (state != SnakeState.PLAYING) return
        if (pending.size >= 3) return
        val last = if (pending.isEmpty()) dir else pending.last()
        if (d == last) return
        if (isOpposite(d, last)) return
        pending.addLast(d)
    }

    /**
     * 走一步。
     *
     * @return 是否真的走了一步（已结束的局返回 false）。
     */
    fun step(): Boolean {
        if (state != SnakeState.PLAYING) return false

        if (pending.isNotEmpty()) dir = pending.removeAt(0)

        val head = body[0]
        var r = head / cols
        var c = head % cols
        when (dir) {
            Dir.UP -> r--
            Dir.DOWN -> r++
            Dir.LEFT -> c--
            Dir.RIGHT -> c++
        }

        if (r !in 0 until rows || c !in 0 until cols) {
            state = SnakeState.LOST
            return false
        }

        val next = r * cols + c
        val eating = next == food

        // 尾巴这一节在本步会移开，所以"走到尾巴上"不算撞自己 ——
        // 这是老玩家最常利用的一个技巧，判错了会被当成 bug。
        val tail = body[body.size - 1]
        val tailLeaves = !eating
        if (next in body && !(next == tail && tailLeaves)) {
            state = SnakeState.LOST
            return false
        }

        body.add(0, next)
        if (eating) {
            score++
            // 吃到了但放不下新食物 = 盘面满了 = 通关，不是死局
            if (!spawnFood()) state = SnakeState.WON
        } else {
            body.removeAt(body.size - 1)
        }
        return true
    }

    /**
     * 随机放食物，且必须避开蛇身。
     *
     * 先随机试 30 次（绝大多情况下 1 次就中），失败再全表扫。
     * 盘面快满时随机命中率极低，纯 `while (true)` 会**卡死在这里**，
     * 而那正好是通关前一瞬间。
     */
    private fun spawnFood(): Boolean {
        val occupied = HashSet<Int>(body.size * 2)
        for (v in body) occupied.add(v)
        if (occupied.size >= cells) {
            food = -1
            return false
        }
        repeat(30) {
            val k = rng.nextInt(cells)
            if (k !in occupied) {
                food = k
                return true
            }
        }
        for (k in 0 until cells) {
            if (k !in occupied) {
                food = k
                return true
            }
        }
        food = -1
        return false
    }

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(cols).append('|').append(rows).append('|')
        sb.append(score).append('|').append(state.name).append('|')
        sb.append(dir.name).append('|').append(food).append('|')
        body.joinTo(sb, ";")
        return sb.toString()
    }

    /**
     * 读档。**校验全部通过才动真身** ——
     * 半路失败的读档会把盘面搞成"一半新一半旧"，比直接不开还难查。
     */
    fun deserialize(s: String): Boolean {
        val parts = s.split('|')
        if (parts.size != 7) return false

        val c = parts[0].toIntOrNull() ?: return false
        val r = parts[1].toIntOrNull() ?: return false
        if (c != cols || r != rows) return false

        val sc = parts[2].toIntOrNull() ?: return false
        val st = SnakeState.values().firstOrNull { it.name == parts[3] } ?: return false
        val d = Dir.values().firstOrNull { it.name == parts[4] } ?: return false
        val f = parts[5].toIntOrNull() ?: return false

        if (parts[6].isEmpty()) return false
        val b = ArrayList<Int>(parts[6].length / 3 + 1)
        for (piece in parts[6].split(';')) {
            b.add(piece.toIntOrNull() ?: return false)
        }

        if (b.size < 3 || b.size > cells) return false
        if (b.any { it !in 0 until cells }) return false
        // 重合的两节意味着存档已损坏，接下去每步都会"撞自己"
        if (b.toSet().size != b.size) return false
        if (sc < 0 || sc > cells) return false
        if (f !in -1 until cells) return false
        if (f >= 0 && f in b) return false
        // 活着却没有食物 = 不可能的状态
        if (st == SnakeState.PLAYING && f < 0) return false

        body.clear()
        body.addAll(b)
        score = sc
        state = st
        dir = d
        food = f
        pending.clear()
        return true
    }

    /**
     * 只给测试用：把食物摆到指定格子。
     * 生产代码永远走 [spawnFood]，因为食物必须避开蛇身。
     */
    fun placeFoodAt(r: Int, c: Int): Boolean {
        val k = r * cols + c
        if (k !in 0 until cells) return false
        if (k in body) return false
        food = k
        return true
    }

    /**
     * 只给测试用：直接摆一条蛇。
     *
     * 名字带 ForTest 就是警告，生产代码不该调它 —— 真实对局永远从构造函数开始。
     */
    fun loadForTest(bodyCells: List<Int>, d: Dir, foodCell: Int): Boolean {
        if (bodyCells.size < 3) return false
        if (bodyCells.any { it !in 0 until cells }) return false
        if (bodyCells.toSet().size != bodyCells.size) return false
        if (foodCell in bodyCells) return false
        body.clear()
        body.addAll(bodyCells)
        dir = d
        food = foodCell
        score = bodyCells.size - 3
        state = SnakeState.PLAYING
        pending.clear()
        return true
    }

    private fun isOpposite(a: Dir, b: Dir): Boolean = when (a) {
        Dir.UP -> b == Dir.DOWN
        Dir.DOWN -> b == Dir.UP
        Dir.LEFT -> b == Dir.RIGHT
        Dir.RIGHT -> b == Dir.LEFT
    }
}