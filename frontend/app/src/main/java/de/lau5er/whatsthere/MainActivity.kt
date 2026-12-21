package de.lau5er.whatsthere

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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SyncScheduler.schedulePeriodic(this)
        SyncScheduler.enqueueOneTime(this)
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
                val productRepository = remember { ProductRepository(ApiFactory(sessionStore)) }
                val authRepository = remember { AuthRepository(sessionStore, ApiFactory(sessionStore)) }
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
                var nearbyStore by remember { mutableStateOf<StoreWithLocations?>(null) }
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
                    onSelectedStoreChange = { shoppingStoreFilter = it },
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
                    onStoreEntered = { store ->
                        if (nearbyStore == null) nearbyStore = store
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
                    store = nearbyStore,
                    onDismiss = { nearbyStore = null },
                    onFilterList = { store ->
                        shoppingStoreFilter = store.chain.id
                        nearbyStore = null
                        if (navController.currentDestination?.route != "shopping") {
                            navController.navigate("shopping") {
                                launchSingleTop = true
                            }
                        }
                    }
                )
                ConnectionStatusBanner(status = connectionStatus, syncError = syncError)
                }
            }
        }
    }
}