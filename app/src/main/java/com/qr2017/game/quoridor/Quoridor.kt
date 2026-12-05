package com.qr2017.game.quoridor

import kotlin.random.Random

/**
 * 步步围（Quoridor）规则层 + AI。纯 Kotlin，不碰 Android。
 *
 * ## 棋盘
 *
 * 9×9 格。两人各一枚棋子，从**自己那一边的正中**出发（0 号在上、1 号在下），
 * 谁先走到**对边底线**谁赢。每方 10 面墙。
 *
 * 一格 = 1 单位；墙放在**格线**上，长 2 单位，横竖都占两格。
 * 所以墙的槽位是 8×8：
 *
 * - `hWall[r][c]`：横墙，压在「第 r 行与 r+1 行之间」，跨第 c、c+1 列；
 * - `vWall[r][c]`：竖墙，压在「第 c 列与 c+1 列之间」，跨第 r、r+1 行。
 *
 * 这两种编号有个好处：**唯一会真正交叉的组合就是 `hWall[r][c]` 与
 * `vWall[r][c]` 同坐标**。其余相邻情况都只是端点相接，规则允许。
 * 判交叉只要查这一对，不用算几何。
 *
 * ## 走子
 *
 * - 正走一格到相邻空格；
 * - 对面那颗子在旁边时**跳过它**；
 * - 跳过被墙或边界挡住时，可以**斜着走**到对方侧边那一格。
 *
 * ## 放墙的合法性
 *
 * 1. 不能与已有墙重叠/交叉；
 * 2. **必须给双方都留下通往各自底线的路** —— 把对手彻底封死是不允许的。
 *    这条判据用 BFS，是整局里唯一「有全局性质」的规则。
 *
 * ## token（联机）
 *
 * `p5,4`（走子）/ `h3,2`（横墙）/ `v3,2`（竖墙）。**一位前缀 + 两个数**，
 * 无空格、可确定性重放。轮次只能问 [turn]，不能数着法 —— 放墙和走子都在同一手。
 */
class Quoridor(
    private val rng: Random = Random.Default
) {

    companion object {
        const val ROWS = 9
        const val COLS = 9
        const val CELLS = ROWS * COLS

        /** 每方墙数。 */
        const val WALLS = 10

        /** 0 号先手（起点在下），1 号后手（起点在上）。 */
        const val P0 = 0
        const val P1 = 1

        /** 0 号要走到第 0 行，1 号要走到第 8 行。 */
        fun goalRow(seat: Int) = if (seat == P0) 0 else ROWS - 1

        /** 起点：自己那侧正中。 */
        fun startCell(seat: Int) =
            if (seat == P0) idxOf(ROWS - 1, COLS / 2) else idxOf(0, COLS / 2)

        fun idxOf(r: Int, c: Int) = r * COLS + c
        fun rowOf(i: Int) = i / COLS
        fun colOf(i: Int) = i % COLS
    }

    /** 两个棋子的格子下标。 */
    val pawn = intArrayOf(startCell(P0), startCell(P1))

    /** 剩余墙数。 */
    val wallsLeft = intArrayOf(WALLS, WALLS)

    /** 横墙 8×8。 */
    val hWall = BooleanArray(8 * 8)

    /** 竖墙 8×8。 */
    val vWall = BooleanArray(8 * 8)

    var turn = P0
        private set

    var winner = -1
        private set

    /** 走了几手（走子与放墙都算一手）。 */
    var plies = 0
        private set

    val isOver: Boolean get() = winner >= 0

    fun reset() {
        pawn[P0] = startCell(P0)
        pawn[P1] = startCell(P1)
        wallsLeft[P0] = WALLS
        wallsLeft[P1] = WALLS
        hWall.fill(false)
        vWall.fill(false)
        turn = P0
        winner = -1
        plies = 0
    }

    // ---------- 墙的几何 ----------

    private fun hAt(r: Int, c: Int) = r in 0..7 && c in 0..7 && hWall[r * 8 + c]
    private fun vAt(r: Int, c: Int) = r in 0..7 && c in 0..7 && vWall[r * 8 + c]

    /**
     * 从 (r,c) 往下走到 (r+1,c) 有没有被墙挡。
     *
     * `hWall[r][c]` 覆盖第 c、c+1 列，`hWall[r][c-1]` 覆盖第 c-1、c 列 ——
     * 两者都会挡住第 c 列的竖向通行。
     */
    private fun blockedDown(r: Int, c: Int) = hAt(r, c) || hAt(r, c - 1)

    /** 从 (r,c) 往右走到 (r,c+1) 有没有被墙挡。 */
    private fun blockedRight(r: Int, c: Int) = vAt(r, c) || vAt(r - 1, c)

    private fun canStep(r: Int, c: Int, dr: Int, dc: Int): Boolean {
        val r2 = r + dr
        val c2 = c + dc
        if (r2 !in 0 until ROWS || c2 !in 0 until COLS) return false
        if (dr == 1) return !blockedDown(r, c)
        if (dr == -1) return !blockedDown(r2, c)
        if (dc == 1) return !blockedRight(r, c)
        return !blockedRight(r, c2)
    }

    // ---------- 走子 ----------

    /**
     * 某一方的棋子现在能走到哪些格。
     *
     * 含「跳过对方」与「跳过被挡则斜走」。界面用它画落点提示。
     */
    fun pawnTargets(seat: Int): List<Int> {
        if (isOver) return emptyList()
        val cur = pawn[seat]
        val opp = pawn[1 - seat]
        val r = rowOf(cur)
        val c = colOf(cur)
        val out = ArrayList<Int>(6)

        for ((dr, dc) in DIRS) {
            if (!canStep(r, c, dr, dc)) continue
            val r2 = r + dr
            val c2 = c + dc
            val t = idxOf(r2, c2)
            if (t != opp) {
                out.add(t)
                continue
            }
            // 对面那颗子在旁边：先试直跳
            if (canStep(r2, c2, dr, dc)) {
                out.add(idxOf(r2 + dr, c2 + dc))
                continue
            }
            // 直跳被墙或边界挡住 → 斜走到对方两侧。
            //
            // 斜走按「两步路径」判：先侧移一格，再沿着原方向前进一格。
            // 官方规则只要求斜落点为空，但完全不查墙会让人穿墙斜走，
            // 所以这里用两步都验 —— 略严于官方，但符合直觉。
            for ((pdr, pdc) in PERP(dr, dc)) {
                if (!canStep(r, c, pdr, pdc)) continue
                val midR = r + pdr
                val midC = c + pdc
                if (!canStep(midR, midC, dr, dc)) continue
                val rr = midR + dr
                val cc = midC + dc
                if (rr !in 0 until ROWS || cc !in 0 until COLS) continue
                out.add(idxOf(rr, cc))
            }
        }
        return out
    }

    private fun PERP(dr: Int, dc: Int): List<Pair<Int, Int>> =
        if (dr != 0) listOf(0 to -1, 0 to 1) else listOf(-1 to 0, 1 to 0)

    /** 走子。成功则换手。 */
    fun movePawn(to: Int): Boolean {
        if (isOver) return false
        if (to !in 0 until CELLS) return false
        if (!pawnTargets(turn).contains(to)) return false
        pawn[turn] = to
        plies++
        if (rowOf(to) == goalRow(turn)) {
            winner = turn
            return true
        }
        turn = 1 - turn
        return true
    }

    // ---------- 放墙 ----------

    /** 这个槽位能不能放这块墙（不看连通性）。 */
    fun wallSlotFree(horizontal: Boolean, r: Int, c: Int): Boolean {
        if (r !in 0..7 || c !in 0..7) return false
        if (isOver) return false
        if (wallsLeft[turn] <= 0) return false
        return if (horizontal) {
            !hAt(r, c) && !hAt(r, c - 1) && !hAt(r, c + 1) && !vAt(r, c)
        } else {
            !vAt(r, c) && !vAt(r - 1, c) && !vAt(r + 1, c) && !hAt(r, c)
        }
    }

    /**
     * 放墙。四道闸：槽位合法 / 手上有墙 / 两侧都还有路 / 落完换手。
     *
     * **「两侧都还有路」是这条规则里唯一需要 BFS 的地方**，
     * 也是新手最容易漏的一条：不查的话可以一路把对手封死。
     */
    fun placeWall(horizontal: Boolean, r: Int, c: Int): Boolean {
        if (!wallSlotFree(horizontal, r, c)) return false
        // 先摆上，再验连通，不通就撤 —— 比「先模拟一份副本」省一次 81 格数组分配
        val arr = if (horizontal) hWall else vWall
        val i = r * 8 + c
        arr[i] = true
        if (!bothConnected()) {
            arr[i] = false
            return false
        }
        wallsLeft[turn]--
        plies++
        turn = 1 - turn
        return true
    }

    /** 两方是否都还能走到各自的底线。 */
    fun bothConnected(): Boolean =
        distanceToGoal(P0) >= 0 && distanceToGoal(P1) >= 0

    /**
     * 从 [seat] 的棋子到它底线的**最短步数**，走不到返回 -1。
     *
     * BFS，9×9 最多 81 格，每次都重算完全够（一局最多 200 手）。
     *
     * **不把对方棋子当障碍**：这是有意的。放墙的合法性判据（见 [bothConnected]）
     * 在官方规则里只看墙不看棋子 —— 棋子能被跳过去，不该因为「对方站在路口」
     * 就判成此路不通，那会把大量合法墙位误判成非法。
     */
    fun distanceToGoal(seat: Int): Int {
        val start = pawn[seat]
        val goal = goalRow(seat)
        if (rowOf(start) == goal) return 0
        val dist = IntArray(CELLS) { -1 }
        val q = ArrayDeque<Int>()
        dist[start] = 0
        q.addLast(start)
        while (q.isNotEmpty()) {
            val cur = q.removeFirst()
            val d = dist[cur]
            val r = rowOf(cur)
            val c = colOf(cur)
            if (r == goal) return d
            for ((dr, dc) in DIRS) {
                if (!canStep(r, c, dr, dc)) continue
                val t = idxOf(r + dr, c + dc)
                if (dist[t] >= 0) continue
                dist[t] = d + 1
                q.addLast(t)
            }
        }
        return -1
    }

    /** 某一方现在轮到没有。 */
    fun isMyTurnSeat(seat: Int) = !isOver && turn == seat

    // ---------- AI ----------

    /**
     * AI 选一手。返回 token（和联机同一套），无着返回 null。
     *
     * 只看两件事：**自己的路是不是更短了**、**对手的路是不是更长了**。
     * 这是 Quoridor 最有效的一条启发式 —— 墙的价值几乎完全体现在这两个数上。
     */
    fun aiMove(level: Int, seat: Int = turn): String? {
        if (isOver || turn != seat) return null
        val me = seat
        val opp = 1 - seat

        // 候选：所有走子 + 一部分放墙
        data class Cand(val token: String, val score: Int)
        val cands = ArrayList<Cand>()

        // 走子
        for (t in pawnTargets(me)) {
            val before = distanceToGoal(me)
            val save = pawn[me]
            pawn[me] = t
            val after = distanceToGoal(me)
            pawn[me] = save
            var s = (before - after) * 100
            // 走得离底线越近越好（同分时倾向推进）
            s += (ROWS - Math.abs(rowOf(t) - goalRow(me)))
            cands.add(Cand("p${rowOf(t)},${colOf(t)}", s))
        }

        // 放墙：只挑对手路径附近的槽位，否则 8×8×2 全试太浪费
        if (wallsLeft[me] > 0) {
            val oppPath = pathCells(opp)
            for (horizontal in listOf(true, false)) {
                for (r in 0..7) {
                    for (c in 0..7) {
                        if (!wallSlotFree(horizontal, r, c)) continue
                        // 只考虑贴着对手路径的墙
                        if (!nearPath(horizontal, r, c, oppPath)) continue
                        val arr = if (horizontal) hWall else vWall
                        val i = r * 8 + c
                        arr[i] = true
                        val ok = bothConnected()
                        val dOpp = if (ok) distanceToGoal(opp) else -1
                        val dMe = if (ok) distanceToGoal(me) else -1
                        arr[i] = false
                        if (!ok) continue
                        // 墙的收益 = 对手变慢 + 自己（如果反而变慢就减分）
                        val gain = (dOpp - distanceToGoal(opp)) * 60
                        val selfLoss = (dMe - distanceToGoal(me)) * 60
                        cands.add(
                            Cand(
                                (if (horizontal) "h" else "v") + "$r,$c",
                                gain - selfLoss
                            )
                        )
                    }
                }
            }
        }

        if (cands.isEmpty()) return null
        return when (level) {
            0 -> {
                // 简单：在「不亏」的着法里随机，且多半直接走子
                val moveOnly = cands.filter { it.token.startsWith("p") }
                if (moveOnly.isNotEmpty() && rng.nextInt(3) != 0) {
                    moveOnly[rng.nextInt(moveOnly.size)].token
                } else {
                    cands[rng.nextInt(cands.size)].token
                }
            }
            1 -> {
                val top = cands.sortedByDescending { it.score }.take(4)
                top[rng.nextInt(top.size)].token
            }
            else -> cands.maxByOrNull { it.score }?.token
        }
    }

    /** 某一方到终点的最短路径上的格子（BFS 回溯）。给 AI 挑墙位置用。 */
    private fun pathCells(seat: Int): Set<Int> {
        val start = pawn[seat]
        val goal = goalRow(seat)
        val prev = IntArray(CELLS) { -2 }
        val q = ArrayDeque<Int>()
        prev[start] = -1
        q.addLast(start)
        var hit = -1
        while (q.isNotEmpty()) {
            val cur = q.removeFirst()
            if (rowOf(cur) == goal) { hit = cur; break }
            val r = rowOf(cur)
            val c = colOf(cur)
            for ((dr, dc) in DIRS) {
                if (!canStep(r, c, dr, dc)) continue
                val t = idxOf(r + dr, c + dc)
                if (prev[t] != -2) continue
                prev[t] = cur
                q.addLast(t)
            }
        }
        val out = HashSet<Int>()
        var cur = hit
        while (cur >= 0) {
            out.add(cur)
            cur = prev[cur]
        }
        return out
    }

    /** 这块墙是不是贴在 [path] 上某格的边界。 */
    private fun nearPath(horizontal: Boolean, r: Int, c: Int, path: Set<Int>): Boolean {
        if (path.isEmpty()) return false
        return if (horizontal) {
            // 横墙在第 r/r+1 行之间，覆盖第 c、c+1 列
            for (cc in intArrayOf(c, c + 1)) {
                if (idxOf(r, cc) in path || idxOf(r + 1, cc) in path) return true
            }
            false
        } else {
            for (rr in intArrayOf(r, r + 1)) {
                if (idxOf(rr, c) in path || idxOf(rr, c + 1) in path) return true
            }
            false
        }
    }

    // ---------- token ----------

    /** 把一手解析成动作。非法返回 null。 */
    fun parseToken(token: String): Action? {
        if (token.length < 3) return null
        val kind = token[0]
        val rest = token.substring(1)
        val parts = rest.split(',')
        if (parts.size != 2) return null
        val a = parts[0].toIntOrNull() ?: return null
        val b = parts[1].toIntOrNull() ?: return null
        return when (kind) {
            'p' -> if (a in 0 until ROWS && b in 0 until COLS) Action.Move(idxOf(a, b)) else null
            'h' -> if (a in 0..7 && b in 0..7) Action.Wall(true, a, b) else null
            'v' -> if (a in 0..7 && b in 0..7) Action.Wall(false, a, b) else null
            else -> null
        }
    }

    /** 落一手（token 形态）。 */
    fun play(token: String): Boolean = when (val a = parseToken(token)) {
        is Action.Move -> movePawn(a.to)
        is Action.Wall -> placeWall(a.horizontal, a.r, a.c)
        null -> false
    }

    sealed class Action {
        data class Move(val to: Int) : Action()
        data class Wall(val horizontal: Boolean, val r: Int, val c: Int) : Action()
    }

    // ---------- 存档 ----------

    /** `1|turn|winner|plies|w0|w1|p0|p1|hbits|vbits` */
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append("1|").append(turn).append('|').append(winner).append('|').append(plies)
            .append('|').append(wallsLeft[0]).append('|').append(wallsLeft[1])
            .append('|').append(pawn[0]).append('|').append(pawn[1]).append('|')
        for (i in 0 until 64) sb.append(if (hWall[i]) '1' else '0')
        sb.append('|')
        for (i in 0 until 64) sb.append(if (vWall[i]) '1' else '0')
        return sb.toString()
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 10) return false
        val t = p[1].toIntOrNull() ?: return false
        val w = p[2].toIntOrNull() ?: return false
        val n = p[3].toIntOrNull() ?: return false
        val w0 = p[4].toIntOrNull() ?: return false
        val w1 = p[5].toIntOrNull() ?: return false
        val p0 = p[6].toIntOrNull() ?: return false
        val p1 = p[7].toIntOrNull() ?: return false
        if (t != P0 && t != P1) return false
        if (w < -1 || w > 1) return false
        if (w0 !in 0..WALLS || w1 !in 0..WALLS) return false
        if (p0 !in 0 until CELLS || p1 !in 0 until CELLS || p0 == p1) return false
        if (p[8].length != 64 || p[9].length != 64) return false
        val nh = BooleanArray(64)
        val nv = BooleanArray(64)
        for (i in 0 until 64) {
            nh[i] = p[8][i] == '1'
            nv[i] = p[9][i] == '1'
        }
        nh.copyInto(hWall)
        nv.copyInto(vWall)
        turn = t
        winner = w
        plies = n
        wallsLeft[0] = w0
        wallsLeft[1] = w1
        pawn[0] = p0
        pawn[1] = p1
        return true
    }

    private val DIRS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
}
