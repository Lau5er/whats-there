package de.lau5er.whatsthere.data.local

import de.lau5er.whatsthere.nowMillis

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

// Local mirror of the server state plus pending local ops (see docs/SYNC.md).

@Entity(tableName = "households")
data class HouseholdEntity(
    @PrimaryKey val id: String,
    val name: String,
    val restockListId: String? = null
)

@Entity(tableName = "household_members", primaryKeys = ["householdId", "userId"])
data class HouseholdMemberEntity(
    val householdId: String,
    val userId: String,
    val username: String
)

@Entity(tableName = "shopping_lists")
data class ShoppingListEntity(
    @PrimaryKey val id: String,
    val name: String,
    val ownerUserId: String?,
    val householdId: String?, // null = private
    val isDeleted: Boolean = false
)

@Entity(tableName = "shopping_list_items", indices = [Index("listId")])
data class ShoppingListItemEntity(
    @PrimaryKey val id: String,
    val listId: String,
    val name: String,
    val quantity: Int,
    val isBought: Boolean = false,
    val barcode: String? = null,
    val storeId: String? = null, // null = available in every store
    val imageUrl: String? = null, // from the server's product cache, read-only
    val restockForPantryItemId: String? = null, // added by the server because that pantry item ran low
    val note: String? = null,
    val category: String? = null,
    val createdByUserId: String? = null,
    val isDeleted: Boolean = false,
    val createdAt: Long = nowMillis(), // list order; edits don't move an item
    val updatedAt: Long = nowMillis()
)

@Entity(tableName = "pantry_items", indices = [Index("householdId")])
data class PantryItemEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val customName: String,
    val quantity: Int,
    val targetQuantity: Int? = null,
    val barcode: String? = null,
    val imageUrl: String? = null,
    val storeId: String? = null,
    val isDeleted: Boolean = false,
    val updatedAt: Long = nowMillis(),
    val location: String? = null,
    val groupName: String? = null // alternatives to each other have the same one
)

@Entity(tableName = "store_chains")
data class StoreChainEntity(
    @PrimaryKey val id: String,
    val name: String,
    val brandColor: String? = null,
    val logoUrl: String? = null,
    val isDeleted: Boolean = false
)

@Entity(tableName = "store_locations")
data class StoreLocationEntity(
    @PrimaryKey val id: String,
    val storeId: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int,
    val isDeleted: Boolean = false
)

@Entity(tableName = "checkoff_events", indices = [Index("storeLocationId")])
data class CheckoffEventEntity(
    @PrimaryKey val id: String,
    val storeLocationId: String,
    val itemKey: String,
    val tripId: String,
    val position: Int,
    val isSent: Boolean
)

// Outbox: one row per local change not yet confirmed by the server, in creation order.
@Entity(tableName = "pending_ops")
data class PendingOpEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val opId: String,
    val type: String,
    val entityId: String,
    val json: String
)

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val id: Int = 1,
    val cursor: Long
)

// Product details seen before (server response as JSON), so the info dialog also works offline.
@Entity(tableName = "product_cache")
data class ProductCacheEntity(
    @PrimaryKey val barcode: String,
    val json: String,
    val fetchedAt: Long,
    val viewedAt: Long
)
