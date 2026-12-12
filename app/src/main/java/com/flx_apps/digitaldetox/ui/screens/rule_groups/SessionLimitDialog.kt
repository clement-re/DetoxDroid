package com.flx_apps.digitaldetox.ui.screens.rule_groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.chargemap.compose.numberpicker.NumberPicker
import com.flx_apps.digitaldetox.R
import com.flx_apps.digitaldetox.features.SessionLimitFeature
import com.flx_apps.digitaldetox.rules.SessionLimitAction
import kotlin.math.abs

/**
 * The session time limit's picker: after how long in one go, and what happens then. Both in one
 * dialog, as they only make sense together.
 */
@Composable
fun SessionLimitDialog(
    initialMinutes: Int,
    initialAction: SessionLimitAction,
    onSave: (Int, SessionLimitAction) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    val choices = SessionLimitFeature.SessionLimitChoicesMinutes
    // a limit off the grid (a restored settings file can hold any minute) starts on the nearest
    var minutes by rememberSaveable { mutableIntStateOf(choices.minBy { abs(it - initialMinutes) }) }
    var action by rememberSaveable { mutableStateOf(initialAction) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(id = R.string.ruleGroups_step_sessionLimit_after)) },
        confirmButton = {
            TextButton(onClick = {
                onSave(minutes, action)
                onDismissRequest()
            }) { Text(text = stringResource(id = R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(id = R.string.action_cancel))
            }
        },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    NumberPicker(
                        value = minutes,
                        onValueChange = { minutes = it },
                        range = choices,
                        label = { context.getString(R.string.duration_minutes, it) },
                        dividersColor = MaterialTheme.colorScheme.onSurface,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                }
                Text(
                    text = stringResource(id = R.string.ruleGroups_step_sessionLimit_then),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                )
                Column(modifier = Modifier.selectableGroup()) {
                    SessionLimitAction.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = option == action,
                                    role = Role.RadioButton,
                                    onClick = { action = option }
                                )
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(selected = option == action, onClick = null)
                            Text(
                                text = stringResource(
                                    id = when (option) {
                                        SessionLimitAction.BREAK -> R.string.ruleGroups_step_sessionLimit_break
                                        SessionLimitAction.GRAY -> R.string.ruleGroups_step_sessionLimit_gray
                                    }
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    )
}
