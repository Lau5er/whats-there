package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.StoreChainEntity
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.model.StoreChainOp
import de.lau5er.whatsthere.network.model.StoreLocationOp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.util.UUID

data class StoreWithLocations(
    val chain: StoreChainEntity,
    val locations: List<StoreLocationEntity>
)

class StoreRepository(db: AppDatabase, private val outbox: Outbox) {
    private val dao = db.storeDao()

    fun observeStores(): Flow<List<StoreWithLocations>> =
        combine(dao.observeActiveChains(), dao.observeActiveLocations()) { chains, locations ->
            chains.map { chain -> StoreWithLocations(chain, locations.filter { it.storeId == chain.id }) }
        }

    suspend fun addStore(name: String) = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && name.length <= 200) { "Store name must be between 1 and 200 characters." }
        outbox.submit(StoreChainOp(opId = newOpId(), id = UUID.randomUUID(), fields = listOf("name"), name = name.trim()))
    }

    suspend fun updateStore(id: String, name: String) = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && name.length <= 200) { "Store name must be between 1 and 200 characters." }
        outbox.submit(StoreChainOp(opId = newOpId(), id = id.uuid(), fields = listOf("name"), name = name.trim()))
    }

    suspend fun deleteStore(id: String) = withContext(Dispatchers.IO) {
        val locationOps = dao.getLocationsForStore(id).map {
            StoreLocationOp(opId = newOpId(), id = it.id.uuid(), delete = true)
        }
        outbox.submit(*locationOps.toTypedArray(), StoreChainOp(opId = newOpId(), id = id.uuid(), delete = true))
    }

    suspend fun addLocation(storeId: String, name: String, latitude: Double, longitude: Double, radiusMeters: Int) =
        withContext(Dispatchers.IO) {
            validateLocation(name, latitude, longitude, radiusMeters)
            require(dao.getChainById(storeId) != null) { "Store not found: $storeId" }
            outbox.submit(
                StoreLocationOp(
                    opId = newOpId(), id = UUID.randomUUID(),
                    fields = listOf("storeId", "name", "latitude", "longitude", "radiusMeters"),
                    storeId = storeId.uuid(), name = name.trim(), latitude = latitude, longitude = longitude,
                    radiusMeters = radiusMeters
                )
            )
        }

    suspend fun updateLocation(id: String, name: String, latitude: Double, longitude: Double, radiusMeters: Int) =
        withContext(Dispatchers.IO) {
            validateLocation(name, latitude, longitude, radiusMeters)
            outbox.submit(
                StoreLocationOp(
                    opId = newOpId(), id = id.uuid(), fields = listOf("name", "latitude", "longitude", "radiusMeters"),
                    name = name.trim(), latitude = latitude, longitude = longitude, radiusMeters = radiusMeters
                )
            )
        }

    suspend fun deleteLocation(id: String) = withContext(Dispatchers.IO) {
        outbox.submit(StoreLocationOp(opId = newOpId(), id = id.uuid(), delete = true))
    }

    private fun validateLocation(name: String, latitude: Double, longitude: Double, radiusMeters: Int) {
        require(name.isNotBlank() && name.length <= 200) { "Location name must be between 1 and 200 characters." }
        require(latitude in -90.0..90.0) { "Latitude must be between -90 and 90." }
        require(longitude in -180.0..180.0) { "Longitude must be between -180 and 180." }
        require(radiusMeters > 0) { "Radius must be greater than zero." }
    }
}
