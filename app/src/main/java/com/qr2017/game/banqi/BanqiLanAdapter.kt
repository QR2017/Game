package com.qr2017.game.banqi

import com.qr2017.game.net.LanGameAdapter

/**
 * 暗棋的联机适配器。
 *
 * ## 这一款比别的棋多一样东西：**开局种子**
 *
 * 别的棋开局摆法是确定的（象棋固定摆、围棋空盘），两边各自 `reset()` 就一致。
 * 暗棋不行 —— 32 颗子是**随机扣下去的**，各 reset 各的就会翻出完全不同的棋，
 * 第一步就分叉。
 *
 * 解法是把种子做成**一手棋**：主机开局时生成 `s<seed>`，放进 tokens 第一位，
 * 通过 `SYNC` 下发给客机；客机重放时看到 `s` 开头就按这个种子重摆。
 * 这样协议一个字没改（`LanProto.VERSION` 仍是 2），其它棋类也完全不受影响。
 *
 * ## token 形态
 *
 * - `s<seed>` —— 开局种子（只在 tokens[0]，只由主机产生）
 * - `f<idx>` —— 翻开第 idx 格
 * - `<from>,<to>` —— 从 from 走到 to
 *
 * 三种都不含空格和换行，满足 [LanGameAdapter] 的约定。
 *
 * ## 为什么不用"裁判模式"
 *
 * 军棋必须裁判模式，因为**布阵是秘密**，重放出来等于把对方布阵摊开。
 * 暗棋不是：暗子的身份虽然现在看不见，但**它迟早会被翻开**，
 * 而且两边看到的是同一份摆法 —— 双方各自重放，翻开的时机和结果都一致。
 * 所以走普通重放就行，不必上裁判。
 * （唯一"泄露"是种子本身：知道种子的改装客户端能算出全部暗子。
 *   和朋友在同一个 Wi-Fi 里玩，这个风险可以接受。）
 */
class BanqiLanAdapter : LanGameAdapter {

    val game = Banqi(0)

    /** 主机侧当前种子。客机侧会被 `s<seed>` 覆盖。 */
    private var seed = 0

    override val gameId = "banqi"

    /**
     * 主机开局要同步的那一行。返回 `s<seed>` 并**立刻按它重摆**。
     *
     * 每次都换新种子，否则每局摆法一模一样 —— 暗棋的乐趣就在每局不同。
     */
    override fun freshOpenToken(): String? {
        seed = (System.nanoTime() xor (game.hashCode().toLong() shl 13)).toInt()
        game.reset(seed)
        return "s$seed"
    }

    override fun play(token: String): Boolean {
        if (token.isEmpty()) return false
        if (token[0] == 's') {
            // 开局行：只有主机发得出来，但客机重放时也要能认
            val v = token.substring(1).toIntOrNull() ?: return false
            seed = v
            game.reset(v)
            return true
        }
        if (token[0] == 'f') {
            val i = token.substring(1).toIntOrNull() ?: return false
            if (i !in 0 until Banqi.CELLS) return false
            return game.flip(i)
        }
        val p = token.split(',')
        if (p.size != 2) return false
        val f = p[0].toIntOrNull() ?: return false
        val t = p[1].toIntOrNull() ?: return false
        if (f !in 0 until Banqi.CELLS) return false
        if (t !in 0 until Banqi.CELLS) return false
        return game.move(f, t)
    }

    override fun replayAll(tokens: List<String>): Boolean {
        // 先在副本上重放，全部成功才落地 —— 半途失败不留半拉子局面
        val g = Banqi(0)
        for (tk in tokens) {
            if (tk.isEmpty()) return false
            val ok = when (tk[0]) {
                's' -> {
                    val v = tk.substring(1).toIntOrNull() ?: return false
                    g.reset(v)
                    true
                }
                'f' -> {
                    val i = tk.substring(1).toIntOrNull() ?: return false
                    i in 0 until Banqi.CELLS && g.flip(i)
                }
                else -> {
                    val p = tk.split(',')
                    if (p.size != 2) return false
                    val f = p[0].toIntOrNull() ?: return false
                    val t = p[1].toIntOrNull() ?: return false
                    f in 0 until Banqi.CELLS && t in 0 until Banqi.CELLS && g.move(f, t)
                }
            }
            if (!ok) return false
        }
        if (!game.deserialize(g.serialize())) return false
        seed = g.seed
        return true
    }

    override fun isOver() = game.isOver

    override fun isDraw() = false   // 暗棋没有和棋：吃光为止，无路可走判负

    override fun winnerSeat() = when (game.winner) {
        Banqi.RED -> 0
        Banqi.BLACK -> 1
        else -> -1
    }

    /** 座位 0 = 红（先手），1 = 黑。 */
    override fun isMyTurn(seat: Int) =
        !game.isOver && game.turn == (if (seat == 0) Banqi.RED else Banqi.BLACK)

    override fun reset() {
        game.reset(seed)
    }
}
