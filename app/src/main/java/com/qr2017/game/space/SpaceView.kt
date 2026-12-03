package com.qr2017.game.space

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qr2017.game.core.Palette

/**
 * 太空侵略者的自绘板。
 *
 * ## 触控分成左右两半 + 按住连发
 *
 * 手机上「按左/按右/按发射」三个虚拟键在横屏时手指很别扭，
 * 所以左右半屏拖动移动、按住任意位置就开火 —— 单手也能玩。
 * View 只上报三个布尔量（左/右/开火），移动手感由规则层的速度决定。
 */
class SpaceView(context: Context) : View(context) {

    var game: Space? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val g = game ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val w = width.toFloat()
                // 以「按下点相对玩家」判断方向：按住左半屏就往左，右半屏往右
                g.setMoveLeft(e.x < w / 2f)
                g.setMoveRight(e.x >= w / 2f)
                g.setFiring(true)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                g.setMoveLeft(false)
                g.setMoveRight(false)
                g.setFiring(false)
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val g = game ?: return
        val w = width.toFloat()
        val h = height.toFloat()

        canvas.drawColor(Palette.p("#0E0D12"))

        // 星空背景：固定图案，不闪烁（闪烁会增加无谓的绘制成本）
        p.color = Palette.p("#2A2836")
        for (i in 0 until 40) {
            val sx = ((i * 73) % 100) / 100f * w
            val sy = ((i * 37) % 100) / 100f * h
            canvas.drawCircle(sx, sy, w * 0.0028f, p)
        }

        // 敌机
        for (row in 0 until g.rows) {
            for (col in 0 until Space.COLS) {
                if (!g.alive[row * Space.COLS + col]) continue
                val b = g.invRect(row, col)
                r.set(b[0] * w, b[1] * h, b[2] * w, b[3] * h)
                p.color = Palette.p("#7BD67B")
                canvas.drawRoundRect(r, w * 0.008f, w * 0.008f, p)
                // 两只眼睛：不画细节的话整块阵型看不出是敌机
                p.color = Palette.p("#0E0D12")
                val ey = r.top + r.height() * 0.35f
                val er = r.width() * 0.10f
                canvas.drawCircle(r.left + r.width() * 0.30f, ey, er, p)
                canvas.drawCircle(r.left + r.width() * 0.70f, ey, er, p)
            }
        }

        // 子弹
        for (s in g.shots) {
            p.color = Palette.p(if (s.enemy) "#E0574F" else "#EDC22E")
            canvas.drawRect(
                s.x * w - Space.BULLET_HALF * w,
                s.y * h - h * 0.012f,
                s.x * w + Space.BULLET_HALF * w,
                s.y * h + h * 0.012f,
                p
            )
        }

        // 玩家飞船：一个梯形（三角上尖）
        val sx = g.shipX * w
        val sy = Space.SHIP_Y * h
        val hw = Space.SHIP_HALF * w
        val path = android.graphics.Path()
        path.moveTo(sx, sy - h * 0.045f)
        path.lineTo(sx + hw, sy + h * 0.020f)
        path.lineTo(sx - hw, sy + h * 0.020f)
        path.close()
        p.color = Palette.p("#6FA8F5")
        canvas.drawPath(path, p)

        // 顶部状态
        p.color = Palette.p("#F2F1F5")
        p.textSize = w * 0.042f
        p.textAlign = Paint.Align.LEFT
        p.isFakeBoldText = true
        canvas.drawText("${g.score}", w * 0.04f, w * 0.075f, p)

        p.textAlign = Paint.Align.RIGHT
        p.color = Palette.p("#E0574F")
        canvas.drawText("♥".repeat(g.lives.coerceAtLeast(0)), w * 0.96f, w * 0.075f, p)
        p.isFakeBoldText = false
        p.textAlign = Paint.Align.LEFT
    }
}
