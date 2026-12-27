package com.litejump.app.engine

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.MainThread

/** 取词中枢: 服务抓取的结果放在这里, UI 回到前台时消费 */
object CaptureHub {

    /** 屏幕文字属于敏感内容: 超过此时长未被消费就自动丢弃 */
    private const val STALE_MS = 10 * 60_000L

    data class Item(val text: String, val viewId: String?)

    data class Result(val packageName: String, val items: List<Item>, val createdAt: Long = SystemClock.elapsedRealtime())

    private val handler = Handler(Looper.getMainLooper())
    private var pendingResult: Result? = null
    private val expire = Runnable { pendingResult = null }

    /** 深度睡眠会推迟 Handler 回调，消费前另查经过的实际时间。 */
    @MainThread
    fun consume(): Result? {
        val result = pendingResult ?: return null
        handler.removeCallbacks(expire)
        pendingResult = null
        return result.takeIf { SystemClock.elapsedRealtime() - it.createdAt < STALE_MS }
    }

    @MainThread
    fun publish(result: Result) {
        handler.removeCallbacks(expire)
        pendingResult = result
        handler.postDelayed(expire, STALE_MS)
    }
}
