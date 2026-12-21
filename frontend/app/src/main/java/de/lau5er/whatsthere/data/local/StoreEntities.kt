package de.lau5er.whatsthere.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "store_chains")
data class StoreChainEntity(
    @PrimaryKey val id: String,
    val name: String,
    val brandColor: String?,
    val logoUrl: String?,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val version: Long = 1,
    val isSynced: Boolean = false
)

@Entity(tableName = "store_locations")
data class StoreLocationEntity(
    @PrimaryKey val id: String,
    val storeId: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val version: Long = 1,
    val isSynced: Boolean = false
)
