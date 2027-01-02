package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.ioDispatcher
import de.lau5er.whatsthere.network.code

import de.lau5er.whatsthere.network.isSuccessful

import de.lau5er.whatsthere.network.errorText

import de.lau5er.whatsthere.network.bodyOrNull

import androidx.room3.withWriteTransaction
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.clearSyncedData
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
import de.lau5er.whatsthere.network.model.PantryItemDto
import de.lau5er.whatsthere.network.model.PantryItemOp
import de.lau5er.whatsthere.network.model.ShoppingItemDto
import de.lau5er.whatsthere.network.model.ShoppingItemOp
import de.lau5er.whatsthere.network.model.ShoppingListOp
import de.lau5er.whatsthere.network.model.StoreChainOp
import de.lau5er.whatsthere.network.model.StoreLocationOp
import de.lau5er.whatsthere.network.model.SyncRequest
import de.lau5er.whatsthere.network.model.SyncResponse
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Client side of docs/SYNC.md: send the outbox, write the pulled rows, replay ops made meanwhile.
class SyncRepository(
    private val db: AppDatabase,
    private val sessionStore: SessionStore,
    private val apiFactory: ApiFactory
) {
    private val outbox = Outbox(db) { sessionStore.userId }

    // Returns items other members added to shared lists (for a notification).
    suspend fun sync(full: Boolean = false): Result<List<ForeignAddition>> = withContext(ioDispatcher) {
        resultOf {
            mutex.withLock {
                var rejected = false
                val added = mutableListOf<ForeignAddition>()
                var batch = syncOnce(full)
                while (true) {
                    rejected = rejected || batch.rejected
                    added += batch.added
                    if (!batch.hasMore) break
                    batch = syncOnce(full = false)
                }
                // A rejected op may have left a local row the server never had: rebuild from the server.
                if (rejected) syncOnce(full = true)
                added
            }
        }
    }

    private class Batch(val rejected: Boolean, val added: List<ForeignAddition>, val hasMore: Boolean)

    // Sends the oldest pending changes, at most BATCH_SIZE: the server refuses very large requests. Oldest
    // first also means that whatever an op refers to was sent before it.
    private suspend fun syncOnce(full: Boolean): Batch {
        val allPending = db.syncDao().pendingOps()
        val allCheckoffs = db.checkoffEventDao().getUnsent()
        val pending = allPending.take(BATCH_SIZE)
        val checkoffs = allCheckoffs.take(BATCH_SIZE)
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
                    id = it.id,
                    storeLocationId = it.storeLocationId,
                    itemKey = it.itemKey,
                    tripId = it.tripId,
                    position = it.position
                )
            }
        )

        val http = apiFactory.syncApi().sync(request)
        if (!http.isSuccessful) {
            val body = http.errorText().take(MAX_ERROR_BODY_LENGTH)
            throw IllegalStateException("Sync failed: HTTP ${http.code()} $body".trim())
        }
        val response = http.bodyOrNull() ?: throw IllegalStateException("Sync response body was empty")

        val added = mutableListOf<ForeignAddition>()
        val firstSync = (db.syncDao().cursor() ?: 0L) == 0L
        db.withWriteTransaction {
            pending.maxOfOrNull { it.localId }?.let { db.syncDao().deleteSentOps(it) }
            if (checkoffs.isNotEmpty()) db.checkoffEventDao().markSent(checkoffs.map { it.id })
            val stillPending = db.syncDao().pendingOps()
            val touched = applyResponse(response, full, stillPending.map { it.entityId }.toSet(), added.takeUnless { full || firstSync })
            stillPending.forEach { op ->
                if (op.entityId in touched || !outbox.exists(op)) outbox.applyLocal(outbox.decode(op))
            }
            db.syncDao().setMeta(SyncMetaEntity(cursor = response.cursor))
        }
        return Batch(
            rejected = response.rejectedOpIds.isNotEmpty(),
            added = added,
            hasMore = allPending.size > pending.size || allCheckoffs.size > checkoffs.size
        )
    }

    // Writes server rows; returns the ids it overwrote, so pending ops can be replayed on top.
    // Writes what the server sent; returns the ids it touched (their pending ops are settled).
    private suspend fun applyResponse(
        r: SyncResponse, full: Boolean, pendingIds: Set<String>, foreignAdditions: MutableList<ForeignAddition>?
    ): Set<String> {
        val touched = mutableSetOf<String>()
        if (full) db.maintenanceDao().clearSyncedData()
        applyHouseholds(r)
        applyStores(r, touched)
        applyLists(r, pendingIds, touched)
        applyShoppingItems(r, touched, foreignAdditions)
        applyPantryItems(r, touched)
        db.checkoffEventDao().insert(r.checkoffEvents.map {
            CheckoffEventEntity(
                it.id, it.storeLocationId, it.itemKey, it.tripId, it.position,
                isSent = true
            )
        })
        return touched
    }

    private suspend fun applyHouseholds(r: SyncResponse) = db.householdDao().run {
        deleteAllMembers()
        deleteAll()
        upsert(r.households.map { HouseholdEntity(it.id, it.name, it.restockListId) })
        upsertMembers(
            r.households.flatMap { h -> h.members.map { HouseholdMemberEntity(h.id, it.userId, it.username) } }
        )
    }

    private suspend fun applyStores(r: SyncResponse, touched: MutableSet<String>) {
        val storeDao = db.storeDao()
        r.storeChains.forEach {
            val id = it.id.also(touched::add)
            if (it.isDeleted) storeDao.deleteChain(id)
            else storeDao.upsertChain(StoreChainEntity(id, it.name, it.brandColor, it.logoUrl))
        }
        r.storeLocations.forEach {
            val id = it.id.also(touched::add)
            if (it.isDeleted) storeDao.deleteLocation(id)
            else storeDao.upsertLocation(StoreLocationEntity(
                id,
                it.storeId,
                it.name,
                it.latitude,
                it.longitude,
                it.radiusMeters
            ))
        }
    }

    private suspend fun applyLists(r: SyncResponse, pendingIds: Set<String>, touched: MutableSet<String>) {
        val listDao = db.shoppingListDao()
        r.shoppingLists.forEach {
            val id = it.id.also(touched::add)
            if (it.isDeleted) listDao.delete(id)
            else listDao.upsert(ShoppingListEntity(id, it.name, it.ownerUserId, it.householdId))
        }
        // Lists we lost access to; keep ones created locally that the server has not seen yet.
        val accessible = r.shoppingListIds.map { it }.toSet()
        listDao.ids().filter { it !in accessible && it !in pendingIds }.forEach { listDao.delete(it) }
    }

    private suspend fun applyShoppingItems(r: SyncResponse, touched: MutableSet<String>, foreignAdditions: MutableList<ForeignAddition>?) {
        val itemDao = db.shoppingListItemDao()
        r.shoppingItems.forEach {
            val id = it.id.also(touched::add)
            if (foreignAdditions != null && isNewFromSomeoneElse(it, id)) {
                foreignAdditions += ForeignAddition(it.name, db.householdDao().usernameOf(it.createdByUserId.toString()))
            }
            if (it.isDeleted) itemDao.delete(id) else itemDao.upsert(it.toEntity(id))
        }
        itemDao.deleteOrphans()
    }

    // Added by another member and not here yet: worth a notification.
    private suspend fun isNewFromSomeoneElse(item: ShoppingItemDto, id: String): Boolean {
        val author = item.createdByUserId ?: return false
        return !item.isDeleted && author != sessionStore.userId && db.shoppingListItemDao().getById(id) == null
    }

    private suspend fun applyPantryItems(r: SyncResponse, touched: MutableSet<String>) {
        val pantryDao = db.pantryItemDao()
        r.pantryItems.forEach {
            val id = it.id.also(touched::add)
            if (it.isDeleted) pantryDao.delete(id) else pantryDao.upsert(it.toEntity(id))
        }
        pantryDao.deleteOrphans()
    }

    private companion object {
        const val MAX_ERROR_BODY_LENGTH = 500
        const val BATCH_SIZE = 500
        val mutex = Mutex()
    }
}

data class ForeignAddition(val itemName: String, val byUsername: String?)

private fun ShoppingItemDto.toEntity(id: String) = ShoppingListItemEntity(
    id = id, listId = listId, name = name, quantity = quantity,
    isBought = isBought, barcode = barcode, storeId = storeId,
    imageUrl = imageUrl, restockForPantryItemId = restockForPantryItemId,
    note = note, category = category, createdByUserId = createdByUserId,
    createdAt = createdAt.toEpochMilliseconds(),
    updatedAt = updatedAt.toEpochMilliseconds()
)

private fun PantryItemDto.toEntity(id: String) = PantryItemEntity(
    id = id, householdId = householdId, customName = name, quantity = quantity,
    targetQuantity = targetQuantity, location = location, groupName = groupName, barcode = barcode,
    imageUrl = imageUrl, storeId = storeId,
    updatedAt = updatedAt.toEpochMilliseconds()
)
