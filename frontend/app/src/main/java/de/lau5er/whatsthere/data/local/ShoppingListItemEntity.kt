package de.lau5er.whatsthere.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "shopping_list_items")
data class ShoppingListItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val quantity: Int,
    val store: String?,
    val price: String?,
    val isBought: Boolean,
    val barcode: String?,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val version: Long = 0,
    val isSynced: Boolean = false,
    val storeId: String? = null,
    val isGeneric: Boolean = true
)
