package com.litejump.app.engine

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import com.litejump.app.R
import com.litejump.app.rules.Rule
import com.litejump.app.rules.RuleRepository
import com.litejump.app.rules.RuleType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 状态和调度归主线程所有。后台只读本轮的规则、冷却键和窗口节点。 */
class SkipService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: SkipService? = null
            private set

        private val _connection = MutableStateFlow(false)
        val connection: StateFlow<Boolean> = _connection
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val schedule = ScanSchedule()
    private var session: WindowSession? = null
    private var scanJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connection.value = true
        toastPublic(getString(R.string.toast_service_on))
        // 冷启动时先等本机设置就绪，避免瞬间启用用户已关闭的规则。
        scope.launch {
            RuleRepository.ready.first { it }
            session?.let { requestScan(it, 80L) }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || instance !== this) return
        val pkg = event.packageName?.toString() ?: return
        val stateChanged = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!stateChanged && event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
        if (pkg == packageName) {
            if (stateChanged) clearSession()
            return
        }
        if (session?.pkg != pkg) {
            // 后台窗口的内容变化不替换当前前台会话。
            if (!stateChanged && session != null) return
            clearSession()
            session = WindowSession(pkg)
        }
        val current = session ?: return
        if (stateChanged) current.windowChanged(event.className?.toString(), SystemClock.elapsedRealtime())
        if (Diagnosis.watching(pkg)) {
            val now = SystemClock.elapsedRealtime()
            if (!RuleRepository.snapshot().hasRuleFor(pkg) { it.type == RuleType.SPLASH && current.eligible(it, now) }) {
                Diagnosis.observe(pkg, Finding.OUTSIDE_WINDOW)
            }
        }
        requestScan(current, if (stateChanged) 80L else 150L)
    }

    private fun clearSession() {
        handler.removeCallbacks(runScan)
        schedule.discardPending()
        session = null
        scanJob?.cancel()
        scanJob = null
    }

    private fun requestScan(current: WindowSession, delayMs: Long) {
        val snapshot = RuleRepository.snapshot()
        if (!snapshot.masterEnabled) return
        val now = SystemClock.elapsedRealtime()
        if (!snapshot.hasRuleFor(current.pkg) { current.eligible(it, now) }) {
            current.smart.reset()
            return
        }
        val deadline = SystemClock.uptimeMillis() + delayMs
        if (schedule.request(deadline)) {
            handler.removeCallbacks(runScan)
            handler.postAtTime(runScan, deadline)
        }
    }

    private val runScan = Runnable { startScan() }

    private fun startScan() {
        schedule.begin()
        scanJob = scope.launch {
            try {
                session?.let { scan(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IllegalStateException) {
                // 切换应用或解绑服务时，系统可能已回收这一轮的节点。
                session?.let { Diagnosis.observe(it.pkg, Finding.STALE) }
            } finally {
                schedule.finish()?.let { handler.postAtTime(runScan, it) }
            }
        }
    }

    private suspend fun scan(current: WindowSession) {
        val snapshot = RuleRepository.snapshot()
        val now = SystemClock.elapsedRealtime()
        val rules = snapshot.rulesFor(current.pkg).filter { current.eligible(it, now) }
        if (rules.isEmpty()) {
            current.smart.reset()
            Diagnosis.observe(current.pkg, Finding.OUTSIDE_WINDOW)
            return
        }
        val cooldown = current.cooldownKeys(now)
        val smartEnabled = snapshot.smartEnabledFor(current.pkg) && current.inSplashWindow(now)
        val scan = withContext(Dispatchers.Default) {
            findTarget(current.pkg, rules, cooldown, smartEnabled)
        }

        // 后台不访问会话。回到主线程后先检查规则和窗口是否仍然有效。
        if (instance !== this || current !== session) return
        if (snapshot !== RuleRepository.snapshot()) {
            current.smart.reset()
            Diagnosis.observe(current.pkg, Finding.STALE)
            return
        }
        val checkedAt = SystemClock.elapsedRealtime()
        val frame = scan.smartFrame
        val target = when {
            scan.target != null -> {
                current.smart.reset()
                scan.target
            }
            frame != null && current.inSplashWindow(checkedAt) -> frame.resolve(current.smart, checkedAt)
            else -> {
                current.smart.reset()
                null
            }
        }
        if (target == null) {
            if (rules.any { it.type == RuleType.SPLASH }) {
                val finding = if (current.smart.needsRescan) Finding.SMART_UNCONFIRMED else scan.finding
                Diagnosis.observe(current.pkg, finding)
            }
            if (current.requestSmartRetry(checkedAt)) requestScan(current, 500L)
            return
        }
        if (!current.eligible(target.rule, checkedAt)) {
            Diagnosis.observe(current.pkg, Finding.OUTSIDE_WINDOW)
            return
        }
        val type = target.rule.type
        val outcome = Matcher.click(this, current.pkg, target) {
            instance === this && session === current && snapshot === RuleRepository.snapshot() &&
                current.eligible(target.rule, SystemClock.elapsedRealtime())
        }
        if (type == RuleType.SPLASH) Diagnosis.observe(current.pkg, outcome)
        else if (rules.any { it.type == RuleType.SPLASH }) Diagnosis.observe(current.pkg, Finding.OTHER_RULE)
        if (outcome != Finding.CLICKED && outcome != Finding.SMART_CLICKED) return
        ClickLog.record(applicationContext, current.pkg, type, target.matchedText, target.rule.id)
        if (snapshot.toastEnabled) toastPublic(feedback(type))
        if (current !== session) return
        current.clicked(type, target.key, SystemClock.elapsedRealtime())
        // 手势回调前可能已经收到确认弹窗的事件，主动合并一次补扫。
        if (type == RuleType.SPLASH) requestScan(current, 80L)
    }

    private suspend fun findTarget(
        pkg: String, rules: List<Rule>, cooldown: Set<String>, smartEnabled: Boolean,
    ): Matcher.Scan {
        val primary = rootInActiveWindow ?: return Matcher.Scan(Finding.NO_WINDOW)
        if (primary.packageName?.toString() != pkg) return Matcher.Scan(Finding.NO_WINDOW)
        val frame = if (smartEnabled) SmartFrame.from(primary, pkg) else null
        val first = Matcher.find(primary, rules, cooldown, frame)
        if (first.target != null) return first

        // 独立焦点窗口的明确规则优先。无法确定前景窗口时不做智能推断。
        val appWindows = try {
            windows.orEmpty()
        } catch (_: Exception) {
            return first.copy(smartFrame = null)
        }
        var result = first
        for (window in appWindows) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION || window.id == primary.windowId) continue
            if (!window.isActive && !window.isFocused) continue
            result = result.copy(smartFrame = null)
            val root = window.root ?: continue
            if (root.packageName?.toString() != pkg) continue
            val extra = Matcher.find(root, rules, cooldown)
            if (extra.target != null) return extra
            if (extra.finding.priority > result.finding.priority) result = extra
        }
        return result
    }

    /** 取词与自动匹配复用同一遍历上限，不占用主线程。 */
    suspend fun captureNow() {
        val root = rootInActiveWindow
        if (root == null) {
            toastPublic(getString(R.string.toast_capture_no_window))
            return
        }
        val pkg = root.packageName?.toString()
        if (pkg == null || pkg == packageName) {
            toastPublic(getString(R.string.toast_capture_self))
            return
        }
        val items = withContext(Dispatchers.Default) { Matcher.collectClickable(root) }
        if (instance !== this || rootInActiveWindow?.windowId != root.windowId) return
        if (items.isEmpty()) {
            toastPublic(getString(R.string.toast_capture_empty))
            return
        }
        CaptureHub.publish(CaptureHub.Result(pkg, items.map { CaptureHub.Item(it.text, it.viewId) }))
        toastPublic(getString(R.string.toast_capture_done, items.size))
    }

    private fun feedback(type: RuleType): String = getString(
        when (type) {
            RuleType.SPLASH -> R.string.toast_skipped_splash
            RuleType.CONSENT -> R.string.toast_auto_consent
            RuleType.POPUP -> R.string.toast_closed_popup
            RuleType.CONFIRM -> R.string.toast_auto_confirm
        }
    )

    fun toastPublic(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    override fun onInterrupt() {
        clearSession()
    }

    private fun disconnect() {
        clearSession()
        scope.coroutineContext.cancelChildren()
        if (instance === this) {
            instance = null
            _connection.value = false
            Diagnosis.result.value?.takeIf { it.running }?.let { Diagnosis.start(it.pkg, Finding.DISCONNECTED) }
            CaptureScheduler.cancel()
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        scope.cancel()
        super.onDestroy()
    }
}
