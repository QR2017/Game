package com.qr2017.game.minesweeper

import kotlin.random.Random

/** 格子状态。用枚举，调用点写错就是编译错误。 */
enum class CellState {
    /** 没翻开 */
    HIDDEN,

    /** 翻开且安全，周围雷数在 `adj` 里 */
    OPEN,

    /** 插了旗 */
    FLAG
}

/** 一局的结果。 */
enum class GameState { PLAYING, WON, LOST }

/**
 * 扫雷的全部规则。**纯 Kotlin，不碰 Android**。
 *
 * 三个关键设计，每个都对应一类常见错误：
 *
 * ① **首点必不炸**：雷在第一次点击之后才布置，且避开首点及其八邻。
 *    开局随手一点就被炸的游戏没人玩。这不是"宽容"，是基本体验。
 *
 * ② **首点必开一片**：首点如果是数字 0（周围没雷），自动递归展开，
 *    否则第一下只开一个格子，用户不知道自己该干什么。
 *
 * ③ **胜负判定不看翻开数，看"除雷之外全翻开"**，
 *    否则插错旗会把局面判成赢了。
 */
class Minesweeper(
    val rows: Int = 9,
    val cols: Int = 9,
    val mines: Int = 10,
    private val rng: Random = Random.Default
) {

    init {
        require(rows in 5..24) { "行数超出范围" }
        require(cols in 5..24) { "列数超出范围" }
        // 首点及其八邻最多占 9 格，所以雷数最多 = 总格数 - 9。
        // 注意是 `<=` 不是 `<`：恰好填满剩余格子是可行的。
        require(mines > 0 && mines <= rows * cols - 9) {
            "雷数必须能容下首点及其八邻（最多 ${rows * cols - 9} 个）"
        }
    }

    /** 每格的雷数（0~8）。雷格自身不算。 */
    private val adj = Array(rows) { IntArray(cols) }
    private val isMine = Array(rows) { BooleanArray(cols) }
    private val state = Array(rows) { Array(cols) { CellState.HIDDEN } }

    var gameState = GameState.PLAYING
        private set

    /** 已经翻开的安全格数。 */
    var openedCount = 0
        private set

    /** 还有几个雷没插旗（可能为负，说明插多了）。 */
    var minesLeft = mines
        private set

    /** 雷是否已经布置。首点之前为 false。 */
    var minesPlaced = false
        private set

    fun cellState(r: Int, c: Int): CellState = state[r][c]

    fun mineAt(r: Int, c: Int): Boolean = isMine[r][c]

    /** 周围雷数。**雷格或未翻开的格子不要调**，给渲染层用。 */
    fun adjAt(r: Int, c: Int): Int = adj[r][c]

    /** 这一格是不是 0（可以自动展开）。 */
    fun isBlank(r: Int, c: Int) = adj[r][c] == 0 && !isMine[r][c]

    fun inBounds(r: Int, c: Int) = r in 0 until rows && c in 0 until cols

    /** 八邻坐标。边界自动裁掉，不用调用方判断。 */
    private fun neighbors(r: Int, c: Int): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>(8)
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val nr = r + dr
            val nc = c + dc
            if (inBounds(nr, nc)) out.add(nr to nc)
        }
        return out
    }

    /**
     * 布置雷。
     *
     * 避开首点及其八邻 —— 否则首点虽然不炸，但周围全是雷，
     * 一展开就死，体验一样糟。
     */
    private fun placeMines(safeR: Int, safeC: Int) {
        val banned = HashSet<Int>()
        banned.add(safeR * cols + safeC)
        for ((nr, nc) in neighbors(safeR, safeC)) banned.add(nr * cols + nc)

        val pool = (0 until rows * cols).filter { it !in banned }
        require(mines <= pool.size) { "可用格子不够放雷" }
        // 取前 mines 个再洗牌，比"反复随机直到不重复"稳定，
        // 后者在雷数接近可用格数时会退化。
        val picked = pool.toMutableList()
        for (i in 0 until mines) {
            val j = i + rng.nextInt(picked.size - i)
            val tmp = picked[i]; picked[i] = picked[j]; picked[j] = tmp
        }
        for (i in 0 until mines) {
            val idx = picked[i]
            isMine[idx / cols][idx % cols] = true
        }

        // 算每格的相邻雷数
        for (r in 0 until rows) for (c in 0 until cols) {
            if (isMine[r][c]) continue
            var n = 0
            for ((nr, nc) in neighbors(r, c)) if (isMine[nr][nc]) n++
            adj[r][c] = n
        }
        minesPlaced = true
    }

    /** 点开一格。返回是否改变了盘面（用于决定要不要重绘）。 */
    fun open(r: Int, c: Int): Boolean {
        if (gameState != GameState.PLAYING) return false
        if (!inBounds(r, c)) return false
        // 插旗的格子点不开 —— 这是标准行为，也防止手滑把自己标好的格子开了
        if (state[r][c] != CellState.HIDDEN) return false

        // 首点：现在才放雷
        if (!minesPlaced) placeMines(r, c)

        if (isMine[r][c]) {
            state[r][c] = CellState.OPEN
            gameState = GameState.LOST
            return true
        }

        // 递归展开。用显式栈不用递归：24×24 全空时递归深度能到 576 层，
        // 在低端机上足以爆栈，而这是玩家完全可能踩到的情形（首点必空一片）。
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(r to c)
        while (stack.isNotEmpty()) {
            val (cr, cc) = stack.removeLast()
            if (!inBounds(cr, cc)) continue
            // 只展开未翻开的；插旗的不动（用户标记了，就别替他收回）
            if (state[cr][cc] != CellState.HIDDEN) continue
            if (isMine[cr][cc]) continue
            state[cr][cc] = CellState.OPEN
            openedCount++
            // 只有数字 0 才继续往外推，数字 1~8 到此为止
            if (adj[cr][cc] == 0) {
                for ((nr, nc) in neighbors(cr, cc)) {
                    if (state[nr][nc] == CellState.HIDDEN && !isMine[nr][nc]) {
                        stack.addLast(nr to nc)
                    }
                }
            }
        }
        checkWin()
        return true
    }

    /** 插旗 / 取消插旗。翻开的格子不能插。 */
    fun toggleFlag(r: Int, c: Int): Boolean {
        if (gameState != GameState.PLAYING) return false
        if (!inBounds(r, c)) return false
        when (state[r][c]) {
            CellState.HIDDEN -> {
                state[r][c] = CellState.FLAG
                minesLeft--
                return true
            }
            CellState.FLAG -> {
                state[r][c] = CellState.HIDDEN
                minesLeft++
                return true
            }
            CellState.OPEN -> return false
        }
    }

    /**
     * 胜利判定：**所有非雷格都翻开了**。
     *
     * 不能用"翻开数 == 总数 - 雷数"以外的写法，但更不能用"旗插满了"——
     * 插错旗会让局面判成赢，而雷其实还在。
     */
    private fun checkWin() {
        if (openedCount == rows * cols - mines) {
            gameState = GameState.WON
            // 赢了自动把所有雷插上旗，看着完整，也避免出现"没插完旗就赢了"的怪状态
            for (r in 0 until rows) for (c in 0 until cols) {
                if (isMine[r][c] && state[r][c] == CellState.HIDDEN) {
                    state[r][c] = CellState.FLAG
                }
            }
            minesLeft = 0
        }
    }

    /** 输了之后把没找到的雷都亮出来，让用户看清自己错在哪。 */
    fun revealAllMines() {
        for (r in 0 until rows) for (c in 0 until cols) {
            if (isMine[r][c] && state[r][c] == CellState.HIDDEN) {
                state[r][c] = CellState.OPEN
            }
        }
    }

    // ---------- 转置 ----------

    /**
     * 行列互换，返回一个新盘面（原盘面不动）。
     *
     * ## 干什么用
     *
     * 扫雷是方格盘，**旋转 90 度仍是同一道题**，雷和数字都对应得上。
     * 高难度盘是非方形的（20 行 × 16 列），而格子必需方，所以格子大小
     * 由「行/列里更长的那个」卡住：
     *
     * - 竖屏：宽度是短板 → 用 20 行 × 16 列（列少，每列分到的宽才大）
     * - 横屏：高度是短板，20 行把 336dp 切成 20 份，格子只剩 16.8dp，
     *   而右边还空着 355dp 没人用 → 换成 16 行 × 20 列，格子能到 21dp
     *
     * 实测横屏（盘面区 624×336）：20×16 → 格子 16.8dp；
     * 转置成 16×20 → 格子 21dp，大 25%。
     *
     * ## 为什么不重新生成一局
     *
     * 用户可能已经打了一半。转置是等价变换，进度一点不丢。
     */
    fun transposed(): Minesweeper {
        val t = Minesweeper(cols, rows, mines, rng)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                t.state[c][r] = state[r][c]
                t.isMine[c][r] = isMine[r][c]
            }
        }
        // 相邻雷数不信原值，按转置后的坐标重算 —— 算错了会显示错误数字
        for (r in 0 until t.rows) {
            for (c in 0 until t.cols) {
                if (t.isMine[r][c]) continue
                var k = 0
                for ((nr, nc) in t.neighbors(r, c)) if (t.isMine[nr][nc]) k++
                t.adj[r][c] = k
            }
        }
        t.openedCount = openedCount
        t.minesLeft = minesLeft
        t.minesPlaced = minesPlaced
        t.gameState = gameState
        return t
    }

    /** 重开。 */
    fun reset() {
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                state[r][c] = CellState.HIDDEN
                isMine[r][c] = false
                adj[r][c] = 0
            }
        }
        gameState = GameState.PLAYING
        openedCount = 0
        minesLeft = mines
        minesPlaced = false
    }

    // ---------- 存档 ----------

    /**
     * 快照：`state` 每格一位（HIDDEN/OPEN/FLAG），加雷的位图。
     *
     * 只在**已经布过雷**时才有意义。没布雷时雷的位置还没定，
     * 存下来等于泄题（读档后首点位置就固定了）。
     */
    fun serialize(): String {
        if (!minesPlaced) return ""
        val sb = StringBuilder()
        for (r in 0 until rows) for (c in 0 until cols) {
            sb.append(
                when (state[r][c]) {
                    CellState.HIDDEN -> 'h'
                    CellState.OPEN -> 'o'
                    CellState.FLAG -> 'f'
                }
            )
        }
        sb.append('|')
        for (r in 0 until rows) for (c in 0 until cols) {
            sb.append(if (isMine[r][c]) '1' else '0')
        }
        sb.append('|').append(openedCount)
        sb.append('|').append(when (gameState) {
            GameState.PLAYING -> 'p'
            GameState.WON -> 'w'
            GameState.LOST -> 'l'
        })
        return sb.toString()
    }

    /** 读档。任何一处不合法就整份拒绝，不能留下半个坏盘面。 */
    fun deserialize(s: String): Boolean {
        if (s.isEmpty()) return false
        val parts = s.split("|")
        if (parts.size != 4) return false
        val cells = parts[0]
        val mineBits = parts[1]
        val n = rows * cols
        if (cells.length != n || mineBits.length != n) return false
        val opened = parts[2].toIntOrNull() ?: return false
        val gs = when (parts[3]) {
            "p" -> GameState.PLAYING
            "w" -> GameState.WON
            "l" -> GameState.LOST
            else -> return false
        }

        // 先校验再落地：边写边判断会留下半份坏存档
        val newState = Array(rows) { Array(cols) { CellState.HIDDEN } }
        val newMine = Array(rows) { BooleanArray(cols) }
        var mineCount = 0
        for (i in 0 until n) {
            val r = i / cols
            val c = i % cols
            newState[r][c] = when (cells[i]) {
                'h' -> CellState.HIDDEN
                'o' -> CellState.OPEN
                'f' -> CellState.FLAG
                else -> return false
            }
            val m = mineBits[i] == '1'
            newMine[r][c] = m
            if (m) mineCount++
        }
        if (mineCount != mines) return false

        var openedReal = 0
        for (r in 0 until rows) for (c in 0 until cols) {
            if (newState[r][c] == CellState.OPEN && !newMine[r][c]) openedReal++
        }
        if (openedReal != opened) return false

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                state[r][c] = newState[r][c]
                isMine[r][c] = newMine[r][c]
                adj[r][c] = 0
            }
        }
        // 重算相邻雷数，不信存档里的
        for (r in 0 until rows) for (c in 0 until cols) {
            if (isMine[r][c]) continue
            var k = 0
            for ((nr, nc) in neighbors(r, c)) if (isMine[nr][nc]) k++
            adj[r][c] = k
        }
        var flags = 0
        for (r in 0 until rows) for (c in 0 until cols) {
            if (state[r][c] == CellState.FLAG) flags++
        }
        openedCount = openedReal
        minesLeft = mines - flags
        gameState = gs
        minesPlaced = true
        return true
    }
}