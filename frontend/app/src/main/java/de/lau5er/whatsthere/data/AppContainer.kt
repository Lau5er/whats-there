package de.lau5er.whatsthere.data

import android.content.Context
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
import java.util.UUID

// One place that wires the app's repositories; screens and the sync worker share it.
data class PendingInvite(val server: String, val code: String)

class AppContainer private constructor(context: Context) {
    val session = SessionStore(context.applicationContext)
    val db = AppDatabase.getInstance(context)
    val api = ApiFactory(session)
    val outbox = Outbox(db) { session.userId }
    val shopping = ShoppingListRepository(db, outbox)
    val lists = ShoppingListsRepository(db, outbox)
    val pantry = PantryRepository(db, outbox, shopping)
    val stores = StoreRepository(db, outbox)
    val households = HouseholdRepository(api, session)
    val sync = SyncRepository(db, session, api)
    val updates = AppUpdater(context.applicationContext, session)

    // Invite link the app was opened with, until a screen uses it.
    val pendingInvite = MutableStateFlow<PendingInvite?>(null)

    // Set by MainActivity; background syncs only notify while the app is not on screen.
    @Volatile
    var isInForeground = false

    // Store location the user is in right now (from the geofence); drives smart ordering.
    val currentLocationId = MutableStateFlow<String?>(null)

    val currentHousehold: Flow<HouseholdEntity?> =
        combine(db.householdDao().observeAll(), session.observeSelection()) { all, _ ->
            all.firstOrNull { it.id == session.currentHouseholdId } ?: all.firstOrNull()
        }

    val currentList: Flow<ShoppingListEntity?> =
        combine(lists.observeLists(), session.observeSelection()) { all, _ ->
            all.firstOrNull { it.id == session.currentListId } ?: all.firstOrNull()
        }

    suspend fun recordCheckoff(locationId: String, name: String, barcode: String?) {
        val trip = SmartOrder.tripId(locationId)
        val dao = db.checkoffEventDao()
        dao.insert(
            listOf(
                CheckoffEventEntity(
                    id = UUID.randomUUID().toString(), storeLocationId = locationId,
                    itemKey = SmartOrder.itemKey(name, barcode), tripId = trip, position = dao.countInTrip(trip),
                    isSent = false
                )
            )
        )
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun get(context: Context): AppContainer =
            instance ?: synchronized(this) { instance ?: AppContainer(context).also { instance = it } }
    }
}
