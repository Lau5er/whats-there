package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.account.AccountViewModel
import de.lau5er.whatsthere.ui.account.AccountScreen
import de.lau5er.whatsthere.ui.admin.AdminTab
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.savedstate.read
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.resources.about
import de.lau5er.whatsthere.resources.back
import de.lau5er.whatsthere.resources.history
import de.lau5er.whatsthere.resources.refresh
import de.lau5er.whatsthere.sync.SyncScheduler
import de.lau5er.whatsthere.ui.AppMenu
import de.lau5er.whatsthere.ui.ProductInfoDialog
import de.lau5er.whatsthere.ui.about.AboutScreen
import de.lau5er.whatsthere.ui.about.LicensesScreen
import de.lau5er.whatsthere.ui.admin.AdminScreen
import de.lau5er.whatsthere.ui.admin.AdminViewModel
import de.lau5er.whatsthere.ui.history.HistoryScreen
import de.lau5er.whatsthere.ui.history.HistoryViewModel
import de.lau5er.whatsthere.ui.households.HouseholdsScreen
import de.lau5er.whatsthere.ui.households.HouseholdsViewModel
import de.lau5er.whatsthere.ui.onboarding.LoginScreen
import de.lau5er.whatsthere.ui.onboarding.ServerConnectionScreen
import de.lau5er.whatsthere.ui.pantry.PantryViewModel
import de.lau5er.whatsthere.ui.scan.ScanScreen
import de.lau5er.whatsthere.ui.shopping.ShoppingListViewModel
import de.lau5er.whatsthere.ui.stores.StoreViewModel
import de.lau5er.whatsthere.ui.stores.StoresScreen
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

@Composable
fun AppNavigation(
    navController: NavHostController,
    isSessionLoaded: Boolean,
    isServerConfigured: Boolean,
    isLoggedIn: Boolean,
    authRepository: AuthRepository,
    productRepository: ProductRepository,
    stores: List<StoreWithLocations>,
    shoppingListViewModel: ShoppingListViewModel,
    pantryViewModel: PantryViewModel,
    storeViewModel: StoreViewModel,
    selectedStoreId: String?,
    onSelectedStoreChange: (String?) -> Unit,
    onLogoutClick: () -> Unit,
    onSignedOutEverywhere: () -> Unit,
    onServerConnected: () -> Unit,
    onLoginCompleted: () -> Unit,
    currentLocationId: StateFlow<String?>,
    modifier: Modifier = Modifier
) {
    var productBarcode by remember { mutableStateOf<String?>(null) }
    productBarcode?.let { ProductInfoDialog(it, productRepository) { productBarcode = null } }

    val session = remember { AppContainer.instance.session }
    val isAdmin by remember { session.observeSelection().map { session.isAdmin } }.collectAsStateWithLifecycle(session.isAdmin)
    val menu = AppMenu(
        onHouseholdsClick = { navController.navigate("households") },
        onStoresClick = { navController.navigate("stores") },
        onHistoryClick = { navController.navigate("history") },
        onAccountClick = { navController.navigate("account") },
        onAdminClick = if (isAdmin) ({ navController.navigate("admin") }) else null,
        onAboutClick = { navController.navigate("about") },
        onLogoutClick = onLogoutClick
    )

    @Composable
    fun Shopping(alone: Boolean) = ShoppingPage(
        shoppingListViewModel, navController, menu, stores, selectedStoreId, onSelectedStoreChange, currentLocationId,
        onShowProduct = { productBarcode = it }, alone = alone
    )

    @Composable
    fun Pantry(alone: Boolean) = PantryPage(
        pantryViewModel,
        navController,
        menu,
        stores,
        onShowProduct = { productBarcode = it },
        alone = alone
    )

    @Composable
    fun Main(single: @Composable () -> Unit) {
        val isSyncing by pantryViewModel.isSyncing.collectAsStateWithLifecycle()
        MainPages(isSyncing, onRefresh = pantryViewModel::refresh, menu, single, pantry = { Pantry(false) }, shopping = { Shopping(false) })
    }

    // Shopping list and pantry are peers (bottom bar): crossfade. Sub-pages use a short shared-axis
    // slide + fade. A back swipe drags the current page to the right (also during the gesture).
    NavHost(
        navController = navController,
        startDestination = "session",
        modifier = modifier,
        enterTransition = {
            when {
                isFromStartup() -> EnterTransition.None
                isPeerSwitch() -> fadeIn(tween(PEER_FADE_MS))
                else -> sharedAxisIn(forward = true)
            }
        },
        exitTransition = {
            when {
                isFromStartup() -> ExitTransition.None
                isPeerSwitch() -> fadeOut(tween(PEER_FADE_MS))
                else -> sharedAxisOut(forward = true)
            }
        },
        popEnterTransition = { if (isPeerSwitch()) fadeIn(tween(PEER_FADE_MS)) else sharedAxisIn(forward = false) },
        popExitTransition = { if (isPeerSwitch()) fadeOut(tween(PEER_FADE_MS)) else slideOutHorizontally { it } },
        predictivePopEnterTransition = { slideInHorizontally { -it / 4 } },
        predictivePopExitTransition = { slideOutHorizontally { it } }
    ) {
        startRoutes(navController, isSessionLoaded, isServerConfigured, isLoggedIn, authRepository, onServerConnected, onLoginCompleted)
        composable("shopping") { Main { Shopping(alone = true) } }
        composable("pantry") { Main { Pantry(alone = true) } }
        subPageRoutes(navController, stores, storeViewModel, onLogoutClick, onSignedOutEverywhere)
        scanRoutes(navController, productRepository, stores, shoppingListViewModel, pantryViewModel)
    }
}

// Loading, picking the server and signing in; then the pantry replaces them all.
private fun NavGraphBuilder.startRoutes(
    navController: NavHostController,
    isSessionLoaded: Boolean,
    isServerConfigured: Boolean,
    isLoggedIn: Boolean,
    authRepository: AuthRepository,
    onServerConnected: () -> Unit,
    onLoginCompleted: () -> Unit
) {
    composable("session") {
        if (!isSessionLoaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@composable
        }
        val destination = when {
            !isServerConfigured -> "server"
            !isLoggedIn -> "login"
            else -> "pantry"
        }
        LaunchedEffect(destination) {
            navController.navigate(destination) {
                popUpTo("session") { inclusive = true }
                launchSingleTop = true
            }
        }
    }
    composable("server") {
        ServerConnectionScreen(
            authRepository = authRepository,
            onConnected = {
                onServerConnected()
                navController.navigate("login") {
                    popUpTo("server") { inclusive = true }
                    launchSingleTop = true
                }
            }
        )
    }
    composable("login") {
        LoginScreen(
            authRepository = authRepository,
            onLoggedIn = {
                onLoginCompleted()
                SyncScheduler.enqueueOneTime()
                SyncScheduler.schedulePeriodic()
                navController.navigate("pantry") { popUpTo(navController.graph.id) { inclusive = true } }
            },
            onChangeServer = { navController.navigate("server") }
        )
    }
}

private fun NavGraphBuilder.subPageRoutes(
    navController: NavHostController,
    stores: List<StoreWithLocations>,
    storeViewModel: StoreViewModel,
    onLogoutClick: () -> Unit,
    onSignedOutEverywhere: () -> Unit
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable("households") { HouseholdsScreen(viewModel = viewModel { HouseholdsViewModel() }, onBack = back) }
    composable("account") {
        AccountScreen(
            viewModel = viewModel { AccountViewModel() },
            onBack = back,
            onLogoutClick = onLogoutClick,
            onSignedOutEverywhere = onSignedOutEverywhere
        )
    }
    composable("about") { AboutScreen(onBack = back, onLicensesClick = { navController.navigate("licenses") }) }
    composable("licenses") { LicensesScreen(onBack = back) }
    composable("history") { HistoryScreen(viewModel = viewModel { HistoryViewModel() }, onBack = back) }
    composable("admin") { AdminScreen(viewModel = viewModel { AdminViewModel() }, onBack = back) }
    // Opened from the alert about repeated wrong sign-ins.
    composable("failed-logins") { AdminScreen(viewModel = viewModel { AdminViewModel() }, onBack = back, initialTab = AdminTab.SignIns) }
    composable("stores") {
        StoresScreen(
            stores = stores,
            onBack = back,
            onAddStore = storeViewModel::addStore,
            onUpdateStore = storeViewModel::updateStore,
            onDeleteStore = storeViewModel::deleteStore,
            onAddLocation = storeViewModel::addLocation,
            onUpdateLocation = storeViewModel::updateLocation,
            onDeleteLocation = storeViewModel::deleteLocation,
            onSearchAddress = storeViewModel::autocompleteAddress,
            operationMessages = storeViewModel.messages
        )
    }
}

private fun NavGraphBuilder.scanRoutes(
    navController: NavHostController,
    productRepository: ProductRepository,
    stores: List<StoreWithLocations>,
    shoppingListViewModel: ShoppingListViewModel,
    pantryViewModel: PantryViewModel
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable("scan/consume") {
        ScanScreen(productRepository = productRepository, onBack = back, onBarcodeConsumed = { pantryViewModel.consume(it) })
    }
    composable("scan/link/{target}/{itemId}") { entry ->
        val itemId = entry.arguments?.read { getStringOrNull("itemId") }.orEmpty()
        val target = entry.arguments?.read { getStringOrNull("target") }
        ScanScreen(
            productRepository = productRepository,
            target = target.orEmpty(),
            onBack = back,
            onBarcodeLinked = { barcode, product ->
                if (target == "pantry") pantryViewModel.linkBarcode(itemId, barcode, product)
                else shoppingListViewModel.linkBarcode(itemId, barcode, product)
                back()
            }
        )
    }
    composable("scan/shopping") {
        ScanScreen(
            productRepository = productRepository,
            stores = stores,
            target = "shopping",
            suggestNames = shoppingListViewModel::suggestNames,
            onItemConfirmed = { d ->
                shoppingListViewModel.addItem(d.name, d.quantity, d.barcode, d.storeId, d.note, d.category)
                back()
            },
            onBack = back
        )
    }
    composable("scan/pantry") {
        ScanScreen(
            productRepository = productRepository,
            stores = stores,
            target = "pantry",
            suggestNames = pantryViewModel::suggestNames,
            suggestGroups = pantryViewModel::suggestGroups,
            onItemConfirmed = { d ->
                pantryViewModel.addItem(d.name, d.quantity, d.barcode, d.imageUrl, d.storeId, d.targetQuantity, d.location, d.groupName)
                back()
            },
            onBack = back
        )
    }
}

private val peerRoutes = setOf("shopping", "pantry")

// The first page appears in place of the loading spinner, not as a page opened on top of it.
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isFromStartup() = initialState.destination.route == "session"

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isPeerSwitch() =
    initialState.destination.route in peerRoutes && targetState.destination.route in peerRoutes

// Material "shared axis X": a short horizontal offset combined with a fade.
private fun sharedAxisIn(forward: Boolean): EnterTransition =
    slideInHorizontally(tween(SHARED_AXIS_MS)) { if (forward) it / SHARED_AXIS_SHIFT else -it / SHARED_AXIS_SHIFT } +
        fadeIn(tween(SHARED_AXIS_MS))

private fun sharedAxisOut(forward: Boolean): ExitTransition =
    slideOutHorizontally(tween(SHARED_AXIS_MS)) { if (forward) -it / SHARED_AXIS_SHIFT else it / SHARED_AXIS_SHIFT } +
        fadeOut(tween(SHARED_AXIS_FADE_OUT_MS))

// Pantry is the main page, the shopping list sits on top of it: switching tabs never stacks pages,
// so Back goes from the list to the pantry and from the pantry out of the app.
fun NavController.openPantry() {
    if (!popBackStack("pantry", inclusive = false)) navigate("pantry") { launchSingleTop = true }
}

fun NavController.openShopping() = navigate("shopping") {
    popUpTo("pantry")
    launchSingleTop = true
}

private const val PEER_FADE_MS = 200
private const val SHARED_AXIS_MS = 250
private const val SHARED_AXIS_FADE_OUT_MS = 150
private const val SHARED_AXIS_SHIFT = 8 // fraction of the width a page moves
