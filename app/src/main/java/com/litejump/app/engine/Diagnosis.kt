package com.litejump.app.engine

import com.litejump.app.rules.EffectiveRules
import com.litejump.app.rules.RuleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 只报告在所选应用实际观察到的事实，不保存节点、窗口标题、按钮文字或截图。 */
internal enum class Finding(val priority: Int = 0) {
    DISCONNECTED, MASTER_OFF, PAUSED, EXCLUDED, NO_SPLASH_RULE, LAUNCH_FAILED,
    WAITING, NO_EVENT,
    OUTSIDE_WINDOW(1), NO_WINDOW(2), OTHER_RULE(3), NO_CONTROLS(3), NO_MATCH(4),
    SMART_UNCONFIRMED(5), NOT_ACTIONABLE(6), STALE(7), ACTION_FAILED(8),
    CLICKED(9), SMART_CLICKED(9),
}

internal fun configurationIssue(pkg: String, snapshot: EffectiveRules, connected: Boolean): Finding? = when {
    !connected -> Finding.DISCONNECTED
    !snapshot.masterEnabled -> Finding.MASTER_OFF
    pkg in snapshot.pausedApps -> Finding.PAUSED
    snapshot.hasRuleFor(pkg) { it.type == RuleType.SPLASH } -> null
    pkg in snapshot.splashBlacklist -> Finding.EXCLUDED
    else -> Finding.NO_SPLASH_RULE
}

/** 以最有用的证据作为结论，避免后续空白帧覆盖真实的点击失败。 */
internal data class DiagnosisResult(val pkg: String, val finding: Finding, val running: Boolean) {
    fun observe(source: String, next: Finding): DiagnosisResult {
        if (!running || source != pkg || next.priority <= finding.priority) return this
        return copy(finding = next, running = next != Finding.CLICKED && next != Finding.SMART_CLICKED)
    }

    fun finish() = copy(
        finding = if (finding == Finding.WAITING) Finding.NO_EVENT else finding,
        running = false,
    )
}

/** UI 与服务都从主线程调用。仅手动发起的诊断会有计时任务。 */
internal object Diagnosis {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _result = MutableStateFlow<DiagnosisResult?>(null)
    val result: StateFlow<DiagnosisResult?> = _result
    private var timer: Job? = null

    fun start(pkg: String, issue: Finding?) {
        timer?.cancel()
        _result.value = DiagnosisResult(pkg, issue ?: Finding.WAITING, issue == null)
        timer = scope.launch {
            delay(10_000L)
            _result.value = _result.value?.finish()
            delay(5 * 60_000L)
            _result.value = null
        }
    }

    fun watching(pkg: String): Boolean {
        val current = _result.value ?: return false
        return current.running && current.pkg == pkg
    }

    fun observe(pkg: String, finding: Finding) {
        val current = _result.value ?: return
        _result.value = current.observe(pkg, finding)
    }

    fun clear() {
        timer?.cancel()
        timer = null
        _result.value = null
    }
}
