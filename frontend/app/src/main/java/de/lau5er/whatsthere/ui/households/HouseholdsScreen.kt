package de.lau5er.whatsthere.ui.households

import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import android.content.Intent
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lau5er.whatsthere.R
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.ui.ChangePasswordDialog
import de.lau5er.whatsthere.ui.ConfirmDialog
import de.lau5er.whatsthere.ui.InviteDialog
import de.lau5er.whatsthere.ui.inviteLink
import de.lau5er.whatsthere.ui.TextInputDialog
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private sealed interface HouseholdDialog {
    data object Create : HouseholdDialog
    data class Join(val code: String = "") : HouseholdDialog
    data object ChangePassword : HouseholdDialog
    data class Rename(val id: String, val name: String) : HouseholdDialog
    data class Leave(val id: String, val name: String) : HouseholdDialog
    data class RestockList(val householdId: String, val current: String?) : HouseholdDialog
    data class NewList(val householdId: String?) : HouseholdDialog
    data class RenameList(val list: ShoppingListEntity) : HouseholdDialog
    data class ShareList(val list: ShoppingListEntity) : HouseholdDialog
    data class DeleteList(val list: ShoppingListEntity) : HouseholdDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdsScreen(viewModel: HouseholdsViewModel, onBack: () -> Unit, onAdminClick: () -> Unit) {
    val households by viewModel.households.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val invite by viewModel.invite.collectAsStateWithLifecycle()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(viewModel::export)
    }
    var dialog by remember { mutableStateOf<HouseholdDialog?>(viewModel.inviteCodeFromLink?.let { HouseholdDialog.Join(it) }) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.households_and_lists)) },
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
            item { SectionTitle(stringResource(R.string.households)) }
            if (households.isEmpty()) {
                item { Text(stringResource(R.string.no_household_hint), color = TextMedium) }
            }
            items(households, key = { "household-" + it.household.id }) { (household, members) ->
                SectionCard {
                    Text(household.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.members, members.joinToString { it.username }),
                        color = TextMedium, style = MaterialTheme.typography.bodyMedium
                    )
                    val householdLists = lists.filter { it.householdId == household.id }
                    val restockName = householdLists.firstOrNull { it.id == household.restockListId }?.name
                        ?: householdLists.minByOrNull { it.name }?.name
                    Text(
                        stringResource(R.string.restock_list_current, restockName ?: stringResource(R.string.restock_list_none)),
                        color = TextMedium, style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { viewModel.createInvite(household.id) }) { Text(stringResource(R.string.invite)) }
                        TextButton(onClick = { dialog = HouseholdDialog.RestockList(household.id, household.restockListId) }) {
                            Text(stringResource(R.string.restock_list))
                        }
                        TextButton(onClick = { dialog = HouseholdDialog.Rename(household.id, household.name) }) {
                            Text(stringResource(R.string.rename))
                        }
                        TextButton(onClick = { dialog = HouseholdDialog.Leave(household.id, household.name) }) {
                            Text(stringResource(R.string.leave))
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { dialog = HouseholdDialog.Create }) { Text(stringResource(R.string.create_household)) }
                    OutlinedButton(onClick = { dialog = HouseholdDialog.Join() }) { Text(stringResource(R.string.join_with_code)) }
                }
            }

            item { SectionTitle(stringResource(R.string.shopping_lists)) }
            items(lists, key = { "list-" + it.id }) { list ->
                val owner = list.ownerUserId == profile.userId || list.ownerUserId == null
                val sharedWith = households.firstOrNull { it.household.id == list.householdId }?.household?.name
                SectionCard {
                    Text(list.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (sharedWith != null) stringResource(R.string.shared_with, sharedWith) else stringResource(R.string.private_list),
                        color = TextMedium, style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { dialog = HouseholdDialog.RenameList(list) }) { Text(stringResource(R.string.rename)) }
                        if (owner) {
                            TextButton(onClick = { dialog = HouseholdDialog.ShareList(list) }) { Text(stringResource(R.string.sharing)) }
                            TextButton(onClick = { dialog = HouseholdDialog.DeleteList(list) }) { Text(stringResource(R.string.delete)) }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { dialog = HouseholdDialog.NewList(households.firstOrNull()?.household?.id) }) {
                    Text(stringResource(R.string.new_list))
                }
            }

            item { SectionTitle(stringResource(R.string.account)) }
            item {
                SectionCard {
                    Text(stringResource(R.string.signed_in_as, profile.username.orEmpty()), style = MaterialTheme.typography.bodyLarge)
                    Column {
                        TextButton(onClick = { dialog = HouseholdDialog.ChangePassword }) { Text(stringResource(R.string.change_password)) }
                        TextButton(onClick = { exportLauncher.launch("whats-there-${java.time.LocalDate.now()}.csv") }) {
                            Text(stringResource(R.string.export_data))
                        }
                        if (profile.isAdmin) {
                            TextButton(onClick = onAdminClick) { Text(stringResource(R.string.administration)) }
                        }
                    }
                }
            }
        }
    }

    invite?.let { InviteDialog(it.code, inviteLink(viewModel.serverUrl, it.code), it.expiresAt) { viewModel.invite.value = null } }

    val close = { dialog = null }
    when (val d = dialog) {
        HouseholdDialog.Create -> TextInputDialog(stringResource(R.string.create_household), stringResource(R.string.name), onDismiss = close) {
            viewModel.createHousehold(it); close()
        }
        is HouseholdDialog.Join -> TextInputDialog(stringResource(R.string.join_with_code), stringResource(R.string.invite_code), d.code, onDismiss = close) {
            viewModel.join(it); close()
        }
        HouseholdDialog.ChangePassword -> ChangePasswordDialog(onDismiss = close) { current, new ->
            viewModel.changePassword(current, new); close()
        }
        is HouseholdDialog.Rename -> TextInputDialog(stringResource(R.string.rename), stringResource(R.string.name), d.name, onDismiss = close) {
            viewModel.rename(d.id, it); close()
        }
        is HouseholdDialog.RestockList -> ShareListDialog(
            current = d.current,
            households = lists.filter { it.householdId == d.householdId }.map { it.id to it.name },
            title = stringResource(R.string.restock_list),
            noneLabel = stringResource(R.string.restock_list_default),
            onDismiss = close
        ) { viewModel.setRestockList(d.householdId, it); close() }
        is HouseholdDialog.Leave -> ConfirmDialog(
            stringResource(R.string.leave_household_title, d.name), stringResource(R.string.leave_household_text),
            stringResource(R.string.leave), onDismiss = close
        ) { viewModel.leave(d.id); close() }
        is HouseholdDialog.NewList -> TextInputDialog(stringResource(R.string.new_list), stringResource(R.string.name), onDismiss = close) {
            viewModel.createList(it, d.householdId); close()
        }
        is HouseholdDialog.RenameList -> TextInputDialog(stringResource(R.string.rename), stringResource(R.string.name), d.list.name, onDismiss = close) {
            viewModel.renameList(d.list.id, it); close()
        }
        is HouseholdDialog.ShareList -> ShareListDialog(
            current = d.list.householdId,
            households = households.map { it.household.id to it.household.name },
            onDismiss = close
        ) { viewModel.shareList(d.list.id, it); close() }
        is HouseholdDialog.DeleteList -> ConfirmDialog(
            stringResource(R.string.delete_list_title, d.list.name), stringResource(R.string.delete_list_text),
            stringResource(R.string.delete), onDismiss = close
        ) { viewModel.deleteList(d.list.id); close() }
        null -> Unit
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Turquoise)
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

@Composable
private fun ShareListDialog(
    current: String?,
    households: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.sharing),
    noneLabel: String = stringResource(R.string.private_list),
    onConfirm: (String?) -> Unit
) {
    var selected by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                (listOf<Pair<String?, String>>(null to noneLabel) + households).forEach { (id, name) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = selected == id, role = Role.RadioButton) { selected = id },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected == id, onClick = null)
                        Text(name, Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
