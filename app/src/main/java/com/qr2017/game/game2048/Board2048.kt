package com.qr2017.game.game2048

import kotlin.random.Random

/** 方向。用枚举而不是 0/1/2/3，调用点写错就是编译错误。 */
enum class Dir { UP, DOWN, LEFT, RIGHT }

/**
 * 一个方块。
 *
 * `id` 是**身份**，不是位置 —— 动画靠它把「同一个方块」从旧格子滑到新格子。
 * 如果用行列当身份，合并时两块要同时出现在一个格子里，就对不上了。
 */
class Tile(val id: Int, var value: Int, var r: Int, var c: Int) {
    fun copyOf() = Tile(id, value, r, c)
}

/**
 * 一次移动里某个方块的位移，给动画用。
 *
 * `vanish = true` 表示它被合并吃掉了：滑到目标格后消失。
 * 这时 `toId` 是被合并进的那个方块，动画要把它的数字放大一下（"啪"的感觉）。
 */
data class Slide(
    val id: Int,
    val value: Int,
    val fromR: Int,
    val fromC: Int,
    val toR: Int,
    val toC: Int,
    val vanish: Boolean,
    val toId: Int = -1
)

data class MoveResult(
    val changed: Boolean,
    val gained: Int,
    val slides: List<Slide>,
    val spawned: Tile?,
    val over: Boolean,
    val won: Boolean
)

/** 存档快照。撤销和"退出即存"都靠它。 */
class Snapshot(
    val tiles: List<Tile>,
    val score: Int,
    val winAnnounced: Boolean,
    val nextId: Int
)

/**
 * 2048 的全部规则，**纯 Kotlin，不碰任何 Android 类**。
 *
 * 这样拆分不是为了好看：合并顺序错了、分数算重了、格子越界了，
 * 这些错误在手机上要滑几百次才可能碰上，而在这里可以一行断言直接钉死。
 */
class Board2048(
    val size: Int = 4,
    private val rng: Random = Random.Default,
    /**
     * 移动后是否生成新块。
     *
     * 生产环境永远是 true。测试里需要关掉 —— 否则每条断言都在跟
     * 一个随机冒出来的方块抢同一个格子，"左移之后第一行应该是 [2,4,0,0]"
     * 这类断言会随种子时红时绿，看起来像逻辑错了。
     */
    private val spawnOnMove: Boolean = true
) {

    companion object {
        const val WIN = 2048

        /** 新方块出 4 的概率。原版是 1/10，照抄。 */
        private const val P_FOUR = 0.1f

        /**
         * 用行列表造一个盘面，给测试用。0 表示空格。
         *
         * `spawnOnMove` 默认关：测试要断言的是"移动本身的结果"，
         * 不是"移动 + 随机新块"叠加后的结果。要测生成行为就单独开。
         */
        fun fromRows(
            rows: List<List<Int>>,
            rng: Random = Random(1),
            spawnOnMove: Boolean = false
        ): Board2048 {
            require(rows.size == rows[0].size) { "盘面必须是正方形" }
            val b = Board2048(rows.size, rng, spawnOnMove)
            for (r in rows.indices) {
                for (c in rows[r].indices) {
                    val v = rows[r][c]
                    if (v != 0) b.place(v, r, c)
                }
            }
            return b
        }
    }

    /** grid[r][c] = 方块 id，-1 表示空。 */
    private val grid = Array(size) { IntArray(size) { -1 } }
    private val tileMap = LinkedHashMap<Int, Tile>()
    private var nextId = 1

    var score = 0
        private set

    /** 已经弹过"你赢了"没有。只弹一次，之后继续玩不再打扰。 */
    var winAnnounced = false
        private set

    /** 当前盘面上所有方块，按 id 顺序（渲染顺序稳定，不会闪）。 */
    val tiles: List<Tile> get() = tileMap.values.toList()

    val emptyCount: Int get() = size * size - tileMap.size

    fun tileAt(r: Int, c: Int): Tile? {
        if (r !in 0 until size || c !in 0 until size) return null
        val id = grid[r][c]
        return if (id < 0) null else tileMap[id]
    }

    /** 直接放一块（测试、读档用）。返回放的方块。 */
    fun place(value: Int, r: Int, c: Int): Tile {
        val t = Tile(nextId++, value, r, c)
        grid[r][c] = t.id
        tileMap[t.id] = t
        return t
    }

    /**
     * 在随机空格生成一块。没有空格返回 null。
     *
     * 用 `rng` 而不是 `Random.Default`：测试要能给定种子，
     * 否则"生成了几个 4"这种断言永远只能写个范围。
     */
    fun spawn(): Tile? {
        if (emptyCount == 0) return null
        // 先数一遍再取第 k 个空格 —— 比"反复随机直到撞上空格"稳定，
        // 后者在盘面快满时会退化成几百次重试。
        val k = rng.nextInt(emptyCount)
        var seen = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (grid[r][c] >= 0) continue
                if (seen == k) {
                    val v = if (rng.nextFloat() < P_FOUR) 4 else 2
                    return place(v, r, c)
                }
                seen++
            }
        }
        return null
    }

    /**
     * 某一行的格子索引，**按移动方向排列**：
     * 第一个元素是最靠近目标边界的格子。
     *
     * 四个方向共用同一套「向头部压缩 + 相邻合并」的代码，
     * 少写三份几乎一样的逻辑，就少三处各自出错的机会。
     */
    private fun lineOf(dir: Dir, line: Int): IntArray {
        val seq = IntArray(size)
        when (dir) {
            Dir.LEFT -> for (c in 0 until size) seq[c] = line * size + c
            Dir.RIGHT -> for (c in 0 until size) seq[c] = line * size + (size - 1 - c)
            Dir.UP -> for (r in 0 until size) seq[r] = r * size + line
            Dir.DOWN -> for (r in 0 until size) seq[r] = (size - 1 - r) * size + line
        }
        return seq
    }

    private fun tileAtIdx(idx: Int): Tile? = tileMap[grid[idx / size][idx % size]]

    fun move(dir: Dir): MoveResult {
        val slides = ArrayList<Slide>()
        var gained = 0
        var moved = false
        var reachedWin = false

        for (line in 0 until size) {
            val idxs = lineOf(dir, line)
            var write = 0            // 下一个可以落子的位置（沿 idxs 的下标）
            var last: Tile? = null
            var lastMerged = false   // last 是不是这次移动里刚合并出来的

            for (src in idxs) {
                val t = tileAtIdx(src) ?: continue

                if (last != null && last.value == t.value && !lastMerged) {
                    // 合并。**每块每步只能合一次** —— 这就是 lastMerged 的用处：
                    // 没有它，[2,2,4] 会一路滚成 [8]，而不是正确的 [4,4]。
                    grid[t.r][t.c] = -1
                    tileMap.remove(t.id)
                    slides.add(
                        Slide(
                            t.id, t.value, t.r, t.c,
                            last.r, last.c, vanish = true, toId = last.id
                        )
                    )
                    last.value *= 2
                    lastMerged = true
                    gained += last.value
                    moved = true
                    if (last.value >= WIN && !winAnnounced) {
                        winAnnounced = true
                        reachedWin = true
                    }
                } else {
                    val dst = idxs[write]
                    if (dst != src) {
                        grid[t.r][t.c] = -1
                        t.r = dst / size
                        t.c = dst % size
                        grid[t.r][t.c] = t.id
                        slides.add(
                            Slide(
                                t.id, t.value,
                                src / size, src % size,
                                t.r, t.c, vanish = false
                            )
                        )
                        moved = true
                    }
                    last = t
                    lastMerged = false
                    write++
                }
            }
        }

        score += gained
        // 只有真的动了才生成新块。原地撞墙还冒一块出来，等于白送分。
        val spawned = if (moved && spawnOnMove) spawn() else null

        return MoveResult(
            changed = moved,
            gained = gained,
            slides = slides,
            spawned = spawned,
            over = !canMove(),
            won = reachedWin
        )
    }

    /**
     * 还能不能走。
     *
     * 有空格就一定能走；没空格时，只要**任意相邻两块相等**就能走。
     * 只查右邻和下邻即可覆盖全部相邻对，不用查四遍。
     */
    fun canMove(): Boolean {
        if (emptyCount > 0) return true
        for (r in 0 until size) {
            for (c in 0 until size) {
                val v = tileMap[grid[r][c]]?.value ?: continue
                if (c + 1 < size && tileMap[grid[r][c + 1]]?.value == v) return true
                if (r + 1 < size && tileMap[grid[r + 1][c]]?.value == v) return true
            }
        }
        return false
    }

    fun snapshot(): Snapshot =
        Snapshot(tiles.map { it.copyOf() }, score, winAnnounced, nextId)

    fun restore(s: Snapshot) {
        for (r in 0 until size) for (c in 0 until size) grid[r][c] = -1
        tileMap.clear()
        for (t in s.tiles) {
            grid[t.r][t.c] = t.id
            tileMap[t.id] = t.copyOf()
        }
        score = s.score
        winAnnounced = s.winAnnounced
        nextId = s.nextId
    }

    /**
     * 存档编码。**不用 JSON**：这里只有一层固定结构，
     * 手写往返比引一个解析库更少出错，也更容易写断言。
     *
     * 格式：`score|winAnnounced|nextId|id:value:r:c;...`
     */
    fun serialize(): String {
        val head = "$score|${if (winAnnounced) 1 else 0}|$nextId"
        val body = tiles.joinToString(";") { "${it.id}:${it.value}:${it.r}:${it.c}" }
        return "$head|$body"
    }

    /** 读档。**任何一处不合法就返回 false 并保持原盘面**，不要让半个坏存档进来。 */
    fun deserialize(s: String): Boolean {
        val parts = s.split("|")
        if (parts.size < 4) return false
        val newScore = parts[0].toIntOrNull() ?: return false
        val newWin = parts[1] == "1"
        val newNext = parts[2].toIntOrNull() ?: return false

        val parsed = ArrayList<Tile>()
        val body = parts[3]
        if (body.isNotEmpty()) {
            for (chunk in body.split(";")) {
                val f = chunk.split(":")
                if (f.size != 4) return false
                val id = f[0].toIntOrNull() ?: return false
                val value = f[1].toIntOrNull() ?: return false
                val r = f[2].toIntOrNull() ?: return false
                val c = f[3].toIntOrNull() ?: return false
                if (r !in 0 until size || c !in 0 until size) return false
                if (value <= 0) return false
                parsed.add(Tile(id, value, r, c))
            }
        }
        // 先在临时矩阵里校验完，再改真盘面。
        // 边放边判断会留下半个坏存档：两块抢同一格时，第一块已经进去了，
        // 返回 false 却把用户的盘面污染成一半 —— 读档失败必须等于什么都没发生。
        val occupied = HashSet<Int>()
        for (t in parsed) {
            if (!occupied.add(t.r * size + t.c)) return false   // 两块叠在同一个格子
        }
        for (r in 0 until size) for (c in 0 until size) grid[r][c] = -1
        tileMap.clear()
        for (t in parsed) {
            grid[t.r][t.c] = t.id
            tileMap[t.id] = t
        }
        score = newScore
        winAnnounced = newWin
        nextId = newNext
        return true
    }

    /** 当前盘面的值矩阵，给测试断言用（0 = 空）。 */
    fun toRows(): List<List<Int>> = (0 until size).map { r ->
        (0 until size).map { c -> tileMap[grid[r][c]]?.value ?: 0 }
    }
}
