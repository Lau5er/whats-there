package de.lau5er.whatsthere.ui.admin

import kotlin.time.Clock
import de.lau5er.whatsthere.ui.formatShortTime
import org.jetbrains.compose.resources.StringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import kotlinx.datetime.TimeZoneContext
import de.lau5er.whatsthere.ui.SubPageTopBar
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lau5er.whatsthere.network.model.AdminHouseholdDto
import de.lau5er.whatsthere.network.model.AdminUserDto
import de.lau5er.whatsthere.network.model.FailedLoginDto
import de.lau5er.whatsthere.ui.AppAlertDialog
import de.lau5er.whatsthere.ui.ConfirmDialog
import de.lau5er.whatsthere.ui.InviteDialog
import de.lau5er.whatsthere.ui.MIN_PASSWORD_LENGTH
import de.lau5er.whatsthere.ui.PasswordField
import de.lau5er.whatsthere.ui.TextInputDialog
import de.lau5er.whatsthere.ui.formatShortDateTime
import de.lau5er.whatsthere.ui.inviteLink
import de.lau5er.whatsthere.ui.passwordsMismatch
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

private sealed interface AdminDialog {
    data object CreateUser : AdminDialog
    data class Delete(val user: AdminUserDto) : AdminDialog
    data class Password(val user: AdminUserDto) : AdminDialog
}

// What the administration shows: users, households, or the failed sign-ins (also opened from the alert).
enum class AdminTab { Users, Households, SignIns }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(viewModel: AdminViewModel, onBack: () -> Unit, initialTab: AdminTab = AdminTab.Users) {
    val users by viewModel.users.collectAsStateWithLifecycle()
    val households by viewModel.households.collectAsStateWithLifecycle()
    val failedLogins by viewModel.failedLogins.collectAsStateWithLifecycle()
    val invite by viewModel.invite.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var dialog by remember { mutableStateOf<AdminDialog?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    val householdNames = households.associate { it.id to it.name }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { SubPageTopBar(stringResource(Res.string.administration), onBack = onBack) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab.ordinal) {
                AdminTab.entries.forEach {
                    Tab(selected = tab == it, onClick = { tab = it }, text = { Text(stringResource(it.label)) })
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize().readableWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (tab) {
                    AdminTab.Users -> {
                        items(users, key = { "user-" + it.id }) { user ->
                            UserCard(
                                user, householdNames,
                                isYou = user.id == viewModel.ownUserId,
                                onAdminChange = { viewModel.setAdmin(user.id, it) },
                                onUnlock = { viewModel.unlock(user.id) },
                                onDialog = { dialog = it }
                            )
                        }
                        item {
                            OutlinedButton(onClick = { dialog = AdminDialog.CreateUser }) { Text(stringResource(Res.string.create_user)) }
                        }
                    }
                    AdminTab.Households -> items(households, key = { "household-" + it.id }) { household ->
                        AdminHouseholdCard(
                            household,
                            onRemoveMember = { viewModel.removeMember(household.id, it) },
                            onInvite = { viewModel.createInvite(household.id) }
                        )
                    }
                    AdminTab.SignIns -> failedLoginItems(failedLogins)
                }
            }
        }
    }

    invite?.let { InviteDialog(it.code, inviteLink(viewModel.serverUrl, it.code), it.expiresAt) { viewModel.invite.value = null } }
    dialog?.let { AdminDialogs(it, viewModel, households, close = { dialog = null }) }
}

private val AdminTab.label: StringResource
    get() = when (this) {
        AdminTab.Users -> Res.string.users
        AdminTab.Households -> Res.string.households
        AdminTab.SignIns -> Res.string.sign_ins_tab
    }

// Wrong usernames or passwords (also the ones the lockout rejected), newest first.
private fun LazyListScope.failedLoginItems(failedLogins: List<FailedLoginDto>) {
    // How the lock works (the alert banner only names who keeps failing).
    item { Text(stringResource(Res.string.failed_logins_info), color = TextMedium, style = MaterialTheme.typography.bodySmall) }
    if (failedLogins.isEmpty()) item { Text(stringResource(Res.string.failed_logins_none), color = TextMedium) }
    items(failedLogins) { attempt ->
        AdminCard {
            Text(
                attempt.username.ifEmpty { stringResource(Res.string.failed_login_invalid_name) },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                listOfNotNull(
                    formatShortDateTime(attempt.at.toLocalDateTime(TimeZoneContext.System.currentTimeZone())),
                    attempt.ipAddress?.let { "IP $it" },
                    stringResource(Res.string.failed_login_unknown_user).takeIf { !attempt.knownUser },
                    stringResource(Res.string.failed_login_blocked).takeIf { attempt.blocked }
                ).joinToString(" · "),
                color = TextMedium
            )
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Turquoise)
}

@Composable
private fun AdminCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

@Composable
private fun CreateUserDialog(
    households: List<AdminHouseholdDto>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Boolean, String?) -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordRepeat by remember { mutableStateOf("") }
    var isAdmin by remember { mutableStateOf(false) }
    var householdId by remember { mutableStateOf<String?>(null) }
    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.create_user)) },
        text = {
            Column {
                OutlinedTextField(username, { username = it }, label = { Text(stringResource(Res.string.username)) }, singleLine = true)
                PasswordField(
                    password, { password = it }, stringResource(Res.string.password),
                    supportingText = stringResource(Res.string.password_rules), imeAction = ImeAction.Next
                )
                val mismatch = passwordsMismatch(password, passwordRepeat)
                PasswordField(
                    passwordRepeat, { passwordRepeat = it }, stringResource(Res.string.password_repeat),
                    supportingText = if (mismatch) stringResource(Res.string.passwords_differ) else null, isError = mismatch
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(isAdmin, { isAdmin = it })
                    Text(stringResource(Res.string.admin))
                }
                Text(stringResource(Res.string.household), style = MaterialTheme.typography.labelLarge)
                (listOf<Pair<String?, String>>(null to stringResource(Res.string.no_household)) +
                    households.map { it.id to it.name }).forEach { (id, name) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(householdId == id, role = Role.RadioButton) { householdId = id },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(householdId == id, onClick = null)
                        Text(name, Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(username, password, isAdmin, householdId) },
                enabled = username.length >= 3 && password.length >= 8 && passwordRepeat == password
            ) {
                Text(stringResource(Res.string.create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

// Admins can make others admins or take the role away again; never their own, so one admin always remains.
@Composable
private fun UserCard(
    user: AdminUserDto,
    householdNames: Map<String, String>,
    isYou: Boolean,
    onAdminChange: (Boolean) -> Unit,
    onUnlock: () -> Unit,
    onDialog: (AdminDialog) -> Unit
) = AdminCard {
    Text(user.username + if (isYou) " (" + stringResource(Res.string.you) + ")" else "", style = MaterialTheme.typography.titleMedium)
    Text(
        user.householdIds.mapNotNull { householdNames[it] }.joinToString().ifEmpty { stringResource(Res.string.no_household) },
        color = TextMedium
    )
    // Only while it lasts: the list is not reloaded when a lock runs out.
    user.lockedUntil?.takeIf { it > Clock.System.now() }?.let { until ->
        val time = formatShortTime(until.toLocalDateTime(TimeZoneContext.System.currentTimeZone()).time)
        Text(stringResource(Res.string.locked_until, time), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onUnlock) { Text(stringResource(Res.string.unlock)) }
    }
    // The server refuses to make a pantry panel an admin.
    if (user.isPanel != true) {
        val switchLabel = stringResource(Res.string.admin_role_of, user.username)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.admin), modifier = Modifier.weight(1f))
            Switch(
                checked = user.isAdmin,
                onCheckedChange = onAdminChange,
                enabled = !isYou,
                modifier = Modifier.semantics { contentDescription = switchLabel }
            )
        }
    }
    Row {
        TextButton(onClick = { onDialog(AdminDialog.Password(user)) }) { Text(stringResource(Res.string.set_password)) }
        if (!isYou) TextButton(onClick = { onDialog(AdminDialog.Delete(user)) }) { Text(stringResource(Res.string.delete)) }
    }
}

@Composable
private fun AdminHouseholdCard(household: AdminHouseholdDto, onRemoveMember: (userId: String) -> Unit, onInvite: () -> Unit) = AdminCard {
    Text(household.name, style = MaterialTheme.typography.titleMedium)
    household.members.forEach { member ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(member.username, modifier = Modifier.weight(1f))
            TextButton(onClick = { onRemoveMember(member.userId) }) { Text(stringResource(Res.string.remove)) }
        }
    }
    TextButton(onClick = onInvite) { Text(stringResource(Res.string.invite)) }
}

@Composable
private fun AdminDialogs(d: AdminDialog, viewModel: AdminViewModel, households: List<AdminHouseholdDto>, close: () -> Unit) {
    when (d) {
        AdminDialog.CreateUser -> CreateUserDialog(households, onDismiss = close) { name, password, admin, householdId ->
            viewModel.createUser(name, password, admin, householdId); close()
        }
        is AdminDialog.Delete -> ConfirmDialog(
            stringResource(Res.string.delete_user_title, d.user.username), stringResource(Res.string.delete_user_text),
            stringResource(Res.string.delete), onDismiss = close
        ) { viewModel.deleteUser(d.user.id); close() }
        is AdminDialog.Password -> TextInputDialog(
            stringResource(Res.string.set_password_for, d.user.username), stringResource(Res.string.new_password),
            isPassword = true, minLength = MIN_PASSWORD_LENGTH, onDismiss = close
        ) { viewModel.resetPassword(d.user.id, it); close() }
    }
}
