package com.qr2017.game.net

import android.content.Context
import android.view.View
import com.qr2017.game.army.Army
import com.qr2017.game.army.ArmyLanAdapter
import com.qr2017.game.army.ArmyView
import com.qr2017.game.banqi.Banqi
import com.qr2017.game.banqi.BanqiLanAdapter
import com.qr2017.game.banqi.BanqiView
import com.qr2017.game.ataxx.Ataxx
import com.qr2017.game.ataxx.AtaxxLanAdapter
import com.qr2017.game.ataxx.AtaxxView
import com.qr2017.game.checkers.Checkers
import com.qr2017.game.checkers.CheckersView
import com.qr2017.game.chess.Chess
import com.qr2017.game.chess.ChessView
import com.qr2017.game.connect4.Connect4
import com.qr2017.game.connect4.Connect4LanAdapter
import com.qr2017.game.connect4.Connect4View
import com.qr2017.game.connect6.Connect6
import com.qr2017.game.connect6.Connect6LanAdapter
import com.qr2017.game.connect6.Connect6View
import com.qr2017.game.dots.DotsView
import com.qr2017.game.draughts.Draughts
import com.qr2017.game.draughts.DraughtsView
import com.qr2017.game.go.GoView
import com.qr2017.game.gomoku.GomokuLanAdapter
import com.qr2017.game.gomoku.GomokuView
import com.qr2017.game.jungle.Jungle
import com.qr2017.game.jungle.JungleView
import com.qr2017.game.mancala.MancalaView
import com.qr2017.game.morris.MorrisView
import com.qr2017.game.othello.OthelloLanAdapter
import com.qr2017.game.othello.OthelloView
import com.qr2017.game.quoridor.Quoridor
import com.qr2017.game.quoridor.QuoridorLanAdapter
import com.qr2017.game.quoridor.QuoridorView
import com.qr2017.game.santorini.Santorini
import com.qr2017.game.santorini.SantoriniLanAdapter
import com.qr2017.game.santorini.SantoriniView
import com.qr2017.game.xiangqi.Xiangqi
import com.qr2017.game.xiangqi.XiangqiView
import com.qr2017.game.tictactoe.TicTacToe
import com.qr2017.game.tictactoe.TicTacToeLanAdapter
import com.qr2017.game.tictactoe.TicTacToeView
import com.qr2017.game.hex.Hex
import com.qr2017.game.hex.HexLanAdapter
import com.qr2017.game.hex.HexView
import com.qr2017.game.amazons.Amazons
import com.qr2017.game.amazons.AmazonsLanAdapter
import com.qr2017.game.amazons.AmazonsView
import com.qr2017.game.pentago.Pentago
import com.qr2017.game.pentago.PentagoLanAdapter
import com.qr2017.game.pentago.PentagoView

/**
 * 一种对弈的「棋盘 + 点击 → token」适配。
 *
 * ## 为什么要这一层
 *
 * 房间内换棋类意味着**一个 Activity 要能换掉整个棋盘**。如果沿用
 * 「每个游戏一个 Activity」（0.2.17 的做法），换棋类只能退出重进 ——
 * 而退出就等于断线，对手掉线。所以把「建 View、绑局面、把点击翻成 token」
 * 收进这个接口，房间只持有一个 [LanBoard]，换的时候整体替换。
 *
 * ## 点击里不要本地落子
 *
 * 所有 `submit(token)` 都只是**把这一步发出去**，等主机回声再动局面
 * （见 [LanSession.sendMove]）。本地先落再被拒回滚，那种「闪一下又消失」
 * 比慢十几毫秒难受得多，而且容易出现两边不一致。
 */
interface LanBoard {

    val gameId: String
    val displayName: String

    /**
     * 这个棋盘有没有「方向」—— 有方向的才会给后手转 180°。
     *
     * 判据不是「能不能转」，而是「转过来是不是更好懂」：
     * 象棋/国际象棋/跳棋/斗兽棋/播棋/中国跳棋都有明确的己方半场与朝向，
     * 倒过来才是两人面对面下棋；而四子棋有重力、五子棋/黑白棋/同化棋/
     * 围棋/米字棋/点格棋完全对称，转了没有任何意义（四子棋转了反而看不懂）。
     */
    val flippable: Boolean get() = false

    fun newAdapter(): LanGameAdapter

    fun createView(ctx: Context): View

    /**
     * 把局面交给 View 并接好点击。
     *
     * [seat] 是本地座位（0 先手），少数游戏（同化棋）要靠它决定能选哪些子。
     */
    fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit)

    fun markLast(view: View, adapter: LanGameAdapter, token: String)

    fun clearLast(view: View)

    /**
     * 虚手 token。围棋必须能虚手（两边都无子可下时），否则死局。
     * 返回 null 表示这个游戏没有虚手。
     */
    fun passToken(): String? = null

    /**
     * 这个棋盘需要的一条**额外操作栏**（没有就返回 null）。
     *
     * 目前只有陆战棋用得上：联机开局要先各自布阵，需要「还剩哪些兵种 + 提交布阵」
     * 这一排控件。房间页不认识军棋，也不该认识（它同时伺候 22 个游戏），
     * 所以让棋盘自己把这条栏建出来、自己刷新。
     */
    fun extraBar(
        ctx: Context,
        view: View,
        adapter: LanGameAdapter,
        seat: Int,
        submit: (String) -> Unit
    ): LanExtras? = null
}

/**
 * 房间页的额外操作栏。
 *
 * 房间页既要把 [view] 塞进布局，又要在每次局面变化后让它重画 ——
 * 所以是一个「有 View、能刷新」的小对象，而不是裸的 View。
 */
interface LanExtras {
    val view: View
    fun refresh()

    /** 顶栏状态的覆盖文案；返回 null 表示「照旧显示轮到你 / 等对方」。 */
    fun status(): String? = null

    /**
     * 收到一次**全量同步**（重开、换棋类、对手补同步）之后的通知。
     *
     * 为什么光有 [refresh] 不够：陆战棋的布阵条在「点了提交、还没等到回声」时
     * 会锁住按钮，避免连点发两条。可一旦重开，本地那份 `setupDone` 被清空，
     * 这条栏却还记着「我已经提交过了」—— 结果新的一局永远摆不了子。
     * 全量同步意味着「以主机下发的局面为准」，这时候把本地那些一次性标志清掉才对。
     */
    fun onSynced(tokens: List<String>) {}
}

// ---------------------------------------------------------------- 五子棋

object GomokuBoard : LanBoard {
    override val gameId = "gomoku"
    override val displayName = "五子棋"

    override fun newAdapter() = GomokuLanAdapter()

    override fun createView(ctx: Context) = GomokuView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as GomokuView
        v.game = (adapter as GomokuLanAdapter).game
        v.onTap = { r, c -> submit("$r,$c") }
        v.interactive = true
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val r = p[0].toIntOrNull() ?: return
        val c = p[1].toIntOrNull() ?: return
        (view as GomokuView).markLast(r, c)
    }

    override fun clearLast(view: View) = (view as GomokuView).clearLast()
}

// ---------------------------------------------------------------- 黑白棋

object OthelloBoard : LanBoard {
    override val gameId = "othello"
    override val displayName = "黑白棋"

    override fun newAdapter() = OthelloLanAdapter()

    override fun createView(ctx: Context) = OthelloView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as OthelloView
        v.game = (adapter as OthelloLanAdapter).game
        v.onTap = { r, c -> submit("$r,$c") }
        v.interactive = true
        // 联机时不显示「你能下哪」：提示点多时棋盘会花，而且那是替对手想
        v.showHints = false
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val r = p[0].toIntOrNull() ?: return
        val c = p[1].toIntOrNull() ?: return
        (view as OthelloView).markLast(r, c)
    }

    override fun clearLast(view: View) = (view as OthelloView).clearLast()
}

// ---------------------------------------------------------------- 四子棋

object Connect4Board : LanBoard {
    override val gameId = "connect4"
    override val displayName = "四子棋"

    override fun newAdapter() = Connect4LanAdapter()

    override fun createView(ctx: Context) = Connect4View(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as Connect4View
        v.game = (adapter as Connect4LanAdapter).game
        v.onPick = { c -> submit("$c") }
        v.interactive = true
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val c = token.toIntOrNull() ?: return
        val g = (adapter as Connect4LanAdapter).game
        if (c !in 0 until g.cols) return
        // 重力落子：最近一手是这一列**最上面**那颗（r 最小）
        val r = (0 until g.rows).firstOrNull { g.at(it, c) != Connect4.EMPTY } ?: return
        (view as Connect4View).markLast(r, c)
    }

    override fun clearLast(view: View) = (view as Connect4View).clearLast()
}

// ---------------------------------------------------------------- 同化棋

object AtaxxBoard : LanBoard {
    override val gameId = "ataxx"
    override val displayName = "同化棋"

    override fun newAdapter() = AtaxxLanAdapter()

    override fun createView(ctx: Context) = AtaxxView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as AtaxxView
        v.game = (adapter as AtaxxLanAdapter).game
        v.onMove = { from, to -> submit("$from,$to") }
        // 座位决定能选哪些子；不改这个的话后手会去点先手的子
        v.playerSide = if (seat == 0) Ataxx.P1 else Ataxx.P2
        v.interactive = true
    }

    /** 最近落点由 View 按 `game.lastTo` 自己画，这里只要重绘。 */
    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        view.invalidate()
    }

    override fun clearLast(view: View) {
        val v = view as AtaxxView
        v.clearSelection()
        v.invalidate()
    }
}

// ---------------------------------------------------------------- 斗兽棋

object JungleBoard : LanBoard {
    override val gameId = "jungle"
    override val displayName = "斗兽棋"

    override val flippable = true

    override fun newAdapter() = JungleLanAdapter()

    override fun createView(ctx: Context) = JungleView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as JungleView
        val g = (adapter as JungleLanAdapter).game
        v.game = g
        v.flip = seat == 1
        v.interactive = true
        v.onTap = { r, c ->
            val idx = r * Jungle.COLS + c
            val piece = g.at(idx)
            val sel = v.selected
            if (piece != 0 && g.sideOf(piece) == g.turn) {
                // 点自己的子 → 选中/换选
                v.select(idx)
            } else if (sel >= 0) {
                // 点目标 → 发出去，等回声
                v.select(-1)
                submit("$sel,$idx")
            }
        }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val f = p[0].toIntOrNull() ?: return
        val t = p[1].toIntOrNull() ?: return
        val v = view as JungleView
        v.select(-1)
        v.markLast(f, t)
    }

    override fun clearLast(view: View) {
        val v = view as JungleView
        v.select(-1)
        v.clearLast()
    }
}

// ---------------------------------------------------------------- 西洋跳棋

object DraughtsBoard : LanBoard {
    override val gameId = "draughts"
    override val displayName = "西洋跳棋"

    override val flippable = true

    override fun newAdapter() = DraughtsLanAdapter()

    override fun createView(ctx: Context) = DraughtsView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as DraughtsView
        val g = (adapter as DraughtsLanAdapter).game
        v.game = g
        v.flip = seat == 1
        v.interactive = true
        v.onTap = { r, c ->
            if (r !in 0 until Draughts.N || c !in 0 until Draughts.N) {
                // 越界：什么都不做
            } else if (!g.playable(r, c)) {
                // 浅色格不是棋盘
            } else {
                val idx = r * Draughts.N + c
                val piece = g.at(idx)
                val sel = v.selected
                if (piece != 0 && g.sideOf(piece) == g.turn) {
                    v.select(idx)
                } else if (sel >= 0) {
                    v.select(-1)
                    submit("$sel,$idx")
                }
            }
        }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val f = p[0].toIntOrNull() ?: return
        val t = p[1].toIntOrNull() ?: return
        val v = view as DraughtsView
        v.select(-1)
        v.markLast(f, t)
    }

    override fun clearLast(view: View) {
        val v = view as DraughtsView
        v.select(-1)
        v.clearLast()
    }
}

// ---------------------------------------------------------------- 中国象棋

object XiangqiBoard : LanBoard {
    override val gameId = "xiangqi"
    override val displayName = "中国象棋"

    override val flippable = true

    override fun newAdapter() = XiangqiLanAdapter()

    override fun createView(ctx: Context) = XiangqiView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as XiangqiView
        val g = (adapter as XiangqiLanAdapter).game
        v.game = g
        v.flip = seat == 1
        v.interactive = true
        v.onTap = { r, c ->
            val idx = r * Xiangqi.COLS + c
            val piece = g.at(idx)
            val sel = v.selected
            if (piece != 0 && g.sideOf(piece) == g.turn) {
                // 再点同一颗 = 取消选择，否则选中
                if (sel == idx) v.select(-1) else v.select(idx)
            } else if (sel >= 0) {
                v.select(-1)
                submit("$sel,$idx")
            }
        }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val f = p[0].toIntOrNull() ?: return
        val t = p[1].toIntOrNull() ?: return
        val v = view as XiangqiView
        v.select(-1)
        v.markLast(f, t)
    }

    override fun clearLast(view: View) {
        val v = view as XiangqiView
        v.select(-1)
        v.clearLast()
    }
}

// ---------------------------------------------------------------- 国际象棋

object ChessBoard : LanBoard {
    override val gameId = "chess"
    override val displayName = "国际象棋"

    override val flippable = true

    override fun newAdapter() = ChessLanAdapter()

    override fun createView(ctx: Context) = ChessView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as ChessView
        val g = (adapter as ChessLanAdapter).game
        v.game = g
        v.flip = seat == 1
        v.interactive = true
        v.onTap = { r, c ->
            val idx = r * Chess.COLS + c
            val piece = g.at(idx)
            val sel = v.selected
            if (piece != 0 && g.sideOf(piece) == g.turn) {
                if (sel == idx) v.select(-1) else v.select(idx)
            } else if (sel >= 0) {
                v.select(-1)
                submit("$sel,$idx")
            }
        }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val f = p[0].toIntOrNull() ?: return
        val t = p[1].toIntOrNull() ?: return
        val v = view as ChessView
        v.select(-1)
        v.markLast(f, t)
    }

    override fun clearLast(view: View) {
        val v = view as ChessView
        v.select(-1)
        v.clearLast()
    }
}

// ---------------------------------------------------------------- 迷你围棋

object GoBoard : LanBoard {
    override val gameId = "go"
    override val displayName = "迷你围棋"

    override fun newAdapter() = GoLanAdapter()

    override fun createView(ctx: Context) = GoView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as GoView
        v.game = (adapter as GoLanAdapter).game
        v.onTap = { r, c -> submit("$r,$c") }
        v.interactive = true
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        // 虚手没有落点可标
        if (token == "pass") return
        val p = token.split(',')
        if (p.size != 2) return
        val r = p[0].toIntOrNull() ?: return
        val c = p[1].toIntOrNull() ?: return
        (view as GoView).markLast(r, c)
    }

    override fun clearLast(view: View) = (view as GoView).clearLast()

    /** 围棋必须能虚手，否则两边都无子可下时死局。 */
    override fun passToken(): String = "pass"
}

// ---------------------------------------------------------------- 米字棋

object MorrisBoard : LanBoard {
    override val gameId = "morris"
    override val displayName = "米字棋"

    override fun newAdapter() = MorrisLanAdapter()

    override fun createView(ctx: Context) = MorrisView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as MorrisView
        v.game = (adapter as MorrisLanAdapter).game
        v.interactive = true
        // 三个阶段各给一个口子，但都只是把 token 发出去
        v.onPlace = { p -> submit("p$p") }
        v.onMove = { from, to -> submit("m$from,$to") }
        v.onCapture = { p -> submit("c$p") }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        // 米字棋的最近一手由 View 按局面自己判断，没有单独的高亮 API
        (view as MorrisView).clearSelection()
        view.invalidate()
    }

    override fun clearLast(view: View) = (view as MorrisView).clearSelection()
}

// ---------------------------------------------------------------- 点格棋

object DotsBoard : LanBoard {
    override val gameId = "dots"
    override val displayName = "点格棋"

    override fun newAdapter() = DotsLanAdapter()

    override fun createView(ctx: Context) = DotsView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as DotsView
        v.game = (adapter as DotsLanAdapter).game
        v.interactive = true
        v.onDrawH = { r, c -> submit("h$r,$c") }
        v.onDrawV = { r, c -> submit("v$r,$c") }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        // 点格棋没有「最近一手高亮」—— 线本身就是记录
        view.invalidate()
    }

    override fun clearLast(view: View) = view.invalidate()
}

// ---------------------------------------------------------------- 播棋

object MancalaBoard : LanBoard {
    override val gameId = "mancala"
    override val displayName = "播棋"

    override val flippable = true

    override fun newAdapter() = MancalaLanAdapter()

    override fun createView(ctx: Context) = MancalaView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as MancalaView
        v.game = (adapter as MancalaLanAdapter).game
        v.flip = seat == 1
        // 「我 / 对手」按本地座位算，不按 P1/P2 写死
        v.localIsP1 = seat == 0
        v.onTap = { pit -> submit("$pit") }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        view.invalidate()
    }

    override fun clearLast(view: View) = view.invalidate()
}

// ---------------------------------------------------------------- 中国跳棋

object CheckersBoard : LanBoard {
    override val gameId = "checkers"
    override val displayName = "中国跳棋"

    override val flippable = true

    override fun newAdapter() = CheckersLanAdapter()

    override fun createView(ctx: Context) = CheckersView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as CheckersView
        val g = (adapter as CheckersLanAdapter).game
        v.game = g
        v.flip = seat == 1
        v.interactive = true
        v.onMove = { from, to -> submit("$from,$to") }
        // 选中逻辑 View 内部已经做完了（只允许选自己的子、只允许走合法落点）
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        (view as CheckersView).clearSelection()
        view.invalidate()
    }

    override fun clearLast(view: View) = (view as CheckersView).clearSelection()
}

// ---------------------------------------------------------------- 目录

// ---------------------------------------------------------------- 六子棋

object Connect6Board : LanBoard {
    override val gameId = "connect6"
    override val displayName = "六子棋"

    override fun newAdapter() = Connect6LanAdapter()

    override fun createView(ctx: Context) = Connect6View(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as Connect6View
        v.game = (adapter as Connect6LanAdapter).game
        v.onTap = { r, c -> submit("$r,$c") }
        v.interactive = true
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val r = p[0].toIntOrNull() ?: return
        val c = p[1].toIntOrNull() ?: return
        val g = (adapter as Connect6LanAdapter).game
        (view as Connect6View).markLast(r * g.size + c)
    }

    override fun clearLast(view: View) = (view as Connect6View).clearLast()
}

// ---------------------------------------------------------------- 步步围

object QuoridorBoard : LanBoard {
    override val gameId = "quoridor"
    override val displayName = "步步围"

    /** 有朝向：后手要倒过来，让自己的底线在下方。 */
    override val flippable = true

    override fun newAdapter() = QuoridorLanAdapter()

    override fun createView(ctx: Context) = QuoridorView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as QuoridorView
        val g = (adapter as QuoridorLanAdapter).game
        v.game = g
        v.mySeat = seat
        v.flip = seat == 1
        v.interactive = true
        // 联机版没有单机那个「走子 / 放墙」切换按钮（房间页是共用布局，
        // 不给单个棋类加控件）。所以这里两个回调都接上：
        // 点格子走子、点格线放墙。哪种动作合法由规则层判，
        // 判不合法就什么也不发生 —— 而不是弹窗打断。
        v.wallMode = false
        v.autoWall = true
        v.activeSeat = g.turn
        v.onMove = { to -> submit("p${Quoridor.rowOf(to)},${Quoridor.colOf(to)}") }
        v.onWall = { h, r, c -> submit((if (h) "h" else "v") + "$r,$c") }
        // 只在自己回合显示落点 —— 把对手能动哪几格也画出来是在替对方想棋
        v.setTargets(if (!g.isOver && g.turn == seat) g.pawnTargets(g.turn) else emptyList())
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val g = (adapter as QuoridorLanAdapter).game
        val v = view as QuoridorView
        // 每次落定都按「现在是不是我的回合」刷新落点提示
        v.setTargets(
            if (!g.isOver && g.turn == v.mySeat) g.pawnTargets(g.turn) else emptyList()
        )
        v.activeSeat = g.turn
        v.invalidate()
    }

    override fun clearLast(view: View) {
        (view as QuoridorView).clearTargets()
    }
}

// ---------------------------------------------------------------- 圣托里尼

object SantoriniBoard : LanBoard {
    override val gameId = "santorini"
    override val displayName = "圣托里尼"

    /**
     * 有朝向：开局四个工人是斜对称的，规则上翻不翻都一样，
     * 但玩家心里有「我这边」。倒过来没有任何信息损失，
     * 却能让后手不用把手机转过来看 —— 所以跟着翻。
     */
    override val flippable = true

    override fun newAdapter() = SantoriniLanAdapter()

    override fun createView(ctx: Context) = SantoriniView(ctx)

    /**
     * 三段式交互（选工人 → 移动 → 建造）压成一串 token。
     *
     * 协议只传「一手」，而这一手里含移动和建造两步。所以三个回调
     * 共用闭包里的 `from`/`to` 攒到最后一刻才 `submit` 一次 ——
     * 中途那两次点击**只改界面，不发网络**。
     */
    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as SantoriniView
        val g = (adapter as SantoriniLanAdapter).game
        v.game = g
        v.mySeat = seat
        v.flip = seat == 1
        v.interactive = true
        v.phase = SantoriniView.Phase.PICK

        // 一手里的中间态。三个回调共享，所以只能是闭包变量。
        var from = -1
        var to = -1

        fun reset() {
            from = -1
            to = -1
            v.selected = -1
            v.phase = SantoriniView.Phase.PICK
            v.setHighlights(emptyList())
        }

        v.onPick = { cell ->
            val w = g.worker[cell]
            // 只能点自己的工人，而且必须是自己的回合
            if (w >= 0 && g.seatOf(w) == g.turn) {
                val targets = g.moveTargets(cell)
                if (targets.isNotEmpty()) {
                    from = cell
                    v.selected = cell
                    v.phase = SantoriniView.Phase.MOVE
                    v.setHighlights(targets)
                }
            }
        }
        v.onMove = { cell ->
            if (from >= 0 && g.height[cell] == Santorini.WIN_LEVEL) {
                // 登顶那一手不用建造，token 第三段写 -1
                submit("$from,$cell,-1")
                reset()
            } else if (from >= 0) {
                val builds = g.buildTargets(cell)
                if (builds.isEmpty()) {
                    // 这格造不了楼 → 退回选移动落点，不让玩家卡死
                    v.phase = SantoriniView.Phase.MOVE
                    v.setHighlights(g.moveTargets(from))
                } else {
                    to = cell
                    v.phase = SantoriniView.Phase.BUILD
                    v.setHighlights(builds)
                }
            }
        }
        v.onBuild = { cell ->
            if (from >= 0 && to >= 0) {
                submit("$from,$to,$cell")
                reset()
            }
        }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val v = view as SantoriniView
        v.selected = -1
        v.phase = SantoriniView.Phase.PICK
        v.setHighlights(emptyList())
        v.invalidate()
    }

    override fun clearLast(view: View) {
        val v = view as SantoriniView
        v.selected = -1
        v.phase = SantoriniView.Phase.PICK
        v.setHighlights(emptyList())
    }
}

// ---------------------------------------------------------------- 陆战棋

/**
 * 陆战棋的联机棋盘。
 *
 * ## 这里是「主机当裁判」，和其余 16 种不一样
 *
 * 其余棋盘都是「两边各自重放同一串 token，得到完全相同的局面」。
 * 军棋不能这样：局面里含对方的暗子，全量重放等于双方布阵都摊开了。
 *
 * 目前的做法是**折中**：两边各自摆阵（布阵 token 见 `ArmyLanAdapter`），
 * 局面本身仍是确定的、可重放；客户端那份 `Army` 里对方的子
 * 在**界面上**画成暗子（`ArmyView` 按 `mySide` + `revealed` 判），
 * 所以玩家看不见 —— 数据在内存里但不上屏。
 *
 * **真正的裁判模式（数据也不下发）留给 0.3.x**：那需要协议加
 * `EXILE`/`VIEW` 消息按座位下发可见局面，是协议级改动。
 * 现在这版能正常对弈，只是理论上可被改装客户端窥屏 ——
 * 和朋友在同一个 Wi-Fi 里玩，这个风险可以接受，先把它做出来。
 */
object ArmyBoard : LanBoard {
    /**
     * 当前挂在屏幕上的布阵条。
     *
     * 棋盘上的点击（摆子 / 收子）发生在 [ArmyView] 内部，而「还剩几颗」显示在
     * 布阵条上 —— 两者之间需要一个引用。放在 object 里是因为 `bind` 和
     * `extraBar` 是两个分开的回调，房间里只有一块 ArmyView。
     */
    private var pendingBar: com.qr2017.game.army.ArmySetupBar? = null

    override val gameId = "army"
    override val displayName = "陆战棋"

    /** 有朝向：12 行棋盘，后手必须倒过来。 */
    override val flippable = true

    override fun newAdapter() = ArmyLanAdapter()

    override fun createView(ctx: Context) = ArmyView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as ArmyView
        val a = adapter as ArmyLanAdapter
        val g = a.game
        v.game = g
        v.mySide = if (seat == 0) Army.RED else Army.BLUE
        v.flip = seat == 1
        v.revealAll = false
        v.interactive = true
        // 摆子/收子之后抽屉要立刻跟着变（见 ArmyView.onSetupChanged 的注释）
        v.onSetupChanged = { pendingBar?.refresh() }
        v.onTap = { idx ->
            // 布阵阶段：点格子是「摆子 / 收回」，点对面半场一律无效。
            //
            // 这个分支必须放在最前面 —— 布阵时 `g.turn` 还是 RED 没动过，
            // 沿用下面的走子逻辑会把玩家的摆子点击当成「选了一颗不能走的子」。
            if (g.inSetup) {
                onSetupTap(a, v, idx)
            } else {
                val piece = g.at(idx)
                val sel = v.selected
                if (piece != 0 && Army.sideOf(piece) == g.turn) {
                    if (sel == idx) v.select(-1) else v.select(idx)
                } else if (sel >= 0) {
                    v.select(-1)
                    submit("$sel,$idx")
                }
            }
        }
    }

    /**
     * 布阵点击。
     *
     * 和单人档（`ArmyActivity.onSetupTap`）保持同一套手感：
     * 点自己的子收回、点空格摆下手上选中的兵种。
     *
     * ## 这里允许改本地局面，走子阶段却不行
     *
     * 走子走的是 `submit(token)`、等主机回声 —— 因为一步棋的结果（吃子、翻明）
     * 由双方共有的局面决定，本地先落再被拒就会闪一下缩回去。
     *
     * 布阵不一样：它是**本方半场的一次性提交**，提交之前主机那边这块地是空的，
     * 玩家在本地怎么试都不会跟对方分叉。所以本地直接摆，玩家才看得见自己在摆什么；
     * 「提交」那一刻才整包发出去（`s` + 阵营 + 30 字符），主机校验后叫两边重放。
     */
    private fun onSetupTap(a: ArmyLanAdapter, v: ArmyView, idx: Int) {
        if (a.hasSetup(v.mySide)) return
        val g = a.game
        val cur = g.at(idx)
        if (cur != 0 && Army.sideOf(cur) == v.mySide) {
            if (g.unplace(v.mySide, idx)) {
                v.select(-1)
                v.invalidate()
                v.onSetupChanged?.invoke()
            }
            return
        }
        val t = a.pickedType
        if (t == 0) return
        if (g.place(v.mySide, idx, t)) {
            if (g.pendingFor(v.mySide).count { it == t } == 0) a.pickedType = 0
            v.invalidate()
            v.onSetupChanged?.invoke()
        }
    }

    override fun extraBar(
        ctx: Context,
        view: View,
        adapter: LanGameAdapter,
        seat: Int,
        submit: (String) -> Unit
    ): LanExtras? {
        val a = adapter as? ArmyLanAdapter ?: return null
        val bar = com.qr2017.game.army.ArmySetupBar(ctx)
        bar.bind(a, if (seat == 0) Army.RED else Army.BLUE) { token -> submit(token) }
        // 让棋盘上的点击能立刻刷新这条抽屉
        pendingBar = bar
        return bar
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val f = p[0].toIntOrNull() ?: return
        val t = p[1].toIntOrNull() ?: return
        val v = view as ArmyView
        v.select(-1)
        v.markLast(f, t)
    }

    override fun clearLast(view: View) {
        val v = view as ArmyView
        v.select(-1)
        v.clearLast()
    }
}

object BanqiBoard : LanBoard {
    override val gameId = "banqi"
    override val displayName = "暗棋"

    /**
     * 不翻转。
     *
     * 暗棋没有"我的半场"—— 32 颗子全是随机扣满的，翻过来一格不差。
     * 转 180° 只会让人习惯了的方向突然反过来，反而更容易点错。
     */
    override val flippable = false

    override fun newAdapter() = BanqiLanAdapter()

    override fun createView(ctx: Context) = BanqiView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as BanqiView
        val g = (adapter as BanqiLanAdapter).game
        v.game = g
        v.flip = false
        v.interactive = true
        v.select(-1)
        v.onTap = { idx ->
            // 点暗子＝翻；点自己的明子＝选中；已有选中再点目标＝走
            if (g.isHidden(idx)) {
                v.select(-1)
                submit("f$idx")
            } else {
                val piece = g.at(idx)
                val sel = v.selected
                if (piece != Banqi.EMPTY && Banqi.colorOf(piece) == g.turn) {
                    if (sel == idx) v.select(-1) else v.select(idx)
                } else if (sel >= 0) {
                    v.select(-1)
                    submit("$sel,$idx")
                }
            }
        }
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        if (token.isEmpty()) return
        val v = view as BanqiView
        v.select(-1)
        if (token[0] == 'f') {
            val i = token.substring(1).toIntOrNull() ?: return
            v.flash(i)
            v.markLast(i, i)
        } else {
            val p = token.split(',')
            if (p.size != 2) return
            val f = p[0].toIntOrNull() ?: return
            val t = p[1].toIntOrNull() ?: return
            v.markLast(f, t)
        }
    }

    override fun clearLast(view: View) {
        val v = view as BanqiView
        v.select(-1)
        v.clearLast()
    }
}

/**
 * 所有可联机对弈的清单。**加游戏只改这里一处**，房间页自动长出来。
 */
object LanBoards {

// ---------------------------------------------------------------- 井字棋

/**
 * 井字棋。**不翻转** —— 3×3 完全对称，倒过来只是让人找不到方向。
 */
object TicTacToeBoard : LanBoard {
    override val gameId = "tictactoe"
    override val displayName = "井字棋"

    override fun newAdapter() = TicTacToeLanAdapter()

    override fun createView(ctx: Context) = TicTacToeView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as TicTacToeView
        v.game = (adapter as TicTacToeLanAdapter).game
        v.onPick = { i -> submit("$i") }
        v.interactive = true
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val i = token.toIntOrNull() ?: return
        (view as TicTacToeView).markLast(i)
    }

    override fun clearLast(view: View) = (view as TicTacToeView).clearLast()
}

// ---------------------------------------------------------------- 六角棋

/**
 * 六角棋。**不翻转** —— 菱形棋盘翻过来，上下目标和左右目标就对调了，
 * 玩家的目标会变成对面的目标。宁可让后手看得别扭，也不能让目标反了。
 */
object HexBoard : LanBoard {
    override val gameId = "hex"
    override val displayName = "六角棋"

    override fun newAdapter() = HexLanAdapter()

    override fun createView(ctx: Context) = HexView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as HexView
        v.game = (adapter as HexLanAdapter).game
        v.onTap = { r, c -> submit("$r,$c") }
        v.interactive = true
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val r = p[0].toIntOrNull() ?: return
        val c = p[1].toIntOrNull() ?: return
        (view as HexView).markLast(r, c)
    }

    override fun clearLast(view: View) = (view as HexView).clearLast()
}

// ---------------------------------------------------------------- 亚马逊棋

/**
 * 亚马逊棋。**不翻转** —— 10×10 的开局是中心对称的，翻过来两边摆位互换，
 * 等于让后手执了先手那一套位置。规则层按棋盘绝对坐标判胜负，翻了会错位。
 */
object AmazonsBoard : LanBoard {
    override val gameId = "amazons"
    override val displayName = "亚马逊棋"

    override fun newAdapter() = AmazonsLanAdapter()

    override fun createView(ctx: Context) = AmazonsView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as AmazonsView
        v.game = (adapter as AmazonsLanAdapter).game
        v.mySide = if (seat == 0) Amazons.A else Amazons.B
        v.resetPick()
        v.onStep = { f, t, a -> submit("$f,$t,$a") }
        v.interactive = true
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        // 亚马逊棋的"最后一手"是整手，没有单一落点可标 ——
        // 只清掉旧的，让玩家靠箭的位置自己看。
        (view as AmazonsView).resetPick()
    }

    override fun clearLast(view: View) = (view as AmazonsView).resetPick()
}

// ---------------------------------------------------------------- Pentago

/**
 * Pentago。**不翻转** —— 四个象限的编号（左上/右上/左下/右下）在按钮和协议里
 * 都是绝对位置，翻过来就等于把 q=0 和 q=3 对调，联机两边会转错象限。
 */
object PentagoBoard : LanBoard {
    override val gameId = "pentago"
    override val displayName = "五格棋"

    override fun newAdapter() = PentagoLanAdapter()

    override fun createView(ctx: Context) = PentagoView(ctx)

    override fun bind(view: View, adapter: LanGameAdapter, seat: Int, submit: (String) -> Unit) {
        val v = view as PentagoView
        v.game = (adapter as PentagoLanAdapter).game
        // 房间页放不下 8 个旋转按钮，所以让棋盘自己收齐"放子+旋转"再发出去
        v.lanMode = true
        v.onMove = { r, c, q, d -> submit("$r,$c,$q,$d") }
        v.clearSelect()
        v.interactive = true
    }

    override fun markLast(view: View, adapter: LanGameAdapter, token: String) {
        // token 里的 r,c 是**落子前**的位置，那时候的子已经被象限转走了。
        // 真实位置由规则层记在 lastIndex 里，直接用，别自己算。
        val g = (adapter as PentagoLanAdapter).game
        (view as PentagoView).markLast(g.lastIndex)
    }

    override fun clearLast(view: View) {
        val v = view as PentagoView
        v.clearLast()
        v.clearSelect()
    }
}

    val all: List<LanBoard> = listOf(
        GomokuBoard,
        OthelloBoard,
        Connect4Board,
        AtaxxBoard,
        JungleBoard,
        DraughtsBoard,
        XiangqiBoard,
        ChessBoard,
        GoBoard,
        MorrisBoard,
        DotsBoard,
        MancalaBoard,
        CheckersBoard,
        Connect6Board,
        QuoridorBoard,
        SantoriniBoard,
        ArmyBoard,
        BanqiBoard,
        TicTacToeBoard,
        HexBoard,
        AmazonsBoard,
        PentagoBoard
    )

    fun byId(id: String): LanBoard? = all.firstOrNull { it.gameId == id }
}
