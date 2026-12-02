package com.qr2017.game.nonogram

/**
 * 一道数织题：行线索 + 列线索。
 *
 * 线索是"这一行/列里连续黑块的长度，从左到右"，空行就是空列表。
 * 题目本身由 `tools/nono_gen.py` 离线生成并验证唯一解，
 * 运行时只管判定，不做生成 —— 数解是 NP 难度，手机上不能玩一次算一次。
 */
class Puzzle(
    val rows: List<List<Int>>,
    val cols: List<List<Int>>,
    /**
     * 答案，按行展开的一串 '0'/'1'。只给「提示」用。
     *
     * 为什么把答案也带进包体：数织卡住时的唯一逃生口就是「告诉我下一格涂哪里」，
     * 而重新解一遍题要在手机上跑 NP 搜索。答案本身就是几百字节的字符串，
     * 带上它比运行时再求解划算得多。
     */
    val solution: String = ""
) {
    val height: Int get() = rows.size
    val width: Int get() = cols.size

    /** 答案的第 i 格是不是黑的。答案缺失/长度不符时一律当白格，提示会自然返回 null。 */
    fun answer(i: Int): Boolean =
        i in solution.indices && solution[i] == '1'
}

/**
 * 数织规则层。纯 Kotlin，不碰 Android。
 *
 * 每格三种状态：未知 / 涂黑 / 打叉。打叉只是给自己做记号，
 * 判定胜利时**既不算黑也不算空**，所以它不影响对错，只影响玩家看不看得清。
 *
 * ## 为什么这里没有"唯一解校验"
 *
 * 唯一解是出题时的事（`nono_gen.py` 用行列候选集传播 + 回溯数解，
 * 必须恰好 1 个才收）。运行时再验一遍纯属浪费手机电量 ——
 * 题目是写死在 `NonogramPuzzles.kt` 里的静态数据，不会变。
 *
 * ## 胜利判定为什么不能只看"涂黑的格子对不对"
 *
 * 因为玩家可能把该打叉的地方留空 —— 那是对的，但盘面还没"完成"。
 * 所以这边只判「**每个 clue 都被恰好满足**」：把每行每列的黑块长度读出来
 * 跟线索逐条比，全对上就算赢。多涂一格会让某条线索变长，自然判负。
 */
class Nonogram(val puzzle: Puzzle) {

    companion object {
        const val UNKNOWN = 0
        const val FILLED = 1
        const val MARKED = 2
    }

    val width: Int get() = puzzle.width
    val height: Int get() = puzzle.height

    /** 按行展开，`cells[r * width + c]`。 */
    val cells = IntArray(width * height) { UNKNOWN }

    var moves = 0
        private set

    fun at(r: Int, c: Int): Int =
        if (r in 0 until height && c in 0 until width) cells[r * width + c] else UNKNOWN

    /** 设置某格状态。状态没变就不计步（拖过一格时不该刷步数）。 */
    fun set(r: Int, c: Int, state: Int): Boolean {
        if (r !in 0 until height || c !in 0 until width) return false
        if (state !in UNKNOWN..MARKED) return false
        val i = r * width + c
        if (cells[i] == state) return false
        cells[i] = state
        moves++
        return true
    }

    /** 点一下循环切换：未知 → 涂黑 → 打叉 → 未知。 */
    fun cycle(r: Int, c: Int): Boolean {
        val next = when (at(r, c)) {
            UNKNOWN -> FILLED
            FILLED -> MARKED
            else -> UNKNOWN
        }
        return set(r, c, next)
    }

    fun reset() {
        cells.fill(UNKNOWN)
        moves = 0
    }

    // ---------- 判定 ----------

    /** 把一行/一列的黑块长度读出来。 */
    fun runsOf(getter: (Int) -> Int, n: Int): List<Int> {
        val out = ArrayList<Int>(4)
        var i = 0
        while (i < n) {
            if (getter(i) == FILLED) {
                var j = i
                while (j < n && getter(j) == FILLED) j++
                out.add(j - i)
                i = j
            } else {
                i++
            }
        }
        return out
    }

    fun rowRuns(r: Int): List<Int> = runsOf({ c -> at(r, c) }, width)

    fun colRuns(c: Int): List<Int> = runsOf({ r -> at(r, c) }, height)

    /**
     * 这一行是不是已经**恰好**满足线索。
     *
     * 注意不能只比 runs == clue：如果中间还有 UNKNOWN，玩家可能继续涂，
     * 当前形态只是"暂时对上"。所以完成判定要额外要求没有未知格。
     */
    fun rowDone(r: Int): Boolean {
        if ((0 until width).any { at(r, it) == UNKNOWN }) return false
        return rowRuns(r) == puzzle.rows[r]
    }

    fun colDone(c: Int): Boolean {
        if ((0 until height).any { at(it, c) == UNKNOWN }) return false
        return colRuns(c) == puzzle.cols[c]
    }

    /**
     * 这一行是否**已经不可能对**（涂多了）。
     *
     * 用途是界面把越界的行标红，玩家一眼看出哪里错了 ——
     * 数织最难受的就是涂错一格然后整盘推不动还不知道错在哪。
     * 只判"多了"，不判"少了"：少了是还没涂完，不是错。
     */
    fun rowOverfull(r: Int): Boolean = overfull(rowRuns(r), puzzle.rows[r])

    fun colOverfull(c: Int): Boolean = overfull(colRuns(c), puzzle.cols[c])

    private fun overfull(got: List<Int>, want: List<Int>): Boolean {
        // 黑块比线索多，或者某一块比对应线索长 —— 已经救不回来了
        if (got.size > want.size) return true
        for (i in got.indices) {
            if (got[i] > want[i]) return true
        }
        return false
    }

    /**
     * 是否解开了。
     *
     * ## 口径：只看"涂黑的格子"，不看白格有没有打叉
     *
     * 一开始写的是"每行每列没有未知格且线索恰好满足"，CI 直接把这个口径推翻了：
     * 玩家把黑格全涂对、白格留空，那本来就是对的状态，却判他没过 ——
     * 15×15 有 225 格，逼人把每个白格都点一遍打叉，这游戏没人玩得下去。
     *
     * 现在的判据是：**涂黑的格子集合，恰好等于答案里的黑格集合**。
     * 多涂一格（白格涂黑）判负，少涂一格也判负，打叉/留空无所谓。
     * 这跟纸面数织的做法一致 —— 纸上的对勾叉号只是草稿。
     *
     * 答案缺失时退回线索判定，保证没有答案的老题目也能玩。
     */
    fun isSolved(): Boolean {
        val sol = puzzle.solution
        if (sol.length == width * height) {
            for (i in cells.indices) {
                val shouldFill = sol[i] == '1'
                if ((cells[i] == FILLED) != shouldFill) return false
            }
            return true
        }
        for (r in 0 until height) if (!rowDone(r)) return false
        for (c in 0 until width) if (!colDone(c)) return false
        return true
    }

    /**
     * 这一行里第 [clueIndex] 个线索是否已经"落实"了。
     *
     * 界面用它把已完成的线索数字变暗，玩家扫一眼就知道推到哪儿了 ——
     * 这是数织最有用的一点点辅助，不加的话十几格的长行根本记不住。
     *
     * 判据：从左往右把黑块跟线索顺序配对，配上的第 i 个就算完成。
     * 不做严格推导（那要用解的唯一性），只在"明确对上了"时才算，
     * 宁可少变暗也不要骗人。
     */
    fun rowClueDone(r: Int, clueIndex: Int): Boolean =
        clueDone(rowRuns(r), puzzle.rows[r], clueIndex)

    fun colClueDone(c: Int, clueIndex: Int): Boolean =
        clueDone(colRuns(c), puzzle.cols[c], clueIndex)

    private fun clueDone(got: List<Int>, want: List<Int>, clueIndex: Int): Boolean {
        if (clueIndex !in want.indices) return false
        // 只有前缀完全对齐（长度和顺序都对）时才认为这个线索完成了；
        // 一旦某块长度不等于线索，后面的全部不算
        for (i in 0..clueIndex) {
            if (i >= got.size) return false
            if (got[i] != want[i]) return false
        }
        return true
    }

    // ---------- 提示 ----------

    /**
     * 找一格该涂黑但还没涂的，返回坐标。
     *
     * 提示只按「题目解答」给，不做逻辑推理 —— 这是给卡住的人用的逃生口，
     * 不是求解器。所以它直接读 `tools/nono_gen.py` 里记下的答案。
     */
    fun hint(): Pair<Int, Int>? {
        for (i in cells.indices) {
            if (puzzle.answer(i) && cells[i] != FILLED) {
                return i / width to i % width
            }
        }
        return null
    }

    // ---------- 存档 ----------

    /** `width|height|moves|格子串(0/1/2)` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(width).append('|').append(height).append('|').append(moves).append('|')
        for (v in cells) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 4) return false
        if (p[0].toIntOrNull() != width) return false
        if (p[1].toIntOrNull() != height) return false
        val m = p[2].toIntOrNull() ?: return false
        if (m < 0) return false
        val body = p[3]
        if (body.length != width * height) return false
        val parsed = IntArray(width * height)
        for ((i, ch) in body.withIndex()) {
            val v = ch - '0'
            if (v !in UNKNOWN..MARKED) return false
            parsed[i] = v
        }
        parsed.copyInto(cells)
        moves = m
        return true
    }
}
