package com.flx_apps.digitaldetox

import com.flx_apps.digitaldetox.rules.SessionTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How [SessionTracker] tells one session from the next: time in front counts, a short look away
 * neither counts nor starts over, and only [SessionTracker.RESET_GAP_MS] away does.
 */
class SessionTrackerTest {
    private val tracker = SessionTracker()
    private val limit = 20 * MIN

    @Test
    fun `time in front adds up while the group stays in front`() {
        tracker.onForeground(setOf(GROUP), nowMs = 0L)
        assertEquals(5 * MIN, tracker.sessionMs(GROUP, nowMs = 5 * MIN))
        // another app of the same group: the same session goes on
        tracker.onForeground(setOf(GROUP), nowMs = 6 * MIN)
        assertEquals(10 * MIN, tracker.sessionMs(GROUP, nowMs = 10 * MIN))
    }

    @Test
    fun `a short look elsewhere neither counts nor starts the session over`() {
        tracker.onForeground(setOf(GROUP), nowMs = 0L)
        tracker.onForeground(emptySet(), nowMs = 10 * MIN)
        assertEquals(10 * MIN, tracker.sessionMs(GROUP, nowMs = 12 * MIN))
        tracker.onForeground(setOf(GROUP), nowMs = 12 * MIN)
        assertEquals(15 * MIN, tracker.sessionMs(GROUP, nowMs = 17 * MIN))
    }

    @Test
    fun `long enough away starts a new session`() {
        tracker.onForeground(setOf(GROUP), nowMs = 0L)
        tracker.onForeground(emptySet(), nowMs = 10 * MIN)
        val back = 10 * MIN + SessionTracker.RESET_GAP_MS
        assertEquals(0L, tracker.sessionMs(GROUP, nowMs = back))
        tracker.onForeground(setOf(GROUP), nowMs = back)
        assertEquals(MIN, tracker.sessionMs(GROUP, nowMs = back + MIN))
    }

    @Test
    fun `the screen going off is a look away like any other`() {
        tracker.onForeground(setOf(GROUP), nowMs = 0L)
        tracker.stopAll(nowMs = 19 * MIN)
        tracker.onForeground(setOf(GROUP), nowMs = 20 * MIN)
        assertFalse(tracker.isBreakDue(GROUP, limit, nowMs = 20 * MIN))
        assertTrue(tracker.isBreakDue(GROUP, limit, nowMs = 21 * MIN))
    }

    @Test
    fun `groups keep sessions of their own`() {
        tracker.onForeground(setOf(GROUP, OTHER), nowMs = 0L)
        tracker.onForeground(setOf(OTHER), nowMs = 5 * MIN)
        assertEquals(5 * MIN, tracker.sessionMs(GROUP, nowMs = 8 * MIN))
        assertEquals(8 * MIN, tracker.sessionMs(OTHER, nowMs = 8 * MIN))
    }

    @Test
    fun `going on moves the next break a whole limit away`() {
        tracker.onForeground(setOf(GROUP), nowMs = 0L)
        assertTrue(tracker.isBreakDue(GROUP, limit, nowMs = limit))
        assertTrue(tracker.isLimitReached(GROUP, limit, nowMs = limit))
        tracker.postponeBreak(GROUP, limit, nowMs = limit)
        assertFalse(tracker.isBreakDue(GROUP, limit, nowMs = limit + 19 * MIN))
        assertTrue(tracker.isBreakDue(GROUP, limit, nowMs = limit + 20 * MIN))
        // the limit itself stays reached: what turns gray stays gray
        assertTrue(tracker.isLimitReached(GROUP, limit, nowMs = limit + MIN))
    }

    @Test
    fun `a new session forgets a postponed break`() {
        tracker.onForeground(setOf(GROUP), nowMs = 0L)
        tracker.postponeBreak(GROUP, limit, nowMs = limit)
        tracker.onForeground(emptySet(), nowMs = limit)
        val back = limit + SessionTracker.RESET_GAP_MS
        tracker.onForeground(setOf(GROUP), nowMs = back)
        assertTrue(tracker.isBreakDue(GROUP, limit, nowMs = back + limit))
    }

    @Test
    fun `the next threshold is the limit, then the postponed break`() {
        tracker.onForeground(setOf(GROUP), nowMs = 0L)
        assertEquals(15 * MIN, tracker.nextThresholdInMs(GROUP, limit, nowMs = 5 * MIN))
        tracker.postponeBreak(GROUP, limit, nowMs = limit)
        assertEquals(20 * MIN, tracker.nextThresholdInMs(GROUP, limit, nowMs = limit))
        // nothing to wake up for while the group is not in front
        tracker.onForeground(emptySet(), nowMs = limit + MIN)
        assertNull(tracker.nextThresholdInMs(GROUP, limit, nowMs = limit + MIN))
    }

    @Test
    fun `no session, no break`() {
        assertFalse(tracker.isBreakDue(GROUP, limit, nowMs = limit))
        assertEquals(0L, tracker.sessionMs(GROUP, nowMs = limit))
    }

    private companion object {
        const val MIN = 60_000L
        const val GROUP = "group_a"
        const val OTHER = "group_b"
    }
}
