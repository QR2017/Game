package com.qr2017.game.checkers

import kotlin.random.Random

/**
 * 中国跳棋（Chinese Checkers）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * ## 棋盘
 *
 * 六角星，**121 个洞**，17 行，每行洞数
 * `1,2,3,4,13,12,11,10,9,10,11,12,13,4,3,2,1`。
 *
 * 洞编号 0..120：从最上一行往下、行内从左往右。坐标存成
 * `(x2, row)`，x2 是双倍横坐标 —— 这样六边形邻居的判定可以写成整数：
 *
 * **两个洞相邻 ⇔ `dx2² + 3·dr² = 4`**
 *
 * 这条公式是「六角网格 + 奇偶行错位」的等价形式，
 * 用它在程序里现算邻接，比手抄一张 121×6 的表可靠得多
 * （见 `tools/checker_check.py` 的独立校验）。
 *
 * ## 规则
 *
 * - **走一步**：移到相邻的空洞。
 * - **跳**：跳过**紧邻的一个**棋子（敌我皆可），落到同方向下一个空洞。
 *   可以连跳，一次行动走完所有跳。
 * - **目标**：把自己的 10 颗子全部移到对面的三角区。
 * - 谁先完成谁赢。
 *
 * ## AI
 *
 * 启发式：每一步都朝目标三角「更近」。用 BFS 预计算每个洞到
 * 两个三角的最短步数（`DIST_TO_TOP` / `DIST_TO_BOTTOM`），
 * 评估就是「所有子到目标距离之和」，越小越好。
 * 困难档额外看对手的进度，避免自己走完却被对方抢先。
 */
class Checkers(private val rng: Random = Random.Default) {

    companion object {
        const val EMPTY = 0

        /** 玩家（下方三角，朝上走）。 */
        const val P1 = 1

        /** 对手（上方三角，朝下走）。 */
        const val P2 = 2

        const val HOLES = 121

        /** 每个三角区 10 个洞。 */
        const val GOAL = 10

        /**
         * 棋盘在「列间距 = 1」单位制下的横向跨度。
         *
         * `HOLE` 存的是双倍横坐标（x2 0..24），画的时候要除以 2，所以跨度是 12 不是 24。
         * 2026-12-03 就是把它当成了 24：缩放被砍半（棋盘很小）、
         * 横向还按 24 居中而内容只到屏幕中线（全挤在左边）。
         */
        const val SPAN_X = 12f

        /** 行数：行坐标 0..16，共 17 行 16 个间距。 */
        const val SPAN_ROWS = 16f

        /**
         * 六角网格的行间距 / 列间距 = √3/2。
         *
         * 由邻接公式 `dx2² + 3·dr² = 4` 推出（相邻洞 dx2 = ±2、dr = 0 或 dx2 = ±1、dr = ±1
         * 都该等距）。写成 1/0.866 = 1.1547 会把星形纵向拉长 33%，
         * 斜向邻洞比横向远一截 —— 2026-12-03 就是这个错。
         */
        const val ROW_STEP = 0.8660254f

        fun other(who: Int) = if (who == P1) P2 else P1

        /** 每个洞的 (x2, 行)。x2 是双倍横坐标，保证整数。 */
        val HOLE: List<IntArray> = listOf(
            intArrayOf(12, 0),
            intArrayOf(11, 1),
            intArrayOf(13, 1),
            intArrayOf(10, 2),
            intArrayOf(12, 2),
            intArrayOf(14, 2),
            intArrayOf(9, 3),
            intArrayOf(11, 3),
            intArrayOf(13, 3),
            intArrayOf(15, 3),
            intArrayOf(0, 4),
            intArrayOf(2, 4),
            intArrayOf(4, 4),
            intArrayOf(6, 4),
            intArrayOf(8, 4),
            intArrayOf(10, 4),
            intArrayOf(12, 4),
            intArrayOf(14, 4),
            intArrayOf(16, 4),
            intArrayOf(18, 4),
            intArrayOf(20, 4),
            intArrayOf(22, 4),
            intArrayOf(24, 4),
            intArrayOf(1, 5),
            intArrayOf(3, 5),
            intArrayOf(5, 5),
            intArrayOf(7, 5),
            intArrayOf(9, 5),
            intArrayOf(11, 5),
            intArrayOf(13, 5),
            intArrayOf(15, 5),
            intArrayOf(17, 5),
            intArrayOf(19, 5),
            intArrayOf(21, 5),
            intArrayOf(23, 5),
            intArrayOf(2, 6),
            intArrayOf(4, 6),
            intArrayOf(6, 6),
            intArrayOf(8, 6),
            intArrayOf(10, 6),
            intArrayOf(12, 6),
            intArrayOf(14, 6),
            intArrayOf(16, 6),
            intArrayOf(18, 6),
            intArrayOf(20, 6),
            intArrayOf(22, 6),
            intArrayOf(3, 7),
            intArrayOf(5, 7),
            intArrayOf(7, 7),
            intArrayOf(9, 7),
            intArrayOf(11, 7),
            intArrayOf(13, 7),
            intArrayOf(15, 7),
            intArrayOf(17, 7),
            intArrayOf(19, 7),
            intArrayOf(21, 7),
            intArrayOf(4, 8),
            intArrayOf(6, 8),
            intArrayOf(8, 8),
            intArrayOf(10, 8),
            intArrayOf(12, 8),
            intArrayOf(14, 8),
            intArrayOf(16, 8),
            intArrayOf(18, 8),
            intArrayOf(20, 8),
            intArrayOf(3, 9),
            intArrayOf(5, 9),
            intArrayOf(7, 9),
            intArrayOf(9, 9),
            intArrayOf(11, 9),
            intArrayOf(13, 9),
            intArrayOf(15, 9),
            intArrayOf(17, 9),
            intArrayOf(19, 9),
            intArrayOf(21, 9),
            intArrayOf(2, 10),
            intArrayOf(4, 10),
            intArrayOf(6, 10),
            intArrayOf(8, 10),
            intArrayOf(10, 10),
            intArrayOf(12, 10),
            intArrayOf(14, 10),
            intArrayOf(16, 10),
            intArrayOf(18, 10),
            intArrayOf(20, 10),
            intArrayOf(22, 10),
            intArrayOf(1, 11),
            intArrayOf(3, 11),
            intArrayOf(5, 11),
            intArrayOf(7, 11),
            intArrayOf(9, 11),
            intArrayOf(11, 11),
            intArrayOf(13, 11),
            intArrayOf(15, 11),
            intArrayOf(17, 11),
            intArrayOf(19, 11),
            intArrayOf(21, 11),
            intArrayOf(23, 11),
            intArrayOf(0, 12),
            intArrayOf(2, 12),
            intArrayOf(4, 12),
            intArrayOf(6, 12),
            intArrayOf(8, 12),
            intArrayOf(10, 12),
            intArrayOf(12, 12),
            intArrayOf(14, 12),
            intArrayOf(16, 12),
            intArrayOf(18, 12),
            intArrayOf(20, 12),
            intArrayOf(22, 12),
            intArrayOf(24, 12),
            intArrayOf(9, 13),
            intArrayOf(11, 13),
            intArrayOf(13, 13),
            intArrayOf(15, 13),
            intArrayOf(10, 14),
            intArrayOf(12, 14),
            intArrayOf(14, 14),
            intArrayOf(11, 15),
            intArrayOf(13, 15),
            intArrayOf(12, 16),
        )

        /** 邻接表：`dx2² + 3·dr² = 4` 现算出来的，与几何严格一致。 */
        val ADJ: List<IntArray> = listOf(
            intArrayOf(1, 2),
            intArrayOf(0, 2, 3, 4),
            intArrayOf(0, 1, 4, 5),
            intArrayOf(1, 4, 6, 7),
            intArrayOf(1, 2, 3, 5, 7, 8),
            intArrayOf(2, 4, 8, 9),
            intArrayOf(3, 7, 14, 15),
            intArrayOf(3, 4, 6, 8, 15, 16),
            intArrayOf(4, 5, 7, 9, 16, 17),
            intArrayOf(5, 8, 17, 18),
            intArrayOf(11, 23),
            intArrayOf(10, 12, 23, 24),
            intArrayOf(11, 13, 24, 25),
            intArrayOf(12, 14, 25, 26),
            intArrayOf(6, 13, 15, 26, 27),
            intArrayOf(6, 7, 14, 16, 27, 28),
            intArrayOf(7, 8, 15, 17, 28, 29),
            intArrayOf(8, 9, 16, 18, 29, 30),
            intArrayOf(9, 17, 19, 30, 31),
            intArrayOf(18, 20, 31, 32),
            intArrayOf(19, 21, 32, 33),
            intArrayOf(20, 22, 33, 34),
            intArrayOf(21, 34),
            intArrayOf(10, 11, 24, 35),
            intArrayOf(11, 12, 23, 25, 35, 36),
            intArrayOf(12, 13, 24, 26, 36, 37),
            intArrayOf(13, 14, 25, 27, 37, 38),
            intArrayOf(14, 15, 26, 28, 38, 39),
            intArrayOf(15, 16, 27, 29, 39, 40),
            intArrayOf(16, 17, 28, 30, 40, 41),
            intArrayOf(17, 18, 29, 31, 41, 42),
            intArrayOf(18, 19, 30, 32, 42, 43),
            intArrayOf(19, 20, 31, 33, 43, 44),
            intArrayOf(20, 21, 32, 34, 44, 45),
            intArrayOf(21, 22, 33, 45),
            intArrayOf(23, 24, 36, 46),
            intArrayOf(24, 25, 35, 37, 46, 47),
            intArrayOf(25, 26, 36, 38, 47, 48),
            intArrayOf(26, 27, 37, 39, 48, 49),
            intArrayOf(27, 28, 38, 40, 49, 50),
            intArrayOf(28, 29, 39, 41, 50, 51),
            intArrayOf(29, 30, 40, 42, 51, 52),
            intArrayOf(30, 31, 41, 43, 52, 53),
            intArrayOf(31, 32, 42, 44, 53, 54),
            intArrayOf(32, 33, 43, 45, 54, 55),
            intArrayOf(33, 34, 44, 55),
            intArrayOf(35, 36, 47, 56),
            intArrayOf(36, 37, 46, 48, 56, 57),
            intArrayOf(37, 38, 47, 49, 57, 58),
            intArrayOf(38, 39, 48, 50, 58, 59),
            intArrayOf(39, 40, 49, 51, 59, 60),
            intArrayOf(40, 41, 50, 52, 60, 61),
            intArrayOf(41, 42, 51, 53, 61, 62),
            intArrayOf(42, 43, 52, 54, 62, 63),
            intArrayOf(43, 44, 53, 55, 63, 64),
            intArrayOf(44, 45, 54, 64),
            intArrayOf(46, 47, 57, 65, 66),
            intArrayOf(47, 48, 56, 58, 66, 67),
            intArrayOf(48, 49, 57, 59, 67, 68),
            intArrayOf(49, 50, 58, 60, 68, 69),
            intArrayOf(50, 51, 59, 61, 69, 70),
            intArrayOf(51, 52, 60, 62, 70, 71),
            intArrayOf(52, 53, 61, 63, 71, 72),
            intArrayOf(53, 54, 62, 64, 72, 73),
            intArrayOf(54, 55, 63, 73, 74),
            intArrayOf(56, 66, 75, 76),
            intArrayOf(56, 57, 65, 67, 76, 77),
            intArrayOf(57, 58, 66, 68, 77, 78),
            intArrayOf(58, 59, 67, 69, 78, 79),
            intArrayOf(59, 60, 68, 70, 79, 80),
            intArrayOf(60, 61, 69, 71, 80, 81),
            intArrayOf(61, 62, 70, 72, 81, 82),
            intArrayOf(62, 63, 71, 73, 82, 83),
            intArrayOf(63, 64, 72, 74, 83, 84),
            intArrayOf(64, 73, 84, 85),
            intArrayOf(65, 76, 86, 87),
            intArrayOf(65, 66, 75, 77, 87, 88),
            intArrayOf(66, 67, 76, 78, 88, 89),
            intArrayOf(67, 68, 77, 79, 89, 90),
            intArrayOf(68, 69, 78, 80, 90, 91),
            intArrayOf(69, 70, 79, 81, 91, 92),
            intArrayOf(70, 71, 80, 82, 92, 93),
            intArrayOf(71, 72, 81, 83, 93, 94),
            intArrayOf(72, 73, 82, 84, 94, 95),
            intArrayOf(73, 74, 83, 85, 95, 96),
            intArrayOf(74, 84, 96, 97),
            intArrayOf(75, 87, 98, 99),
            intArrayOf(75, 76, 86, 88, 99, 100),
            intArrayOf(76, 77, 87, 89, 100, 101),
            intArrayOf(77, 78, 88, 90, 101, 102),
            intArrayOf(78, 79, 89, 91, 102, 103),
            intArrayOf(79, 80, 90, 92, 103, 104),
            intArrayOf(80, 81, 91, 93, 104, 105),
            intArrayOf(81, 82, 92, 94, 105, 106),
            intArrayOf(82, 83, 93, 95, 106, 107),
            intArrayOf(83, 84, 94, 96, 107, 108),
            intArrayOf(84, 85, 95, 97, 108, 109),
            intArrayOf(85, 96, 109, 110),
            intArrayOf(86, 99),
            intArrayOf(86, 87, 98, 100),
            intArrayOf(87, 88, 99, 101),
            intArrayOf(88, 89, 100, 102),
            intArrayOf(89, 90, 101, 103, 111),
            intArrayOf(90, 91, 102, 104, 111, 112),
            intArrayOf(91, 92, 103, 105, 112, 113),
            intArrayOf(92, 93, 104, 106, 113, 114),
            intArrayOf(93, 94, 105, 107, 114),
            intArrayOf(94, 95, 106, 108),
            intArrayOf(95, 96, 107, 109),
            intArrayOf(96, 97, 108, 110),
            intArrayOf(97, 109),
            intArrayOf(102, 103, 112, 115),
            intArrayOf(103, 104, 111, 113, 115, 116),
            intArrayOf(104, 105, 112, 114, 116, 117),
            intArrayOf(105, 106, 113, 117),
            intArrayOf(111, 112, 116, 118),
            intArrayOf(112, 113, 115, 117, 118, 119),
            intArrayOf(113, 114, 116, 119),
            intArrayOf(115, 116, 119, 120),
            intArrayOf(116, 117, 118, 120),
            intArrayOf(118, 119),
        )

        /** (x2, 行) → 洞编号，给跳的落点查表用。 */
        val COORD_INDEX: Map<Pair<Int, Int>, Int> = java.util.HashMap<Pair<Int, Int>, Int>().apply {
            put(12 to 0, 0)
            put(11 to 1, 1)
            put(13 to 1, 2)
            put(10 to 2, 3)
            put(12 to 2, 4)
            put(14 to 2, 5)
            put(9 to 3, 6)
            put(11 to 3, 7)
            put(13 to 3, 8)
            put(15 to 3, 9)
            put(0 to 4, 10)
            put(2 to 4, 11)
            put(4 to 4, 12)
            put(6 to 4, 13)
            put(8 to 4, 14)
            put(10 to 4, 15)
            put(12 to 4, 16)
            put(14 to 4, 17)
            put(16 to 4, 18)
            put(18 to 4, 19)
            put(20 to 4, 20)
            put(22 to 4, 21)
            put(24 to 4, 22)
            put(1 to 5, 23)
            put(3 to 5, 24)
            put(5 to 5, 25)
            put(7 to 5, 26)
            put(9 to 5, 27)
            put(11 to 5, 28)
            put(13 to 5, 29)
            put(15 to 5, 30)
            put(17 to 5, 31)
            put(19 to 5, 32)
            put(21 to 5, 33)
            put(23 to 5, 34)
            put(2 to 6, 35)
            put(4 to 6, 36)
            put(6 to 6, 37)
            put(8 to 6, 38)
            put(10 to 6, 39)
            put(12 to 6, 40)
            put(14 to 6, 41)
            put(16 to 6, 42)
            put(18 to 6, 43)
            put(20 to 6, 44)
            put(22 to 6, 45)
            put(3 to 7, 46)
            put(5 to 7, 47)
            put(7 to 7, 48)
            put(9 to 7, 49)
            put(11 to 7, 50)
            put(13 to 7, 51)
            put(15 to 7, 52)
            put(17 to 7, 53)
            put(19 to 7, 54)
            put(21 to 7, 55)
            put(4 to 8, 56)
            put(6 to 8, 57)
            put(8 to 8, 58)
            put(10 to 8, 59)
            put(12 to 8, 60)
            put(14 to 8, 61)
            put(16 to 8, 62)
            put(18 to 8, 63)
            put(20 to 8, 64)
            put(3 to 9, 65)
            put(5 to 9, 66)
            put(7 to 9, 67)
            put(9 to 9, 68)
            put(11 to 9, 69)
            put(13 to 9, 70)
            put(15 to 9, 71)
            put(17 to 9, 72)
            put(19 to 9, 73)
            put(21 to 9, 74)
            put(2 to 10, 75)
            put(4 to 10, 76)
            put(6 to 10, 77)
            put(8 to 10, 78)
            put(10 to 10, 79)
            put(12 to 10, 80)
            put(14 to 10, 81)
            put(16 to 10, 82)
            put(18 to 10, 83)
            put(20 to 10, 84)
            put(22 to 10, 85)
            put(1 to 11, 86)
            put(3 to 11, 87)
            put(5 to 11, 88)
            put(7 to 11, 89)
            put(9 to 11, 90)
            put(11 to 11, 91)
            put(13 to 11, 92)
            put(15 to 11, 93)
            put(17 to 11, 94)
            put(19 to 11, 95)
            put(21 to 11, 96)
            put(23 to 11, 97)
            put(0 to 12, 98)
            put(2 to 12, 99)
            put(4 to 12, 100)
            put(6 to 12, 101)
            put(8 to 12, 102)
            put(10 to 12, 103)
            put(12 to 12, 104)
            put(14 to 12, 105)
            put(16 to 12, 106)
            put(18 to 12, 107)
            put(20 to 12, 108)
            put(22 to 12, 109)
            put(24 to 12, 110)
            put(9 to 13, 111)
            put(11 to 13, 112)
            put(13 to 13, 113)
            put(15 to 13, 114)
            put(10 to 14, 115)
            put(12 to 14, 116)
            put(14 to 14, 117)
            put(11 to 15, 118)
            put(13 to 15, 119)
            put(12 to 16, 120)
        }

        /** 上方三角（P2 的起点，P1 的目标）。 */
        val TOP = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9)

        /** 下方三角（P1 的起点，P2 的目标）。 */
        val BOTTOM = intArrayOf(111, 112, 113, 114, 115, 116, 117, 118, 119, 120)

        /** 各洞到上方三角的最短步数（BFS 预计算）。 */
        val DIST_TO_TOP = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            5, 4, 3, 2, 1, 1, 1, 1, 1, 2,
            3, 4, 5, 5, 4, 3, 2, 2, 2, 2,
            2, 2, 3, 4, 5, 5, 4, 3, 3, 3,
            3, 3, 3, 3, 4, 5, 5, 4, 4, 4,
            4, 4, 4, 4, 4, 5, 5, 5, 5, 5,
            5, 5, 5, 5, 5, 6, 6, 6, 6, 6,
            6, 6, 6, 6, 6, 7, 7, 7, 7, 7,
            7, 7, 7, 7, 7, 7, 8, 8, 8, 8,
            8, 8, 8, 8, 8, 8, 8, 8, 9, 9,
            9, 9, 9, 9, 9, 9, 9, 9, 9, 9,
            9, 10, 10, 10, 10, 11, 11, 11, 12, 12,
            13,
        )

        /** 各洞到下方三角的最短步数。 */
        val DIST_TO_BOTTOM = intArrayOf(
            13, 12, 12, 11, 11, 11, 10, 10, 10, 10,
            9, 9, 9, 9, 9, 9, 9, 9, 9, 9,
            9, 9, 9, 8, 8, 8, 8, 8, 8, 8,
            8, 8, 8, 8, 8, 7, 7, 7, 7, 7,
            7, 7, 7, 7, 7, 7, 6, 6, 6, 6,
            6, 6, 6, 6, 6, 6, 5, 5, 5, 5,
            5, 5, 5, 5, 5, 5, 4, 4, 4, 4,
            4, 4, 4, 4, 5, 5, 4, 3, 3, 3,
            3, 3, 3, 3, 4, 5, 5, 4, 3, 2,
            2, 2, 2, 2, 2, 3, 4, 5, 5, 4,
            3, 2, 1, 1, 1, 1, 1, 2, 3, 4,
            5, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0,
        )
    }

    /** 每个洞上是谁：0 / P1 / P2。 */
    val at = IntArray(HOLES)

    var turn = P1
        private set

    /** 双方各走了多少步，用于成绩。 */
    var moves1 = 0
        private set
    var moves2 = 0
        private set

    /** 0 未结束 / P1 / P2。 */
    var winner = 0
        private set

    val isOver: Boolean get() = winner != 0

    init {
        reset()
    }

    fun reset() {
        at.fill(EMPTY)
        for (h in BOTTOM) at[h] = P1
        for (h in TOP) at[h] = P2
        turn = P1
        moves1 = 0
        moves2 = 0
        winner = 0
    }

    fun sideOf(who: Int) = who

    /** 这个洞的坐标。 */
    fun x2(h: Int) = HOLE[h][0]
    fun row(h: Int) = HOLE[h][1]

    /** 落点 (x2, row) 对应哪个洞，没有返回 -1。 */
    private fun holeAt(x: Int, r: Int): Int = COORD_INDEX[x to r] ?: -1

    // ---------- 着法 ----------

    /**
     * 一步直走：`from` 相邻的空洞。
     */
    fun singleSteps(from: Int): List<Int> =
        ADJ[from].filter { at[it] == EMPTY }

    /**
     * 跳：`from` 跳过相邻的 `over`（必须有子），落到同方向下一个空洞。
     * 没落点返回 -1。
     */
    fun jumpLanding(from: Int, over: Int): Int {
        val dx = x2(over) - x2(from)
        val dr = row(over) - row(from)
        return holeAt(x2(over) + dx, row(over) + dr)
    }

    /**
     * 从 `from` 出发所有可跳到的落点（含连跳），去重。
     *
     * 连跳的中转点可以被重复经过吗？规则上**同一颗子在一次行动里
     * 不能两次落在同一个洞**，否则会出现循环。用 `visited` 挡住。
     */
    fun jumpDestinations(from: Int): Set<Int> {
        val out = LinkedHashSet<Int>()
        val visited = HashSet<Int>()
        visited.add(from)
        val stack = ArrayDeque<Int>()
        stack.addLast(from)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            for (over in ADJ[cur]) {
                if (at[over] == EMPTY) continue          // 必须有子可跳
                val land = jumpLanding(cur, over)
                if (land < 0 || at[land] != EMPTY) continue
                if (!visited.add(land)) continue
                out.add(land)
                stack.addLast(land)
            }
        }
        return out
    }

    /** 这一颗子的所有落点（直走 + 跳），返回 `to -> 跳数`。 */
    fun destinations(from: Int): Map<Int, Int> {
        val m = LinkedHashMap<Int, Int>()
        for (t in singleSteps(from)) m[t] = 0
        for (t in jumpDestinations(from)) m[t] = 1
        return m
    }

    /** 当前行动方所有着法：`intArrayOf(from, to)`。 */
    fun legalMoves(who: Int = turn): List<IntArray> {
        if (isOver) return emptyList()
        val out = ArrayList<IntArray>()
        for (h in 0 until HOLES) {
            if (at[h] != who) continue
            for (t in destinations(h).keys) out.add(intArrayOf(h, t))
        }
        return out
    }

    /** 走子。非法返回 false。 */
    fun move(from: Int, to: Int): Boolean {
        if (isOver) return false
        if (from !in 0 until HOLES || to !in 0 until HOLES) return false
        if (at[from] != turn || at[to] != EMPTY) return false
        if (to !in destinations(from)) return false

        at[from] = EMPTY
        at[to] = turn
        if (turn == P1) moves1++ else moves2++
        checkWin()
        if (!isOver) turn = other(turn)
        return true
    }

    private fun checkWin() {
        // P1 全在 TOP，P2 全在 BOTTOM
        var p1InTop = 0
        var p2InBottom = 0
        for (h in TOP) if (at[h] == P1) p1InTop++
        for (h in BOTTOM) if (at[h] == P2) p2InBottom++
        if (p1InTop == GOAL) { winner = P1; return }
        if (p2InBottom == GOAL) winner = P2
    }

    /** 已经就位的子数（进度）。 */
    fun progress(who: Int): Int {
        var n = 0
        if (who == P1) { for (h in TOP) if (at[h] == P1) n++ }
        else { for (h in BOTTOM) if (at[h] == P2) n++ }
        return n
    }

    /** 到目标三角的距离总和，越小越接近胜利。 */
    fun totalDistance(who: Int): Int {
        val dist = if (who == P1) DIST_TO_TOP else DIST_TO_BOTTOM
        var s = 0
        for (h in 0 until HOLES) if (at[h] == who) s += dist[h]
        return s
    }

    // ---------- AI ----------

    /**
     * AI 走一步。返回 `intArrayOf(from, to)`；没着法返回 null。
     *
     * @param level 0 简单 / 1 普通 / 2 困难
     */
    fun aiMove(level: Int, who: Int = turn): IntArray? {
        if (isOver) return null
        val moves = legalMoves(who)
        if (moves.isEmpty()) return null
        if (level == 0) return moves[rng.nextInt(moves.size)]

        var best = moves[0]
        var bestScore = Int.MIN_VALUE
        val before = totalDistance(who)
        for (mv in moves) {
            val from = mv[0]
            val to = mv[1]
            // 试走
            at[from] = EMPTY
            at[to] = who
            val after = totalDistance(who)
            var score = (before - after) * 10   // 前进越多越好
            // 跳比走一步走得更远，天然体现在距离差里；额外奖励"进目标区"
            if (to in (if (who == P1) TOP else BOTTOM)) score += 15
            // 困难档：看对手距离，若对手更快则更激进
            if (level >= 2) {
                val foe = other(who)
                val foeDist = totalDistance(foe)
                val myDist = after
                score += (foeDist - myDist) / 4
            }
            // 还原
            at[to] = EMPTY
            at[from] = who
            if (score > bestScore) { bestScore = score; best = mv }
        }
        return best
    }

    // ---------- 存档 ----------

    /** `turn|m1|m2|winner|盘面121位` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(moves1).append('|').append(moves2).append('|')
        sb.append(winner).append('|')
        for (v in at) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        val t = p[0].toIntOrNull() ?: return false
        val m1 = p[1].toIntOrNull() ?: return false
        val m2 = p[2].toIntOrNull() ?: return false
        val w = p[3].toIntOrNull() ?: return false
        if (t != P1 && t != P2) return false
        if (w != 0 && w != P1 && w != P2) return false
        if (m1 < 0 || m2 < 0) return false
        if (p[4].length != HOLES) return false
        val parsed = IntArray(HOLES)
        for ((i, ch) in p[4].withIndex()) {
            parsed[i] = when (ch) { '0' -> EMPTY; '1' -> P1; '2' -> P2; else -> return false }
        }
        // 每方最多 10 颗
        if (parsed.count { it == P1 } > GOAL) return false
        if (parsed.count { it == P2 } > GOAL) return false
        parsed.copyInto(at)
        turn = t; moves1 = m1; moves2 = m2; winner = w
        return true
    }
}
