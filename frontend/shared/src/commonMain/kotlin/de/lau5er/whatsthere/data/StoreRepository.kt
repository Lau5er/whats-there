package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.ioDispatcher
import kotlin.uuid.Uuid

import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.StoreChainEntity
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.data.sync.Outbox
import de.lau5er.whatsthere.network.model.StoreChainOp
import de.lau5er.whatsthere.network.model.StoreLocationOp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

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

    suspend fun addStore(name: String) = withContext(ioDispatcher) {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) { "Store name must be between 1 and $MAX_NAME_LENGTH characters." }
        outbox.submit(StoreChainOp(opId = newOpId(), id = Uuid.random().toString(), fields = listOf("name"), name = name.trim()))
    }

    suspend fun updateStore(id: String, name: String) = withContext(ioDispatcher) {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) { "Store name must be between 1 and $MAX_NAME_LENGTH characters." }
        outbox.submit(StoreChainOp(opId = newOpId(), id = id, fields = listOf("name"), name = name.trim()))
    }

    suspend fun deleteStore(id: String) = withContext(ioDispatcher) {
        val locationOps = dao.getLocationsForStore(id).map {
            StoreLocationOp(opId = newOpId(), id = it.id, delete = true)
        }
        outbox.submit(*locationOps.toTypedArray(), StoreChainOp(opId = newOpId(), id = id, delete = true))
    }

    suspend fun addLocation(storeId: String, name: String, latitude: Double, longitude: Double, radiusMeters: Int) =
        withContext(ioDispatcher) {
            validateLocation(name, latitude, longitude, radiusMeters)
            require(dao.getChainById(storeId) != null) { "Store not found: $storeId" }
            outbox.submit(
                StoreLocationOp(
                    opId = newOpId(), id = Uuid.random().toString(),
                    fields = listOf("storeId", "name", "latitude", "longitude", "radiusMeters"),
                    storeId = storeId, name = name.trim(), latitude = latitude, longitude = longitude,
                    radiusMeters = radiusMeters
                )
            )
        }

    suspend fun updateLocation(id: String, name: String, latitude: Double, longitude: Double, radiusMeters: Int) =
        withContext(ioDispatcher) {
            validateLocation(name, latitude, longitude, radiusMeters)
            outbox.submit(
                StoreLocationOp(
                    opId = newOpId(), id = id, fields = listOf("name", "latitude", "longitude", "radiusMeters"),
                    name = name.trim(), latitude = latitude, longitude = longitude, radiusMeters = radiusMeters
                )
            )
        }

    suspend fun deleteLocation(id: String) = withContext(ioDispatcher) {
        outbox.submit(StoreLocationOp(opId = newOpId(), id = id, delete = true))
    }

    private fun validateLocation(name: String, latitude: Double, longitude: Double, radiusMeters: Int) {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) { "Location name must be between 1 and $MAX_NAME_LENGTH characters." }
        require(latitude in -MAX_LATITUDE..MAX_LATITUDE) { "Latitude must be between -90 and 90." }
        require(longitude in -MAX_LONGITUDE..MAX_LONGITUDE) { "Longitude must be between -180 and 180." }
        require(radiusMeters > 0) { "Radius must be greater than zero." }
    }
}

private const val MAX_NAME_LENGTH = 200 // as on the server
private const val MAX_LATITUDE = 90.0
private const val MAX_LONGITUDE = 180.0
