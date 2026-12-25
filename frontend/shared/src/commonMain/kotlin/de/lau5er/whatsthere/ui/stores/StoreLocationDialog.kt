package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.network.model.AddressSuggestion
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun StoreLocationDialog(
    store: StoreWithLocations,
    initialLocation: StoreLocationEntity?,
    onDismiss: () -> Unit,
    onSearchAddress: suspend (String) -> Result<List<AddressSuggestion>>,
    onConfirm: (String, Double, Double, Int) -> Unit
) {
    val context = LocalContext.current
    var name by remember(initialLocation?.id) { mutableStateOf(initialLocation?.name.orEmpty()) }
    var addressQuery by remember(initialLocation?.id) { mutableStateOf("") }
    var latitude by remember(initialLocation?.id) { mutableStateOf(initialLocation?.latitude ?: 58.2833) }
    var longitude by remember(initialLocation?.id) { mutableStateOf(initialLocation?.longitude ?: 12.2833) }
    var radius by remember(initialLocation?.id) { mutableStateOf((initialLocation?.radiusMeters ?: 200).toString()) }
    var suggestions by remember { mutableStateOf<List<AddressSuggestion>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var locationError by remember { mutableStateOf<String?>(null) }
    val parsedRadius = radius.toIntOrNull()?.takeIf { it > 0 }

    fun applyLocation(location: Location?) {
        if (location == null) {
            locationError = context.getString(R.string.location_unavailable)
            return
        }
        latitude = location.latitude
        longitude = location.longitude
        if (name.isBlank()) name = context.getString(R.string.current_location)
        locationError = null
    }

    fun readCurrentLocation() {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { locationManager.isProviderEnabled(it) }
        if (provider == null) {
            locationError = context.getString(R.string.location_disabled)
            return
        }
        try {
            locationManager.getCurrentLocation(
                provider,
                CancellationSignal(),
                ContextCompat.getMainExecutor(context)
            ) { location -> applyLocation(location) }
        } catch (_: SecurityException) {
            locationError = context.getString(R.string.location_permission_missing)
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.any { it }) {
            readCurrentLocation()
        } else {
            locationError = context.getString(R.string.location_permission_denied)
        }
    }

    LaunchedEffect(addressQuery) {
        val query = addressQuery.trim()
        if (query.length < 3) {
            suggestions = emptyList()
            searchError = null
            return@LaunchedEffect
        }
        delay(400.milliseconds)
        onSearchAddress(query).fold(
            onSuccess = {
                suggestions = it
                searchError = if (it.isEmpty()) context.getString(R.string.no_addresses) else null
            },
            onFailure = {
                suggestions = emptyList()
                searchError = context.getString(R.string.address_search_unavailable, it.message.orEmpty())
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initialLocation == null) R.string.add_named_location else R.string.edit_named_location, store.chain.name)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = addressQuery,
                    onValueChange = { addressQuery = it.take(200) },
                    label = { Text(stringResource(R.string.search_address)) },
                    singleLine = true
                )
                suggestions.forEach { suggestion ->
                    TextButton(
                        onClick = {
                            latitude = suggestion.latitude
                            longitude = suggestion.longitude
                            name = suggestion.formatted.take(200)
                            addressQuery = suggestion.formatted
                            suggestions = emptyList()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(suggestion.formatted, modifier = Modifier.fillMaxWidth())
                    }
                }
                searchError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            val hasPermission =
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.ACCESS_FINE_LOCATION
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                            if (hasPermission) {
                                readCurrentLocation()
                            } else {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                        Manifest.permission.ACCESS_FINE_LOCATION
                                    )
                                )
                            }
                        }
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null)
                        Text(stringResource(R.string.current_location))
                    }
                }
                locationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                StoreLocationMap(
                    latitude = latitude,
                    longitude = longitude,
                    onPositionChanged = { lat, lon ->
                        latitude = lat
                        longitude = lon
                    },
                    modifier = Modifier.fillMaxWidth().height(240.dp)
                )
                Text(
                    text = stringResource(R.string.map_pin_hint),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(200) },
                    label = { Text(stringResource(R.string.location_name)) },
                    singleLine = true
                )
                Text(
                    text = stringResource(R.string.coordinates, "%.6f, %.6f".format(java.util.Locale.US, latitude, longitude)),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = radius,
                    onValueChange = { radius = it },
                    label = { Text(stringResource(R.string.geofence_radius)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val validRadius = parsedRadius ?: return@Button
                    onConfirm(name.trim(), latitude, longitude, validRadius)
                },
                enabled = name.isNotBlank() && parsedRadius != null
            ) {
                Text(stringResource(if (initialLocation == null) R.string.add_location else R.string.save_location))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
