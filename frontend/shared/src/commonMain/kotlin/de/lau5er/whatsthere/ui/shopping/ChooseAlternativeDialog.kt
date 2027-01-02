package de.lau5er.whatsthere.ui.shopping

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.cancel
import de.lau5er.whatsthere.resources.which_alternative
import de.lau5er.whatsthere.ui.AppAlertDialog
import org.jetbrains.compose.resources.stringResource

// Which of several alternatives was bought.
@Composable
internal fun ChooseAlternativeDialog(alternatives: List<PantryItemEntity>, onChoose: (String) -> Unit, onDismiss: () -> Unit) =
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.which_alternative)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                alternatives.forEach { TextButton({ onChoose(it.id) }, Modifier.fillMaxWidth()) { Text(it.customName) } }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
