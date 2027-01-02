package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import org.jetbrains.compose.resources.stringResource

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String = "",
    isPassword: Boolean = false,
    minLength: Int = 1, // above 1 (passwords) the rule is shown under the field
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    val valid = value.isNotBlank() && value.length >= minLength
    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            val submit = Modifier.fillMaxWidth().submitOnEnter(valid) { onConfirm(value) }
            if (isPassword) {
                PasswordField(
                    value, { value = it }, label, submit,
                    supportingText = if (minLength > 1) stringResource(Res.string.password_rules) else null,
                    onDone = { if (valid) onConfirm(value) }
                )
            } else {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(value) }),
                    modifier = submit
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }, enabled = valid) { Text(stringResource(Res.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

@Composable
fun ChangePasswordDialog(onDismiss: () -> Unit, onConfirm: (current: String, new: String) -> Unit) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val mismatch = passwordsMismatch(new, repeat)
    val canSubmit = current.isNotBlank() && new.length >= MIN_PASSWORD_LENGTH && repeat == new
    val submit = { if (canSubmit) onConfirm(current, new) }
    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.change_password)) },
        text = {
            // Enter (web) or Done on the last field submits, like every other form.
            Column(Modifier.submitOnEnter(canSubmit, submit)) {
                PasswordField(
                    current,
                    { current = it },
                    stringResource(Res.string.current_password),
                    Modifier.fillMaxWidth(),
                    imeAction = ImeAction.Next
                )
                PasswordField(
                    new, { new = it }, stringResource(Res.string.new_password), Modifier.fillMaxWidth(),
                    supportingText = stringResource(Res.string.password_rules), imeAction = ImeAction.Next
                )
                PasswordField(
                    repeat, { repeat = it }, stringResource(Res.string.password_repeat), Modifier.fillMaxWidth(),
                    supportingText = if (mismatch) stringResource(Res.string.passwords_differ) else null, isError = mismatch,
                    onDone = submit
                )
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = canSubmit) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

const val MIN_PASSWORD_LENGTH = 8 // as on the server
