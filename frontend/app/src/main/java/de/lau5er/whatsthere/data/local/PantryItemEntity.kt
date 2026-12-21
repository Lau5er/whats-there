package de.lau5er.whatsthere.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pantry_items")
data class PantryItemEntity(
    @PrimaryKey val id: String,
    val barcode: String?,
    val customName: String?,
    val quantity: Int,
    val expiryDate: Long?,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val version: Long = 0,
    val isSynced: Boolean = false,
    val brand: String? = null,
    val imageUrl: String? = null,
    val storeId: String? = null,
    val isGeneric: Boolean = true
)