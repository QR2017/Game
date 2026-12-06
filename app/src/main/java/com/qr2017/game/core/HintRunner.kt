package com.qr2017.game.core

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * 后台算提示的调度器。
 *
 * ## 为什么需要它
 *
 * 提示要跑搜索（推箱子 BFS 最多见过 20 万状态），**不能在主线程算**。
 * 但每个 Activity 各写一遍「线程池 + 排队合并 + 结果代号校验」，
 * 五份代码里迟早有一份写漏一处 —— 漏掉代号校验那次，
 * 玩家换了题还会看到上一题的提示。
 *
 * ## 三条约定
 *
 * 1. **单线程排队**：1 核机器上并发搜索只会互相拖慢、叠内存。
 * 2. **请求合并**：玩家连点/连拖时，只保留最后一次；
 *    前一次算完发现又有新请求，就按**最新**局面重算，而不是把旧结果再贴一遍。
 * 3. **结果代号**：算完回到主线程先比对代号，对不上直接丢弃。
 *    换局、关提示、又改了盘面，都靠 [invalidate] 把在途结果作废。
 *
 * 泛型是因为五个游戏返回的东西各不相同（提示对象、边下标、方向……）。
 */
class HintRunner<T>(threadName: String) {

    private val main = Handler(Looper.getMainLooper())

    private val exec = Executors.newSingleThreadExecutor { r ->
        Thread(r, threadName).apply { isDaemon = true }
    }

    private var busy = false
    private var pending = false
    private var gen = 0

    private var lastCompute: (() -> T?)? = null
    private var lastCallback: ((T?) -> Unit)? = null

    /** 把在途结果作废。换题、关提示、清空盘面时调。 */
    fun invalidate() {
        gen++
    }

    /**
     * 请求一次提示。
     *
     * @param compute 在后台线程执行，**必须只读快照**，不能读正在被 UI 改的模型
     * @param onResult 回主线程执行，且只在结果仍然有效时调用
     */
    fun request(compute: () -> T?, onResult: (T?) -> Unit) {
        lastCompute = compute
        lastCallback = onResult

        if (busy) {
            pending = true
            return
        }
        busy = true
        pending = false
        val g = ++gen

        exec.execute {
            // 抛异常一律当「算不出来」处理：不能把整个 App 带崩，
            // 更不能让 busy 永远卡住（那会让提示按钮从此没反应）。
            // 注意 null 是**合法答案**（= 这局走不通 / 给不出提示），
            // 一定要回调出去，不能用 `result != null` 滤掉。
            val result: T? = try {
                compute()
            } catch (e: Throwable) {
                null
            }
            main.post {
                busy = false
                if (g == gen) onResult(result)
                // 排队的那次现在补上：按最新局面重算
                if (pending) {
                    pending = false
                    val c = lastCompute
                    val cb = lastCallback
                    if (c != null && cb != null) request(c, cb)
                }
            }
        }
    }

    /** Activity 销毁时必须调：线程里捕获了 this，不关就泄漏。 */
    fun shutdown() {
        exec.shutdownNow()
    }
}
