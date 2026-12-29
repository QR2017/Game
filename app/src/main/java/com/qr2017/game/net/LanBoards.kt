package com.qr2017.game.net

import android.content.Context
import android.view.View
import com.qr2017.game.banqi.Banqi
import com.qr2017.game.banqi.BanqiLanAdapter
import com.qr2017.game.banqi.BanqiView
import com.qr2017.game.chess.Chess
import com.qr2017.game.chess.ChessView
import com.qr2017.game.connect4.Connect4
import com.qr2017.game.connect4.Connect4LanAdapter
import com.qr2017.game.connect4.Connect4View
import com.qr2017.game.connect6.Connect6
import com.qr2017.game.connect6.Connect6LanAdapter
import com.qr2017.game.connect6.Connect6View
import com.qr2017.game.draughts.Draughts
import com.qr2017.game.draughts.DraughtsView
import com.qr2017.game.go.GoView
import com.qr2017.game.gomoku.GomokuLanAdapter
import com.qr2017.game.gomoku.GomokuView
import com.qr2017.game.jungle.Jungle
import com.qr2017.game.jungle.JungleView
import com.qr2017.game.mancala.MancalaView
import com.qr2017.game.othello.OthelloLanAdapter
import com.qr2017.game.othello.OthelloView
import com.qr2017.game.xiangqi.Xiangqi
import com.qr2017.game.xiangqi.XiangqiView
import com.qr2017.game.tictactoe.TicTacToe
import com.qr2017.game.tictactoe.TicTacToeLanAdapter
import com.qr2017.game.tictactoe.TicTacToeView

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
     * 目前没有棋盘用到（陆战棋下线后暂时空着），但接口留着：
     * 房间页不认识任何具体棋类（它同时伺候 12 个游戏），
     * 将来哪个棋盘需要一排额外控件，自己建出来、自己刷新即可。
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

    val all: List<LanBoard> = listOf(
        GomokuBoard,
        OthelloBoard,
        Connect4Board,
        JungleBoard,
        DraughtsBoard,
        XiangqiBoard,
        ChessBoard,
        GoBoard,
        MancalaBoard,
        Connect6Board,
        BanqiBoard,
        TicTacToeBoard
    )

    fun byId(id: String): LanBoard? = all.firstOrNull { it.gameId == id }
}
