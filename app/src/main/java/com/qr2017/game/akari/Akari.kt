package com.qr2017.game.akari

/**
 * 数方 / 点灯（Akari）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * - 白格上可以放灯；
 * - 一盏灯会向上下左右照到**碰墙或碰边界**为止，照亮路径上所有格子；
 * - 两盏灯不能互相照到（同一行/列、中间没墙就不行）；
 * - 黑格上的数字 = 它四周（上下左右）紧邻的灯数量，必须精确相等；
 * - 所有白格都被照亮即过关。
 *
 * ## 出题方式：先摆灯，再推墙
 *
 * 不是「随机撒墙然后求解」——那样经常出无解题，求解器还得跑很久。
 * 这里反过来：随机撒墙 → 在白格上贪心摆一组互不冲突的灯 →
 * **把灯照不到的白格补上灯** → 最后把每个黑格周围的实际灯数写成数字。
 *
 * 于是「这局一定有解」不是搜出来的，是**构造出来的**：
 * 那组灯就是解，而且它满足所有数字约束（数字本来就是从它数出来的）。
 *
 * 多解是允许的 —— 数方的乐趣在「点亮所有格子」，玩家找到另一种摆法
 * 也同样是正确答案。[isSolved] 校验的是规则本身，不是「和内置解一致」。
 */
class Akari(
    val rows: Int,
    val cols: Int,
    seed: Int,
) {

    companion object {
        /** 白格。 */
        const val WHITE = -1

        /** 四个方向（上、下、左、右）。**必须放在 companion 里**：
         *  `generate()` 在 `init` 里跑，而属性按声明顺序初始化 ——
         *  把这两个数组写成实例属性，构造时它们还是 null，一碰就 NPE。 */
        private val DR = intArrayOf(-1, 1, 0, 0)
        private val DC = intArrayOf(0, 0, -1, 1)
    }

    /** 是不是黑格。 */
    val wall = BooleanArray(rows * cols)

    /** 黑格上的数字；白格恒为 [WHITE]。 */
    val clue = IntArray(rows * cols) { WHITE }

    /** 构造时摆下的那组灯 —— 用作「提示」的答案。 */
    val planted = BooleanArray(rows * cols)

    /** 玩家当前摆的灯。 */
    var lights = BooleanArray(rows * cols)
        private set

    var moves = 0
        private set

    private val history = ArrayList<BooleanArray>()

    init {
        generate(seed)
    }

    fun idx(r: Int, c: Int) = r * cols + c

    fun isWhite(i: Int) = !wall[i]

    // ---------- 生成 ----------

    /**
     * 撒墙 + 摆灯 + 数数字。
     *
     * 全程用自写 LCG，不用 `kotlin.random.Random` —— 与仓库里其他
     * 「种子必须可复现」的游戏保持同一口径（Python 脚本能逐位复算）。
     */
    private fun generate(seed: Int) {
        var st = (seed.toLong() and 0x7FFFFFFFL) or 1L
        fun next(): Int {
            st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
            return (st / 65536L).toInt()
        }

        // 1) 撒墙。密度按尺寸微调：大棋盘略稀，否则一眼就看出规律
        val density = when {
            rows <= 5 -> 16
            rows <= 6 -> 15
            else -> 14
        }
        for (i in wall.indices) {
            wall[i] = next() % 100 < density
        }

        // 2) 贪心摆灯：按打乱顺序在白格上试，能放就放
        val order = (0 until rows * cols).filter { !wall[it] }.toMutableList()
        for (i in order.indices.reversed()) {
            if (i == 0) break
            val j = next() % (i + 1)
            val t = order[i]; order[i] = order[j]; order[j] = t
        }
        for (p in order) {
            if (canPlace(planted, p)) planted[p] = true
        }

        // 3) 还有白格没被照亮 → 就在那格自己身上补一盏。
        //
        // 这一定不会冲突：`isLitBy` 沿四条射线找灯，跟 `canPlace` 用的是同一组射线。
        // 既然四条射线上都没有灯（否则已经照亮了），它自己就是安全位置。
        // 所以「plated 一定是一份合法解」是推出来的，不是试出来的。
        for (i in wall.indices) {
            if (wall[i] || isLitBy(planted, i)) continue
            planted[i] = true
        }

        // 4) 数字 = 四周紧邻的灯数。**全部写出**（含 0）：
        //    藏起 0 会让玩家以为「没数字就是随便放」，摆了还能通关，反而不讲理。
        for (i in wall.indices) {
            if (!wall[i]) continue
            var n = 0
            val r = i / cols
            val c = i % cols
            for (d in 0 until 4) {
                val nr = r + DR[d]
                val nc = c + DC[d]
                if (nr !in 0 until rows || nc !in 0 until cols) continue
                if (planted[idx(nr, nc)]) n++
            }
            clue[i] = n
        }
    }

    // ---------- 光照 ----------

    /** 从某格出发四条射线能到达的格子（不含自己，遇墙停）。 */
    fun rayCells(i: Int): List<Int> {
        val out = ArrayList<Int>()
        val r = i / cols
        val c = i % cols
        for (d in 0 until 4) {
            var nr = r + DR[d]
            var nc = c + DC[d]
            while (nr in 0 until rows && nc in 0 until cols) {
                val j = idx(nr, nc)
                if (wall[j]) break
                out.add(j)
                nr += DR[d]
                nc += DC[d]
            }
        }
        return out
    }

    /** 某格现在是否被照亮（含「自己就是灯」）。 */
    fun isLitBy(board: BooleanArray, i: Int): Boolean {
        if (board[i]) return true
        val r = i / cols
        val c = i % cols
        for (d in 0 until 4) {
            var nr = r + DR[d]
            var nc = c + DC[d]
            while (nr in 0 until rows && nc in 0 until cols) {
                val j = idx(nr, nc)
                if (wall[j]) break
                if (board[j]) return true
                nr += DR[d]
                nc += DC[d]
            }
        }
        return false
    }

    /** 在这一格放灯会不会和已有的灯互照。 */
    private fun canPlace(board: BooleanArray, i: Int): Boolean {
        if (wall[i] || board[i]) return false
        return rayCells(i).none { board[it] }
    }

    // ---------- 玩家操作 ----------

    fun isLight(i: Int) = lights[i]

    fun toggle(i: Int): Boolean {
        if (wall[i]) return false
        push()
        lights[i] = !lights[i]
        moves++
        return true
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        lights = history.removeAt(history.size - 1)
        if (moves > 0) moves--
        return true
    }

    fun clearLights() {
        push()
        lights = BooleanArray(rows * cols)
    }

    private fun push() {
        history.add(lights.copyOf())
        if (history.size > 200) history.removeAt(0)
    }

    // ---------- 判定 ----------

    /** 某格摆灯是否与另一盏灯互相看见（这是最常被忽略的失败原因）。 */
    fun conflicts(): Boolean {
        for (i in lights.indices) {
            if (!lights[i]) continue
            if (rayCells(i).any { lights[it] }) return true
        }
        return false
    }

    /** 数字不满足的黑格下标，界面用来标红提示。 */
    fun badClues(): List<Int> {
        val out = ArrayList<Int>()
        for (i in wall.indices) {
            if (!wall[i]) continue
            val r = i / cols
            val c = i % cols
            var n = 0
            for (d in 0 until 4) {
                val nr = r + DR[d]
                val nc = c + DC[d]
                if (nr !in 0 until rows || nc !in 0 until cols) continue
                if (lights[idx(nr, nc)]) n++
            }
            if (n != clue[i]) out.add(i)
        }
        return out
    }

    fun unlitCount(): Int {
        var n = 0
        for (i in lights.indices) {
            if (wall[i]) continue
            if (!isLitBy(lights, i)) n++
        }
        return n
    }

    fun isWon(): Boolean = !conflicts() && badClues().isEmpty() && unlitCount() == 0

    /**
     * 独立校验：给定一份摆法是否满足全部规则。
     *
     * 和 [isWon] 分开，是为了让测试能直接喂「构造解」和「乱摆」两组数据，
     * 而不需要模拟玩家点击。
     */
    fun isSolved(board: BooleanArray): Boolean {
        if (board.size != rows * cols) return false
        for (i in board.indices) {
            if (board[i] && wall[i]) return false
        }
        for (i in board.indices) {
            if (!board[i]) continue
            if (rayCells(i).any { board[it] }) return false
        }
        for (i in wall.indices) {
            if (!wall[i]) continue
            val r = i / cols
            val c = i % cols
            var n = 0
            for (d in 0 until 4) {
                val nr = r + DR[d]
                val nc = c + DC[d]
                if (nr !in 0 until rows || nc !in 0 until cols) continue
                if (board[idx(nr, nc)]) n++
            }
            if (n != clue[i]) return false
        }
        for (i in board.indices) {
            if (wall[i]) continue
            if (!isLitBy(board, i)) return false
        }
        return true
    }

    /** 提示：构造解里玩家还没摆的那一盏灯（没有就返回 -1）。 */
    fun hintCell(): Int {
        for (i in planted.indices) {
            if (planted[i] && !lights[i]) return i
        }
        // 玩家可能摆出了另一组解之外的灯，先建议撤掉错的
        for (i in lights.indices) {
            if (lights[i] && !planted[i]) return i
        }
        return -1
    }

    fun lightCount(): Int = lights.count { it }

    // ---------- 存档 ----------

    /** `rows|cols|seed|l|moves|行串(0白/1黑/… 用十六进制数字…)` 太绕，改用二进制串。 */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(rows).append('|').append(cols).append('|').append(moves).append('|')
        for (i in wall.indices) {
            sb.append(if (wall[i]) clue[i].coerceIn(0, 9) else 'w')
        }
        sb.append('|')
        for (i in lights.indices) sb.append(if (lights[i]) '1' else '0')
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        if (p[0].toIntOrNull() != rows || p[1].toIntOrNull() != cols) return false
        val m = p[2].toIntOrNull() ?: return false
        if (m < 0) return false
        val cells = p[3]
        val ls = p[4]
        if (cells.length != rows * cols || ls.length != rows * cols) return false

        for (i in cells.indices) {
            val ch = cells[i]
            if (ch == 'w') {
                wall[i] = false
                clue[i] = WHITE
            } else {
                val v = ch - '0'
                if (v !in 0..9) return false
                wall[i] = true
                clue[i] = v.coerceAtMost(4)
            }
        }
        val nl = BooleanArray(rows * cols)
        for (i in ls.indices) {
            nl[i] = ls[i] == '1'
        }
        lights = nl
        moves = m
        history.clear()
        return true
    }
}
