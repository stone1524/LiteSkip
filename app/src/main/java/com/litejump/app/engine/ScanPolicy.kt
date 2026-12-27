package com.litejump.app.engine

import com.litejump.app.rules.Rule
import com.litejump.app.rules.RuleType

/** 仅由服务主线程更新。切换前台包时替换整个会话，使上个应用的扫描结果失效。 */
internal class WindowSession(val pkg: String) {
    val smart = SmartSkip()
    private var smartRetries = 0
    private var enteredAt: Long? = null
    private var activity: String? = null
    private var splashDone = false
    private var confirmUntil = 0L
    private val lastClicks = mutableMapOf<String, Long>()

    fun windowChanged(className: String?, now: Long) {
        // 同包的弹窗、面板变化不能不断延长开屏时间。
        if (enteredAt == null) enteredAt = now
        if (className != null) activity = className
    }

    fun inSplashWindow(now: Long) =
        !splashDone && enteredAt?.let { now - it in 0L until 5_000L } == true

    /** 只对存在候选的窗口补扫，普通事件仍由原调度器合并。 */
    fun requestSmartRetry(now: Long): Boolean {
        if (!inSplashWindow(now) || !smart.needsRescan || smartRetries >= 3) return false
        smartRetries++
        return true
    }

    fun eligible(rule: Rule, now: Long): Boolean {
        if (rule.activityName != null && rule.activityName != activity) return false
        return when (rule.type) {
            RuleType.SPLASH -> inSplashWindow(now)
            RuleType.CONFIRM -> now < confirmUntil
            RuleType.CONSENT, RuleType.POPUP -> true
        }
    }

    fun cooldownKeys(now: Long): Set<String> {
        lastClicks.entries.removeAll { now - it.value >= 4_000L }
        return lastClicks.keys.toSet()
    }

    fun clicked(type: RuleType, key: String, now: Long) {
        lastClicks[key] = now
        when (type) {
            RuleType.SPLASH -> {
                smart.reset()
                splashDone = true
                confirmUntil = now + 3_500L
            }
            RuleType.CONFIRM -> confirmUntil = 0L
            else -> Unit
        }
    }
}

/** 按最早截止时间合并连续事件。运行期间只保留一轮待处理的补扫。 */
internal class ScanSchedule {
    var dueAt: Long? = null
        private set
    private var running = false

    fun request(deadline: Long): Boolean {
        if (deadline >= (dueAt ?: Long.MAX_VALUE)) return false
        dueAt = deadline
        return !running
    }

    fun begin() {
        dueAt = null
        running = true
    }

    fun finish(): Long? {
        running = false
        return dueAt
    }

    fun discardPending() {
        dueAt = null
    }
}
