package de.lau5er.whatsthere.ui.onboarding

import de.lau5er.whatsthere.ui.passwordsMismatch
import de.lau5er.whatsthere.ui.PasswordField
import androidx.compose.runtime.collectAsState
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.network.AuthException
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextLight
import de.lau5er.whatsthere.ui.theme.Turquoise
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import de.lau5er.whatsthere.R

@Composable
fun LoginScreen(
    authRepository: AuthRepository,
    onLoggedIn: () -> Unit,
    onChangeServer: () -> Unit
) {
    var isRegistering by rememberSaveable { mutableStateOf(false) }
    var inviteCode by rememberSaveable { mutableStateOf("") }
    var householdName by rememberSaveable { mutableStateOf("") }
    var isSetup by remember { mutableStateOf(false) }
    val app = AppContainer.get(LocalContext.current)
    var setupChecked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isSetup = authRepository.isSetupRequired()
        if (isSetup) isRegistering = true
        setupChecked = true
    }
    // Opened from an invite link (also while this screen is already showing): register with that code.
    val pendingInvite by app.pendingInvite.collectAsState()
    LaunchedEffect(pendingInvite, setupChecked) {
        val invite = pendingInvite ?: return@LaunchedEffect
        if (!setupChecked) return@LaunchedEffect
        if (!isSetup) {
            isRegistering = true
            inviteCode = invite.code
        }
        app.pendingInvite.value = null
    }
    var username by rememberSaveable { mutableStateOf("") }
    // Passwords are intentionally kept out of rememberSaveable.
    var password by remember { mutableStateOf("") }
    var passwordRepeat by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val canSubmit = username.isNotBlank() && password.isNotBlank() && !isLoading &&
        (!isRegistering || passwordRepeat == password) &&
        (!isRegistering || isSetup || inviteCode.isNotBlank())
    val title = stringResource(
        when {
            isSetup -> R.string.setup_title
            isRegistering -> R.string.register_title
            else -> R.string.login_title
        }
    )

    OnboardingScaffold(title = title) {
        OnboardingHeader(
            headline = title,
            subtitle = stringResource(
                when {
                    isSetup -> R.string.setup_subtitle
                    isRegistering -> R.string.register_subtitle
                    else -> R.string.login_subtitle
                }
            )
        )

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.username)) },
            supportingText = if (isRegistering) {
                { Text(stringResource(R.string.username_rules)) }
            } else null,
            singleLine = true,
            enabled = !isLoading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
            colors = onboardingFieldColors()
        )

        PasswordField(
            value = password,
            onValueChange = { password = it },
            label = stringResource(R.string.password),
            modifier = Modifier.fillMaxWidth(),
            supportingText = if (isRegistering) stringResource(R.string.password_rules) else null,
            enabled = !isLoading,
            imeAction = if (isRegistering) ImeAction.Next else ImeAction.Done,
            colors = onboardingFieldColors()
        )

        if (isRegistering) {
            val mismatch = passwordsMismatch(password, passwordRepeat)
            PasswordField(
                value = passwordRepeat,
                onValueChange = { passwordRepeat = it },
                label = stringResource(R.string.password_repeat),
                modifier = Modifier.fillMaxWidth(),
                supportingText = if (mismatch) stringResource(R.string.passwords_differ) else null,
                isError = mismatch,
                enabled = !isLoading,
                imeAction = ImeAction.Next,
                colors = onboardingFieldColors()
            )
        }

        if (isSetup) {
            OutlinedTextField(
                value = householdName,
                onValueChange = { householdName = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.household_name_optional)) },
                placeholder = { Text(stringResource(R.string.household_name_example)) },
                singleLine = true,
                enabled = !isLoading,
                colors = onboardingFieldColors()
            )
        }

        if (isRegistering && !isSetup) {
            OutlinedTextField(
                value = inviteCode,
                onValueChange = { inviteCode = it.uppercase() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.invite_code)) },
                placeholder = { Text("ABCD-EFGH-JKLM") },
                singleLine = true,
                enabled = !isLoading,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                colors = onboardingFieldColors()
            )
        }

        Button(
            onClick = {
                scope.launch {
                    isLoading = true
                    errorMessage = null
                    val result = if (isRegistering) authRepository.register(
                        username.trim(), password, inviteCode,
                        householdName = householdName.takeIf { isSetup },
                        // The first list gets its name in the phone's language.
                        listName = context.getString(R.string.shopping_list).takeIf { isSetup }
                    )
                    else authRepository.login(username.trim(), password)
                    isLoading = false
                    result
                        .onSuccess {
                            password = ""
                            onLoggedIn()
                        }
                        .onFailure { errorMessage = context.getString(it.authMessage()) }
                }
            },
            enabled = canSubmit,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = Turquoise,
                contentColor = SurfaceWhite,
                disabledContainerColor = TextLight,
                disabledContentColor = SurfaceWhite
            )
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = SurfaceWhite, strokeWidth = 2.dp)
            } else {
                Text(text = title, fontWeight = FontWeight.Bold)
            }
        }

        errorMessage?.let {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }

        if (!isSetup) {
            TextButton(
                onClick = {
                    isRegistering = !isRegistering
                    errorMessage = null
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(if (isRegistering) R.string.have_account else R.string.have_invite),
                    color = Turquoise
                )
            }
        }

        TextButton(onClick = onChangeServer, modifier = Modifier.fillMaxWidth()) {
            Text(text = stringResource(R.string.change_server), color = Turquoise)
        }
    }
}

private fun Throwable.authMessage(): Int = when ((this as? AuthException)?.reason) {
    AuthException.Reason.WRONG_CREDENTIALS -> R.string.err_wrong_credentials
    AuthException.Reason.USERNAME_INVALID -> R.string.username_rules
    AuthException.Reason.PASSWORD_INVALID -> R.string.password_rules
    AuthException.Reason.USERNAME_TAKEN -> R.string.err_username_taken
    AuthException.Reason.INVITE_INVALID -> R.string.err_invite_invalid
    AuthException.Reason.TOO_MANY_ATTEMPTS -> R.string.err_too_many_attempts
    else -> R.string.err_server_unreachable
}

