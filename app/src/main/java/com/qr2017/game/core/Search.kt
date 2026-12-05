package com.qr2017.game.core

import com.qr2017.game.Games

/**
 * 游戏搜索。
 *
 * ## 为什么单独一个文件而不是写在 HomeActivity 里
 *
 * 界面类的代码在 JVM 单测里跑不起来（没有 Android 框架），
 * 而搜索是**有判断逻辑**的：匹配哪些字段、要不要区分大小写、
 * 「棋」能不能搜到名字里没"棋"字的步步围…… 这些写错了只有用户会碰见。
 *
 * 抽成纯函数就能一条条断言。界面那边只剩「把结果贴到列表上」。
 */
object Search {

    /**
     * 在 [all] 里找匹配 [query] 的游戏。
     *
     * 匹配三处：**名字、描述、分类名**。
     *
     * - 名字：最直接的路径，「象棋」→ 中国象棋 / 国际象棋。
     * - 描述：兜住名字里没有关键词的 —— 「棋」搜不到"步步围""圣托里尼"，
     *   但它们的描述里有「棋」；「消磨」这类词也只能靠描述。
     * - 分类名：「动脑」「手速」是用户组织游戏的心智模型，
     *   搜它应该得到整组，而不是 0 条。
     *
     * 不区分大小写（`2048` 与 `2O48` 无关，但英文名可能小写输入），
     * 并且**忽略首尾空白** —— 手机上长按粘贴很容易带空格。
     *
     * [Games.ID_LAN] 永远不出现：它不是游戏，已经独立成一个 tab 了。
     */
    fun hits(all: List<Games.Info>, query: String): List<Games.Info> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return all.filter { it.ready && it.id != Games.ID_LAN && matches(it, q) }
    }

    /** 单个游戏是否命中。**调用方必须已经把 [q] 转成小写并 trim。** */
    private fun matches(g: Games.Info, q: String): Boolean =
        g.name.lowercase().contains(q) ||
            g.desc.lowercase().contains(q) ||
            g.cat.label.lowercase().contains(q)
}
