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
    const val ID_CONNECT6 = "connect6"
    const val ID_QUORIDOR = "quoridor"
    const val ID_SANTORINI = "santorini"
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

    /** 迷你围棋两档盘面，顺序必须和 GoActivity 的 9 路/13 路一致。 */
    val GO_BOARDS: List<Board> = listOf(
        Board("9", "9 路"),
        Board("13", "13 路")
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
     * 每个游戏的玩法说明。**没有规则的游戏不在这张表里。**
     *
     * 为什么单独放一张表而不是塞进 [Info]：
     * `Info(...)` 已经有 11 个参数，再加一个 `rules` 得给 20 处调用点逐个人工布线，
     * 漏一个就是"这个游戏点不出说明"。集中成 map 之后，
     * 加新游戏时在这里补一段就行，`Rules.has()` 查得到才有入口。
     *
     * 写文案的原则：**只写玩家推不出来的**。
     * "点格子打开"这种一眼就懂的不写，把位置留给
     * "困毙也算输""吃子是强制的""只有鼠能下水"这种反直觉的。
     */
    private val RULES: Map<String, List<String>> = mapOf(
        ID_2048 to listOf(
            "上下左右滑动，同数字的两块撞在一起就合并",
            "每滑一次都会多出一块 2 或 4",
            "凑出 2048 就赢，但赢了还能继续往上堆",
            "格子填满且没法合并就结束"
        ),
        ID_TETRIS to listOf(
            "方块落下，横着填满一行就消掉",
            "每消一行分数越高，速度也越快",
            "方块堆到顶就结束",
            "点屏幕左半边转方向，右半边下落 —— 左转右落"
        ),
        ID_MINES to listOf(
            "点开格子，数字表示它周围八格里有几颗雷",
            "长按格子插旗，标记你认为是雷的地方",
            "第一次点的那格一定不是雷，周围一圈也不是",
            "踩到雷就结束；把除雷以外的格子全开完就赢"
        ),
        ID_SNAKE to listOf(
            "吃到食物就长一节，分数加一",
            "撞到墙或自己的身体就结束 —— 墙不会穿过去",
            "转向最多积攒两下，连点三下不会攒成一堆拐弯"
        ),
        ID_STAR to listOf(
            "每行、每列、每个色块区域内，**星的数目恰好相同**",
            "单星是每处一颗；双星是每处两颗",
            "**两颗星不能挨着**，斜角挨着也不行",
            "点一下放星，再点一下打叉，第三下清空",
            "摆满且全部满足就是解开，用时越短越好"
        ),
        ID_SUDOKU to listOf(
            "每行、每列、每个 3×3 宫里，1 到 9 各出现一次",
            "题目给的数字不能改",
            "填错不会立刻报错，所以别指望试错 —— 要自己推",
            "全部填完且合法就赢，用时越短越好"
        ),
        ID_SOKOBAN to listOf(
            "推着箱子走，把**每个**箱子都推到目标点上",
            "你只能推，不能拉 —— 箱子推进墙角就再也出不来",
            "推错一步可以撤销，不用整关重来",
            "全部 12 关都验证过有解，最少步数记录在榜上"
        ),
        ID_LINK to listOf(
            "点两张**图案相同**的牌，能把它们连起来就消掉",
            "连线最多拐两个弯，而且中间不能穿过其他牌",
            "棋盘边缘的外圈算通路，可以绕出去再绕回来",
            "没有可消的牌时会自动重排"
        ),
        ID_KLOTSKI to listOf(
            "挪动棋子，把**曹操（最大的那块 2×2）**从底部中间送出去",
            "棋子只能上下左右滑动到空位，不能跳、不能转",
            "12 种布局各不相同，每种单独排名",
            "步数越少越好"
        ),
        ID_MEMORY to listOf(
            "一次翻两张，图案相同就留在场上",
            "不同就翻回去，位置要记住",
            "把全部牌配对完就赢",
            "成绩按**步数**算（翻两张算一步），不按时间 —— 翻牌是记忆游戏，计时只会逼人乱点"
        ),
        ID_PUZZLE15 to listOf(
            "滑动数字块，最后排成 1、2、3… 按行顺序，空格留在最后一格",
            "打乱是从**已解状态**倒着走出来的，所以每一局都保证可解",
            "步数越少越好",
            "3×3、4×4、5×5 三档各自排名"
        ),
        ID_GOMOKU to listOf(
            "黑先白后，轮流落子",
            "横、竖、斜任一方向先连成**五个**就赢",
            "**不设禁手** —— 三三、四四、长连都算赢",
            "和 AI 下时你执黑先行；「双人」档两个人轮流点同一块屏，不计成绩"
        ),
        ID_LAN to listOf(
            "两台手机连**同一个 Wi-Fi**，一台开房间、一台加入",
            "可玩 **17 种**：五子棋、六子棋、黑白棋、四子棋、同化棋、斗兽棋",
            "还有：西洋跳棋、中国象棋、国际象棋、迷你围棋、米字棋、点格棋",
            "以及：播棋、中国跳棋、步步围、圣托里尼、陆战棋",
            "开房时随便选一个，**走第一步之前还能换**（只能房主换）",
            "点「加入房间」能看到自动搜到的房间，搜不到就手动输对方 IP",
            "不记成绩；**访客网络（AP 隔离）连不通**，换主网络或用热点"
        ),
        ID_OTHELLO to listOf(
            "黑先白后。落子必须**夹住**对方的棋子，被夹住的全部翻成你的颜色",
            "八个方向都算，一次可以翻好几条线上的子",
            "没地方能夹就只能跳过，两边都不能下才结束",
            "终局数子，**多者胜**；一样多是和棋",
            "「双人」档不计成绩"
        ),
        ID_CONNECT4 to listOf(
            "红先黄后，选一列丢下棋子，棋子会落到那一列最底下",
            "横、竖、斜任一方向先连成**四个**就赢",
            "一列填满了就不能再选",
            "「双人」档不计成绩"
        ),
        ID_LIGHTS to listOf(
            "点一盏灯，它**自己和上下左右四盏**会一起翻转（亮变灭、灭变亮）",
            "目标是把所有灯都点亮",
            "每一局都是从「全灭」倒着点出来的，所以一定有解",
            "步数越少越好，3×3、4×4、5×5 三档各自排名"
        ),
        ID_MAZE to listOf(
            "从左上角走到右下角",
            "手指划动或点方向走，撞墙走不动",
            "迷宫是生成树，任意两格之间**恰好一条路** —— 不会绕圈，也不会走不通",
            "步数越少越好"
        ),
        ID_NONOGRAM to listOf(
            "每行每列左边的数字，表示那一行/列里**连续黑格的长度**",
            "比如「3 1」表示先三个连着的黑格，至少空一格，再一个黑格",
            "点一下涂黑，再点打叉（打叉只是草稿，不算数）",
            "判定看的是**每行每列的线索是否被满足**，不是跟答案逐格比对",
            "用过提示的这一局不进榜"
        ),
        ID_JUNGLE to listOf(
            "7×9 棋盘，双方各八颗：鼠、猫、狗、狼、豹、虎、狮、象，战力 1 到 8",
            "**大的吃小的**，同级相遇可以互吃",
            "**鼠能吃象，但象不能吃鼠** —— 这是唯一的例外",
            "**只有鼠能下水**，水里的子和岸上的子互不相吃",
            "站进**对方的陷阱**，战力归零，随便什么都能吃它",
            "**虎和狮能跳河**，但河里只要有鼠就跳不过去",
            "**杀进对方兽穴就赢**（不能进自己的）",
            "「双人」档不计成绩"
        ),
        ID_DRAUGHTS to listOf(
            "8×8 棋盘，只用深色格，双方各 12 颗",
            "兵只能斜着往前走；走到对方底线**升王**，之后前后都能走",
            "**有子能吃就必须吃** —— 不能放着不吃去走别的",
            "跳一次后如果同一颗子还能再跳，**必须继续跳完**",
            "升王后本回合立即结束，不能升完王再往回连跳",
            "吃光对手或把对手困死就赢；「双人」档不计成绩"
        ),
        ID_CHESS to listOf(
            "8×8 棋盘，白先黑后。你执白，先行",
            "**兵**只能向前，从没动过的兵可以走两格；吃子是斜前方",
            "**兵到底线必须升变**，默认变成后（变后几乎总是最强）",
            "**马**走日字可以跳过其他子；**象**只走斜线",
            "**车**走直线任意距离；**后**直线斜线都行；**王**只走一格",
            "**王车易位**：王横走两格、车跳到另一边。王被将军或经过被攻击的格子时不能易位",
            "**吃过路兵**：对方兵刚走两格停在你旁边时，可以立刻斜吃它（只有那一步有效）",
            "**将死对手即胜**；轮到你却无子可走但**没被将军**时是和棋，不是输",
            "「双人」档不计成绩"
        ),
        ID_ARMY to listOf(
            "12×5 棋盘，每方 25 子，兵种从司令到工兵共十级",
            "开局先**布阵**：25 颗子摆进己方半场，行营（画 X）不能布子",
            "**军旗必须进大本营**（画方框）；**地雷不能放最前线那一排**",
            "大本营里的子出不来，但对手**能进去夺旗**",
            "**大子吃小子**，同级同归于尽；**炸弹**撞谁都同归于尽（含地雷）",
            "**地雷只有工兵能挖**，其他子碰雷同归；**地雷和军旗都不能动**",
            "**铁路**上可直线走任意格，路径不能有子；**行营**里的子不能被打，且能斜走一步",
            "对方的子**看不见身份**，只有交过手活下来的那颗才翻明",
            "**夺下对方军旗即胜**；「双人」档不计成绩"
        ),
        ID_CONNECT6 to listOf(
            "19×19 棋盘，黑先。**黑只下 1 子，之后每回合各下 2 子**",
            "横、竖、斜任一方向先连成**六个**就赢",
            "不设禁手 —— 先手优势靠「一子换两子」压平了，规则比五子棋干净",
            "一次落两颗时可以分两次点，**落满两颗才换手**",
            "落满全盘还没连成六个就是和棋",
            "「双人」档不计成绩"
        ),
        ID_QUORIDOR to listOf(
            "9×9 棋盘，你从自己这边正中出发，先走到**对面底线**就赢",
            "每回合二选一：走一步棋，或者**放一面墙**",
            "墙长两格，横竖都行；**放墙不能把任何一方彻底封死**",
            "每人只有 **10 面墙**，用完就只能走棋",
            "对面那颗子挡路时可以**跳过它**；跳不过去时可以**斜走**",
            "**点自己的棋子看落点，点格子之间的线放墙**",
            "「双人」档不计成绩；可选先手或后手"
        ),
        ID_SANTORINI to listOf(
            "5×5 棋盘，双方各**两名工人**，每回合走一个",
            "一回合两段：**先走**到相邻格，再从新位置**造一层楼**",
            "走得上去的高度最多比现在**高一层**，斜着走也行",
            "楼能造到**第 4 层叫穹顶**，封顶后谁也不能再站上去",
            "**谁先站上第 3 层谁就赢**，这一手不用再造楼",
            "轮到你却两个工人都动不了，就输；「双人」档不计成绩"
        ),
        ID_XIANGQI to listOf(
            "9 列 10 行，棋子走在**交叉点**上。你执红，先行",
            "**帅/将**只能在九宫内直走；**仕/士**只能斜走，也出不了九宫",
            "**相/象**走田字但不能过河，且**塞象眼**（中间有子）走不了",
            "**马**走日字，但**蹩马腿**（直着那格有子）走不了",
            "**车**直线任意距离；**炮**走法同车，但**吃子必须隔且只隔一个子**",
            "**兵/卒**只能向前，**过河后可以横走**，永不后退",
            "**两帅不能照面**（同列且中间无子）—— 走出这种棋是非法的",
            "**被将死、或者轮到你却无子可走（困毙），都算输** —— 没有逼和",
            "点自己的子选中，再点落点；选中后会画出所有能走的位置",
            "「双人」档不计成绩"
        ),
        ID_BRIDGES to listOf(
            "岛上的数字 = 这个岛总共要连多少座桥",
            "桥只能横着或竖着直连，中间不能隔着别的岛",
            "两个岛之间最多连 **2 座**桥；双桥画成两条平行线",
            "所有岛必须**连成一片** —— 分成两堆就算没完成",
            "点一个岛再点另一个：连 1 座 → 2 座 → 取消，反复点同一对就行"
        ),
        ID_PEG to listOf(
            "开局只有正中心是空的，其余 32 个孔都有子",
            "一枚子跳过**相邻**的一枚落到空孔，被跳过的那枚被吃掉",
            "只能上下左右跳，**不能斜着跳**，所以每次正好隔两格",
            "一局从 32 枚吃到 1 枚，必然是 31 步 —— 成绩比的是用时",
            "最后一枚停在**正中心**叫「完美」，会单独提示你"
        ),
        ID_SPIDER to listOf(
            "目标：把 8 组同花 K→A 的整串都收走",
            "只能整段搬走**同花且连续**的一串牌，落到空列或大 1 点的牌上",
            "点一列就自动选中能搬的最长一串，再点目标列搬过去",
            "一列明牌搬空后，下面扣着的牌自动翻开",
            "凑齐同花 K 到 A 会自动收走，不用手动点",
            "「发牌」给每列各补一张，但**有空列时不能发**",
            "记分：起手 500，每走一步 -1，每收一串 +100 —— 越高越好"
        ),
        ID_SLITHER to listOf(
            "沿格线画一条**闭合的单环**，且只能有一个环",
            "格子里的数字 = 它周围四条边里有几条在环上",
            "每个格点上，经过的线要么 0 条、要么 2 条 —— 不能有断头或三岔",
            "点格线：空白 → 画线 → 打叉 → 空白，三态循环",
            "长按格线直接打叉，用来标记「这条肯定不是」",
            "数字变红说明这一格已经不可能满足了"
        ),
        ID_FREECELL to listOf(
            "目标：把 52 张牌按花色从 A 收到 K，四堆都收满",
            "左上四个**空闲单元**，每格只放一张牌，随时能取回",
            "每列最下面那张才是「顶牌」，只能整段搬走**降序 + 红黑交替**的连续串",
            "一次能搬几张受空闲单元和空列数量限制 —— 不够就先腾地方",
            "空列可以放任何牌（不像接龙只收 K）",
            "点一列选中能搬的最长一串，再点目标列搬过去",
            "自动收牌（A 和接得上的顺子）不计步数，成绩只比用时"
        ),
        ID_KLONDIKE to listOf(
            "目标：把 52 张牌按花色从 A 收到 K",
            "7 列，第一列 1 张、第七列 7 张，**只有最上面一张明牌**",
            "点左上牌堆翻 1 张到废牌堆；牌堆翻完了可以把废牌堆整体倒回去重来，**次数不限**",
            "列之间只能搬**降序 + 红黑交替**的整段",
            "**空列只收 K**（或以 K 开头的整段）—— 这是和空当接龙最大的区别",
            "明牌搬空后，下面扣着的牌自动翻开",
            "自动收牌不计步数，成绩只比用时"
        ),
        ID_PYRAMID to listOf(
            "28 张牌摆成 7 行三角，第 7 行 7 张",
            "**两张牌点数相加等于 13 就能一起消掉**，K 单独消",
            "被下面两张牌压住的那张搬不动 —— 先把下面清掉",
            "点两张牌配对；点牌堆翻牌，牌堆空了可以把废牌堆倒回来，次数不限",
            "清空台面 28 张就通关，牌堆剩几张没关系"
        ),
        ID_GOLF to listOf(
            "7 列各 5 张，只有最上面一张明牌，其余 17 张做牌堆",
            "**只能接点数相邻的牌**：A 接 2、2 接 3……Q 接 K、K 接 A",
            "不分颜色也不分花色，只看点数",
            "废牌堆顶的牌可以接着往列上放，列顶的牌也能搬到别的列",
            "把 7 列全部清空就通关；牌堆翻完还能走就继续，走不动就结束"
        ),
        ID_DOUBLE_KLONDIKE to listOf(
            "**两副牌 104 张**，9 列（第一列 1 张、第九列 9 张），只有顶上明牌",
            "基础堆 **8 垛**：每种花色两垛，各从 A 收到 K",
            "列之间只能搬**降序 + 红黑交替**的整段",
            "**空列只收 K**",
            "点牌堆翻 1 张；牌堆空了可以把废牌堆整体倒回去，次数不限",
            "牌多一倍而空位只多两列 —— 腾挪空间比单副小得多，这是难点所在"
        ),
        ID_MANCALA to listOf(
            "14 个坑：下排 6 个是你的，上排 6 个是对手的，两端大坑各装自己的收成",
            "**抓一个自己的坑，逆时针一坑撒一颗**，撒的时候跳过对手的大坑",
            "最后一颗落在**自己大坑** → 立刻再来一次，可以连着走好几手",
            "最后一颗落进**自己的空坑**，就把正对面坑里的子全抢进自己大坑",
            "一方 6 个坑全空了就结束，剩下的小坑各自归大坑，大坑多的赢"
        ),
        ID_TANGRAM to listOf(
            "七块板：两个大三角、一个中三角、两个小三角、一个正方形、一个平行四边形",
            "目标是把七块**不重叠地拼成一个正方形**，背景的方框就是它",
            "点一块选中，然后**拖动**；按钮「转 90°」「翻转」只作用于选中的那块",
            "**拼对位置的块会打勾并锁定**，碰不歪了",
            "平行四边形有手感 —— 转是转不出镜像的，两块看着一样时试试「翻转」",
            "七块都打勾就通关，成绩记用时"
        ),
        ID_TWENTYFOUR to listOf(
            "四张牌，用加减乘除算出 24，每张牌恰好用一次",
            "点一张牌 → 点运算符 → 点另一张牌，两张并成一张结果",
            "**中间结果可以是分数** —— `4 ÷ (1 − 5÷6)` 这类解法是合法的",
            "结果不是 24 不会罚你，自己看着换一题就行",
            "成绩记「连做对多少题」，越多越好，不限时间"
        ),
        ID_BREAKOUT to listOf(
            "左右拖动挡板接球，把砖全打光就进下一关",
            "点屏幕发球；球掉了扣一条命，三条命用完结束",
            "**打在挡板边缘角度更斜**，打在正中间就直着弹回 —— 靠这个控制球路",
            "每两关多一排砖，最多 9 排；第 3 关起中间几排要打两下",
            "关卡是按公式生成的，**永远有下一关**",
            "成绩记累计得分，跨关累加，越高越好"
        ),
        ID_AKARI to listOf(
            "在白格上放灯，**把所有白格都照亮**就过关",
            "一盏灯向上下左右照，遇到黑格或边界就停",
            "**两盏灯不能互相照到** —— 同一行或同一列、中间没黑格挡住就不行",
            "黑格上的数字 = 它上下左右**紧邻**的灯数量，必须精确相等",
            "点白格放灯，再点撤掉；数字对不上时黑格会描红边",
            "每局现生成，多解也算对 —— 只要满足规则就是解开了"
        ),
        ID_SKYSCRAPER to listOf(
            "每行每列把 1..n 各填一次，不许重复",
            "盘外四周的数字 = 从那个方向看过去**能看见几栋楼**",
            "矮楼被高楼挡住，只有比前面所有楼都高的才看得见",
            "点一格从小到大循环，点回 0 就是清空",
            "同行同列有重复会描红边；整行整列填满才判线索",
            "每局现生成，多解也算对 —— 满足规则就是解开了"
        ),
        ID_FUTOSHIKI to listOf(
            "每行每列把 1..n 各填一次，不许重复",
            "格子之间的 `<` `>` 表示这两格的大小关系，必须成立",
            "不等号只在两格**都填了**之后才判，空着不算错",
            "点一格从小到大循环，点回 0 就是清空",
            "填错的格子描红边，违反的不等号变红",
            "每局现生成，多解也算对"
        ),
        ID_GUESS to listOf(
            "电脑出一个各位数字都不重复的数，你猜它是什么",
            "每次猜完会回答 **A** 和 **B** 两个数",
            "**A** = 数字对、位置也对；**B** = 数字对但位置不对",
            "例：谜底 1234，猜 1324 → 2A2B",
            "首位不能是 0，各位不能重复，否则先提示你改",
            "成绩记猜中用了多少次，越少越好"
        ),
        ID_WHACK to listOf(
            "地鼠冒头就点它，点中一只得一分",
            "一局限时内打中越多越好",
            "**点空地算漏**，但不扣分，只是记下来给你看",
            "分数越高冒头越勤、停留时间越短",
            "同一时刻最多三只同时冒头",
            "成绩只记打中数，漏点次数不进榜"
        ),
        ID_MEMORYSEQ to listOf(
            "看踏板闪过的顺序，然后照着顺序点回去",
            "点对一整轮就过关，下一轮序列多一位",
            "**点错就结束**，成绩是撑到的最长序列长度",
            "序列越长闪得越快，但有下限，不会快到看不清",
            "4 块和 6 块两档，各排各的榜"
        ),
        ID_BATTLESHIP to listOf(
            "四周数字＝这一行/列里一共有几格是船",
            "点格子标记船，再点一下取消",
            "船必须是一条直的连续格子，横竖都行",
            "**船与船不能挨着**，斜角也不行",
            "要摆的船型写在棋盘下方，例如 3 格 + 2 格",
            "行列数字对上、船型也对上，才算过关",
            "步数越少越好，点错再取消也算步数"
        ),
        ID_KAKURO to listOf(
            "黑格右上角的数字＝右边这一段横格之和",
            "黑格左下角的数字＝下边这一段竖格之和",
            "每段只能填 1..9，**段内不许重复**",
            "点一格从小到大循环，点回空就是清空",
            "某段和超过目标会标红；重复的数字也会标红",
            "所有格子填满且每段都符合，才算过关"
        ),
        ID_MORRIS to listOf(
            "24 个点，**摆子 → 走子 → 飞子** 三个阶段",
            "双方各 9 颗，先轮流摆完",
            "三颗己方子连成一线即可吃掉对方一子",
            "**不能吃对方已成三的子**，除非对方全部子都在三连里",
            "子被吃到只剩 2 颗，或走子阶段无路可走，就输",
            "只剩 3 颗时可以飞到任意空点",
            "「双人」档不计成绩；可选先手或后手"
        ),
        ID_DOTS to listOf(
            "轮流在两个相邻点之间画一条线",
            "围满一格的四条边，这格就归你，而且**继续画**",
            "围满后必继续，可以连锁吃掉好几格",
            "线画完后格多者胜，一样多是和棋",
            "棋盘尺寸 3×3 / 4×4 / 5×5 三档各自排名",
            "「双人」档不计成绩；可选先手或后手"
        ),
        ID_GO to listOf(
            "落子在交叉点上，先围住对方的子就把它提走",
            "一块子四周的空点就是它的「气」，气被填满就被提",
            "不能自杀（下完自己没气又没提子）",
            "打劫：刚被提的那一点不能立刻提回来",
            "双方连续虚手即终局，数子法计分，白棋贴目",
            "9 路入门、13 路进阶，两档各自排名",
            "「双人」档不计成绩；可选执黑先手或执白后手"
        ),
        ID_CHECKERS to listOf(
            "把自己 10 颗子全部移到对面的三角区就赢",
            "每次可以移一步到相邻空洞",
            "也可以跳过紧邻的一颗子（敌我均可）落到后面的空洞",
            "可以连跳，一次行动走多远都行",
            "跳棋不吃子，被跳过的子留在原地",
            "三档 AI +「双人」同屏；可选先手或后手"
        ),
        ID_PIPES to listOf(
            "点一下把这段管道顺时针转 90°",
            "**每段管道的开口都必须对着邻居的开口**，不许对着墙",
            "全部接通就过关，自动进下一关",
            "关卡越往后盘面越大（4×4 起，最多 8×8），分叉也越多",
            "**关卡是程序生成的，没有尽头**，不会打完就没了",
            "成绩记「连续过了多少关」，退出再进会接着上次那关",
            "卡住了可以点「换一局」，同一关换一道新题"
        ),
        ID_ATAXX to listOf(
            "开局棋盘正中对角两颗子，红方先走",
            "轮到你时选一颗自己的子：走到相邻空格，或**跳两格**（中间是什么都行）",
            "**落点周围 8 格的敌子，全部变成你的子**",
            "不是把子拿掉，是把它染成自己的颜色 —— 盘上子数几乎不变",
            "一方无子可走（被吃光或全被堵死）就结束，子多者胜",
            "三档 AI +「双人」同屏；可选先手或后手",
            "「双人」档不计成绩"
        ),
        ID_JUMP to listOf(
            "按住屏幕蓄力，松手就跳到下一块平台",
            "**按得越久跳得越远**，蓄力条在头顶，看条定力度",
            "落在平台正中间是「完美」，得 2 分；其他位置得 1 分",
            "跳空掉下去就结束，成绩记单局最高分",
            "平台间距随进度慢慢变宽、平台慢慢变窄，但**永远不会超出跳力范围**",
            "平台是程序生成的，没有尽头"
        ),
        ID_SPACE to listOf(
            "按住屏幕左半边往左、右半边往右，按住就一直开火",
            "打光这一关所有敌机就进下一关",
            "敌机会左右成片移动，**触到边缘就整体往下一格**",
            "敌机压到最底下、或者你被子弹打中三次，就结束",
            "敌机越少动得越快 —— 最后几架最难打",
            "每关多一排敌机，子弹也更快，没有尽头"
        ),
        ID_BLACKJACK to listOf(
            "目标是让手里的牌**点数尽量接近 21 但不超过**",
            "A 可以算 1 或 11；J、Q、K 都算 10",
            "起手两张 21 点是「黑杰克」，按 1.5 倍赔注",
            "你「要牌」加到满意就「停牌」，**超过 21 点立刻算输**",
            "停牌后庄家补牌，**补到 17 点为止**（17 点就停）",
            "庄家爆牌你赢；点数比你大他赢；一样就平局退注",
            "筹码输光会自动补到 100，成绩记「赚到过多少筹码」"
        ),
        ID_MATCH3 to listOf(
            "点一个方块选中，再点**相邻**的方块交换位置",
            "交换后**必须能连成三个以上同色**才算数，否则换回去",
            "三个以上横着或竖着连成一线就消掉并得分",
            "消掉后上方方块落下来，**再凑成三连会连击**，倍率越来越高",
            "没有可消的走法时会**自动重排**，分数不丢",
            "不限步数，一直玩下去；成绩记累计得分"
        )
    )

    /** 某个游戏的玩法说明；没有就返回空表。 */
    fun rulesOf(id: String): List<String> = RULES[id] ?: emptyList()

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
            ID_SANTORINI, "圣托里尼", "走一步造一层，先登顶者胜", "🏛️", "回合", true, true,
            cat = Cat.BOARD,
            boards = AI_BOARDS
        ) { host ->
            host.startActivity(Intent(host, com.qr2017.game.santorini.SantoriniActivity::class.java))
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
            ID_GO, "迷你围棋", "9 路 / 13 路，提子围地", "⚫", "提", false, true,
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
