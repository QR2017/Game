package com.qr2017.game.spider

/**
 * 验证过「一定能赢」的发牌种子。
 *
 * ## 这张表为什么存在
 *
 * 蜘蛛纸牌每局随机发牌，没有固定题目能离线验唯一解。但发到一手死牌
 * 是真实问题 —— 玩家打半小时发现怎么都赢不了，那是 bug 级体验。
 *
 * 所以每档花色只保留**求解器真的走出过赢路**的种子。取牌时必须走
 * [pick]，它只在这张表里挑，于是「每一局都有解」是结构上保证的，
 * 不靠运气。
 *
 * ## 表是怎么来的
 *
 * `tools/spider_seed_search.py`：对 seed=1,2,3,… 逐个跑 DFS 求解器
 * （启发式排序 + 随机重启），赢的写进结果。判"输"只是那几组随机排序
 * 没搜到，不等于无解 —— 所以这里只收赢过的，不收「疑似」，表短一点没关系。
 */
object SpiderSeeds {

    /** 单花色：几乎局局能赢，表长一些。 */
    val ONE = intArrayOf(
        2, 3, 6, 7, 8, 9, 10, 12, 21, 24,
        26, 27, 28, 29, 31, 32, 33, 34, 36, 38
    )

    /** 双花色。`tools/spider_seed_search.py` 的 DFS 在 2 花色上搜不动
     * （SKILL.md 记过：25 分钟 / 26 个种子零赢局），改用**剪枝 DFS**
     * （只搜「翻暗牌 / 同花接同花 / 腾空列」这三类有进展的走子）
     * 后 seed≤35 内稳定搜出 24 个，见 `memory/events-game.md`。 */
    val TWO = intArrayOf(
        2, 3, 4, 5, 6, 8, 9, 11, 15, 16, 17, 18,
        19, 20, 21, 22, 24, 26, 27, 29, 30, 31, 34, 35
    )

    /**
     * 四花色**故意不做**。
     *
     * 四花色要求每张牌归位（每种花色 26 张 = 正好 2 串，8 串必须全满），
     * 比双花色严格得多，而双花色那套剪枝在四花色反而有害（同花相邻只有 1/4 概率，
     * 跨花色中性搬牌恰恰是重组牌面的必要手段），一放开分支就爆炸。
     * 实测 6 种算法（剪枝 DFS / 大预算 / beam / playout / best-first / 受限中性搬牌）
     * 全部 0 命中，故不上这一档 —— 摆个进去就赢不了的档比不摆更糟。
     * 详见 `memory/events-game.md` 0.1.48。
     */
    fun forSuits(suits: Int): IntArray = when (suits) {
        1 -> ONE
        2 -> TWO
        else -> ONE
    }

    /**
     * 挑这一局的种子。
     *
     * `played` 是这档已经打过多少局 —— 按顺序循环取，保证同一档里
     * 前几局各不相同（同一手牌连开两次，玩家会以为程序坏了）。
     */
    fun pick(suits: Int, played: Int): Int {
        val list = forSuits(suits)
        if (list.isEmpty()) {
            // 兜底：表空时用固定种子，至少不是随机的未知局面。
            // 正常不会走到这里 —— 表空说明生成器没跑完。
            return 1
        }
        val i = ((played % list.size) + list.size) % list.size
        return list[i]
    }

    /** 这档有没有种子表。没有的档不该在界面上露出来。 */
    fun has(suits: Int): Boolean = forSuits(suits).isNotEmpty()
}
