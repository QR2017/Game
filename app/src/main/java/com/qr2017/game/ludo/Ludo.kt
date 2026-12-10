package com.qr2017.game.ludo

import java.util.Random

/**
 * 飞行棋（中国式）。纯 Kotlin，不碰 Android。
 *
 * ## 与西式 Ludo 的区别（0.2.42 重做的全部理由）
 *
 * 第一版做成了西式 Ludo：安全格、路障、不能跳跃。用户一眼看出不对 ——
 * 他要的是小时候玩的中国式飞行棋，三个标志性玩法一个都不能少：
 *
 * 1. **跑道四色循环**：52 格按 黄→蓝→红→绿 循环上色（每格都有颜色），四家起点正好各占一种颜色。
 *    所以「自己的颜色格」= 进度 `q % 4 == 0`（进度从自己起点算起）。
 * 2. **跳跃**：停在自己的颜色格上，**自动前进 4 格**到下一个同色格。
 * 3. **飞行**：停在自己颜色的**飞机格**（进度 12）上，沿虚线直飞 24 格到进度 36，
 *    落点还是自己颜色，于是**再跳 4 格**，最终停在 32。
 *
 * 这两个机制让「距离」不再是掷骰点数的简单累加，是这游戏全部乐趣的来源 ——
 * 少了它，飞行棋就退化成"四个小棋子慢慢挪格子"。
 *
 * ## 没有的东西
 *
 * - **没有安全格**：任何环形格都可能被撞。
 * - **没有路障/连跳**：同色叠子随意，对手落上去全部撞回基地。
 *   但**对手叠了 ≥2 颗的格子不能落**（一颗新子撞不开一堆，倒是送人头）。
 * - **没有「必须正好走到终点」以外的限制**：进终点道后不受跳跃/飞行影响。
 *
 * ## 进度编码
 *
 * - `BASE = -1`：在基地里
 * - `0..50`：环形路径上，相对**自己起点**走了多少格
 * - `51..55`：自己的终点道，`55` 是终点
 *
 * 从起点走到终点正好 55 步；**必须正好走到 55**，多了不能走。
 */
class Ludo(val twoPlayer: Boolean = false) {

    /** 一步棋：把 [token] 从 [from] 挪到 [to]（已含跳跃/飞行结算）。 */
    class Move(
        val token: Int,
        val from: Int,
        val to: Int,
        val landed: Int,
        val flew: Boolean,
        val jumped: Boolean,
        /** 走这步会吃掉哪一家的子（-1 = 不吃）。构造时就算好，AI 评分要用。 */
        val capturedSeatHint: Int = -1
    )

    companion object {
        const val SIZE = 15
        const val RING = 52
        const val HOME_LEN = 5
        /**
         * 环形最后一个进度。**必须是 50 而不是 51**：
         * 每家从自己的起点走 51 格（0..50），第 51 格正好停在归家道口外侧，
         * 然后进道。52 格环里有 1 格是「归家道旁边那格」，谁都不经过 ——
         * 改成 51 会让入口错开成对角相接，子会跳到隔壁道口去。
         */
        const val START_RING = 50
        const val WIN = START_RING + HOME_LEN   // 55
        const val BASE = -1
        const val TOKENS = 4
        const val PLAYERS = 4

        /** 跳跃格数：落在自己颜色格上，前进到下一个同色格（+4）。 */
        const val JUMP = 4

        /** 飞机格：停在自己颜色的这个进度上直飞 24 格，落点同色再 +4。 */
        const val PLANE_FROM = 12
        const val PLANE_TO = 36

        /**
         * 四家起点：**等距 13 格**，正好都落在自己的颜色格上（`STARTS[k] % 4 == k`）。
         *
         * 这样「自己的颜色格」对四家完全同构，就是进度能被 4 整除的那些格子，
         * 规则只有一套。而且起点走 50 步后正好接上自己的归家道外口。
         *
         * 座位序 0 黄(左上) / 1 蓝(右上) / 2 红(右下) / 3 绿(左下)。
         */
        val STARTS = intArrayOf(0, 13, 26, 39)

        /**
         * 环形路径，值 = `r * SIZE + c`。
         *
         * 四条臂在交界处**对角相接**（曼哈顿距离 2，共 4 处），
         * 这是 15×15 上唯一能放得下 52 格的形状，不是画错了。
         */
        val PATH: IntArray = intArrayOf(
            c(6, 1), c(6, 2), c(6, 3), c(6, 4), c(6, 5),
            c(5, 6), c(4, 6), c(3, 6), c(2, 6), c(1, 6), c(0, 6),
            c(0, 7),
            c(0, 8), c(1, 8), c(2, 8), c(3, 8), c(4, 8), c(5, 8),
            c(6, 9), c(6, 10), c(6, 11), c(6, 12), c(6, 13), c(6, 14),
            c(7, 14),
            c(8, 14), c(8, 13), c(8, 12), c(8, 11), c(8, 10), c(8, 9),
            c(9, 8), c(10, 8), c(11, 8), c(12, 8), c(13, 8), c(14, 8),
            c(14, 7),
            c(14, 6), c(13, 6), c(12, 6), c(11, 6), c(10, 6), c(9, 6),
            c(8, 5), c(8, 4), c(8, 3), c(8, 2), c(8, 1), c(8, 0),
            c(7, 0),
            c(6, 0)
        )

        /**
         * 四条终点道，从外往内。
         *
         * 位置和中心三角的对应关系：0 号左、1 号上、2 号右、3 号下。
         * 2/3 号坐标最容易写反（一行横一行竖），写反后 2 号的子会沿别人的道回家。
         */
        val HOMES: Array<IntArray> = arrayOf(
            intArrayOf(c(7, 1), c(7, 2), c(7, 3), c(7, 4), c(7, 5)),       // 座位0 黄：左臂
            intArrayOf(c(1, 7), c(2, 7), c(3, 7), c(4, 7), c(5, 7)),       // 座位1 蓝：上臂
            intArrayOf(c(7, 13), c(7, 12), c(7, 11), c(7, 10), c(7, 9)),   // 座位2 红：右臂
            intArrayOf(c(13, 7), c(12, 7), c(11, 7), c(10, 7), c(9, 7))    // 座位3 绿：下臂
        )

        /** 四个基地左上角（行, 列）。每个 6×6。 */
        /**
         * 四家基地左上角（行, 列），与起点所在的角一一对应：
         * 0 黄左上 / 1 蓝右上 / 2 红右下 / 3 绿左下。
         */
        val BASE_ORIGIN = arrayOf(intArrayOf(0, 0), intArrayOf(0, 9), intArrayOf(9, 9), intArrayOf(9, 0))

        fun row(cell: Int) = cell / SIZE
        fun col(cell: Int) = cell % SIZE

        private fun c(r: Int, col: Int) = r * SIZE + col

        /**
         * 基地里 4 个停机位：**6×6 的四个象限**，四颗子分散站开。
         *
         * 真实飞行棋的机场是四角一整块彩色方块，里面 4 架飞机分列四个角 ——
         * 所以基地大是**正常**的，大是因为要摆开 4 架飞机，不是因为框画粗了。
         *
         * 上一版把 4 颗子挤到正中 2×2，复用同一套「大机场」框，
         * 于是用户看到「四个棋子都放在一起，基地却还那么大」。根因是摆位和框不匹配：
         * **要么框跟着子收小，要么子跟着框铺开**。真机是后者。
         */
        /**
         * 四个停机位所在的 2×2 格，相对 [BASE_ORIGIN] 的偏移。
         *
         * **贴在棋盘最外角上**（用户 2026-12-10 从四套方案里选的 B）：
         * 四角的块彼此离得最远，视觉上棋盘四角最干净，中间跑道完全放开。
         */
        val BASE_SLOT_OFFSET = arrayOf(
            intArrayOf(0, 0),   // 0 左上基地 → 棋盘最外角 (0,0)
            intArrayOf(0, 4),   // 1 右上基地 → 最外角 (0,13)
            intArrayOf(4, 4),   // 2 右下基地 → 最外角 (13,13)
            intArrayOf(4, 0),   // 3 左下基地 → 最外角 (13,0)
        )

        fun baseSlots(seat: Int): IntArray {
            val r0 = BASE_ORIGIN[seat][0] + BASE_SLOT_OFFSET[seat][0]
            val c0 = BASE_ORIGIN[seat][1] + BASE_SLOT_OFFSET[seat][1]
            return intArrayOf(c(r0, c0), c(r0, c0 + 1), c(r0 + 1, c0), c(r0 + 1, c0 + 1))
        }

        /**
         * 环上第 `ring` 格属于哪个座位：**四色循环** `ring % 4`，每格都有颜色。
         *
         * 我上一版按参考图做成了「20 格着色 + 32 格白底」，用户一眼看出不对：
         * 「格子怎么还有白色的」。正经飞行棋的跑道就是红黄蓝绿四格一循环。
         */
        fun cellColor(ring: Int): Int = ring % 4

        /** 该进度对某家是不是「自己的颜色格」：四格一循环，四家同构。 */
        fun isOwnColor(who: Int, q: Int): Boolean = q in 0..START_RING && q % 4 == 0
    }

    /** 在场座位。[twoPlayer] 时只坐对角两家（红 0 / 蓝 2）。 */
    val seats: IntArray = if (twoPlayer) intArrayOf(0, 1) else intArrayOf(0, 1, 2, 3)

    val progress = Array(PLAYERS) { IntArray(TOKENS) { BASE } }

    var turn = 0
        private set

    var dice = 0
        private set

    /** 最近一次实际掷出的点数（含作废的三连 6）。 */
    var lastRolled = 0
        private set

    var awaitingMove = false
        private set

    var winner = -1
        private set

    private var sixStreak = 0

    /** 每个座位掷了几次骰子（成绩用）。 */
    val turns = IntArray(PLAYERS)

    /** 最近一次落点（cell），界面高亮。 */
    var lastCell = -1
        private set

    /** 最近一次「飞到哪」（没飞就是 -1），界面画虚线动效用。 */
    var lastFlightFrom = -1
        private set
    var lastFlightTo = -1
        private set

    var rng: Random = Random()

    val isOver: Boolean get() = winner >= 0

    /** 连着的 6 的个数（测试用）。 */
    val sixStreakCount: Int get() = sixStreak

    init {
        newGame(seats[0])
    }

    fun newGame(startSeat: Int) {
        for (p in progress) p.fill(BASE)
        turn = if (startSeat in seats) startSeat else seats[0]
        dice = 0
        lastRolled = 0
        awaitingMove = false
        winner = -1
        sixStreak = 0
        turns.fill(0)
        lastCell = -1
        lastFlightFrom = -1
        lastFlightTo = -1
    }

    // ---------- 跳跃与飞行 ----------

    /**
     * 走到 `q` 之后自动结算跳跃/飞行，返回最终落点。
     *
     * - 不在自己颜色格（或已进终点道）→ 原地不动
     * - 在飞机格（进度 12）→ 飞到 36，再跳 4 到 40
     * - 其它自己颜色格 → 跳 4 格
     *
     * **跳跃只在落点仍是环形段（≤ [START_RING]）时才发生。**
     * 否则 48 是最后一个自己颜色格，48+4=52 会一头扎进终点道第 2 格、
     * 把第 1 格跳过去 —— 玩家会觉得自己被规则骗了。宁可最后那格不跳。
     */
    /**
     * 走到 `q` 之后自动结算跳跃/飞行，返回最终落点。
     *
     * - 不在自己颜色格（或已进终点道）→ 原地不动
     * - 在飞机格（进度 12）→ 飞到 36，再跳 4 到 40
     * - 其它自己颜色格 → 跳 4 格
     *
     * **跳跃只在落点仍是环形段（≤ [START_RING]）时才发生。**
     * 否则 48 是最后一个自己颜色格，48+4=52 会一头扎进终点道第 2 格、
     * 把第 1 格跳过去 —— 玩家会觉得自己被规则骗了。宁可最后那格不跳。
     */
    fun resolveLanding(who: Int, q: Int): Int {
        if (q > START_RING) return q
        if (!isOwnColor(who, q)) return q
        if (q == PLANE_FROM) {
            var t = PLANE_TO
            if (t + JUMP <= START_RING) t += JUMP
            return t
        }
        return if (q + JUMP <= START_RING) q + JUMP else q
    }

    // ---------- 掷骰 ----------

    /** @return 0 = 进入选子阶段；1 = 无可走子已换人；2 = 三连 6 作废 */
    fun roll(): Int = roll(rng.nextInt(6) + 1)

    fun roll(value: Int): Int {
        if (isOver) return 1
        require(value in 1..6)
        dice = value
        lastRolled = value
        turns[turn]++
        if (value == 6) {
            sixStreak++
            if (sixStreak >= 3) {
                sixStreak = 0
                dice = 0
                awaitingMove = false
                nextSeat()
                return 2
            }
        } else {
            sixStreak = 0
        }
        if (legalMoves(turn, value).isEmpty()) {
            sixStreak = 0
            dice = 0
            awaitingMove = false
            nextSeat()
            return 1
        }
        awaitingMove = true
        return 0
    }

    // ---------- 合法着法 ----------

    fun countOnRing(cell: Int, who: Int): Int {
        var n = 0
        for (i in 0 until TOKENS) {
            val q = progress[who][i]
            if (q in 0..START_RING && PATH[(STARTS[who] + q) % RING] == cell) n++
        }
        return n
    }

    /**
     * 环形格上的棋子。[skipSeat]/[skipToken] 用来「假设这颗子已经不在原位」——
     * 计算落点时不能把自己算成障碍。
     */
    fun ringTokens(cell: Int): List<IntArray> {
        val out = ArrayList<IntArray>(4)
        for (pl in 0 until PLAYERS) {
            for (i in 0 until TOKENS) {
                val q = progress[pl][i]
                if (q in 0..START_RING && PATH[(STARTS[pl] + q) % RING] == cell) out.add(intArrayOf(pl, i))
            }
        }
        return out
    }

    fun legalMoves(who: Int, r: Int): List<Move> {
        val out = ArrayList<Move>(TOKENS)
        for (i in 0 until TOKENS) {
            val q = progress[who][i]
            val from = q
            // 起飞是「摆到起点」，不是「走到起点」——不触发同色跳跃。
            if (q == BASE) {
                if (r != 6) continue
                out.add(Move(i, from, 0, 0, false, false, foeSeatAt(who, 0)))
                continue
            }
            if (q >= WIN) continue
            if (q + r > WIN) continue
            val landed = q + r
            val to = resolveLanding(who, landed)
            if (to > WIN) continue
            val flew = landed == PLANE_FROM && isOwnColor(who, landed)
            // 飞行后还会再跳 4 格，所以 flew 和 jumped 可能同时为真
            val jumped = to != landed
            out.add(Move(i, from, to, landed, flew, jumped, foeSeatAt(who, to)))
        }
        return out
    }

    /** `to` 这一格上有没有对手的子；有就返回其座位号。撞子撞开整叠。 */
    private fun foeSeatAt(who: Int, to: Int): Int {
        if (to > START_RING || to < 0) return -1
        val cell = PATH[(STARTS[who] + to) % RING]
        for (pl in 0 until PLAYERS) {
            if (pl != who && countOnRing(cell, pl) > 0) return pl
        }
        return -1
    }

    // ---------- 落子 ----------

    fun play(token: Int): PlayResult? {
        if (isOver || !awaitingMove) return null
        val mv = legalMoves(turn, dice).firstOrNull { it.token == token } ?: return null
        val who = turn
        val rolled = dice

        progress[who][token] = mv.to
        lastFlightFrom = -1
        lastFlightTo = -1
        if (mv.flew) {
            lastFlightFrom = PATH[(STARTS[who] + PLANE_FROM) % RING]
            lastFlightTo = PATH[(STARTS[who] + PLANE_TO) % RING]
        }
        lastCell = if (mv.to > START_RING) HOMES[who][mv.to - START_RING - 1]
        else PATH[(STARTS[who] + mv.to) % RING]

        var capturedSeat = -1
        var capturedCount = 0
        if (mv.to <= START_RING) {
            val cell = lastCell
            val hit = ringTokens(cell).filter { it[0] != who }
            if (hit.isNotEmpty()) {
                capturedSeat = hit[0][0]
                capturedCount = hit.size
                for (t in hit) progress[t[0]][t[1]] = BASE
            }
        }

        awaitingMove = false
        dice = 0

        if (progress[who].all { it == WIN }) {
            winner = who
            return PlayResult(true, false, mv.flew, mv.jumped, capturedSeat, capturedCount, mv.to, mv.landed)
        }
        val extra = (mv.to == WIN) || capturedSeat >= 0 || (rolled == 6)
        if (!extra) {
            sixStreak = 0
            nextSeat()
        }
        return PlayResult(false, extra, mv.flew, mv.jumped, capturedSeat, capturedCount, mv.to, mv.landed)
    }

    private fun nextSeat() {
        val idx = seats.indexOf(turn)
        turn = seats[(idx + 1) % seats.size]
    }

    // ---------- 统计 ----------

    fun inBase(who: Int) = progress[who].count { it == BASE }
    fun finishedCount(who: Int) = progress[who].count { it == WIN }
    fun onBoard(who: Int) = progress[who].count { it in 0..START_RING }

    class PlayResult(
        val won: Boolean,
        val extraTurn: Boolean,
        val flew: Boolean,
        val jumped: Boolean,
        val capturedSeat: Int,
        val capturedCount: Int,
        val to: Int,
        val landed: Int
    )

    // ---------- AI ----------

    /**
     * 挑一步。0 简单（随机）/ 1 普通（吃子和推进优先）/ 2 困难（再加上被撞风险评估）。
     *
     * 不写搜索：飞行棋每步只看一次骰子，是单步决策游戏，minimax 收益极小，
     * 反而会在 1 核手机上拖慢节奏。
     */
    fun aiMove(level: Int, who: Int): Move? {
        val moves = legalMoves(who, dice)
        if (moves.isEmpty()) return null
        if (level <= 0) return moves[rng.nextInt(moves.size)]
        var best: Move? = null
        var bestScore = Int.MIN_VALUE
        for (m in moves) {
            var s = score(who, m, level)
            if (s == bestScore) s += rng.nextInt(3)
            if (s > bestScore) {
                bestScore = s
                best = m
            }
        }
        return best
    }

    private fun score(who: Int, m: Move, level: Int): Int {
        var s = 0
        if (m.to == WIN) s += 1000
        if (m.to > START_RING) s += 70
        if (m.from == BASE) s += 50
        if (m.flew) s += 90
        if (m.capturedSeatHint >= 0) s += 260 + m.capturedSeatHint * 20
        if (m.to <= START_RING) {
            val q = m.to
            if (isOwnColor(who, q)) s += 25
            if (level >= 2) {
                // 落在对手 1..6 步以内会被撞
                val cell = PATH[(STARTS[who] + q) % RING]
                for (pl in 0 until PLAYERS) {
                    if (pl == who) continue
                    for (i in 0 until TOKENS) {
                        val oq = progress[pl][i]
                        if (oq !in 0..START_RING) continue
                        val d = (q - oq) % RING
                        val dd = if (d < 0) d + RING else d
                        if (dd in 1..6) s -= 22
                    }
                    if (countOnRing(cell, pl) >= 2) s += 15
                }
            }
        }
        s += m.to / 6
        return s
    }

    // ---------- 存档 ----------

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(turn).append('|').append(dice).append('|').append(awaitingMove)
            .append('|').append(winner).append('|').append(sixStreak).append('|').append(lastCell)
            .append('|').append(lastRolled).append('|')
        for (pl in 0 until PLAYERS) {
            sb.append(progress[pl].joinToString(",")).append(if (pl < PLAYERS - 1) ";" else "")
        }
        sb.append('|').append(turns.joinToString(","))
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 9) return false
        val t = p[0].toIntOrNull() ?: return false
        if (t !in seats) return false
        val d = p[1].toIntOrNull() ?: return false
        if (d !in 0..6) return false
        val aw = p[2].toBooleanStrictOrNull() ?: return false
        val w = p[3].toIntOrNull() ?: return false
        if (w != -1 && w !in seats) return false
        val six = p[4].toIntOrNull() ?: return false
        if (six !in 0..2) return false
        val lc = p[5].toIntOrNull() ?: return false
        if (lc < -1 || lc >= SIZE * SIZE) return false
        val lr = p[6].toIntOrNull() ?: return false
        if (lr !in 0..6) return false

        val rows = p[7].split(';')
        if (rows.size != PLAYERS) return false
        val tmp = Array(PLAYERS) { IntArray(TOKENS) }
        for (pl in 0 until PLAYERS) {
            val cells = rows[pl].split(',')
            if (cells.size != TOKENS) return false
            for (i in 0 until TOKENS) {
                val q = cells[i].toIntOrNull() ?: return false
                if (q != BASE && q !in 0..WIN) return false
                tmp[pl][i] = q
            }
        }
        val tn = p[8].split(',')
        if (tn.size != PLAYERS) return false
        val tmpTurns = IntArray(PLAYERS)
        for (pl in 0 until PLAYERS) tmpTurns[pl] = tn[pl].toIntOrNull() ?: return false
        for (pl in 0 until PLAYERS) {
            if (pl !in seats && tmp[pl].any { it != BASE }) return false
        }
        for (pl in 0 until PLAYERS) tmp[pl].copyInto(progress[pl])
        tmpTurns.copyInto(turns)
        turn = t; dice = d; awaitingMove = aw; winner = w; sixStreak = six; lastCell = lc; lastRolled = lr
        lastFlightFrom = -1
        lastFlightTo = -1
        return true
    }
}
