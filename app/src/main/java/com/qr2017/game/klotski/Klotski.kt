package com.qr2017.game.klotski

/**
 * 华容道的规则层。纯 Kotlin，不碰 Android。
 *
 * 棋盘固定 4 列 × 5 行 —— 这是华容道的标准盘面，改尺寸就不是华容道了。
 *
 * 棋子用「左上角坐标 + 宽高」描述。移动是按棋子整体挪一格，
 * 判定只有一条：**目标格必须全部在盘内，且没被别的棋子占着**。
 *
 * 曹操（2×2）从底部中间出去就算赢。
 */
class Klotski {

    companion object {
        const val COLS = 4
        const val ROWS = 5

        /** 曹操在 [CAO] 这个棋子 id 上，赢的条件是它落到出口。 */
        const val CAO = 0
        /** 出口格：曹操左上角到这里就算逃出（2×2 的下半截探出底边）。 */
        const val EXIT_ROW = 3
        const val EXIT_COL = 1

        /**
         * 「横刀立马」，最经典的一局。
         *
         * 布局（行 0 在上，· 是空格）：
         * ```
         * 张 曹 曹 赵
         * 张 曹 曹 赵
         * 马 关 关 黄
         * 马 卒 卒 黄
         * 卒 ·  ·  卒
         * ```
         * 曹操 4 格 + 关羽 2 格 + 四个竖将 8 格 + 四个卒 4 格 = 18 格，
         * 4×5 共 20 格，所以**必须恰好空 2 格**。
         * 多摆一个卒就是 19 格，只剩 1 格空 —— 那就永远解不开了。
         */
        fun classic(): Klotski {
            val g = Klotski()
            g.pieces.clear()
            // id 0 必须是曹操，赢的条件挂在它身上
            g.add(Piece(0, 2, 2, "曹操"), 0, 1)
            g.add(Piece(1, 1, 2, "张飞"), 0, 0)
            g.add(Piece(2, 1, 2, "赵云"), 0, 3)
            g.add(Piece(3, 2, 1, "关羽"), 2, 1)
            g.add(Piece(4, 1, 2, "马超"), 2, 0)
            g.add(Piece(5, 1, 2, "黄忠"), 2, 3)
            g.add(Piece(6, 1, 1, "卒"), 3, 1)
            g.add(Piece(7, 1, 1, "卒"), 3, 2)
            g.add(Piece(8, 1, 1, "卒"), 4, 0)
            g.add(Piece(9, 1, 1, "卒"), 4, 3)
            return g
        }
    }

    /**
     * 一个棋子。
     *
     * @param w 宽（格），1 或 2
     * @param h 高（格），1 或 2
     * @param name 界面上不一定画字，但出题和调试时需要认得出是谁
     */
    class Piece(val id: Int, val w: Int, val h: Int, val name: String) {
        var r: Int = 0
            internal set
        var c: Int = 0
            internal set

        fun occupies(rr: Int, cc: Int): Boolean =
            rr >= r && rr < r + h && cc >= c && cc < c + w

        val area: Int get() = w * h
    }

    val pieces = ArrayList<Piece>()

    /** 走了多少步（每成功挪一格算一步）。 */
    var moves = 0
        private set

    private fun add(p: Piece, r: Int, c: Int) {
        p.r = r
        p.c = c
        pieces.add(p)
    }

    /** 给 [KlotskiLayouts] 的解析器用：按形状新建一个棋子并放到指定位置。 */
    fun addPublic(w: Int, h: Int, name: String, r: Int, c: Int) {
        val id = pieces.size
        add(Piece(id, w, h, name), r, c)
    }

    fun piece(id: Int): Piece? = pieces.firstOrNull { it.id == id }

    fun cao(): Piece? = piece(CAO)

    /** 某一格上站着哪个棋子；没有返回 null。 */
    fun at(r: Int, c: Int): Piece? = pieces.firstOrNull { it.occupies(r, c) }

    /**
     * 这一格是不是空着的。
     * 越界也算「不是空的」—— 调用方想判能不能挪进去，越界和占着都是不能。
     */
    fun isFree(r: Int, c: Int): Boolean {
        if (r !in 0 until ROWS || c !in 0 until COLS) return false
        return at(r, c) == null
    }

    /**
     * 把棋子挪一格。
     *
     * @return 真的动了才返回 true。**没动就返回 false**，
     *         界面据此决定要不要计步、要不要震动 —— 否则玩家往墙上推一百次，
     *         步数涨一百，成绩就废了。
     */
    fun move(id: Int, dr: Int, dc: Int): Boolean {
        val p = piece(id) ?: return false
        if (dr == 0 && dc == 0) return false
        val nr = p.r + dr
        val nc = p.c + dc
        // 整块都要在盘内
        if (nr < 0 || nc < 0 || nr + p.h > ROWS || nc + p.w > COLS) return false
        // 目标区域不能有别人（自己不算冲突：整块平移，重叠部分是它自己）
        for (rr in nr until nr + p.h) {
            for (cc in nc until nc + p.w) {
                val other = at(rr, cc)
                if (other != null && other.id != p.id) return false
            }
        }
        // 直接改坐标就够了：占用关系是 `at()` 实时算的（12 个棋子，
        // 遍历比维护索引快，而且不会有"索引和实物不同步"这种病）
        p.r = nr
        p.c = nc
        moves++
        return true
    }

    /** 曹操是否已经到出口。 */
    fun isSolved(): Boolean {
        val c = cao() ?: return false
        return c.r == EXIT_ROW && c.c == EXIT_COL
    }

    /** 某个棋子能不能往这个方向挪 —— 界面用它把不可挪的方向画暗一点。 */
    fun canMove(id: Int, dr: Int, dc: Int): Boolean {
        val p = piece(id) ?: return false
        val nr = p.r + dr
        val nc = p.c + dc
        if (nr < 0 || nc < 0 || nr + p.h > ROWS || nc + p.w > COLS) return false
        for (rr in nr until nr + p.h) {
            for (cc in nc until nc + p.w) {
                val other = at(rr, cc)
                if (other != null && other.id != p.id) return false
            }
        }
        return true
    }

    fun reset() {
        pieces.clear()
        val g = classic()
        pieces.addAll(g.pieces)
        moves = 0
    }

    /**
     * 存档。只存坐标和步数，**棋子形状名不存** ——
     * 形状由布局决定，读档时从当前布局重建棋子，再把坐标盖上去。
     * 存了名字就等于存了两份可能不一致的东西。
     *
     * 格式：`r,c;r,c;...|moves`，顺序与解析出的棋子一致。
     */
    fun serialize(): String {
        val sb = StringBuilder()
        pieces.joinTo(sb, ";") { "${it.r},${it.c}" }
        sb.append('|').append(moves)
        return sb.toString()
    }

    /**
     * 读档。**棋子数量或形状对不上就拒绝** —— 那说明存档是旧布局的，
     * 硬塞进去会得到一个叠着两个棋子的烂盘面。
     */
    fun deserialize(s: String): Boolean {
        val parts = s.split('|')
        if (parts.size != 2) return false
        val coords = if (parts[0].isEmpty()) emptyList() else parts[0].split(';')
        if (coords.size != pieces.size) return false
        val newMoves = parts[1].toIntOrNull() ?: return false
        if (newMoves < 0) return false

        val parsed = ArrayList<Pair<Int, Int>>(coords.size)
        for (t in coords) {
            val rc = t.split(',')
            if (rc.size != 2) return false
            val r = rc[0].toIntOrNull() ?: return false
            val c = rc[1].toIntOrNull() ?: return false
            parsed.add(r to c)
        }

        // 先校验整盘无重叠、无越界，**全部通过才改真身**
        val used = Array(ROWS) { BooleanArray(COLS) }
        for ((i, rc) in parsed.withIndex()) {
            val p = pieces[i]
            val (r, c) = rc
            if (r < 0 || c < 0 || r + p.h > ROWS || c + p.w > COLS) return false
            for (rr in r until r + p.h) for (cc in c until c + p.w) {
                if (used[rr][cc]) return false
                used[rr][cc] = true
            }
        }
        for ((i, rc) in parsed.withIndex()) {
            pieces[i].r = rc.first
            pieces[i].c = rc.second
        }
        moves = newMoves
        return true
    }

    /**
     * 盘面指纹，给「重复局面检测」或存档用。
     *
     * 按棋子顺序拼 **id:r:c** —— 不拼坐标只拼占用格子，
     * 因为 2×2 的棋子和 4 个 1×1 拼出的同样格子是不同局面。
     */
    fun signature(): String =
        pieces.sortedBy { it.id }.joinToString(",") { "${it.id}:${it.r}:${it.c}" }
}
