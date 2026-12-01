package com.qr2017.game.sudoku

/**
 * 数独规则层。纯 Kotlin，不碰 Android。
 *
 * 棋盘是 81 格的扁平数组，`0` 表示空格。
 * 用扁平数组不用二维数组：下标换算只有一处，`r*9+c`，
 * 二维数组到处传会多出「行列哪个在前」这种低级错误。
 *
 * **题面的格子不可改**，玩家只能往空格里填。这条在 [set] 里强制，
 * 界面即便有 bug 也改不动题面。
 */
class Sudoku(givens: String, val answer: String) {

    init {
        require(givens.length == SIZE) { "题面必须是 $SIZE 字符" }
        require(answer.length == SIZE) { "答案必须是 $SIZE 字符" }
    }

    companion object {
        const val N = 9
        const val SIZE = 81
        const val EMPTY = 0
    }

    /** 当前盘面。题面格子始终等于题面值。 */
    val cells = IntArray(SIZE) { i -> givens[i] - '0' }

    /** 哪些格子是题面给的（不可改）。 */
    private val fixed = BooleanArray(SIZE) { i -> givens[i] != '0' }

    /** 玩家在其中做过标记的格子，用于「清除」判断。 */
    private val notes = Array(SIZE) { IntArray(N + 1) }

    fun isFixed(i: Int): Boolean = fixed[i]

    fun value(i: Int): Int = cells[i]

    /**
     * 往格子里填数。
     *
     * @return 成功填写返回 true。题面格、越界、非法数字一律 false 且不改盘面。
     *         **填了同一个数也算 true**（幂等），这样界面不用先查再填。
     */
    fun set(i: Int, v: Int): Boolean {
        if (i !in 0 until SIZE) return false
        // **只接受 1..9**，不接受 0。
        // 让 `set(i, 0)` 也能清空的话，清空就有两条路（set 0 和 clear），
        // 两条路迟早会有一条没人维护 —— 而 0 在这里既不是"数字"也不是"命令"，
        // 是个语义含糊的值。清空只走 clear()。
        if (v < 1 || v > N) return false
        if (fixed[i]) return false
        cells[i] = v
        return true
    }

    fun clear(i: Int): Boolean {
        if (i !in 0 until SIZE) return false
        if (fixed[i]) return false
        cells[i] = EMPTY
        return true
    }

    /** 某个格子的候选标记里有没有 v。 */
    fun hasNote(i: Int, v: Int): Boolean = i in 0 until SIZE && v in 1..N && notes[i][v] == 1

    /** 切换候选标记。填了数就没必要留标记，顺手清掉。 */
    fun toggleNote(i: Int, v: Int) {
        if (i !in 0 until SIZE || v !in 1..N) return
        if (fixed[i] || cells[i] != EMPTY) return
        notes[i][v] = if (notes[i][v] == 1) 0 else 1
    }

    fun clearNotes(i: Int) {
        if (i !in 0 until SIZE) return
        notes[i].fill(0)
    }

    fun notesOf(i: Int): List<Int> =
        if (i in 0 until SIZE) (1..N).filter { notes[i][it] == 1 } else emptyList()

    /**
     * 当前盘面上有冲突的格子。
     *
     * 只报「你自己填错的」，不报题面 —— 题面冲突说明题目本身坏了，
     * 那不是玩家的问题，标红只会让人困惑。
     */
    fun conflicts(): Set<Int> {
        val bad = HashSet<Int>()
        // 行
        for (r in 0 until N) {
            markDup((0 until N).map { r * N + it }, bad)
        }
        // 列
        for (c in 0 until N) {
            markDup((0 until N).map { it * N + c }, bad)
        }
        // 宫
        for (br in 0 until 3) {
            for (bc in 0 until 3) {
                val idx = ArrayList<Int>(9)
                for (dr in 0 until 3) for (dc in 0 until 3) {
                    idx.add((br * 3 + dr) * N + bc * 3 + dc)
                }
                markDup(idx, bad)
            }
        }
        return bad
    }

    private fun markDup(group: List<Int>, bad: MutableSet<Int>) {
        val byValue = HashMap<Int, MutableList<Int>>()
        for (i in group) {
            val v = cells[i]
            if (v == EMPTY) continue
            byValue.getOrPut(v) { ArrayList() }.add(i)
        }
        for ((_, list) in byValue) {
            if (list.size > 1) bad.addAll(list)
        }
    }

    /** 填满且没有冲突才算完成。 */
    fun isSolved(): Boolean {
        if (cells.any { it == EMPTY }) return false
        return conflicts().isEmpty()
    }

    /** 已填正确的格子数，用来显示进度。 */
    fun filledCount(): Int = cells.count { it != EMPTY }

    /** 剩几个空格。 */
    fun emptyCount(): Int = cells.count { it == EMPTY }
}
