package com.qr2017.game.ludo

import java.util.Random

/**
 * 飞行棋（Ludo）。纯 Kotlin，不碰 Android。
 *
 * ## 棋盘是 15×15，被切成四块 6×6 基地 + 一圈 52 格 + 四条 5 格终点道 + 中心
 *
 * 面积正好铺满：4×36 + 52 + 4×5 + 9 = 225。
 * **这个数字是硬约束**，不是巧合 —— 一旦某条路径算错，要么有格子重叠
 * （两个子叠在一格上互相看不见），要么中间留洞（走起来像跳格）。
 * `tools/ludo_check.py` 会把这条断言跑一遍，改动几何必须同步改那边。
 *
 * ## 进度编码（全模块只有这一种，界面和存档都按它算）
 *
 * - `BASE = -1`：在基地里，还没起飞
 * - `0..50`：环形路径上，相对**自己起点**走了多少格（51 格）
 * - `51..55`：进了自己的终点道，`55` 就是终点格
 *
 * 所以从起点走到终点一共 `55` 步。**必须正好走到 55**，多一步不能走 ——
 * 这是飞行棋「点数要刚好」的手感来源，不能改成"超了也算到"。
 *
 * ## 四条规则容易写错，逐条钉住
 *
 * 1. **进终点道后不会再被吃**：终点道是自家人走的，别的玩家根本到不了。
 * 2. **只在环形上吃子，且安全格不吃**：安全格 = 四家起点 + 各自起点后第 8 格。
 * 3. **路障**：任意一家在同一环形格叠了 2 颗以上，别人**既不能落在上面，也不能越过**。
 *    写成"只挡落点不挡路过"会让玩家眼睁睁看着对手穿过自己的双叠子。
 * 4. **三连 6 作废**：连着掷出三个 6，这一轮不算，直接换人。
 *    不写这条，6 的额外回合会让人一路连飞，一局几分钟就结束。
 *
 * ## 为什么「额外回合」有三个来源
 *
 * 掷 6 / 吃到子 / 到达终点，三者都奖励再掷一次。这是飞行棋的原始规则。
 * 少了任何一个，手感都会变闷（尤其吃子不给奖励，进攻就毫无收益）。
 */
class Ludo(val twoPlayer: Boolean = false) {

    /** 一步棋：把 [token] 从 [from] 挪到 [to]。 */
    class Move(val token: Int, val from: Int, val to: Int)

    companion object {
        const val SIZE = 15
        const val RING = 52
        const val HOME_LEN = 5
        const val START_RING = 50
        const val WIN = START_RING + HOME_LEN   // 55
        const val BASE = -1
        const val TOKENS = 4
        const val PLAYERS = 4

        /** 四家起点在环形上的下标，顺时针 90° 一个。 */
        val STARTS = intArrayOf(0, 13, 26, 39)

        /**
         * 环形路径，值 = `r * SIZE + c`（打包成一个 Int，界面直接拆）。
         *
         * 四条臂的**交界处是对角相接**（曼哈顿距离 2，共 4 处），
         * 这是真实飞行棋盘的标准形状 —— 环形不是正方形外框，
         * 而是沿四条臂来回折返的跑道。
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
         * 四条终点道，从外往内。末格紧贴中心 3×3。
         *
         * 下标顺序必须和 [STARTS] 一致：0 号在左上、1 号右上、2 号右下、3 号左下。
         * **2/3 号的两个坐标最容易写反**（一行写横、一行写竖），
         * 写反之后界面「看着没问题」，但 2 号玩家的子会沿着别人的道回家。
         * `ludo_check.py` 用 90° 旋转对称专门查这个。
         */
        val HOMES: Array<IntArray> = arrayOf(
            intArrayOf(c(7, 1), c(7, 2), c(7, 3), c(7, 4), c(7, 5)),
            intArrayOf(c(1, 7), c(2, 7), c(3, 7), c(4, 7), c(5, 7)),
            intArrayOf(c(7, 13), c(7, 12), c(7, 11), c(7, 10), c(7, 9)),
            intArrayOf(c(13, 7), c(12, 7), c(11, 7), c(10, 7), c(9, 7))
        )

        /** 四个基地的左上角（行, 列）。每个 6×6。 */
        val BASE_ORIGIN = arrayOf(intArrayOf(0, 0), intArrayOf(0, 9), intArrayOf(9, 9), intArrayOf(9, 0))

        /** 安全格：四家起点 + 各自起点后第 8 格，共 8 个。落在上面不会被吃。 */
        val SAFE: BooleanArray = BooleanArray(RING).also { s ->
            for (st in STARTS) {
                s[st % RING] = true
                s[(st + 8) % RING] = true
            }
        }

        /** 界面用：`r * SIZE + c` 拆行/列。 */
        fun row(cell: Int) = cell / SIZE
        fun col(cell: Int) = cell % SIZE

        private fun c(r: Int, col: Int) = r * SIZE + col

        /** 基地里 4 个摆子位（不在走子路径上，纯装饰）。 */
        fun baseSlots(seat: Int): IntArray {
            val (r0, c0) = BASE_ORIGIN[seat][0] to BASE_ORIGIN[seat][1]
            return intArrayOf(c(r0 + 1, c0 + 1), c(r0 + 1, c0 + 3), c(r0 + 3, c0 + 1), c(r0 + 3, c0 + 3))
        }

        /** 中心 3×3 的左上角。 */
        const val CENTER_R = 6
        const val CENTER_C = 6
    }

    /** 在场上的玩家座位。[twoPlayer] 时只坐对角两家。 */
    val seats: IntArray = if (twoPlayer) intArrayOf(0, 2) else intArrayOf(0, 1, 2, 3)

    /** `p[seat][token]` = 进度码（[BASE] / 0..[WIN]）。 */
    val progress = Array(PLAYERS) { IntArray(TOKENS) { BASE } }

    /** 当前该谁掷骰。 */
    var turn = 0
        private set

    /** 本次掷出的点数，0 表示还没掷。 */
    var dice = 0
        private set

    /** 最近一次实际掷出的点数（哪怕随后因为三连 6 作废）。界面画骰面用。 */
    var lastRolled = 0
        private set

    /** 是否在等玩家选子（掷完 6 或有多步可走时）。 */
    var awaitingMove = false
        private set

    /** 赢家座位，-1 未结束。 */
    var winner = -1
        private set

    /** 连着的 6 的个数。 */
    private var sixStreak = 0

    /** 每个座位走了多少「轮」（成绩用：赢了记自己的回合数）。 */
    val turns = IntArray(PLAYERS)

    /** 最近一次落点（cell），界面高亮。 */
    var lastCell = -1
        private set

    /** 掷骰用，测试里可替换成固定序列。 */
    var rng: Random = Random()

    val isOver: Boolean get() = winner >= 0

    /** 连着的 6 的个数（测试与界面调试用，只读）。 */
    val sixStreakCount: Int get() = sixStreak

    init {
        newGame(seats[0])
    }

    fun newGame() {
        newGame(startSeat = seats[0])
    }

    /** @param startSeat 第一个掷骰的座位。玩家选后手时传 `seats[1]`。 */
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
    }

    // ---------- 掷骰 ----------

    /**
     * 掷骰并结算「能不能走」。
     *
     * @return 0 = 进入选子阶段；1 = 无子可走，已自动换人；2 = 三连 6 作废
     */
    fun roll(): Int = roll(rng.nextInt(6) + 1)

    /** 指定点数（测试用）。 */
    fun roll(value: Int): Int {
        if (isOver) return 1
        require(value in 1..6)
        dice = value
        lastRolled = value
        // 成绩用「自己掷了几次骰子」。放在这里而不是 nextSeat 里数轮数 ——
        // 数轮数会把「别人的回合」也算进来，四人局和双人局的数字没法比。
        turns[turn]++
        if (value == 6) {
            sixStreak++
            if (sixStreak >= 3) {
                // 三连 6：本轮作废，直接换人。骰子清空，避免界面还显示一个 6
                sixStreak = 0
                dice = 0
                awaitingMove = false
                nextSeat()
                return 2
            }
        } else {
            sixStreak = 0
        }

        val moves = legalMoves(turn, value)
        if (moves.isEmpty()) {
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

    /** 环形格 `cell` 上属于 `who` 的张数。 */
    fun countOnRing(cell: Int, who: Int): Int {
        var n = 0
        for (i in 0 until TOKENS) {
            val q = progress[who][i]
            if (q in 0..START_RING && PATH[(STARTS[who] + q) % RING] == cell) n++
        }
        return n
    }

    /** 环形格上某家的进度列表（界面画叠子要拆开）。 */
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

    /** 该环形格对 `who` 是不是路障（别人在上面叠了 ≥2 颗）。 */
    fun isBlocked(cell: Int, who: Int): Boolean {
        for (pl in 0 until PLAYERS) {
            if (pl == who) continue
            if (countOnRing(cell, pl) >= 2) return true
        }
        return false
    }

    fun legalMoves(who: Int, r: Int): List<Move> {
        val out = ArrayList<Move>(TOKENS)
        for (i in 0 until TOKENS) {
            val q = progress[who][i]
            if (q == BASE) {
                // 起飞必须掷 6；且起点格若被路障占着，也飞不起来
                if (r == 6 && !isBlocked(PATH[STARTS[who] % RING], who)) {
                    out.add(Move(i, BASE, 0))
                }
                continue
            }
            if (q >= WIN) continue
            val to = q + r
            if (to > WIN) continue          // 必须正好到终点，多了不能走
            if (crossesBlock(who, q, to)) continue
            // 落点若在环形上，不能是别人的路障
            if (to <= START_RING && isBlocked(PATH[(STARTS[who] + to) % RING], who)) continue
            out.add(Move(i, q, to))
        }
        return out
    }

    /** 从 `from` 走到 `to`（都在环形段内）途中是否越过路障。 */
    private fun crossesBlock(who: Int, from: Int, to: Int): Boolean {
        if (from > START_RING) return false
        val end = minOf(to, START_RING)
        var q = from + 1
        while (q <= end) {
            if (isBlocked(PATH[(STARTS[who] + q) % RING], who)) return true
            q++
        }
        return false
    }

    // ---------- 落子 ----------

    /**
     * 走一步。[token] 必须是 [legalMoves] 里的那个棋号。
     *
     * @return 被吃掉的棋子信息，或 null
     */
    fun play(token: Int): PlayResult? {
        if (isOver || !awaitingMove) return null
        val mv = legalMoves(turn, dice).firstOrNull { it.token == token } ?: return null
        val who = turn
        // 必须先存下来：下面 dice 要清零，而「掷 6 给额外回合」要用原值判断。
        // 第一版就是先清零再判，结果掷 6 永远不给额外回合，整局节奏全塌了。
        val rolled = dice
        var captured = -1
        var capturedSeat = -1
        var reachedHomeLane = false

        progress[who][token] = mv.to
        if (mv.to > START_RING) {
            reachedHomeLane = mv.from <= START_RING
            lastCell = HOMES[who][mv.to - START_RING - 1]
        } else {
            val cell = PATH[(STARTS[who] + mv.to) % RING]
            lastCell = cell
            if (!SAFE[(STARTS[who] + mv.to) % RING]) {
                captured = captureAt(cell, who)
                if (captured >= 0) capturedSeat = captured
            }
        }

        awaitingMove = false
        dice = 0

        if (progress[who].all { it == WIN }) {
            winner = who
            return PlayResult(true, false, false, capturedSeat, captured, -1)
        }

        // 额外回合：掷 6 / 吃子 / 到达终点。三连 6 已在 roll 里拦掉，
        // 所以进到这里掷 6 的连击计数保留，交给下一次 roll 继续数。
        val extra = (mv.to == WIN) || capturedSeat >= 0 || (rolled == 6)
        if (!extra) {
            sixStreak = 0
            nextSeat()
        }
        return PlayResult(false, extra, reachedHomeLane, capturedSeat, captured, mv.to)
    }

    /**
     * 落点 `cell` 上若有且仅有一颗敌子，把它送回基地并返回其座位；否则 -1。
     *
     * 只吃单颗：叠了两颗就是路障，上面 [legalMoves] 已经不让落。
     */
    private fun captureAt(cell: Int, who: Int): Int {
        for (pl in 0 until PLAYERS) {
            if (pl == who) continue
            val hit = (0 until TOKENS).filter { i ->
                val q = progress[pl][i]
                q in 0..START_RING && PATH[(STARTS[pl] + q) % RING] == cell
            }
            if (hit.size == 1) {
                progress[pl][hit[0]] = BASE
                return pl
            }
        }
        return -1
    }

    private fun nextSeat() {
        val idx = seats.indexOf(turn)
        val nextIdx = (idx + 1) % seats.size
        turn = seats[nextIdx]
    }

    // ---------- 统计 ----------

    fun inBase(who: Int) = progress[who].count { it == BASE }
    fun finishedCount(who: Int) = progress[who].count { it == WIN }
    fun onBoard(who: Int) = progress[who].count { it in 0..START_RING }

    /** 已走步数合计（近似进度，界面显示"进度 x/220"）。 */
    fun progressSum(who: Int) = progress[who].filter { it >= 0 }.sum()

    class PlayResult(
        val won: Boolean,
        val extraTurn: Boolean,
        val enteredHomeLane: Boolean,
        val capturedSeat: Int,
        val capturedToken: Int,
        val to: Int
    )

    // ---------- AI ----------

    /**
     * 挑一步。[level]：0 简单（纯随机）/ 1 普通（吃子和回家优先）/ 2 困难（再加风险评估）。
     *
     * ## 为什么困难档不写"搜索"
     *
     * 飞行棋的隐藏信息只有对手掷骰，盘面完全公开，并且**每一步都只看一次骰子** ——
     * 这是一个"单步决策"游戏，minimax 的收益极小，反而会把 1 核手机拖慢。
     * 困难档做的是「期望值评估」：把落点放回对手的可达范围里算一次，
     * 比盲目搜索更贴近真人下法，也快得多。
     */
    fun aiMove(level: Int, who: Int): Move? {
        val moves = legalMoves(who, dice)
        if (moves.isEmpty()) return null
        if (level <= 0) return moves[rng.nextInt(moves.size)]

        var best: Move? = null
        var bestScore = Int.MIN_VALUE
        for (m in moves) {
            var s = score(who, m, level)
            // 同分时随机，避免"每次都走同一个子"看起来像机器人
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
        if (m.to > START_RING) s += 60
        if (m.from == BASE) s += 50          // 起飞，盘上人多才有威胁
        // 吃子
        if (m.to <= START_RING) {
            val cell = PATH[(STARTS[who] + m.to) % RING]
            if (!SAFE[(STARTS[who] + m.to) % RING]) {
                for (pl in 0 until PLAYERS) {
                    if (pl != who && countOnRing(cell, pl) == 1) { s += 260; break }
                }
            }
            if (SAFE[(STARTS[who] + m.to) % RING]) s += 35
        }
        // 让子靠近终点道
        s += m.to / 6

        if (level >= 2 && m.to <= START_RING) {
            val p = m.to
            for (pl in 0 until PLAYERS) {
                if (pl == who) continue
                for (i in 0 until TOKENS) {
                    val q = progress[pl][i]
                    if (q !in 0..START_RING) continue
                    val d = ((p - q) % RING + RING) % RING
                    if (d in 1..6) s -= 22      // 对手下一手可能吃到我
                }
            }
        }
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

        // 先解析到本地数组，全部通过才写回 —— 读到坏存档时不能把当前局面
        // 污染成"一半新一半旧"，那比读不回来更糟（玩家会接着半个残局下）。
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

        // 非在场座位必须全在基地，否则读回来会多出"幽灵子"
        for (pl in 0 until PLAYERS) {
            if (pl !in seats && tmp[pl].any { it != BASE }) return false
        }

        for (pl in 0 until PLAYERS) tmp[pl].copyInto(progress[pl])
        tmpTurns.copyInto(turns)
        turn = t; dice = d; awaitingMove = aw; winner = w; sixStreak = six; lastCell = lc; lastRolled = lr
        return true
    }
}
