package de.lau5er.whatsthere.ui.stores

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

// code: 0 = found, 1 = permission denied, 2 = unavailable, 3 = no geolocation in this browser.
private fun currentPosition(callback: (Int, Double, Double) -> Unit): Unit = js(
    """{
        if (!navigator.geolocation) { callback(3, 0, 0); return; }
        navigator.geolocation.getCurrentPosition(
            function(p) { callback(0, p.coords.latitude, p.coords.longitude); },
            function(e) { callback(e.code === 1 ? 1 : 2, 0, 0); },
            { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 });
    }"""
)

@Composable
actual fun rememberCurrentLocation(onResult: (LocationResult) -> Unit): () -> Unit {
    val currentOnResult by rememberUpdatedState(onResult)
    return {
        currentPosition { code, lat, lon ->
            currentOnResult(
                when (code) {
                    0 -> LocationResult.Found(lat, lon)
                    1 -> LocationResult.PermissionDenied
                    3 -> LocationResult.Disabled
                    else -> LocationResult.Unavailable
                }
            )
        }
    }
}
