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

        // 先抓快照再改盘面。**放在所有"能不能走"的判定后面**：
        // 撞墙/撞两个箱子这种原地不动的，不该进撤销栈 ——
        // 否则玩家按十次撤销都退不回去，还以为撤销坏了。
        if (boxes.contains(next)) {
            // 前面是箱子：得有空间把箱子推过去
            val br = nr + dr
            val bc = nc + dc
            if (br !in 0 until rows || bc !in 0 until cols) return false
            val beyond = br * cols + bc
            if (wall[beyond]) return false
            if (boxes.contains(beyond)) return false   // 两个箱子顶着，推不动

            pushSnap()
            boxes.remove(next)
            boxes.add(beyond)
            player = next
            moves++
            pushes++
            return true
        }

        pushSnap()
        player = next
        moves++
        return true
    }

    /** 记一步快照。超过 200 步就丢最老的 —— 一共几十步就能通关，200 够用。 */
    private fun pushSnap() {
        history.add(Snap(boxes.toSet(), player, moves, pushes))
        if (history.size > 200) history.removeAt(0)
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
        history.clear()
    }

    /**
     * 「已经推死」的判定。
     *
     * 三条都是**可证的**，不是猜的：
     * 1. 墙角：箱子上下有一侧是墙、左右有一侧是墙 —— 两个方向同时锁死。
     * 2. 贴水平墙且整行无目标：只要上下有一侧是墙，人就**永远站不到那一侧去推**，
     *    箱子此生只能在这一行左右滑。这一行没目标，就永远放不上目标点。
     * 3. 贴垂直墙且整列无目标：同理。
     *
     * 曾想过“贴墙不一定死”把它们删成只查墙角 —— 那是错的：
     * 箱子贴了墙就再也推不离那一行/列，是真死局，不是误报。
     * 真正会让玩家恼的误报是「箱子互相卡住」那种，这里**故意不查**：
     * 推箱子的死锁判定是 PSPACE 难题，查不全就会误报，
     * 宁可漏报也不能乱报 —— 误报会让人把还能救的局重开。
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

            // 墙角
            if ((up || down) && (left || right)) return true
            // 贴水平墙，且这一行没有目标点
            if ((up || down) && !rowHasGoal(r)) return true
            // 贴垂直墙，且这一列没有目标点
            if ((left || right) && !colHasGoal(c)) return true
        }
        return false
    }

    private fun rowHasGoal(r: Int) = (0 until cols).any { goal[r * cols + it] }

    private fun colHasGoal(c: Int) = (0 until rows).any { goal[it * cols + c] }

    /** 盘面指纹，给"悔棋"或重复局面检测用。 */
    fun signature(): String =
        boxes.sorted().joinToString(",") + "|" + player

    /**
     * 撤销用的历史。**只在推箱子这里加** ——
     * 它没有"撤销"真的很难玩：一次推错就可能把箱子推进死地，
     * 只能整关重来。而且它不像华容道/2048 那样能靠分数说话，
     * 推错一步的代价太高。
     *
     * 存的是"每步之前"的 (箱子集合, 玩家位置, 步数, 推动数)，
     * 撤销时整体换回。栈上限 200，防止玩疯了吃内存。
     */
    private data class Snap(val boxes: Set<Int>, val player: Int, val moves: Int, val pushes: Int)
    private val history = ArrayList<Snap>()

    fun canUndo(): Boolean = history.isNotEmpty()

    /** 撤销一步，成功返回 true。没有历史返回 false。 */
    fun undo(): Boolean {
        val s = history.removeLastOrNull() ?: return false
        boxes.clear()
        boxes.addAll(s.boxes)
        player = s.player
        moves = s.moves
        pushes = s.pushes
        return true
    }

    /**
     * 存档。格式：`箱1;箱2;...|玩家|步数|推动数`
     *
     * 存的是**格子下标**而不是整张地图 —— 地图在 [SokobanLevels] 里是常量，
     * 复制一份只会多一个可能不同步的东西。玩家换关后读错档才是真灾难。
     */
    fun serialize(): String {
        val sb = StringBuilder()
        boxes.sorted().joinTo(sb, ";")
        sb.append('|').append(player)
        sb.append('|').append(moves)
        sb.append('|').append(pushes)
        return sb.toString()
    }

    /**
     * 读档。**全部校验通过才动真身** —— 存档是可能被改坏或过期的
     * （改成新版改了关卡，旧档的箱子位置就跑到墙里了）。
     * 校验不过就保持原样返回 false，让调用方从新开局开始。
     */
    fun deserialize(s: String): Boolean {
        val parts = s.split('|')
        if (parts.size != 4) return false
        val newBoxes = HashSet<Int>()
        if (parts[0].isNotEmpty()) {
            for (t in parts[0].split(';')) {
                val i = t.toIntOrNull() ?: return false
                if (i !in 0 until rows * cols) return false
                if (wall[i]) return false
                newBoxes.add(i)
            }
        }
        val newPlayer = parts[1].toIntOrNull() ?: return false
        val newMoves = parts[2].toIntOrNull() ?: return false
        val newPushes = parts[3].toIntOrNull() ?: return false
        if (newPlayer !in 0 until rows * cols) return false
        if (wall[newPlayer]) return false
        // 箱子数和目标数不等说明这档是旧版关卡的，不能用
        if (newBoxes.size != goal.count { it }) return false
        if (newBoxes.contains(newPlayer)) return false

        boxes.clear()
        boxes.addAll(newBoxes)
        player = newPlayer
        moves = newMoves
        pushes = newPushes
        history.clear()
        return true
    }

    // ---------- 求解与提示 ----------

    /**
     * 抓一份求解器要用的只读快照。
     *
     * 求解跑在后台线程上，而玩家可能同时在按方向键 ——
     * 直接把 `this` 交给它就是数据竞争（`boxes` 是可变 HashSet，
     * 边遍历边改会抛 `ConcurrentModificationException`）。
     * 所以拷成不可变数组再交出去。
     */
    fun snapshot(): SokobanSolver.Board = SokobanSolver.Board(
        rows = rows,
        cols = cols,
        walls = wall.copyOf(),
        goals = goal.copyOf(),
        // sorted() 而不是「toIntArray() + sort()」：IntArray.sort() 是 Kotlin 1.4 才有的
        boxes = boxes.sorted().toIntArray(),
        player = player
    )
}
