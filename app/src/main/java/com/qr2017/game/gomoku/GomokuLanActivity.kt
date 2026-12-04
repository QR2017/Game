package com.qr2017.game.gomoku

import android.view.View
import com.qr2017.game.net.BaseLanActivity

/**
 * 五子棋 · 局域网联机。
 *
 * 整个流程（开房 / 搜索 / 握手 / 诊断 / 重开）都在 [BaseLanActivity] 里，
 * 这里只剩「棋盘长什么样」和「点击怎么变成一步棋」。
 */
class GomokuLanActivity : BaseLanActivity() {

    private val lanAdapter = GomokuLanAdapter()

    override val adapter get() = lanAdapter

    override val title: String get() = "五子棋 · 联机"

    override val hostLabel: String get() = "开房间（我执黑）"

    private lateinit var view: GomokuView

    override fun createBoardView(): View {
        view = GomokuView(this)
        view.onTap = { r, c ->
            // 只发不落：等主机回声，两边局面才一定一致
            submit("$r,$c")
        }
        view.interactive = true
        return view
    }

    override fun bindBoard(view: View) {
        this.view.game = lanAdapter.game
        this.view.interactive = true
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
