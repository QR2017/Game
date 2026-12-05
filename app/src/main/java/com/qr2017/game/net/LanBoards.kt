package com.qr2017.game.net

import android.content.Context
import android.view.View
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
import com.qr2017.game.xiangqi.Xiangqi
import com.qr2017.game.xiangqi.XiangqiView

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

/**
 * 所有可联机对弈的清单。**加游戏只改这里一处**，房间页自动长出来。
 */
object LanBoards {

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
        CheckersBoard
    )

    fun byId(id: String): LanBoard? = all.firstOrNull { it.gameId == id }
}
