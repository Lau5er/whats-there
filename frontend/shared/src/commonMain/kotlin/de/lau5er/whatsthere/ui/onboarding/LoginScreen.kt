package de.lau5er.whatsthere.ui.onboarding

import de.lau5er.whatsthere.ui.formatShortTime
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Clock
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import de.lau5er.whatsthere.canChangeServer
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.network.AuthException
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.ui.PasswordField
import de.lau5er.whatsthere.ui.passwordsMismatch
import de.lau5er.whatsthere.ui.submitOnEnter
import de.lau5er.whatsthere.ui.theme.Turquoise
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

// What the login/registration form holds. Passwords are intentionally not saved across recreation.
@Stable
private class LoginForm {
    var isRegistering by mutableStateOf(false)
    var isSetup by mutableStateOf(false) // fresh server: the first account becomes admin
    var username by mutableStateOf("")
    var password by mutableStateOf("")
    var passwordRepeat by mutableStateOf("")
    var inviteCode by mutableStateOf("")
    var householdName by mutableStateOf("")
    var isLoading by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)

    val canSubmit: Boolean
        get() = username.isNotBlank() && password.isNotBlank() && !isLoading &&
            (!isRegistering || passwordRepeat == password) &&
            (!isRegistering || isSetup || inviteCode.isNotBlank())

    suspend fun submit(authRepository: AuthRepository): Result<Unit> = if (isRegistering) {
        authRepository.register(
            username.trim(), password, inviteCode,
            householdName = householdName.takeIf { isSetup },
            // The first list gets its name in the phone's language.
            listName = getString(Res.string.shopping_list).takeIf { isSetup }
        )
    } else {
        authRepository.login(username.trim(), password)
    }

    companion object {
        val Saver = listSaver<LoginForm, Any>(
            save = { listOf(it.isRegistering, it.username, it.inviteCode, it.householdName) },
            restore = {
                LoginForm().apply {
                    isRegistering = it[0] as Boolean
                    username = it[1] as String
                    inviteCode = it[2] as String
                    householdName = it[3] as String
                }
            }
        )
    }
}

@Composable
fun LoginScreen(
    authRepository: AuthRepository,
    onLoggedIn: () -> Unit,
    onChangeServer: () -> Unit
) {
    val form = rememberSaveable(saver = LoginForm.Saver) { LoginForm() }
    var setupChecked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        form.isSetup = authRepository.isSetupRequired()
        if (form.isSetup) form.isRegistering = true
        setupChecked = true
    }
    // Opened from an invite link (also while this screen is already showing): register with that code.
    val app = AppContainer.instance
    val serverUrl = remember { app.session.serverUrl.trimEnd('/') }
    val pendingInvite by app.pendingInvite.collectAsState()
    LaunchedEffect(pendingInvite, setupChecked) {
        val invite = pendingInvite ?: return@LaunchedEffect
        // For another server: App asks first, then opens a new login.
        if (!setupChecked || invite.server != serverUrl) return@LaunchedEffect
        if (!form.isSetup) {
            form.isRegistering = true
            form.inviteCode = invite.code
        }
        app.pendingInvite.value = null
    }
    val scope = rememberCoroutineScope()
    fun submit() {
        if (!form.canSubmit) return
        scope.launch {
            form.isLoading = true
            form.errorMessage = null
            val result = form.submit(authRepository)
            form.isLoading = false
            result
                .onSuccess {
                    form.password = ""
                    onLoggedIn()
                }
                .onFailure { form.errorMessage = it.authMessage() }
        }
    }
    LoginContent(form, serverUrl, onSubmit = ::submit, onChangeServer = onChangeServer)
}

@Composable
private fun LoginContent(form: LoginForm, serverUrl: String, onSubmit: () -> Unit, onChangeServer: () -> Unit) {
    val title = stringResource(
        when {
            form.isSetup -> Res.string.setup_title
            form.isRegistering -> Res.string.register_title
            else -> Res.string.login_title
        }
    )
    val subtitle = when {
        form.isSetup -> Res.string.setup_subtitle
        form.isRegistering -> Res.string.register_subtitle
        else -> Res.string.login_subtitle
    }
    val enabled = !form.isLoading
    OnboardingScaffold(title = title, modifier = Modifier.submitOnEnter(form.canSubmit, onSubmit)) {
        OnboardingHeader(headline = title, subtitle = stringResource(subtitle))
        // Where the password goes; the web app always talks to the server in the address bar.
        if (canChangeServer) Text(stringResource(Res.string.about_server, serverUrl))
        CredentialFields(
            username = form.username, onUsernameChange = { form.username = it },
            password = form.password, onPasswordChange = { form.password = it },
            passwordRepeat = form.passwordRepeat, onPasswordRepeatChange = { form.passwordRepeat = it },
            isRegistering = form.isRegistering, enabled = enabled, onDone = onSubmit
        )
        if (form.isSetup) HouseholdNameField(form.householdName, { form.householdName = it }, enabled)
        if (form.isRegistering && !form.isSetup) {
            InviteCodeField(form.inviteCode, { form.inviteCode = it.uppercase() }, enabled, onDone = onSubmit)
        }
        OnboardingButton(title, enabled = form.canSubmit, isLoading = form.isLoading, onClick = onSubmit)
        form.errorMessage?.let { OnboardingError(it) }
        if (!form.isSetup) {
            TextButton(
                onClick = {
                    form.isRegistering = !form.isRegistering
                    form.errorMessage = null
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(if (form.isRegistering) Res.string.have_account else Res.string.have_invite), color = Turquoise) }
        }
        if (canChangeServer) TextButton(onClick = onChangeServer, modifier = Modifier.fillMaxWidth()) {
            Text(text = stringResource(Res.string.change_server), color = Turquoise)
        }
    }
}

@Composable
private fun CredentialFields(
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    passwordRepeat: String,
    onPasswordRepeatChange: (String) -> Unit,
    isRegistering: Boolean,
    enabled: Boolean,
    onDone: () -> Unit
) {
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(Res.string.username)) },
        supportingText = if (isRegistering) ({ Text(stringResource(Res.string.username_rules)) }) else null,
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
        colors = onboardingFieldColors()
    )
    PasswordField(
        value = password,
        onValueChange = onPasswordChange,
        label = stringResource(Res.string.password),
        modifier = Modifier.fillMaxWidth(),
        supportingText = if (isRegistering) stringResource(Res.string.password_rules) else null,
        enabled = enabled,
        imeAction = if (isRegistering) ImeAction.Next else ImeAction.Done,
        onDone = onDone,
        colors = onboardingFieldColors()
    )
    if (!isRegistering) return
    val mismatch = passwordsMismatch(password, passwordRepeat)
    PasswordField(
        value = passwordRepeat,
        onValueChange = onPasswordRepeatChange,
        label = stringResource(Res.string.password_repeat),
        modifier = Modifier.fillMaxWidth(),
        supportingText = if (mismatch) stringResource(Res.string.passwords_differ) else null,
        isError = mismatch,
        enabled = enabled,
        imeAction = ImeAction.Next,
        colors = onboardingFieldColors()
    )
}

@Composable
private fun HouseholdNameField(value: String, onValueChange: (String) -> Unit, enabled: Boolean) = OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = Modifier.fillMaxWidth(),
    label = { Text(stringResource(Res.string.household_name_optional)) },
    placeholder = { Text(stringResource(Res.string.household_name_example)) },
    singleLine = true,
    enabled = enabled,
    colors = onboardingFieldColors()
)

@Composable
private fun InviteCodeField(value: String, onValueChange: (String) -> Unit, enabled: Boolean, onDone: () -> Unit) = OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = Modifier.fillMaxWidth(),
    label = { Text(stringResource(Res.string.invite_code)) },
    placeholder = { Text("ABCD-EFGH-JKLM") },
    singleLine = true,
    enabled = enabled,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
    keyboardActions = KeyboardActions(onDone = { onDone() }),
    colors = onboardingFieldColors()
)

// Locked after wrong passwords (or too many tries from here): say from when it works again.
private suspend fun Throwable.authMessage(): String {
    val error = this as? AuthException
    val retryAfter = error?.retryAfterSeconds?.takeIf { error.reason == AuthException.Reason.TOO_MANY_ATTEMPTS }
        ?: return getString(error.reasonText())
    val at = (Clock.System.now() + retryAfter.seconds).toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    return getString(Res.string.err_try_again_at, formatShortTime(at.time))
}

private fun AuthException?.reasonText(): StringResource = when (this?.reason) {
    AuthException.Reason.WRONG_CREDENTIALS -> Res.string.err_wrong_credentials
    AuthException.Reason.USERNAME_INVALID -> Res.string.username_rules
    AuthException.Reason.PASSWORD_INVALID -> Res.string.password_rules
    AuthException.Reason.USERNAME_TAKEN -> Res.string.err_username_taken
    AuthException.Reason.INVITE_INVALID -> Res.string.err_invite_invalid
    AuthException.Reason.TOO_MANY_ATTEMPTS -> Res.string.err_too_many_attempts
    else -> Res.string.err_server_unreachable
}

