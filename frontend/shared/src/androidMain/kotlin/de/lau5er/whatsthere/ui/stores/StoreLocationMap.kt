package de.lau5er.whatsthere.ui.stores

import android.content.Context
import android.annotation.SuppressLint
import de.lau5er.whatsthere.resources.*
import android.content.Intent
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.get
import okhttp3.OkHttpClient
import org.jetbrains.compose.resources.stringResource
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil

@Composable
actual fun StoreLocationMap(
    latitude: Double,
    longitude: Double,
    onPositionChanged: (Double, Double) -> Unit,
    modifier: Modifier
) {
    val context = LocalContext.current
    val app = remember { AppContainer.get(context) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val currentLatitude by rememberUpdatedState(latitude)
    val currentLongitude by rememberUpdatedState(longitude)
    val currentOnPositionChanged by rememberUpdatedState(onPositionChanged)

    val mapView = remember { createMapView(context, app) }
    BindToLifecycle(mapView)
    LaunchedEffect(mapView) {
        mapView.addOnDidFailLoadingMapListener { message ->
            loadError = message.take(MAX_ERROR_LENGTH)
            Log.w("StoreLocationMap", "Map load failed: $message")
        }
        mapView.getMapAsync { mapLibreMap ->
            mapLibreMap.setStyle(Style.Builder().fromJson(rasterStyle(app.session.serverUrl))) {
                loadError = null
                map = mapLibreMap
                mapLibreMap.followPin(LatLng(currentLatitude, currentLongitude)) { lat, lon ->
                    if (!samePosition(lat, lon, currentLatitude, currentLongitude)) currentOnPositionChanged(lat, lon)
                }
            }
        }
    }
    // Follow outside changes (address search, current location).
    LaunchedEffect(map, latitude, longitude) {
        val targetMap = map ?: return@LaunchedEffect
        val target = targetMap.cameraPosition.target
        if (target == null || !samePosition(target.latitude, target.longitude, latitude, longitude)) {
            targetMap.animateCamera(CameraUpdateFactory.newLatLng(LatLng(latitude, longitude)))
        }
    }

    Box(modifier) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { mapView })
        val status = loadError?.let { stringResource(Res.string.map_error, it) }
            ?: if (map == null) stringResource(Res.string.map_loading) else null
        status?.let { MapStatus(it, Modifier.align(Alignment.TopCenter)) }
        // Fixed pin in the middle: the map moves under it.
        Icon(
            imageVector = Icons.Default.LocationOn,
            contentDescription = stringResource(Res.string.selected_location),
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.align(Alignment.Center).padding(bottom = 24.dp)
        )
        // Attribution required by the tile licences.
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                .clickable { context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.geoapify.com/".toUri())) }
        ) {
            Text(
                MAP_ATTRIBUTION,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

// Starts at [start]; a tap moves the map there, and wherever it comes to rest is reported as the pin's position.
private fun MapLibreMap.followPin(start: LatLng, onMoved: (Double, Double) -> Unit) {
    moveCamera(CameraUpdateFactory.newLatLngZoom(start, MAP_ZOOM.toDouble()))
    addOnMapClickListener { point ->
        animateCamera(CameraUpdateFactory.newLatLng(point))
        true
    }
    addOnCameraIdleListener {
        cameraPosition.target?.let { onMoved(it.latitude, it.longitude) }
    }
}

@Composable
private fun MapStatus(text: String, modifier: Modifier) =
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), modifier = modifier.padding(8.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
    }

@SuppressLint("ClickableViewAccessibility") // the listener only stops the dialog from scrolling; MapLibre handles the gesture
private fun createMapView(context: Context, app: AppContainer): MapView {
    MapLibre.getInstance(context.applicationContext)
    // Tiles come from our own server (it holds the Geoapify key), so send our login token.
    HttpRequestUtil.setOkHttpClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            val token = app.session.accessToken
            val request = chain.request()
            chain.proceed(if (token == null) request else request.newBuilder().header("Authorization", "Bearer $token").build())
        }.build()
    )
    return MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply {
        onCreate(Bundle())
        // Dragging or pinching the map must not scroll the dialog around it.
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> view.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
    }
}

// The MapView follows the screen's lifecycle; the dialog is already resumed when it appears.
@Composable
private fun BindToLifecycle(mapView: MapView) {
    val lifecycleOwner = LocalLifecycleOwner.current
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
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onStop()
            mapView.onDestroy()
        }
    }
}

private const val MAX_ERROR_LENGTH = 300

// Raster style pointing at our server's tile proxy (GET /api/v1/maps/tiles/{z}/{x}/{y}.png).
internal fun rasterStyle(serverUrl: String): String {
    val tiles = serverUrl.trimEnd('/') + "/api/v1/maps/tiles/{z}/{x}/{y}.png"
    return """
        {"version": 8,
         "sources": {"base": {"type": "raster", "tiles": ["$tiles"], "tileSize": 256, "maxzoom": 20}},
         "layers": [{"id": "base", "type": "raster", "source": "base"}]}
    """.trimIndent()
}
