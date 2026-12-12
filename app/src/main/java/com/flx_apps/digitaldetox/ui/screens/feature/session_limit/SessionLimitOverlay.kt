package com.flx_apps.digitaldetox.ui.screens.feature.session_limit

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.flx_apps.digitaldetox.R
import com.flx_apps.digitaldetox.features.SessionLimitFeature
import com.flx_apps.digitaldetox.system_integration.OverlayContent
import com.flx_apps.digitaldetox.system_integration.OverlayService
import com.flx_apps.digitaldetox.ui.widgets.InterventionPrimaryButton
import com.flx_apps.digitaldetox.ui.widgets.InterventionScreen
import com.flx_apps.digitaldetox.ui.widgets.InterventionSecondaryButton
import com.flx_apps.digitaldetox.util.appLabel

/**
 * The service that shows the mindful break once a session reaches its group's limit. Started by
 * [SessionLimitFeature].
 */
class SessionLimitOverlayService : OverlayService(OverlayContent { SessionLimitOverlay() }) {
    companion object {
        const val EXTRA_SESSION_MINUTES: String = "sessionMinutes"
        const val EXTRA_LIMIT_MINUTES: String = "limitMinutes"
    }

    /** How long the session has run, in minutes. Compose state, see [runningAppPackageName]. */
    var sessionMinutes: Int by mutableIntStateOf(0)
        private set

    /** How long going on buys, in minutes: one more round of the limit. */
    var limitMinutes: Int by mutableIntStateOf(0)
        private set

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        sessionMinutes = intent?.getIntExtra(EXTRA_SESSION_MINUTES, 0) ?: 0
        limitMinutes = intent?.getIntExtra(EXTRA_LIMIT_MINUTES, 0) ?: 0
        return super.onStartCommand(intent, flags, startId)
    }
}

/** Connects the [SessionLimitOverlayService] state to the break screen. */
@Composable
fun SessionLimitOverlay() {
    val context = LocalContext.current
    val service = context as? SessionLimitOverlayService
    val packageName = service?.runningAppPackageName.orEmpty()
    SessionLimitOverlayContent(
        appName = if (packageName.isEmpty()) "" else context.appLabel(packageName),
        sessionMinutes = service?.sessionMinutes ?: 0,
        limitMinutes = service?.limitMinutes ?: 0,
        onClose = { service?.leave() },
        onContinue = {
            service?.let {
                SessionLimitFeature.continueSession(it.runningAppPackageName)
                it.dismissOverlay()
            }
        },
    )
}

/**
 * The mindful break: how long the user has been in the app in one go, and two ways on: close it,
 * or go on for another round of the limit.
 */
@Composable
fun SessionLimitOverlayContent(
    appName: String,
    sessionMinutes: Int,
    limitMinutes: Int,
    onClose: () -> Unit,
    onContinue: () -> Unit,
) {
    InterventionScreen(
        icon = painterResource(id = R.drawable.ic_session_limit),
        title = stringResource(id = R.string.feature_sessionLimit_break_title),
        message = stringResource(id = R.string.feature_sessionLimit_break_message, appName, sessionMinutes),
    ) {
        InterventionPrimaryButton(
            text = stringResource(id = R.string.feature_sessionLimit_break_close, appName),
            onClick = onClose
        )
        InterventionSecondaryButton(
            text = stringResource(id = R.string.feature_sessionLimit_break_continue, limitMinutes),
            onClick = onContinue
        )
    }
}

@Preview
@Composable
private fun SessionLimitOverlayPreview() {
    SessionLimitOverlayContent(
        appName = "YouTube",
        sessionMinutes = 20,
        limitMinutes = 20,
        onClose = {},
        onContinue = {},
    )
}
