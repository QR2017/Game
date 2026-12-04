package com.qr2017.game.othello

import android.view.View
import com.qr2017.game.net.BaseLanActivity

/**
 * 黑白棋 · 局域网联机。
 *
 * 和五子棋唯一的差别是棋盘和点击：黑白棋点一下就落（不用选子），
 * token 是 `"r,c"`。**跳过的处理不在这里** —— 那是规则层的事，
 * [OthelloLanAdapter.isMyTurn] 已经如实回答了「现在轮到谁」。
 */
class OthelloLanActivity : BaseLanActivity() {

    private val lanAdapter = OthelloLanAdapter()

    override val adapter get() = lanAdapter

    override val title: String get() = "黑白棋 · 联机"

    override val hostLabel: String get() = "开房间（我执黑）"

    private lateinit var view: OthelloView

    override fun createBoardView(): View {
        view = OthelloView(this)
        view.onTap = { r, c -> submit("$r,$c") }
        view.interactive = true
        // 联机时不该显示「你能下哪」—— 那等于把对手该看到的信息也给了自己，
        // 而且提示点多的时候棋盘会花掉
        view.showHints = false
        return view
    }

    override fun bindBoard(view: View) {
        this.view.game = lanAdapter.game
        this.view.interactive = true
        this.view.showHints = false
    }

    override fun markLast(token: String) {
        val p = token.split(',')
        if (p.size != 2) return
        val r = p[0].toIntOrNull() ?: return
        val c = p[1].toIntOrNull() ?: return
        view.markLast(r, c)
    }

    override fun clearLast() {
        view.clearLast()
    }
}
