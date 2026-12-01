package com.qr2017.game.core

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 震动与音效。
 *
 * 两件事都必须在**每次触发时**读设置，不能缓存成字段 ——
 * 用户在「我的」里关掉音效后回到游戏，缓存住的话还会继续响。
 */
class Fx(private val ctx: Context) {

    private val prefs by lazy { Prefs(ctx) }

    private var tone: ToneGenerator? = null
    private var toneFailed = false

    /**
     * 短震一下。
     *
     * 15ms 是"感觉得到但不烦人"的量级；震动时长写成常量，
     * 是因为不同游戏需要的是同一档强度的反馈，而不是各自调一个数。
     */
    fun buzz(ms: Long = 15) {
        if (!prefs.vibrate) return
        runCatching {
            val v = vibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    private fun vibrator(): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    /**
     * 提示音。三种音高足够区分"吃到/得分/结束"。
     *
     * 用 ToneGenerator 而不是 SoundPool + 音频文件：省掉几个几十 KB 的资源，
     * 也不用管加载失败。音色朴素，但这是个像素风小游戏，够用。
     */
    fun beep(kind: Kind) {
        if (!prefs.sound || toneFailed) return
        runCatching {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 70).also { tone = it }
            t.startTone(kind.tone, kind.ms)
        }.onFailure {
            // 某些设备没有可用音频通道，标记后不再尝试，避免每次操作都抛一次
            toneFailed = true
        }
    }

    enum class Kind(val tone: Int, val ms: Int) {
        EAT(ToneGenerator.TONE_PROP_BEEP, 60),
        SCORE(ToneGenerator.TONE_PROP_BEEP2, 90),
        OVER(ToneGenerator.TONE_PROP_NACK, 200)
    }

    fun release() {
        runCatching { tone?.release() }
        tone = null
    }
}