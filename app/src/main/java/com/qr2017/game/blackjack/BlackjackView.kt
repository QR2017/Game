package com.qr2017.game.blackjack

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.qr2017.game.core.Cards
import com.qr2017.game.core.Palette

/**
 * 21 点的牌桌。
 *
 * 只画牌，不处理点击 —— 按钮在 Activity 上用原生 TextView，
 * 因为「要牌/停牌/加注」这类文字按钮用 Canvas 手画既难对齐也难无障碍。
 *
 * ## 为什么牌宽按「可用宽度 / 期望张数」而不是固定 dp
 *
 * 一手牌最多可能补到 8 张以上。按固定宽度画，牌一多就会跑出屏幕；
 * 按「当前张数」动态缩，牌又会在补牌时突然变小、看着跳。
 * 折中：按**当前实际张数**算宽度但夹在 [minW, maxW]，
 * 所以正常 2~5 张时大小稳定，极端情况才缩。
 */
class BlackjackView(context: Context) : View(context) {

    var game: Blackjack? = null
    var dealerLabel: String = ""

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(canvas: Canvas) {
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()

        // 绿桌：21 点必须有桌感，用「实体色」（深浅模式同值，见 SKILL 的配色规则）
        val felt = 0xFF2E7D5B.toInt()
        canvas.drawRect(0f, 0f, w, h, p.apply { color = felt })

        // 上半：庄家；下半：闲家
        drawHand(canvas, g.dealer, w * 0.06f, h * 0.10f, w * 0.88f, h * 0.30f,
            hiddenIndex = if (g.dealerHidden && g.dealer.size >= 2) 1 else -1,
            label = dealerLabel.ifEmpty {
                if (g.dealerHidden && g.dealer.isNotEmpty())
                    "庄家 ${g.value(g.dealer[0])} + ?"
                else if (g.dealer.isEmpty()) "庄家 —"
                else "庄家 ${g.total(g.dealer)}"
            })

        drawHand(canvas, g.player, w * 0.06f, h * 0.58f, w * 0.88f, h * 0.30f,
            hiddenIndex = -1,
            label = if (g.player.isEmpty()) "你 —"
            else "你 ${g.total(g.player)}" +
                (if (g.isSoft(g.player)) "（软）" else ""))
    }

    /**
     * 画一手牌。
     *
     * `hiddenIndex >= 0` 时那张牌画背面 —— 庄家的暗牌。
     */
    private fun drawHand(
        canvas: Canvas,
        hand: List<Int>,
        left: Float,
        top: Float,
        availW: Float,
        availH: Float,
        hiddenIndex: Int,
        label: String,
    ) {
        // 标题
        p.color = Palette.white
        p.textSize = availH * 0.22f
        p.textAlign = Paint.Align.LEFT
        p.isFakeBoldText = true
        canvas.drawText(label, left, top + availH * 0.20f, p)
        p.isFakeBoldText = false

        val cardTop = top + availH * 0.30f
        val cardH = availH * 0.70f
        val maxW = cardH / 1.42f
        val n = hand.size.coerceAtLeast(1)
        // 默认露出 62% 牌宽（牌多时靠叠）；放不下就缩间距，牌宽不变。
        // **牌宽保持 maxW 不变**：牌一变宽度就会“跳”，而间距变小只是多叠一点，
        // 视觉上更自然。
        val step = if (n <= 1) 0f
        else minOf(maxW * 0.62f, (availW - maxW) / (n - 1))

        for ((i, card) in hand.withIndex()) {
            val x = left + i * step
            r.set(x, cardTop, x + maxW, cardTop + cardH)
            if (i == hiddenIndex) {
                p.color = 0xFF1E4FD8.toInt()
                canvas.drawRoundRect(r, maxW * 0.08f, maxW * 0.08f, p)
                // 背面画个菱形花纹，不然只是一块蓝纸
                p.color = 0xFF4A78F0.toInt()
                p.style = Paint.Style.STROKE
                p.strokeWidth = maxW * 0.02f
                canvas.drawRoundRect(
                    r.left + maxW * 0.14f, r.top + maxW * 0.14f,
                    r.right - maxW * 0.14f, r.bottom - maxW * 0.14f,
                    maxW * 0.06f, maxW * 0.06f, p
                )
                p.style = Paint.Style.FILL
            } else {
                drawFace(canvas, card, r, maxW, cardH)
            }
        }
    }

    private fun drawFace(canvas: Canvas, card: Int, rect: RectF, cw: Float, cardH: Float) {
        p.color = 0xFFF7F6F2.toInt()
        canvas.drawRoundRect(rect, cw * 0.08f, cw * 0.08f, p)
        p.color = 0xFF9A98A6.toInt()
        p.style = Paint.Style.STROKE
        p.strokeWidth = cw * 0.02f
        canvas.drawRoundRect(rect, cw * 0.08f, cw * 0.08f, p)
        p.style = Paint.Style.FILL

        p.color = if (Cards.isRed(card)) 0xFFD63B32.toInt() else 0xFF1A1A1E.toInt()
        p.textAlign = Paint.Align.LEFT
        p.isFakeBoldText = true
        p.textSize = cw * 0.42f
        canvas.drawText(Cards.name(card), rect.left + cw * 0.10f, rect.top + cardH * 0.26f, p)
        p.textSize = cw * 0.30f
        canvas.drawText(SUITS[Cards.suit(card)], rect.left + cw * 0.10f, rect.top + cardH * 0.44f, p)
        p.isFakeBoldText = false
    }

    private companion object {
        val SUITS = arrayOf("♠", "♥", "♣", "♦")
    }
}
