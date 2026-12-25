package de.lau5er.whatsthere.ui.account

import de.lau5er.whatsthere.resources.full_sync_hint
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.account
import de.lau5er.whatsthere.resources.admin
import de.lau5er.whatsthere.resources.change_password
import de.lau5er.whatsthere.resources.export_data
import de.lau5er.whatsthere.resources.full_sync
import de.lau5er.whatsthere.resources.log_out
import de.lau5er.whatsthere.resources.signed_in_as
import de.lau5er.whatsthere.ui.ChangePasswordDialog
import de.lau5er.whatsthere.ui.SubPageTopBar
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.rememberFileSaver
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.Turquoise
import de.lau5er.whatsthere.ui.today
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(viewModel: AccountViewModel, onBack: () -> Unit, onLogoutClick: () -> Unit) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val saveExport = rememberFileSaver("text/csv", viewModel::export)
    var changingPassword by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { SubPageTopBar(stringResource(Res.string.account), onBack = onBack) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).readableWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
                    AccountRow(
                        Icons.Default.Person,
                        stringResource(Res.string.signed_in_as, profile.username.orEmpty()),
                        supporting = if (profile.isAdmin) stringResource(Res.string.admin) else null
                    )
                    HorizontalDivider()
                    AccountRow(Icons.Default.Lock, stringResource(Res.string.change_password)) { changingPassword = true }
                    AccountRow(Icons.Default.FileDownload, stringResource(Res.string.export_data)) {
                        saveExport("whats-there-${today()}.csv")
                    }
                    AccountRow(
                        Icons.Default.Sync,
                        stringResource(Res.string.full_sync),
                        supporting = stringResource(Res.string.full_sync_hint),
                        busy = isSyncing
                    ) {
                        if (!isSyncing) viewModel.fullSync()
                    }
                    HorizontalDivider()
                    AccountRow(Icons.AutoMirrored.Filled.Logout, stringResource(Res.string.log_out), onClick = onLogoutClick)
                }
            }
        }
    }
    if (changingPassword) {
        ChangePasswordDialog(onDismiss = { changingPassword = false }) { current, new ->
            viewModel.changePassword(current, new)
            changingPassword = false
        }
    }
}

// One line of the account card; without [onClick] it only shows information.
@Composable
private fun AccountRow(
    icon: ImageVector,
    text: String,
    supporting: String? = null,
    busy: Boolean = false,
    onClick: (() -> Unit)? = null
) = ListItem(
    supportingContent = supporting?.let { { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
    leadingContent = { Icon(icon, contentDescription = null, tint = Turquoise) },
    trailingContent = if (busy) ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }) else null,
    colors = ListItemDefaults.colors(containerColor = SurfaceWhite),
    modifier = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
) { Text(text) }
