package com.qr2017.game

import android.content.Intent
import com.qr2017.game.klotski.KlotskiLayouts

/**
 * 游戏注册表。**加新游戏只改这里一处** ——
 * 首页、排行榜、清除记录都从这张表长出来，不会出现"首页有但排行榜没有"。
 */
object Games {

    const val ID_2048 = "2048"
    const val ID_MINES = "minesweeper"
    const val ID_SNAKE = "snake"
    const val ID_TETRIS = "tetris"
    const val ID_STAR = "starbattle"
    const val ID_KLOTSKI = "klotski"
    const val ID_MEMORY = "memory"
    const val ID_SUDOKU = "sudoku"
    const val ID_SOKOBAN = "sokoban"
    const val ID_LINK = "link"
    const val ID_PUZZLE15 = "puzzle15"
    const val ID_GOMOKU = "gomoku"
    const val ID_OTHELLO = "othello"
    const val ID_CONNECT4 = "connect4"
    const val ID_LIGHTS = "lightsout"
    const val ID_MAZE = "maze"
    const val ID_NONOGRAM = "nonogram"
    const val ID_JUNGLE = "jungle"
    const val ID_DRAUGHTS = "draughts"
    const val ID_XIANGQI = "xiangqi"

    /**
     * 一个独立榜单。
     *
     * 扫雷三档难度的用时没法放在一起比（初级 10 秒和高级 10 秒不是一回事），
     * 所以它有三份成绩，各排各的。其余游戏只有一份。
     *
     * @param key 存成绩用的后缀，空串表示"这个游戏就一份榜"。
     * @param label 界面上显示的名字。
     */
    class Board(val key: String, val label: String)

    /**
     * 分类。首页按分类分组显示，每组可折叠。
     *
     * 用枚举而不是字符串：写错名字编译器直接报错，
     * 而且能保证 [Order] 的排列和显示顺序一致。
     */
    enum class Cat(val label: String) {
        PUZZLE("动脑"),
        BOARD("对弈"),
        ACTION("手速"),
        CLASSIC("经典")
    }

    /**
     * @param unit       成绩单位。扫雷是"秒"，其余是"分"。
     * @param lowerIsBetter 扫雷用时越短越好，其余分数越高越好。
     * @param ready      没做完的显示灰、点了提示，且不进排行榜。
     * @param boards     榜单分组。默认一份，key 为空。
     */
    class Info(
        val id: String,
        val name: String,
        val desc: String,
        val emoji: String,
        val unit: String,
        val lowerIsBetter: Boolean,
        val ready: Boolean,
        val boards: List<Board> = listOf(Board("", "")),
        val cat: Cat = Cat.CLASSIC,
        val open: ((HomeActivity) -> Unit)? = null
    )

    /** 扫雷三档，顺序必须和 MinesweeperActivity 里的 levels 一致。 */
    val MINE_BOARDS = listOf(
        Board("0", "初级"),
        Board("1", "中级"),
        Board("2", "高级")
    )

    /** 星之战四档，顺序必须和 StarBattleActivity.SIZES / PER 一致。 */
    val STAR_BOARDS = listOf(
        Board("0", "6×6"),
        Board("1", "8×8"),
        Board("2", "10×10"),
        // 双星是独立玩法不是难度档：每行两颗，组合数从 n 涨到 C(n,2)²，
        // 推理方式完全不同，成绩当然要单独排
        Board("3", "8×8 双星")
    )

    /** 记忆翻牌四档，顺序必须和 MatchActivity 里的 levels 一致。 */
    val MEMORY_BOARDS = listOf(
        Board("0", "4×4"),
        Board("1", "4×6"),
        Board("2", "5×6"),
        Board("3", "6×6")
    )

    /** 数独三档，顺序必须和 SudokuActivity 里的 levels 一致。 */
    val SUDOKU_BOARDS = listOf(
        Board("0", "简单"),
        Board("1", "中等"),
        Board("2", "困难")
    )

    /** 连连看四档，用时越短越好。顺序必须和 LinkActivity 的 ROWS/COLS 一致。 */
    val LINK_BOARDS: List<Board> = listOf(
        Board("0", "简单 6×6"),
        Board("1", "中等 8×10"),
        Board("2", "较难 8×12"),
        Board("3", "困难 10×12")
    )

    /**
     * 推箱子 12 关，**每关一个榜** —— 第 1 关 10 步和第 12 关 19 步不是一回事。
     * key 用关卡下标，顺序必须和 SokobanLevels.ALL 一致。
     */
    val SOKOBAN_BOARDS: List<Board> = (0 until 12).map { Board("$it", "第 ${it + 1} 关") }

    /** 数字华容道三档盘面，顺序必须和 Puzzle15Activity.levels 一致。 */
    val PUZZLE15_BOARDS: List<Board> = listOf(
        Board("0", "3×3"),
        Board("1", "4×4"),
        Board("2", "5×5")
    )

    /**
     * 五子棋 / 黑白棋：**每个 AI 难度一个榜**。
     *
     * 简单档和困难档的"25 步取胜"完全不是一个含金量，
     * 混在一起排等于让简单档霸榜，那榜就没有意义了。
     */
    val AI_BOARDS: List<Board> = listOf(
        Board("0", "简单"),
        Board("1", "普通"),
        Board("2", "困难")
    )

    /** 关灯三档盘面，顺序必须和 LightsOutActivity.levels 一致。 */
    val LIGHTS_BOARDS: List<Board> = listOf(
        Board("0", "3×3"),
        Board("1", "4×4"),
        Board("2", "5×5")
    )

    /** 数织三档尺寸，顺序必须和 NonogramActivity.levels 一致。 */
    val NONOGRAM_BOARDS: List<Board> = listOf(
        Board("0", "5×5"),
        Board("1", "10×10"),
        Board("2", "15×15")
    )

    /** 迷宫三档尺寸，顺序必须和 MazeActivity.levels 一致。 */
    val MAZE_BOARDS: List<Board> = listOf(
        Board("0", "12×12"),
        Board("1", "18×18"),
        Board("2", "24×24")
    )

    /**
     * 华容道 12 种布局，**每种一个榜**。
     * 24 步的「初出茅庐」和 117 步的「横刀立马」放在一个榜里毫无意义。
     * 顺序必须和 KlotskiLayouts.ALL 一致。
     */
    val KLOTSKI_BOARDS: List<Board> =
        KlotskiLayouts.ALL.mapIndexed { i, l -> Board("$i", l.name) }

    val all: List<Info> = listOf(
        Info(ID_2048, "2048", "滑动合并，凑出 2048", "🔢", "分", false, true, cat = Cat.PUZZLE) { host ->
            host.startActivity(Intent(host, com.qr2017.game.game2048.GameActivity::class.java))
        },
        Info(ID_TETRIS, "俄罗斯方块", "消行得分，越往后越快", "🧱", "分", false, true, cat = Cat.ACTION) { host ->
            host.startActivity(Intent(host, com.qr2017.game.tetris.TetrisActivity::class.java))
        },
        Info(
            ID_MINES, "扫雷", "点开格子，避开地雷", "💣", "秒", true, true,
            cat = Cat.PUZZLE,
            boards = MINE_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.minesweeper.MinesweeperActivity::class.java))
        },
        Info(ID_SNAKE, "贪吃蛇", "越吃越长，别撞自己", "🐍", "分", false, true, cat = Cat.ACTION) { host ->
            host.startActivity(Intent(host, com.qr2017.game.snake.SnakeActivity::class.java))
        },
        Info(
            ID_STAR, "星之战", "每行每列每色各一颗星", "⭐", "秒", true, true,
            cat = Cat.ACTION,
            boards = STAR_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.star.StarBattleActivity::class.java))
        },
        Info(
            ID_SUDOKU, "数独", "每行每列每宫，1 到 9 各一次", "🔲", "秒", true, true,
            cat = Cat.PUZZLE,
            boards = SUDOKU_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.sudoku.SudokuActivity::class.java))
        },
        Info(
            ID_SOKOBAN, "推箱子", "把箱子推到目标点", "📦", "步", true, true,
            cat = Cat.PUZZLE,
            boards = SOKOBAN_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.sokoban.SokobanActivity::class.java))
        },
        Info(
            ID_LINK, "连连看", "找相同的牌，连线最多拐两个弯", "🔗", "秒", true, true,
            cat = Cat.PUZZLE,
            boards = LINK_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.link.LinkActivity::class.java))
        },
        Info(
            ID_KLOTSKI, "华容道", "挪开棋子，送曹操出关", "🀄", "步", true, true,
            cat = Cat.PUZZLE,
            boards = KLOTSKI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.klotski.KlotskiActivity::class.java))
        },
        Info(
            ID_MEMORY, "记忆翻牌", "翻两张，花色相同就消掉", "🃏", "步", true, true,
            cat = Cat.PUZZLE,
            boards = MEMORY_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.memory.MatchActivity::class.java))
        },
        Info(
            ID_PUZZLE15, "数字华容道", "滑动方块，按顺序排好", "🔢", "步", true, true,
            cat = Cat.PUZZLE,
            boards = PUZZLE15_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.puzzle15.Puzzle15Activity::class.java))
        },
        Info(
            ID_GOMOKU, "五子棋", "轮流落子，先连成五个", "⚫", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.gomoku.GomokuActivity::class.java))
        },
        Info(
            ID_OTHELLO, "黑白棋", "夹住的棋子会翻面", "⚪", "子", false, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.othello.OthelloActivity::class.java))
        },
        Info(
            ID_CONNECT4, "四子棋", "轮流落子，先连成四个", "🔴", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.connect4.Connect4Activity::class.java))
        },
        Info(
            ID_LIGHTS, "关灯", "点一盏，连着的四盏一起翻转", "💡", "步", true, true,
            cat = Cat.PUZZLE,
            boards = LIGHTS_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.lightsout.LightsOutActivity::class.java))
        },
        Info(
            ID_MAZE, "走迷宫", "找路走到出口", "🌀", "步", true, true,
            cat = Cat.ACTION,
            boards = MAZE_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.maze.MazeActivity::class.java))
        },
        Info(
            ID_NONOGRAM, "数织", "按行列线索涂格子", "🧩", "步", true, true,
            cat = Cat.PUZZLE,
            boards = NONOGRAM_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.nonogram.NonogramActivity::class.java))
        },
        Info(
            ID_JUNGLE, "斗兽棋", "鼠能吃象，进对方兽穴即胜", "🐯", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.jungle.JungleActivity::class.java))
        },
        Info(
            ID_DRAUGHTS, "西洋跳棋", "有子能吃就必须吃，吃光对手即胜", "⬤", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.draughts.DraughtsActivity::class.java))
        },
        Info(
            ID_XIANGQI, "中国象棋", "蹩马腿、塞象眼、困毙也算输", "將", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.xiangqi.XiangqiActivity::class.java))
        }
    )

    fun byId(id: String): Info? = all.firstOrNull { it.id == id }

    /** 只有做完的游戏才进排行榜，否则会出现一排空榜。 */
    val withRecords: List<Info> get() = all.filter { it.ready }

    /**
     * 成绩存储键。`扫雷/初级` 与 `扫雷` 是两份互不干扰的记录。
     *
     * 集中算这个键，是为了让"写"和"读"不可能拼出不同的字符串 ——
     * 拼错一处的表现是"成绩记了但排行榜看不到"，很难查。
     */
    fun key(id: String, board: Board): String =
        if (board.key.isEmpty()) id else "$id/${board.key}"

    /** 某游戏的所有存储键，「清除记录」要按这个清，漏一个就会残留。 */
    fun keysOf(info: Info): List<String> = info.boards.map { key(info.id, it) }
}
