package de.lau5er.whatsthere.ui.stores

sealed interface LocationResult {
    data class Found(val latitude: Double, val longitude: Double) : LocationResult
    data object Unavailable : LocationResult
    data object Disabled : LocationResult
    data object PermissionMissing : LocationResult
    data object PermissionDenied : LocationResult
}
