package com.litejump.app.engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.litejump.app.rules.Rule
import com.litejump.app.rules.RuleType
import com.litejump.app.rules.TextMatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

/** 有界广度优先遍历。命中首个可用目标即停止，不在旧的界面上连续点击。 */
internal object Matcher {
    private const val MAX_DEPTH = 30
    private const val MAX_NODES = 4000

    data class Target(
        val node: AccessibilityNodeInfo,
        val rule: Rule,
        val matchedText: String,
        val bounds: Rect,
        val smartProof: SmartProof? = null,
    ) {
        // 冷却归属于本次前台会话，倒计时文字变化不应绕过冷却。
        val key = "${rule.id}|${bounds.centerX()},${bounds.centerY()}"
    }

    data class PickItem(val text: String, val viewId: String?)

    private suspend inline fun visit(root: AccessibilityNodeInfo, block: (AccessibilityNodeInfo) -> Unit): Boolean {
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var remaining = MAX_NODES - 1
        var complete = true
        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val (node, depth) = queue.removeFirst()
            if (readable(node)) block(node)
            val children = node.childCount
            if ((depth >= MAX_DEPTH && children > 0) || children > remaining) complete = false
            if (depth >= MAX_DEPTH || remaining == 0) continue
            val count = minOf(children, remaining)
            remaining -= count
            for (i in 0 until count) {
                coroutineContext.ensureActive()
                val child = node.getChild(i)
                if (child != null) queue.add(child to depth + 1) else complete = false
            }
        }
        return complete
    }

    private fun readable(node: AccessibilityNodeInfo) =
        node.isVisibleToUser && node.isEnabled && !node.isEditable && !node.isPassword

    data class Scan(
        val finding: Finding,
        val target: Target? = null,
        val smartFrame: SmartFrame? = null,
    )

    suspend fun find(
        root: AccessibilityNodeInfo, rules: List<Rule>, cooldown: Set<String>, smart: SmartFrame? = null,
    ): Scan {
        val bounds = Rect()
        var finding = Finding.NO_CONTROLS
        var explicitMatch = false
        val complete = visit(root) { node ->
            val text = node.text?.toString()
            val description = node.contentDescription?.toString()
            smart?.collect(node, text, description)
            if (finding == Finding.NO_CONTROLS &&
                (!text.isNullOrBlank() || !description.isNullOrBlank() || node.viewIdResourceName != null)
            ) finding = Finding.NO_MATCH
            for (rule in rules) {
                val hit = match(node, rule, text, description) ?: continue
                explicitMatch = true
                node.getBoundsInScreen(bounds)
                if (bounds.isEmpty || clickable(node) == null) {
                    if (rule.type == RuleType.SPLASH) finding = Finding.NOT_ACTIONABLE
                    break
                }
                val target = Target(node, rule, hit, bounds)
                if (target.key !in cooldown) return Scan(finding, target)
                break
            }
        }
        // 不完整的节点树无法确认唯一性，已有文字命中时也不退回推测点击。
        return Scan(finding, smartFrame = smart?.takeIf { complete && !explicitMatch })
    }

    suspend fun collectClickable(root: AccessibilityNodeInfo, cap: Int = 40): List<PickItem> {
        val out = mutableListOf<PickItem>()
        val seen = mutableSetOf<String>()
        visit(root) { node ->
            val text = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            if (text != null && text !in seen && clickable(node) != null) {
                seen.add(text)
                out += PickItem(text, node.viewIdResourceName)
                if (out.size >= cap) return out
            }
        }
        return out
    }

    private fun match(node: AccessibilityNodeInfo, rule: Rule, text: String?, description: String?): String? {
        rule.viewId?.let { want ->
            val actual = node.viewIdResourceName ?: return null
            if (actual != want && !actual.endsWith(":id/$want")) return null
        }
        return when {
            rule.keywords.isEmpty() -> rule.viewId
            text != null && TextMatcher.hits(rule, text) -> text
            description != null && TextMatcher.hits(rule, description) -> description
            else -> null
        }
    }

    private fun clickable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current = node
        for (depth in 0..2) {
            if (!readable(current)) return null
            if (current.isClickable) return current
            if (depth < 2) current = current.parent ?: return null
        }
        return null
    }

    private fun refreshedButton(pkg: String, target: Target): AccessibilityNodeInfo? {
        val node = target.node
        if (!node.refresh() || !readable(node) || node.packageName?.toString() != pkg) return null
        val hit = match(node, target.rule, node.text?.toString(), node.contentDescription?.toString())
        if (hit != target.matchedText) return null
        val bounds = Rect().also(node::getBoundsInScreen)
        if (bounds != target.bounds || bounds.isEmpty) return null
        return clickable(node)?.takeIf { it.windowId == node.windowId && it.packageName?.toString() == pkg }
    }

    /** 独立焦点窗口只走控件点击，活动窗口才允许手势兜底。 */
    suspend fun click(
        service: AccessibilityService, pkg: String, target: Target, stillEligible: () -> Boolean,
    ): Finding {
        val node = target.node
        val active = service.rootInActiveWindow ?: return Finding.STALE
        if (active.packageName?.toString() != pkg) return Finding.STALE
        target.smartProof?.let { proof ->
            // 智能候选只允许当前控件的标准点击，不点击父节点或屏幕坐标。
            if (!proof.valid(active, node, pkg) || !stillEligible()) return Finding.STALE
            return if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) Finding.SMART_CLICKED
                else Finding.ACTION_FAILED
        }
        if (active.windowId != node.windowId) {
            val window = node.window ?: return Finding.STALE
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isFocused) return Finding.STALE
        }
        val button = refreshedButton(pkg, target) ?: return Finding.STALE
        if (!stillEligible()) return Finding.STALE
        if (button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return Finding.CLICKED

        // 仅对仍在活动窗口中的目标补发手势。系统受理手势并不表示已完成。
        if (active.windowId != node.windowId || refreshedButton(pkg, target) == null) return Finding.STALE
        val current = service.rootInActiveWindow ?: return Finding.STALE
        if (current.windowId != node.windowId || current.packageName?.toString() != pkg) return Finding.STALE
        val bounds = target.bounds
        if (bounds.exactCenterX() < 0 || bounds.exactCenterY() < 0) return Finding.STALE
        val screen = Rect().also(current::getBoundsInScreen)
        if (!screen.contains(bounds.centerX(), bounds.centerY()) || !stillEligible()) return Finding.STALE
        val path = Path().apply { moveTo(bounds.exactCenterX(), bounds.exactCenterY()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 30))
            .build()
        val completed = withTimeoutOrNull(1_000L) {
            suspendCancellableCoroutine { continuation ->
                val callback = object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription) = continuation.resume(true)
                    override fun onCancelled(gestureDescription: GestureDescription) = continuation.resume(false)
                }
                if (!service.dispatchGesture(gesture, callback, null)) continuation.resume(false)
            }
        } ?: false
        return if (completed) Finding.CLICKED else Finding.ACTION_FAILED
    }
}
