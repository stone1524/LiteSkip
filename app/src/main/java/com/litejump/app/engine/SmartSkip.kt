package com.litejump.app.engine

import kotlin.math.abs

/** 每个前台会话独立使用。只有普通规则未命中，才传入当前活动窗口的候选。 */
internal class SmartSkip {
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
    }

    data class Candidate(
        val bounds: Box,
        val text: String? = null,
        val description: String? = null,
        val viewId: String? = null,
    )

    data class Frame(
        val windowId: Int,
        val screen: Box,
        val buttons: List<Candidate>,
        val timers: List<Candidate> = emptyList(),
    )

    // 跨帧不保留节点、页面文案或候选列表。排序变化时仍返回当前帧的下标。
    private data class Location(
        val windowId: Int, val screen: Box, val button: Box, val buttonId: String?,
        val timer: Box?, val timerId: String?,
    )
    private data class Sample(val location: Location, val seconds: Int, val time: Long)
    private var previous: Sample? = null
    val needsRescan get() = previous != null
    var matchedTimerIndex: Int? = null
        private set

    fun reset() {
        previous = null
        matchedTimerIndex = null
    }

    fun observe(frame: Frame, now: Long, enabled: Boolean, inSplashWindow: Boolean): Int? {
        val last = previous
        reset()
        if (!enabled || !inSplashWindow || frame.windowId < 0) return null
        val index = frame.buttons.indices.singleOrNull {
            val button = frame.buttons[it]
            isCorner(frame.screen, button.bounds) && isCandidate(button)
        } ?: return null

        val button = frame.buttons[index]
        val direct = button.countdown()
        var timerIndex: Int? = null
        for ((i, other) in frame.timers.withIndex()) {
            if (other.countdown() == null || !adjacent(frame.screen, button.bounds, other.bounds)) continue
            if (direct != null || timerIndex != null) return null
            timerIndex = i
        }
        val timer = timerIndex?.let { frame.timers[it] }
        val value = direct ?: timer?.countdown() ?: return null
        val location = Location(frame.windowId, frame.screen, button.bounds, button.viewId, timer?.bounds, timer?.viewId)
        if (last == null || last.location != location) {
            previous = Sample(location, value, now)
            return null
        }
        val elapsed = now - last.time
        if (elapsed !in 0L..1_600L) return null
        // 同秒的连续内容事件不能把计时起点不断向后推。
        if (value == last.seconds) previous = last
        if (elapsed < 300L || value != last.seconds - 1) return null
        matchedTimerIndex = timerIndex
        return index
    }

    companion object {
        private val skipId = Regex(
            """(?:(?:btn|tv|iv)_)?(?:skip_ad|ad_skip|splash_skip|skip_splash|splash_ad_skip)(?:_btn|_button)?""",
            RegexOption.IGNORE_CASE,
        )
        private val countdownId = Regex(
            """(?:(?:btn|tv|iv)_)?(?:(?:ad|splash|skip|ad_skip|skip_ad)_)?(?:count_?down|timer|skip)(?:_text|_btn|_view)?""",
            RegexOption.IGNORE_CASE,
        )

        fun isTimer(text: String?): Boolean = seconds(text) != null

        private fun seconds(text: String?): Int? {
            if (text == null || text.length !in 1..12) return null
            val label = text.trim()
            if (label.isEmpty()) return null
            val digits = when (label.last()) {
                's', 'S', '秒' -> label.dropLast(1).trimEnd()
                else -> label
            }
            return when {
                digits == "10" -> 10
                digits.length == 1 && digits[0] in '1'..'9' -> digits[0] - '0'
                else -> null
            }
        }

        private fun Candidate.countdown(): Int? {
            if (text.isNullOrBlank()) return seconds(description)
            val value = seconds(text) ?: return null
            return value.takeIf { description.isNullOrBlank() || seconds(description) == value }
        }

        fun isCandidate(candidate: Candidate): Boolean {
            // 已暴露控件 ID 时要求语义一致，避免把购物车数量或消息角标当成倒计时。
            val id = candidate.viewId?.substringAfterLast('/')
            if (candidate.countdown() != null) return id == null || countdownId.matches(id) || skipId.matches(id)
            if (!candidate.text.isNullOrBlank() || !candidate.description.isNullOrBlank()) return false
            return id != null && skipId.matches(id)
        }

        private fun smallAtTop(screen: Box, bounds: Box): Boolean {
            val unit = minOf(screen.width, screen.height)
            val minSize = maxOf(2, (unit * 0.01f).toInt())
            return unit > 0 && bounds.left >= screen.left && bounds.right <= screen.right &&
                bounds.top >= screen.top && bounds.bottom <= screen.top + screen.height * 0.2f &&
                bounds.width in minSize..(unit * 0.28f).toInt() && bounds.height in minSize..(unit * 0.14f).toInt()
        }

        fun isCorner(screen: Box, bounds: Box): Boolean =
            smallAtTop(screen, bounds) &&
                minOf(bounds.width, bounds.height) >= minOf(screen.width, screen.height) * 0.035f &&
                minOf(bounds.left - screen.left, screen.right - bounds.right) <= screen.width * 0.12f

        private fun adjacent(screen: Box, button: Box, timer: Box): Boolean {
            if (!smallAtTop(screen, timer)) return false
            val gap = maxOf(button.left - timer.right, timer.left - button.right)
            val deltaY = abs((button.top + button.bottom) - (timer.top + timer.bottom))
            return gap in 0..(minOf(screen.width, screen.height) * 0.06f).toInt() &&
                deltaY <= maxOf(button.height, timer.height)
        }
    }
}
