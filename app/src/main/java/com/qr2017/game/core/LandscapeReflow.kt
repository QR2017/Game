package com.qr2017.game.core

/**
 * 横屏重排的判定规则。**纯逻辑，不碰 Android 类型**。
 *
 * 单独成文件而不是塞进 [ThemedActivity] 的 companion：
 * companion 在 JVM 单测里要加载 `AppCompatActivity`，会把 Android 桩类
 * 一起拖进来（未 mock 的方法直接抛异常）。这段判定决定了 49 个页面
 * 转屏后是「分栏」还是「原样」，必须能被机器验证，所以它不能有 Android 依赖。
 */
object LandscapeReflow {

    /**
     * 从一列子 View 的尺寸特征里挑出「盘面」。
     *
     * 页面结构高度一致：顶栏 / 档位行 / 几个标签 + **一个占满剩余高度的盘面**。
     * 盘面的特征就是 `height = 0 && weight > 0`，所以按这个找。
     *
     * @param heights 每个子 View 的 layoutParams.height（0 表示 0dp + weight）
     * @param weights 对应 weight
     * @param scrolls 对应子 View 是不是 ScrollView
     * @return 盘面下标；不该重排时返回 -1
     */
    fun pickBoardIndex(heights: IntArray, weights: FloatArray, scrolls: BooleanArray): Int {
        val n = heights.size
        if (weights.size != n || scrolls.size != n) return -1
        // 整页只有一块盘面（没有顶栏/档位/标签）时分栏没有意义：
        // 左栏会是空的，白占 1/3 宽度把盘面挤小。
        if (n < 2) return -1
        var idx = -1
        var found = 0
        for (i in 0 until n) {
            if (heights[i] == 0 && weights[i] > 0f) {
                found++
                idx = i
            }
        }
        // 有且只有一个。两个以上说明这页结构不是「一列 + 一块盘面」，
        // 猜错了会把两个区域都拉到右边，比不分栏更糟。
        if (found != 1 || idx < 0) return -1
        // 首页那个权重子项是游戏列表的滚动容器，不是盘面 ——
        // 把列表挤到右半边会很难看，所以遇到 ScrollView 就放弃重排。
        if (scrolls[idx]) return -1
        return idx
    }

    /**
     * 一行横排内容放不放得进给定宽度。
     *
     * 留一点 [slack] 余量：刚好卡满的容器在实际排版里常因取整
     * （子项宽度四舍五入、padding 向上取整）被截掉一两个像素，
     * 表现就是最后一个字被切一半。
     *
     * @param intrinsic 子项内容宽之和（含 margin/padding）
     * @param available 可用宽度
     */
    fun fitsOnOneLine(intrinsic: Int, available: Int, slack: Int): Boolean =
        intrinsic <= available - slack
}
