package de.lau5er.whatsthere.ui

import kotlinx.datetime.TimeZoneContext
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.ui.theme.TextMedium
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import kotlin.time.Instant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

// https://<server>/invite/<code>: the server's page opens the app with server and code filled in.
fun inviteLink(serverUrl: String, code: String) = serverUrl.trimEnd('/') + "/invite/" + code

@Composable
fun InviteDialog(code: String, link: String, expiresAt: Instant, onDismiss: () -> Unit) {
    val share = rememberShareText()
    val expires = formatShortDateTime(expiresAt.toLocalDateTime(TimeZoneContext.System.currentTimeZone()))
    val shareText = stringResource(Res.string.invite_share_text, link, code)
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.invite_title)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                QrCode(link)
                Text(stringResource(Res.string.invite_scan_hint), color = TextMedium, style = MaterialTheme.typography.bodySmall)
                Text(code, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.invite_hint, expires), color = TextMedium, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { share(shareText) }) { Text(stringResource(Res.string.share_link)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } }
    )
}

// Always dark on white with a quiet zone, also in dark mode: that is what camera apps can read.
@Composable
private fun QrCode(text: String) {
    Image(
        painter = rememberQrCodePainter(text),
        contentDescription = null,
        modifier = Modifier
            .size(200.dp)
            .background(Color.White, RoundedCornerShape(8.dp))
            .padding(12.dp)
    )
}
