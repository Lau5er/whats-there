package de.lau5er.whatsthere.ui.stores

import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.lau5er.whatsthere.data.AppContainer
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.log.Logger
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import androidx.core.net.toUri

@Composable
fun StoreLocationMap(
    latitude: Double,
    longitude: Double,
    onPositionChanged: (Double, Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val app = remember { AppContainer.get(context) }

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var mapLoading by remember { mutableStateOf(true) }
    var mapLoadError by remember { mutableStateOf<String?>(null) }
    var mapStage by remember { mutableStateOf(context.getString(R.string.map_init)) }

    val currentLatitude by rememberUpdatedState(latitude)
    val currentLongitude by rememberUpdatedState(longitude)
    val onPositionChangedState by rememberUpdatedState(onPositionChanged)

    // 1. MapView stabil mit remember instanziieren (verhindert Recomposition-Abbrüche)
    val mapView = remember {
        Logger.setVerbosity(Logger.VERBOSE)
        MapLibre.getInstance(context.applicationContext)
        // Tiles come from our own server (it holds the Geoapify key), so send our login token.
        HttpRequestUtil.setOkHttpClient(app.api.authenticatedClient())

        val mapOptions = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true)

        MapView(context, mapOptions).apply {
            onCreate(Bundle())
        }
    }

    // 2. Lifecycle der MapView sauber an den Dialog-Lifecycle binden
    DisposableEffect(lifecycleOwner, mapView) {
        val lifecycle = lifecycleOwner.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)

        // Da der Dialog bereits RESUMED ist, sofort starten:
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }

        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    // 3. Karten-Setup einmalig ausführen
    LaunchedEffect(mapView) {
        mapStage = context.getString(R.string.map_init)
        mapView.getMapAsync { mapLibreMap ->
            mapStage = context.getString(R.string.map_loading)
            Log.i("StoreLocationMap", "getMapAsync aufgerufen. Setze Stil...")

            mapView.addOnDidFailLoadingMapListener(
                MapView.OnDidFailLoadingMapListener { message ->
                    mapLoading = false
                    mapLoadError = message.take(300)
                    Log.w("StoreLocationMap", "Map load failed: $message")
                }
            )

            mapLibreMap.setStyle(Style.Builder().fromJson(rasterStyle(app.session.serverUrl))) {
                Log.i("StoreLocationMap", "Kartenstil geladen")
                mapLoading = false
                mapLoadError = null
                mapStage = context.getString(R.string.map_loaded)
                map = mapLibreMap

                mapLibreMap.moveCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(currentLatitude, currentLongitude),
                        15.0
                    )
                )

                mapLibreMap.addOnMapClickListener { point ->
                    mapLibreMap.animateCamera(CameraUpdateFactory.newLatLng(point))
                    true
                }

                mapLibreMap.addOnCameraIdleListener {
                    val target = mapLibreMap.cameraPosition.target ?: return@addOnCameraIdleListener
                    if (
                        kotlin.math.abs(target.latitude - currentLatitude) > 0.00001 ||
                        kotlin.math.abs(target.longitude - currentLongitude) > 0.00001
                    ) {
                        onPositionChangedState(target.latitude, target.longitude)
                    }
                }
            }
        }
    }

    // 4. Kamera bei externen Koordinatenänderungen (z. B. Adresssuche) mitbewegen
    LaunchedEffect(map, latitude, longitude) {
        val targetMap = map ?: return@LaunchedEffect
        val currentTarget = targetMap.cameraPosition?.target
        if (
            currentTarget == null ||
            kotlin.math.abs(currentTarget.latitude - latitude) > 0.00001 ||
            kotlin.math.abs(currentTarget.longitude - longitude) > 0.00001
        ) {
            targetMap.animateCamera(CameraUpdateFactory.newLatLng(LatLng(latitude, longitude)))
        }
    }

    Box(modifier = modifier) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    mapView.apply {
                        // Verhindert, dass der übergeordnete Scroll-Container des Dialogs
                        // die Gesten beim Verschieben/Zoomen der Karte abfängt:
                        setOnTouchListener { view, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN,
                                MotionEvent.ACTION_POINTER_DOWN -> {
                                    view.parent?.requestDisallowInterceptTouchEvent(true)
                                }
                                MotionEvent.ACTION_UP,
                                MotionEvent.ACTION_CANCEL -> {
                                    view.parent?.requestDisallowInterceptTouchEvent(false)
                                }
                            }
                            false // false zurückgeben, damit MapLibre die Geste normal verarbeitet
                        }
                    }
                }
            )

            (mapLoadError?.let { stringResource(R.string.map_error, it) } ?: if (mapLoading) stringResource(R.string.map_loading) else null)?.let { message ->
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.TopCenter).padding(8.dp)
                ) {
                    Text(
                        text = "$message ($mapStage)",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            // Feste Nadel in der Mitte der Karte
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = stringResource(R.string.selected_location),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.align(Alignment.Center).padding(bottom = 24.dp)
            )

            // Karten-Attribution gemäß Lizenzbedingungen
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clickable {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, "https://www.geoapify.com/".toUri())
                        )
                    }
            ) {
                Text(
                    text = "Powered by Geoapify · © OpenMapTiles · © OpenStreetMap contributors",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
    }
}

// Raster style pointing at our server's tile proxy (GET /api/v1/maps/tiles/{z}/{x}/{y}.png).
internal fun rasterStyle(serverUrl: String): String {
    val tiles = serverUrl.trimEnd('/') + "/api/v1/maps/tiles/{z}/{x}/{y}.png"
    return """
        {"version": 8,
         "sources": {"base": {"type": "raster", "tiles": ["$tiles"], "tileSize": 256, "maxzoom": 20}},
         "layers": [{"id": "base", "type": "raster", "source": "base"}]}
    """.trimIndent()
}
