package com.litejump.app.rules

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRulesTest {
    private val splash = Rule("builtin_splash_global", RuleType.SPLASH, listOf("跳过"))
    private val confirm = Rule("builtin_confirm_global", RuleType.CONFIRM, listOf("坚持跳过"))
    private val global = listOf(splash, confirm)
    private val base = EffectiveRules(
        true, RuleFile(global = global), emptySet(), emptySet(), emptyList(),
        smartApps = setOf("app"),
    )
    private val key = stringPreferencesKey("custom_rules_json")

    @Test
    fun pauseExcludesAllTypesWithoutAffectingOtherApps() {
        val local = RuleType.entries.map { Rule(it.name, it, listOf("X"), packageName = "app") }
        val paused = base.copy(customRules = local, pausedApps = setOf("app"))
        assertTrue(paused.rulesFor("app").isEmpty())
        assertFalse(paused.hasRuleFor("app") { true })
        assertFalse(paused.smartEnabledFor("app"))
        assertEquals(global, paused.rulesFor("other"))
        assertEquals(local, paused.copy(pausedApps = emptySet(), splashBlacklist = setOf("app")).rulesFor("app"))
    }

    @Test
    fun smartRequiresExplicitOptInAndAnEnabledGlobalSplashRule() {
        assertEquals(global, base.rulesFor("app"))
        assertTrue(base.smartEnabledFor("app"))
        assertFalse(base.smartEnabledFor("other"))
        assertFalse(base.copy(masterEnabled = false).smartEnabledFor("app"))
        assertFalse(base.copy(splashBlacklist = setOf("app")).smartEnabledFor("app"))
        assertFalse(base.copy(builtinDisabled = setOf(splash.id)).smartEnabledFor("app"))
        assertTrue(base.copy(builtinDisabled = setOf(confirm.id)).smartEnabledFor("app"))
        assertFalse(base.copy(builtinRules = RuleFile()).smartEnabledFor("app"))
    }

    @Test
    fun confirmCorrectionPreservesSplashAndHidesEvenCustomGlobalConfirms() {
        val fix = confirm.copy(id = "fix", packageName = "app", overridesGlobal = true)
        val other = confirm.copy(id = "other")
        val rules = base.copy(customRules = listOf(fix, other))
        assertEquals(listOf(splash, fix), rules.rulesFor("app"))
        assertEquals(global + other, rules.rulesFor("other"))
        assertFalse(rules.hasRuleFor("app") { it.type == RuleType.CONFIRM && it.packageName == null })
        assertTrue(rules.hasRuleFor("app") { it == fix })
        assertTrue(rules.smartEnabledFor("app"))
    }

    @Test
    fun removingTheLastSplashCorrectionRestoresGlobalAndSmart() {
        val fix = splash.copy(id = "fix", packageName = "app", overridesGlobal = true)
        val rules = base.copy(customRules = listOf(fix))
        assertEquals(listOf(confirm, fix), rules.rulesFor("app"))
        assertFalse(rules.smartEnabledFor("app"))
        val restored = rules.copy(customRules = emptyList())
        assertTrue(restored.smartEnabledFor("app"))
        assertEquals(global, restored.rulesFor("app"))
    }

    @Test
    fun correctionAndEditPreservePriorityAndAllAppPreferences() {
        val paused = stringSetPreferencesKey("paused_apps")
        val smart = stringSetPreferencesKey("smart_apps")
        val blocked = stringSetPreferencesKey("splash_blacklist")
        val p = mutablePreferencesOf(paused to setOf("app"), smart to setOf("app"), blocked to setOf("other"))
        val first = confirm.copy(id = "first", packageName = "app")
        val second = splash.copy(id = "second", packageName = "app")
        RuleRepository.saveCustom(p, first, "app")
        RuleRepository.saveCustom(p, second, "other")
        val edited = first.copy(keywords = listOf("放弃"))
        RuleRepository.saveCustom(p, edited)
        assertEquals(listOf(edited.copy(overridesGlobal = true), second), RuleRepository.parseImport(p[key]!!))
        assertEquals(setOf("app"), p[paused])
        assertEquals(setOf("app"), p[smart])
        assertEquals(setOf("other"), p[blocked])
    }

    @Test
    fun legacyAndImportedRulesNeverReuseReservedIds() {
        val old = """[{"id":"smart_splash","type":"SPLASH","keywords":["旧"]}]"""
        val p = mutablePreferencesOf(key to old)
        val incoming = global + splash.copy(id = "smart_splash", keywords = listOf("新"))
        assertEquals(3, RuleRepository.mergeImport(p, incoming))
        assertEquals(0, RuleRepository.mergeImport(p, incoming))
        val saved = RuleRepository.parseImport(p[key]!!)
        assertEquals(4, saved.map { it.id }.distinct().size)
        assertTrue(saved.none { it.id in setOf("smart_splash", splash.id, confirm.id) })
        assertFalse(saved.first().overridesGlobal)
    }
}
