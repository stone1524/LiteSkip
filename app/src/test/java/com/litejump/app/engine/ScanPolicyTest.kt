package com.litejump.app.engine

import com.litejump.app.rules.EffectiveRules
import com.litejump.app.rules.Rule
import com.litejump.app.rules.RuleFile
import com.litejump.app.rules.RuleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanPolicyTest {
    private val splash = Rule("s", RuleType.SPLASH, listOf("跳过"))
    private val confirm = Rule("c", RuleType.CONFIRM, listOf("坚持跳过"))
    private val popup = Rule("p", RuleType.POPUP, listOf("关闭"), packageName = "app")
    private val window = WindowSession("app")

    @Test
    fun contentAloneCannotCreateOrRenewAnOpening() {
        assertFalse(window.eligible(splash, 20))
        window.windowChanged("First", 50)
        window.windowChanged("Settings", 4_900)
        assertTrue(window.eligible(splash, 5_049))
        assertFalse(window.eligible(splash, 5_050))
        assertTrue(window.eligible(popup, 5_050))
        assertFalse(window.eligible(popup.copy(activityName = "First"), 5_050))
        assertTrue(window.eligible(popup.copy(activityName = "Settings"), 5_050))
    }

    @Test
    fun oneSuccessfulSplashAllowsOnlyOneConfirmationInTheSameApp() {
        window.windowChanged("First", 0)
        assertFalse(window.eligible(confirm, 10))
        window.clicked(RuleType.SPLASH, "button", 100)
        window.windowChanged("Dialog", 200)
        assertFalse(window.eligible(splash, 200))
        assertFalse(WindowSession("other").eligible(confirm, 200))
        assertTrue(window.eligible(confirm, 3_599))
        assertFalse(window.eligible(confirm, 3_600))
        window.clicked(RuleType.CONFIRM, "confirmation", 3_599)
        assertFalse(window.eligible(confirm, 3_599))
    }

    @Test
    fun cooldownExpiresAndIsLocalToTheForegroundSession() {
        window.clicked(RuleType.POPUP, "button", 100)
        assertTrue("button" in window.cooldownKeys(4_099))
        assertTrue(WindowSession("other").cooldownKeys(200).isEmpty())
        assertTrue(window.cooldownKeys(4_100).isEmpty())
    }

    @Test
    fun keepEarliestDeadlineAndAtMostOneTrailingScan() {
        val schedule = ScanSchedule()
        assertTrue(schedule.request(150))
        assertTrue(schedule.request(90))
        repeat(1_000) { assertFalse(schedule.request(151L + it)) }
        assertEquals(90L, schedule.dueAt)
        schedule.begin()
        repeat(1_000) { assertFalse(schedule.request(240L + it)) }
        assertEquals(240L, schedule.finish())
        schedule.begin()
        assertNull(schedule.finish())
        assertTrue(schedule.request(1_500))
        schedule.discardPending()
        assertNull(schedule.dueAt)
    }

    @Test
    fun noRulePassesForTenThousandExpiredContentEvents() {
        val rules = EffectiveRules(true, RuleFile(global = listOf(splash, confirm)), emptySet(), emptySet(),
            List(500) { popup.copy(id = "p$it", packageName = "other$it") })
        window.windowChanged("First", 0L)
        var scheduled = 0
        repeat(10_000) { i ->
            if (rules.hasRuleFor("app") { window.eligible(it, 5_000L + 200L * i) }) scheduled++
        }
        assertEquals(0, scheduled)
        assertTrue(rules.hasRuleFor("other42") { it.type == RuleType.POPUP })
    }

    @Test
    fun eventFilterAgreesWithScanForEveryRuleKindAndPreservesPriority() {
        val rules = EffectiveRules(true, RuleFile(global = listOf(splash)), emptySet(), setOf("excluded"),
            listOf(popup, confirm, popup.copy(packageName = null)))
        assertEquals(listOf(splash, popup, confirm), rules.rulesFor("app"))
        for (pkg in listOf("app", "excluded", "other")) {
            for (type in RuleType.entries) {
                assertEquals(rules.rulesFor(pkg).any { it.type == type }, rules.hasRuleFor(pkg) { it.type == type })
            }
        }
        assertFalse(rules.copy(masterEnabled = false).hasRuleFor("app") { true })
    }
}
