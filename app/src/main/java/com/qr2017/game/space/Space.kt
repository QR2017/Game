package com.qr2017.game.space

import kotlin.math.abs
import kotlin.random.Random

/**
 * 太空侵略者的规则层。纯 Kotlin，不碰 Android。
 *
 * ## 坐标：0..1 归一化
 *
 * 与打砖块一致（左上角原点，y 向下），View 只乘宽高。这样同一套数值
 * 在手机和平板上手感接近。
 *
 * ## 关卡无限，靠参数而不是关卡表
 *
 * 每关敌机行列数、左右移动速度、敌方射速都按关数递推，理论无穷。
 * 用户明确不要「只有几关」的游戏。
 *
 * ## 为什么撞击判定用「矩形中心 + 半径」
 *
 * 敌机是整块阵型一起动，逐格做像素级判定在 1 核机器上是浪费。
 * 这里只判「子弹中心是否落在敌机矩形内」与「玩家矩形是否与敌机矩形相交」，
 * 精度足够（敌机最小也有 0.05 宽），而每帧计算量恒定。
 */
class Space(seed: Int = 0) {

    companion object {
        /** 玩家半宽 / 高度。 */
        const val SHIP_HALF = 0.055f
        const val SHIP_Y = 0.90f

        const val SHIP_SPEED = 1.05f

        /** 子弹半宽、速度。 */
        const val BULLET_HALF = 0.007f
        const val BULLET_SPEED = 1.5f

        /** 敌机网格。 */
        const val COLS = 7
        const val ROWS = 4
        const val INV_W = 0.10f
        const val INV_H = 0.058f

        /** 阵型左右摆动的速度（每秒一屏宽的倍数）。 */
        const val INV_SPEED = 0.10f

        /** 每次触边下压多少。 */
        const val INV_DROP = 0.030f

        const val INV_TOP = 0.10f

        /** 敌机降到这条线就输了（玩家被压到底）。 */
        const val LOSE_Y = 0.80f

        const val MAX_LIVES = 3

        /**
         * 点是否落在矩形 `[l, t, r, b]` 内。
         *
         * 抽成伴生函数：子弹命中是本游戏唯一「差一点点就漏判」的地方，
         * 埋在 step 里就无法单测（step 要推进整帧、还要有随机开火）。
         */
        fun inRect(x: Float, y: Float, b: FloatArray): Boolean =
            x >= b[0] && x <= b[2] && y >= b[1] && y <= b[3]
    }

    /** 一发子弹。`enemy` 区分是谁打的，判定方向相反。 */
    data class Shot(var x: Float, var y: Float, val enemy: Boolean)

    var shipX = 0.5f
        private set

    /** 存活敌机：`alive[r * COLS + c]`。 */
    var alive = BooleanArray(COLS * ROWS)
        private set

    /** 阵型整体偏移（左右摆动产生）。 */
    var invX = 0f
        private set

    /** 阵型整体下压量。 */
    var invY = 0f
        private set

    private var invDir = 1f

    val shots = ArrayList<Shot>()

    /** 冷却剩余（秒）。按住连发也不至于一秒几十发。 */
    private var fireCd = 0f
    private var enemyFireCd = 1.2f

    var score = 0
        private set
    var lives = MAX_LIVES
        private set
    var level = 1
        private set
    var won = false
        private set
    var gameOver = false
        private set

    /** 玩家是否按住发射。 */
    private var firing = false

    private val rng = Random(seed * 131 + 7)

    /**
     * 当前关的行数（随关数变，所以是 var）。
     *
     * **声明必须放在 [init] 之前**：Kotlin 的属性初始化与 init 块按书写顺序执行，
     * 写在 init 后面的 `var rows = ROWS` 会在 buildLevel() 跑完之后把它盖回默认值 ——
     * 表现是「第 5 关应该有 6 行，实际还是 4 行」。
     */
    var rows: Int = ROWS
        private set

    private var moveLeft = false
    private var moveRight = false

    init {
        buildLevel()
    }

    /**
     * 铺一关敌机。
     *
     * 关数决定：从第 3 关起每两关多一行（最多 6 行），摆动速度每关 +8%。
     */
    private fun buildLevel() {
        rows = (ROWS + (level - 1) / 2).coerceAtMost(6)
        alive = BooleanArray(COLS * rows) { true }
        invX = 0f
        invY = 0f
        invDir = 1f
        shots.clear()
        shipX = 0.5f
        enemyFireCd = (1.4f - level * 0.06f).coerceAtLeast(0.45f)
    }

    /** 当前关的行数（随关数变，所以是 var）。 */
    fun setMoveLeft(on: Boolean) {
        moveLeft = on
    }

    fun setMoveRight(on: Boolean) {
        moveRight = on
    }

    fun setFiring(on: Boolean) {
        firing = on
    }

    fun aliveCount(): Int = alive.count { it }

    /** 敌机第 r 行第 c 列的矩形（归一化）。 */
    fun invRect(r: Int, c: Int): FloatArray {
        val left = 0.06f + c * INV_W + invX
        val top = INV_TOP + r * INV_H + invY
        return floatArrayOf(left, top, left + INV_W * 0.82f, top + INV_H * 0.78f)
    }

    fun step(dt: Float): StepResult {
        if (gameOver || won) return StepResult()

        // 玩家
        var dx = 0f
        if (moveLeft) dx -= SHIP_SPEED * dt
        if (moveRight) dx += SHIP_SPEED * dt
        shipX = (shipX + dx).coerceIn(SHIP_HALF, 1f - SHIP_HALF)

        // 我方开火
        fireCd -= dt
        if (firing && fireCd <= 0f) {
            fireCd = 0.22f
            shots.add(Shot(shipX, SHIP_Y - 0.03f, enemy = false))
        }

        // 敌方开火：随机挑一架最下面的
        enemyFireCd -= dt
        if (enemyFireCd <= 0f) {
            enemyFireCd = (1.4f - level * 0.06f).coerceAtLeast(0.45f) *
                (0.7f + rng.nextFloat() * 0.6f)
            fireFromRandom()
        }

        // 子弹推进
        var killed = 0
        val it = shots.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.y += if (s.enemy) BULLET_SPEED * dt else -BULLET_SPEED * dt

            if (s.y < -0.05f || s.y > 1.05f) {
                it.remove()
                continue
            }

            if (s.enemy) {
                // 打到玩家
                if (s.y >= SHIP_Y - 0.03f && abs(s.x - shipX) <= SHIP_HALF) {
                    it.remove()
                    lives--
                    if (lives <= 0) {
                        gameOver = true
                        return StepResult(lost = true)
                    }
                }
            } else {
                // 打到敌机
                var hit = false
                outer@ for (r in 0 until rows) {
                    for (c in 0 until COLS) {
                        if (!alive[r * COLS + c]) continue
                        val b = invRect(r, c)
                        if (inRect(s.x, s.y, b)) {
                            alive[r * COLS + c] = false
                            hit = true
                            killed++
                            break@outer
                        }
                    }
                }
                if (hit) {
                    it.remove()
                    score += 10
                }
            }
        }

        // 阵型摆动
        advanceInvaders(dt)

        if (aliveCount() == 0) {
            won = true
            return StepResult(killed = killed)
        }

        // 敌机压到底线 = 输
        val deepest = deepestBottom()
        if (deepest >= LOSE_Y) {
            gameOver = true
            return StepResult(lost = true)
        }

        return StepResult(killed = killed)
    }

    private fun fireFromRandom() {
        // 每列取最下面那架活着的，才打得着玩家
        val cand = ArrayList<Int>()
        for (c in 0 until COLS) {
            for (r in rows - 1 downTo 0) {
                if (alive[r * COLS + c]) {
                    cand.add(r * COLS + c)
                    break
                }
            }
        }
        if (cand.isEmpty()) return
        val idx = cand[rng.nextInt(cand.size)]
        val r = idx / COLS
        val c = idx % COLS
        val b = invRect(r, c)
        shots.add(Shot((b[0] + b[2]) / 2f, b[3], enemy = true))
    }

    /**
     * 推进阵型摆动（公开是为了可单测）。
     *
     * 埋在 step 里时，要验「触边下压」就得先让整局跑几秒，
     * 而这几秒里敌机已经在开火打玩家 —— 玩家可能先死，测试就变成看运气。
     */
    fun advanceInvaders(dt: Float) {
        // 速度随关数上升，并且敌机越少越快（经典手感：最后几架很难打）
        val remain = aliveCount().coerceAtLeast(1)
        val total = COLS * rows
        val rush = 1f + (total - remain).toFloat() / total * 1.2f
        val v = INV_SPEED * (1f + (level - 1) * 0.08f) * rush

        invX += invDir * v * dt

        // 触边：整个阵型回卷并下压一格
        var minL = 2f
        var maxR = -1f
        for (r in 0 until rows) {
            for (c in 0 until COLS) {
                if (!alive[r * COLS + c]) continue
                val b = invRect(r, c)
                if (b[0] < minL) minL = b[0]
                if (b[2] > maxR) maxR = b[2]
            }
        }
        if (maxR < 0f) return
        if (maxR > 0.97f && invDir > 0f) {
            invX -= (maxR - 0.97f)
            invDir = -1f
            invY += INV_DROP
        } else if (minL < 0.03f && invDir < 0f) {
            invX += (0.03f - minL)
            invDir = 1f
            invY += INV_DROP
        }
    }

    private fun deepestBottom(): Float {
        var d = 0f
        for (r in 0 until rows) {
            for (c in 0 until COLS) {
                if (!alive[r * COLS + c]) continue
                val b = invRect(r, c)
                if (b[3] > d) d = b[3]
            }
        }
        return d
    }

    data class StepResult(
        val killed: Int = 0,
        val lost: Boolean = false,
    )

    // ---------- 存档 ----------

    /** `level|score|lives|invX|invY|dir|alive位图` */
    fun serialize(): String {
        val bits = buildString { for (a in alive) append(if (a) '1' else '0') }
        return "$level|$score|$lives|$invX|$invY|$invDir|$bits"
    }

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 7) return false
        val lv = p[0].toIntOrNull() ?: return false
        val sc = p[1].toIntOrNull() ?: return false
        val l = p[2].toIntOrNull() ?: return false
        val ix = p[3].toFloatOrNull() ?: return false
        val iy = p[4].toFloatOrNull() ?: return false
        val dir = p[5].toFloatOrNull() ?: return false
        val bits = p[6]
        if (lv < 1 || sc < 0 || l < 0) return false

        val wantRows = (ROWS + (lv - 1) / 2).coerceAtMost(6)
        if (bits.length != COLS * wantRows) return false
        if (bits.any { it != '0' && it != '1' }) return false

        level = lv
        rows = wantRows
        score = sc
        lives = l
        invX = ix
        invY = iy
        invDir = if (dir < 0f) -1f else 1f
        alive = BooleanArray(COLS * rows) { bits[it] == '1' }
        shots.clear()
        shipX = 0.5f
        gameOver = false
        won = false
        return true
    }

    /** 进下一关。**保留分数与命数**，只重铺阵型。 */
    fun nextLevel() {
        level++
        buildLevel()
        won = false
    }
}
