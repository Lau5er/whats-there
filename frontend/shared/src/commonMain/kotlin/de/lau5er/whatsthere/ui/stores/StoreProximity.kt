package de.lau5er.whatsthere.ui.stores

import androidx.compose.runtime.Composable
import de.lau5er.whatsthere.data.StoreWithLocations

// While the app is open: asks once for the location permission when stores have saved locations,
// then reports entering one of them.
@Composable
expect fun StoreProximity(
    stores: List<StoreWithLocations>,
    selectedStoreId: String?,
    onStoreEntered: (StoreWithLocations, locationId: String) -> Unit
)
