package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.PantryItemDao
import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.ShoppingListItemDao
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.data.local.StoreChainEntity
import de.lau5er.whatsthere.data.local.StoreDao
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.network.ApiFactory
import de.lau5er.whatsthere.network.SessionStore
import de.lau5er.whatsthere.network.model.SyncPantryItemDto
import de.lau5er.whatsthere.network.model.SyncRequest
import de.lau5er.whatsthere.network.model.SyncShoppingItemDto
import de.lau5er.whatsthere.network.model.SyncStoreChainDto
import de.lau5er.whatsthere.network.model.SyncStoreLocationDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import androidx.room.withTransaction
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class SyncRepository(
    private val database: AppDatabase,
    private val shoppingDao: ShoppingListItemDao,
    private val pantryDao: PantryItemDao,
    private val storeDao: StoreDao,
    private val sessionStore: SessionStore,
    private val apiFactory: ApiFactory
) {

    suspend fun fullSync(): Result<Unit> {
        sessionStore.setLastSyncTimestamp(null)
        return sync()
    }

    suspend fun sync(): Result<Unit> = withContext(Dispatchers.IO) {
        val dirtyShopping = shoppingDao.getDirty()
        val dirtyPantry = pantryDao.getDirty()
        val dirtyStoreChains = storeDao.getDirtyChains()
        val dirtyStoreLocations = storeDao.getDirtyLocations()

        val lastSync = sessionStore.getLastSyncTimestamp()
        val request = SyncRequest(
            lastSyncTimestamp = lastSync?.let { Instant.parse(it).atOffset(ZoneOffset.UTC) },
            storeChains = dirtyStoreChains.map { it.toDto() },
            storeLocations = dirtyStoreLocations.map { it.toDto() },
            shoppingItems = dirtyShopping.map { it.toDto() },
            pantryItems = dirtyPantry.map { it.toDto() }
        )

        val httpResponse = try {
            apiFactory.syncApi().sync(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        if (!httpResponse.isSuccessful) {
            val errorBody = httpResponse.errorBody()
                ?.string()
                ?.take(MAX_SYNC_ERROR_BODY_LENGTH)
                .orEmpty()
            return@withContext Result.failure(
                IllegalStateException(
                    buildString {
                        append("Sync failed: HTTP ${httpResponse.code()}")
                        if (errorBody.isNotBlank()) append(" — $errorBody")
                    }
                )
            )
        }
        val response = httpResponse.body()
            ?: return@withContext Result.failure(IllegalStateException("Sync response body was empty"))

        database.withTransaction {
            response.storeChains.forEach { applyStoreChain(it) }
            response.storeLocations.forEach { applyStoreLocation(it) }
            response.shoppingItems.forEach { applyShoppingItem(it) }
            response.pantryItems.forEach { applyPantryItem(it) }

            // Acknowledge only unchanged outbound rows after applying the server's canonical versions.
            dirtyShopping.forEach { shoppingDao.markSynced(it.id, it.updatedAt) }
            dirtyPantry.forEach { pantryDao.markSynced(it.id, it.updatedAt) }
            dirtyStoreChains.forEach { storeDao.markChainSynced(it.id, it.updatedAt) }
            dirtyStoreLocations.forEach { storeDao.markLocationSynced(it.id, it.updatedAt) }

            // Keep delete markers until the server has returned the canonical row.
            shoppingDao.purgeSyncedTombstones()
            pantryDao.purgeSyncedTombstones()
            storeDao.purgeSyncedLocationTombstones()
            storeDao.purgeSyncedChainTombstones()

        }
        sessionStore.setLastSyncTimestamp(response.newSyncTimestamp.toInstant().toString())
        Result.success(Unit)
    }

    suspend fun moveToPantry(shoppingItemId: String, expiryDate: Long?): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val pantryItemId = shoppingItemId
                database.withTransaction {
                    val shoppingItem = shoppingDao.getById(shoppingItemId)
                        ?: throw IllegalArgumentException("Shopping item not found: $shoppingItemId")
                    check(!shoppingItem.isDeleted) {
                        "Shopping item is already deleted: $shoppingItemId"
                    }
                    check(shoppingItem.isBought) {
                        "Shopping item must be marked as bought before adding it to the pantry: $shoppingItemId"
                    }
                    val now = System.currentTimeMillis()
                    pantryDao.addOrMerge(
                        PantryItemEntity(
                            id = pantryItemId,
                            barcode = shoppingItem.barcode,
                            customName = shoppingItem.name,
                            quantity = shoppingItem.quantity,
                            expiryDate = expiryDate,
                            updatedAt = now,
                            isSynced = false,
                            storeId = shoppingItem.storeId,
                            isGeneric = shoppingItem.isGeneric
                        )
                    )
                    shoppingDao.upsert(
                        shoppingItem.copy(
                            updatedAt = now,
                            isDeleted = true,
                            deletedAt = now,
                            isSynced = false
                        )
                    )
                }
                Result.success(pantryItemId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun moveBoughtItemsToPantry(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val movedCount = database.withTransaction {
                val boughtItems = shoppingDao.getBoughtActive()
                val now = System.currentTimeMillis()
                boughtItems.forEach { shoppingItem ->
                    pantryDao.addOrMerge(
                        PantryItemEntity(
                            id = shoppingItem.id,
                            barcode = shoppingItem.barcode,
                            customName = shoppingItem.name,
                            quantity = shoppingItem.quantity.coerceAtLeast(1),
                            expiryDate = null,
                            updatedAt = now,
                            isSynced = false,
                            storeId = shoppingItem.storeId,
                            isGeneric = shoppingItem.isGeneric
                        )
                    )
                    shoppingDao.upsert(
                        shoppingItem.copy(
                            quantity = shoppingItem.quantity.coerceAtLeast(1),
                            updatedAt = now,
                            isDeleted = true,
                            deletedAt = now,
                            isSynced = false
                        )
                    )
                }
                boughtItems.size
            }
            Result.success(movedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun applyShoppingItem(dto: SyncShoppingItemDto) {
        val local = shoppingDao.getById(dto.id.toString())
        val serverUpdatedAt = dto.updatedAt.toInstant().toEpochMilli()
        if (local != null && !local.isSynced && local.updatedAt > serverUpdatedAt) return

        shoppingDao.upsert(
            ShoppingListItemEntity(
                id = dto.id.toString(),
                name = dto.name,
                quantity = dto.quantity,
                // Store and price are local-only and are not known to the backend.
                store = local?.store,
                price = local?.price,
                isBought = dto.isBought,
                barcode = dto.barcode,
                updatedAt = serverUpdatedAt,
                isDeleted = dto.isDeleted,
                deletedAt = dto.deletedAt?.toInstant()?.toEpochMilli(),
                version = dto.version,
                isSynced = true,
                storeId = dto.storeId?.toString(),
                isGeneric = local?.isGeneric ?: true
            )
        )
    }

    private suspend fun applyPantryItem(dto: SyncPantryItemDto) {
        val local = pantryDao.getById(dto.id.toString())
        val serverUpdatedAt = dto.updatedAt.toInstant().toEpochMilli()
        if (local != null && !local.isSynced && local.updatedAt > serverUpdatedAt) return

        pantryDao.upsert(
            PantryItemEntity(
                id = dto.id.toString(),
                barcode = dto.barcode,
                customName = dto.name,
                quantity = dto.quantity,
                expiryDate = dto.expiryDate?.toInstant()?.toEpochMilli(),
                updatedAt = serverUpdatedAt,
                isDeleted = dto.isDeleted,
                deletedAt = dto.deletedAt?.toInstant()?.toEpochMilli(),
                version = dto.version,
                isSynced = true,
                brand = local?.brand,
                imageUrl = dto.imageUrl?.toString() ?: local?.imageUrl,
                storeId = dto.storeId?.toString(),
                isGeneric = local?.isGeneric ?: true
            )
        )
    }

    private fun ShoppingListItemEntity.toDto() = SyncShoppingItemDto(
        id = UUID.fromString(id),
        name = name,
        quantity = quantity.coerceAtLeast(1),
        barcode = barcode,
        isBought = isBought,
        updatedAt = Instant.ofEpochMilli(updatedAt).atOffset(ZoneOffset.UTC),
        isDeleted = isDeleted,
        deletedAt = deletedAt?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC) },
        version = version,
        storeId = storeId?.let(UUID::fromString)
    )

    private fun PantryItemEntity.toDto() = SyncPantryItemDto(
        id = UUID.fromString(id),
        barcode = barcode,
        name = customName.orEmpty(),
        imageUrl = imageUrl?.let(java.net.URI::create),
        quantity = quantity,
        expiryDate = expiryDate?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC) },
        updatedAt = Instant.ofEpochMilli(updatedAt).atOffset(ZoneOffset.UTC),
        isDeleted = isDeleted,
        deletedAt = deletedAt?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC) },
        version = version,
        storeId = storeId?.let(UUID::fromString)
    )

    private suspend fun applyStoreChain(dto: SyncStoreChainDto) {
        val id = dto.id.toString()
        val local = storeDao.getChainById(id)
        val serverUpdatedAt = dto.updatedAt.toInstant().toEpochMilli()
        if (local != null && !local.isSynced && local.updatedAt > serverUpdatedAt) return

        storeDao.upsertChain(
            StoreChainEntity(
                id = id,
                name = dto.name,
                brandColor = dto.brandColor,
                logoUrl = dto.logoUrl?.toString(),
                updatedAt = serverUpdatedAt,
                isDeleted = dto.isDeleted,
                deletedAt = dto.deletedAt?.toInstant()?.toEpochMilli(),
                version = dto.version,
                isSynced = true
            )
        )
    }

    private suspend fun applyStoreLocation(dto: SyncStoreLocationDto) {
        val id = dto.id.toString()
        val local = storeDao.getLocationById(id)
        val serverUpdatedAt = dto.updatedAt.toInstant().toEpochMilli()
        if (local != null && !local.isSynced && local.updatedAt > serverUpdatedAt) return

        storeDao.upsertLocation(
            StoreLocationEntity(
                id = id,
                storeId = dto.storeId.toString(),
                name = dto.name,
                latitude = dto.latitude,
                longitude = dto.longitude,
                radiusMeters = dto.radiusMeters,
                updatedAt = serverUpdatedAt,
                isDeleted = dto.isDeleted,
                deletedAt = dto.deletedAt?.toInstant()?.toEpochMilli(),
                version = dto.version,
                isSynced = true
            )
        )
    }

    private fun StoreChainEntity.toDto() = SyncStoreChainDto(
        id = UUID.fromString(id),
        name = name,
        updatedAt = Instant.ofEpochMilli(updatedAt).atOffset(ZoneOffset.UTC),
        isDeleted = isDeleted,
        version = version,
        brandColor = brandColor,
        logoUrl = logoUrl?.let(java.net.URI::create),
        deletedAt = deletedAt?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC) }
    )

    private fun StoreLocationEntity.toDto() = SyncStoreLocationDto(
        id = UUID.fromString(id),
        storeId = UUID.fromString(storeId),
        name = name,
        latitude = latitude,
        longitude = longitude,
        radiusMeters = radiusMeters,
        updatedAt = Instant.ofEpochMilli(updatedAt).atOffset(ZoneOffset.UTC),
        isDeleted = isDeleted,
        version = version,
        deletedAt = deletedAt?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC) }
    )

    private companion object {
        const val MAX_SYNC_ERROR_BODY_LENGTH = 2_000
    }
}