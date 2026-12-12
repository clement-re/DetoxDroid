package com.flx_apps.digitaldetox.rules

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import timber.log.Timber

/**
 * How long each group's apps and websites have been in front in one go: a *session*. Switching
 * between two apps of the same group keeps it going, and so does a short look elsewhere (a message,
 * the notification shade, the screen off for a moment): the time away is not counted, but it does
 * not start the session over either. Only [RESET_GAP_MS] away from all of the group's apps does.
 *
 * Unlike a budget, a session is not a day's total and nothing of it is persisted: a process that
 * dies mid-session starts the next one from zero, in the user's favour.
 *
 * Times are [SystemClock.elapsedRealtime], so setting the clock by hand neither ends a session nor
 * makes one look longer.
 */
class SessionTracker(private val resetGapMs: Long = RESET_GAP_MS) {
    private class Session {
        /** Time in front, up to [runningSinceMs] while running, all of it while not. */
        var activeMs = 0L

        /** Since when the group is in front, or null while it is not. */
        var runningSinceMs: Long? = null

        /** When the group last left the front, or null while it is in front. */
        var leftAtMs: Long? = null

        /** The session time at which the next break is due, or null for at the limit. */
        var breakAtMs: Long? = null
    }

    private val sessions = HashMap<GroupId, Session>()

    /**
     * The groups in [inFront] are in front now, every other one is not. A group that comes back
     * after [resetGapMs] or more away starts a new session.
     */
    fun onForeground(inFront: Set<GroupId>, nowMs: Long) {
        sessions.forEach { (id, session) -> if (id !in inFront) leave(session, nowMs) }
        inFront.forEach { id ->
            val session = sessions[id]?.takeUnless { isOver(it, nowMs) } ?: Session().also {
                sessions[id] = it
            }
            if (session.runningSinceMs == null) {
                session.runningSinceMs = nowMs
                session.leftAtMs = null
            }
        }
    }

    /** Nothing is in front any more: the screen went off, or DetoxDroid paused or stopped. */
    fun stopAll(nowMs: Long) = sessions.values.forEach { leave(it, nowMs) }

    /** How long [id]'s session has run so far, 0 without one. */
    fun sessionMs(id: GroupId, nowMs: Long): Long {
        val session = sessions[id]?.takeUnless { isOver(it, nowMs) } ?: return 0L
        val running = session.runningSinceMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L
        return session.activeMs + running
    }

    /** Whether [id]'s session has reached [limitMs]. */
    fun isLimitReached(id: GroupId, limitMs: Long, nowMs: Long): Boolean =
        sessionMs(id, nowMs) >= limitMs

    /** Whether [id]'s session is due a break: at [limitMs], or where the last one moved it to. */
    fun isBreakDue(id: GroupId, limitMs: Long, nowMs: Long): Boolean {
        val sessionMs = sessionMs(id, nowMs)
        if (sessionMs == 0L) return false
        return sessionMs >= (sessions[id]?.breakAtMs ?: limitMs)
    }

    /**
     * The user takes another [limitMs] (they chose to go on, or another break screen just
     * interrupted them): the next break is due that much later in the session.
     */
    fun postponeBreak(id: GroupId, limitMs: Long, nowMs: Long) {
        val session = sessions[id]?.takeUnless { isOver(it, nowMs) } ?: return
        session.breakAtMs = sessionMs(id, nowMs) + limitMs
    }

    /**
     * How long until the running session of [id] crosses its next threshold ([limitMs], or a
     * postponed break), or null when it is not running or has none ahead.
     */
    fun nextThresholdInMs(id: GroupId, limitMs: Long, nowMs: Long): Long? {
        val session = sessions[id] ?: return null
        if (session.runningSinceMs == null) return null
        val sessionMs = sessionMs(id, nowMs)
        return listOfNotNull(limitMs, session.breakAtMs)
            .filter { it > sessionMs }
            .minOfOrNull { it - sessionMs }
    }

    /** Drops [id]'s session, for a group that is gone or whose step was switched off. */
    fun forget(id: GroupId) {
        sessions.remove(id)
    }

    private fun leave(session: Session, nowMs: Long) {
        val since = session.runningSinceMs ?: return
        session.activeMs += (nowMs - since).coerceAtLeast(0L)
        session.runningSinceMs = null
        session.leftAtMs = nowMs
    }

    private fun isOver(session: Session, nowMs: Long): Boolean {
        val leftAt = session.leftAtMs ?: return false
        return session.runningSinceMs == null && nowMs - leftAt >= resetGapMs
    }

    companion object {
        /** How long away from a group's apps it takes for its session to start over. */
        const val RESET_GAP_MS = 5 * 60_000L
    }
}

/**
 * The [SessionTracker] the app runs on, fed by [Rules] with what is in front. When a session in
 * front is about to cross its limit, the app in front is judged again, so the limit takes hold
 * while the user stays in one app: no window event arrives while a video plays.
 */
object SessionClocks {
    private val tracker = SessionTracker()

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private val thresholdCheck = Runnable {
        runCatching { Rules.reevaluateForeground() }
            .onFailure { Timber.w(it, "Could not judge the app in front at a session limit") }
    }

    /** The groups in front whose session runs, as of the last [onForeground]. */
    private var inFront: List<RuleGroup> = emptyList()

    /** The groups that limit sessions and cover what is in front, see [SessionTracker.onForeground]. */
    @Synchronized
    fun onForeground(covering: Collection<RuleGroup>, nowMs: Long = SystemClock.elapsedRealtime()) {
        inFront = covering.filter { it.limitsSessions }
        tracker.onForeground(inFront.mapTo(mutableSetOf()) { it.id }, nowMs)
        armThresholdCheck(nowMs)
    }

    private fun armThresholdCheck(nowMs: Long) {
        mainHandler.removeCallbacks(thresholdCheck)
        // a little past the threshold, so the check finds it crossed rather than a few ms short
        inFront.mapNotNull { tracker.nextThresholdInMs(it.id, it.sessionLimitMs, nowMs) }
            .minOrNull()?.let { mainHandler.postDelayed(thresholdCheck, it + PAST_THRESHOLD_MS) }
    }

    @Synchronized
    fun stopAll(nowMs: Long = SystemClock.elapsedRealtime()) {
        tracker.stopAll(nowMs)
        inFront = emptyList()
        mainHandler.removeCallbacks(thresholdCheck)
    }

    @Synchronized
    fun isLimitReached(group: RuleGroup, nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
        group.limitsSessions && tracker.isLimitReached(group.id, group.sessionLimitMs, nowMs)

    @Synchronized
    fun isBreakDue(group: RuleGroup, nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
        group.limitsSessions && tracker.isBreakDue(group.id, group.sessionLimitMs, nowMs)

    @Synchronized
    fun sessionMs(group: RuleGroup, nowMs: Long = SystemClock.elapsedRealtime()): Long =
        tracker.sessionMs(group.id, nowMs)

    /** How long until [group]'s session reaches its limit, 0 once it has. */
    @Synchronized
    fun leftMs(group: RuleGroup, nowMs: Long = SystemClock.elapsedRealtime()): Long =
        (group.sessionLimitMs - tracker.sessionMs(group.id, nowMs)).coerceAtLeast(0L)

    /**
     * Moves the next break of [groups] another limit away, and arms the check for it while their
     * session goes on in front.
     */
    @Synchronized
    fun postponeBreak(groups: Collection<RuleGroup>, nowMs: Long = SystemClock.elapsedRealtime()) {
        groups.filter { it.limitsSessions }.forEach {
            tracker.postponeBreak(it.id, it.sessionLimitMs, nowMs)
        }
        armThresholdCheck(nowMs)
    }

    @Synchronized
    fun forget(id: GroupId) = tracker.forget(id)

    private const val PAST_THRESHOLD_MS = 250L
}
