package com.qr2017.game.memory

import kotlin.random.Random

/**
 * 记忆翻牌的规则层。不碰任何 Android 类 —— 这样能直接写单测。
 *
 * 用「步数」当成绩而不是时间：翻牌是纯记忆游戏，
 * 计时只会逼人乱点，步数才反映"你到底记住了几张"。
 *
 * 状态机只有三档：翻第一张 → 翻第二张 → 判定。
 * **判定为不匹配时两张牌必须留在翻开状态**，等界面停一会儿再调 [closeMismatch]。
 * 如果一判定就立刻关掉，玩家根本来不及看第二张是什么，等于白翻。
 */
class MatchGame(
    val cols: Int = 4,
    val rows: Int = 4,
    rng: Random = Random.Default
) {
    init {
        require(cols >= 2 && rows >= 2) { "棋盘至少 2×2" }
        require((cols * rows) % 2 == 0) { "格子数必须是偶数，否则配不成对" }
    }

    val size: Int = cols * rows
    val pairCount: Int = size / 2

    /** 每格的花色编号 0..pairCount-1，每个出现两次。 */
    private val faces: IntArray = IntArray(size).also { a ->
        for (i in 0 until pairCount) {
            a[i * 2] = i
            a[i * 2 + 1] = i
        }
        // Fisher-Yates 从后往前，每张牌等概率落到每个位置。
        // 不用「反复随机直到不重复」—— 那个在最后几张会疯狂重试。
        for (i in size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = a[i]
            a[i] = a[j]
            a[j] = t
        }
    }

    private val matched = BooleanArray(size)
    private val openList = ArrayList<Int>(2)

    /** 正翻开、等待判定的格（0、1 或 2 个）。 */
    val open: List<Int> get() = openList

    /** 已翻开的对数（判定过一次算一步，不论对错）。 */
    var moves = 0
        private set

    fun faceAt(i: Int): Int {
        require(i in 0 until size) { "下标越界：$i" }
        return faces[i]
    }

    fun isMatched(i: Int): Boolean {
        require(i in 0 until size) { "下标越界：$i" }
        return matched[i]
    }

    fun isOpen(i: Int): Boolean = openList.contains(i)

    enum class Result { IGNORED, OPENED, MATCHED, MISMATCH }

    /**
     * 翻开一格。
     *
     * 返回 [Result.IGNORED] 的情况：越界、已配对、已翻开、或者上一对还没处理完。
     * 最后一条很重要 —— 判定不匹配时两张牌还开着，此时玩家手快再点第三张，
     * 如果放行就会变成"三张牌同时开着"，状态机直接乱掉。
     */
    fun flip(i: Int): Result {
        if (i !in 0 until size) return Result.IGNORED
        if (matched[i] || openList.contains(i)) return Result.IGNORED
        if (openList.size >= 2) return Result.IGNORED

        openList.add(i)
        if (openList.size < 2) return Result.OPENED

        moves++
        val a = openList[0]
        val b = openList[1]
        return if (faces[a] == faces[b]) {
            matched[a] = true
            matched[b] = true
            openList.clear()
            Result.MATCHED
        } else {
            Result.MISMATCH
        }
    }

    /** 不匹配的那一对由界面延时后调这个翻回去。 */
    fun closeMismatch() {
        if (openList.size == 2) openList.clear()
    }

    fun isSolved(): Boolean = matched.all { it }

    fun matchedCount(): Int = matched.count { it }

    /** 重新洗牌开新局。清空状态但保留棋盘尺寸。 */
    fun reset(rng: Random = Random.Default) {
        // 重新发牌：凑一副完整的牌再洗，等价于把旧牌收回来重发
        val bag = ArrayList<Int>(size)
        for (i in 0 until pairCount) {
            bag.add(i)
            bag.add(i)
        }
        for (i in size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = bag[i]
            bag[i] = bag[j]
            bag[j] = t
        }
        for (i in 0 until size) faces[i] = bag[i]
        matched.fill(false)
        openList.clear()
        moves = 0
    }
}
