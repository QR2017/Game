package com.qr2017.game.core

/**
 * 一条成绩。
 *
 * `value` 对大多数游戏是分数，对扫雷是**用时秒数** —— 所以排序方向
 * 不能写死成"越大越好"，必须由调用方说明。
 */
data class ScoreEntry(val value: Int, val at: Long)

/**
 * 多游戏共用的成绩逻辑。**纯函数，不碰 Android**，才能一行断言钉死。
 *
 * 存储格式：`值,时间戳;值,时间戳;...`
 * 用 `;` 分隔记录、`,` 分隔字段 —— 都是不可能出现在数字里的字符，
 * 不需要转义。
 */
object Records {

    /** 每个游戏最多留多少条。 */
    const val MAX = 10

    fun parse(raw: String?): List<ScoreEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<ScoreEntry>()
        for (piece in raw.split(';')) {
            if (piece.isBlank()) continue
            val kv = piece.split(',')
            if (kv.size != 2) continue
            val v = kv[0].trim().toIntOrNull() ?: continue
            val t = kv[1].trim().toLongOrNull() ?: continue
            // 负分和负数时间都是坏数据，跳过而不是整个放弃 ——
            // 一条脏记录不该让玩家丢掉其余九条。
            if (v < 0 || t <= 0) continue
            out.add(ScoreEntry(v, t))
        }
        return out
    }

    fun format(list: List<ScoreEntry>): String =
        list.joinToString(";") { "${it.value},${it.at}" }

    /**
     * 排序。**这是全模块唯一决定"谁在前"的地方。**
     *
     * 同分按时间升序 —— 先达成的在前。不定这个的话，
     * 同分两条的先后取决于排序稳定性，玩家会看到同一局在第 3 和第 4 之间跳。
     */
    fun sorted(list: List<ScoreEntry>, lowerIsBetter: Boolean): List<ScoreEntry> =
        list.sortedWith(
            if (lowerIsBetter) compareBy({ it.value }, { it.at })
            else compareByDescending<ScoreEntry> { it.value }.thenBy { it.at }
        )

    /** 加入一条成绩并裁剪到 [MAX]。0 分不记：没玩就重开不该占榜。 */
    fun add(list: List<ScoreEntry>, value: Int, at: Long, lowerIsBetter: Boolean): List<ScoreEntry> {
        if (value <= 0) return sorted(list, lowerIsBetter)
        val next = ArrayList<ScoreEntry>(list.size + 1)
        next.addAll(list)
        next.add(ScoreEntry(value, at))
        return sorted(next, lowerIsBetter).take(MAX)
    }

    /** 第一名；空榜返回 0。 */
    fun best(list: List<ScoreEntry>, lowerIsBetter: Boolean): Int =
        sorted(list, lowerIsBetter).firstOrNull()?.value ?: 0

    /** 最后一名（榜尾）；空榜返回 0。判断能不能进榜要看这个，不是 [best]。 */
    fun worst(list: List<ScoreEntry>, lowerIsBetter: Boolean): Int =
        sorted(list, lowerIsBetter).lastOrNull()?.value ?: 0

    /** 能不能进榜。空榜或未满都算能进。 */
    fun qualifies(list: List<ScoreEntry>, value: Int, lowerIsBetter: Boolean): Boolean {
        if (value <= 0) return false
        if (list.size < MAX) return true
        // 这里比的是**榜尾**。原先写的 best() 是第一名，
        // 那等于问"能不能超过冠军"，比冠军差的都会被误判成不能进榜。
        val tail = worst(list, lowerIsBetter)
        // 等号也算：同分也给后来者留位置，排序会按时间把先达成的排前面
        return if (lowerIsBetter) value <= tail else value >= tail
    }

    /**
     * 名次（1 起）。按 `(值, 时间)` 精确匹配 ——
     * 只比值的话，同分会标到别人的记录上。
     */
    fun rankOf(list: List<ScoreEntry>, value: Int, at: Long): Int {
        val i = list.indexOfFirst { it.value == value && it.at == at }
        return if (i < 0) 0 else i + 1
    }
}