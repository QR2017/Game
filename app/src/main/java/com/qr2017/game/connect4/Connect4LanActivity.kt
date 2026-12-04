package com.qr2017.game.connect4

import android.view.View
import com.qr2017.game.net.BaseLanActivity

/**
 * 四子棋 · 局域网联机。
 *
 * 点某一列 → 发列号。行由两边各自按重力算，必得同一个结果。
 */
class Connect4LanActivity : BaseLanActivity() {

    private val lanAdapter = Connect4LanAdapter()

    override val adapter get() = lanAdapter

    override val title: String get() = "四子棋 · 联机"

    override val hostLabel: String get() = "开房间（我先手）"

    private lateinit var view: Connect4View

    override fun createBoardView(): View {
        view = Connect4View(this)
        view.onPick = { c -> submit("$c") }
        view.interactive = true
        return view
    }

    override fun bindBoard(view: View) {
        this.view.game = lanAdapter.game
        this.view.interactive = true
    }

    override fun markLast(token: String) {
        val c = token.toIntOrNull() ?: return
        val g = lanAdapter.game
        if (c !in 0 until g.cols) return
        // 重力落子：最近一手就是这一列**最上面**那颗（r 最小）。
        // 不自己算 landingRow —— 那是「下一个该落哪」，落完之后再读它已经错位了。
        val r = (0 until g.rows).firstOrNull { g.at(it, c) != Connect4.EMPTY } ?: return
        view.markLast(r, c)
    }

    override fun clearLast() {
        view.clearLast()
    }
}
