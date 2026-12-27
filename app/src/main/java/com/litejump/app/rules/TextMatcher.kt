package com.litejump.app.rules

/** 纯文本匹配逻辑, 与 Android 框架无关, 便于单元测试 */
object TextMatcher {
    private const val SECONDS = """[0-9]{1,2}(?:\s*[sS秒])?"""
    private const val TIMER = """(?:$SECONDS|\(\s*$SECONDS\s*\)|（\s*$SECONDS\s*）)"""
    private val beforeLabel = Regex("""$TIMER\s*(?:[|｜·]\s*)?""")
    private val afterLabel = Regex("""(?:\s*[|｜·])?\s*$TIMER""")

    fun hits(rule: Rule, text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || rule.keywords.isEmpty()) return false
        return when (rule.matchMode) {
            MatchMode.CONTAINS -> rule.keywords.any { t.contains(it, ignoreCase = true) }
            MatchMode.EQUALS -> rule.keywords.any { t.equals(it, ignoreCase = true) }
            MatchMode.COUNTDOWN -> rule.keywords.any { matchesCountdown(t, it) }
        }
    }

    // 仅在关键词出现在一端时检查另一端的短计时串。拒绝“跳过此步”“坚持跳过”等句子。
    private fun matchesCountdown(text: String, label: String): Boolean {
        val extra = text.length - label.length
        if (extra == 0) return text.equals(label, ignoreCase = true)
        if (extra !in 1..16 || label.isEmpty()) return false
        return when {
            text.startsWith(label, ignoreCase = true) -> afterLabel.matches(text.substring(label.length))
            text.endsWith(label, ignoreCase = true) -> beforeLabel.matches(text.substring(0, extra))
            else -> false
        }
    }
}
