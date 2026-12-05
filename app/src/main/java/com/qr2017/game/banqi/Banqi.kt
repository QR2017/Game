package com.qr2017.game.banqi

import kotlin.random.Random

/**
 * 暗棋（翻翻棋 / 盲棋）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 这是什么棋
 *
 * 拿中国象棋的 32 颗棋子，**全部扣在 4×8 的半张棋盘上**（正好 32 格、一格一颗），
 * 谁也不知道哪格是什么。轮到你时只有两种动作：
 *
 * - **翻**：把任意一颗暗子翻开，然后换手；
 * - **走**：挪自己已翻开的子一步（上下左右一格），或吃掉相邻的敌子。
 *
 * 被吃掉的子从盘上消失，**吃光对方所有子即胜**。
 *
 * ## 大小顺序（本文件最容易写错的地方）
 *
 * `將/帥 7 > 士 6 > 象 5 > 車 4 > 馬 3 > 炮 2 > 卒 1`
 *
 * 三条特殊规则，条条都反直觉：
 *
 * 1. **卒能吃將，將不能吃卒。** 小兵翻身吃掉主帅，这是暗棋最有名的一手。
 *    注意这是**单向**的 —— 不要写成"卒与將同级"。
 * 2. **同级互吃。** 車吃車、馬吃馬都可以。
 * 3. **炮不吃贴身，只隔子打。** 炮的走法和别的子一样（相邻一格空格），
 *    但**吃子必须同行同列、中间恰好隔一颗子**（炮架），距离不限、目标大小不限。
 *    所以炮吃不掉紧挨着的敌子 —— 这是新手最常问的"为什么我这炮吃不了"。
 *
 * ## 暗子规则
 *
 * - 除炮外，**任何子都不能吃暗子**（你连它是敌是友都不知道）；
 * - **炮可以隔子打暗子** —— 打出来是什么就看运气，这也是暗棋的乐趣之一。
 *
 * ## 为什么需要 seed
 *
 * 开局那 32 颗子的摆法是随机的。单机版自己抽种就行；**联机版必须两边一样**，
 * 所以种子要由主机生成并通过 `s<seed>` token 下发（见 `BanqiLanAdapter`）。
 * 这也是本棋唯一需要"共享开局信息"的地方 —— 除此之外每一步都是公开动作。
 */
class Banqi(seed: Int = 1) {

    companion object {
        const val ROWS = 4
        const val COLS = 8
        const val CELLS = ROWS * COLS

        const val EMPTY = 0

        /** 红方。黑方是它的相反数。 */
        const val RED = 1
        const val BLACK = -1

        // 兵种。**数值就是战力**，比较大小靠它。
        const val SOLDIER = 1
        const val CANNON = 2
        const val HORSE = 3
        const val CHARIOT = 4
        const val ELEPHANT = 5
        const val ADVISOR = 6
        const val GENERAL = 7

        /** 每种棋子每方各几颗，合计 16。 */
        private val COUNT = intArrayOf(0, 5, 2, 2, 2, 2, 2, 1)

        /**
         * 暗子的估值。取中间偏上：既不高估（不该为了打暗子不顾一切），
         * 也不低估。**关键是不能用真实身份** —— 那等于让 AI 偷看。
         */
        private const val BLIND_VALUE = 40

        /** 四邻。暗棋只有正交，没有斜走。 */
        private val DR = intArrayOf(-1, 1, 0, 0)
        private val DC = intArrayOf(0, 0, -1, 1)

        fun colorOf(p: Int): Int = if (p > 0) RED else if (p < 0) BLACK else 0

        fun rankOf(p: Int): Int = if (p < 0) -p else p

        fun piece(color: Int, rank: Int): Int = if (color >= 0) rank else -rank

        // 坐标换算必须是 **companion 成员**：View 和 LanBoards 都以
        // `Banqi.idx(...)` 这种静态形式调用它们。写在类体里（实例方法）
        // 会编译不过 —— `Unresolved reference`，而本地静态检查发现不了，
        // 只能等 CI 红（0.2.7 / 0.2.16 各栽过一次）。

        fun row(i: Int): Int = i / COLS

        fun col(i: Int): Int = i % COLS

        fun idx(r: Int, c: Int): Int = r * COLS + c

        /** 棋子上写什么字。红黑用两套字，和真的象棋一样。 */
        fun charOf(rank: Int, color: Int): String {
            val red = color == RED
            return when (rank) {
                GENERAL -> if (red) "帥" else "將"
                ADVISOR -> if (red) "仕" else "士"
                ELEPHANT -> if (red) "相" else "象"
                CHARIOT -> "車"
                HORSE -> "馬"
                CANNON -> if (red) "炮" else "砲"
                SOLDIER -> if (red) "兵" else "卒"
                else -> "?"
            }
        }

        /**
         * [a] 能不能吃掉 [b]（两者都已翻开、颜色不同）。**不含炮的隔子规则**，
         * 炮的贴身吃在这一层一律 false，隔子吃由 [Banqi.move] 单独处理。
         */
        fun canCapture(a: Int, b: Int): Boolean {
            if (a == EMPTY || b == EMPTY) return false
            if (colorOf(a) == colorOf(b)) return false
            val ra = rankOf(a)
            val rb = rankOf(b)
            // 炮只能隔子吃，贴身永远吃不了
            if (ra == CANNON) return false
            // 卒吃將，將不能吃卒。**单向**，别写成同级。
            if (ra == GENERAL && rb == SOLDIER) return false
            if (ra == SOLDIER && rb == GENERAL) return true
            // 其余一律大子吃小子，同级互吃
            return ra >= rb
        }
    }

    /** 按行展开：`board[r * COLS + c]`。0 表示空格。 */
    val board = IntArray(CELLS)

    /** 这一格是不是还没翻开的暗子。暗格里 [board] 存着真实身份，只是不给人看。 */
    val hidden = BooleanArray(CELLS)

    /** 轮到谁。红先。 */
    var turn = RED
        private set

    /** 谁赢了；0 表示还没结束。 */
    var winner = 0
        private set

    val isOver: Boolean get() = winner != 0

    /** 本局的开局种子。联机重放要靠它复原摆法。 */
    var seed: Int = seed
        private set

    /** 已经走过多少手（不含翻子？含。给"换棋类只允许开局"判断用）。 */
    var plies = 0
        private set

    init {
        reset(seed)
    }

    fun at(i: Int): Int = if (i in 0 until CELLS) board[i] else EMPTY

    fun isHidden(i: Int): Boolean = i in 0 until CELLS && hidden[i]

    fun r(i: Int): Int = i / COLS

    fun c(i: Int): Int = i % COLS

    /** 某一方还剩几颗子（含暗子）。吃光即负，所以这个数是胜负判据。 */
    fun countOf(who: Int): Int = board.count { it != EMPTY && colorOf(it) == who }

    /** 盘上还剩几颗暗子。 */
    fun hiddenCount(): Int = hidden.count { it }

    /**
     * 重新开局：按 [newSeed] 洗牌并全部扣下。
     *
     * **洗牌用的是固定算法的 [Random]**，同一 seed 在任何机器上摆法都一样 ——
     * 这是联机能重放的前提，改动这里的洗法会让旧对局录像全部失效。
     */
    fun reset(newSeed: Int = seed) {
        seed = newSeed
        board.fill(EMPTY)
        hidden.fill(false)

        // 建池：红黑各 16 颗，正好填满 32 格
        val pool = ArrayList<Int>(CELLS)
        for (rank in 1..GENERAL) {
            repeat(COUNT[rank]) {
                pool.add(piece(RED, rank))
                pool.add(piece(BLACK, rank))
            }
        }
        // 用 Fisher-Yates + 固定种子，保证可复现
        val rng = Random(newSeed)
        for (i in pool.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = pool[i]
            pool[i] = pool[j]
            pool[j] = t
        }
        for (i in 0 until CELLS) {
            board[i] = pool[i]
            hidden[i] = true
        }
        turn = RED
        winner = 0
        plies = 0
    }

    // ---------------------------------------------------------------- 动作

    /**
     * 翻子。翻开后该子归它自己的颜色所有（红子就是红方的），
     * 然后**换手** —— 翻完不能再走。
     */
    fun flip(i: Int): Boolean {
        if (isOver) return false
        if (i !in 0 until CELLS) return false
        if (!hidden[i] || board[i] == EMPTY) return false
        hidden[i] = false
        plies++
        turn = -turn
        settle()
        return true
    }

    /**
     * 走子 / 吃子。规则见类注释。非法一律 false 且不留副作用。
     */
    fun move(from: Int, to: Int): Boolean {
        if (isOver) return false
        if (from !in 0 until CELLS || to !in 0 until CELLS || from == to) return false
        if (hidden[from]) return false                  // 暗子不能自己走
        val p = board[from]
        if (p == EMPTY) return false
        if (colorOf(p) != turn) return false            // 不是你的子
        val target = board[to]

        if (isAdjacent(from, to)) {
            if (target == EMPTY) {
                return relocate(from, to, p)            // 走到空格
            }
            // 吃紧挨着的子：炮不行，暗子不行，其余按大小
            if (rankOf(p) == CANNON) return false
            if (hidden[to]) return false
            if (!canCapture(p, target)) return false
            return relocate(from, to, p)
        }

        // 非相邻：只有炮的隔子吃能到这里
        if (rankOf(p) != CANNON) return false
        if (target == EMPTY) return false                // 炮不能远程移动到空处
        if (colorOf(target) == turn) return false        // 不能打自己的子
        if (!sameLine(from, to)) return false
        if (betweenCount(from, to) != 1) return false    // 必须恰好一个炮架
        // 炮可以打暗子（打出来是什么就看运气），这是暗棋的乐趣之一
        return relocate(from, to, p)
    }

    /**
     * 落地：`from` 的子搬到 `to`，然后换手。
     *
     * **所有走子/吃子都必须走这里**，不要在各分支里自己写这四行。
     * 曾经炮的远程吃分支漏了 `hidden[to] = false` —— 那一路允许打暗子，
     * 目标格还带着「扣着」的标记，于是炮弹过去后画出来还是木牌背面，
     * 玩家看到的现象是「点开炮之后，炮就没了」。
     *
     * `hidden[to] = false` 是**不变量**：格子上只要有子且刚被移动过，
     * 它就是明的。放在这里，就不可能某条分支忘了写。
     */
    private fun relocate(from: Int, to: Int, p: Int): Boolean {
        board[to] = p
        board[from] = EMPTY
        hidden[to] = false
        hidden[from] = false
        plies++
        turn = -turn
        settle()
        return true
    }

    /** 该不该结束 —— 每次动作后检查"下一个该走的人还有没有得走"。 */
    private fun settle() {
        val next = turn
        if (countOf(next) == 0) {
            winner = -next
            return
        }
        if (legalActions(next).isEmpty()) {
            // 无子可动（无暗子可翻、己方子也全被堵死）＝ 认输
            winner = -next
        }
    }

    fun isAdjacent(a: Int, b: Int): Boolean {
        val dr = r(a) - r(b)
        val dc = c(a) - c(b)
        return (dr == 0 && (dc == 1 || dc == -1)) || (dc == 0 && (dr == 1 || dr == -1))
    }

    fun sameLine(a: Int, b: Int): Boolean = r(a) == r(b) || c(a) == c(b)

    /** 两格之间（不含端点）有几颗子。炮吃子要求恰好 1。 */
    fun betweenCount(a: Int, b: Int): Int {
        if (!sameLine(a, b)) return -1
        var n = 0
        if (r(a) == r(b)) {
            val row = r(a)
            val lo = minOf(c(a), c(b))
            val hi = maxOf(c(a), c(b))
            for (cc in lo + 1 until hi) if (board[row * COLS + cc] != EMPTY) n++
        } else {
            val col = c(a)
            val lo = minOf(r(a), r(b))
            val hi = maxOf(r(a), r(b))
            for (rr in lo + 1 until hi) if (board[rr * COLS + col] != EMPTY) n++
        }
        return n
    }

    // ---------------------------------------------------------------- 合法动作

    /**
     * 当前该走的人所有合法动作，编码成 Int：
     * - `0..31` = 翻这一格
     * - `32 + from * 32 + to` = 从 from 走到 to
     *
     * 判定"无子可动"和喂给 AI 都用它。
     */
    fun legalActions(who: Int = turn): List<Int> {
        val out = ArrayList<Int>()
        if (isOver) return out
        // 翻子：任何暗子都能翻，和颜色无关
        for (i in 0 until CELLS) if (hidden[i] && board[i] != EMPTY) out.add(i)
        // 走子：只看 who 自己已翻开的子
        for (i in 0 until CELLS) {
            if (hidden[i]) continue
            val p = board[i]
            if (p == EMPTY || colorOf(p) != who) continue
            // 相邻四格
            val rr = r(i)
            val cc = c(i)
            for (d in 0 until 4) {
                val nr = rr + DR[d]
                val nc = cc + DC[d]
                if (nr !in 0 until ROWS || nc !in 0 until COLS) continue
                val t = nr * COLS + nc
                val q = board[t]
                if (q == EMPTY) {
                    out.add(32 + i * 32 + t)
                } else if (!hidden[t] && colorOf(q) != who && canCapture(p, q)) {
                    out.add(32 + i * 32 + t)
                }
            }
            // 炮的隔子吃：同行同列、恰好一个炮架
            if (rankOf(p) == CANNON) {
                for (d in 0 until 4) {
                    var nr = rr + DR[d]
                    var nc = cc + DC[d]
                    var screens = 0
                    while (nr in 0 until ROWS && nc in 0 until COLS) {
                        val t = nr * COLS + nc
                        val q = board[t]
                        if (q != EMPTY) {
                            if (screens == 0) {
                                screens = 1                 // 第一颗是炮架，越过去
                            } else {
                                // 越过炮架后的第一颗就是目标；能打就打（含暗子）
                                if (colorOf(q) != who) out.add(32 + i * 32 + t)
                                break
                            }
                        }
                        nr += DR[d]
                        nc += DC[d]
                    }
                }
            }
        }
        return out
    }

    fun actionIsFlip(a: Int) = a < 32

    fun fromOf(a: Int) = (a - 32) / 32

    fun toOf(a: Int) = (a - 32) % 32

    /** 执行一个已编码的动作。 */
    fun apply(a: Int): Boolean =
        if (actionIsFlip(a)) flip(a) else move(fromOf(a), toOf(a))

    // ---------------------------------------------------------------- AI

    /**
     * AI 走一步，返回动作编码；无路可走返回 -1。
     *
     * **AI 看不见暗子的身份** —— 这是公平的前提。它只知道：
     * 哪些格是暗的、哪些已翻开的子是谁的、子力多少。
     * 翻子对 AI 而言就是赌运气，所以它只在"没有更好的走子"时才翻。
     */
    fun aiMove(level: Int, who: Int = turn): Int {
        val acts = legalActions(who)
        if (acts.isEmpty()) return -1
        if (level <= 0) return acts[Random.nextInt(acts.size)]

        val rng = Random(seed * 31 + plies * 17 + who)
        var best = acts[0]
        var bestScore = Int.MIN_VALUE
        for (a in acts) {
            val sc = scoreAction(a, who, level)
            // 同分随机挑一个，避免每局都走同一条路
            if (sc > bestScore || (sc == bestScore && rng.nextInt(3) == 0)) {
                bestScore = sc
                best = a
            }
        }
        return best
    }

    /** 给一个动作打分。只用来排序，不用来判定。 */
    private fun scoreAction(a: Int, who: Int, level: Int): Int {
        if (actionIsFlip(a)) {
            // 翻子：没有信息可用，给个略低于"吃子"的基础分。
            // 但如果盘上己方子很少、对方子很多，翻子反而是唯一出路，这里不额外加权——
            // 让"没有好走法才翻"这个判据自己生效。
            return 5
        }
        val f = fromOf(a)
        val t = toOf(a)
        val p = board[f]
        val q = board[t]
        var sc = 0
        if (q != EMPTY) {
            // **暗子的身份 AI 同样看不见** —— 这里必须按"未知"估值，
            // 否则炮打暗子时会用真实身份算分，等于偷看。
            val v = if (hidden[t]) BLIND_VALUE else value(q)
            sc += v * 10
            if (!hidden[t] && rankOf(p) == SOLDIER && rankOf(q) == GENERAL) sc += 400
        } else {
            // 走到空格：轻微偏好朝对方半场推进（暗棋里没有明显方向，给个极小分即可）
            sc += 1
        }
        if (level >= 2) {
            // 一层预判：走完之后这颗子会不会被对方立刻吃掉
            sc -= riskAt(t, p, who) * 3
        }
        return sc
    }

    /** 子力价值。卒给得不低 —— 它能杀將。 */
    private fun value(p: Int): Int = when (rankOf(p)) {
        GENERAL -> 100
        ADVISOR -> 60
        ELEPHANT -> 50
        CHARIOT -> 45
        HORSE -> 30
        CANNON -> 35
        SOLDIER -> 20
        else -> 0
    }

    /** 假设 [p] 站在 [at]，对方能不能立刻吃掉它。返回被吃后的损失估计。 */
    private fun riskAt(at: Int, p: Int, who: Int): Int {
        if (p == EMPTY) return 0
        val enemy = -who
        val rr = r(at)
        val cc = c(at)
        for (d in 0 until 4) {
            val nr = rr + DR[d]
            val nc = cc + DC[d]
            if (nr !in 0 until ROWS || nc !in 0 until COLS) continue
            val i = nr * COLS + nc
            if (hidden[i]) continue
            val q = board[i]
            if (q != EMPTY && colorOf(q) == enemy && canCapture(q, p)) return value(p)
        }
        // 对方的炮隔子打
        for (d in 0 until 4) {
            var nr = rr + DR[d]
            var nc = cc + DC[d]
            var screens = 0
            while (nr in 0 until ROWS && nc in 0 until COLS) {
                val i = nr * COLS + nc
                if (board[i] != EMPTY) {
                    if (screens == 0) screens = 1 else {
                        val q = board[i]
                        if (!hidden[i] && colorOf(q) == enemy && rankOf(q) == CANNON) return value(p)
                        break
                    }
                }
                nr += DR[d]
                nc += DC[d]
            }
        }
        return 0
    }

    // ---------------------------------------------------------------- 存档

    /**
     * 存档格式：`seed;turn;plies;board,board,...;hidden,hidden,...`
     *
     * 用 `;` 分段而不是 `|`，因为棋盘本身要用 `,`。
     */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(seed).append(';')
        sb.append(turn).append(';')
        sb.append(plies).append(';')
        sb.append(board.joinToString(",")).append(';')
        sb.append(hidden.joinToString("") { if (it) "1" else "0" })
        return sb.toString()
    }

    /**
     * 读档。**先校验后落地** —— 失败时盘面原封不动，调用方可以直接用新局。
     */
    fun deserialize(s: String): Boolean {
        val parts = s.split(';')
        if (parts.size != 5) return false
        val sd = parts[0].toIntOrNull() ?: return false
        val tn = parts[1].toIntOrNull() ?: return false
        val pl = parts[2].toIntOrNull() ?: return false
        if (tn != RED && tn != BLACK) return false
        if (pl < 0) return false

        val bd = parts[3].split(',')
        if (bd.size != CELLS) return false
        val hd = parts[4]
        if (hd.length != CELLS) return false

        val nb = IntArray(CELLS)
        val nh = BooleanArray(CELLS)
        for (i in 0 until CELLS) {
            val v = bd[i].toIntOrNull() ?: return false
            if (v != EMPTY && rankOf(v) !in 1..GENERAL) return false
            nb[i] = v
            nh[i] = hd[i] == '1'
            // 暗格必须有子；明格可以为空
            if (nh[i] && nb[i] == EMPTY) return false
        }
        // 上下界校验：任何一方的子数都不能超过 16（吃过子只会更少）
        var red = 0
        var black = 0
        for (v in nb) {
            if (v == EMPTY) continue
            if (colorOf(v) == RED) red++ else black++
        }
        if (red > 16 || black > 16) return false

        System.arraycopy(nb, 0, board, 0, CELLS)
        System.arraycopy(nh, 0, hidden, 0, CELLS)
        seed = sd
        turn = tn
        plies = pl
        winner = 0
        settle()
        return true
    }
}
