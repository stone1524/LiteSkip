package com.litejump.app.rules

/** 导入合并的纯逻辑, 与存储无关, 便于单元测试 */
object RuleMerger {

    /** 导入规则条数上限: 防止恶意文件塞入海量规则拖慢扫描 */
    const val MAX_RULES = 500

    /** 单条规则关键词数上限 */
    const val MAX_KEYWORDS_PER_RULE = 20

    /** 单个关键词长度上限 */
    const val MAX_KEYWORD_LENGTH = 40

    /** 控件ID长度上限 */
    const val MAX_VIEWID_LENGTH = 200

    internal fun isUsable(rule: Rule) = rule.id.isNotBlank() &&
        (rule.keywords.any { it.isNotBlank() } || !rule.viewId.isNullOrBlank()) &&
        (rule.type == RuleType.SPLASH || rule.type == RuleType.CONFIRM || !rule.packageName.isNullOrBlank())

    /**
     * 输入加固: 去空白、去重、截断超长字段、丢弃无效规则(无关键词且无控件ID)、限制总量。
     * 所有外来规则(导入文件)必须先过这里。
     */
    fun sanitize(incoming: List<Rule>): List<Rule> = incoming.asSequence()
        .map { r ->
            r.copy(
                keywords = r.keywords.asSequence()
                    .map { it.trim().take(MAX_KEYWORD_LENGTH) }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(MAX_KEYWORDS_PER_RULE)
                    .toList(),
                viewId = r.viewId?.trim()?.take(MAX_VIEWID_LENGTH)?.takeIf { it.isNotEmpty() },
            )
        }
        .filter(::isUsable)
        .take(MAX_RULES)
        .toList()

    /**
     * 把导入的规则合并进已有列表: 先 sanitize 加固, 再跳过与已有规则内容重复的项,
     * ID 冲突时按位置改名。返回"需要追加"的部分, 不改动 existing。
     */
    fun merge(existing: List<Rule>, incoming: List<Rule>, takenIds: Set<String>): List<Rule> {
        val valid = sanitize(incoming)
        if (valid.isEmpty()) return emptyList()
        val usedIds = existing.mapTo(takenIds.toMutableSet()) { it.id }
        val usedSignatures = existing.mapTo(mutableSetOf()) { it.contentSignature() }
        return valid.mapIndexedNotNull { index, rule ->
            if (!usedSignatures.add(rule.contentSignature())) return@mapIndexedNotNull null
            if (usedIds.add(rule.id)) return@mapIndexedNotNull rule
            var suffix = index
            var id: String
            do {
                id = "imp_${suffix++}_${rule.id}"
            } while (!usedIds.add(id))
            rule.copy(id = id)
        }
    }

    /** 内容签名(与 ID/label 无关), 用于识别重复导入 */
    private fun Rule.contentSignature(): Rule = copy(id = "", label = null)
}
