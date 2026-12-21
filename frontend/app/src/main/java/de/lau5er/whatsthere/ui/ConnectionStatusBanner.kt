package de.lau5er.whatsthere.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.network.ConnectionStatus

@Composable
fun ConnectionStatusBanner(status: ConnectionStatus, syncError: String? = null) {
    val message = syncError ?: when (status) {
        ConnectionStatus.OFFLINE -> "Offline – changes are saved on this device and will sync when you're back online."
        ConnectionStatus.SERVER_UNAVAILABLE -> "Server unavailable – changes are saved on this device and will sync when the server responds."
        else -> return
    }
    val isSyncError = syncError != null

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
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            color = if (isSyncError || status == ConnectionStatus.OFFLINE) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onTertiaryContainer
            },
            style = MaterialTheme.typography.bodySmall
        )
    }
}
