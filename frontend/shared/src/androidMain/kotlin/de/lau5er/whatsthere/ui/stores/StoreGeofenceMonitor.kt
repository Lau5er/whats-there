package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.get
import de.lau5er.whatsthere.data.AppContainer
import androidx.lifecycle.compose.LifecycleEventEffect
import de.lau5er.whatsthere.ui.GeofencePermissionDialog

import androidx.compose.ui.platform.LocalContext

import androidx.compose.runtime.mutableStateOf

import androidx.compose.runtime.setValue

import androidx.compose.runtime.getValue

import androidx.compose.runtime.LaunchedEffect

import androidx.activity.result.contract.ActivityResultContracts

import androidx.activity.compose.rememberLauncherForActivityResult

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
private fun StoreGeofenceMonitor(
    stores: List<StoreWithLocations>,
    enabled: Boolean,
    selectedStoreId: String?,
    onPermissionLost: () -> Unit,
    onStoreEntered: (StoreWithLocations, locationId: String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val detector = remember { StoreEntryDetector() }

    DisposableEffect(context, lifecycleOwner, stores, enabled) {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var updatesStarted = false

        fun processLocation(location: Location) {
            detector.update(location.latitude, location.longitude, stores, selectedStoreId)
                ?.let { (store, locationId) -> onStoreEntered(store, locationId) }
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

@Composable
actual fun StoreProximity(
    stores: List<StoreWithLocations>,
    selectedStoreId: String?,
    onStoreEntered: (StoreWithLocations, locationId: String) -> Unit
) {
    val context = LocalContext.current
    val session = remember { AppContainer.get(context).session }
    var hasLocationPermission by remember { mutableStateOf(hasLocationPermission(context)) }
    // Granted elsewhere in the meantime (setup, system settings): watch from now on.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasLocationPermission = hasLocationPermission(context) }
    var promptHandled by remember { mutableStateOf(session.storeAlertsAsked) }
    var showPrompt by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        hasLocationPermission = permissions.values.any { it }
        promptHandled = true
        session.storeAlertsAsked = true
    }
    LaunchedEffect(stores, hasLocationPermission, promptHandled) {
        // The first-run setup asks for the location itself; this question is only for later, when stores are added.
        val due = !hasLocationPermission && !promptHandled && session.setupDone
        if (due && stores.any { it.locations.isNotEmpty() }) showPrompt = true
    }
    StoreGeofenceMonitor(
        stores = stores,
        enabled = hasLocationPermission,
        selectedStoreId = selectedStoreId,
        onPermissionLost = { hasLocationPermission = false },
        onStoreEntered = onStoreEntered
    )
    GeofencePermissionDialog(
        visible = showPrompt,
        onDismiss = {
            showPrompt = false
            promptHandled = true
            session.storeAlertsAsked = true // "not now" is an answer: no asking on every start
        },
        onEnable = {
            showPrompt = false
            promptHandled = true
            launcher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }
    )
}

internal fun hasLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
