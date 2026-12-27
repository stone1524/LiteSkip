package com.litejump.app.engine

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.litejump.app.rules.Rule
import com.litejump.app.rules.RuleType

private fun AccessibilityNodeInfo.box(): SmartSkip.Box {
    val rect = Rect().also(::getBoundsInScreen)
    return SmartSkip.Box(rect.left, rect.top, rect.right, rect.bottom)
}

/** 一轮扫描内暂存节点，跨轮只由 SmartSkip 保存位置和数字。 */
internal class SmartFrame private constructor(
    private val pkg: String,
    private val windowId: Int,
    private val screen: SmartSkip.Box,
) {
    private val buttonNodes = mutableListOf<AccessibilityNodeInfo>()
    private val buttons = mutableListOf<SmartSkip.Candidate>()
    private val timerNodes = mutableListOf<AccessibilityNodeInfo>()
    private val timers = mutableListOf<SmartSkip.Candidate>()
    private var overflow = false

    fun collect(node: AccessibilityNodeInfo, text: String?, description: String?) {
        if (overflow || node.windowId != windowId || node.packageName?.toString() != pkg) return
        val numeric = SmartSkip.isTimer(text) || SmartSkip.isTimer(description)
        if (!numeric && (!node.isClickable || !text.isNullOrBlank() ||
                !description.isNullOrBlank() || node.viewIdResourceName == null)) return
        val candidate = SmartSkip.Candidate(node.box(), text, description, node.viewIdResourceName)
        if (node.isClickable) {
            if (!SmartSkip.isCorner(screen, candidate.bounds) || !SmartSkip.isCandidate(candidate)) return
            buttons += candidate
            buttonNodes += node
        } else {
            timers += candidate
            timerNodes += node
        }
        // 复杂列表或多个候选无需继续收集，也不能截断后当作唯一目标。
        overflow = buttons.size > 1 || timers.size > 16
    }

    fun resolve(tracker: SmartSkip, now: Long): Matcher.Target? {
        if (overflow) {
            tracker.reset()
            return null
        }
        val frame = SmartSkip.Frame(windowId, screen, buttons, timers)
        val index = tracker.observe(frame, now, enabled = true, inSplashWindow = true) ?: return null
        val candidate = buttons[index]
        val timer = tracker.matchedTimerIndex
        val proof = SmartProof(screen, candidate, timer?.let { timers[it] }, timer?.let { timerNodes[it] })
        val rule = Rule("smart_splash", RuleType.SPLASH, emptyList(), packageName = pkg)
        val label = candidate.viewId ?: candidate.text ?: candidate.description.orEmpty()
        val bounds = with(candidate.bounds) { Rect(left, top, right, bottom) }
        return Matcher.Target(buttonNodes[index], rule, label, bounds, proof)
    }

    companion object {
        fun from(root: AccessibilityNodeInfo, pkg: String): SmartFrame? {
            val window = root.window ?: return null
            if (!window.isActive || !window.isFocused || window.type != AccessibilityWindowInfo.TYPE_APPLICATION) return null
            return SmartFrame(pkg, root.windowId, root.box())
        }
    }
}

internal class SmartProof(
    private val screen: SmartSkip.Box,
    private val button: SmartSkip.Candidate,
    private val timer: SmartSkip.Candidate?,
    private val timerNode: AccessibilityNodeInfo?,
) {
    fun valid(active: AccessibilityNodeInfo, node: AccessibilityNodeInfo, pkg: String): Boolean {
        if (active.windowId != node.windowId || active.box() != screen) return false
        val window = active.window ?: return false
        if (!window.isActive || !window.isFocused || window.type != AccessibilityWindowInfo.TYPE_APPLICATION) return false
        if (!unchanged(node, button, active.windowId, pkg, clickable = true)) return false
        if (timer == null) return true
        return timerNode != null && unchanged(timerNode, timer, active.windowId, pkg, clickable = false)
    }

    private fun unchanged(
        node: AccessibilityNodeInfo, sample: SmartSkip.Candidate, windowId: Int, pkg: String, clickable: Boolean,
    ): Boolean {
        if (!node.refresh() || !node.isVisibleToUser || !node.isEnabled || node.isEditable || node.isPassword) return false
        return node.windowId == windowId && node.packageName?.toString() == pkg &&
            node.isClickable == clickable && node.viewIdResourceName == sample.viewId &&
            node.box() == sample.bounds && node.text?.toString() == sample.text &&
            node.contentDescription?.toString() == sample.description
    }
}
