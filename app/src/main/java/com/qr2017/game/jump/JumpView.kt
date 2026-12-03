package com.qr2017.game.jump

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 跳一跳的自绘板。
 *
 * ## 为什么全程用「屏幕宽度的倍数」
 *
 * 规则层的坐标单位是「一屏宽」（见 [Jump] 的类注释），这里只做一次换算：
 * `px = (worldX - cameraX) * width`。整块板子的纵向尺度也用**宽度**定
 * （平台高度 = 宽度 × 0.055），因为横屏时高度很矮、竖屏时很高，
 * 跟着高度定会让横屏变成一坨扁砖。
 */
class JumpView(context: Context) : View(context) {

    var game: Jump? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val g = game ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                g.startCharge()
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                g.release()
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                g.release()
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()

        canvas.drawColor(Palette.p("#16151A"))

        // 地面线：所有平台坐在同一条基线上
        val baseY = h * 0.72f
        val blockH = w * 0.055f
        val cam = g.cameraX

        // 平台
        for (pl in g.platforms) {
            val l = (pl.left - cam) * w
            val r = (pl.right - cam) * w
            if (r < -w * 0.2f || l > w * 1.2f) continue
            rect.set(l, baseY, r, baseY + blockH)

            val isNext = pl === g.platforms.getOrNull(g.currentIndex + 1)
            p.color = Palette.p(if (isNext) "#3E7BD6" else "#2F2E38")
            canvas.drawRoundRect(rect, blockH * 0.35f, blockH * 0.35f, p)

            // 顶面亮条：让「站得住的那一段」边界清楚，否则窄平台看不出宽度
            p.color = Palette.p(if (isNext) "#6FA8F5" else "#43414F")
            val top = RectF(rect.left, rect.top, rect.right, rect.top + blockH * 0.22f)
            canvas.drawRoundRect(top, blockH * 0.16f, blockH * 0.16f, p)
        }

        // 玩家：一个方块，落在平台上时略微压扁
        val px = (g.playerX - cam) * w
        val size = w * 0.045f
        val lift = g.liftY * w
        val cy = baseY - size / 2f + lift
        rect.set(px - size / 2f, cy - size / 2f, px + size / 2f, cy + size / 2f)
        p.color = Palette.p("#EDC22E")
        canvas.drawRoundRect(rect, size * 0.22f, size * 0.22f, p)

        // 蓄力条：画在玩家正上方，长度随蓄力涨
        if (g.holding) {
            val barW = w * 0.30f
            val barH = w * 0.012f
            val bx = px - barW / 2f
            val by = cy - size * 1.4f
            p.color = Palette.p("#3A3944")
            canvas.drawRoundRect(RectF(bx, by, bx + barW, by + barH), barH / 2f, barH / 2f, p)
            p.color = Palette.p("#3E7BD6")
            canvas.drawRoundRect(
                RectF(bx, by, bx + barW * g.charge, by + barH),
                barH / 2f, barH / 2f, p
            )
        }

        // 分数
        p.color = Palette.p("#F2F1F5")
        p.textSize = w * 0.085f
        p.textAlign = Paint.Align.LEFT
        p.isFakeBoldText = true
        canvas.drawText("${g.score}", w * 0.05f, w * 0.14f, p)

        if (g.perfect > 0) {
            p.textSize = w * 0.035f
            p.color = Palette.p("#EDC22E")
            canvas.drawText("完美 ${g.perfect}", w * 0.05f, w * 0.20f, p)
        }
        p.isFakeBoldText = false
        p.textAlign = Paint.Align.LEFT
    }
}
