package de.lau5er.whatsthere.ui.admin

import androidx.compose.ui.text.input.ImeAction
import de.lau5er.whatsthere.ui.passwordsMismatch
import de.lau5er.whatsthere.ui.PasswordField
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lau5er.whatsthere.R
import de.lau5er.whatsthere.network.model.AdminHouseholdDto
import de.lau5er.whatsthere.network.model.AdminUserDto
import de.lau5er.whatsthere.ui.ConfirmDialog
import de.lau5er.whatsthere.ui.InviteDialog
import de.lau5er.whatsthere.ui.inviteLink
import de.lau5er.whatsthere.ui.TextInputDialog
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise

private sealed interface AdminDialog {
    data object CreateUser : AdminDialog
    data class Delete(val user: AdminUserDto) : AdminDialog
    data class Password(val user: AdminUserDto) : AdminDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(viewModel: AdminViewModel, onBack: () -> Unit) {
    val users by viewModel.users.collectAsStateWithLifecycle()
    val households by viewModel.households.collectAsStateWithLifecycle()
    val invite by viewModel.invite.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<AdminDialog?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    val householdNames = households.associate { it.id.toString() to it.name }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.administration)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Turquoise, titleContentColor = OnTurquoise, navigationIconContentColor = OnTurquoise
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Title(stringResource(R.string.users)) }
            items(users, key = { "user-" + it.id }) { user ->
                AdminCard {
                    Text(
                        user.username + if (user.isAdmin) " · " + stringResource(R.string.admin) else "",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        user.householdIds.mapNotNull { householdNames[it.toString()] }.joinToString()
                            .ifEmpty { stringResource(R.string.no_household) },
                        color = TextMedium
                    )
                    Row {
                        TextButton(onClick = { dialog = AdminDialog.Password(user) }) { Text(stringResource(R.string.set_password)) }
                        TextButton(onClick = { dialog = AdminDialog.Delete(user) }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
            item { OutlinedButton(onClick = { dialog = AdminDialog.CreateUser }) { Text(stringResource(R.string.create_user)) } }

            item { Title(stringResource(R.string.households)) }
            items(households, key = { "household-" + it.id }) { household ->
                AdminCard {
                    Text(household.name, style = MaterialTheme.typography.titleMedium)
                    household.members.forEach { member ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(member.username, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.removeMember(household.id.toString(), member.userId.toString()) }) {
                                Text(stringResource(R.string.remove))
                            }
                        }
                    }
                    TextButton(onClick = { viewModel.createInvite(household.id.toString()) }) { Text(stringResource(R.string.invite)) }
                }
            }
        }
    }

    invite?.let { InviteDialog(it.code, inviteLink(viewModel.serverUrl, it.code), it.expiresAt) { viewModel.invite.value = null } }

    val close = { dialog = null }
    when (val d = dialog) {
        AdminDialog.CreateUser -> CreateUserDialog(households, onDismiss = close) { name, password, admin, householdId ->
            viewModel.createUser(name, password, admin, householdId); close()
        }
        is AdminDialog.Delete -> ConfirmDialog(
            stringResource(R.string.delete_user_title, d.user.username), stringResource(R.string.delete_user_text),
            stringResource(R.string.delete), onDismiss = close
        ) { viewModel.deleteUser(d.user.id.toString()); close() }
        is AdminDialog.Password -> TextInputDialog(
            stringResource(R.string.set_password_for, d.user.username), stringResource(R.string.new_password),
            isPassword = true, onDismiss = close
        ) { viewModel.resetPassword(d.user.id.toString(), it); close() }
        null -> Unit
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.create_user)) },
        text = {
            Column {
                OutlinedTextField(username, { username = it }, label = { Text(stringResource(R.string.username)) }, singleLine = true)
                PasswordField(
                    password, { password = it }, stringResource(R.string.password),
                    supportingText = stringResource(R.string.password_rules), imeAction = ImeAction.Next
                )
                val mismatch = passwordsMismatch(password, passwordRepeat)
                PasswordField(
                    passwordRepeat, { passwordRepeat = it }, stringResource(R.string.password_repeat),
                    supportingText = if (mismatch) stringResource(R.string.passwords_differ) else null, isError = mismatch
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(isAdmin, { isAdmin = it })
                    Text(stringResource(R.string.admin))
                }
                Text(stringResource(R.string.household), style = MaterialTheme.typography.labelLarge)
                (listOf<Pair<String?, String>>(null to stringResource(R.string.no_household)) +
                    households.map { it.id.toString() to it.name }).forEach { (id, name) ->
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
            TextButton(onClick = { onConfirm(username, password, isAdmin, householdId) }, enabled = username.length >= 3 && password.length >= 8 && passwordRepeat == password) {
                Text(stringResource(R.string.create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
