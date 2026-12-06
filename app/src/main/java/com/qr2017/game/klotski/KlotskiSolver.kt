package com.qr2017.game.klotski

/**
 * 华容道求解器。
 *
 * BFS 全展开，所以给出的**一定是最少步数**的走法 —— 拿它当提示，
 * 玩家照着走就是最优解，不会出现「照提示走反而绕远」这种更气人的事。
 *
 * ## 为什么能在手机上实时算
 *
 * 一次往返最多扩充约 24 万个状态（最难那局「横刀立马」实测 23791 个），
 * pc 上 0.5 秒。手机上慢三四倍也就两秒，点一下提示等一下完全可以接受，
 * 所以**不需要预先存死答案**：存死答案的话，玩家走到半路就没提示了
 * （答案是从开局算的，中途局面根本对不上）。
 *
 * ## 去重键的坑
 *
 * 同形状的棋子（四个竖将、四个卒）互换之后是**同一个局面**，
 * 所以去重键是排序后的坐标 + 形状。但排完序就丢了「哪块是哪块」，
 * 不能直接拿它回溯路径 —— 所以另外用 father 数组按状态下标存树，
 * 回溯出来的每一步都落在真实状态上。这条在 Python 里验过：
 * 117 步的路径逐步回放，每一步都合法，最后曹操确实停在出口。
 */
object KlotskiSolver {

    /** 一步：把 [id] 这块棋子挪一格。 */
    class Move(val id: Int, val dr: Int, val dc: Int)

    private val DR = intArrayOf(-1, 1, 0, 0)
    private val DC = intArrayOf(0, 0, -1, 1)

    /** 方向的中文说法，界面提示用。 */
    fun dirName(dr: Int, dc: Int): String = when {
        dr < 0 -> "上"
        dr > 0 -> "下"
        dc < 0 -> "左"
        else -> "右"
    }

    /**
     * 状态上限。
     *
     * 实测最难的「横刀立马」整棵树只有约 2.4 万个状态，12 种布局里没有一个
     * 超过 3 万，所以 12 万已经很宽松。**不能随手调大**：每个状态要存
     * 20 个 int 的坐标快照 + 一个去重字符串，40 万状态峰值就是 40 MB 上下 ——
     * 本项目在 `ArrayList<Int>` 装箱 70 万个时真的 OOM 过一次。
     */
    private const val MAX_STATES = 120_000

    /** 求解当前盘面。 */
    fun solve(g: Klotski, maxStates: Int = MAX_STATES): List<Move>? {
        val n = g.pieces.size
        val w = IntArray(n) { g.pieces[it].w }
        val h = IntArray(n) { g.pieces[it].h }
        val pos = IntArray(n * 2)
        for (i in 0 until n) {
            pos[i * 2] = g.pieces[i].r
            pos[i * 2 + 1] = g.pieces[i].c
        }
        return solve(pos, w, h, maxStates)
    }

    /**
     * 从一份**快照**求解。
     *
     * 特意做成吃数组而不是吃 [Klotski]：界面会在后台线程里算，
     * 而玩家随时可能继续拖棋子。传数组 = 传一份拍下来的局面，
     * 算的时候盘面怎么变都不影响这次搜索。
     *
     * @param pos `[r0,c0,r1,c1,...]`
     * @param w 每块棋子的宽
     * @param h 每块棋子的高
     */
    fun solve(pos: IntArray, w: IntArray, h: IntArray, maxStates: Int = MAX_STATES): List<Move>? {
        val n = w.size
        if (pos.size != n * 2) return null

        if (isSolved(pos, w, h)) return emptyList()

        val states = ArrayList<IntArray>()
        val father = ArrayList<Int>()
        val moves = ArrayList<Move?>()
        val seen = HashSet<String>()

        states.add(pos)
        father.add(-1)
        moves.add(null)
        seen.add(key(pos, w, h))

        var head = 0
        var goal = -1
        val occ = Array(Klotski.ROWS) { IntArray(Klotski.COLS) }

        while (head < states.size && goal < 0) {
            val cur = states[head]

            // 每层重建占位表：10 块棋子 20 格，比维护增量索引省心得多，
            // 也不会出现「索引和实物不同步」这种只在某几步之后才炸的病。
            for (r in 0 until Klotski.ROWS) for (c in 0 until Klotski.COLS) occ[r][c] = -1
            for (i in 0 until n) {
                val r0 = cur[i * 2]
                val c0 = cur[i * 2 + 1]
                for (rr in r0 until r0 + h[i]) for (cc in c0 until c0 + w[i]) occ[rr][cc] = i
            }

            var done = false
            // ⚠️ 不能写成 `for (i in 0 until n && !done)`：`&&` 的优先级低于 `until`，
            // 解析成 `(0 until n) && !done`，`i` 就成了 IntRange 而不是 Int ——
            // 报错会指向后面用 `i` 的每一行（`cur[i * 2]` 之类），看起来像别处错了。
            for (i in 0 until n) {
                if (done) break
                val r0 = cur[i * 2]
                val c0 = cur[i * 2 + 1]
                for (d in 0 until 4) {
                    val nr = r0 + DR[d]
                    val nc = c0 + DC[d]
                    if (nr < 0 || nc < 0) continue
                    if (nr + h[i] > Klotski.ROWS || nc + w[i] > Klotski.COLS) continue

                    var ok = true
                    for (rr in nr until nr + h[i]) {
                        for (cc in nc until nc + w[i]) {
                            val o = occ[rr][cc]
                            if (o != -1 && o != i) {
                                ok = false
                                break
                            }
                        }
                        if (!ok) break
                    }
                    if (!ok) continue

                    val nxt = cur.copyOf()
                    nxt[i * 2] = nr
                    nxt[i * 2 + 1] = nc
                    if (!seen.add(key(nxt, w, h))) continue

                    states.add(nxt)
                    father.add(head)
                    moves.add(Move(i, DR[d], DC[d]))

                    if (isSolved(nxt, w, h)) {
                        goal = states.size - 1
                        done = true
                        break
                    }
                    if (states.size > maxStates) return null
                }
            }
            head++
        }

        if (goal < 0) return null

        val out = ArrayList<Move>()
        var i = goal
        while (father[i] >= 0) {
            out.add(moves[i]!!)
            i = father[i]
        }
        out.reverse()
        return out
    }

    /** 曹操（2×2）是否停在出口。 */
    private fun isSolved(pos: IntArray, w: IntArray, h: IntArray): Boolean {
        for (i in w.indices) {
            if (w[i] == 2 && h[i] == 2) {
                return pos[i * 2] == Klotski.EXIT_ROW && pos[i * 2 + 1] == Klotski.EXIT_COL
            }
        }
        return false
    }

    /**
     * 去重键：**排序后**的 坐标+形状。
     *
     * 必须带形状：2×2 一块和 4 个 1×1 拼出的同样格子是完全不同的局面。
     * 必须排序：四个卒互换位置后仍是一个局面，不排序会把状态数白翻好几倍。
     */
    private fun key(pos: IntArray, w: IntArray, h: IntArray): String {
        val n = w.size
        val a = IntArray(n) { i ->
            // r<5, c<4, w/h≤2，一位十进制都塞得下：rc*100 + w*10 + h
            (pos[i * 2] * 10 + pos[i * 2 + 1]) * 100 + w[i] * 10 + h[i]
        }
        a.sort()
        val sb = StringBuilder(n * 4)
        for (v in a) sb.append(v).append(',')
        return sb.toString()
    }
}
