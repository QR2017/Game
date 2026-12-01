package com.qr2017.game.tetris

import kotlin.random.Random

/**
 * 七种方块。颜色只存索引，具体色值交给绘制层 ——
 * 规则层不该知道 RGB 是多少，测试也就不必关心。
 */
enum class Piece { I, O, T, S, Z, J, L }

/** 旋转方向。 */
enum class Spin { CW, CCW }

/**
 * 7-bag 随机器，单独成一个类。
 *
 * 为什么要拆出来：塞在 [Tetris] 里就只能"玩一局"间接验证它，
 * 而一局受盘面容量限制 —— 几块就堆满，根本凑不出足够长的抽样。
 * 写成独立的类，随机性本身就能被直接断言。
 */
class PieceBag(private val rng: Random = Random.Default) {

    private val bag = ArrayList<Piece>(7)

    /** 取下一块。袋空时打乱新的一袋。 */
    fun next(): Piece {
        if (bag.isEmpty()) {
            bag.addAll(Piece.values())
            bag.shuffle(rng)
        }
        return bag.removeAt(0)
    }

    /** 清掉当前袋。重开时用，避免把旧局剩下的块带进新局。 */
    fun reset() = bag.clear()
}

/**
 * 俄罗斯方块规则层。不碰任何 Android 类，一行断言就能钉死行为。
 *
 * 坐标系：`board[r][c]`，r 从上往下（0 = 顶），c 从左往右。
 * 方块形状用"4×4 包围盒里的格子列表"表示，旋转就是盒内转 90°。
 */
class Tetris(
    val cols: Int = 10,
    val rows: Int = 20,
    private val rng: Random = Random.Default
) {

    /** 棋盘，0 = 空，1..7 = 第几种颜色的方块。 */
    private val board = Array(rows) { IntArray(cols) }

    var score = 0
        private set
    var lines = 0
        private set
    var level = 1
        private set
    var over = false
        private set

    /** 当前方块：种类、旋转态、左上角在棋盘的位置。 */
    var cur: Piece = Piece.T
        private set
    var rot = 0
        private set
    var curR = 0
        private set
    var curC = 0
        private set

    /** 下一个方块，用来在界面上提示。 */
    var next: Piece = Piece.I
        private set

    /**
     * 7-bag 随机器。
     *
     * 纯随机取样的老问题是**可能连着给你五个 S**，玩家会觉得被针对。
     * 官方做法是把七种打乱成一袋依次取出，每七块保证各来一次。
     */
    private val bag = PieceBag(rng)

    init {
        require(cols in 4..20) { "列数必须在 4..20 之间" }
        require(rows in 8..40) { "行数必须在 8..40 之间" }
        next = bag.next()
        spawn()
    }

    // ---------- 形状 ----------

    companion object {
        /**
         * 每种方块的初始形状（4×4 包围盒内的格坐标）。
         * 用 SRS 的生成态，玩家学到的踢墙手感才是对的。
         */
        private val SPAWN: Map<Piece, List<Pair<Int, Int>>> = mapOf(
            Piece.I to listOf(1 to 0, 1 to 1, 1 to 2, 1 to 3),
            Piece.O to listOf(0 to 1, 0 to 2, 1 to 1, 1 to 2),
            Piece.T to listOf(0 to 1, 1 to 0, 1 to 1, 1 to 2),
            Piece.S to listOf(0 to 1, 0 to 2, 1 to 0, 1 to 1),
            Piece.Z to listOf(0 to 0, 0 to 1, 1 to 1, 1 to 2),
            Piece.J to listOf(0 to 0, 1 to 0, 1 to 1, 1 to 2),
            Piece.L to listOf(0 to 2, 1 to 0, 1 to 1, 1 to 2)
        )

        /** 每格多少分（乘等级）。一次消四行 800 是官方的量级。 */
        private val LINE_SCORE = intArrayOf(0, 100, 300, 500, 800)
    }

    /** 某种方块在某个旋转态下的格子。O 不旋转。 */
    private fun cellsOf(p: Piece, r: Int): List<Pair<Int, Int>> {
        var shape = SPAWN.getValue(p)
        // O 转了也一样，跳过省事，也避免把 O 转出包围盒
        if (p == Piece.O) return shape
        repeat(((r % 4) + 4) % 4) {
            // 顺时针 90°：(行, 列) -> (列, 3-行)
            shape = shape.map { (rr, cc) -> cc to (3 - rr) }
        }
        return shape
    }

    /** 当前方块落在棋盘上的绝对格坐标。 */
    fun currentCells(): List<Pair<Int, Int>> =
        cellsOf(cur, rot).map { (r, c) -> (curR + r) to (curC + c) }

    /** 棋盘格值（0 空，>0 已固定）。 */
    fun cellAt(r: Int, c: Int): Int =
        if (r in 0 until rows && c in 0 until cols) board[r][c] else 0

    // ---------- 生成 ----------

    /** 出新方块。放不下就是游戏结束。 */
    private fun spawn() {
        cur = next
        next = bag.next()
        rot = 0
        curR = 0
        // 水平居中。用包围盒中心算，不是用形状宽度算 ——
        // 形状宽度对 I 是 4、对 O 是 2，除以 2 会偏。
        curC = (cols - 4) / 2

        if (!canPlace(cur, rot, curR, curC)) {
            over = true
        }
    }

    /**
     * 能不能放在这里。
     *
     * 只检查"格子在盘内且未被占用"；**允许包围盒超出顶部**（r < 0），
     * 因为出生时方块上半部分本来就在屏幕外，官方也是这样。
     * 但底部必须检查，否则方块能穿到地板下面去。
     */
    private fun canPlace(p: Piece, r: Int, cr: Int, cc: Int): Boolean {
        for ((dr, dc) in cellsOf(p, r)) {
            val rr = cr + dr
            val ccc = cc + dc
            if (ccc < 0 || ccc >= cols) return false
            if (rr >= rows) return false
            if (rr >= 0 && board[rr][ccc] != 0) return false
        }
        return true
    }

    // ---------- 操作 ----------

    fun moveLeft(): Boolean = shift(0, -1)
    fun moveRight(): Boolean = shift(0, 1)
    fun moveDown(): Boolean = shift(1, 0)

    private fun shift(dr: Int, dc: Int): Boolean {
        if (over) return false
        if (!canPlace(cur, rot, curR + dr, curC + dc)) return false
        curR += dr
        curC += dc
        return true
    }

    /**
     * 旋转，带踢墙。
     *
     * 贴墙或贴地时硬转是放不进去的，玩家会以为"按键没反应"。
     * 依次尝试几个偏移，能塞就塞：这是 SRS 的核心手感，
     * 少了它，靠墙转块会非常难受。
     */
    fun rotate(dir: Spin): Boolean {
        if (over) return false
        val nr = if (dir == Spin.CW) (rot + 1) % 4 else (rot + 3) % 4
        // 先原地转，不行再左右各挪 1、2 格，最后试着往上一格
        val tries = listOf(0 to 0, 0 to -1, 0 to 1, 0 to -2, 0 to 2, -1 to 0)
        for ((dr, dc) in tries) {
            if (canPlace(cur, nr, curR + dr, curC + dc)) {
                rot = nr
                curR += dr
                curC += dc
                return true
            }
        }
        return false
    }

    /** 硬降：一路到底，然后立刻固定。 */
    fun hardDrop(): Int {
        if (over) return 0
        var d = 0
        while (canPlace(cur, rot, curR + 1, curC)) {
            curR++
            d++
        }
        score += d * 2
        lock()
        return d
    }

    /**
     * 时间到，方块下移一格；到底了就固定。
     *
     * @return 是否发生了固定（界面据此决定要不要播消除动画/音效）。
     */
    fun tick(): Boolean {
        if (over) return false
        if (canPlace(cur, rot, curR + 1, curC)) {
            curR++
            return false
        }
        lock()
        return true
    }

    /** 把当前方块焊进棋盘，消行、加分、出新块。 */
    private fun lock() {
        val color = cur.ordinal + 1
        for ((r, c) in currentCells()) {
            if (r in 0 until rows && c in 0 until cols) board[r][c] = color
        }
        clearLines()
        spawn()
    }

    private fun clearLines() {
        var cleared = 0
        // 从下往上扫，消掉一行后上方的整体下移，
        // 所以消完一行要**停在原地重扫**，不能直接往上走。
        var r = rows - 1
        while (r >= 0) {
            if (board[r].all { it != 0 }) {
                for (rr in r downTo 1) {
                    board[rr] = board[rr - 1].copyOf()
                }
                board[0] = IntArray(cols)
                cleared++
                // 不 r--，重新检查同一行（上面落下来的）
            } else {
                r--
            }
        }
        if (cleared > 0) {
            score += LINE_SCORE.getOrElse(cleared) { 800 } * level
            lines += cleared
            level = lines / 10 + 1
        }
    }

    /** 当前等级对应的下落间隔（毫秒）。等级越高越快，80ms 封顶。 */
    fun dropDelay(): Long = (800L - (level - 1) * 70L).coerceAtLeast(80L)

    /** 幽灵方块（硬降后落点的预览）的落点行。 */
    fun ghostRow(): Int {
        var r = curR
        while (canPlace(cur, rot, r + 1, curC)) r++
        return r
    }

    fun reset() {
        for (r in 0 until rows) board[r] = IntArray(cols)
        score = 0
        lines = 0
        level = 1
        over = false
        bag.reset()
        next = bag.next()
        spawn()
    }

    // ---------- 存档 ----------

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(cols).append('|').append(rows).append('|')
        sb.append(score).append('|').append(lines).append('|')
        sb.append(cur.name).append('|').append(rot).append('|')
        sb.append(curR).append('|').append(curC).append('|')
        sb.append(next.name).append('|')
        for (r in 0 until rows) {
            for (c in 0 until cols) sb.append(board[r][c])
        }
        return sb.toString()
    }

    /**
     * 读档。**全部校验通过才动真身** ——
     * 半路失败的读档会留下"一半新一半旧"的盘面，比不开还难查。
     */
    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 10) return false
        if (p[0].toIntOrNull() != cols || p[1].toIntOrNull() != rows) return false

        val sc = p[2].toIntOrNull() ?: return false
        val ln = p[3].toIntOrNull() ?: return false
        val pc = Piece.values().firstOrNull { it.name == p[4] } ?: return false
        val rt = p[5].toIntOrNull() ?: return false
        val cr = p[6].toIntOrNull() ?: return false
        val cc = p[7].toIntOrNull() ?: return false
        val nx = Piece.values().firstOrNull { it.name == p[8] } ?: return false

        val flat = p[9]
        if (flat.length != rows * cols) return false
        if (sc < 0 || ln < 0) return false
        if (rt !in 0..3) return false
        if (cr < 0 || cr >= rows) return false
        if (cc < 0 || cc >= cols) return false

        val tmp = Array(rows) { IntArray(cols) }
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val v = flat[r * cols + c].digitToIntOrNull() ?: return false
                if (v !in 0..7) return false
                tmp[r][c] = v
            }
        }
        // 当前方块必须能放在这块盘面上，否则读回来立刻就是死局
        for ((dr, dc) in cellsOf(pc, rt)) {
            val rr = cr + dr
            val ccc = cc + dc
            if (rr >= rows || ccc < 0 || ccc >= cols) return false
            if (rr >= 0 && tmp[rr][ccc] != 0) return false
        }

        for (r in 0 until rows) board[r] = tmp[r]
        score = sc
        lines = ln
        level = ln / 10 + 1
        cur = pc
        rot = rt
        curR = cr
        curC = cc
        next = nx
        over = false
        bag.reset()
        return true
    }
}