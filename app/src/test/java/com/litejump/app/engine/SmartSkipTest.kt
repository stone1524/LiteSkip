package com.litejump.app.engine

import com.litejump.app.engine.SmartSkip.Box
import com.litejump.app.engine.SmartSkip.Candidate
import com.litejump.app.engine.SmartSkip.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSkipTest {
    private val detector = SmartSkip()
    private val screen = Box(0, 40, 1080, 2440)
    private val right = Box(860, 120, 1030, 200)
    private val left = Box(20, 120, 190, 200)
    private val nearby = Box(740, 130, 840, 190)
    private val blank = Candidate(right, viewId = "example:id/btn_skip_ad")

    private fun frame(text: String, box: Box = right) = Frame(7, screen, listOf(Candidate(box, text)))
    private fun paired(text: String) = Frame(7, screen, listOf(blank), listOf(Candidate(nearby, text)))
    private fun read(frame: Frame, now: Long) = detector.observe(frame, now, true, true)

    @Test
    fun acceptsOnlyWholeShortTimersAndConsistentLabels() {
        for (text in listOf("1", " 3s ", "5 秒", "10S")) assertTrue(text, SmartSkip.isTimer(text))
        for (text in listOf("0", "11", "01", "3.5", "¥5", "4 秒后继续", "Skip 3", "")) {
            assertFalse(text, SmartSkip.isTimer(text))
        }
        assertTrue(SmartSkip.isCandidate(Candidate(right, description = "5s")))
        assertTrue(SmartSkip.isCandidate(Candidate(right, "3", "3秒")))
        assertTrue(SmartSkip.isCandidate(Candidate(right, "3", viewId = "example:id/ad_count_down")))
        assertFalse(SmartSkip.isCandidate(Candidate(right, "3", viewId = "example:id/cart_badge")))
        assertFalse(SmartSkip.isCandidate(Candidate(right, "3", "2秒")))
        assertFalse(SmartSkip.isCandidate(Candidate(right, "3", "购物车")))
    }

    @Test
    fun repeatedFramesKeepOriginalTimeAndReturnCurrentIndex() {
        assertNull(read(frame("5s", left), 0))
        assertTrue(detector.needsRescan)
        assertNull(read(frame("5s", left), 400))
        val buttons = listOf(Candidate(right, "继续观看"), Candidate(left, "4s"))
        assertEquals(1, read(Frame(7, screen, buttons), 500))
        assertNull(detector.matchedTimerIndex)
        assertFalse(detector.needsRescan)
    }

    @Test
    fun blankButtonNeedsBothExplicitSkipIdAndOneAdjacentTimer() {
        for (id in listOf(null, "btn_close", "skip_intro", "btn_skip_ad_settings", "example:id/pay")) {
            assertFalse(SmartSkip.isCandidate(blank.copy(viewId = id)))
        }
        assertFalse(SmartSkip.isCandidate(blank.copy(text = "领取奖励")))
        assertNull(read(paired("5").copy(timers = emptyList()), 0))
        assertFalse(detector.needsRescan)
        assertNull(read(paired("5").copy(timers = listOf(Candidate(left, "5"))), 100))
        assertFalse(detector.needsRescan)
        assertNull(read(paired("5"), 500))
        assertNull(detector.matchedTimerIndex)
        val next = paired("4").copy(timers = listOf(Candidate(left, "3"), Candidate(nearby, "4")))
        assertEquals(0, read(next, 1500))
        assertEquals(1, detector.matchedTimerIndex)
        detector.reset()
        assertNull(detector.matchedTimerIndex)
    }

    @Test
    fun disabledOrExpiredWindowAlsoForgetsPreviousEvidence() {
        for ((enabled, inWindow) in listOf(false to true, true to false)) {
            detector.reset()
            assertNull(read(frame("5"), 0))
            assertNull(detector.observe(frame("4"), 800, enabled, inWindow))
            assertFalse(detector.needsRescan)
            assertNull(read(frame("3"), 1400))
        }
    }

    @Test
    fun rejectsUnstableIdentitySizesAndPositions() {
        for (box in listOf(Box(450, 140, 550, 200), Box(800, 800, 1050, 900),
            Box(700, 100, 1060, 200), Box(980, 80, 1100, 160), Box(20, 70, 20, 150),
            Box(20, 70, 21, 71), Box(20, 70, 140, 74), Box(20, 70, 32, 150))) {
            assertFalse(SmartSkip.isCorner(screen, box))
        }
        for (next in listOf(frame("4", left), frame("4").copy(windowId = 8),
            frame("4").copy(screen = screen.copy(bottom = 2400)),
            Frame(7, screen, listOf(Candidate(right, "4", viewId = "other"))))) {
            detector.reset()
            assertNull(read(frame("5"), 0))
            assertNull(read(next, 1000))
        }
    }

    @Test
    fun rejectsReversalJumpsAndStaleOrUnrealisticTimings() {
        for ((value, time) in listOf("6" to 800L, "3" to 900L, "4" to 299L, "4" to 1601L, "4" to -1L)) {
            assertNull(read(frame("5"), 0))
            assertNull(read(frame(value), time))
            assertFalse(detector.needsRescan)
        }
    }

    @Test
    fun ambiguousFramesCannotBridgeTwoGoodFrames() {
        assertNull(read(frame("5"), 0))
        assertNull(read(Frame(7, screen, listOf(Candidate(left, "4"), Candidate(right, "4"))), 600))
        assertFalse(detector.needsRescan)
        assertNull(read(frame("4"), 900))
        val pair = paired("5")
        assertNull(read(pair, 1100))
        assertNull(read(paired("4").copy(timers = listOf(Candidate(nearby, "4"), Candidate(nearby, "3"))), 2000))
        assertFalse(detector.needsRescan)
    }
}
