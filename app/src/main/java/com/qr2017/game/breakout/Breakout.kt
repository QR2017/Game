package com.qr2017.game.breakout

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 打砖块的物理与规则层。纯 Kotlin，不碰 Android。
 *
 * ## 为什么物理要能单测
 *
 * 打砖块最容易出的不是崩溃，而是「球穿过了砖」「球卡在墙里出不来」
 * 「最后一块砖永远打不中」这类**只在特定角度出现**的问题。
 * 真机上复现一次要好几分钟，所以物理用固定步长 `step(dt)` 写成纯函数，
 * 测试里直接喂坐标断言。
 *
 * ## 坐标约定
 *
 * 一切都在 **0..1 的归一化坐标**里（左上角原点，y 向下），
 * 与屏幕像素无关。View 只负责乘宽高，逻辑层不知道屏幕多大。
 *
 * ## 关卡是参数化生成的
 *
 * 用户明确不要「只有几个固定关卡」的游戏。这里每关由「行数 / 列数 /
 * 每行耐久」参数决定，第 n 关按公式递增，理论无限 —— 不是手摆的表。
 */
class Breakout(
    val cols: Int = 8,
    rows: Int = 6,
    seed: Int = 0,
) {

    companion object {
        /** 球半径（归一化）。 */
        const val BALL_R = 0.018f

        /**
         * 挡板回球时**水平分量的最低占比**。
         *
         * 不加这个下限会有一个真实的死循环：玩家把球接在挡板**正中央**时
         * `rel` 恒为 0，于是 `vx = 0`、球只在同一列内上下往返，
         * 打穿那一列后永远打不到旁边的砖。真机上表现是「卡住了，只能重开」。
         */
        const val MIN_VX_RATIO = 0.20f

        /** 挡板半宽。 */
        const val PADDLE_HALF = 0.13f

        /** 挡板所在的 y。 */
        const val PADDLE_Y = 0.94f

        const val PADDLE_H = 0.028f

        const val WALL = 0.012f

        /** 砖块区顶部。 */
        const val BRICKS_TOP = 0.08f

        const val BRICK_H = 0.045f
        const val BRICK_GAP = 0.006f

        /** 行数上限 —— 再多屏幕就放不下了。 */
        const val MAX_ROWS = 9
    }

    /** 行数。过关时会涨，所以是 var —— 涨的时候 [bricks] 要一起换长度。 */
    var rows: Int = rows
        private set

    /** 每块砖的耐久（0 表示已碎）。按行展开。 */
    var bricks = IntArray(cols * rows)
        private set

    var ballX = 0.5f
        private set
    var ballY = 0.7f
        private set
    var vx = 0.6f
        private set
    var vy = -0.6f
        private set

    /** 挡板中心 x。 */
    var paddleX = 0.5f
        private set

    var score = 0
        private set
    var lives = 3
        private set

    /** 是否在等玩家发球（球贴在挡板上）。 */
    var waiting = true
        private set

    var level = 1
        private set

    /** 球掉了但还有命 —— 界面据此提示"再按一下继续"。 */
    var lostBall = false
        private set

    var won = false
        private set

    var gameOver = false
        private set

    init {
        buildLevel(level, seed)
        resetBall()
    }

    /**
     * 生成一关。
     *
     * 难度随关数上升：行数多一行（最多 9 行），并且从第 3 关起
     * 中间几行需要打两下。**这是公式，不是关卡表** —— 所以永远有下一关。
     */
    private fun buildLevel(lv: Int, seed: Int) {
        bricks.fill(0)
        val rng = kotlin.random.Random(lv * 7919 + seed)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                // 高关数的中间行给 2 点耐久
                val tough = lv >= 3 && r in 1..2 && rng.nextInt(3) != 0
                bricks[r * cols + c] = if (tough) 2 else 1
            }
        }
    }

    fun bricksLeft(): Int = bricks.count { it > 0 }

    private fun resetBall() {
        ballX = paddleX
        ballY = PADDLE_Y - PADDLE_H / 2f - BALL_R
        // 速度是「屏幕宽度/秒」。0.75 表示约 1.3 秒穿过一屏，
        // 这是打砖块的常见手感；随关数略升，但落在反应得过来的范围。
        val speed = (0.75f + (level - 1) * 0.05f).coerceAtMost(1.05f)
        val angle = (-55.0 + (level * 7) % 20).let { Math.toRadians(it) }
        vx = (speed * kotlin.math.cos(angle)).toFloat()
        vy = (speed * kotlin.math.sin(angle)).toFloat()
        waiting = true
        lostBall = false
    }

    fun movePaddle(x: Float) {
        paddleX = x.coerceIn(PADDLE_HALF + WALL, 1f - PADDLE_HALF - WALL)
    }

    /** 发球。 */
    fun launch() {
        if (!waiting) return
        waiting = false
    }

    /** 出界但要续命：贴回挡板等发球。 */
    fun nextBall() {
        lives--
        if (lives <= 0) {
            gameOver = true
            return
        }
        resetBall()
    }

    /**
     * 推进一帧。固定 dt（秒）。界面用 `postDelayed` 每 16ms 调一次。
     *
     * 返回这一帧发生的事件，界面据此放音效 —— 逻辑层不碰 Android。
     */
    fun step(dt: Float, paddleX: Float = this.paddleX): StepResult {
        movePaddle(paddleX)
        if (waiting || won || gameOver) {
            // 球跟着挡板走，等待发球
            ballX = this.paddleX
            ballY = PADDLE_Y - PADDLE_H / 2f - BALL_R
            return StepResult()
        }

        var hitBrick = false
        var hitPaddle = false

        // 分几个子步推进，避免一帧内速度大于砖块宽度时穿模
        val total = dt
        val steps = 4
        val sub = total / steps
        repeat(steps) {
            if (hitBrick || won) return@repeat
            val prevX = ballX
            val prevY = ballY
            ballX += vx * sub
            ballY += vy * sub

            // 左右墙
            if (ballX - BALL_R < WALL) {
                ballX = WALL + BALL_R
                vx = abs(vx)
            } else if (ballX + BALL_R > 1f - WALL) {
                ballX = 1f - WALL - BALL_R
                vx = -abs(vx)
            }
            // 顶墙
            if (ballY - BALL_R < WALL) {
                ballY = WALL + BALL_R
                vy = abs(vy)
            }

            // 砖块
            val b = hitBrickAt(ballX, ballY)
            if (b >= 0) {
                hitBrick = true
                val prevC = colAt(prevX)
                val prevR = rowAt(prevY)
                breakBrick(b, prevC, prevR)
            }

            // 挡板
            if (vy > 0 && ballY + BALL_R >= PADDLE_Y - PADDLE_H / 2f &&
                ballY - BALL_R <= PADDLE_Y + PADDLE_H / 2f &&
                abs(ballX - this.paddleX) <= PADDLE_HALF + BALL_R
            ) {
                hitPaddle = true
                ballY = PADDLE_Y - PADDLE_H / 2f - BALL_R
                // 反弹角随「打在挡板哪个位置」变化 —— 靠边打角度更斜，
                // 否则永远一条直线回弹，玩家没法控制
                val rel = ((ballX - this.paddleX) / PADDLE_HALF).coerceIn(-1f, 1f)
                val speed = sqrt(vx * vx + vy * vy)
                val angle = rel * 1.05f // 最多 ±60°
                var nvx = speed * kotlin.math.sin(angle)
                // 强制水平分量：见 [MIN_VX_RATIO] 的注释（否则正中接球会死循环）
                if (abs(nvx) < speed * MIN_VX_RATIO) {
                    val sgn = when {
                        nvx < 0f -> -1f
                        nvx > 0f -> 1f
                        // 恰好为 0 时需要一个方向，取「远离屏幕中线」免得贴着墙来回
                        else -> if (this.paddleX < 0.5f) -1f else 1f
                    }
                    nvx = sgn * speed * MIN_VX_RATIO
                }
                vx = nvx
                val cosA = sqrt((1f - (nvx / speed) * (nvx / speed)).coerceAtLeast(0f))
                vy = -abs(speed * cosA)
            }

            // 掉出底部
            if (ballY - BALL_R > 1f) {
                return StepResult(lost = true)
            }
        }

        if (bricksLeft() == 0) {
            won = true
        }
        return StepResult(brick = hitBrick, paddle = hitPaddle)
    }

    /** 球心落在第几列 / 第几行（越界返回 -1）。 */
    private fun colAt(x: Float): Int {
        val w = (1f - WALL * 2) / cols
        val c = ((x - WALL) / w).toInt()
        return if (c in 0 until cols) c else -1
    }

    private fun rowAt(y: Float): Int {
        val r = ((y - BRICKS_TOP) / (BRICK_H + BRICK_GAP)).toInt()
        return if (r in 0 until rows) r else -1
    }

    /** 球心碰到哪块砖（返回下标，没有 -1）。 */
    private fun hitBrickAt(x: Float, y: Float): Int {
        val left = WALL
        val width = (1f - WALL * 2) / cols
        if (y - BALL_R > BRICKS_TOP + rows * (BRICK_H + BRICK_GAP)) return -1
        if (y + BALL_R < BRICKS_TOP) return -1
        val c = ((x - left) / width).toInt()
        if (c !in 0 until cols) return -1
        val r = ((y - BRICKS_TOP) / (BRICK_H + BRICK_GAP)).toInt()
        if (r !in 0 until rows) return -1
        val idx = r * cols + c
        return if (bricks[idx] > 0) idx else -1
    }

    /**
     * 打掉一块砖并反弹。
     *
     * **必须按「撞的是哪一面」决定翻 vx 还是 vy**：
     * 原来一律翻 vy，结果水平速度永远不变 —— 球只会沿固定轨迹兜圈，
     * 扫不到的砖永远打不着（实测 20 万帧只清掉 20 多块）。
     *
     * 判据用**上一子步所在的列/行**：行变了说明是从上/下面撞的（翻 vy），
     * 列变了说明是从左右侧撞的（翻 vx）；两者都没变就按法线处理。
     */
    private fun breakBrick(idx: Int, prevCol: Int, prevRow: Int) {
        if (bricks[idx] <= 0) return
        bricks[idx]--
        score += 10
        val bc = idx % cols
        val br = idx / cols
        when {
            prevRow != br -> vy = -vy
            prevCol != bc -> vx = -vx
            // 都没变（角落/边界情况）：按速度较小的一轴翻，避免原地抖动
            abs(vx) > abs(vy) -> vx = -vx
            else -> vy = -vy
        }
    }

    data class StepResult(
        val brick: Boolean = false,
        val paddle: Boolean = false,
        val lost: Boolean = false,
    )

    // ---------- 存档 ----------

    /** `level|lives|score|bricks|paddleX` */
    fun serialize(): String =
        "$level|$lives|$score|${bricks.joinToString("")}|$paddleX"

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 5) return false
        val lv = p[0].toIntOrNull() ?: return false
        val l = p[1].toIntOrNull() ?: return false
        val sc = p[2].toIntOrNull() ?: return false
        val bs = p[3]
        val px = p[4].toFloatOrNull() ?: return false
        if (lv < 1 || l < 0 || sc < 0) return false

        // 行数由关数反推，**不能拿当前对象的 rows 去比**：
        // 存在第 5 关（8 行）时退出，下次新建的对象是 6 行，
        // 直接比长度会永远不等 —— 表现是「退出再进，进度没了」。
        val wantRows = (6 + (lv - 1) / 2).coerceAtMost(MAX_ROWS)
        if (bs.length != cols * wantRows) return false
        if (wantRows != rows) {
            rows = wantRows
            bricks = IntArray(cols * rows)
        }

        for ((i, ch) in bs.withIndex()) {
            val v = ch - '0'
            if (v < 0 || v > 2) return false
            bricks[i] = v
        }
        level = lv
        lives = l
        score = sc
        paddleX = px.coerceIn(PADDLE_HALF + WALL, 1f - PADDLE_HALF - WALL)
        resetBall()
        return true
    }

    /**
     * 进下一关。
     *
     * 每 **2 关**加一行（最多 [MAX_ROWS] 行）：第 1~2 关 6 行，3~4 关 7 行……
     * 加行时必须重建 `bricks` —— 长度变了，旧数组装不下。
     */
    fun nextLevel() {
        level++
        val want = (6 + (level - 1) / 2).coerceAtMost(MAX_ROWS)
        if (want != rows) {
            rows = want
            bricks = IntArray(cols * rows)
        }
        buildLevel(level, 0)
        resetBall()
        won = false
    }
}
