package com.qr2017.game.memoryseq

/**
 * 记忆序列（Simon）规则层。纯 Kotlin，不碰 Android。
 *
 * ## 规则
 *
 * 若干块彩色踏板（4 块或 6 块）。电脑依次闪亮一段序列，
 * 玩家按同样顺序点回去。每过一轮序列加长一位。
 * 点错就结束，成绩是**撑到的最长序列长度**。
 *
 * ## 状态机与时间
 *
 * 和打地鼠一样，时间由外部喂进来（[tick]），所以测试能一次跑完一整局。
 * 状态机是：
 *
 * ```
 * SHOW（按节奏逐个闪） → WAIT（等玩家点） → SHOW（加长一位） → …
 *                        ↘ 点错 → OVER
 * ```
 *
 * 「闪」的节奏随长度变快，但有下限 —— 再快就不是记忆游戏而是比手速。
 */
class MemorySequence(
    val pads: Int = 4,
    seed: Int = 0,
) {

    companion object {
        const val SHOW = 0
        const val WAIT = 1
        const val OVER = 2
    }

    var seed: Int = seed
        private set

    /** 当前要玩家复现的序列。 */
    val sequence = ArrayList<Int>()

    var state = SHOW
        private set

    /** 当前正在亮的踏板（-1 表示没有）。 */
    var litPad = -1
        private set

    /** WAIT 阶段玩家已经点对了几位。 */
    var inputPos = 0
        private set

    /** 撑到的最长序列长度（= 过关轮数 + 1 的已展示长度）。 */
    var best = 0
        private set

    private var timer = 0
    private var st: Long
    private var onTime = 520
    private var offTime = 240

    init {
        require(pads in 4..6) { "踏板数只能是 4、5、6" }
        st = (seed.toLong() and 0x7FFFFFFFL) or 1L
        startRound()
    }

    private fun rand(k: Int): Int {
        st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
        return ((st / 65536L).toInt() % k + k) % k
    }

    /** 加长一位并开始播放。 */
    fun startRound() {
        sequence.add(rand(pads))
        state = SHOW
        litPad = -1
        shownCount = 0
        inputPos = 0
        timer = 0
        val len = sequence.size
        onTime = (520 - len * 22).coerceAtLeast(260)
        offTime = (240 - len * 8).coerceAtLeast(110)
    }

    /** 已经闪过了几位（litPad 只表示"此刻正在亮的是哪块"）。 */
    private var shownCount = 0

    /**
     * 推进时间。
     *
     * @return true 表示这一帧有新的踏板亮起（界面可放音）。
     */
    fun tick(dtMs: Int): Boolean {
        if (state != SHOW) return false
        var flash = false
        var left = dtMs
        while (left > 0 && state == SHOW) {
            val step = left.coerceAtMost(20)
            left -= step
            timer += step
            if (litPad >= 0) {
                // 正亮着：亮够 onTime 就熄灭，留一段暗间隔
                if (timer >= onTime) {
                    timer = 0
                    litPad = -1
                }
            } else {
                // 暗着：暗够 offTime 就亮下一位；已经全闪完就交给玩家
                if (timer >= offTime) {
                    timer = 0
                    if (shownCount >= sequence.size) {
                        state = WAIT
                        litPad = -1
                    } else {
                        litPad = sequence[shownCount]
                        shownCount++
                        flash = true
                    }
                }
            }
        }
        return flash
    }

    /**
     * 玩家点一块踏板。
     *
     * @return `1` 点对且这一轮完成、`0` 点对但还没完、`-1` 点错（游戏结束）。
     */
    fun tap(pad: Int): Int {
        if (state != WAIT) return -1
        if (pad < 0 || pad >= pads) return -1
        if (pad != sequence[inputPos]) {
            state = OVER
            best = (sequence.size - 1).coerceAtLeast(0)
            return -1
        }
        inputPos++
        if (inputPos >= sequence.size) {
            best = sequence.size
            startRound()
            return 1
        }
        return 0
    }

    // ---------- 存档 ----------

    /** 只存「撑到第几轮」，不存播放中间态 —— 退出即弃是合理的。 */
    fun serialize(): String = "$pads|$best|${over()}"

    private fun over(): Int = if (state == OVER) 1 else 0

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 3) return false
        if (p[0].toIntOrNull() != pads) return false
        val b = p[1].toIntOrNull() ?: return false
        val ov = p[2].toIntOrNull() ?: return false
        if (b < 0 || ov !in 0..1) return false
        best = b
        if (ov == 1) state = OVER
        return true
    }
}
