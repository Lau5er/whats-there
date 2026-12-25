package de.lau5er.whatsthere.ui.about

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
    }
}
