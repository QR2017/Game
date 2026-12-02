package com.qr2017.game.whackamole

/**
 * 打地鼠规则层。纯 Kotlin，不碰 Android。
 *
 * ## 为什么逻辑层要管时间
 *
 * 打地鼠是纯实时游戏，最容易出的 bug 是「地鼠永远不消失」
 * 「同一个洞连出两只」这类**只在特定时间点**出现的问题。
 * 真机复现要盯着屏幕等，所以时间推进写成显式的 [tick]：
 * 界面每 50ms 调一次，测试可以一次喂 30 秒。
 *
 * 逻辑层只认「过了多少毫秒」，不认时钟，所以测试完全确定。
 */
class WhackAMole(
    val rows: Int = 3,
    val cols: Int = 3,
    seed: Int = 0,
    /** 一局多长（毫秒）。 */
    val durationMs: Int = 60_000,
) {

    companion object {
        /** 一局最多同时冒几只。 */
        const val MAX_UP = 3
    }

    /** 每个洞还剩多少毫秒就缩回去；0 表示没有地鼠。 */
    private val upLeft = IntArray(rows * cols)

    /** 每个洞是不是「刚被打过」（画成星星，给即时反馈）。 */
    private val hitFlash = IntArray(rows * cols)

    var elapsedMs = 0
        private set

    var score = 0
        private set

    var misses = 0
        private set

    /** 打中但已经缩回去的（点空了）不算 miss；只有明明没地鼠还点才算。 */
    var taps = 0
        private set

    var over = false
        private set

    private var spawnTimer = 0
    private var st: Long

    init {
        require(rows in 2..5 && cols in 2..5) { "棋盘尺寸不合法" }
        st = (seed.toLong() and 0x7FFFFFFFL) or 1L
    }

    private fun rand(k: Int): Int {
        st = (st * 1103515245L + 12345L) and 0x7FFFFFFFL
        return ((st / 65536L).toInt() % k + k) % k
    }

    fun idx(r: Int, c: Int) = r * cols + c

    fun isUp(i: Int) = upLeft[i] > 0

    fun isFlashing(i: Int) = hitFlash[i] > 0

    fun upCount(): Int = upLeft.count { it > 0 }

    /** 剩余时间（秒，向上取整，给界面显示）。 */
    fun remainSec(): Int {
        val left = (durationMs - elapsedMs).coerceAtLeast(0)
        return (left + 999) / 1000
    }

    /** 现在每隔多久冒一只 —— 分数越高越快，但有个下限。 */
    private fun spawnInterval(): Int {
        val base = when {
            rows * cols <= 9 -> 620
            rows * cols <= 16 -> 520
            else -> 450
        }
        return (base - score * 6).coerceAtLeast(220)
    }

    /** 一只地鼠停留多久。 */
    private fun upTime(): Int {
        val base = when {
            rows * cols <= 9 -> 1000
            rows * cols <= 16 -> 820
            else -> 700
        }
        return (base - score * 3).coerceAtLeast(420)
    }

    /**
     * 推进 dtMs 毫秒。
     *
     * @return 这一帧新冒出来的洞下标（界面可用于音效），没有就是空表。
     */
    fun tick(dtMs: Int): List<Int> {
        if (over) return emptyList()
        val spawned = ArrayList<Int>()
        var left = dtMs

        // 分成小块推进：一次喂 30 秒时，地鼠该按节奏依次出现而不是一次全冒
        while (left > 0 && !over) {
            val step = left.coerceAtMost(20)
            left -= step
            elapsedMs += step

            for (i in upLeft.indices) {
                if (upLeft[i] > 0) {
                    upLeft[i] = (upLeft[i] - step).coerceAtLeast(0)
                }
                if (hitFlash[i] > 0) hitFlash[i] = (hitFlash[i] - step).coerceAtLeast(0)
            }

            spawnTimer += step
            if (spawnTimer >= spawnInterval()) {
                spawnTimer = 0
                if (upCount() < MAX_UP) {
                    // 从所有空着的洞里挑一个
                    val free = upLeft.indices.filter { upLeft[it] <= 0 }
                    if (free.isNotEmpty()) {
                        val i = free[rand(free.size)]
                        upLeft[i] = upTime()
                        spawned.add(i)
                    }
                }
            }

            if (elapsedMs >= durationMs) {
                over = true
                upLeft.fill(0)
                break
            }
        }
        return spawned
    }

    /**
     * 点某个洞。
     *
     * @return 打中返回 true。
     */
    fun hit(i: Int): Boolean {
        if (over || i !in upLeft.indices) return false
        taps++
        if (upLeft[i] > 0) {
            upLeft[i] = 0
            hitFlash[i] = 180
            score++
            return true
        }
        misses++
        return false
    }

    // ---------- 存档 ----------

    /**
     * 只存「局面」不存「剩余时间」的中间态：
     * 打地鼠本来就是几十秒一局，退出即弃是合理的（不写半局存档）。
     */
    fun serialize(): String =
        "$rows|$cols|$score|$misses|$elapsedMs|" + (if (over) 1 else 0)

    fun deserialize(s: String): Boolean {
        val p = s.split('|')
        if (p.size != 6) return false
        if (p[0].toIntOrNull() != rows || p[1].toIntOrNull() != cols) return false
        val sc = p[2].toIntOrNull() ?: return false
        val ms = p[3].toIntOrNull() ?: return false
        val el = p[4].toIntOrNull() ?: return false
        val ov = p[5].toIntOrNull() ?: return false
        if (sc < 0 || ms < 0 || el < 0 || ov !in 0..1) return false
        score = sc
        misses = ms
        elapsedMs = el.coerceAtMost(durationMs)
        over = ov == 1
        return true
    }
}
