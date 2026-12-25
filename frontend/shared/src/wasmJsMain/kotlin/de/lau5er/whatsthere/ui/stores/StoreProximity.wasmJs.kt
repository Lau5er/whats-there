package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.data.AppContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.GeofencePermissionDialog

// Calls back with "granted", "prompt" or "denied" (no Permissions API: "prompt").
private fun geolocationPermission(callback: (String) -> Unit): Unit = js(
    """{
        if (!navigator.permissions) { callback('prompt'); return; }
        navigator.permissions.query({ name: 'geolocation' })
            .then(function(s) { callback(s.state); }, function() { callback('prompt'); });
    }"""
)

// Returns the watch id (or -1 without geolocation).
private fun watchPosition(onPosition: (Double, Double) -> Unit): Int = js(
    """(navigator.geolocation ? navigator.geolocation.watchPosition(
        function(p) { onPosition(p.coords.latitude, p.coords.longitude); },
        function() {},
        { maximumAge: 10000 }) : -1)"""
)

private fun clearWatch(id: Int): Unit = js("{ if (id >= 0) navigator.geolocation.clearWatch(id); }")

@Composable
actual fun StoreProximity(
    stores: List<StoreWithLocations>,
    selectedStoreId: String?,
    onStoreEntered: (StoreWithLocations, locationId: String) -> Unit
) {
    val hasLocations = stores.any { it.locations.isNotEmpty() }
    var permission by remember { mutableStateOf<String?>(null) }
    var watching by remember { mutableStateOf(false) }
    val session = remember { AppContainer.instance.session }
    var promptHandled by remember { mutableStateOf(session.storeAlertsAsked) }
    val currentStores by rememberUpdatedState(stores)
    val currentSelected by rememberUpdatedState(selectedStoreId)
    val currentOnEntered by rememberUpdatedState(onStoreEntered)
    val detector = remember { StoreEntryDetector() }

    LaunchedEffect(hasLocations) {
        if (hasLocations) geolocationPermission { state ->
            permission = state
            if (state == "granted") watching = true
        }
    }
    if (watching && hasLocations) {
        DisposableEffect(Unit) {
            val id = watchPosition { lat, lon ->
                detector.update(
                    lat,
                    lon,
                    currentStores,
                    currentSelected
                )?.let { (store, locationId) -> currentOnEntered(store, locationId) }
            }
            onDispose { clearWatch(id) }
        }
    }
    GeofencePermissionDialog(
        visible = hasLocations && permission == "prompt" && !promptHandled && !watching,
        onDismiss = {
            promptHandled = true
            session.storeAlertsAsked = true
        },
        onEnable = {
            promptHandled = true
            session.storeAlertsAsked = true
            watching = true // the browser asks for the permission when watching starts
        }
    )
}
