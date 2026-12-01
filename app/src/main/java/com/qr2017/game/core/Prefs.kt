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