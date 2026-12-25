package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.ui.StartupPrompts
import de.lau5er.whatsthere.resources.*
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lau5er.whatsthere.AppBuild
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.updates
import de.lau5er.whatsthere.get
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

// Same place and shape as the connection banner, in a calm colour and with actions.
@Composable
fun UpdateBanner() {
    val context = LocalContext.current
    val updater = remember { AppContainer.get(context).updates }
    val update by updater.available.collectAsStateWithLifecycle()
    val progress by updater.progress.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var askPermission by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current = update ?: return

    Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
        // Last thing on screen: keep the buttons clear of the gesture bar.
        Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            val percent = progress
            if (percent != null) {
                Text(stringResource(Res.string.update_downloading, percent), style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        error ?: stringResource(Res.string.update_available, current.version),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { updater.dismiss(current) }) { Text(stringResource(Res.string.update_later)) }
                    TextButton(onClick = {
                        if (!updater.canInstall()) askPermission = true
                        else scope.launch {
                            error = updater.install(current).exceptionOrNull()?.let { getString(
                                Res.string.update_failed,
                                it.message.orEmpty()
                            ) }
                        }
                    }) { Text(stringResource(Res.string.update_install)) }
                }
            }
        }
    }

    if (askPermission) AlertDialog(
        onDismissRequest = { askPermission = false },
        title = { Text(stringResource(Res.string.update_permission_title)) },
        text = { Text(stringResource(Res.string.update_permission_text)) },
        confirmButton = {
            TextButton(onClick = {
                askPermission = false
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
            }) { Text(stringResource(Res.string.update_permission_open)) }
        },
        dismissButton = { TextButton(onClick = { askPermission = false }) { Text(stringResource(Res.string.cancel)) } }
    )
}

// One-time question after the first sign-in: let the app check for updates, or use Obtainium & co.
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current
    val updater = remember { AppContainer.get(context).updates }
    var show by remember { mutableStateOf(updater.shouldAskOnce && StartupPrompts.mayAsk("updates")) }
    val scope = rememberCoroutineScope()
    if (!show) return
    fun answer(enable: Boolean) {
        updater.answerPrompt(enable)
        show = false
        if (enable) scope.launch { updater.checkIfDue(force = true) }
    }
    AlertDialog(
        onDismissRequest = { answer(false) },
        title = { Text(stringResource(Res.string.update_prompt_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.update_prompt_text))
                Text(stringResource(Res.string.update_prompt_privacy), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    context.startActivity(Intent(
                        Intent.ACTION_VIEW,
                        "https://github.com/${AppBuild.UPDATE_REPO}#installing-the-app".toUri()
                    ))
                }) { Text(stringResource(Res.string.update_prompt_obtainium)) }
            }
        },
        confirmButton = { TextButton(onClick = { answer(true) }) { Text(stringResource(Res.string.update_prompt_enable)) } },
        dismissButton = { TextButton(onClick = { answer(false) }) { Text(stringResource(Res.string.update_prompt_later)) } }
    )
}
