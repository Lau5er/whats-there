package de.lau5er.whatsthere

import androidx.navigation.compose.currentBackStackEntryAsState
import de.lau5er.whatsthere.ui.UpdatePrompt
import kotlinx.coroutines.delay
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import de.lau5er.whatsthere.ui.UpdateBanner
import de.lau5er.whatsthere.data.PendingInvite
import android.content.Intent
import de.lau5er.whatsthere.data.AppContainer
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.network.ConnectionStatusViewModel
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.ui.ConnectionStatusBanner
import de.lau5er.whatsthere.ui.GeofencePermissionDialog
import de.lau5er.whatsthere.ui.LogoutConfirmationDialog
import de.lau5er.whatsthere.ui.LogoutErrorDialog
import de.lau5er.whatsthere.ui.NearbyStoreDialog
import de.lau5er.whatsthere.ui.pantry.PantryViewModel
import de.lau5er.whatsthere.ui.shopping.ShoppingListViewModel
import de.lau5er.whatsthere.ui.stores.StoreViewModel
import de.lau5er.whatsthere.ui.stores.StoreGeofenceMonitor
import de.lau5er.whatsthere.sync.SyncScheduler
import de.lau5er.whatsthere.ui.theme.WhatsThereTheme

class MainActivity : ComponentActivity() {
    // whatsthere://invite?server=https://...&code=ABCD-EFGH (from the server's invite page).
    private fun readInvite(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "whatsthere" || uri.host != "invite") return
        val server = uri.getQueryParameter("server")?.trimEnd('/') ?: return
        val code = uri.getQueryParameter("code") ?: return
        if (server.startsWith("https://") || server.startsWith("http://")) {
            AppContainer.get(this).pendingInvite.value = PendingInvite(server, code)
        }
    }

    override fun onStart() {
        super.onStart()
        AppContainer.get(this).isInForeground = true
        lifecycleScope.launch { AppContainer.get(this@MainActivity).updates.checkIfDue() }
    }

    override fun onStop() {
        super.onStop()
        AppContainer.get(this).isInForeground = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readInvite(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readInvite(intent)
        SyncScheduler.schedulePeriodic(this)
        // While the app is on screen, pick up what others changed (new members, items) within a minute;
        // also right away when it comes back to the foreground. Each sync only fetches the changes.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    SyncScheduler.enqueueOneTime(this@MainActivity)
                    delay(FOREGROUND_SYNC_INTERVAL_MS)
                }
            }
        }
        setContent {
            WhatsThereTheme {
                Column(modifier = Modifier.fillMaxSize()) {
                val navController = rememberNavController()
                val sessionStore = remember { SessionStore(applicationContext) }
                val shoppingListViewModel: ShoppingListViewModel = viewModel()
                val pantryViewModel: PantryViewModel = viewModel()
                val storeViewModel: StoreViewModel = viewModel()
                val connectionStatusViewModel: ConnectionStatusViewModel = viewModel()
                val connectionStatus by connectionStatusViewModel.status.collectAsStateWithLifecycle()
                val syncError by connectionStatusViewModel.syncError.collectAsStateWithLifecycle()
                val stores by storeViewModel.stores.collectAsStateWithLifecycle()
                val productRepository = remember { AppContainer.get(this@MainActivity).let { ProductRepository(it.api, it.db.productCacheDao()) } }
                val authRepository = remember {
                    AuthRepository(sessionStore, ApiFactory(sessionStore)) {
                        withContext(Dispatchers.IO) { AppDatabase.getInstance(applicationContext).clearAllTables() }
                    }
                }
                val context = LocalContext.current
                var hasLocationPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                            PackageManager.PERMISSION_GRANTED ||
                            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                            PackageManager.PERMISSION_GRANTED
                    )
                }
                var geofencePermissionPromptHandled by remember { mutableStateOf(false) }
                var showGeofencePermissionPrompt by remember { mutableStateOf(false) }
                var nearbyStore by remember { mutableStateOf<Pair<StoreWithLocations, String>?>(null) }
                val appContainer = remember { AppContainer.get(applicationContext) }
                var shoppingStoreFilter by remember { mutableStateOf<String?>(null) }
                var showLogoutConfirmation by remember { mutableStateOf(false) }
                var isLoggingOut by remember { mutableStateOf(false) }
                var logoutError by remember { mutableStateOf<String?>(null) }
                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { permissions ->
                    hasLocationPermission = permissions.values.any { it }
                    geofencePermissionPromptHandled = true
                }

                LaunchedEffect(stores, hasLocationPermission, geofencePermissionPromptHandled) {
                    if (
                        !hasLocationPermission &&
                        !geofencePermissionPromptHandled &&
                        stores.any { it.locations.isNotEmpty() }
                    ) {
                        showGeofencePermissionPrompt = true
                    }
                }
                LaunchedEffect(stores) {
                    if (shoppingStoreFilter != null && stores.none { it.chain.id == shoppingStoreFilter }) {
                        shoppingStoreFilter = null
                    }
                }

                // Use suspend functions to get initial auth state
                var isServerConfigured by remember { mutableStateOf(false) }
                var isLoggedIn by remember { mutableStateOf(false) }
                var isSessionLoaded by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                LaunchedEffect(Unit) {
                    isServerConfigured = authRepository.isServerConfigured()
                    isLoggedIn = authRepository.isLoggedIn()
                    isSessionLoaded = true
                }
                LaunchedEffect(Unit) {
                    sessionStore.observeLoggedIn().collect { loggedIn ->
                        if (isLoggedIn && !loggedIn) {
                            isLoggedIn = false
                            navController.navigate("login") { popUpTo(navController.graph.id) { inclusive = true } }
                        }
                    }
                }

                // Ask once for notifications ("Ben added bread"), after signing in.
                val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                LaunchedEffect(isLoggedIn) {
                    if (isLoggedIn && android.os.Build.VERSION.SDK_INT >= 33 && !sessionStore.notificationsAsked) {
                        sessionStore.notificationsAsked = true
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                // Invite link: not signed in -> register on that server; signed in there -> join; else explain.
                val pendingInvite by appContainer.pendingInvite.collectAsStateWithLifecycle()
                var inviteForOtherServer by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(pendingInvite, isSessionLoaded) {
                    val invite = pendingInvite ?: return@LaunchedEffect
                    if (!isSessionLoaded) return@LaunchedEffect
                    when {
                        !isLoggedIn -> {
                            authRepository.saveServerUrl(invite.server)
                            authRepository.markServerConfigured()
                            isServerConfigured = true
                            navController.navigate("login") { popUpTo(navController.graph.id) { inclusive = true } }
                        }
                        invite.server == sessionStore.serverUrl.trimEnd('/') -> navController.navigate("households")
                        else -> {
                            inviteForOtherServer = invite.server
                            appContainer.pendingInvite.value = null
                        }
                    }
                }
                inviteForOtherServer?.let { other ->
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { inviteForOtherServer = null },
                        title = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.invite_other_server_title)) },
                        text = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.invite_other_server_text, other)) },
                        confirmButton = {
                            androidx.compose.material3.TextButton(onClick = { inviteForOtherServer = null }) {
                                androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.ok))
                            }
                        }
                    )
                }

                AppNavigation(
                    navController = navController,
                    isSessionLoaded = isSessionLoaded,
                    isServerConfigured = isServerConfigured,
                    isLoggedIn = isLoggedIn,
                    authRepository = authRepository,
                    productRepository = productRepository,
                    stores = stores,
                    shoppingListViewModel = shoppingListViewModel,
                    pantryViewModel = pantryViewModel,
                    storeViewModel = storeViewModel,
                    selectedStoreId = shoppingStoreFilter,
                    onSelectedStoreChange = {
                        shoppingStoreFilter = it
                        // A manual pick says nothing about which branch we are in.
                        appContainer.currentLocationId.value = null
                    },
                    currentLocationId = appContainer.currentLocationId,
                    onLogoutClick = { showLogoutConfirmation = true },
                    onServerConnected = {
                        scope.launch {
                            isServerConfigured = authRepository.isServerConfigured()
                            isLoggedIn = authRepository.isLoggedIn()
                        }
                    },
                    onLoginCompleted = {
                        scope.launch {
                            isLoggedIn = authRepository.isLoggedIn()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )

                StoreGeofenceMonitor(
                    stores = stores,
                    enabled = hasLocationPermission,
                    selectedStoreId = shoppingStoreFilter,
                    onPermissionLost = { hasLocationPermission = false },
                    onStoreEntered = { store, locationId ->
                        if (nearbyStore == null) nearbyStore = store to locationId
                    }
                )

                GeofencePermissionDialog(
                    visible = showGeofencePermissionPrompt,
                    onDismiss = {
                        showGeofencePermissionPrompt = false
                        geofencePermissionPromptHandled = true
                    },
                    onEnable = {
                        showGeofencePermissionPrompt = false
                        geofencePermissionPromptHandled = true
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            )
                        )
                    }
                )

                LogoutConfirmationDialog(
                    visible = showLogoutConfirmation,
                    isLoggingOut = isLoggingOut,
                    onDismiss = { showLogoutConfirmation = false },
                    onConfirm = {
                        scope.launch {
                            isLoggingOut = true
                            logoutError = null
                            try {
                                SyncScheduler.cancelSyncWork(applicationContext)
                                authRepository.logout()
                                withContext(Dispatchers.IO) {
                                    AppDatabase.getInstance(applicationContext).clearAllTables()
                                }
                                isLoggedIn = false
                                shoppingStoreFilter = null
                                appContainer.currentLocationId.value = null
                                showLogoutConfirmation = false
                                navController.navigate("login") {
                                    popUpTo(navController.graph.id) { inclusive = true }
                                }
                            } catch (e: Exception) {
                                logoutError = e.message ?: "Could not clear local data."
                                showLogoutConfirmation = false
                                isLoggedIn = authRepository.isLoggedIn()
                                if (!isLoggedIn) {
                                    navController.navigate("login") {
                                        popUpTo(navController.graph.id) { inclusive = true }
                                    }
                                }
                            } finally {
                                isLoggingOut = false
                            }
                        }
                    }
                )
                LogoutErrorDialog(message = logoutError) { logoutError = null }

                NearbyStoreDialog(
                    store = nearbyStore?.first,
                    onDismiss = { nearbyStore = null },
                    onFilterList = { store ->
                        shoppingStoreFilter = store.chain.id
                        appContainer.currentLocationId.value = nearbyStore?.second
                        nearbyStore = null
                        if (navController.currentDestination?.route != "shopping") {
                            navController.navigate("shopping") {
                                launchSingleTop = true
                            }
                        }
                    }
                )
                ConnectionStatusBanner(status = connectionStatus, syncError = syncError)
                UpdateBanner()
                // Asked once, on the main screens, not in the middle of setting up.
                val route = navController.currentBackStackEntryAsState().value?.destination?.route
                if (isLoggedIn && route in setOf("shopping", "pantry")) UpdatePrompt()
                }
            }
        }
    }

    private companion object {
        const val FOREGROUND_SYNC_INTERVAL_MS = 60_000L
    }
}