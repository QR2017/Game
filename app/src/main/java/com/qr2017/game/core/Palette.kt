package com.qr2017.game.core

import android.graphics.Color

/**
 * 全局配色。
 *
 * ## 为什么是"映射"而不是"每个 View 都改一遍"
 *
 * 这个应用原来是纯深色，颜色以字面量散在 20 多个文件、168 处调用里。
 * 要做浅色主题，最干净的做法当然是给每个 View 传一个 palette 对象；
 * 但那意味着把两百多处调用全部重写，而且以后新写一个 View 又会漏。
 *
 * 这里换个方向：**保留原来那些深色字面量不动，只在取色时过一道映射表**。
 * 深色模式直接返回原值（行为与改造前完全一致，零风险）；
 * 浅色模式把"深底/浅字"这一组语义色换成对应的浅色值，
 * 不在表里的颜色（2048 的橙色方块、俄罗斯方块的各种颜色）原样返回 ——
 * 它们是品牌色，本来就该跟着游戏走。
 *
 * 代价是：颜色语义靠一张表维系，新增深色时如果忘了登记映射，
 * 浅色模式下就会残留一块深色。所以 [LIGHT] 表要跟常量放一起维护。
 */
object Palette {

    /** 当前是否为深色主题。进程启动时由 [App] 灌入，切换时立刻更新。 */
    @Volatile
    var dark: Boolean = true

    /**
     * 字符串形式的取色（给 `Color.parseColor("#RRGGBB")` 的调用点用）。
     *
     * 用法：把 `Color.parseColor("#16151A")` 换成 `Palette.p("#16151A")`，
     * 一处正则替换就完成，不需要逐个判断这个颜色属于什么语义。
     */
    fun p(hex: String): Int {
        val argb = runCatching { Color.parseColor(hex) }.getOrNull() ?: return Color.TRANSPARENT
        return i(argb)
    }

    /** 整数形式的取色（给 `0xFF16151A.toInt()` 这类调用点用）。 */
    fun i(argb: Int): Int {
        if (dark) return argb
        return LIGHT[argb] ?: argb
    }

    /**
     * **实体白**。永远不参与主题映射。
     *
     * 白棋子、白圆片、白标签这些是"这个东西本身就是白的"，不是"深色底上的白字"。
     * 两者用同一个 `0xFFFFFFFF` 写着，但语义完全相反：
     * 前者在浅色模式下仍然要白，后者要翻成深色。
     *
     * 0.1.25 把它们混为一谈，映射表里 `#FFFFFF → #1C1B22`，
     * 结果**浅色模式下黑白棋的白子、五子棋的白子全成了黑子** ——
     * 用户报的"棋类都是黑棋"就是这个。
     *
     * 从此规矩是：**凡是画"一个白色物体"，一律用 [white]，不要走 [i] / [p]**。
     */
    val white: Int get() = 0xFFFFFFFF.toInt()

    /** 半透明色（alpha 前两位非 FF）单独处理：浅色下要换成黑底透明。 */
    private val LIGHT: Map<Int, Int> = buildMap {
        fun put(darkHex: String, lightHex: String) {
            put(Color.parseColor(darkHex), Color.parseColor(lightHex))
        }

        // 底盘
        put("#16151A", "#F4F3F8")   // 页面背景
        put("#15161A", "#F4F3F8")
        put("#1C1A22", "#FFFFFF")   // 卡片
        put("#232229", "#FFFFFF")
        put("#1E1D24", "#FFFFFF")   // 底部导航
        put("#2C2A33", "#E9E7F0")   // 次级块
        put("#2B2A33", "#E9E7F0")
        put("#241F2B", "#E6E4EE")   // 棋盘底
        put("#1A1A1E", "#EFEDF4")
        put("#14161C", "#EFEDF4")
        put("#3A3841", "#D5D2E0")   // 格子/瓦片
        put("#3C3A32", "#CFCBD9")
        put("#4E4C58", "#A7A4B2")   // 弱化块
        put("#4A4155", "#C9C5D6")
        put("#3A3446", "#D5D2E0")
        put("#4E4458", "#CFCBD9")

        // 文字
        put("#F2F1F5", "#1C1B22")   // 主文字
        put("#F2F2F5", "#1C1B22")
        put("#D8D7DE", "#3A3846")   // 次文字
        put("#9A98A6", "#6B6878")   // 说明文字
        put("#8A8798", "#6B6878")
        put("#6E6C7A", "#8A8794")   // 提示
        put("#5A5866", "#A9A6B4")   // 更弱的提示
        put("#757575", "#8A8794")
        // 注意：这里**故意不登记** #FFFFFF / #FAFAFA。
        // 它们在这个工程里只被用作"实体白"（白棋子、白圆片、白标签），
        // 需要翻成深色的"白字"用的是 #F2F1F5，不是纯白。
        // 登记进来会让浅色模式下的白棋变成黑棋。

        // 强调色：黄在白底上几乎看不见，浅色模式换成深金
        put("#EDC22E", "#A8790A")
        put("#F2C230", "#A8790A")
        put("#8A6D1F", "#8A6A2F")

        // 同样不登记 #E8C48A（五子棋的木色棋盘）：
        // 它是"一块浅木头的颜色"，浅色模式下变深褐会让黑子直接糊在上面。

        // 线
        put("#8FA3B8", "#5C7288")   // 迷宫墙
        put("#90A4AE", "#5C7288")

        // 半透明网格线：白线在浅底上不可见，换成黑线
        put(0x33FFFFFF, 0x33000000)
        put(0x66FFFFFF, 0x66000000)
        put(0x22FFFFFF, 0x22000000)

        // 棋盘与格子（各游戏自己的底，浅色模式下要提亮）
        put("#1B1A20", "#F4F3F8")   // 贪吃蛇/方块底
        put("#26242C", "#E2E0EA")   // 棋盘网格
        put("#2A2830", "#E6E4EE")   // 扫雷已翻开
        put("#2A2833", "#D5D2E0")   // 关灯灭灯格
        put("#3A3140", "#E4E1EC")   // 记忆翻牌背面
        put("#4A4750", "#D9D6E2")   // 扫雷未翻开（上）
        put("#212026", "#BDBAC7")   // 扫雷雷点
        put("#9E9E9E", "#8A8794")   // 扫雷插旗
        put("#BDBDBD", "#6B6878")   // 扫雷数字

        // 棋子/牌的底色
        put("#EDE7F6", "#F2EFF8")   // 翻牌正面

        // 强调色低透明度版本（选中态）
        put("#332C2A33", "#1FA8790A")

        // ---- 0.2.22：下面这批是 0.2.19~0.2.21 加的四款棋（以及老棋漏登记的）
        // 的底色。它们当时没进表，浅色模式下整块棋盘还是深色，
        // 表现就是"浅色模式下联机显示有问题"—— 联机页跑的就是这些棋盘。

        // 棋盘底（几乎全黑，浅色下要提成页面底或浅灰）
        put("#101015", "#F4F3F8")   // 黑白棋
        put("#141318", "#F4F3F8")   // 五子棋 / 围棋
        put("#14131A", "#F4F3F8")   // 圣托里尼
        put("#202830", "#E6E4EE")   // 斗兽棋
        put("#1F1D24", "#2C3A4A")   // 步步围外框：浅色下是**深蓝灰**，
                                    // 不能跟四周的浅底一样 —— 框就是棋盘边界

        // 步步围：格子的明暗对比是"能不能放墙"的视觉线索，浅色下仍要成对。
        // 注意 #3A3446 上面已经登记过（作为"格子/瓦片"），这里**不要重复登记** ——
        // Kotlin 的 buildMap.put 后写的覆盖先写的，把通用格子色改掉会波及数独、华容道。
        put("#332E3F", "#D8D4E2")
        // 双方的目标行（出发底色）
        put("#2E4A3E", "#CFE4D7")
        put("#4A3A2E", "#EBDCCB")

        // 圣托里尼：三层台阶是"高度"，浅色下只能靠明度递增来读
        put("#2A2C3E", "#E4E1EC")
        put("#232535", "#D8D4E2")
        put("#4A5A8A", "#B9C3DC")
        put("#6C82BC", "#8FA2CC")
        put("#98AFE0", "#5C729E")

        // 联机页：这两个漏登记的表现最严重 ——
        // 未选中的棋类标签是 #C9C7D4 字写在 #242230 底上，
        // 浅色模式下字没变、底没变，等于一条灰字压在深灰块上；
        // 首页那条联机横幅更糟：底是深紫 #2A2440，标题字却被映射成深色，
        // 深字压深底，用户看到的就是「联机显示有问题」。
        put("#242230", "#E4E1EC")
        put("#C9C7D4", "#3A3846")
        put("#2A2440", "#E8E3F6")
        // 圣托里尼的穹顶：深色下是一块亮白（"封顶了"），
        // 浅色棋盘上亮白等于消失，所以浅色下反而要压深。
        put("#F0F3FA", "#7C8FB8")

        // 「清除所有记录」这种危险按钮的红字：深色下 #E57373 够亮，
        // 浅色白卡上它的对比度只有约 3:1，15sp 已经偏糊，压深一档。
        put("#E57373", "#C62828")
    }

    // ---------- 语义色（新代码直接用这些，别再写十六进制） ----------

    val bg: Int get() = i(0xFF16151A.toInt())
    val card: Int get() = i(0xFF232229.toInt())
    val cardAlt: Int get() = i(0xFF2C2A33.toInt())
    val nav: Int get() = i(0xFF1E1D24.toInt())
    val board: Int get() = i(0xFF241F2B.toInt())
    val tile: Int get() = i(0xFF3A3841.toInt())

    val text: Int get() = i(0xFFF2F1F5.toInt())
    val textDim: Int get() = i(0xFF9A98A6.toInt())
    val textFaint: Int get() = i(0xFF6E6C7A.toInt())
    val textGhost: Int get() = i(0xFF5A5866.toInt())

    val accent: Int get() = i(0xFFEDC22E.toInt())

    /** 细网格线。深底上用半透明白，浅底上换半透明黑。 */
    val grid: Int get() = if (dark) 0x33FFFFFF else 0x33000000

    /** 粗网格线（数织每 5 格、数独每 3 宫的那条）。 */
    val gridStrong: Int get() = if (dark) 0x66FFFFFF else 0x66000000
    val danger: Int get() = i(0xFFEF5350.toInt())

    /** 选中态底色（强调色的低透明度版本）。 */
    val accentSoft: Int get() = if (dark) 0x332C2A33 else 0x1FA8790A

    /** 掉在强调色块上的文字（深色模式下是深底黄块上的白字）。 */
    val onAccent: Int get() = if (dark) 0xFF16151A.toInt() else 0xFFFFFFFF.toInt()
}
