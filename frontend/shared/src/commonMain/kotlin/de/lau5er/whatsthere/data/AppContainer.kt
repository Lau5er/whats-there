package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.clearAll
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.CheckoffEventEntity
import de.lau5er.whatsthere.data.local.HouseholdEntity
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.ui.pantry.PantryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlin.concurrent.Volatile
import kotlin.uuid.Uuid

// One place that wires the app's repositories; screens and the sync worker share it.
data class PendingInvite(val server: String, val code: String)

class AppContainer private constructor() {
    val session = SessionStore()
    val db = AppDatabase.create()
    val api = ApiFactory(session)
    // Sign-in and session; a different account signing in wipes the local database first.
    val auth by lazy { AuthRepository(session, api) { db.maintenanceDao().clearAll() } }
    val outbox = Outbox(db) { session.userId }
    val shopping = ShoppingListRepository(db, outbox)
    val lists = ShoppingListsRepository(db, outbox)
    val pantry = PantryRepository(db, outbox, shopping)
    val stores = StoreRepository(db, outbox)
    val households = HouseholdRepository(api, session)
    val sync = SyncRepository(db, session, api)

    // Admins: usernames with repeated wrong passwords not looked at yet (filled by each sync).
    val securityAlerts = MutableStateFlow<List<SecurityAlerts.Alert>>(emptyList())

    // Invite link the app was opened with, until a screen uses it.
    val pendingInvite = MutableStateFlow<PendingInvite?>(null)

    // Set by MainActivity; background syncs only notify while the app is not on screen.
    @Volatile
    var isInForeground = false

    // Store location the user is in right now (from the geofence); drives smart ordering.
    val currentLocationId = MutableStateFlow<String?>(null)
    // The server's release, from its health check (null until it answered).
    val serverVersion = MutableStateFlow<String?>(null)

    val currentHousehold: Flow<HouseholdEntity?> =
        combine(db.householdDao().observeAll(), session.observeSelection()) { all, _ ->
            all.firstOrNull { it.id == session.currentHouseholdId } ?: all.firstOrNull()
        }

    val currentList: Flow<ShoppingListEntity?> =
        combine(lists.observeLists(), session.observeSelection()) { all, _ ->
            all.firstOrNull { it.id == session.currentListId } ?: all.firstOrNull()
        }

    // The admin looked at the alerts (or dismissed them): only newer bursts alert again.
    fun markSecurityAlertsSeen() {
        securityAlerts.value.maxOfOrNull { it.last }?.let { session.securityAlertSeen = it.toString() }
        securityAlerts.value = emptyList()
    }

    // Admins only; errors (offline, older server) just mean no alerts this time.
    suspend fun refreshSecurityAlerts() {
        if (!session.isAdmin) {
            securityAlerts.value = emptyList()
            return
        }
        val failures = households.failedLogins().getOrNull() ?: return
        securityAlerts.value = SecurityAlerts.find(failures, session.securityAlertSeen?.let(kotlin.time.Instant::parse))
    }

    suspend fun recordCheckoff(locationId: String, name: String, barcode: String?) {
        val trip = SmartOrder.tripId(locationId)
        val dao = db.checkoffEventDao()
        dao.insert(
            listOf(
                CheckoffEventEntity(
                    id = Uuid.random().toString(), storeLocationId = locationId,
                    itemKey = SmartOrder.itemKey(name, barcode), tripId = trip, position = dao.countInTrip(trip),
                    isSent = false
                )
            )
        )
    }

    companion object {
        // Created on first use; on Android only after appContext is set (see AppContainer.get(context)).
        val instance: AppContainer by lazy { AppContainer() }
    }
}
