package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.data.StoreWithLocations
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Which store the user just walked into: the nearest saved location whose radius they are inside,
// reported once per visit and not for the store the list is already filtered to.
class StoreEntryDetector {
    private val insideStoreIds = mutableSetOf<String>()

    fun update(
        latitude: Double,
        longitude: Double,
        stores: List<StoreWithLocations>,
        selectedStoreId: String?
    ): Pair<StoreWithLocations, String>? {
        val nearby = stores.mapNotNull { store ->
            store.locations.mapNotNull { location ->
                val distance = distanceMeters(latitude, longitude, location.latitude, location.longitude)
                if (distance <= location.radiusMeters) location.id to distance / location.radiusMeters else null
            }.minByOrNull { it.second }?.let { Triple(store, it.second, it.first) }
        }
        val currentInside = nearby.mapTo(mutableSetOf()) { it.first.chain.id }
        val entered = currentInside - insideStoreIds
        insideStoreIds.clear()
        insideStoreIds.addAll(currentInside)
        return nearby
            .filter { it.first.chain.id in entered && it.first.chain.id != selectedStoreId }
            .minByOrNull { it.second }
            ?.let { it.first to it.third }
    }
}

// Great-circle distance (haversine); plenty for store radii of a few hundred meters.
fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val toRad = PI / 180
    val dLat = (lat2 - lat1) * toRad
    val dLon = (lon2 - lon1) * toRad
    val a = sin(dLat / 2).let { it * it } + cos(lat1 * toRad) * cos(lat2 * toRad) * sin(dLon / 2).let { it * it }
    return 2 * EARTH_RADIUS_METERS * asin(sqrt(a))
}

private const val EARTH_RADIUS_METERS = 6_371_008.8 // mean radius
