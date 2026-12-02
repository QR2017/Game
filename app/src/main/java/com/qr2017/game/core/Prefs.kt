package com.qr2017.game.core

import android.content.Context

/**
 * 全局设置与成绩存取。
 *
 * 成绩原来每个游戏自己存一套（2048 用 `Scores`，扫雷用 `best_$level`），
 * 于是「排行榜」页没法统一展示 —— 每个游戏格式都不一样。
 * 现在统一成 `记录_<游戏id>` 一份，键是游戏 id，值是 [Records] 格式。
 */
class Prefs(ctx: Context) {

    private val sp = ctx.getSharedPreferences("game", Context.MODE_PRIVATE)

    // ---------- 设置 ----------

    /** 震动开关。默认开 —— 游戏没反馈很"闷"。 */
    var vibrate: Boolean
        get() = sp.getBoolean("vibrate", true)
        set(v) = sp.edit().putBoolean("vibrate", v).apply()

    /** 音效开关。默认开。 */
    var sound: Boolean
        get() = sp.getBoolean("sound", true)
        set(v) = sp.edit().putBoolean("sound", v).apply()

    // ---------- 常用 / 置顶 ----------

    /**
     * 最近玩过的游戏 id，最近的在前。
     *
     * 存成一行字符串（`,` 分隔）而不是 JSON —— 只有 id，没有结构，
     * 用 JSON 反而多一层解析和出错的可能。
     */
    var recent: List<String>
        get() = sp.getString("recent", "")
            ?.split(',')
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        set(v) = sp.edit().putString("recent", v.joinToString(",")).apply()

    /** 记一次"开玩"。同一个游戏只留最近一条，最多留 4 个。 */
    fun touchRecent(id: String) {
        val now = recent.filter { it != id }
        recent = (listOf(id) + now).take(4)
    }

    fun clearRecent() = sp.edit().remove("recent").apply()

    /**
     * 置顶的游戏 id。
     *
     * 用 `Set<String>` + 一行字符串存，和 [recent] 同理。
     * 置顶是用户显式表达"我常玩这个"，不该被最近列表挤掉，
     * 所以两份数据分开存、首页合并。
     */
    var pinned: Set<String>
        get() = sp.getString("pinned", "")
            ?.split(',')
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
        set(v) = sp.edit().putString("pinned", v.joinToString(",")).apply()

    fun isPinned(id: String) = pinned.contains(id)

    fun togglePin(id: String) {
        val p = pinned.toMutableSet()
        if (!p.add(id)) p.remove(id)
        pinned = p
    }

    // ---------- 成绩 ----------

    private fun key(gameId: String) = "records_$gameId"

    fun records(gameId: String): List<ScoreEntry> = Records.parse(sp.getString(key(gameId), null))

    fun saveRecords(gameId: String, list: List<ScoreEntry>) {
        sp.edit().putString(key(gameId), Records.format(list)).apply()
    }

    fun best(gameId: String, lowerIsBetter: Boolean): Int =
        Records.best(records(gameId), lowerIsBetter)

    /**
     * 记一条成绩。
     *
     * @return 名次（1 起）；没记上返回 0。
     */
    fun addRecord(gameId: String, value: Int, at: Long, lowerIsBetter: Boolean): Int {
        val updated = Records.add(records(gameId), value, at, lowerIsBetter)
        saveRecords(gameId, updated)
        return Records.rankOf(updated, value, at)
    }

    fun clearGame(gameId: String) {
        sp.edit().remove(key(gameId)).apply()
    }

    /** 只清成绩，不动设置 —— 「清除记录」不该顺手把震动也关了。 */
    fun clearAllRecords(gameIds: List<String>) {
        val e = sp.edit()
        for (id in gameIds) e.remove(key(id))
        e.apply()
    }
}