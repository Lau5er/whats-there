package de.lau5er.whatsthere.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface StoreDao {
    @Query("SELECT * FROM store_chains WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeActiveChains(): Flow<List<StoreChainEntity>>

    @Query("SELECT * FROM store_locations WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeActiveLocations(): Flow<List<StoreLocationEntity>>

    @Upsert
    suspend fun upsertChain(store: StoreChainEntity)

    @Upsert
    suspend fun upsertLocation(location: StoreLocationEntity)

    @Query("SELECT * FROM store_chains WHERE isSynced = 0")
    suspend fun getDirtyChains(): List<StoreChainEntity>

    @Query("SELECT * FROM store_locations WHERE isSynced = 0")
    suspend fun getDirtyLocations(): List<StoreLocationEntity>

    @Query("SELECT * FROM store_chains WHERE id = :id")
    suspend fun getChainById(id: String): StoreChainEntity?

    @Query("SELECT * FROM store_locations WHERE id = :id")
    suspend fun getLocationById(id: String): StoreLocationEntity?

    @Query("SELECT * FROM store_locations WHERE storeId = :storeId")
    suspend fun getLocationsForStore(storeId: String): List<StoreLocationEntity>

    @Query("UPDATE store_chains SET isSynced = 1 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markChainSynced(id: String, updatedAt: Long)

    @Query("UPDATE store_locations SET isSynced = 1 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markLocationSynced(id: String, updatedAt: Long)

    @Query("DELETE FROM store_locations WHERE isDeleted = 1 AND isSynced = 1")
    suspend fun purgeSyncedLocationTombstones()

    @Query("DELETE FROM store_chains WHERE isDeleted = 1 AND isSynced = 1")
    suspend fun purgeSyncedChainTombstones()
}
