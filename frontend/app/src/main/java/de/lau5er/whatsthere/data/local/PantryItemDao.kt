package de.lau5er.whatsthere.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PantryItemDao {

    @Query("SELECT * FROM pantry_items WHERE isDeleted = 0 ORDER BY updatedAt ASC")
    fun observeActive(): Flow<List<PantryItemEntity>>

    @Upsert
    suspend fun upsert(item: PantryItemEntity)

    @Query(
        """
        SELECT * FROM pantry_items
        WHERE isDeleted = 0
          AND (storeId = :storeId OR storeId IS NULL)
          AND (
            (:barcode IS NOT NULL AND barcode = :barcode)
            OR (customName = :name COLLATE NOCASE AND (barcode IS NULL OR :barcode IS NULL))
          )
        ORDER BY updatedAt DESC
        LIMIT 1
        """
    )
    suspend fun findMatchingActive(name: String, barcode: String?, storeId: String?): PantryItemEntity?

    @Transaction
    suspend fun addOrMerge(item: PantryItemEntity) {
        val existing = getById(item.id)
            ?.takeIf { !it.isDeleted }
            ?: findMatchingActive(item.customName.orEmpty(), item.barcode, item.storeId)
        if (existing == null) {
            upsert(item)
        } else {
            upsert(
                existing.copy(
                    quantity = (existing.quantity.toLong() + item.quantity)
                        .coerceAtMost(Int.MAX_VALUE.toLong())
                        .toInt(),
                    storeId = item.storeId ?: existing.storeId,
                    isGeneric = if (item.storeId != null) false else existing.isGeneric,
                    updatedAt = item.updatedAt,
                    isSynced = false
                )
            )
        }
    }

    @Query("SELECT * FROM pantry_items WHERE isSynced = 0")
    suspend fun getDirty(): List<PantryItemEntity>

    @Query("SELECT * FROM pantry_items WHERE id = :id")
    suspend fun getById(id: String): PantryItemEntity?

    @Query("UPDATE pantry_items SET isSynced = 1 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSynced(id: String, updatedAt: Long)

    @Query("DELETE FROM pantry_items WHERE isDeleted = 1 AND isSynced = 1")
    suspend fun purgeSyncedTombstones()
}
