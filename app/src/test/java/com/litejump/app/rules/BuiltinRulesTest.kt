package com.litejump.app.rules

import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltinRulesTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun loadBuiltin(): RuleFile {
        val asset = File("src/main/assets/rules.json")
        return json.decodeFromString<RuleFile>(asset.readText())
    }

    @Test
    fun packagedRulesDecodeWithBothGlobalActions() {
        val rules = loadBuiltin()
        assertEquals(listOf(RuleType.SPLASH, RuleType.CONFIRM), rules.global.map { it.type })
    }

    @Test
    fun acceptsDocumentedLowercaseAndKeepsLegacyExportNames() {
        val documented = """[
            {"id":"a","type":"consent","packageName":"com.example","keywords":["同意"],"matchMode":"equals"},
            {"id":"b","type":"popup","packageName":"com.example","keywords":["关闭"],"matchMode":"contains"}
        ]"""
        val rules = json.decodeFromString<List<Rule>>(documented)
        assertEquals(RuleType.CONSENT, rules[0].type)
        assertEquals(MatchMode.EQUALS, rules[0].matchMode)
        assertEquals(RuleType.POPUP, rules[1].type)
        assertEquals(MatchMode.CONTAINS, rules[1].matchMode)
        val saved = json.encodeToString(rules)
        assertTrue(saved.contains("\"type\":\"CONSENT\""))
        assertTrue(saved.contains("\"matchMode\":\"CONTAINS\""))
        assertEquals(rules, json.decodeFromString<List<Rule>>(saved))
    }

    @Test
    fun splashAcceptsOnlyLabelsAndOptionalTimers() {
        val rule = loadBuiltin().global.single { it.type == RuleType.SPLASH }
        for (text in listOf("跳过", "跳過", " 跳过广告 ", "跳过 5", "5s 跳过", "跳过（3秒）",
            "3 秒｜跳過廣告", "跳过 | 2S", "Skip", "SKIP AD", "Skip ads (4s)", "3s · Skip Ad")) {
            assertTrue(text, TextMatcher.hits(rule, text))
        }
        for (text in listOf("跳过此步", "坚持跳过", "仍然跳过", "不跳过", "Skip intro", "Skipper",
            "5秒后可跳过", "Skip in 5s", "跳过 2026", "跳过(3s)并领取", "5s", "跳过 |")) {
            assertFalse(text, TextMatcher.hits(rule, text))
        }
    }

    @Test
    fun confirmRequiresTheWholeButtonLabel() {
        val rule = loadBuiltin().global.single { it.type == RuleType.CONFIRM }
        assertTrue(TextMatcher.hits(rule, " 坚持跳过 "))
        assertTrue(TextMatcher.hits(rule, "放弃奖励"))
        assertFalse(TextMatcher.hits(rule, "是否确认放弃奖励？"))
        assertFalse(TextMatcher.hits(rule, "不放弃奖励"))
    }

    @Test
    fun oldCustomSplashContainsKeepsSubstringBehavior() {
        val rule = json.decodeFromString<Rule>(
            """{"id":"old","type":"SPLASH","matchMode":"CONTAINS","keywords":["跳过"]}"""
        )
        assertTrue(TextMatcher.hits(rule, "跳过此步"))
    }
}
