package com.qr2017.game.core

/**
 * 大数字的缩写显示。
 *
 * 2048、爱合成这类游戏分数和方块都会涨到五位数以上，格子里塞 `131072`
 * 就得把字号压到看不清。所以统一缩成 `128K` / `2M` 这种四位以内的写法。
 *
 * ## 为什么按 1024 进位
 *
 * 2048 显示成 `2K`、不是 `2.0K`，这是玩这类游戏的人脑子里的算法 ——
 * 方块就是 2 的幂，每 10 次翻倍进一档正好是 1024。
 * 按 1000 进位的话 2048 会变成 `2.0K`，既多一位又不符合直觉。
 *
 * 小数只留一位，整数不带小数点（`2K` 而不是 `2.0K`）。
 */
object NumberLabel {

    private val UNITS = charArrayOf('K', 'M', 'G', 'T', 'P', 'E')

    /** 缩写。1024 以下原样返回。 */
    fun short(v: Long): String {
        if (v <= 0) return "0"
        if (v < 1024) return v.toString()
        var idx = 0
        var div = 1024L
        // 用 `v / div >= 1024` 而不是 `v >= div * 1024`：后者在 div 很大时会溢出
        while (idx < UNITS.size - 1 && v / div >= 1024) {
            div *= 1024
            idx++
        }
        val whole = v / div
        val tenths = (v % div) * 10 / div
        return if (tenths == 0L) "$whole${UNITS[idx]}" else "$whole.$tenths${UNITS[idx]}"
    }

    /** 完整数字，带千分位（用在弹窗和榜单里，那里宽度够，别缩写掉信息）。 */
    fun full(v: Long): String {
        val s = v.toString()
        if (s.length <= 3) return s
        val sb = StringBuilder()
        val head = s.length % 3
        for ((i, ch) in s.withIndex()) {
            if (i > 0 && (i - head) % 3 == 0) sb.append(',')
            sb.append(ch)
        }
        return sb.toString()
    }
}
