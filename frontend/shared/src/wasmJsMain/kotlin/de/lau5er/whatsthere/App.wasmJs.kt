package de.lau5er.whatsthere

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.insecure_connection
import org.jetbrains.compose.resources.stringResource

private fun isSecureContext(): Boolean = js("window.isSecureContext")

// Browsers keep offline storage and the camera to HTTPS (and localhost); say so instead of failing quietly.
@Composable
actual fun PlatformExtras(isLoggedIn: Boolean, route: String?) {
    if (isSecureContext()) return
    Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(
            stringResource(Res.string.insecure_connection),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
