package com.qr2017.game.ataxx

import android.view.View
import com.qr2017.game.net.BaseLanActivity

/**
 * 同化棋 · 局域网联机。
 *
 * 交互是两步：先点自己的子选中，再点空格跳/复制。所以 token 是 `"from,to"`。
 * 选中状态由 [AtaxxView] 自己管，这里只把「点完了」的那一下变成 token。
 */
class AtaxxLanActivity : BaseLanActivity() {

    private val lanAdapter = AtaxxLanAdapter()

    override val adapter get() = lanAdapter

    override val title: String get() = "同化棋 · 联机"

    override val hostLabel: String get() = "开房间（我先手）"

    private lateinit var view: AtaxxView

    override fun createBoardView(): View {
        view = AtaxxView(this)
        view.onMove = { from, to -> submit("$from,$to") }
        view.interactive = true
        return view
    }

    override fun bindBoard(view: View) {
        this.view.game = lanAdapter.game
        // 座位决定能选哪些子；不改这个的话后手会去点先手的子
        this.view.playerSide = if (seat == 0) Ataxx.P1 else Ataxx.P2
        this.view.interactive = true
    }

    /**
     * 最近一手的高亮由 [AtaxxView] 自己按 `game.lastTo` 画，
     * 所以这里只要让它重绘 —— 不用（也不该）在界面层再存一份落点。
     */
    override fun markLast(token: String) {
        view.invalidate()
    }

    override fun clearLast() {
        view.clearSelection()
        view.invalidate()
    }
}
