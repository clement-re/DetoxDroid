package com.flx_apps.digitaldetox

import android.media.AudioManager
import android.os.SystemClock
import com.flx_apps.digitaldetox.features.BreakDoomScrollingFeature
import com.flx_apps.digitaldetox.features.GrayscaleAppsFeature
import com.flx_apps.digitaldetox.features.SessionLimitFeature
import com.flx_apps.digitaldetox.rules.RuleGroup
import com.flx_apps.digitaldetox.rules.RuleGroups
import com.flx_apps.digitaldetox.rules.Rules
import com.flx_apps.digitaldetox.rules.SessionClocks
import com.flx_apps.digitaldetox.rules.SessionLimitAction
import com.flx_apps.digitaldetox.rules.Step
import com.flx_apps.digitaldetox.ui.screens.feature.session_limit.SessionLimitOverlayService
import com.flx_apps.digitaldetox.util.AccessibilityEventUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * What the session time limit step does once a session of a group's apps reaches the limit: a
 * mindful break, or gray, and how it keeps out of the way of Break Doom Scrolling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionLimitTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var group: RuleGroup

    @Before
    fun setUp() {
        DetoxDroidApplication.appContext = RuntimeEnvironment.getApplication()
        group = RuleGroups.create {
            name = "Videos"
            appExceptions = setOf(LISTED_APP, SCROLLED_APP)
            sessionLimitMs = LIMIT_MS
            sessionLimitAction = SessionLimitAction.BREAK
        }
    }

    @After
    fun tearDown() {
        context.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_NORMAL
        SessionClocks.stopAll()
        SessionClocks.forget(group.id)
        RuleGroups.delete(group.id)
    }

    /** The group's apps have been in front for [minutes] in one go, up to now. */
    private fun inFrontFor(minutes: Int) {
        val now = SystemClock.elapsedRealtime()
        SessionClocks.onForeground(listOf(group), nowMs = now - minutes * 60_000L)
    }

    private fun open(packageName: String = LISTED_APP) =
        SessionLimitFeature.onAppOpened(context, packageName, AccessibilityEventUtil.createEvent())

    private fun breakScreenStarted() = shadowOf(context).nextStartedService?.component?.className ==
            SessionLimitOverlayService::class.java.name

    @Test
    fun `the step is one of the group's and its feature is on`() {
        assertTrue(group.hasStep(Step.SESSION_LIMIT))
        assertTrue(Rules.usesFeature(SessionLimitFeature))
    }

    @Test
    fun `no break before the limit`() {
        inFrontFor(19)
        open()
        assertFalse(breakScreenStarted())
    }

    @Test
    fun `a mindful break at the limit`() {
        inFrontFor(20)
        open()
        assertTrue(breakScreenStarted())
    }

    @Test
    fun `an app the group does not cover never gets one`() {
        inFrontFor(30)
        open(OTHER_APP)
        assertFalse(breakScreenStarted())
    }

    @Test
    fun `going on holds the next break back for another limit`() {
        inFrontFor(20)
        SessionLimitFeature.continueSession(LISTED_APP)
        open()
        assertFalse(breakScreenStarted())
    }

    @Test
    fun `no break during a call`() {
        context.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_CALL
        inFrontFor(20)
        open()
        assertFalse(breakScreenStarted())
    }

    @Test
    fun `no break on top of a doom scrolling break, which counts as the session's`() {
        // an app of its own: the feature is an object, and its grace outlives the test
        inFrontFor(20)
        BreakDoomScrollingFeature.startFinishGrace(context, SCROLLED_APP)
        assertTrue(BreakDoomScrollingFeature.isInterrupting(SCROLLED_APP))
        open(SCROLLED_APP)
        assertFalse(breakScreenStarted())
        // and it is not owed afterwards either
        assertTrue(Rules.sessionBreaksDue(SCROLLED_APP).isEmpty())
    }

    @Test
    fun `the gray choice turns the apps gray at the limit and shows no break`() {
        group.sessionLimitAction = SessionLimitAction.GRAY
        assertTrue(Rules.usesFeature(GrayscaleAppsFeature))
        inFrontFor(19)
        assertTrue(Rules.grayDecision(LISTED_APP) is Rules.GrayDecision.Color)
        SessionClocks.forget(group.id)
        inFrontFor(20)
        assertEquals(Rules.GrayDecision.Gray, Rules.grayDecision(LISTED_APP))
        open()
        assertFalse(breakScreenStarted())
    }

    private companion object {
        const val LISTED_APP = "com.example.videos"
        const val SCROLLED_APP = "com.example.feed"
        const val OTHER_APP = "com.example.maps"
        const val LIMIT_MS = 20 * 60_000L
    }
}
