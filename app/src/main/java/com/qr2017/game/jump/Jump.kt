package com.qr2017.game.jump

import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * 跳一跳的规则层。纯 Kotlin，不碰 Android。
 *
 * ## 为什么坐标是「屏幕宽度的倍数」
 *
 * 世界是一条无限向右延伸的横线，屏幕只是一个窗口。用「1 = 一屏宽」
 * 作单位，View 只要 `(x - cameraX) * width` 就能画，逻辑层完全不知道
 * 屏幕多大 —— 5 寸手机和平板的手感因此一致（充多重的力决定跳多远，
 * 与像素无关）。
 *
 * ## 关卡无限，靠公式而不是关卡表
 *
 * 用户明确不要「只有几关」的游戏。每块平台由「前一块位置 + 随机间距」生成，
 * 难度随第几块缓慢上升（间距变宽、平台变窄），但**始终保证在跳力范围内**——
 * 生成时就夹死，不会出现「这一跳根本不可能过」。
 *
 * ## 全量状态可复现
 *
 * 平台生成只用 `Random(seed * 31 + index * 7919)`，所以只要存下 seed 和
 * 当前是第几块，就能把整条路重新铺出来 —— 存档只有四个数字。
 */
class Jump(seed: Int = 0) {

    /**
     * 本局种子。
     *
     * **必须是 var**：`genNext()` 按 `seed * 31 + n * 7919` 播种，
     * 换种子重开就得让这个字段真的变。写成 val 时 `reset(newSeed)` 传进来的
     * 新种子被丢掉，重开还是同一条路（而且 `deserialize` 的 `sd != seed`
     * 会永远拒收别人的存档）。
     */
    var seed: Int = seed
        private set

    /** 一块平台。`x` 是中心，`w` 是宽度，单位都是一屏宽。 */
    data class Platform(val x: Float, val w: Float) {
        val left: Float get() = x - w / 2f
        val right: Float get() = x + w / 2f
    }

    companion object {
        /** 最小跳距（蓄力 0）。 */
        const val MIN_DIST = 0.10f

        /** 最大跳距（蓄满）。 */
        const val MAX_DIST = 0.55f

        /** 蓄满需要按住多少秒。 */
        const val CHARGE_TIME = 0.9f

        /** 一次跳跃的空中时间（秒）。 */
        const val JUMP_TIME = 0.40f

        /** 踩空后掉下去要多久才判定结束。 */
        const val FALL_TIME = 0.45f

        /** 空中抛物线高度。 */
        const val ARC_H = 0.26f

        /** 落点离平台中心多近算「完美」。 */
        const val PERFECT_TOL = 0.022f

        /** 玩家落在屏幕哪个横向位置（0.28 = 偏左，留出前方视野）。 */
        const val CAM_X = 0.28f

        const val FIRST_WIDTH = 0.20f

        const val MAX_WIDTH = 0.20f
        const val MIN_WIDTH = 0.07f

        /** 始终保证前方有这么多块已生成。 */
        const val AHEAD = 4

        /**
         * 落点是否在这块平台上。
         *
         * 抽成伴生函数而不是埋在 [land] 里，是因为「落下判定」和「完美判定」
         * 是两处最容易写错边界的东西（闭区间/开区间、容差取多少），
         * 放进 View 或私有方法就单测不到，改坏了只能靠眼睛。
         */
        fun landsOn(x: Float, p: Platform): Boolean = x >= p.left && x <= p.right

        /** 落点离平台中心多近算完美。 */
        fun isPerfect(x: Float, p: Platform): Boolean = abs(x - p.x) <= PERFECT_TOL
    }

    /** 已生成的平台，从左到右。 */
    val platforms = ArrayList<Platform>()

    var currentIndex = 0
        private set

    /** 玩家中心 x（世界坐标）。 */
    var playerX = 0f
        private set

    var score = 0
        private set

    /** 完美落点次数，界面上单独显示。 */
    var perfect = 0
        private set

    /** 按住蓄力中。 */
    var holding = false
        private set

    /** 蓄力进度 0..1。 */
    var charge = 0f
        private set

    var jumping = false
        private set

    /** 空中进度 0..1，View 用它算抛物线高度。 */
    var jumpT = 0f
        private set

    private var jumpFrom = 0f
    private var jumpTo = 0f
    private var camAtJump = 0f

    /** 踩空了，正在往下掉。 */
    var missed = false
        private set

    private var fallT = 0f

    var dead = false
        private set

    init {
        platforms.add(Platform(0f, FIRST_WIDTH))
        while (platforms.size < AHEAD + 1) genNext()
        playerX = platforms[0].x
    }

    /**
     * 预先铺到指定块数（仅测试/调试用）。
     *
     * 正常开局只铺 [AHEAD]+1 块，之后靠 [land] 边跳边铺。
     * 但「渐进变难」的档位要走到第 8 块以上才生效，测试里没法靠真跳走那么远
     * （跳一次就要蓄力、落地、再蓄力），所以留一个直接铺的口子。
     */
    fun growTo(count: Int) {
        while (platforms.size < count) genNext()
    }

    /** 生成下一块平台。
     *
     * **间距按「边缘间隙」算，不按中心距算。**
     * 按中心距算会出现真 bug：两块宽 0.20 的平台中心相距 0.15 时，
     * 各自左右伸出 0.10，**后半块会盖在前半块上**，玩家看到两块叠在一起。
     * 改成「前一块右边缘 + 间隙 + 半宽」就永远不会重叠。
     *
     * 间隙 0.06..0.13 起步，每 8 块涨一档（最多 3 档）；宽度同步变窄。
     * **随机数按 index 单独播种**，因此「第 n 块长什么样」只由 seed 和 n 决定，
     * 与生成顺序、调用时机无关 —— 读档时重铺一遍必然一模一样。
     */
    private fun genNext() {
        val n = platforms.size
        val rng = Random(seed * 31 + n * 7919)
        val tier = (n / 8).coerceAtMost(3)
        val w = (MAX_WIDTH - 0.03f * tier - rng.nextFloat() * 0.03f)
            .coerceAtLeast(MIN_WIDTH)
        val clearMin = 0.06f + 0.015f * tier
        val clearMax = 0.13f + 0.02f * tier
        val clearance = clearMin + rng.nextFloat() * (clearMax - clearMin)
        val prev = platforms.last()
        val x = prev.x + prev.w / 2f + clearance + w / 2f
        platforms.add(Platform(x, w))
    }

    /** 摄像机左边缘（世界坐标）。跳跃中冻结，落地后跳到新位置。 */
    val cameraX: Float
        get() = if (jumping || missed) camAtJump
        else platforms[currentIndex].x - CAM_X

    /** 玩家相对地面的高度：0 在地面，负值在空中（View 直接乘屏幕高度）。 */
    val liftY: Float
        get() = if (jumping) -sin(Math.PI.toFloat() * jumpT) * ARC_H else 0f

    /** 开始蓄力。 */
    fun startCharge() {
        if (jumping || missed || dead) return
        holding = true
    }

    /**
     * 松手起跳。
     *
     * 跳距是**线性**的：`MIN_DIST + charge * (MAX_DIST - MIN_DIST)`。
     * 线性而不是指数，是因为玩家要能凭「按了多久」估出多远；
     * 指数手感更容易冲过头。
     */
    fun release() {
        if (!holding || jumping || missed || dead) return
        holding = false
        val d = MIN_DIST + charge * (MAX_DIST - MIN_DIST)
        jumpFrom = playerX
        jumpTo = playerX + d
        jumpT = 0f
        // **必须在 jumping = true 之前取**：cameraX 的 getter 一看
        // `jumping` 为真就返回 camAtJump，先竖旗子会拿到上一跳的旧值
        // （首跳时甚至是 0），表现是镜头突然跳到屏幕最左边。
        camAtJump = cameraX
        jumping = true
        charge = 0f
    }

    /**
     * 推进一帧。
     *
     * 蓄力到 1 就停住不再涨（不自动起跳）—— 自动跳会让「按久了想再瞄准」
     * 变成惩罚，玩家只能接受一个自己没决定的落点。
     */
    fun step(dt: Float) {
        if (dead) return

        if (holding) {
            charge = (charge + dt / CHARGE_TIME).coerceAtMost(1f)
            return
        }

        if (jumping) {
            jumpT += dt / JUMP_TIME
            if (jumpT >= 1f) {
                jumpT = 1f
                land()
            } else {
                playerX = jumpFrom + (jumpTo - jumpFrom) * jumpT
            }
            return
        }

        if (missed) {
            fallT += dt
            if (fallT >= FALL_TIME) dead = true
        }
    }

    private fun land() {
        jumping = false
        val next = platforms.getOrNull(currentIndex + 1)
        val ok = next != null && landsOn(jumpTo, next)
        if (!ok) {
            missed = true
            fallT = 0f
            playerX = jumpTo
            return
        }
        currentIndex++
        playerX = jumpTo
        if (isPerfect(jumpTo, next!!)) {
            perfect++
            // 完美落点翻倍：这是玩家「瞄准」的唯一奖励，也是高手与新手的分差
            score += 2
        } else {
            score += 1
        }
        while (platforms.size < currentIndex + AHEAD + 1) genNext()
    }

    // ---------- 存档 ----------

    /** `seed|score|perfect|index` —— 平台由 seed 重铺，不用逐块存。 */
    fun serialize(): String = "$seed|$score|$perfect|$currentIndex"

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 4) return false
        val sd = p[0].toIntOrNull() ?: return false
        val sc = p[1].toIntOrNull() ?: return false
        val pf = p[2].toIntOrNull() ?: return false
        val idx = p[3].toIntOrNull() ?: return false
        if (sc < 0 || pf < 0 || idx < 0) return false
        if (sd != seed) return false
        if (idx > platforms.size + 4096) return false

        platforms.clear()
        platforms.add(Platform(0f, FIRST_WIDTH))
        while (platforms.size <= idx + AHEAD) genNext()

        currentIndex = idx
        score = sc
        perfect = pf
        playerX = platforms[idx].x
        holding = false
        charge = 0f
        jumping = false
        jumpT = 0f
        missed = false
        fallT = 0f
        dead = false
        return true
    }

    /** 重开一局（换 seed 铺新路）。 */
    fun reset(newSeed: Int) {
        seed = newSeed
        platforms.clear()
        platforms.add(Platform(0f, FIRST_WIDTH))
        currentIndex = 0
        playerX = platforms[0].x
        score = 0
        perfect = 0
        holding = false
        charge = 0f
        jumping = false
        jumpT = 0f
        missed = false
        fallT = 0f
        dead = false
        while (platforms.size < AHEAD + 1) genNext()
    }
}
