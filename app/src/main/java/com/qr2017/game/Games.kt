package com.qr2017.game

import android.content.Intent

/**
 * 游戏注册表。**加新游戏只改这里一处** ——
 * 首页、排行榜、清除记录都从这张表长出来，不会出现"首页有但排行榜没有"。
 */
object Games {

    const val ID_2048 = "2048"
    const val ID_MINES = "minesweeper"
    const val ID_SNAKE = "snake"
    const val ID_TETRIS = "tetris"

    /**
     * @param unit       成绩单位。扫雷是"秒"，其余是"分"。
     * @param lowerIsBetter 扫雷用时越短越好，其余分数越高越好。
     * @param ready      没做完的显示灰、点了提示，且不进排行榜。
     */
    class Info(
        val id: String,
        val name: String,
        val desc: String,
        val emoji: String,
        val unit: String,
        val lowerIsBetter: Boolean,
        val ready: Boolean,
        val open: ((HomeActivity) -> Unit)? = null
    )

    val all: List<Info> = listOf(
        Info(ID_2048, "2048", "滑动合并，凑出 2048", "🔢", "分", false, true) { host ->
            host.startActivity(Intent(host, com.qr2017.game.game2048.GameActivity::class.java))
        },
        Info(ID_TETRIS, "俄罗斯方块", "消行得分，越往后越快", "🧱", "分", false, true) { host ->
            host.startActivity(Intent(host, com.qr2017.game.tetris.TetrisActivity::class.java))
        },
        Info(ID_MINES, "扫雷", "点开格子，避开地雷", "💣", "秒", true, true) { host ->
            host.startActivity(Intent(host, com.qr2017.game.minesweeper.MinesweeperActivity::class.java))
        },
        Info(ID_SNAKE, "贪吃蛇", "越吃越长，别撞自己", "🐍", "分", false, true) { host ->
            host.startActivity(Intent(host, com.qr2017.game.snake.SnakeActivity::class.java))
        }
    )

    fun byId(id: String): Info? = all.firstOrNull { it.id == id }

    /** 只有做完的游戏才进排行榜，否则会出现一排空榜。 */
    val withRecords: List<Info> get() = all.filter { it.ready }
}