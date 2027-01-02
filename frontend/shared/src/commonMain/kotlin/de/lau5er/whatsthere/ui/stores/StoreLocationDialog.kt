package de.lau5er.whatsthere.ui.stores

import kotlin.math.round
import kotlin.math.abs
import org.jetbrains.compose.resources.StringResource
import de.lau5er.whatsthere.resources.*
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.network.model.AddressSuggestion
import de.lau5er.whatsthere.ui.AppAlertDialog
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun StoreLocationDialog(
    store: StoreWithLocations,
    initialLocation: StoreLocationEntity?,
    onDismiss: () -> Unit,
    onSearchAddress: suspend (String) -> Result<List<AddressSuggestion>>,
    onConfirm: (String, Double, Double, Int) -> Unit
) {
    var name by remember(initialLocation?.id) { mutableStateOf(initialLocation?.name.orEmpty()) }
    var position by remember(initialLocation?.id) {
        mutableStateOf((initialLocation?.latitude ?: DEFAULT_LATITUDE) to (initialLocation?.longitude ?: DEFAULT_LONGITUDE))
    }
    var radius by remember(initialLocation?.id) { mutableStateOf((initialLocation?.radiusMeters ?: DEFAULT_RADIUS_METERS).toString()) }
    var locationError by remember { mutableStateOf<StringResource?>(null) }
    val parsedRadius = radius.toIntOrNull()?.takeIf { it > 0 }
    val currentLocationName = stringResource(Res.string.current_location)
    val readCurrentLocation = rememberCurrentLocation { result ->
        locationError = result.errorText()
        if (result is LocationResult.Found) {
            position = result.latitude to result.longitude
            if (name.isBlank()) name = currentLocationName
        }
    }

    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(
                if (initialLocation == null) Res.string.add_named_location else Res.string.edit_named_location,
                store.chain.name
            ))
        },
        text = {
            Column(
                Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AddressSearch(onSearchAddress) { suggestion ->
                    position = suggestion.latitude to suggestion.longitude
                    name = suggestion.formatted.take(MAX_TEXT_LENGTH)
                }
                CurrentLocationButton(readCurrentLocation)
                locationError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                PinMap(position) { position = it }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_TEXT_LENGTH) },
                    label = { Text(stringResource(Res.string.location_name)) },
                    singleLine = true
                )
                Text(
                    stringResource(Res.string.coordinates, "${fixed6(position.first)}, ${fixed6(position.second)}"),
                    style = MaterialTheme.typography.bodySmall
                )
                RadiusField(radius) { radius = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { parsedRadius?.let { onConfirm(name.trim(), position.first, position.second, it) } },
                enabled = name.isNotBlank() && parsedRadius != null
            ) { Text(stringResource(if (initialLocation == null) Res.string.add_location else Res.string.save_location)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

// The map with its fixed pin, and how to use it.
@Composable
private fun PinMap(position: Pair<Double, Double>, onMoved: (Pair<Double, Double>) -> Unit) {
    StoreLocationMap(
        latitude = position.first,
        longitude = position.second,
        onPositionChanged = { lat, lon -> onMoved(lat to lon) },
        modifier = Modifier.fillMaxWidth().height(240.dp)
    )
    Text(stringResource(Res.string.map_pin_hint), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun CurrentLocationButton(onClick: () -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
    TextButton(onClick = onClick) {
        Icon(Icons.Default.MyLocation, contentDescription = null)
        Text(stringResource(Res.string.current_location))
    }
}

// Within this distance of the location the app offers to show only that store's items.
@Composable
private fun RadiusField(value: String, onValueChange: (String) -> Unit) = OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(stringResource(Res.string.geofence_radius)) },
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    singleLine = true
)

private fun LocationResult.errorText(): StringResource? = when (this) {
    is LocationResult.Found -> null
    LocationResult.Unavailable -> Res.string.location_unavailable
    LocationResult.Disabled -> Res.string.location_disabled
    LocationResult.PermissionMissing -> Res.string.location_permission_missing
    LocationResult.PermissionDenied -> Res.string.location_permission_denied
}

// Address search with suggestions while typing (debounced; the server asks Geoapify).
@Composable
private fun AddressSearch(onSearchAddress: suspend (String) -> Result<List<AddressSuggestion>>, onPick: (AddressSuggestion) -> Unit) {
    var query by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<AddressSuggestion>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    // The address just picked from the suggestions: no new search for it.
    var pickedAddress by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.length < MIN_QUERY_LENGTH || query == pickedAddress) {
            suggestions = emptyList()
            searchError = null
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE)
        onSearchAddress(trimmed).fold(
            onSuccess = {
                suggestions = it
                searchError = if (it.isEmpty()) getString(Res.string.no_addresses) else null
            },
            onFailure = {
                suggestions = emptyList()
                searchError = getString(Res.string.address_search_unavailable, it.message.orEmpty())
            }
        )
    }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it.take(MAX_TEXT_LENGTH) },
        label = { Text(stringResource(Res.string.search_address)) },
        singleLine = true
    )
    suggestions.forEach { suggestion ->
        TextButton(
            onClick = {
                pickedAddress = suggestion.formatted
                query = suggestion.formatted
                suggestions = emptyList()
                onPick(suggestion)
            },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) { Text(suggestion.formatted, modifier = Modifier.fillMaxWidth()) }
    }
    searchError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

// Where the map starts without a location: University West, Trollhättan.
private const val DEFAULT_LATITUDE = 58.2833
private const val DEFAULT_LONGITUDE = 12.2833
private const val DEFAULT_RADIUS_METERS = 200
private const val MAX_TEXT_LENGTH = 200
private const val MIN_QUERY_LENGTH = 3
private val SEARCH_DEBOUNCE = 400.milliseconds

// Like "%.6f" with a dot, whatever the language.
internal fun fixed6(value: Double): String {
    val digits = round(abs(value) * MICRO).toLong().toString().padStart(DECIMALS + 1, '0')
    return (if (value < 0 && digits.any { it != '0' }) "-" else "") + digits.dropLast(DECIMALS) + "." + digits.takeLast(DECIMALS)
}

private const val DECIMALS = 6 // about 10 cm
private const val MICRO = 1_000_000.0
