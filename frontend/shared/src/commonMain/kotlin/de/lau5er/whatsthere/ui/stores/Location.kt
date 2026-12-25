package de.lau5er.whatsthere.ui.stores

import kotlin.math.abs
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Asks for the location permission if needed, then reads the device's position once.
@Composable
expect fun rememberCurrentLocation(onResult: (LocationResult) -> Unit): () -> Unit

// Required by Geoapify (tiles), OpenMapTiles (style schema) and OpenStreetMap (data).
const val MAP_ATTRIBUTION = "Powered by Geoapify · © OpenMapTiles · © OpenStreetMap contributors"

// Map with a fixed pin in the middle; moving the map moves the pin's position. Tiles come from our server.
@Composable
expect fun StoreLocationMap(
    latitude: Double,
    longitude: Double,
    onPositionChanged: (Double, Double) -> Unit,
    modifier: Modifier = Modifier
)

// Default zoom of the store map: a few streets around the pin.
internal const val MAP_ZOOM = 15

// Positions closer than this (about a metre) count as the same, so the map and the dialog do not
// keep moving each other.
internal fun samePosition(lat1: Double, lon1: Double, lat2: Double, lon2: Double) =
    abs(lat1 - lat2) <= SAME_POSITION_DEGREES && abs(lon1 - lon2) <= SAME_POSITION_DEGREES

private const val SAME_POSITION_DEGREES = 0.00001
