package de.lau5er.whatsthere.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import de.lau5er.whatsthere.AppBuild
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.updates
import de.lau5er.whatsthere.get
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.permissions_allow
import de.lau5er.whatsthere.resources.permissions_allowed
import de.lau5er.whatsthere.resources.permissions_done
import de.lau5er.whatsthere.resources.permissions_intro
import de.lau5er.whatsthere.resources.permissions_location
import de.lau5er.whatsthere.resources.permissions_location_text
import de.lau5er.whatsthere.resources.permissions_notifications
import de.lau5er.whatsthere.resources.permissions_notifications_text
import de.lau5er.whatsthere.resources.permissions_title
import de.lau5er.whatsthere.resources.permissions_updates
import de.lau5er.whatsthere.resources.update_prompt_obtainium
import de.lau5er.whatsthere.resources.update_prompt_privacy
import de.lau5er.whatsthere.resources.update_prompt_text
import de.lau5er.whatsthere.ui.stores.hasLocationPermission
import de.lau5er.whatsthere.ui.theme.TextMedium
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

// Once after the first sign-in: everything the app would like to be allowed, each with why, in one place
// (instead of separate questions popping up over time). Lists only what is still open.
@Composable
fun SetupDialog() {
    val context = LocalContext.current
    val app = remember { AppContainer.get(context) }
    var done by remember { mutableStateOf(app.session.setupDone) }
    if (done) return
    val scope = rememberCoroutineScope()
    val asksNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var notifications by remember {
        mutableStateOf(!asksNotifications || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED)
    }
    var location by remember { mutableStateOf(hasLocationPermission(context)) }
    val asksUpdates = remember { app.updates.shouldAskOnce }
    var updates by remember { mutableStateOf(app.session.updateChecksEnabled) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        location = it.values.any { granted -> granted }
    }
    fun finish() {
        app.session.notificationsAsked = true
        app.session.storeAlertsAsked = true
        if (asksUpdates) {
            app.updates.answerPrompt(updates)
            if (updates) scope.launch { app.updates.checkIfDue(force = true) }
        }
        app.session.setupDone = true
        done = true
    }
    // Nothing left to ask (allowed before, e.g. coming from an older version): no dialog at all.
    LaunchedEffect(Unit) { if (notifications && location && !asksUpdates) finish() }

    AppAlertDialog(
        onDismissRequest = ::finish,
        title = { Text(stringResource(Res.string.permissions_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(Res.string.permissions_intro), style = MaterialTheme.typography.bodyMedium)
                if (asksNotifications) {
                    PermissionItem(Res.string.permissions_notifications, Res.string.permissions_notifications_text, notifications) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                PermissionItem(Res.string.permissions_location, Res.string.permissions_location_text, location) {
                    locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                }
                if (asksUpdates) UpdatesItem(updates) { updates = it }
            }
        },
        confirmButton = { TextButton(onClick = ::finish) { Text(stringResource(Res.string.permissions_done)) } }
    )
}

@Composable
private fun PermissionItem(
    title: org.jetbrains.compose.resources.StringResource,
    reason: org.jetbrains.compose.resources.StringResource,
    granted: Boolean,
    onAllow: () -> Unit
) = Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (granted) {
            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(Res.string.permissions_allowed), color = MaterialTheme.colorScheme.primary)
        } else {
            TextButton(onClick = onAllow) { Text(stringResource(Res.string.permissions_allow)) }
        }
    }
    Text(stringResource(reason), color = TextMedium, style = MaterialTheme.typography.bodySmall)
}

// Update checks against GitHub, or leave updating to Obtainium & co.
@Composable
private fun UpdatesItem(enabled: Boolean, onChange: (Boolean) -> Unit) = Column {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.permissions_updates), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = onChange)
    }
    Text(stringResource(Res.string.update_prompt_text), color = TextMedium, style = MaterialTheme.typography.bodySmall)
    Text(stringResource(Res.string.update_prompt_privacy), color = TextMedium, style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/${AppBuild.UPDATE_REPO}#installing-the-app".toUri()))
    }) { Text(stringResource(Res.string.update_prompt_obtainium)) }
}
