package de.lau5er.whatsthere.data.local

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HouseholdDao {
    @Query("SELECT * FROM households ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<HouseholdEntity>>

    @Query("SELECT * FROM household_members ORDER BY username COLLATE NOCASE")
    fun observeMembers(): Flow<List<HouseholdMemberEntity>>

    @Query("SELECT username FROM household_members WHERE userId = :userId LIMIT 1")
    suspend fun usernameOf(userId: String): String?

    @Query("SELECT * FROM households ORDER BY name COLLATE NOCASE")
    suspend fun all(): List<HouseholdEntity>

    @Query("SELECT id FROM households")
    suspend fun ids(): List<String>

    @Query("DELETE FROM households")
    suspend fun deleteAll()

    @Query("DELETE FROM household_members")
    suspend fun deleteAllMembers()

    @Upsert
    suspend fun upsert(households: List<HouseholdEntity>)

    @Upsert
    suspend fun upsertMembers(members: List<HouseholdMemberEntity>)
}

@Dao
interface ShoppingListDao {
    @Query("SELECT * FROM shopping_lists WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<ShoppingListEntity>>

    @Query("SELECT * FROM shopping_lists WHERE id = :id")
    suspend fun getById(id: String): ShoppingListEntity?

    @Query("SELECT * FROM shopping_lists WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE")
    suspend fun allActive(): List<ShoppingListEntity>

    @Query("SELECT id FROM shopping_lists")
    suspend fun ids(): List<String>

    @Upsert
    suspend fun upsert(list: ShoppingListEntity)

    @Query("DELETE FROM shopping_lists WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ShoppingListItemDao {
    @Query("SELECT * FROM shopping_list_items WHERE isDeleted = 0 AND listId = :listId ORDER BY createdAt ASC, id")
    fun observeActive(listId: String): Flow<List<ShoppingListItemEntity>>

    @Query("SELECT * FROM shopping_list_items WHERE id = :id")
    suspend fun getById(id: String): ShoppingListItemEntity?

    @Query(
        """
        SELECT * FROM shopping_list_items
        WHERE isDeleted = 0 AND isBought = 0 AND listId = :listId
          AND (storeId = :storeId OR (storeId IS NULL AND :storeId IS NULL))
          AND ((:barcode IS NOT NULL AND barcode = :barcode)
               OR (name = :name COLLATE NOCASE AND (barcode IS NULL OR :barcode IS NULL)))
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun findMatchingActive(listId: String, name: String, barcode: String?, storeId: String?): ShoppingListItemEntity?

    // Names typed before (shopping list and pantry), for suggestions while typing.
    @Query(
        """
        SELECT name FROM (
            SELECT name, updatedAt FROM shopping_list_items WHERE name LIKE :prefix || '%'
            UNION ALL
            SELECT customName AS name, updatedAt FROM pantry_items WHERE customName LIKE :prefix || '%'
        ) GROUP BY name COLLATE NOCASE ORDER BY MAX(updatedAt) DESC LIMIT 4
        """
    )
    suspend fun suggestNames(prefix: String): List<String>

    @Query("SELECT * FROM shopping_list_items WHERE isDeleted = 0 ORDER BY createdAt")
    suspend fun allActive(): List<ShoppingListItemEntity>

    @Query("SELECT * FROM shopping_list_items WHERE isBought = 1 AND isDeleted = 0 AND listId = :listId")
    suspend fun getBoughtActive(listId: String): List<ShoppingListItemEntity>

    @Upsert
    suspend fun upsert(item: ShoppingListItemEntity)

    @Query("DELETE FROM shopping_list_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM shopping_list_items WHERE listId NOT IN (SELECT id FROM shopping_lists)")
    suspend fun deleteOrphans()
}

@Dao
interface PantryItemDao {
    @Query("SELECT * FROM pantry_items WHERE isDeleted = 0 AND householdId = :householdId ORDER BY updatedAt ASC")
    fun observeActive(householdId: String): Flow<List<PantryItemEntity>>

    @Query("SELECT * FROM pantry_items WHERE id = :id")
    suspend fun getById(id: String): PantryItemEntity?

    // Items with a photo of the household's own, to show it on matching shopping items as well.
    @Query("SELECT * FROM pantry_items WHERE isDeleted = 0 AND imageUrl LIKE '/api/v1/photos/%'")
    fun observeWithOwnPhotos(): Flow<List<PantryItemEntity>>

    @Query(
        """
        SELECT * FROM pantry_items
        WHERE isDeleted = 0 AND householdId = :householdId
          AND (storeId = :storeId OR storeId IS NULL)
          AND ((:barcode IS NOT NULL AND barcode = :barcode)
               OR (customName = :name COLLATE NOCASE AND (barcode IS NULL OR :barcode IS NULL)))
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun findMatchingActive(householdId: String, name: String, barcode: String?, storeId: String?): PantryItemEntity?

    @Query("SELECT * FROM pantry_items WHERE isDeleted = 0 ORDER BY customName COLLATE NOCASE")
    suspend fun allActive(): List<PantryItemEntity>

    @Query(
        "SELECT * FROM pantry_items WHERE isDeleted = 0 AND householdId = :householdId AND barcode = :barcode " +
            "ORDER BY quantity DESC LIMIT 1"
    )
    suspend fun findByBarcode(householdId: String, barcode: String): PantryItemEntity?

    @Upsert
    suspend fun upsert(item: PantryItemEntity)

    @Query("DELETE FROM pantry_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM pantry_items WHERE householdId NOT IN (SELECT id FROM households)")
    suspend fun deleteOrphans()
}

@Dao
interface StoreDao {
    @Query("SELECT * FROM store_chains WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeActiveChains(): Flow<List<StoreChainEntity>>

    @Query("SELECT * FROM store_locations WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeActiveLocations(): Flow<List<StoreLocationEntity>>

    @Query("SELECT * FROM store_chains WHERE id = :id")
    suspend fun getChainById(id: String): StoreChainEntity?

    @Query("SELECT * FROM store_locations WHERE id = :id")
    suspend fun getLocationById(id: String): StoreLocationEntity?

    @Query("SELECT * FROM store_locations WHERE storeId = :storeId AND isDeleted = 0")
    suspend fun getLocationsForStore(storeId: String): List<StoreLocationEntity>

    @Upsert
    suspend fun upsertChain(store: StoreChainEntity)

    @Upsert
    suspend fun upsertLocation(location: StoreLocationEntity)

    @Query("DELETE FROM store_chains WHERE id = :id")
    suspend fun deleteChain(id: String)

    @Query("DELETE FROM store_locations WHERE id = :id")
    suspend fun deleteLocation(id: String)
}

@Dao
interface CheckoffEventDao {
    @Query("SELECT * FROM checkoff_events WHERE storeLocationId = :locationId")
    fun observeForLocation(locationId: String): Flow<List<CheckoffEventEntity>>

    @Query("SELECT COUNT(*) FROM checkoff_events WHERE tripId = :tripId")
    suspend fun countInTrip(tripId: String): Int

    @Query("SELECT * FROM checkoff_events WHERE isSent = 0")
    suspend fun getUnsent(): List<CheckoffEventEntity>

    @Query("UPDATE checkoff_events SET isSent = 1 WHERE id IN (:ids)")
    suspend fun markSent(ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(events: List<CheckoffEventEntity>)
}

@Dao
interface SyncDao {
    @Insert
    suspend fun enqueue(op: PendingOpEntity)

    @Query("SELECT * FROM pending_ops ORDER BY localId")
    suspend fun pendingOps(): List<PendingOpEntity>

    @Query("SELECT COUNT(*) FROM pending_ops")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM pending_ops WHERE localId <= :maxLocalId")
    suspend fun deleteSentOps(maxLocalId: Long)

    @Query("SELECT cursor FROM sync_meta WHERE id = 1")
    suspend fun cursor(): Long?

    // A plain INSERT OR REPLACE: @Upsert tries INSERT first, and the web's SQLite logs that expected
    // conflict as an error in the console on every sync.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setMeta(meta: SyncMetaEntity)
}

@Dao
interface ProductCacheDao {
    @Query("SELECT * FROM product_cache WHERE barcode = :barcode")
    suspend fun get(barcode: String): ProductCacheEntity?

    @Upsert
    suspend fun upsert(product: ProductCacheEntity)

    @Query("UPDATE product_cache SET viewedAt = :now WHERE barcode = :barcode")
    suspend fun touch(barcode: String, now: Long)

    // Products not looked at for a while and no longer in the pantry or on a list.
    @Query(
        """
        DELETE FROM product_cache WHERE viewedAt < :cutoff
          AND barcode NOT IN (SELECT barcode FROM pantry_items WHERE barcode IS NOT NULL AND isDeleted = 0)
          AND barcode NOT IN (SELECT barcode FROM shopping_list_items WHERE barcode IS NOT NULL AND isDeleted = 0)
        """
    )
    suspend fun prune(cutoff: Long)
}

@Dao
interface MaintenanceDao {
    @Query("DELETE FROM shopping_list_items") suspend fun deleteItems()
    @Query("DELETE FROM shopping_lists") suspend fun deleteLists()
    @Query("DELETE FROM pantry_items") suspend fun deletePantryItems()
    @Query("DELETE FROM store_locations") suspend fun deleteLocations()
    @Query("DELETE FROM store_chains") suspend fun deleteChains()
    @Query("DELETE FROM households") suspend fun deleteHouseholds()
    @Query("DELETE FROM household_members") suspend fun deleteMembers()
    @Query("DELETE FROM checkoff_events") suspend fun deleteCheckoffs()
    @Query("DELETE FROM pending_ops") suspend fun deletePendingOps()
    @Query("DELETE FROM sync_meta") suspend fun deleteSyncMeta()
    @Query("DELETE FROM product_cache") suspend fun deleteProductCache()
}

// What the server sends again on a full sync.
suspend fun MaintenanceDao.clearSyncedData() {
    deleteItems(); deleteLists(); deletePantryItems(); deleteLocations(); deleteChains()
}

suspend fun MaintenanceDao.clearAll() {
    clearSyncedData()
    deleteHouseholds(); deleteMembers(); deleteCheckoffs(); deletePendingOps(); deleteSyncMeta(); deleteProductCache()
}
