package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.StoreChainEntity
import de.lau5er.whatsthere.data.local.StoreDao
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.util.UUID

data class StoreWithLocations(
    val chain: StoreChainEntity,
    val locations: List<StoreLocationEntity>
)

class StoreRepository(private val dao: StoreDao) {
    fun observeStores(): Flow<List<StoreWithLocations>> =
        combine(dao.observeActiveChains(), dao.observeActiveLocations()) { chains, locations ->
            chains.map { chain ->
                StoreWithLocations(
                    chain = chain,
                    locations = locations.filter { it.storeId == chain.id }
                )
            }
        }

    suspend fun addStore(name: String) = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && name.length <= 200) { "Store name must be between 1 and 200 characters." }
        val now = System.currentTimeMillis()
        dao.upsertChain(
            StoreChainEntity(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                brandColor = null,
                logoUrl = null,
                updatedAt = now
            )
        )
    }

    suspend fun updateStore(id: String, name: String) = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && name.length <= 200) { "Store name must be between 1 and 200 characters." }
        val existing = dao.getChainById(id) ?: throw IllegalArgumentException("Store not found: $id")
        dao.upsertChain(existing.copy(name = name.trim(), updatedAt = System.currentTimeMillis(), isSynced = false))
    }

    suspend fun deleteStore(id: String) = withContext(Dispatchers.IO) {
        val existing = dao.getChainById(id) ?: throw IllegalArgumentException("Store not found: $id")
        val now = System.currentTimeMillis()
        dao.upsertChain(existing.copy(isDeleted = true, deletedAt = now, updatedAt = now, isSynced = false))
        dao.getLocationsForStore(id).filterNot { it.isDeleted }.forEach { location ->
            dao.upsertLocation(
                location.copy(isDeleted = true, deletedAt = now, updatedAt = now, isSynced = false)
            )
        }
    }

    suspend fun addLocation(
        storeId: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ) = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && name.length <= 200) { "Location name must be between 1 and 200 characters." }
        require(latitude in -90.0..90.0) { "Latitude must be between -90 and 90." }
        require(longitude in -180.0..180.0) { "Longitude must be between -180 and 180." }
        require(radiusMeters > 0) { "Radius must be greater than zero." }
        require(dao.getChainById(storeId) != null) { "Store not found: $storeId" }
        dao.upsertLocation(
            StoreLocationEntity(
                id = UUID.randomUUID().toString(),
                storeId = storeId,
                name = name.trim(),
                latitude = latitude,
                longitude = longitude,
                radiusMeters = radiusMeters,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateLocation(
        id: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ) = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && name.length <= 200) { "Location name must be between 1 and 200 characters." }
        require(latitude in -90.0..90.0) { "Latitude must be between -90 and 90." }
        require(longitude in -180.0..180.0) { "Longitude must be between -180 and 180." }
        require(radiusMeters > 0) { "Radius must be greater than zero." }
        val existing = dao.getLocationById(id) ?: throw IllegalArgumentException("Location not found: $id")
        dao.upsertLocation(
            existing.copy(
                name = name.trim(),
                latitude = latitude,
                longitude = longitude,
                radiusMeters = radiusMeters,
                updatedAt = System.currentTimeMillis(),
                isSynced = false
            )
        )
    }

    suspend fun deleteLocation(id: String) = withContext(Dispatchers.IO) {
        val existing = dao.getLocationById(id) ?: throw IllegalArgumentException("Location not found: $id")
        val now = System.currentTimeMillis()
        dao.upsertLocation(
            existing.copy(isDeleted = true, deletedAt = now, updatedAt = now, isSynced = false)
        )
    }
}
