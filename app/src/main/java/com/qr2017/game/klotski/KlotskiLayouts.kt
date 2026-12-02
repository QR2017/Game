package com.qr2017.game.klotski

/**
 * 华容道的布局集。
 *
 * **所有布局都经 `tools/klotski_lib.py` 的 BFS 求解器验证过**
 * （最少步数写在注释里）。手摆的布局「看着合理」但可能根本解不开，
 * 玩家要推几十步才发现 —— 推箱子 0.1.16 已经栽过一次，华容道更经不起。
 *
 * 棋盘固定 4 列 × 5 行，20 格。棋子形状：
 * - `C` 曹操 2×2（唯一）
 * - `Z` 竖将 1×2
 * - `G` 关羽 2×1（横长条，唯一）
 * - `P` 卒 1×1
 *
 * 每个布局 10 个棋子 = 曹操4 + 四竖将8 + 关羽2 + 四卒4 = **18 格，空 2 格**。
 * 空几格不对就永远解不开，所以 [Klotski.fromGrid] 会硬性校验。
 */
object KlotskiLayouts {

    class Layout(val name: String, val grid: Array<String>, val best: Int)

    /**
     * 12 种布局，最少步数从 24 到 117。
     * grid 每行 4 个字符，共 5 行。
     */
    val ALL: List<Layout> = listOf(
        Layout("初出茅庐", arrayOf("PGG.", "CCP.", "CCZZ", "ZZZZ", "ZZPP"), 24),
        Layout("小试牛刀", arrayOf("PZGG", "PZCC", "Z.CC", "ZZZP", ".ZZP"), 32),
        Layout("渐入佳境", arrayOf("CCGG", "CCZP", "ZZZ.", "ZZZ.", "PPZP"), 36),
        Layout("三足鼎立", arrayOf(".P.Z", "ZZPZ", "ZZCC", "PZCC", "PZGG"), 39),
        Layout("步步为营", arrayOf("ZPGG", "ZCC.", "ZCC.", "ZZPZ", "PZPZ"), 42),
        Layout("兵分三路", arrayOf("ZZZP", "ZZZP", "CCP.", "CC.Z", "GGPZ"), 44),
        Layout("左右布兵", arrayOf("GG..", "ZZPP", "ZZCC", "ZZCC", "ZZPP"), 47),
        Layout("雨声淅沥", arrayOf("..PP", "ZZPP", "ZZCC", "ZZCC", "ZZGG"), 52),
        Layout("桃花园中", arrayOf("PPCC", "P.CC", "ZZZ.", "ZZZZ", "PGGZ"), 68),
        Layout("四路进兵", arrayOf("P.CC", "ZZCC", "ZZZZ", ".PZZ", "PPGG"), 79),
        Layout("兵临曹营", arrayOf("ZCCZ", "ZCCZ", ".ZPZ", "PZ.Z", "GGPP"), 94),
        Layout("横刀立马", arrayOf("ZCCZ", "ZCCZ", "P.ZZ", "GGZZ", "P.PP"), 117)
    )

    val total: Int get() = ALL.size

    fun of(index: Int): Layout = ALL[index.coerceIn(0, ALL.size - 1)]
}

/**
 * 一块可识别的棋子区域。
 *
 * **必须放在文件顶层**：Kotlin 允许局部类，但**不允许局部 data class**
 * （`Modifier 'data' is not applicable to local class`），写在函数里编不过。
 */
private class Block(val r: Int, val c: Int, val w: Int, val h: Int, val ch: Char)

/**
 * 把字符图解析成一个盘面。**任何一处不合法就抛异常** ——
 * 布局错了不能静默放过，那会变成一个永远解不开的关。
 */
fun Klotski.Companion.fromGrid(name: String, grid: Array<String>): Klotski {
    require(grid.size == Klotski.ROWS) { "布局 $name 必须有 ${Klotski.ROWS} 行" }
    for (row in grid) require(row.length == Klotski.COLS) { "布局 $name 每行必须是 ${Klotski.COLS} 列: $row" }

    val g = Klotski()
    g.pieces.clear()
    val used = Array(Klotski.ROWS) { BooleanArray(Klotski.COLS) }
    val sizeOf = mapOf('C' to (2 to 2), 'Z' to (1 to 2), 'G' to (2 to 1), 'P' to (1 to 1))

    // 先扫出所有棋子区块，**再把曹操排到最前**。
    // 按行扫描时曹操常不是第一个（比如左上角是卒），
    // 但 Klotski 里 CAO 常量是 0，曹操必须是 id 0，否则 isSolved() 永远假。
    val blocks = ArrayList<Block>()

    for (r in 0 until Klotski.ROWS) {
        for (c in 0 until Klotski.COLS) {
            if (used[r][c]) continue
            val ch = grid[r][c]
            if (ch == '.') continue
            val (w, h) = sizeOf[ch] ?: throw IllegalArgumentException("布局 $name 出现未知字符 '$ch'")
            // 这块区域必须全是同一个字符
            for (rr in r until r + h) for (cc in c until c + w) {
                require(grid[rr][cc] == ch) { "布局 $name: ($r,$c) 的 '$ch' 区域不整齐" }
                used[rr][cc] = true
            }
            blocks.add(Block(r, c, w, h, ch))
        }
    }

    for (b in blocks.sortedBy { if (it.ch == 'C') 0 else 1 }) {
        g.addPublic(b.w, b.h, if (b.ch == 'C') "曹操" else nameOf(b.ch), b.r, b.c)
    }

    // 结构硬校验：棋子数量与空格数。错一个就永远解不开。
    val cao = g.pieces.count { it.w == 2 && it.h == 2 }
    require(cao == 1) { "布局 $name 必须恰好一个曹操，实际 $cao" }
    require(g.pieces.count { it.w == 1 && it.h == 2 } == 4) { "布局 $name 需要四个竖将" }
    require(g.pieces.count { it.w == 2 && it.h == 1 } == 1) { "布局 $name 需要恰好一个关羽" }
    require(g.pieces.count { it.w == 1 && it.h == 1 } == 4) { "布局 $name 需要四个卒" }

    val occupied = g.pieces.sumOf { it.area }
    require(occupied == 18) { "布局 $name 占用 $occupied 格，必须正好 18（空 2 格）" }
    // 曹操 id 必须是 0
    require(g.pieces.first().id == Klotski.CAO) { "布局 $name 第一个棋子不是曹操" }
    return g
}

private fun nameOf(ch: Char): String = when (ch) {
    'Z' -> "竖将"
    'G' -> "关羽"
    'P' -> "卒"
    else -> ch.toString()
}