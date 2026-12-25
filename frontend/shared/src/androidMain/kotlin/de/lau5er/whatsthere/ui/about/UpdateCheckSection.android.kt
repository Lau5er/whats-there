package de.lau5er.whatsthere.ui.about

import de.lau5er.whatsthere.resources.update_none
import de.lau5er.whatsthere.resources.update_found
import de.lau5er.whatsthere.resources.update_check_failed
import de.lau5er.whatsthere.resources.check_updates_now
import de.lau5er.whatsthere.data.AppUpdater
import de.lau5er.whatsthere.AppBuild
import org.jetbrains.compose.resources.getString
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.updates
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.update_check
import de.lau5er.whatsthere.resources.update_check_debug
import de.lau5er.whatsthere.resources.update_check_hint
import de.lau5er.whatsthere.ui.theme.TextMedium
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
actual fun UpdateCheckSection() {
    val app = AppContainer.instance
    var updateChecks by remember { mutableStateOf(app.session.updateChecksEnabled) }
    val scope = rememberCoroutineScope()
    Section {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.update_check), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Switch(
                checked = updateChecks,
                enabled = app.updates.isSupported,
                onCheckedChange = { on ->
                    updateChecks = on
                    app.session.updateChecksEnabled = on
                    scope.launch { app.updates.checkIfDue(force = on) }
                }
            )
        }
        Text(stringResource(Res.string.update_check_hint), color = TextMedium, style = MaterialTheme.typography.bodySmall)
        if (!app.updates.isSupported) {
            Text(stringResource(Res.string.update_check_debug), color = TextMedium, style = MaterialTheme.typography.bodySmall)
        }
        CheckNowButton(app.updates)
    }
}

// Looks for a new release right away and says what it found (an update also shows in the banner on top).
@Composable
private fun CheckNowButton(updater: AppUpdater) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    TextButton(
        enabled = updater.isSupported && !checking,
        onClick = {
            scope.launch {
                checking = true
                result = updater.checkNow().fold(
                    onSuccess = { update ->
                        if (update == null) getString(Res.string.update_none, AppBuild.VERSION_NAME)
                        else getString(Res.string.update_found, update.version)
                    },
                    onFailure = { getString(Res.string.update_check_failed) }
                )
                checking = false
            }
        }
    ) {
        if (checking) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        else Text(stringResource(Res.string.check_updates_now))
    }
    result?.let { Text(it, color = TextMedium, style = MaterialTheme.typography.bodySmall) }
}
