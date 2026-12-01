package com.qr2017.game.game2048

/**
 * 一条成绩记录。
 *
 * `at` 是毫秒时间戳 —— 同分时用它决定先后（越早越靠前），
 * 否则排行榜会因为排序不稳定而在两局同分时来回跳。
 */
data class ScoreEntry(val score: Int, val at: Long)

/**
 * 排行榜的**纯逻辑**：解析、插入、裁剪、排序。
 *
 * 不碰 SharedPreferences、不碰 Android —— 这样「同分怎么排」
 * 「超过 10 条怎么砍」都能用单元测试钉死，
 * 而这两件事恰恰是手写排行榜最容易写出 bug 的地方
 * （比如同分被挤掉新记录、或者砍错了尾巴）。
 */
object Scores {

    /** 排行榜最多留几条。10 条一屏放得下，再多也没人看。 */
    const val MAX = 10

    private const val SEP = ";"
    private const val INNER = ","

    /** 存档格式：`score,timestamp;score,timestamp;...` */
    fun parse(raw: String?): List<ScoreEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<ScoreEntry>()
        for (chunk in raw.split(SEP)) {
            if (chunk.isBlank()) continue
            val f = chunk.split(INNER)
            if (f.size != 2) continue
            val s = f[0].toIntOrNull() ?: continue
            val t = f[1].toLongOrNull() ?: continue
            if (s <= 0) continue
            out.add(ScoreEntry(s, t))
        }
        return sorted(out)
    }

    fun format(list: List<ScoreEntry>): String =
        list.joinToString(SEP) { "${it.score}$INNER${it.at}" }

    /**
     * 排序：分数高的在前；同分时**先达成的在前**。
     *
     * 用 (score, at) 复合键而不是只比 score：
     * 只比分数时，两局同分的相对顺序取决于排序算法是否稳定，
     * 用户会看到「同一局一会儿第 3 一会儿第 4」。
     */
    fun sorted(list: List<ScoreEntry>): List<ScoreEntry> =
        list.sortedWith(compareByDescending<ScoreEntry> { it.score }.thenBy { it.at })

    /**
     * 加入一条成绩并裁剪到 [MAX] 条。
     *
     * 分数为 0 不记（开局立刻重开不该占榜）。
     */
    fun add(list: List<ScoreEntry>, score: Int, at: Long): List<ScoreEntry> {
        if (score <= 0) return sorted(list)
        return sorted(list + ScoreEntry(score, at)).take(MAX)
    }

    /** 这条成绩能不能进榜（决定要不要提示「新上榜」）。 */
    fun qualifies(list: List<ScoreEntry>, score: Int): Boolean {
        if (score <= 0) return false
        if (list.size < MAX) return true
        return score > list.minOf { it.score }
    }

    /** 名次（1 起）。不在榜上返回 0。 */
    fun rankOf(list: List<ScoreEntry>, score: Int, at: Long): Int {
        val i = list.indexOfFirst { it.score == score && it.at == at }
        return if (i < 0) 0 else i + 1
    }
}