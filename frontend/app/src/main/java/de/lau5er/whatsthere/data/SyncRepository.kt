package de.lau5er.whatsthere.data

import androidx.room.withTransaction
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.CheckoffEventEntity
import de.lau5er.whatsthere.data.local.HouseholdEntity
import de.lau5er.whatsthere.data.local.HouseholdMemberEntity
import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.data.local.StoreChainEntity
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.data.local.SyncMetaEntity
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.network.model.CheckoffEventDto
import de.lau5er.whatsthere.network.model.PantryItemOp
import de.lau5er.whatsthere.network.model.ShoppingItemOp
import de.lau5er.whatsthere.network.model.ShoppingListOp
import de.lau5er.whatsthere.network.model.StoreChainOp
import de.lau5er.whatsthere.network.model.StoreLocationOp
import de.lau5er.whatsthere.network.model.SyncRequest
import de.lau5er.whatsthere.network.model.SyncResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

// Client side of docs/SYNC.md: send the outbox, write the pulled rows, replay ops made meanwhile.
class SyncRepository(
    private val db: AppDatabase,
    private val sessionStore: SessionStore,
    private val apiFactory: ApiFactory
) {
    private val outbox = Outbox(db) { sessionStore.userId }

    // Returns items other members added to shared lists (for a notification).
    suspend fun sync(full: Boolean = false): Result<List<ForeignAddition>> = withContext(Dispatchers.IO) {
        try {
            val added = mutex.withLock {
                val (rejected, added) = syncOnce(full)
                // A rejected op may have left a local row the server never had: rebuild from the server.
                if (rejected) syncOnce(full = true)
                added
            }
            Result.success(added)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun syncOnce(full: Boolean): Pair<Boolean, List<ForeignAddition>> {
        val pending = db.syncDao().pendingOps()
        val checkoffs = db.checkoffEventDao().getUnsent()
        val decoded = pending.map { outbox.decode(it) }
        val request = SyncRequest(
            cursor = if (full) 0 else db.syncDao().cursor() ?: 0,
            storeChainOps = decoded.filterIsInstance<StoreChainOp>(),
            storeLocationOps = decoded.filterIsInstance<StoreLocationOp>(),
            shoppingListOps = decoded.filterIsInstance<ShoppingListOp>(),
            shoppingItemOps = decoded.filterIsInstance<ShoppingItemOp>(),
            pantryItemOps = decoded.filterIsInstance<PantryItemOp>(),
            checkoffEvents = checkoffs.map {
                CheckoffEventDto(
                    id = UUID.fromString(it.id),
                    storeLocationId = UUID.fromString(it.storeLocationId),
                    itemKey = it.itemKey,
                    tripId = UUID.fromString(it.tripId),
                    position = it.position
                )
            }
        )

        val http = apiFactory.syncApi().sync(request)
        if (!http.isSuccessful) {
            val body = http.errorBody()?.string()?.take(MAX_ERROR_BODY_LENGTH).orEmpty()
            throw IllegalStateException("Sync failed: HTTP ${http.code()} $body".trim())
        }
        val response = http.body() ?: throw IllegalStateException("Sync response body was empty")

        val added = mutableListOf<ForeignAddition>()
        val firstSync = (db.syncDao().cursor() ?: 0L) == 0L
        db.withTransaction {
            pending.maxOfOrNull { it.localId }?.let { db.syncDao().deleteSentOps(it) }
            if (checkoffs.isNotEmpty()) db.checkoffEventDao().markSent(checkoffs.map { it.id })
            val stillPending = db.syncDao().pendingOps()
            val touched = applyResponse(response, full, stillPending.map { it.entityId }.toSet(), added.takeUnless { full || firstSync })
            stillPending.forEach { op ->
                if (op.entityId in touched || !outbox.exists(op)) outbox.applyLocal(outbox.decode(op))
            }
            db.syncDao().setMeta(SyncMetaEntity(cursor = response.cursor))
        }
        return response.rejectedOpIds.isNotEmpty() to added
    }

    // Writes server rows; returns the ids it overwrote, so pending ops can be replayed on top.
    private suspend fun applyResponse(
        r: SyncResponse, full: Boolean, pendingIds: Set<String>, foreignAdditions: MutableList<ForeignAddition>?
    ): Set<String> {
        val touched = mutableSetOf<String>()
        if (full) db.clearSyncedData()

        db.householdDao().run {
            deleteAllMembers()
            deleteAll()
            upsert(r.households.map { HouseholdEntity(it.id.toString(), it.name, it.restockListId?.toString()) })
            upsertMembers(r.households.flatMap { h ->
                h.members.map { HouseholdMemberEntity(h.id.toString(), it.userId.toString(), it.username) }
            })
        }

        val storeDao = db.storeDao()
        r.storeChains.forEach {
            val id = it.id.toString().also(touched::add)
            if (it.isDeleted) storeDao.deleteChain(id)
            else storeDao.upsertChain(StoreChainEntity(id, it.name, it.brandColor, it.logoUrl))
        }
        r.storeLocations.forEach {
            val id = it.id.toString().also(touched::add)
            if (it.isDeleted) storeDao.deleteLocation(id)
            else storeDao.upsertLocation(
                StoreLocationEntity(id, it.storeId.toString(), it.name, it.latitude, it.longitude, it.radiusMeters)
            )
        }

        val listDao = db.shoppingListDao()
        r.shoppingLists.forEach {
            val id = it.id.toString().also(touched::add)
            if (it.isDeleted) listDao.delete(id)
            else listDao.upsert(ShoppingListEntity(id, it.name, it.ownerUserId?.toString(), it.householdId?.toString()))
        }
        // Lists we lost access to; keep ones created locally that the server has not seen yet.
        val accessible = r.shoppingListIds.map { it.toString() }.toSet()
        listDao.ids().filter { it !in accessible && it !in pendingIds }.forEach { listDao.delete(it) }

        val itemDao = db.shoppingListItemDao()
        r.shoppingItems.forEach {
            val id = it.id.toString().also(touched::add)
            val author = it.createdByUserId?.toString()
            if (foreignAdditions != null && !it.isDeleted && author != null && author != sessionStore.userId && itemDao.getById(id) == null) {
                foreignAdditions += ForeignAddition(it.name, db.householdDao().usernameOf(author))
            }
            if (it.isDeleted) itemDao.delete(id)
            else itemDao.upsert(
                ShoppingListItemEntity(
                    id = id, listId = it.listId.toString(), name = it.name, quantity = it.quantity,
                    isBought = it.isBought, barcode = it.barcode, storeId = it.storeId?.toString(),
                    imageUrl = it.imageUrl, restockForPantryItemId = it.restockForPantryItemId?.toString(),
                    note = it.note, category = it.category, createdByUserId = it.createdByUserId?.toString(),
                    createdAt = it.createdAt.toInstant().toEpochMilli(),
                    updatedAt = it.updatedAt.toInstant().toEpochMilli()
                )
            )
        }
        itemDao.deleteOrphans()

        val pantryDao = db.pantryItemDao()
        r.pantryItems.forEach {
            val id = it.id.toString().also(touched::add)
            if (it.isDeleted) pantryDao.delete(id)
            else pantryDao.upsert(
                PantryItemEntity(
                    id = id, householdId = it.householdId.toString(), customName = it.name, quantity = it.quantity,
                    targetQuantity = it.targetQuantity, location = it.location,
                    barcode = it.barcode,
                    imageUrl = it.imageUrl, storeId = it.storeId?.toString(),
                    updatedAt = it.updatedAt.toInstant().toEpochMilli()
                )
            )
        }
        pantryDao.deleteOrphans()

        db.checkoffEventDao().insert(r.checkoffEvents.map {
            CheckoffEventEntity(
                it.id.toString(), it.storeLocationId.toString(), it.itemKey, it.tripId.toString(), it.position,
                isSent = true
            )
        })
        return touched
    }

    private fun AppDatabase.clearSyncedData() {
        openHelper.writableDatabase.run {
            listOf("shopping_list_items", "shopping_lists", "pantry_items", "store_locations", "store_chains")
                .forEach { execSQL("DELETE FROM $it") }
        }
    }

    private companion object {
        const val MAX_ERROR_BODY_LENGTH = 500
        val mutex = Mutex()
    }
}

data class ForeignAddition(val itemName: String, val byUsername: String?)
