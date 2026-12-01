package com.qr2017.game.sokoban

/**
 * 推箱子的规则层。纯 Kotlin，不碰 Android。
 *
 * 棋盘用字符串数组描述，字符含义见 [TILE_*]。
 * 关卡内置，不做运行时生成 —— 推箱子的关卡是"设计"出来的，
 * 随机生成出来的十有八九无解，而且毫无美感。
 *
 * **一次只能推一个箱子**，不能拉、不能推两个。这是推箱子唯一的规则，
 * 也是最容易写错的地方：手上推着箱子往后退，人应该停住（推不是拉）。
 */
class Sokoban(level: Array<String>) {

    companion object {
        const val WALL = '#'
        const val FLOOR = ' '
        const val BOX = '$'
        const val BOX_ON_GOAL = '*'
        const val GOAL = '.'
        const val PLAYER = '@'
        const val PLAYER_ON_GOAL = '+'
    }

    val rows: Int = level.size
    val cols: Int = level.maxOf { it.length }

    /** 每格是不是墙。用扁平布尔数组，判定比每次比字符快，也不会漏掉边界补位。 */
    private val wall = BooleanArray(rows * cols)
    /** 每格是不是目标点。 */
    private val goal = BooleanArray(rows * cols)
    /** 箱子位置。 */
    private val boxes = HashSet<Int>()
    /** 玩家位置。 */
    var player: Int = -1
        private set

    /** 步数（只算真的动了）。 */
    var moves = 0
        private set

    /** 推动箱子的次数，用来给更细的成绩。 */
    var pushes = 0
        private set

    init {
        require(level.isNotEmpty()) { "关卡不能为空" }
        for (r in 0 until rows) {
            val line = level[r]
            for (c in 0 until cols) {
                // 短行用空格补齐（关卡文本通常右侧不带空格）
                val ch = if (c < line.length) line[c] else FLOOR
                val i = r * cols + c
                when (ch) {
                    WALL -> wall[i] = true
                    BOX -> boxes.add(i)
                    BOX_ON_GOAL -> {
                        boxes.add(i)
                        goal[i] = true
                    }
                    GOAL -> goal[i] = true
                    PLAYER -> player = i
                    PLAYER_ON_GOAL -> {
                        player = i
                        goal[i] = true
                    }
                }
            }
        }
        require(player >= 0) { "关卡里没有玩家（@）" }
        require(boxes.isNotEmpty()) { "关卡里没有箱子（\$）" }
        // 箱子数必须等于目标数，否则永远推不完
        val goalCount = goal.count { it }
        require(boxes.size == goalCount) {
            "箱子 ${boxes.size} 个，目标 $goalCount 个 —— 数量不等就永远解不开"
        }
    }

    /**
     * 开局快照。
     *
     * 放在 init 之后立刻抓，**不重新解析关卡字符串** ——
     * 那样调用方必须把原文一直留着，多存一份就多一个可能对不上的地方。
     * 位置也要紧贴 init：属性初始化器按源码顺序执行，
     * 放得离 init 太远，以后有人在中间插一个属性就可能抓到空快照。
     */
    private val initialBoxes: Set<Int> = boxes.toSet()
    private val initialPlayer: Int = player

    fun isWall(i: Int): Boolean = i in 0 until rows * cols && wall[i]

    fun isGoal(i: Int): Boolean = i in 0 until rows * cols && goal[i]

    fun hasBox(i: Int): Boolean = boxes.contains(i)

    fun boxCount(): Int = boxes.size

    fun goalCount(): Int = goal.count { it }

    /** 已在目标点上的箱子数。 */
    fun boxesOnGoal(): Int = boxes.count { goal[it] }

    /** 全部箱子都在目标点上。 */
    fun isSolved(): Boolean = boxes.all { goal[it] }

    private fun rowOf(i: Int) = i / cols

    /**
     * 往某个方向走一步。
     *
     * @param dr 行增量（-1 上 / 1 下 / 0 不动）
     * @param dc 列增量（-1 左 / 1 右 / 0 不动）
     * @return 真的动了才 true。
     */
    fun step(dr: Int, dc: Int): Boolean {
        if (dr == 0 && dc == 0) return false
        val r = rowOf(player)
        val c = player % cols
        val nr = r + dr
        val nc = c + dc
        if (nr !in 0 until rows || nc !in 0 until cols) return false
        val next = nr * cols + nc
        if (wall[next]) return false

        if (boxes.contains(next)) {
            // 前面是箱子：得有空间把箱子推过去
            val br = nr + dr
            val bc = nc + dc
            if (br !in 0 until rows || bc !in 0 until cols) return false
            val beyond = br * cols + bc
            if (wall[beyond]) return false
            if (boxes.contains(beyond)) return false   // 两个箱子顶着，推不动

            boxes.remove(next)
            boxes.add(beyond)
            player = next
            moves++
            pushes++
            return true
        }

        player = next
        moves++
        return true
    }

    /** 按方向名走一步，给键盘用。 */
    fun stepByName(dir: String): Boolean = when (dir) {
        "up" -> step(-1, 0)
        "down" -> step(1, 0)
        "left" -> step(0, -1)
        "right" -> step(0, 1)
        else -> false
    }

    fun reset() {
        boxes.clear()
        boxes.addAll(initialBoxes)
        player = initialPlayer
        moves = 0
        pushes = 0
    }

    /**
     * 「已经推死」的判定 —— 箱子被推进墙角，这一关就再也过不去了。
     *
     * 只查最明显的两种：角落，以及**贴墙且墙线方向上没有目标**。
     * 更复杂的死锁（箱子互相挡）不查 —— 查不准反而会误报，
     * 玩家明明还有解却被提示"死局"，那比不提示更糟。
     */
    fun isDeadlocked(): Boolean {
        for (b in boxes) {
            if (goal[b]) continue
            val r = rowOf(b)
            val c = b % cols
            val up = isWall((r - 1) * cols + c)
            val down = isWall((r + 1) * cols + c)
            val left = isWall(r * cols + (c - 1))
            val right = isWall(r * cols + (c + 1))
            // 角落：上下都堵 / 左右都堵，只要再有一个方向堵就是死角
            val corner = (up || down) && (left || right)
            if (corner) return true

            // 贴水平墙：箱子所在行上下有一侧是墙，且这一整行没有目标点
            if ((up || down) && !rowHasGoal(r)) return true
            // 贴垂直墙：左右有一侧是墙，且这一整列没有目标点
            if ((left || right) && !colHasGoal(c)) return true
        }
        return false
    }

    private fun rowHasGoal(r: Int) = (0 until cols).any { goal[r * cols + it] }

    private fun colHasGoal(c: Int) = (0 until rows).any { goal[it * cols + c] }

    /** 盘面指纹，给"悔棋"或重复局面检测用。 */
    fun signature(): String =
        boxes.sorted().joinToString(",") + "|" + player
}
