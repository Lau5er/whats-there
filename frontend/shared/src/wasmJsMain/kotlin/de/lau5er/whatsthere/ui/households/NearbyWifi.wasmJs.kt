package de.lau5er.whatsthere.ui.households

import androidx.compose.runtime.Composable

@Composable
actual fun rememberNearbyWifi(onResult: (List<String>) -> Unit): () -> Unit = { onResult(emptyList()) }
