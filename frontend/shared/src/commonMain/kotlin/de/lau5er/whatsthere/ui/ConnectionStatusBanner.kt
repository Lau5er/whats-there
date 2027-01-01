package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.network.ConnectionStatus
import org.jetbrains.compose.resources.stringResource

@Composable
fun ConnectionStatusBanner(status: ConnectionStatus, syncError: String? = null) {
    // Offline explains itself (changes are kept); a sync error while offline would only alarm.
    val message = (if (status == ConnectionStatus.OFFLINE) null else syncError) ?: when (status) {
        ConnectionStatus.OFFLINE -> stringResource(Res.string.status_offline)
        ConnectionStatus.SERVER_UNAVAILABLE -> stringResource(Res.string.status_server_down)
        else -> return
    }
    val isSyncError = syncError != null && status != ConnectionStatus.OFFLINE

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (isSyncError || status == ConnectionStatus.OFFLINE) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        }
    ) {
        Text(
            text = message,
            modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            color = if (isSyncError || status == ConnectionStatus.OFFLINE) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onTertiaryContainer
            },
            style = MaterialTheme.typography.bodySmall
        )
    }
}
