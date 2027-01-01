package de.lau5er.whatsthere.ui.households

import de.lau5er.whatsthere.data.canSetUpPanel
import de.lau5er.whatsthere.data.local.HouseholdEntity
import de.lau5er.whatsthere.ui.SubPageTopBar
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.ui.AppAlertDialog
import de.lau5er.whatsthere.ui.ConfirmDialog
import de.lau5er.whatsthere.ui.InviteDialog
import de.lau5er.whatsthere.ui.TextInputDialog
import de.lau5er.whatsthere.ui.inviteLink
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.rememberLocalNetworkAccess
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import org.jetbrains.compose.resources.stringResource

private sealed interface HouseholdDialog {
    data object Create : HouseholdDialog
    data class Join(val code: String = "") : HouseholdDialog
    data class Rename(val id: String, val name: String) : HouseholdDialog
    data class Leave(val id: String, val name: String) : HouseholdDialog
    data class RestockList(val householdId: String, val current: String?) : HouseholdDialog
    data class SetUpPanel(val householdId: String) : HouseholdDialog
    data class NewList(val householdId: String?) : HouseholdDialog
    data class RenameList(val list: ShoppingListEntity) : HouseholdDialog
    data class ShareList(val list: ShoppingListEntity) : HouseholdDialog
    data class DeleteList(val list: ShoppingListEntity) : HouseholdDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdsScreen(viewModel: HouseholdsViewModel, onBack: () -> Unit) {
    val households by viewModel.households.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val invite by viewModel.invite.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<HouseholdDialog?>(viewModel.inviteCodeFromLink?.let { HouseholdDialog.Join(it) }) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            SubPageTopBar(stringResource(Res.string.households_and_lists), onBack = onBack)
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).readableWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            householdItems(households, lists, onInvite = viewModel::createInvite, onDialog = { dialog = it })

            item { SectionTitle(stringResource(Res.string.shopping_lists)) }
            items(lists, key = { "list-" + it.id }) { list ->
                ListCard(
                    list = list,
                    isOwner = list.ownerUserId == profile.userId || list.ownerUserId == null,
                    sharedWith = households.firstOrNull { it.household.id == list.householdId }?.household?.name,
                    onDialog = { dialog = it }
                )
            }
            item {
                OutlinedButton(onClick = { dialog = HouseholdDialog.NewList(households.firstOrNull()?.household?.id) }) {
                    Text(stringResource(Res.string.new_list))
                }
            }
        }
    }

    invite?.let { InviteDialog(it.code, inviteLink(viewModel.serverUrl, it.code), it.expiresAt) { viewModel.invite.value = null } }

    dialog?.let { HouseholdDialogs(it, viewModel, households, lists, close = { dialog = null }) }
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
    title: String = stringResource(Res.string.sharing),
    noneLabel: String = stringResource(Res.string.private_list),
    onConfirm: (String?) -> Unit
) {
    var selected by remember { mutableStateOf(current) }
    AppAlertDialog(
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
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

private fun LazyListScope.householdItems(
    households: List<HouseholdWithMembers>,
    lists: List<ShoppingListEntity>,
    onInvite: (householdId: String) -> Unit,
    onDialog: (HouseholdDialog) -> Unit
) {
    item { SectionTitle(stringResource(Res.string.households)) }
    if (households.isEmpty()) {
        item { Text(stringResource(Res.string.no_household_hint), color = TextMedium) }
    }
    items(households, key = { "household-" + it.household.id }) { (household, members) ->
        HouseholdCard(
            household = household,
            memberNames = members.map { it.username },
            householdLists = lists.filter { it.householdId == household.id },
            onInvite = { onInvite(household.id) },
            onDialog = onDialog
        )
    }
    item {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onDialog(HouseholdDialog.Create) }) { Text(stringResource(Res.string.create_household)) }
            OutlinedButton(onClick = { onDialog(HouseholdDialog.Join()) }) { Text(stringResource(Res.string.join_with_code)) }
        }
    }
}

@Composable
private fun HouseholdCard(
    household: HouseholdEntity,
    memberNames: List<String>,
    householdLists: List<ShoppingListEntity>,
    onInvite: () -> Unit,
    onDialog: (HouseholdDialog) -> Unit
) = SectionCard {
    Text(household.name, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(Res.string.members, memberNames.joinToString()), color = TextMedium, style = MaterialTheme.typography.bodyMedium)
    val restockName = householdLists.firstOrNull { it.id == household.restockListId }?.name
        ?: householdLists.minByOrNull { it.name }?.name
    Text(
        stringResource(Res.string.restock_list_current, restockName ?: stringResource(Res.string.restock_list_none)),
        color = TextMedium, style = MaterialTheme.typography.bodyMedium
    )
    FlowRow {
        TextButton(onClick = onInvite) { Text(stringResource(Res.string.invite)) }
        TextButton(onClick = { onDialog(HouseholdDialog.Rename(household.id, household.name)) }) { Text(stringResource(Res.string.rename)) }
        TextButton(onClick = { onDialog(HouseholdDialog.RestockList(household.id, household.restockListId)) }) {
            Text(stringResource(Res.string.restock_list))
        }
        if (canSetUpPanel) {
            TextButton(onClick = { onDialog(HouseholdDialog.SetUpPanel(household.id)) }) { Text(stringResource(Res.string.panel_setup)) }
        }
        TextButton(onClick = { onDialog(HouseholdDialog.Leave(household.id, household.name)) }) { Text(stringResource(Res.string.leave)) }
    }
}

@Composable
private fun ListCard(list: ShoppingListEntity, isOwner: Boolean, sharedWith: String?, onDialog: (HouseholdDialog) -> Unit) = SectionCard {
    Text(list.name, style = MaterialTheme.typography.titleMedium)
    Text(
        if (sharedWith != null) stringResource(Res.string.shared_with, sharedWith) else stringResource(Res.string.private_list),
        color = TextMedium, style = MaterialTheme.typography.bodyMedium
    )
    FlowRow {
        TextButton(onClick = { onDialog(HouseholdDialog.RenameList(list)) }) { Text(stringResource(Res.string.rename)) }
        if (isOwner) {
            TextButton(onClick = { onDialog(HouseholdDialog.ShareList(list)) }) { Text(stringResource(Res.string.sharing)) }
            TextButton(onClick = { onDialog(HouseholdDialog.DeleteList(list)) }) { Text(stringResource(Res.string.delete)) }
        }
    }
}

@Composable
private fun HouseholdDialogs(
    d: HouseholdDialog,
    viewModel: HouseholdsViewModel,
    households: List<HouseholdWithMembers>,
    lists: List<ShoppingListEntity>,
    close: () -> Unit
) {
    when (d) {
        HouseholdDialog.Create -> TextInputDialog(
            stringResource(Res.string.create_household),
            stringResource(Res.string.name),
            onDismiss = close
        ) {
            viewModel.createHousehold(it); close()
        }
        is HouseholdDialog.Join -> TextInputDialog(
            stringResource(Res.string.join_with_code),
            stringResource(Res.string.invite_code),
            d.code,
            onDismiss = close
        ) {
            viewModel.join(it); close()
        }
        is HouseholdDialog.Rename -> TextInputDialog(
            stringResource(Res.string.rename),
            stringResource(Res.string.name),
            d.name,
            onDismiss = close
        ) {
            viewModel.rename(d.id, it); close()
        }
        is HouseholdDialog.RestockList -> ShareListDialog(
            current = d.current,
            households = lists.filter { it.householdId == d.householdId }.map { it.id to it.name },
            title = stringResource(Res.string.restock_list),
            noneLabel = stringResource(Res.string.restock_list_default),
            onDismiss = close
        ) { viewModel.setRestockList(d.householdId, it); close() }
        is HouseholdDialog.SetUpPanel -> {
            val withLocalNetwork = rememberLocalNetworkAccess(onDenied = viewModel::localNetworkDenied)
            PanelSetupDialog(onDismiss = close) { code, ssid, password ->
                withLocalNetwork { viewModel.setUpPanel(d.householdId, code, ssid, password); close() }
            }
        }
        is HouseholdDialog.Leave -> ConfirmDialog(
            stringResource(Res.string.leave_household_title, d.name), stringResource(Res.string.leave_household_text),
            stringResource(Res.string.leave), onDismiss = close
        ) { viewModel.leave(d.id); close() }
        else -> ListDialogs(d, viewModel, households, close)
    }
}

@Composable
private fun ListDialogs(d: HouseholdDialog, viewModel: HouseholdsViewModel, households: List<HouseholdWithMembers>, close: () -> Unit) {
    when (d) {
        is HouseholdDialog.NewList -> TextInputDialog(
            stringResource(Res.string.new_list),
            stringResource(Res.string.name),
            onDismiss = close
        ) {
            viewModel.createList(it, d.householdId); close()
        }
        is HouseholdDialog.RenameList -> TextInputDialog(
            stringResource(Res.string.rename),
            stringResource(Res.string.name),
            d.list.name,
            onDismiss = close
        ) {
            viewModel.renameList(d.list.id, it); close()
        }
        is HouseholdDialog.ShareList -> ShareListDialog(
            current = d.list.householdId,
            households = households.map { it.household.id to it.household.name },
            onDismiss = close
        ) { viewModel.shareList(d.list.id, it); close() }
        is HouseholdDialog.DeleteList -> ConfirmDialog(
            stringResource(Res.string.delete_list_title, d.list.name), stringResource(Res.string.delete_list_text),
            stringResource(Res.string.delete), onDismiss = close
        ) { viewModel.deleteList(d.list.id); close() }
        else -> Unit
    }
}
