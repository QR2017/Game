package com.qr2017.game.puzzle15

import kotlin.random.Random

/**
 * 数字华容道（Sliding Puzzle / 15-Puzzle）的规则层。纯 Kotlin，不碰 Android。
 *
 * 盘面是一维 `IntArray`，`0` 表示空格。目标态是
 * `1 2 3 … n²-1 空`（**按行读，空格在最后一格**）。
 *
 * ## 为什么不用「随便打乱数字」
 *
 * 15-Puzzle 有一半的排列是**永远解不开**的：把两个数字对调，
 * 逆序数奇偶性就变了，怎么推都回不到目标态。
 * 线上很多小游戏就是直接 shuffle，用户推到天荒地老也过不去。
 *
 * 这里的做法是**从已解态开始随机走合法步** —— 每一步都真实可走，
 * 所以打乱出来的盘面必然可解，不需要算逆序数。
 * [solvable] 仍然保留，因为读档时可能拿到别人的/坏的存档。
 */
class Puzzle15(val size: Int = 4, private val rng: Random = Random.Default) {

    init {
        require(size in 3..6) { "盘面 $size×$size 不在 3~6 之间" }
    }

    private val cells = size * size

    /** 按行展开的盘面，0 是空格。 */
    val tiles = IntArray(cells)

    /** 走了多少步（每挪一块算一步）。 */
    var moves = 0
        private set

    init {
        reset()
    }

    /** 回到已解态。 */
    fun reset() {
        for (i in 0 until cells - 1) tiles[i] = i + 1
        tiles[cells - 1] = 0
        moves = 0
    }

    val blank: Int get() = tiles.indexOf(0)

    fun at(r: Int, c: Int): Int = tiles[r * size + c]

    fun isSolved(): Boolean {
        for (i in 0 until cells - 1) if (tiles[i] != i + 1) return false
        return tiles[cells - 1] == 0
    }

    /** 这一格能不能动 —— **必须与空格相邻**，斜着不算。 */
    fun canMove(index: Int): Boolean {
        if (index !in 0 until cells || index == blank) return false
        val b = blank
        val dr = kotlin.math.abs(index / size - b / size)
        val dc = kotlin.math.abs(index % size - b % size)
        return dr + dc == 1
    }

    /** 把某一格推进空格。返回是否真的动了。 */
    fun move(index: Int): Boolean {
        if (!canMove(index)) return false
        val b = blank
        tiles[b] = tiles[index]
        tiles[index] = 0
        moves++
        return true
    }

    /**
     * 按方向挪：把空格**对面那一块**推到空格里。
     *
     * 也就是说 `moveByDir(0, -1)`（往左滑）是把空格右边那块推过来 ——
     * 这正是玩家手指滑动时的心智模型，和"空格往哪走"是反的。
     */
    fun moveByDir(dr: Int, dc: Int): Boolean {
        val b = blank
        val r = b / size - dr
        val c = b % size - dc
        if (r !in 0 until size || c !in 0 until size) return false
        return move(r * size + c)
    }

    /**
     * 打乱。**从已解态随机走合法步**，所以必然可解。
     *
     * 避开"立刻走回去"：每步禁止选上一步刚动过的那块，
     * 否则随机游走会大量空转，一百步可能只挪了三格。
     */
    fun shuffle(steps: Int = cells * 40) {
        var guard = 0
        do {
            resetToSolvedSilently()
            var last = -1
            repeat(steps) {
                val b = blank
                val br = b / size
                val bc = b % size
                val opts = ArrayList<Int>(4)
                for ((dr, dc) in DIRS) {
                    val r = br + dr
                    val c = bc + dc
                    if (r in 0 until size && c in 0 until size) {
                        val idx = r * size + c
                        if (idx != last) opts.add(idx)
                    }
                }
                if (opts.isEmpty()) return@repeat
                val pick = opts[rng.nextInt(opts.size)]
                last = b
                tiles[b] = tiles[pick]
                tiles[pick] = 0
            }
            guard++
            // 极小概率走回原样，重来一次就够
        } while (isSolved() && guard < 5)
        moves = 0
    }

    private fun resetToSolvedSilently() {
        for (i in 0 until cells - 1) tiles[i] = i + 1
        tiles[cells - 1] = 0
    }

    /**
     * 判断一个排列是否可解（逆序数 + 空格行号）。
     *
     * 读档时要查：存档可能是别人传的、或者是改了盘面尺寸之后的旧档。
     * 给一个解不开的盘，玩家会以为是自己太笨。
     *
     * 判据：**宽度为奇数**时，逆序数必须是偶数；
     * **宽度为偶数**时，`逆序数 + 空格所在行（从下往上数，0 起）` 必须是偶数。
     */
    fun solvable(): Boolean {
        if (tiles.any { it !in 0 until cells }) return false
        if (tiles.toSet().size != cells) return false

        var inversions = 0
        for (i in 0 until cells) {
            if (tiles[i] == 0) continue
            for (j in i + 1 until cells) {
                if (tiles[j] == 0) continue
                if (tiles[i] > tiles[j]) inversions++
            }
        }
        if (size % 2 == 1) return inversions % 2 == 0
        val blankRowFromBottom = size - (blank / size) - 1
        return (inversions + blankRowFromBottom) % 2 == 0
    }

    /** 还差多少块没归位。用来显示进度，比"步数"更能说明离胜利多远。 */
    fun misplaced(): Int = (0 until cells).count { it != cells - 1 && tiles[it] != it + 1 }

    /**
     * 存档。`size|moves|数字用逗号`
     *
     * 存 size 是必须的：换难度之后旧档的格子数对不上，
     * 直接读会越界或错位。
     */
    fun serialize(): String =
        "$size|$moves|" + tiles.joinToString(",")

    /** 读档。**全部校验通过才动真身**。 */
    fun deserialize(s: String): Boolean {
        val parts = s.split('|')
        if (parts.size != 3) return false
        if (parts[0].toIntOrNull() != size) return false
        val m = parts[1].toIntOrNull() ?: return false
        if (m < 0) return false
        val raw = parts[2].split(',')
        if (raw.size != cells) return false
        val parsed = IntArray(cells)
        for ((i, t) in raw.withIndex()) {
            val v = t.toIntOrNull() ?: return false
            if (v !in 0 until cells) return false
            parsed[i] = v
        }
        if (parsed.toSet().size != cells) return false

        // 先换上去再判可解，判完不可解就回滚 ——
        // 免得写两套"临时盘面"的代码
        val backup = tiles.copyOf()
        val backupMoves = moves
        parsed.copyInto(tiles)
        if (!solvable()) {
            backup.copyInto(tiles)
            moves = backupMoves
            return false
        }
        moves = m
        return true
    }

    private companion object {
        val DIRS = listOf(0 to -1, 0 to 1, -1 to 0, 1 to 0)
    }
}
