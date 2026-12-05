package com.qr2017.game.pentago

import kotlin.random.Random

/**
 * Pentago（五格棋）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * 6×6 棋盘，被切成四个 3×3 象限。**一回合两件事，顺序不能换**：
 * 1. 放一颗自己的珠子；
 * 2. 把**任意一个象限**整体旋转 90°（顺时针或逆时针）。
 *
 * 先连成五个（横/竖/斜）者胜。棋盘只有 36 格，所以一局很短。
 *
 * ## 最反直觉的一条：旋转是强制的
 *
 * 很多人第一次玩会以为"旋转"是可选的战术。**不是** ——
 * 每回合必须转一个象限。这导致一件很妙的事：
 * **你自己刚摆好的四连，可能被自己转没了。**
 * 所以下每一步都要同时算「珠子放哪」和「转哪个象限」。
 *
 * ## 输赢判定为什么只在这一手做完之后
 *
 * 旋转可以把已经连成的五子打散，所以**不能在放珠子后立刻判胜**。
 * 官方规则是：**放珠 + 旋转都做完之后**再看，
 * 双方都成五时判**刚刚行动的这一方**赢（他先达成的）。
 *
 * ## token 为什么必须是四段
 *
 * `r,c,quad,dir`。和亚马逊棋同理：拆开会造出"放了珠子还没转"的中间态，
 * 而那个中间态在规则上**不存在**，重放时会卡死。
 */
class Pentago(val size: Int = 6, private val rng: Random = Random.Default) {

    companion object {
        const val EMPTY = 0
        const val W = 1        // 座位 0
        const val B = 2        // 座位 1

        /** 连成几个算赢。 */
        const val WIN = 5

        /** 象限边长。6×6 = 2×2 个 3×3。 */
        const val QUAD = 3

        /** 顺时针。 */
        const val CW = 1

        /** 逆时针。 */
        const val CCW = -1

        val DIRS: Array<IntArray> = arrayOf(
            intArrayOf(0, 1), intArrayOf(1, 0), intArrayOf(1, 1), intArrayOf(1, -1)
        )

        /**
         * 把某一象限原地旋转，**纯函数**，输入输出都是新数组。
         *
         * 单独抽出来是为了能测：旋转方向写反（顺/逆搞混）不会崩溃，
         * 只会让 AI 和玩家的直觉完全颠倒 —— 这种错最难查。
         *
         * @param q   0 左上 / 1 右上 / 2 左下 / 3 右下
         * @param dir [CW] 或 [CCW]
         */
        /**
         * 一个格子在旋转后会落到哪一格（纯函数）。
         *
         * 为什么需要它：落子后**整块象限会转**，那颗子已经不在原处了。
         * 直接拿落子前的下标去画「最后一手」的小点，会画在一个空格上 ——
         * 这种错不掉帧、不崩溃，只是看着莫名其妙。
         *
         * 和 [rotateQuad] 必须用同一套映射，改一处就要改另一处。
         */
        fun rotateCell(index: Int, size: Int, q: Int, dir: Int): Int {
            val qs = size / 2
            val r0 = (q / 2) * qs
            val c0 = (q % 2) * qs
            val i = index / size - r0
            val j = index % size - c0
            if (i !in 0 until qs || j !in 0 until qs) return index
            return if (dir == CW) {
                (r0 + j) * size + (c0 + (qs - 1 - i))
            } else {
                (r0 + (qs - 1 - j)) * size + (c0 + i)
            }
        }

        fun rotateQuad(b: IntArray, size: Int, q: Int, dir: Int): IntArray {
            val out = b.copyOf()
            val qs = size / 2                       // 象限边长 = size/2（6 → 3）
            val r0 = (q / 2) * qs
            val c0 = (q % 2) * qs
            val tmp = IntArray(qs * qs)
            for (i in 0 until qs) {
                for (j in 0 until qs) {
                    tmp[i * qs + j] = b[(r0 + i) * size + (c0 + j)]
                }
            }
            for (i in 0 until qs) {
                for (j in 0 until qs) {
                    // 顺时针：(i,j) → (j, qs-1-i)；逆时针：(i,j) → (qs-1-j, i)
                    val ni: Int
                    val nj: Int
                    if (dir == CW) {
                        ni = j
                        nj = qs - 1 - i
                    } else {
                        ni = qs - 1 - j
                        nj = i
                    }
                    out[(r0 + ni) * size + (c0 + nj)] = tmp[i * qs + j]
                }
            }
            return out
        }
    }

    val board = IntArray(size * size)

    var turn = W
        private set

    var winner = 0
        private set

    var draw = false
        private set

    var plies = 0

    /** 最后一颗落子**旋转之后**所在的格子，-1 表示没有。只给界面画点用。 */
    var lastIndex = -1
        private set

    val isOver: Boolean get() = winner != 0 || draw

    fun at(r: Int, c: Int): Int =
        if (r in 0 until size && c in 0 until size) board[r * size + c] else -1

    fun reset() {
        board.fill(EMPTY)
        turn = W
        winner = 0
        draw = false
        plies = 0
        lastIndex = -1
    }

    fun copyFrom(o: Pentago) {
        require(o.size == size) { "棋盘尺寸不一致" }
        o.board.copyInto(board)
        turn = o.turn
        winner = o.winner
        draw = o.draw
        plies = o.plies
    }

    /**
     * 走一整回合：在 (r,c) 放珠子，再把 [quad] 号象限按 [dir] 旋转。
     *
     * 任何一处非法都返回 false **且不改局面**。
     */
    fun play(r: Int, c: Int, quad: Int, dir: Int): Boolean {
        if (isOver) return false
        if (r !in 0 until size || c !in 0 until size) return false
        if (quad !in 0..3 || (dir != CW && dir != CCW)) return false
        if (board[r * size + c] != EMPTY) return false

        val who = turn
        board[r * size + c] = who
        // 旋转必须作用于"已经放好珠子"的盘面
        val rotated = rotateQuad(board, size, quad, dir)
        rotated.copyInto(board)
        lastIndex = rotateCell(r * size + c, size, quad, dir)
        plies++

        // 先判自己 —— 双方同时成五时，行动方赢（官方规则）
        if (hasFive(who)) {
            winner = who
            return true
        }
        val foe = if (who == W) B else W
        if (hasFive(foe)) {
            winner = foe
            return true
        }
        if (plies >= size * size) draw = true
        turn = foe
        return true
    }

    /** [who] 有没有连成五个。 */
    fun hasFive(who: Int): Boolean {
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (board[r * size + c] != who) continue
                for (d in DIRS) {
                    // 只从"起点"开始数，避免同一条线数多次
                    if (at(r - d[0], c - d[1]) == who) continue
                    var n = 0
                    var rr = r
                    var cc = c
                    while (at(rr, cc) == who) {
                        n++
                        rr += d[0]
                        cc += d[1]
                    }
                    if (n >= WIN) return true
                }
            }
        }
        return false
    }

    /** 落子点是否为空（界面用来判断能不能点）。 */
    fun isEmpty(r: Int, c: Int) = at(r, c) == EMPTY

    /** 某一方所有可能的完整回合（`r,c,quad,dir`）。 */
    fun allMoves(): List<IntArray> {
        val out = ArrayList<IntArray>()
        if (isOver) return out
        for (i in 0 until size * size) {
            if (board[i] != EMPTY) continue
            val r = i / size
            val c = i % size
            for (q in 0..3) {
                for (d in intArrayOf(CW, CCW)) out.add(intArrayOf(r, c, q, d))
            }
        }
        return out
    }

    // ---------- AI ----------

    /**
     * AI 走一整回合。返回 `intArrayOf(r, c, quad, dir)`，无棋可走返回 null。
     *
     * ## 三档怎么分
     *
     * - **简单**：随便找个空格 + 随便转一个象限。会把自己的连子转掉。
     * - **普通**：遍历全部 40 个空格的 8 种转向，取「我的棋型分 − 对手棋型分」最大。
     *   看得懂"能赢就赢、对手要赢就堵"，但**只看旋转完的那一瞬间**，
     *   会被"先转再连"的陷阱骗到。
     * - **困难**：同一套打分，但**额外把自己会被转散的情况算进去** ——
     *   打分时同时看「转之前」和「转之后」的对手棋型，
     *   所以不会为了凑一个假四连把象限转开。
     *
     * 全量 40 × 8 = 320 种，每种打分要扫 ~120 个五格窗口，共 4 万次读取。
     * 手机上约 30~60 ms，可以接受，所以困难档不做额外剪枝。
     */
    fun aiMove(level: Int, who: Int = turn): IntArray? {
        if (isOver) return null
        val all = allMoves()
        if (all.isEmpty()) return null
        if (level == 0) return all[rng.nextInt(all.size)]

        val foe = if (who == W) B else W
        var bestScore = Int.MIN_VALUE
        var best: IntArray? = null

        for (m in all) {
            val (r, c, q, d) = m
            board[r * size + c] = who
            val rotated = rotateQuad(board, size, q, d)
            rotated.copyInto(board)
            // 旋转完先判胜负：双方都成五时**行动方赢**（官方规则），所以先查自己。
            var s: Int
            val myFive = hasFive(who)
            val foeFive = hasFive(foe)
            if (myFive) {
                s = 1_000_000
            } else if (foeFive) {
                // 注意这里必须给死下限：原来写成 `mine - theirs*2` 且 theirs 取 -1000000，
                // 结果「对手成五」这一手反而被算成 +200 万，AI 会主动送胜。
                s = -1_000_000
            } else {
                val mine = scoreOf(who)
                val theirs = scoreOf(foe)
                s = mine - theirs * 2
                if (level >= 2) {
                    // 困难：还要看「转之前」对手的形势，避免把自己挡好的路转开
                    val before = scoreOf(foe)
                    if (before > theirs) s -= (before - theirs) * 2
                }
            }
            // 还原
            val back = rotateQuad(rotated, size, q, if (d == CW) CCW else CW)
            back.copyInto(board)
            board[r * size + c] = EMPTY

            s += rng.nextInt(3)
            if (s > bestScore) {
                bestScore = s
                best = m
            }
        }
        return best ?: all[rng.nextInt(all.size)]
    }

    /**
     * 棋型分：枚举所有 5 格窗口，只统计「没有对手棋子」的窗口，
     * 按自己子数平方加权。
     *
     * 平方而不是线性：四子一空（16 分）必须显著高于两个两子（4+4=8），
     * 否则 AI 会放着必杀不打去做两个半成品。
     */
    private fun scoreOf(who: Int): Int {
        val foe = if (who == W) B else W
        var total = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                for (d in DIRS) {
                    val er = r + d[0] * (WIN - 1)
                    val ec = c + d[1] * (WIN - 1)
                    if (er !in 0 until size || ec !in 0 until size) continue
                    var mine = 0
                    var bad = false
                    for (k in 0 until WIN) {
                        val v = at(r + d[0] * k, c + d[1] * k)
                        if (v == foe) {
                            bad = true
                            break
                        }
                        if (v == who) mine++
                    }
                    if (bad || mine == 0) continue
                    total += mine * mine
                }
            }
        }
        return total
    }

    // ---------- 存档 ----------

    /** `size|turn|winner|draw|plies|格子串` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(size).append('|').append(turn).append('|')
        sb.append(winner).append('|').append(if (draw) 1 else 0).append('|')
        sb.append(plies).append('|')
        for (v in board) sb.append(v)
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 6) return false
        if (p[0].toIntOrNull() != size) return false
        val t = p[1].toIntOrNull() ?: return false
        val w = p[2].toIntOrNull() ?: return false
        val dr = p[3] == "1"
        val n = p[4].toIntOrNull() ?: return false
        if (t != W && t != B) return false
        if (w != 0 && w != W && w != B) return false
        if (n < 0 || n > size * size) return false

        val cells = p[5]
        if (cells.length != size * size) return false
        val parsed = IntArray(size * size)
        var filled = 0
        for ((i, ch) in cells.withIndex()) {
            val v = when (ch) {
                '0' -> EMPTY
                '1' -> W
                '2' -> B
                else -> return false
            }
            parsed[i] = v
            if (v != EMPTY) filled++
        }
        if (filled != n) return false

        parsed.copyInto(board)
        turn = t
        winner = w
        draw = dr
        plies = n
        // 读档没有"刚才转了哪块"的信息，不猜 —— 干脆不画那个点
        lastIndex = -1
        return true
    }
}
