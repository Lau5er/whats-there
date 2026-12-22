package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.about.AboutScreen
import de.lau5er.whatsthere.ui.about.LicensesScreen
import de.lau5er.whatsthere.ui.history.HistoryScreen
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.lau5er.whatsthere.ui.ProductInfoDialog
import de.lau5er.whatsthere.ui.inviteLink
import de.lau5er.whatsthere.ui.InviteDialog
import androidx.navigation.NavBackStackEntry
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import kotlinx.coroutines.flow.StateFlow
import de.lau5er.whatsthere.ui.households.HouseholdsScreen
import de.lau5er.whatsthere.ui.admin.AdminScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.ui.onboarding.LoginScreen
import de.lau5er.whatsthere.ui.onboarding.ServerConnectionScreen
import de.lau5er.whatsthere.ui.pantry.PantryScreen
import de.lau5er.whatsthere.ui.pantry.PantryViewModel
import de.lau5er.whatsthere.ui.scan.ScanScreen
import de.lau5er.whatsthere.ui.shopping.ShoppingListScreen
import de.lau5er.whatsthere.ui.shopping.ShoppingListViewModel
import de.lau5er.whatsthere.ui.stores.StoreViewModel
import de.lau5er.whatsthere.ui.stores.StoresScreen
import de.lau5er.whatsthere.sync.SyncScheduler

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
    onServerConnected: () -> Unit,
    onLoginCompleted: () -> Unit,
    currentLocationId: StateFlow<String?>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var productBarcode by remember { mutableStateOf<String?>(null) }
    productBarcode?.let { ProductInfoDialog(it, productRepository) { productBarcode = null } }

    // Shopping list and pantry are peers (bottom bar): crossfade. Sub-pages use a short shared-axis
    // slide + fade. A back swipe drags the current page to the right (also during the gesture).
    NavHost(
        navController = navController,
        startDestination = "session",
        modifier = modifier,
        enterTransition = { if (isPeerSwitch()) fadeIn(tween(200)) else sharedAxisIn(forward = true) },
        exitTransition = { if (isPeerSwitch()) fadeOut(tween(200)) else sharedAxisOut(forward = true) },
        popEnterTransition = { if (isPeerSwitch()) fadeIn(tween(200)) else sharedAxisIn(forward = false) },
        popExitTransition = { if (isPeerSwitch()) fadeOut(tween(200)) else slideOutHorizontally { it } },
        predictivePopEnterTransition = { slideInHorizontally { -it / 4 } },
        predictivePopExitTransition = { slideOutHorizontally { it } }
    ) {
        composable("session") {
            if (!isSessionLoaded) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val destination = when {
                    !isServerConfigured -> "server"
                    !isLoggedIn -> "login"
                    else -> "shopping"
                }
                androidx.compose.runtime.LaunchedEffect(destination) {
                    navController.navigate(destination) {
                        popUpTo("session") { inclusive = true }
                        launchSingleTop = true
                    }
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
                    SyncScheduler.enqueueOneTime(context)
                    SyncScheduler.schedulePeriodic(context)
                    navController.navigate("shopping") {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
                onChangeServer = { navController.navigate("server") }
            )
        }
        composable("shopping") {
            val items by shoppingListViewModel.items.collectAsStateWithLifecycle()
            val syncing by shoppingListViewModel.isSyncing.collectAsStateWithLifecycle()
            val currentList by shoppingListViewModel.currentList.collectAsStateWithLifecycle()
            val lists by shoppingListViewModel.lists.collectAsStateWithLifecycle()
            val locationId by currentLocationId.collectAsStateWithLifecycle()
            val showInviteHint by shoppingListViewModel.showInviteHint.collectAsStateWithLifecycle()
            val invite by shoppingListViewModel.invite.collectAsStateWithLifecycle()
            invite?.let {
                InviteDialog(it.code, inviteLink(shoppingListViewModel.serverUrl, it.code), it.expiresAt) {
                    shoppingListViewModel.invite.value = null
                }
            }
            ShoppingListScreen(
                showInviteHint = showInviteHint,
                onInviteFamily = shoppingListViewModel::inviteFamily,
                onDismissInviteHint = shoppingListViewModel::dismissInviteHint,
                listName = currentList?.name,
                lists = lists.map { it.id to it.name },
                onSelectList = shoppingListViewModel::selectList,
                onHouseholdsClick = { navController.navigate("households") },
                onHistoryClick = { navController.navigate("history") },
                onAboutClick = { navController.navigate("about") },
                isSmartOrdered = locationId != null,
                items = items,
                stores = stores,
                transferMessages = shoppingListViewModel.messages,
                isSyncing = syncing,
                onRefresh = { shoppingListViewModel.refresh() },
                onFullSync = { shoppingListViewModel.refresh(fullSync = true) },
                onAddClick = { navController.navigate("scan/shopping") },
                onPantryClick = { navController.navigate("pantry") },
                onLogoutClick = onLogoutClick,
                onStoresClick = { navController.navigate("stores") },
                onItemBoughtChange = { item, checked ->
                    shoppingListViewModel.toggleBought(item, checked)
                },
                onAddBoughtItemToPantry = { item ->
                    shoppingListViewModel.addBoughtItemToPantry(item.id, item.name)
                },
                onFinishShopping = shoppingListViewModel::finishShopping,
                onScanBarcode = { item -> navController.navigate("scan/link/shopping/${item.id}") },
                onShowProduct = { productBarcode = it },
                onItemDelete = shoppingListViewModel::deleteItem,
                pendingDeletes = shoppingListViewModel.pendingDeletes,
                onUndoDelete = shoppingListViewModel::undoDelete,
                onCommitDelete = shoppingListViewModel::commitDelete,
                onItemEdit = { item, name, quantity, storeId, note, category ->
                    shoppingListViewModel.updateItem(item.id, name, quantity, storeId, note, category)
                },
                selectedStoreId = selectedStoreId,
                onStoreFilterChange = onSelectedStoreChange
            )
        }
        composable("pantry") {
            val items by pantryViewModel.items.collectAsStateWithLifecycle()
            val syncing by pantryViewModel.isSyncing.collectAsStateWithLifecycle()
            val household by pantryViewModel.currentHousehold.collectAsStateWithLifecycle()
            val households by pantryViewModel.households.collectAsStateWithLifecycle()
            PantryScreen(
                householdName = household?.name,
                households = households.map { it.id to it.name },
                onSelectHousehold = pantryViewModel::selectHousehold,
                onHouseholdsClick = { navController.navigate("households") },
                onHistoryClick = { navController.navigate("history") },
                onAboutClick = { navController.navigate("about") },
                items = items,
                stores = stores,
                isSyncing = syncing,
                onRefresh = { pantryViewModel.refresh() },
                onFullSync = { pantryViewModel.refresh(fullSync = true) },
                onAddClick = { navController.navigate("scan/pantry") },
                onShoppingClick = { navController.navigate("shopping") },
                onLogoutClick = onLogoutClick,
                operationMessages = pantryViewModel.messages,
                onStoresClick = { navController.navigate("stores") },
                onItemQuantityChange = { item, newQuantity ->
                    pantryViewModel.updateQuantity(item.id, newQuantity)
                },
                onScanBarcode = { item -> navController.navigate("scan/link/pantry/${item.id}") },
                onConsumeClick = { navController.navigate("scan/consume") },
                onItemEdit = { item, name, quantity, target, storeId, location ->
                    pantryViewModel.updateItem(item.id, name, quantity, storeId, target, location)
                },
                onItemDelete = pantryViewModel::deleteItem,
                onShowProduct = { productBarcode = it },
                pendingDeletes = pantryViewModel.pendingDeletes,
                onUndoDelete = pantryViewModel::undoDelete,
                onCommitDelete = pantryViewModel::commitDelete,
                onAddToShoppingList = pantryViewModel::addToShoppingList
            )
        }
        composable("households") {
            HouseholdsScreen(
                viewModel = viewModel(),
                onBack = { navController.popBackStack() },
                onAdminClick = { navController.navigate("admin") }
            )
        }
        composable("about") {
            AboutScreen(onBack = { navController.popBackStack() }, onLicensesClick = { navController.navigate("licenses") })
        }
        composable("licenses") {
            LicensesScreen(onBack = { navController.popBackStack() })
        }
        composable("history") {
            HistoryScreen(viewModel = viewModel(), onBack = { navController.popBackStack() })
        }
        composable("admin") {
            AdminScreen(viewModel = viewModel(), onBack = { navController.popBackStack() })
        }
        composable("stores") {
            StoresScreen(
                stores = stores,
                onBack = { navController.popBackStack() },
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
        composable("scan/consume") {
            ScanScreen(
                productRepository = productRepository,
                onBack = { navController.popBackStack() },
                onBarcodeConsumed = { barcode -> pantryViewModel.consume(barcode) }
            )
        }
        composable("scan/link/{target}/{itemId}") { entry ->
            val itemId = entry.arguments?.getString("itemId").orEmpty()
            val target = entry.arguments?.getString("target")
            ScanScreen(
                productRepository = productRepository,
                target = target.orEmpty(),
                onBack = { navController.popBackStack() },
                onBarcodeLinked = { barcode, product ->
                    if (target == "pantry") pantryViewModel.linkBarcode(itemId, barcode, product)
                    else shoppingListViewModel.linkBarcode(itemId, barcode, product)
                    navController.popBackStack()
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
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable("scan/pantry") {
            ScanScreen(
                productRepository = productRepository,
                stores = stores,
                target = "pantry",
                suggestNames = pantryViewModel::suggestNames,
                onItemConfirmed = { d ->
                    pantryViewModel.addItem(d.name, d.quantity, d.barcode, d.imageUrl, d.storeId, d.targetQuantity, d.location)
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
    }
}

private val peerRoutes = setOf("shopping", "pantry")

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isPeerSwitch() =
    initialState.destination.route in peerRoutes && targetState.destination.route in peerRoutes

// Material "shared axis X": a short horizontal offset combined with a fade.
private fun sharedAxisIn(forward: Boolean): EnterTransition =
    slideInHorizontally(tween(250)) { if (forward) it / 8 else -it / 8 } + fadeIn(tween(250))

private fun sharedAxisOut(forward: Boolean): ExitTransition =
    slideOutHorizontally(tween(250)) { if (forward) -it / 8 else it / 8 } + fadeOut(tween(150))
