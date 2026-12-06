package com.qr2017.game.core

/**
 * 自动换行的分行算法。**纯整数运算，不碰 Android 类型**。
 *
 * 单独成文件而不是塞进 [WrapRow] 的 companion：companion 在 JVM 单测里
 * 要加载 `ViewGroup`，会把 Android 桩类一起拖进来（未 mock 的方法直接抛异常）。
 * 分行结果决定了「一排兵种按钮会不会重叠」，必须能被机器验证，
 * 所以它不能有 Android 依赖 —— 和 [LandscapeReflow] 是同一个理由。
 */
object WrapLayout {

    /**
     * 按可用宽度把子项分批，返回每行的 `[起, 止)` 下标。
     *
     * [widths] 是**含 margin 的占位宽**（调用方算好），[limit] 是可用宽度，
     * [gap] 是行内间距。
     *
     * 边界有三条必须钉住：
     * 1. 单个子项比 [limit] 还宽 → **独占一行**，不裁剪也不丢（宁可溢出，不能让按钮消失）；
     * 2. 间距只在同一行里真正并排时才占位，行尾不加；
     * 3. 空列表返回空，不返回「一个空行」。
     */
    fun lines(widths: IntArray, limit: Int, gap: Int): List<IntArray> {
        val out = ArrayList<IntArray>()
        if (widths.isEmpty()) return out
        var start = 0
        var used = widths[0]
        for (i in 1 until widths.size) {
            // `used + gap + 下一个` 超了就换行；注意 gap 只在并排时算
            if (used + gap + widths[i] > limit) {
                out.add(intArrayOf(start, i))
                start = i
                used = widths[i]
            } else {
                used += gap + widths[i]
            }
        }
        out.add(intArrayOf(start, widths.size))
        return out
    }

    /** 一行占多宽（含行内间距）。给 onMeasure 算「最宽一行」用。 */
    fun rowWidth(widths: IntArray, row: IntArray, gap: Int): Int {
        var w = 0
        for (i in row[0] until row[1]) {
            if (i > row[0]) w += gap
            w += widths[i]
        }
        return w
    }
}
