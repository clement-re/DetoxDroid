package com.flx_apps.digitaldetox.features

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.Composable
import com.flx_apps.digitaldetox.R
import com.flx_apps.digitaldetox.feature_types.Feature
import com.flx_apps.digitaldetox.feature_types.FeatureTexts
import com.flx_apps.digitaldetox.feature_types.LockableFeature
import com.flx_apps.digitaldetox.feature_types.NeedsDrawOverlayPermissionFeature
import com.flx_apps.digitaldetox.feature_types.NeedsPermissionsFeature
import com.flx_apps.digitaldetox.feature_types.OnAppOpenedSubscriptionFeature
import com.flx_apps.digitaldetox.feature_types.PausableFeature
import com.flx_apps.digitaldetox.rules.Rules
import com.flx_apps.digitaldetox.rules.SessionClocks
import com.flx_apps.digitaldetox.system_integration.OverlayService
import com.flx_apps.digitaldetox.ui.screens.feature.session_limit.SessionLimitOverlayService
import timber.log.Timber
import java.util.concurrent.TimeUnit

val SessionLimitFeatureId = Feature.createId(SessionLimitFeature::class.java)

/**
 * Runs the session time limit step of the groups (see [com.flx_apps.digitaldetox.rules.Step]):
 * a long stretch in a group's apps in one go, whatever is done in them (a video, a game, a chat,
 * not only scrolling), gets a mindful break once it reaches the group's limit. The break screen
 * offers to close the app, or to go on for another round of the limit, after which it comes back.
 *
 * How long a session has run is kept by [SessionClocks], which also wakes the app in front up at
 * the limit. A group can also have the session turn its apps gray instead; that is the gray
 * step's feature's to show, see [com.flx_apps.digitaldetox.rules.Rules.grayDecision].
 *
 * Break Doom Scrolling interrupts the same apps by its own measure. One interruption is enough:
 * while its break screen, its "finish this one" grace or a cooldown is on the app, no mindful
 * break is shown on top, and a doom-scrolling break counts as the session's break.
 */
object SessionLimitFeature : Feature(), OnAppOpenedSubscriptionFeature,
    NeedsPermissionsFeature by NeedsDrawOverlayPermissionFeature(), LockableFeature,
    PausableFeature {
    override val texts: FeatureTexts = FeatureTexts(
        R.string.feature_sessionLimit,
        R.string.feature_sessionLimit_subtitle,
        R.string.feature_sessionLimit_description,
    )
    override val iconRes = R.drawable.ic_session_limit

    /** Nothing to set for the whole phone: the limit and what it does are the group's. */
    override val settingsContent: @Composable () -> Unit = {}

    /** On while any switched-on group limits sessions; the groups are the switch. */
    override var isActivated: Boolean
        get() = Rules.usesFeature(this)
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /** The limit a group's step starts out with. */
    val DefaultSessionLimitMs: Long = TimeUnit.MINUTES.toMillis(20)

    /** The limits the step's picker offers, in minutes. */
    val SessionLimitChoicesMinutes: List<Int> = listOf(5, 10, 15, 20, 25, 30, 45, 60, 90, 120)

    /**
     * Shows the mindful break when a group that covers [packageName] is due one. Called on every
     * app switch and whenever [SessionClocks] finds a session crossing its limit.
     */
    override fun onAppOpened(
        context: Context, packageName: String, accessibilityEvent: AccessibilityEvent
    ) {
        val due = Rules.sessionBreaksDue(packageName)
        if (due.isEmpty()) return
        // a call is no moment for a break screen; the next app switch or limit asks again
        if (isInCall(context)) return
        if (BreakDoomScrollingFeature.isInterrupting(packageName)) {
            // it already interrupted the session, and that counts as its break
            Timber.d("session limit: %s is already interrupted by a scroll break", packageName)
            SessionClocks.postponeBreak(due)
            return
        }
        val sessionMs = due.maxOf { SessionClocks.sessionMs(it) }
        val limitMs = due.minOf { it.sessionLimitMs }
        Timber.i("session limit: break for %s after %d ms", packageName, sessionMs)
        context.startService(Intent(context, SessionLimitOverlayService::class.java).apply {
            putExtra(OverlayService.EXTRA_RUNNING_APP_PACKAGE_NAME, packageName)
            putExtra(SessionLimitOverlayService.EXTRA_SESSION_MINUTES, minutes(sessionMs))
            putExtra(SessionLimitOverlayService.EXTRA_LIMIT_MINUTES, minutes(limitMs))
        })
    }

    /** The user chose to go on in [packageName]: the next break is another limit away. */
    fun continueSession(packageName: String) {
        SessionClocks.postponeBreak(Rules.sessionBreakGroups(packageName))
    }

    /**
     * Another feature just put a break screen over [packageName]. It counts as the session's
     * break, so the mindful break does not follow right behind it.
     */
    fun onOtherBreakShown(packageName: String) {
        SessionClocks.postponeBreak(Rules.sessionBreakGroups(packageName))
    }

    private fun isInCall(context: Context): Boolean {
        val mode = (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    private fun minutes(ms: Long): Int = TimeUnit.MILLISECONDS.toMinutes(ms).toInt().coerceAtLeast(1)
}
