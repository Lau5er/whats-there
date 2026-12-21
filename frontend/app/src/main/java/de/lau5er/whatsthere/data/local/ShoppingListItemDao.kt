package de.lau5er.whatsthere.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ShoppingListItemDao {

    @Query("SELECT * FROM shopping_list_items WHERE isDeleted = 0 ORDER BY updatedAt ASC")
    fun observeActive(): Flow<List<ShoppingListItemEntity>>

    @Query("SELECT * FROM shopping_list_items WHERE isDeleted = 0 AND (storeId = :storeId OR isGeneric = 1) ORDER BY updatedAt ASC")
    fun observeActiveForStore(storeId: String?): Flow<List<ShoppingListItemEntity>>

    @Upsert
    suspend fun upsert(item: ShoppingListItemEntity)

    @Query(
        """
        SELECT * FROM shopping_list_items
        WHERE isDeleted = 0 AND isBought = 0
          AND (storeId = :storeId OR (storeId IS NULL AND :storeId IS NULL))
          AND (
            (:barcode IS NOT NULL AND barcode = :barcode)
            OR (name = :name COLLATE NOCASE AND (barcode IS NULL OR :barcode IS NULL))
          )
        ORDER BY updatedAt DESC
        LIMIT 1
        """
    )
    suspend fun findMatchingActive(name: String, barcode: String?, storeId: String?): ShoppingListItemEntity?

    @Transaction
    suspend fun addOrMerge(item: ShoppingListItemEntity) {
        val existing = getById(item.id)
            ?.takeIf { !it.isDeleted && !it.isBought }
            ?: findMatchingActive(item.name, item.barcode, item.storeId)
        if (existing == null) {
            upsert(item)
        } else {
            upsert(
                existing.copy(
                    quantity = (existing.quantity.toLong() + item.quantity)
                        .coerceAtMost(Int.MAX_VALUE.toLong())
                        .toInt(),
                    updatedAt = item.updatedAt,
                    isSynced = false
                )
            )
        }
    }

    @Query(
        "UPDATE shopping_list_items SET isBought = :isBought, updatedAt = :updatedAt, isSynced = 0 " +
            "WHERE id = :id"
    )
    suspend fun updateBought(id: String, isBought: Boolean, updatedAt: Long)

    @Query("SELECT * FROM shopping_list_items WHERE isSynced = 0")
    suspend fun getDirty(): List<ShoppingListItemEntity>

    @Query("SELECT * FROM shopping_list_items WHERE isBought = 1 AND isDeleted = 0")
    suspend fun getBoughtActive(): List<ShoppingListItemEntity>

    @Query("SELECT * FROM shopping_list_items WHERE id = :id")
    suspend fun getById(id: String): ShoppingListItemEntity?

    @Query("UPDATE shopping_list_items SET isSynced = 1 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSynced(id: String, updatedAt: Long)

    @Query("DELETE FROM shopping_list_items WHERE isDeleted = 1 AND isSynced = 1")
    suspend fun purgeSyncedTombstones()
}