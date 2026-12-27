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

class DiagnosisTest {
    private val splash = Rule("s", RuleType.SPLASH, listOf("跳过"))
    private val defaults = EffectiveRules(true, RuleFile(global = listOf(splash)), emptySet(), emptySet(), emptyList())
    private val waiting = DiagnosisResult("app", Finding.WAITING, true)

    @Test
    fun preflightExplainsTheFirstBlockingSetting() {
        val paused = defaults.copy(pausedApps = setOf("app"))
        assertEquals(Finding.DISCONNECTED, configurationIssue("app", paused, false))
        assertEquals(Finding.MASTER_OFF, configurationIssue("app", paused.copy(masterEnabled = false), true))
        assertEquals(Finding.PAUSED, configurationIssue("app", paused, true))
        assertNull(configurationIssue("other", paused, true))
        assertEquals(Finding.NO_SPLASH_RULE, configurationIssue("app", defaults.copy(builtinDisabled = setOf("s")), true))
    }

    @Test
    fun excludedAppsWithTheirOwnSplashRuleCanStillRunDiagnosis() {
        val excluded = defaults.copy(splashBlacklist = setOf("app"))
        assertEquals(Finding.EXCLUDED, configurationIssue("app", excluded, true))
        val local = splash.copy(id = "local", packageName = "app")
        assertNull(configurationIssue("app", excluded.copy(customRules = listOf(local)), true))
        val popup = local.copy(type = RuleType.POPUP)
        assertEquals(Finding.EXCLUDED, configurationIssue("app", excluded.copy(customRules = listOf(popup)), true))
    }

    @Test
    fun ignoresUnselectedAppsAndLateEvents() {
        val noEvent = waiting.observe("other", Finding.CLICKED).finish()
        assertEquals(Finding.NO_EVENT, noEvent.finding)
        assertFalse(noEvent.running)
        assertEquals(noEvent, noEvent.observe("app", Finding.CLICKED))
    }

    @Test
    fun aLaterEmptyScanCannotHideAnActionFailure() {
        val result = listOf(Finding.NO_WINDOW, Finding.NO_MATCH, Finding.ACTION_FAILED, Finding.NO_CONTROLS)
            .fold(waiting) { current, finding -> current.observe("app", finding) }
        assertEquals(Finding.ACTION_FAILED, result.finish().finding)
        assertTrue(result.running)
        for (success in listOf(Finding.CLICKED, Finding.SMART_CLICKED)) {
            val completed = result.observe("app", success)
            assertFalse(completed.running)
            assertEquals(success, completed.observe("app", Finding.NO_MATCH).finding)
        }
    }

    @Test
    fun smartRetriesNeedAnActualCandidateAndRemainBounded() {
        val session = WindowSession("app")
        session.windowChanged("App", 0)
        assertFalse(session.requestSmartRetry(100))
        val button = SmartSkip.Candidate(SmartSkip.Box(840, 100, 1000, 200), "5s")
        val frame = SmartSkip.Frame(1, SmartSkip.Box(0, 0, 1080, 2400), listOf(button))
        session.smart.observe(frame, 100, true, true)
        repeat(3) { assertTrue(session.requestSmartRetry(100L + 500L * it)) }
        assertFalse(session.requestSmartRetry(1_600))
        session.clicked(RuleType.SPLASH, "s", 2_000)
        assertFalse(session.smart.needsRescan)
        assertFalse(session.inSplashWindow(2_001))
        assertTrue(session.eligible(splash.copy(type = RuleType.CONFIRM), 2_001))
    }
}
