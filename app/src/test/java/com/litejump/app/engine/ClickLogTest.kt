package com.litejump.app.engine

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.litejump.app.rules.RuleType
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ClickLogTest {
    private val log = stringPreferencesKey("click_log_json")
    private val total = intPreferencesKey("stat_total")
    private val today = intPreferencesKey("stat_today")
    private val day = stringPreferencesKey("stat_day")
    private val saved = intPreferencesKey("stat_saved_seconds")
    private val noon = LocalDate.of(2026, 10, 15).atTime(12, 0)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `first click preserves stored history and rolls over the day`() = runBlocking {
        val p = mutablePreferencesOf(
            log to """[{"time":1,"packageName":"old","type":"POPUP","text":"X"}]""",
            total to 7, today to 3, day to "2026-10-14", saved to 25,
        )
        val entry = ClickLog.Entry(noon, "app", RuleType.SPLASH, "跳过", ruleId = "smart_splash")
        ClickLog.append(p, entry)

        val history = ClickLog.observe(flowOf(p)).single()
        assertEquals(listOf(entry, ClickLog.Entry(1L, "old", RuleType.POPUP, "X")), history)
        assertEquals(8, p[total])
        assertEquals(1, p[today])
        assertEquals("2026-10-15", p[day])
        assertEquals(29, p[saved])
    }

    @Test
    fun `count every click but keep only the latest 50 entries`() = runBlocking {
        val p = mutablePreferencesOf(log to "broken")
        repeat(52) { ClickLog.append(p, ClickLog.Entry(noon + it, "app", RuleType.POPUP, "X")) }
        val history = ClickLog.observe(flowOf(p)).single()
        assertEquals((51 downTo 2).map { noon + it }, history.map { it.time })
        assertEquals(52, p[total])
        assertEquals(52, p[today])
        assertEquals(156, p[saved])
    }

    @Test
    fun `unrelated preferences do not reload the log`() = runBlocking {
        val p = mutablePreferencesOf()
        val entry = ClickLog.Entry(noon, "app", RuleType.CONFIRM, "放弃奖励")
        ClickLog.append(p, entry)
        val reset = p.toMutablePreferences().apply { set(total, 0) }
        assertEquals(listOf(entry), ClickLog.observe(flowOf(p, reset)).single())
    }
}
