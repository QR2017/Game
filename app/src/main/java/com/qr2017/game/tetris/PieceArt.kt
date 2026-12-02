package com.qr2017.game.tetris

import com.qr2017.game.core.Palette

/**
 * 方块的形状与颜色，规则层和绘制层共用一份。
 *
 * 原来棋盘视图里自己复制了一份形状表（当时的理由是"别把规则层的内部结构
 * 泄漏给绘制层"）。但复制的东西迟早会分叉：改了一处忘了另一处，
 * 玩家看到的落点就跟实际不一样，而这种 bug 在单测里根本抓不到。
 * 现在双方都从这里取，只有一份。
 */
object PieceArt {

    /**
     * 每种方块的出生形状（4×4 包围盒内的格坐标）。
     * 用 SRS 的生成态，玩家学到的踢墙手感才是对的。
     */
    val SPAWN: Map<Piece, List<Pair<Int, Int>>> = mapOf(
        Piece.I to listOf(1 to 0, 1 to 1, 1 to 2, 1 to 3),
        Piece.O to listOf(0 to 1, 0 to 2, 1 to 1, 1 to 2),
        Piece.T to listOf(0 to 1, 1 to 0, 1 to 1, 1 to 2),
        Piece.S to listOf(0 to 1, 0 to 2, 1 to 0, 1 to 1),
        Piece.Z to listOf(0 to 0, 0 to 1, 1 to 1, 1 to 2),
        Piece.J to listOf(0 to 0, 1 to 0, 1 to 1, 1 to 2),
        Piece.L to listOf(0 to 2, 1 to 0, 1 to 1, 1 to 2)
    )

    /** 七种方块的颜色，索引 = 枚举 ordinal。 */
    val COLORS = intArrayOf(
        Palette.i(0xFF4FC3F7.toInt()), // I 浅蓝
        Palette.i(0xFFFFD54F.toInt()), // O 黄
        Palette.i(0xFFBA68C8.toInt()), // T 紫
        Palette.i(0xFF81C784.toInt()), // S 绿
        Palette.i(0xFFE57373.toInt()), // Z 红
        Palette.i(0xFF64B5F6.toInt()), // J 蓝
        Palette.i(0xFFFFB74D.toInt())  // L 橙
    )

    /**
     * 顺时针转 [rot] 次之后的格子。
     * O 转多少次都一样，直接返回 —— 也避免把它转出包围盒。
     */
    fun cells(p: Piece, rot: Int): List<Pair<Int, Int>> {
        var shape = SPAWN.getValue(p)
        if (p == Piece.O) return shape
        repeat(((rot % 4) + 4) % 4) {
            // 顺时针 90°：(行, 列) -> (列, 3-行)
            shape = shape.map { (r, c) -> c to (3 - r) }
        }
        return shape
    }

    fun color(p: Piece): Int = COLORS[p.ordinal.coerceIn(0, COLORS.size - 1)]
}
