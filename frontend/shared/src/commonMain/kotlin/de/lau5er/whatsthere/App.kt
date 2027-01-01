package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.appImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import de.lau5er.whatsthere.resources.version_hint_server_admin
import de.lau5er.whatsthere.resources.version_hint_server
import de.lau5er.whatsthere.resources.version_hint_check
import de.lau5er.whatsthere.resources.version_hint_app
import de.lau5er.whatsthere.data.versionHint
import de.lau5er.whatsthere.data.VersionHint
import androidx.compose.ui.text.style.TextOverflow
import de.lau5er.whatsthere.resources.failed_login_invalid_name

import androidx.compose.ui.unit.dp

import androidx.compose.ui.Alignment

import androidx.compose.material3.Surface

import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.recalculateWindowInsets

import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.layout.Row

import de.lau5er.whatsthere.ui.AppAlertDialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.navigation.NavController
import de.lau5er.whatsthere.data.resultOf
import de.lau5er.whatsthere.data.SecurityAlerts
import de.lau5er.whatsthere.ui.today
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.PendingInvite
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.data.local.clearAll
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.network.ConnectionStatusViewModel
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.try_again_later
import de.lau5er.whatsthere.resources.invite_other_server_text
import de.lau5er.whatsthere.resources.invite_other_server_title
import de.lau5er.whatsthere.resources.invite_change_server_text
import de.lau5er.whatsthere.resources.invite_change_server_title
import de.lau5er.whatsthere.resources.cancel
import de.lau5er.whatsthere.resources.change_server
import de.lau5er.whatsthere.resources.ok
import de.lau5er.whatsthere.resources.security_alert_show
import de.lau5er.whatsthere.resources.security_alert_banner
import de.lau5er.whatsthere.sync.SyncScheduler
import de.lau5er.whatsthere.ui.ConnectionStatusBanner
import de.lau5er.whatsthere.ui.LogoutConfirmationDialog
import de.lau5er.whatsthere.ui.LogoutErrorDialog
import de.lau5er.whatsthere.ui.NearbyStoreDialog
import de.lau5er.whatsthere.ui.pantry.PantryViewModel
import de.lau5er.whatsthere.ui.shopping.ShoppingListViewModel
import de.lau5er.whatsthere.ui.stores.StoreProximity
import de.lau5er.whatsthere.ui.stores.StoreViewModel
import de.lau5er.whatsthere.ui.theme.WhatsThereTheme
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.launch

// Android only: notification permission and the in-app update banner and prompt.
@Composable
expect fun PlatformExtras(isLoggedIn: Boolean, route: String?)

// Where the app stands: session read from storage, server picked, signed in.
@Stable
private class SessionState(private val authRepository: AuthRepository) {
    var isLoaded by mutableStateOf(false)
        private set
    var isServerConfigured by mutableStateOf(false)
        private set
    var isLoggedIn by mutableStateOf(false)

    suspend fun reload() {
        isServerConfigured = authRepository.isServerConfigured()
        isLoggedIn = authRepository.isLoggedIn()
        isLoaded = true
    }
}

// The whole app; MainActivity (Android) and main() (browser) only host it.
@Composable
fun App() {
    setSingletonImageLoaderFactory(::appImageLoader)
    WhatsThereTheme {
        Column(modifier = Modifier.fillMaxSize()) {
            val appContainer = remember { AppContainer.instance }
            val navController = rememberNavController()
            val storeViewModel = viewModel { StoreViewModel() }
            val stores by storeViewModel.stores.collectAsStateWithLifecycle()
            val authRepository = appContainer.auth
            val session = remember { SessionState(authRepository) }
            val scope = rememberCoroutineScope()
            var shoppingStoreFilter by remember { mutableStateOf<String?>(null) }
            var showLogoutConfirmation by remember { mutableStateOf(false) }

            LaunchedEffect(stores) { if (stores.none { it.chain.id == shoppingStoreFilter }) shoppingStoreFilter = null }
            LaunchedEffect(session.isLoggedIn) { if (!session.isLoggedIn) shoppingStoreFilter = null } // however the session ended
            SessionEffects(session, appContainer, navController)
            PendingInviteHandler(appContainer, authRepository, session, navController)

            AppNavigation(
                navController = navController,
                isSessionLoaded = session.isLoaded,
                isServerConfigured = session.isServerConfigured,
                isLoggedIn = session.isLoggedIn,
                authRepository = authRepository,
                productRepository = remember { ProductRepository(appContainer.api, appContainer.db.productCacheDao()) },
                stores = stores,
                shoppingListViewModel = viewModel { ShoppingListViewModel() },
                pantryViewModel = viewModel { PantryViewModel() },
                storeViewModel = storeViewModel,
                selectedStoreId = shoppingStoreFilter,
                onSelectedStoreChange = {
                    shoppingStoreFilter = it
                    // A manual pick says nothing about which branch we are in.
                    appContainer.currentLocationId.value = null
                },
                currentLocationId = appContainer.currentLocationId,
                onLogoutClick = { showLogoutConfirmation = true },
                // The server has ended every session already: clear this device without asking again.
                onSignedOutEverywhere = { scope.launch { logOutAndLeave(authRepository, appContainer, session, navController) } },
                onServerConnected = { scope.launch { session.reload() } },
                onLoginCompleted = { scope.launch { session.reload() } },
                // A banner below already keeps clear of the system buttons; then the page leaves no gap for them.
                modifier = Modifier.weight(1f).fillMaxWidth().recalculateWindowInsets()
            )

            if (session.isLoggedIn) NearbyStorePrompt(appContainer, stores, shoppingStoreFilter) { store, locationId ->
                shoppingStoreFilter = store.chain.id
                appContainer.currentLocationId.value = locationId
                if (navController.currentDestination?.route != "shopping") navController.openShopping()
            }
            LogoutFlow(
                visible = showLogoutConfirmation,
                onDismiss = { showLogoutConfirmation = false },
                logOut = {
                    showLogoutConfirmation = false
                    logOutAndLeave(authRepository, appContainer, session, navController)
                }
            )
            if (session.isLoggedIn) SecurityAlerts(appContainer, navController)
            // The web app always comes from its server, so only the installed app can be out of step.
            if (session.isLoggedIn && canChangeServer) VersionHintBanner(appContainer, navController)
            ConnectionStatus()
            PlatformExtras(session.isLoggedIn, navController.currentBackStackEntryAsState().value?.destination?.route)
        }
    }
}

// Reads the session at start; signed out elsewhere (refresh token rejected): back to the login.
@Composable
private fun SessionEffects(session: SessionState, appContainer: AppContainer, navController: NavController) {
    LaunchedEffect(Unit) { session.reload() }
    // The alerts are for admins only, not for whoever signs in next.
    LaunchedEffect(session.isLoggedIn) { if (!session.isLoggedIn) appContainer.securityAlerts.value = emptyList() }
    LaunchedEffect(Unit) {
        appContainer.session.observeLoggedIn().collect { loggedIn ->
            if (session.isLoggedIn && !loggedIn) {
                session.isLoggedIn = false
                navController.showLogin()
            }
        }
    }
}

private fun NavController.showLogin() = navigate("login") { popUpTo(graph.id) { inclusive = true } }

// Stops syncing, tells the server and wipes the local data.
private suspend fun signOut(authRepository: AuthRepository, appContainer: AppContainer): Result<Unit> = resultOf {
    SyncScheduler.cancelSyncWork()
    authRepository.logout()
    appContainer.db.maintenanceDao().clearAll()
    appContainer.currentLocationId.value = null
}

// Signs out and goes to the login; also when it partly failed but the session is gone anyway.
private suspend fun logOutAndLeave(
    authRepository: AuthRepository,
    appContainer: AppContainer,
    session: SessionState,
    navController: NavController
): Result<Unit> = signOut(authRepository, appContainer).also {
    session.isLoggedIn = authRepository.isLoggedIn()
    if (!session.isLoggedIn) navController.showLogin()
}

// Confirmation, progress and what went wrong when signing out.
@Composable
private fun LogoutFlow(visible: Boolean, onDismiss: () -> Unit, logOut: suspend () -> Result<Unit>) {
    val scope = rememberCoroutineScope()
    var isLoggingOut by remember { mutableStateOf(false) }
    var logoutError by remember { mutableStateOf<String?>(null) }
    val fallbackError = stringResource(Res.string.try_again_later)
    LogoutConfirmationDialog(
        visible = visible,
        isLoggingOut = isLoggingOut,
        onDismiss = onDismiss,
        onConfirm = {
            scope.launch {
                isLoggingOut = true
                logoutError = null
                logOut().onFailure { logoutError = it.message ?: fallbackError }
                isLoggingOut = false
            }
        }
    )
    LogoutErrorDialog(message = logoutError) { logoutError = null }
}

// Invite link: not signed in -> register on that server (asking first if the app uses another one: any web
// page can open such a link, and the password typed next goes there); signed in there -> join; else explain.
@Composable
private fun PendingInviteHandler(
    appContainer: AppContainer,
    authRepository: AuthRepository,
    session: SessionState,
    navController: NavController
) {
    val pendingInvite by appContainer.pendingInvite.collectAsStateWithLifecycle()
    var inviteForOtherServer by remember { mutableStateOf<String?>(null) }
    var inviteToConfirm by remember { mutableStateOf<PendingInvite?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun openLogin(server: String) {
        authRepository.saveServerUrl(server)
        authRepository.markServerConfigured()
        session.reload()
        navController.showLogin()
    }
    LaunchedEffect(pendingInvite, session.isLoaded) {
        val invite = pendingInvite ?: return@LaunchedEffect
        if (!session.isLoaded) return@LaunchedEffect
        val isCurrentServer = invite.server == appContainer.session.serverUrl.trimEnd('/')
        when {
            !session.isLoggedIn && !isCurrentServer && authRepository.isServerConfigured() -> {
                inviteToConfirm = invite
                appContainer.pendingInvite.value = null
            }
            // Already at the login of that server: it takes the code itself, a new one would lose it.
            !session.isLoggedIn && isCurrentServer && navController.currentDestination?.route == "login" -> Unit
            !session.isLoggedIn -> openLogin(invite.server)
            isCurrentServer -> navController.navigate("households")
            else -> {
                inviteForOtherServer = invite.server
                appContainer.pendingInvite.value = null
            }
        }
    }
    inviteToConfirm?.let { invite ->
        AppAlertDialog(
            onDismissRequest = { inviteToConfirm = null },
            title = { Text(stringResource(Res.string.invite_change_server_title)) },
            text = { Text(stringResource(Res.string.invite_change_server_text, invite.server, appContainer.session.serverUrl)) },
            confirmButton = {
                TextButton(onClick = {
                    inviteToConfirm = null
                    scope.launch {
                        openLogin(invite.server)
                        appContainer.pendingInvite.value = invite // for the login just opened
                    }
                }) { Text(stringResource(Res.string.change_server)) }
            },
            dismissButton = { TextButton(onClick = { inviteToConfirm = null }) { Text(stringResource(Res.string.cancel)) } }
        )
    }
    inviteForOtherServer?.let { other ->
        AppAlertDialog(
            onDismissRequest = { inviteForOtherServer = null },
            title = { Text(stringResource(Res.string.invite_other_server_title)) },
            text = { Text(stringResource(Res.string.invite_other_server_text, other)) },
            confirmButton = { TextButton(onClick = { inviteForOtherServer = null }) { Text(stringResource(Res.string.ok)) } }
        )
    }
}

// In a known store: offer to show only what to buy there.
@Composable
private fun NearbyStorePrompt(
    appContainer: AppContainer,
    stores: List<StoreWithLocations>,
    selectedStoreId: String?,
    onFilterList: (StoreWithLocations, locationId: String) -> Unit
) {
    var nearbyStore by remember { mutableStateOf<Pair<StoreWithLocations, String>?>(null) }
    StoreProximity(stores = stores, selectedStoreId = selectedStoreId) { store, locationId ->
        // Once a day per store: reopening the app (or reloading the page) in the store asks no again.
        val key = "$locationId|${today()}"
        if (nearbyStore == null && appContainer.session.nearbyPrompted != key) {
            appContainer.session.nearbyPrompted = key
            nearbyStore = store to locationId
        }
    }
    NearbyStoreDialog(
        store = nearbyStore?.first,
        onDismiss = { nearbyStore = null },
        onFilterList = { store ->
            nearbyStore?.let { onFilterList(store, it.second) }
            nearbyStore = null
        }
    )
}

// Admins: someone keeps typing wrong passwords (found by the sync).
@Composable
private fun SecurityAlerts(appContainer: AppContainer, navController: NavController) {
    val alerts by appContainer.securityAlerts.collectAsStateWithLifecycle()
    if (alerts.isEmpty()) return
    SecurityAlertBanner(
        alerts = alerts,
        onShow = {
            appContainer.markSecurityAlertsSeen()
            navController.navigate("failed-logins")
        },
        onDismiss = appContainer::markSecurityAlertsSeen
    )
}

// App and server releases apart (major.minor): who should update what. Closed per version pair.
@Composable
private fun VersionHintBanner(appContainer: AppContainer, navController: NavController) {
    val serverVersion by appContainer.serverVersion.collectAsStateWithLifecycle()
    val server = serverVersion ?: return
    val hint = versionHint(AppBuild.VERSION_NAME, server) ?: return
    val key = "${AppBuild.VERSION_NAME}|$server"
    var dismissed by remember(key) { mutableStateOf(appContainer.session.versionHintDismissed == key) }
    if (dismissed) return
    val text = when {
        hint == VersionHint.AppOutdated -> Res.string.version_hint_app
        appContainer.session.isAdmin -> Res.string.version_hint_server_admin
        else -> Res.string.version_hint_server
    }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.navigationBarsPadding().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(text, server), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            if (hint == VersionHint.AppOutdated) {
                TextButton(onClick = { navController.navigate("about") }) { Text(stringResource(Res.string.version_hint_check)) }
            }
            TextButton(onClick = {
                appContainer.session.versionHintDismissed = key
                dismissed = true
            }) { Text(stringResource(Res.string.ok)) }
        }
    }
}

// A banner, not a dialog: it informs without interrupting what the admin is doing.
@Composable
private fun SecurityAlertBanner(alerts: List<SecurityAlerts.Alert>, onShow: () -> Unit, onDismiss: () -> Unit) {
    val invalidName = stringResource(Res.string.failed_login_invalid_name)
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.navigationBarsPadding().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Short: the details (and how the lock works) are on the failed sign-ins page.
            Text(
                stringResource(
                    Res.string.security_alert_banner,
                    alerts.joinToString(limit = MAX_ALERT_NAMES) { "${it.label.ifEmpty { invalidName }} (${it.attempts}×)" }
                ),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onShow) { Text(stringResource(Res.string.security_alert_show)) }
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ok)) }
        }
    }
}

@Composable
private fun ConnectionStatus() {
    val viewModel = viewModel { ConnectionStatusViewModel() }
    val status by viewModel.status.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()
    ConnectionStatusBanner(status = status, syncError = syncError)
}

private const val MAX_ALERT_NAMES = 3
