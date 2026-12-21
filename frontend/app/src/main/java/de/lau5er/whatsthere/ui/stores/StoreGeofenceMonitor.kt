package de.lau5er.whatsthere.ui.stores

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.lau5er.whatsthere.data.StoreWithLocations

@Composable
fun StoreGeofenceMonitor(
    stores: List<StoreWithLocations>,
    enabled: Boolean,
    selectedStoreId: String?,
    onPermissionLost: () -> Unit,
    onStoreEntered: (StoreWithLocations, locationId: String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val insideStoreIds = remember { mutableSetOf<String>() }

    DisposableEffect(context, lifecycleOwner, stores, enabled) {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var updatesStarted = false

        fun processLocation(location: Location) {
            val nearby = stores.mapNotNull { store ->
                val nearest = store.locations.mapNotNull { locationEntity ->
                    val target = Location("store").apply {
                        latitude = locationEntity.latitude
                        longitude = locationEntity.longitude
                    }
                    val distanceMeters = location.distanceTo(target)
                    if (distanceMeters <= locationEntity.radiusMeters) {
                        locationEntity.id to distanceMeters / locationEntity.radiusMeters.toFloat()
                    } else {
                        null
                    }
                }.minByOrNull { it.second }
                nearest?.let { Triple(store, it.second, it.first) }
            }
            val currentInside = nearby.mapTo(mutableSetOf()) { it.first.chain.id }
            val entered = currentInside - insideStoreIds
            insideStoreIds.clear()
            insideStoreIds.addAll(currentInside)
            nearby
                .filter { it.first.chain.id in entered && it.first.chain.id != selectedStoreId }
                .minByOrNull { it.second }
                ?.let { onStoreEntered(it.first, it.third) }
        }
        val listener = LocationListener { location -> processLocation(location) }

        fun stopUpdates() {
            if (updatesStarted) {
                locationManager.removeUpdates(listener)
                updatesStarted = false
            }
        }

        fun startUpdates() {
            if (!enabled || stores.none { it.locations.isNotEmpty() }) return
            val hasLocationPermission =
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            if (!hasLocationPermission) {
                onPermissionLost()
                return
            }
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
                .filter { locationManager.isProviderEnabled(it) }
            try {
                providers.forEach { provider ->
                    locationManager.requestLocationUpdates(provider, 10_000L, 15f, listener)
                    locationManager.getLastKnownLocation(provider)?.let(::processLocation)
                }
                updatesStarted = providers.isNotEmpty()
            } catch (_: SecurityException) {
                stopUpdates()
                onPermissionLost()
            }
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> startUpdates()
                Lifecycle.Event.ON_STOP -> stopUpdates()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startUpdates()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            stopUpdates()
        }
    }
}
