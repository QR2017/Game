package com.qr2017.game.net

/**
 * 联机「后手视角」的坐标镜像。**纯函数，不碰 Android**，单测能直接锁。
 *
 * ## 为什么单独一个文件
 *
 * 镜像逻辑散落在各 View 的 `px/py` 与 `onTouchEvent` 里时，只有真机能验 ——
 * 而 View 在 JVM 单测里实例化不了（要 `Context`），等于改坏了没人拦
 * （参见 SKILL.md「几何常量放规则层」那条教训）。
 *
 * 把「逻辑坐标 ↔ 屏幕坐标」这一步抽出来之后，至少这两件事能被测试守住：
 * 1. **对合性**：镜像两次必须回到原坐标（`flip(flip(x)) == x`）；
 * 2. **端点交换**：首行/首列必须换到末行/末列，不能差一。
 */
object BoardFlip {

    /**
     * 行镜像。`flip` 为 true 时把第 r 行换到第 (rows-1-r) 行。
     *
     * 既用于绘制（逻辑 → 屏幕），也用于触摸（屏幕 → 逻辑）——
     * 正因为镜像是对合的，同一个函数两个方向都能用，不会写反。
     */
    fun row(r: Int, rows: Int, flip: Boolean): Int =
        if (flip && rows > 0) rows - 1 - r else r

    /** 列镜像，语义同 [row]。 */
    fun col(c: Int, cols: Int, flip: Boolean): Int =
        if (flip && cols > 0) cols - 1 - c else c

    /**
     * 中国跳棋的 `x2`（双倍横坐标）镜像。
     *
     * 星形的横向范围是 `x2 ∈ [0, spanX2]`，镜像就是 `spanX2 - x2`。
     * 注意传入的是**双倍**跨度（真实跨度 ×2），不是真实跨度 —— 单位搞混一次
     * 就是「棋盘缩一半、贴左边」（0.2.2 踩过）。
     */
    fun x2(x2: Int, spanX2: Int, flip: Boolean): Int =
        if (flip) spanX2 - x2 else x2
}
