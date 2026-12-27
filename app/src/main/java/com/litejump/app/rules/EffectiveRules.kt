package com.litejump.app.rules

/**
 * 一次扫描的生效规则快照: 由 RuleRepository 组装, 引擎只消费不回查。
 * 独立成类型使引擎与仓库实现解耦, 也让生效逻辑可以直接单测。
 */
data class EffectiveRules(
    val masterEnabled: Boolean,
    val builtinRules: RuleFile,
    val builtinDisabled: Set<String>,
    val splashBlacklist: Set<String>,
    val customRules: List<Rule>,
    val toastEnabled: Boolean = true,
    val pausedApps: Set<String> = emptySet(),
    val smartApps: Set<String> = emptySet(),
) {
    // 快照只在设置变更时重建。没有专属规则的应用直接复用全局列表。
    private val enabled = if (!masterEnabled) emptyList() else
        (builtinRules.global + builtinRules.apps).filterNot { it.id in builtinDisabled } + customRules
    private val global = enabled.filter { it.isGlobal() }
    private val globalFirst = global.indices.all { enabled[it] === global[it] }
    private val local = enabled.filter { it.packageName != null }.groupBy { it.packageName }
    private val overridden = enabled.filter { it.overridesGlobal && it.packageName != null }
        .groupBy({ it.packageName }, { it.type })
    private val builtinSplashEnabled = builtinRules.global.any {
        it.type == RuleType.SPLASH && it.packageName == null && it.id !in builtinDisabled
    }

    private fun Rule.isGlobal() =
        packageName == null && (type == RuleType.SPLASH || type == RuleType.CONFIRM)

    /** 在取得无障碍窗口之前筛掉没有候选规则的事件。 */
    fun hasRuleFor(packageName: String, eligible: (Rule) -> Boolean): Boolean {
        if (packageName in pausedApps) return false
        val replaced = overridden[packageName].orEmpty()
        return (packageName !in splashBlacklist && global.any { it.type !in replaced && eligible(it) }) ||
            local[packageName].orEmpty().any(eligible)
    }

    fun smartEnabledFor(pkg: String): Boolean =
        masterEnabled && builtinSplashEnabled && pkg in smartApps &&
            pkg !in pausedApps && pkg !in splashBlacklist && RuleType.SPLASH !in overridden[pkg].orEmpty()

    /** 保留内置和自定义规则的原始优先级。排除名单只影响全局规则。 */
    fun rulesFor(packageName: String): List<Rule> {
        if (packageName in pausedApps) return emptyList()
        val specific = local[packageName].orEmpty()
        if (global.isEmpty() || packageName in splashBlacklist) return specific
        if (specific.isEmpty()) return global
        val replaced = overridden[packageName].orEmpty()
        if (globalFirst) {
            val applicable = if (replaced.isEmpty()) global else global.filterNot { it.type in replaced }
            return applicable + specific
        }
        return enabled.filter { it.packageName == packageName || (it.isGlobal() && it.type !in replaced) }
    }
}
