package de.lau5er.whatsthere.ui.households

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import de.lau5er.whatsthere.data.PANEL_SSID

private const val MAX_2_4_GHZ = 2_500 // MHz; the panel has no 5 GHz

@Composable
actual fun rememberNearbyWifi(onResult: (List<String>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnResult by rememberUpdatedState(onResult)
    val wifi = remember { context.applicationContext.getSystemService(WifiManager::class.java) }
    fun granted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    DisposableEffect(wifi) {
        val callback = object : WifiManager.ScanResultsCallback() {
            override fun onScanResultsAvailable() { if (granted()) currentOnResult(wifi.nearbyNames()) }
        }
        wifi.registerScanResultsCallback(ContextCompat.getMainExecutor(context), callback)
        onDispose { wifi.unregisterScanResultsCallback(callback) }
    }

    fun search() {
        // Deprecated, but still the only way to ask for a fresh scan; refused when asked too often.
        @Suppress("DEPRECATION") val scanning = wifi.startScan()
        val known = wifi.nearbyNames()
        if (!scanning || known.isNotEmpty()) currentOnResult(known)
    }

    // Android counts nearby networks as location; an approximate one is not enough.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (granted()) search() else currentOnResult(emptyList())
    }
    return {
        if (granted()) search()
        else launcher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }
}

// Strongest first. Only called with the permission granted; empty while location is switched off.
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION") // SSID: its successor needs API 33
private fun WifiManager.nearbyNames(): List<String> = scanResults
    .filter { it.frequency < MAX_2_4_GHZ && !it.SSID.isNullOrEmpty() && it.SSID != PANEL_SSID }
    .sortedByDescending { it.level }
    .map { it.SSID }
    .distinct()
