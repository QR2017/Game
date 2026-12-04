package com.qr2017.game.net

import com.qr2017.game.checkers.Checkers
import com.qr2017.game.chess.Chess
import com.qr2017.game.dots.Dots
import com.qr2017.game.draughts.Draughts
import com.qr2017.game.go.Go
import com.qr2017.game.jungle.Jungle
import com.qr2017.game.mancala.Mancala
import com.qr2017.game.morris.Morris
import com.qr2017.game.xiangqi.Xiangqi

/**
 * 后九种对弈游戏的适配器。
 *
 * 与五子棋/黑白棋/四子棋/同化棋同样的约定：**token 不含空格、能确定性重放**。
 * 这里集中说明各游戏的 token 形态，改协议时对照着看：
 *
 * | 游戏 | token | 为什么长这样 |
 * | --- | --- | --- |
 * | 斗兽棋 / 西洋跳棋 / 中国象棋 / 国际象棋 / 中国跳棋 | `from,to` | 都是「选子再落点」 |
 * | 迷你围棋 | `r,c` 或 `pass` | 围棋必须能虚手，两次 pass 终局 |
 * | 米字棋 | `p5` / `m5,6` / `c5` | 三个阶段（摆 / 走 / 吃）共用一条通道 |
 * | 点格棋 | `h1,2` / `v3,4` | 横线与竖线是两种动作 |
 * | 播棋 | `5` | 一步只有一个坑 |
 *
 * ## 为什么这些游戏「轮到谁」不能数着法
 *
 * 播棋落进自己大坑**再来一次**、点格棋吃到格**继续画**、米字棋成三后
 * **先吃子再换手** —— 它们都会让同一个人连走两手。所以 [isMyTurn] 一律
 * 问规则层的 `turn`，不能看着法数奇偶。
 */

// ---------- 斗兽棋 ----------

class JungleLanAdapter : LanGameAdapter {
    val game = Jungle()
    override val gameId = "jungle"

    override fun play(token: String): Boolean {
        val (f, t) = two(token) ?: return false
        return game.move(f, t)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Jungle()
        for (t in tokens) {
            val (f, to) = two(t) ?: return false
            if (!g.move(f, to)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = false   // 斗兽棋没有和棋判定
    override fun winnerSeat() = when (game.winner) {
        Jungle.RED -> 0
        Jungle.BLUE -> 1
        else -> -1
    }

    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Jungle.RED else Jungle.BLUE)

    override fun reset() = game.reset()

    private fun two(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val f = p[0].toIntOrNull() ?: return null
        val t = p[1].toIntOrNull() ?: return null
        if (f !in 0 until Jungle.ROWS * Jungle.COLS) return null
        if (t !in 0 until Jungle.ROWS * Jungle.COLS) return null
        return f to t
    }
}

// ---------- 西洋跳棋 ----------

class DraughtsLanAdapter : LanGameAdapter {
    val game = Draughts()
    override val gameId = "draughts"

    override fun play(token: String): Boolean {
        val (f, t) = two(token) ?: return false
        return game.move(f, t)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Draughts()
        for (t in tokens) {
            val (f, to) = two(t) ?: return false
            if (!g.move(f, to)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.draw
    override fun winnerSeat() = when (game.winner) {
        Draughts.RED -> 0
        Draughts.BLUE -> 1
        else -> -1
    }

    /** 连跳时同一个人连着走，`forcedFrom` 不变 —— 只能问 turn。 */
    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Draughts.RED else Draughts.BLUE)

    override fun reset() = game.reset()

    private fun two(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val f = p[0].toIntOrNull() ?: return null
        val t = p[1].toIntOrNull() ?: return null
        if (f !in 0 until Draughts.N * Draughts.N) return null
        if (t !in 0 until Draughts.N * Draughts.N) return null
        return f to t
    }
}

// ---------- 中国象棋 ----------

class XiangqiLanAdapter : LanGameAdapter {
    val game = Xiangqi()
    override val gameId = "xiangqi"

    override fun play(token: String): Boolean {
        val (f, t) = two(token) ?: return false
        return game.move(f, t)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Xiangqi()
        for (t in tokens) {
            val (f, to) = two(t) ?: return false
            if (!g.move(f, to)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.draw
    override fun winnerSeat() = when (game.winner) {
        Xiangqi.RED -> 0
        Xiangqi.BLACK -> 1
        else -> -1
    }

    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Xiangqi.RED else Xiangqi.BLACK)

    override fun reset() = game.reset()

    private fun two(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val f = p[0].toIntOrNull() ?: return null
        val t = p[1].toIntOrNull() ?: return null
        if (f !in 0 until Xiangqi.CELLS) return null
        if (t !in 0 until Xiangqi.CELLS) return null
        return f to t
    }
}

// ---------- 国际象棋 ----------

class ChessLanAdapter : LanGameAdapter {
    val game = Chess()
    override val gameId = "chess"

    /**
     * 升变统一升后。
     *
     * 协议里不带 promo 字段：两边都按同一个默认值走，结果必然一致。
     * 代价是没法升马 —— 但「能不能升马」是本地 UI 的事，联机版先只给后，
     * 比为了一个罕见分支把协议字段搞复杂划算。
     */
    override fun play(token: String): Boolean {
        val (f, t) = two(token) ?: return false
        return game.move(f, t, Chess.QUEEN)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Chess()
        for (t in tokens) {
            val (f, to) = two(t) ?: return false
            if (!g.move(f, to, Chess.QUEEN)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.draw
    override fun winnerSeat() = when (game.winner) {
        Chess.WHITE -> 0
        Chess.BLACK -> 1
        else -> -1
    }

    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Chess.WHITE else Chess.BLACK)

    override fun reset() = game.reset()

    private fun two(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val f = p[0].toIntOrNull() ?: return null
        val t = p[1].toIntOrNull() ?: return null
        if (f !in 0 until Chess.CELLS) return null
        if (t !in 0 until Chess.CELLS) return null
        return f to t
    }
}

// ---------- 迷你围棋 ----------

class GoLanAdapter : LanGameAdapter {
    val game = Go()
    override val gameId = "go"

    /**
     * `pass` 是合法 token。
     *
     * 围棋没有「走不了」的概念 —— 无子可下时才虚手，而虚手本身是一步。
     * 两次连续 pass 由规则层判终局（`Go.pass()` 里 `passes >= 2`）。
     */
    override fun play(token: String): Boolean {
        if (token == "pass") return game.pass()
        val p = token.split(',')
        if (p.size != 2) return false
        val r = p[0].toIntOrNull() ?: return false
        val c = p[1].toIntOrNull() ?: return false
        return game.play(r, c)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Go()
        for (t in tokens) {
            val ok = if (t == "pass") {
                g.pass()
            } else {
                val p = t.split(',')
                if (p.size != 2) return false
                val r = p[0].toIntOrNull() ?: return false
                val c = p[1].toIntOrNull() ?: return false
                g.play(r, c)
            }
            if (!ok) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.isOver && game.winner == 0
    override fun winnerSeat() = when (game.winner) {
        Go.BLACK -> 0
        Go.WHITE -> 1
        else -> -1
    }

    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Go.BLACK else Go.WHITE)

    override fun reset() = game.reset()
}

// ---------- 米字棋 ----------

class MorrisLanAdapter : LanGameAdapter {
    val game = Morris()
    override val gameId = "morris"

    /**
     * 三个阶段共用一条通道：`p5` 摆子 / `m5,6` 走子 / `c5` 吃子。
     *
     * 用一个字母开头而不是按「当前阶段自己推」：摆子阶段也可能在吃子
     * （成三后必须先吃），靠状态推断会把这两种搞混。
     */
    override fun play(token: String): Boolean {
        // 用块体而不是 `= when { ... }`：表达式体里不能写 `return`，
        // Kotlin 会直接报「Returns are prohibited for functions with an expression body」
        // （CI run 47361035078 就是这个）。
        return when {
            token.startsWith("p") -> game.place(token.drop(1).toIntOrNull() ?: return false)
            token.startsWith("c") -> game.capture(token.drop(1).toIntOrNull() ?: return false)
            token.startsWith("m") -> {
                val p = token.drop(1).split(',')
                if (p.size != 2) return false
                val f = p[0].toIntOrNull() ?: return false
                val t = p[1].toIntOrNull() ?: return false
                game.move(f, t)
            }
            else -> false
        }
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Morris()
        for (t in tokens) {
            val ok = when {
                t.startsWith("p") -> g.place(t.drop(1).toIntOrNull() ?: return false)
                t.startsWith("c") -> g.capture(t.drop(1).toIntOrNull() ?: return false)
                t.startsWith("m") -> {
                    val p = t.drop(1).split(',')
                    if (p.size != 2) return false
                    val f = p[0].toIntOrNull() ?: return false
                    val to = p[1].toIntOrNull() ?: return false
                    g.move(f, to)
                }
                else -> return false
            }
            if (!ok) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = false
    override fun winnerSeat() = when (game.winner) {
        Morris.P1 -> 0
        Morris.P2 -> 1
        else -> -1
    }

    /** 成三后 `pending` 不变、`turn` 也不变 —— 问 turn 才准。 */
    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Morris.P1 else Morris.P2)

    override fun reset() = game.reset()
}

// ---------- 点格棋 ----------

class DotsLanAdapter : LanGameAdapter {
    val game = Dots()
    override val gameId = "dots"

    /** `h{r},{c}` 横线 / `v{r},{c}` 竖线。 */
    override fun play(token: String): Boolean {
        val kind = token.firstOrNull() ?: return false
        val p = token.drop(1).split(',')
        if (p.size != 2) return false
        val r = p[0].toIntOrNull() ?: return false
        val c = p[1].toIntOrNull() ?: return false
        return when (kind) {
            'h' -> game.drawH(r, c) >= 0
            'v' -> game.drawV(r, c) >= 0
            else -> false
        }
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Dots()
        for (t in tokens) {
            val kind = t.firstOrNull() ?: return false
            val p = t.drop(1).split(',')
            if (p.size != 2) return false
            val r = p[0].toIntOrNull() ?: return false
            val c = p[1].toIntOrNull() ?: return false
            val ok = when (kind) {
                'h' -> g.drawH(r, c) >= 0
                'v' -> g.drawV(r, c) >= 0
                else -> return false
            }
            if (!ok) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.isOver && game.winner == 0
    override fun winnerSeat() = when (game.winner) {
        Dots.P1 -> 0
        Dots.P2 -> 1
        else -> -1
    }

    /** 吃到格不换手 —— 同一个人连着画，只能问 turn。 */
    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Dots.P1 else Dots.P2)

    override fun reset() = game.reset()
}

// ---------- 播棋 ----------

class MancalaLanAdapter : LanGameAdapter {
    val game = Mancala()
    override val gameId = "mancala"

    /** 一步只有一个坑号。 */
    override fun play(token: String): Boolean {
        val pit = token.toIntOrNull() ?: return false
        return game.sow(pit) >= 0
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Mancala()
        for (t in tokens) {
            val pit = t.toIntOrNull() ?: return false
            if (g.sow(pit) < 0) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = game.isOver && game.winner == 0
    override fun winnerSeat() = when (game.winner) {
        Mancala.P1 -> 0
        Mancala.P2 -> 1
        else -> -1
    }

    /** 落进自己大坑再来一次 —— 同一个人的连续两手，不能数奇偶。 */
    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Mancala.P1 else Mancala.P2)

    override fun reset() = game.reset()
}

// ---------- 中国跳棋 ----------

class CheckersLanAdapter : LanGameAdapter {
    val game = Checkers()
    override val gameId = "checkers"

    override fun play(token: String): Boolean {
        val (f, t) = two(token) ?: return false
        return game.move(f, t)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        val g = Checkers()
        for (t in tokens) {
            val (f, to) = two(t) ?: return false
            if (!g.move(f, to)) return false
        }
        return game.deserialize(g.serialize())
    }

    override fun isOver() = game.isOver
    override fun isDraw() = false
    override fun winnerSeat() = when (game.winner) {
        Checkers.P1 -> 0
        Checkers.P2 -> 1
        else -> -1
    }

    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Checkers.P1 else Checkers.P2)

    override fun reset() = game.reset()

    private fun two(token: String): Pair<Int, Int>? {
        val p = token.split(',')
        if (p.size != 2) return null
        val f = p[0].toIntOrNull() ?: return null
        val t = p[1].toIntOrNull() ?: return null
        if (f !in 0 until Checkers.HOLES) return null
        if (t !in 0 until Checkers.HOLES) return null
        return f to t
    }
}
