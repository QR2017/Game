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
    const val ID_CHESS = "chess"
    const val ID_ARMY = "army"
    const val ID_BANQI = "banqi"
    const val ID_CONNECT6 = "connect6"
    const val ID_QUORIDOR = "quoridor"
    const val ID_SANTORINI = "santorini"
    const val ID_TICTACTOE = "tictactoe"
    const val ID_HEX = "hex"
    const val ID_AMAZONS = "amazons"
    const val ID_PENTAGO = "pentago"
    const val ID_BRIDGES = "bridges"
    const val ID_PEG = "pegsolitaire"
    const val ID_SLITHER = "slither"
    const val ID_SPIDER = "spider"
    const val ID_FREECELL = "freecell"
    const val ID_KLONDIKE = "klondike"
    const val ID_PYRAMID = "pyramid"
    const val ID_GOLF = "golf"
    const val ID_DOUBLE_KLONDIKE = "doubleklondike"
    const val ID_MANCALA = "mancala"
    const val ID_TANGRAM = "tangram"
    const val ID_TWENTYFOUR = "twentyfour"
    const val ID_BREAKOUT = "breakout"
    const val ID_AKARI = "akari"
    const val ID_SKYSCRAPER = "skyscraper"
    const val ID_FUTOSHIKI = "futoshiki"
    const val ID_GUESS = "guessnumber"
    const val ID_WHACK = "whackamole"
    const val ID_MEMORYSEQ = "memoryseq"
    const val ID_BATTLESHIP = "battleship"
    const val ID_KAKURO = "kakuro"
    const val ID_MORRIS = "morris"
    const val ID_DOTS = "dots"
    const val ID_GO = "go"
    const val ID_CHECKERS = "checkers"
    const val ID_PIPES = "pipes"
    const val ID_ATAXX = "ataxx"
    const val ID_JUMP = "jump"
    const val ID_SPACE = "space"
    const val ID_BLACKJACK = "blackjack"
    const val ID_MATCH3 = "match3"
    const val ID_LUDO = "ludo"

    /**
     * 局域网联机入口。
     *
     * 它不是一个游戏，是"另一种对手"。之所以也进 [all]：首页、搜索、
     * 分类都要能看见它，单独搞一套入口会跟"加游戏只改这里一处"的约定打架。
     * 代价是要为它做两处特殊处理，都收在下面：
     * - `ready = false` → 不进排行榜（联机局本来也不记成绩）；
     * - [withRecords] 会把它筛掉，所以不用担心空榜。
     */
    const val ID_LAN = "lan"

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

    /**
     * 四子棋的「盘面尺寸 × 难度」榜单。
     *
     * **不能直接复用 `AI_BOARDS`**：同一难度下 7×6 和 9×7 的步数完全不可比 ——
     * 7×6 先手几乎必胜且步数短，混在一个榜里等于让 7×6 永远霸榜。
     * 分组顺序是「尺寸优先、难度次之」，与 `Connect4Activity` 的
     * `sizes[boardIndex] / levelIndex` 一一对应（索引 = boardIndex * 3 + levelIndex）。
     */
    val CONNECT4_BOARDS: List<Board> = listOf(
        Board("7x6/0", "7×6 简单"), Board("7x6/1", "7×6 普通"), Board("7x6/2", "7×6 困难"),
        Board("8x7/0", "8×7 简单"), Board("8x7/1", "8×7 普通"), Board("8x7/2", "8×7 困难"),
        Board("9x7/0", "9×7 简单"), Board("9x7/1", "9×7 普通"), Board("9x7/2", "9×7 困难")
    )

    /** 迷你围棋三档盘面，顺序必须和 GoActivity 的 9 路/13 路/19 路一致。 */
    val GO_BOARDS: List<Board> = listOf(
        Board("9", "9 路"),
        Board("13", "13 路"),
        Board("19", "19 路")
    )

    /** 点格棋三档盘面，顺序必须和 DotsActivity.sizes 一致（双人用最后一档的尺寸，不占榜）。 */
    val DOTS_BOARDS: List<Board> = listOf(
        Board("3", "3×3"),
        Board("4", "4×4"),
        Board("5", "5×5")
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

    /** 数桥三档尺寸，顺序必须和 BridgesPuzzles.LEVELS 一致。 */
    val BRIDGE_BOARDS: List<Board> = listOf(
        Board("0", "7×7"),
        Board("1", "8×8"),
        Board("2", "9×9")
    )

    /** 独立钻石只有一局经典 33 孔，一份榜。 */
    val PEG_BOARDS: List<Board> = listOf(
        Board("", "经典 33 孔")
    )

    /** 数回三档盘面，顺序必须和 SlitherlinkPuzzles.levelNames 一致。 */
    val SLITHER_BOARDS: List<Board> = listOf(
        Board("0", "5×5"),
        Board("1", "7×7"),
        Board("2", "9×9")
    )

    /** 播棋三档 AI，与其余棋类共用 `AI_BOARDS`。 */

    /** 七巧板只有一档 —— 七块板拼一个正方形，没有难度可调。 */
    val TANGRAM_BOARDS: List<Board> = listOf(Board("", ""))

    /** 金字塔纸牌只有一档 —— 没有难度可选，牌是随机的。 */
    val PYRAMID_BOARDS: List<Board> = listOf(Board("", ""))

    /** 高尔夫纸牌只有一档。 */
    val GOLF_BOARDS: List<Board> = listOf(Board("", ""))

    /** 双牌接龙只有一档 —— 两副牌本身就是难度。 */
    val DOUBLE_KLONDIKE_BOARDS: List<Board> = listOf(Board("", ""))

    /** 蜘蛛纸牌两档花色。key 必须和 SpiderActivity 里的 `"s$suits"` 对齐。
     *
     * 四花色**不做**（实测 6 种求解算法 0 命中），故只摆两档。
     * 详见 `spider/SpiderSeeds.kt` 的 `forSuits` 注释。 */
    val SPIDER_BOARDS: List<Board> = listOf(
        Board("s1", "单花色"),
        Board("s2", "双花色")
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

    /**
     * 空当接龙 / 纸牌接龙：只有一个榜。
     *
     * 两游戏都只发**求解器验证过可解**的种子（见 `tools/card_seed_search.py`），
     * 所以没有「简单/困难」之分 —— 难度来自牌局本身，不由玩家选。
     */
    val FREECELL_BOARDS: List<Board> = listOf(Board("", ""))
    val KLONDIKE_BOARDS: List<Board> = listOf(Board("", ""))

    /** 24 点只有一个榜（连做多少题）。 */
    val TWENTYFOUR_BOARDS: List<Board> = listOf(Board("", ""))

    /** 打砖块只有一个榜（累计得分，跨关累计）。 */
    val BREAKOUT_BOARDS: List<Board> = listOf(Board("", ""))

    /** 跳一跳只有一个榜（单局最高分）。 */
    val JUMP_BOARDS: List<Board> = listOf(Board("", ""))

    /** 太空侵略者只有一个榜（累计得分，跨关累计）。 */
    val SPACE_BOARDS: List<Board> = listOf(Board("", ""))

    /** 21 点只有一个榜（留在桌上的筹码峰值）。 */
    val BLACKJACK_BOARDS: List<Board> = listOf(Board("", ""))

    /** 三消只有一个榜（无限模式累计分）。 */
    val MATCH3_BOARDS: List<Board> = listOf(Board("", ""))

    /** 摩天楼 / 不等式：三档边长，顺序必须和对应 Activity 的 levels 一致。 */
    val SKYSCRAPER_BOARDS: List<Board> = listOf(
        Board("0", "4×4"),
        Board("1", "5×5"),
        Board("2", "6×6")
    )
    val FUTOSHIKI_BOARDS: List<Board> = listOf(
        Board("0", "4×4"),
        Board("1", "5×5"),
        Board("2", "6×6")
    )

    /** 猜数字三档位数，顺序必须和 GuessNumberActivity.levels 一致。 */
    val GUESS_BOARDS: List<Board> = listOf(
        Board("0", "3 位"),
        Board("1", "4 位"),
        Board("2", "5 位")
    )

    /** 打地鼠三档，顺序必须和 WhackAMoleActivity.levels 一致。 */
    val WHACK_BOARDS: List<Board> = listOf(
        Board("0", "3×3"),
        Board("1", "4×4"),
        Board("2", "5×5")
    )

    /** 记忆序列两档，顺序必须和 MemorySequenceActivity.levels 一致。 */
    val MEMORYSEQ_BOARDS: List<Board> = listOf(
        Board("0", "4 块"),
        Board("1", "6 块")
    )

    /** 战舰三档边长，顺序必须和 BattleshipActivity.levels 一致。 */
    val BATTLESHIP_BOARDS: List<Board> = listOf(
        Board("0", "6×6"),
        Board("1", "8×8"),
        Board("2", "10×10")
    )

    /** 数谜三档边长，顺序必须和 KakuroActivity.levels 一致。 */
    val KAKURO_BOARDS: List<Board> = listOf(
        Board("0", "6×6"),
        Board("1", "8×8"),
        Board("2", "10×10")
    )

    /** 数方三档尺寸，顺序必须和 AkariActivity.sizes 一致。 */
    val AKARI_BOARDS: List<Board> = listOf(
        Board("0", "5×5"),
        Board("1", "7×7"),
        Board("2", "9×9")
    )

    /**
     * 某个游戏的玩法说明；没有就返回空表。
     *
     * 文案本体在 [com.qr2017.game.core.RuleBook]，不在这里 ——
     * 它占一千三百多行，夹在 57 个 `Info(...)` 中间会让"加一个游戏"变成在大段文案里找插入点。
     *
     * 这个转发留着是为了别处的调用点（[com.qr2017.game.core.Rules]、[HomeActivity]）
     * 不用改：它们关心的是"有没有说明"，不是"说明用什么结构存的"。
     */
    fun ruleBook(id: String): List<com.qr2017.game.core.RuleSection> =
        com.qr2017.game.core.RuleBook.of(id)

    /** 规则是否存在。入口按钮据此决定显不显示。 */
    fun hasRules(id: String): Boolean = ruleBook(id).isNotEmpty()

    /**
     * 扁平化成一行行文字。
     *
     * 给测试和"要一段纯文本"的场景用；界面渲染请用 [ruleBook]，那样才有分段标题。
     * 段标题也会出现在结果里，前面加 `【】`，这样纯文本读起来仍然分得清层次。
     */
    fun rulesOf(id: String): List<String> {
        val out = ArrayList<String>()
        for (s in ruleBook(id)) {
            out.add("【${s.title}】")
            out.addAll(s.lines)
        }
        return out
    }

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
            ID_CONNECT4, "四子棋", "三种盘面 × 三档 AI，先连成四个", "🔴", "步", true, true,
            cat = Cat.BOARD,
            boards = CONNECT4_BOARDS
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
        },
        Info(
            ID_CHESS, "国际象棋", "王车易位、吃过路兵、逼和是和棋", "♞", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.chess.ChessActivity::class.java))
        },
        Info(
            ID_ARMY, "陆战棋", "布阵藏子，夺旗即胜", "🎖️", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.army.ArmyActivity::class.java))
        },
        Info(
            ID_BANQI, "暗棋", "象棋扣着下，翻一张走一步", "🀄", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.banqi.BanqiActivity::class.java))
        },
        Info(
            ID_CONNECT6, "六子棋", "每回合落两子，先连成六个", "⬡", "子", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.connect6.Connect6Activity::class.java))
        },
        Info(
            ID_QUORIDOR, "步步围", "走棋或放墙，10 面墙先到对面", "🧱", "手", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.quoridor.QuoridorActivity::class.java))
        },
        Info(
            ID_SANTORINI, "圣托里尼", "棋盘上造楼，先登顶者胜", "🏛️", "回合", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.santorini.SantoriniActivity::class.java))
        },
        Info(
            ID_TICTACTOE, "井字棋", "三格连线，谁先连成谁赢", "⭕", "手", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.tictactoe.TicTacToeActivity::class.java))
        },
        Info(
            ID_HEX, "六角棋", "六边形棋盘，连通自己的两条边", "⬢", "手", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.hex.HexActivity::class.java))
        },
        Info(
            ID_AMAZONS, "亚马逊棋", "走一格再射一箭，先困死对手者胜", "🏹", "手", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.amazons.AmazonsActivity::class.java))
        },
        Info(
            ID_PENTAGO, "五格棋", "落一颗子再转一个象限，连成五个", "🔄", "回合", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.pentago.PentagoActivity::class.java))
        },
        Info(
            ID_BRIDGES, "数桥", "连桥让所有岛连成一片，数字=桥数", "🌉", "步", true, true,
            cat = Cat.PUZZLE,
            boards = BRIDGE_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.bridges.BridgesActivity::class.java))
        },
        Info(
            ID_PEG, "独立钻石", "跳子吃子，最后只剩一枚", "⚪", "秒", true, true,
            cat = Cat.PUZZLE,
            boards = PEG_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.solitaire.PegSolitaireActivity::class.java))
        },
        Info(
            ID_SLITHER, "数回", "沿格线画出一个闭环", "🔷", "秒", true, true,
            cat = Cat.PUZZLE,
            boards = SLITHER_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.slither.SlitherlinkActivity::class.java))
        },
        Info(
            ID_SPIDER, "蜘蛛纸牌", "搬同花串，收满 8 组 K 到 A", "🕷", "分", false, true,
            cat = Cat.CLASSIC,
            boards = SPIDER_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.spider.SpiderActivity::class.java))
        },
        Info(
            ID_FREECELL, "空当接龙", "四个空闲单元，搬牌凑满四堆", "🃏", "秒", true, true,
            cat = Cat.CLASSIC,
            boards = FREECELL_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.freecell.FreeCellActivity::class.java))
        },
        Info(
            ID_KLONDIKE, "纸牌接龙", "翻牌接龙，空列只收 K", "♠", "秒", true, true,
            cat = Cat.CLASSIC,
            boards = KLONDIKE_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.klondike.KlondikeActivity::class.java))
        },
        Info(
            ID_PYRAMID, "金字塔纸牌", "两张凑 13 就消，清空三角", "🔺", "秒", true, true,
            cat = Cat.CLASSIC,
            boards = PYRAMID_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.pyramid.PyramidActivity::class.java))
        },
        Info(
            ID_GOLF, "高尔夫纸牌", "只接点数相邻的牌，清空 7 列", "⛳", "秒", true, true,
            cat = Cat.CLASSIC,
            boards = GOLF_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.golf.GolfActivity::class.java))
        },
        Info(
            ID_DOUBLE_KLONDIKE, "双牌接龙", "两副牌 9 列，8 垛基础堆", "🂠", "秒", true, true,
            cat = Cat.CLASSIC,
            boards = DOUBLE_KLONDIKE_BOARDS
        ) { host ->
            host.startActivity(
                Intent(host, com.qr2017.game.doubleklondike.DoubleKlondikeActivity::class.java)
            )
        },
        Info(
            ID_MANCALA, "播棋", "抓一把撒一圈，撒到自己大坑再来一次", "🌰", "分", false, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.mancala.MancalaActivity::class.java))
        },
        Info(
            ID_TANGRAM, "七巧板", "七块板拼成一个正方形", "🔷", "秒", true, true,
            cat = Cat.PUZZLE,
            boards = TANGRAM_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.tangram.TangramActivity::class.java))
        },
        Info(
            ID_TWENTYFOUR, "24 点", "四张牌算 24，中间结果可以是分数", "🎯", "题", false, true,
            cat = Cat.PUZZLE,
            boards = TWENTYFOUR_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.twentyfour.TwentyFourActivity::class.java))
        },
        Info(
            ID_BREAKOUT, "打砖块", "接球打砖，每两关多一排", "🧨", "分", false, true,
            cat = Cat.ACTION,
            boards = BREAKOUT_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.breakout.BreakoutActivity::class.java))
        },
        Info(
            ID_AKARI, "数方", "放灯照亮全盘，灯不能互照", "💡", "秒", true, true,
            cat = Cat.PUZZLE,
            boards = AKARI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.akari.AkariActivity::class.java))
        },
        Info(
            ID_SKYSCRAPER, "摩天楼", "每行每列排 1..n，边上数字是能看见几栋", "🏙", "步", true, true,
            boards = SKYSCRAPER_BOARDS, cat = Cat.PUZZLE
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.skyscraper.SkyscraperActivity::class.java))
        },
        Info(
            ID_FUTOSHIKI, "不等式", "拉丁方，还要让格子间的大小关系成立", "⚖", "步", true, true,
            boards = FUTOSHIKI_BOARDS, cat = Cat.PUZZLE
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.futoshiki.FutoshikiActivity::class.java))
        },
        Info(
            ID_GUESS, "猜数字", "猜一个不重复的数，靠 A/B 缩小范围", "🎯", "次", true, true,
            boards = GUESS_BOARDS, cat = Cat.PUZZLE
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.guessnumber.GuessNumberActivity::class.java))
        },
        Info(
            ID_WHACK, "打地鼠", "地鼠冒头就点，限时内打中越多越好", "🔨", "只", false, true,
            boards = WHACK_BOARDS, cat = Cat.ACTION
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.whackamole.WhackAMoleActivity::class.java))
        },
        Info(
            ID_MEMORYSEQ, "记忆序列", "看它闪的顺序点回去，越往后越长", "🧠", "位", false, true,
            boards = MEMORYSEQ_BOARDS, cat = Cat.ACTION
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.memoryseq.MemorySequenceActivity::class.java))
        },
        Info(
            ID_BATTLESHIP, "战舰", "按行列数字摆出一支互不相邻的舰队", "🚢", "步", true, true,
            boards = BATTLESHIP_BOARDS, cat = Cat.PUZZLE
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.battleship.BattleshipActivity::class.java))
        },
        Info(
            ID_KAKURO, "数谜", "每段填不重复的 1..9，和要等于线索", "➕", "步", true, true,
            boards = KAKURO_BOARDS, cat = Cat.PUZZLE
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.kakuro.KakuroActivity::class.java))
        },
        Info(
            ID_MORRIS, "米字棋", "三子连线即吃子，先吃光对手胜", "⭕", "手", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.morris.MorrisActivity::class.java))
        },
        Info(
            ID_DOTS, "点格棋", "画线围格，围满一格就归你", "🔲", "线", true, true,
            cat = Cat.BOARD,
            boards = DOTS_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.dots.DotsActivity::class.java))
        },
        Info(
            ID_GO, "迷你围棋", "9 / 13 / 19 路，提子围地", "⚫", "提", false, true,
            cat = Cat.BOARD,
            boards = GO_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.go.GoActivity::class.java))
        },
        Info(
            ID_CHECKERS, "中国跳棋", "走一步或连跳，抢占对面三角", "✦", "步", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.checkers.CheckersActivity::class.java))
        },
        Info(
            ID_ATAXX, "同化棋", "落点周围的敌子全变你的，子多者胜", "🔵", "手", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.ataxx.AtaxxActivity::class.java))
        },
        Info(
            ID_PIPES, "接水管", "转动管道全部接通，关卡无限", "🚰", "关", false, true,
            cat = Cat.PUZZLE
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.pipes.PipesActivity::class.java))
        },
        Info(
            ID_JUMP, "跳一跳", "按住蓄力，松手跳到下一块", "🦘", "分", false, true,
            cat = Cat.ACTION
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.jump.JumpActivity::class.java))
        },
        Info(
            ID_SPACE, "太空侵略者", "打下所有敌机，别被压到底", "🛸", "分", false, true,
            cat = Cat.ACTION
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.space.SpaceActivity::class.java))
        },
        Info(
            ID_BLACKJACK, "21点", "点数接近 21，别超", "🃏", "筹", false, true,
            cat = Cat.CLASSIC
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.blackjack.BlackjackActivity::class.java))
        },
        Info(
            ID_MATCH3, "三消", "三个同色连一线就消", "💎", "分", false, true,
            cat = Cat.PUZZLE
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.match3.Match3Activity::class.java))
        },
        Info(
            ID_LUDO, "飞行棋", "四色跑道会跳会飞，四子到家先赢", "✈️", "次", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.ludo.LudoActivity::class.java))
        },
        Info(
            ID_LAN, "局域网对战", "同一个 Wi-Fi 里两人对弈 · 17 种棋", "📶", "", false, true,
            cat = Cat.BOARD
        ) { host ->
            // 0.2.18 起只有一个房间页：房间里的棋盘是可替换的，
            // 所以不用再先选游戏、也不用为每个游戏开一个 Activity。
            host.startActivity(Intent(host, com.qr2017.game.net.LanRoomActivity::class.java))
        }
    )

    fun byId(id: String): Info? = all.firstOrNull { it.id == id }

    /**
     * 只有做完的游戏才进排行榜，否则会出现一排空榜。
     *
     * [ID_LAN] 也排掉：它不是一个能刷分的游戏，是一个入口。
     */
    val withRecords: List<Info> get() = all.filter { it.ready && it.id != ID_LAN }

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
