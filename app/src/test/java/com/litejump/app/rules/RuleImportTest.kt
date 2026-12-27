package com.litejump.app.rules

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleImportTest {
    @Test
    fun inputStopsOnTheFirstExcessByteEvenWhenTheStreamIsMuchLarger() {
        val max = RuleRepository.MAX_IMPORT_BYTES
        val stream = ByteArrayInputStream(ByteArray(max * 2))
        assertThrows(IllegalArgumentException::class.java) { RuleRepository.readImportText(stream) }
        assertEquals(max - 1, stream.available())
        assertEquals(max, RuleRepository.readImportText(ByteArray(max).inputStream()).length)
    }

    @Test
    fun recognizesBomBothLayoutsAndLegacyEnumValues() {
        val json = """[{"id":"1","type":"SPLASH","keywords":["跳过"]}]"""
        val text = RuleRepository.readImportText(("\uFEFF" + json).byteInputStream())
        assertEquals(json, text)
        val rule = RuleRepository.parseImport(text).single()
        assertEquals(rule, RuleRepository.parseImport("""{"apps":$json}""").single())
        assertEquals(rule, RuleRepository.parseImport("""{"global":$json}""").single())
        assertTrue(RuleRepository.parseImport("[]").isEmpty())
    }

    @Test
    fun unrelatedMalformedAndOversizedFilesAreNotEmptyBackups() {
        val invalid = """[{"id":"a","type":"popup","keywords":["关闭"]}]"""
        for (bad in listOf("{}", "null", "[", "[123]", """{"unrelated":true}""", invalid, "跳".repeat(333_334))) {
            assertThrows(IllegalArgumentException::class.java) { RuleRepository.parseImport(bad) }
        }
    }

    @Test
    fun distinctActivityAndKeywordBoundariesSurviveEvenWhenGeneratedIdsCollide() {
        val one = Rule("same", RuleType.POPUP, listOf("a|b"), packageName = "example", activityName = "A")
        val two = one.copy(activityName = "B")
        val three = one.copy(keywords = listOf("a", "b"))
        val existingIds = setOf("same", "imp_0_same", "imp_1_same")
        val merged = RuleMerger.merge(emptyList(), listOf(one, two, three), existingIds)
        assertEquals(3, merged.map { it.id }.distinct().size)
        assertTrue(merged.none { it.id in existingIds })
    }

    @Test
    fun popupAndConsentMustSpecifyAnApp() {
        val popup = Rule("p", RuleType.POPUP, listOf("关闭"))
        val consent = popup.copy(id = "c", type = RuleType.CONSENT, packageName = " ")
        assertTrue(RuleMerger.sanitize(listOf(popup, consent)).isEmpty())
    }
}
