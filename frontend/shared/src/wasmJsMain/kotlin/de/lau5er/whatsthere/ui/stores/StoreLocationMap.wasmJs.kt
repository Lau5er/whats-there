package de.lau5er.whatsthere.ui.stores

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.selected_location
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sinh
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

private const val TILE = 256 // dp per tile
private const val MIN_ZOOM = 3
private const val MAX_ZOOM = 19

// Web Mercator, in dp at the given zoom.
private const val HALF_TURN = 180.0
private const val FULL_TURN = 360.0
private fun worldSize(zoom: Int) = TILE * 2.0.pow(zoom)
private fun lonToX(lon: Double, zoom: Int) = (lon + HALF_TURN) / FULL_TURN * worldSize(zoom)
private fun latToY(lat: Double, zoom: Int): Double {
    val rad = lat * PI / HALF_TURN
    return (1 - ln(tan(rad) + 1 / cos(rad)) / PI) / 2 * worldSize(zoom)
}
private fun xToLon(x: Double, zoom: Int) = x / worldSize(zoom) * FULL_TURN - HALF_TURN
private fun yToLat(y: Double, zoom: Int) = atan(sinh(PI * (1 - 2 * y / worldSize(zoom)))) * HALF_TURN / PI

// The visible part of the map: zoom level and centre, in world dp at that zoom.
@Stable
private class TileMapState(latitude: Double, longitude: Double) {
    var zoom by mutableIntStateOf(MAP_ZOOM)
        private set
    var centerX by mutableStateOf(lonToX(longitude, MAP_ZOOM))
    var centerY by mutableStateOf(latToY(latitude, MAP_ZOOM))
    val latitude get() = yToLat(centerY, zoom)
    val longitude get() = xToLon(centerX, zoom)

    fun moveTo(latitude: Double, longitude: Double) {
        if (samePosition(latitude, longitude, this.latitude, this.longitude)) return
        centerX = lonToX(longitude, zoom)
        centerY = latToY(latitude, zoom)
    }

    fun zoomTo(newZoom: Int) {
        val z = newZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (z == zoom) return
        val scale = 2.0.pow(z - zoom)
        centerX *= scale
        centerY *= scale
        zoom = z
    }
}

// The browser has no MapLibre view: a small tile map drawn with Compose, same tiles and same handling
// as on Android (fixed pin, drag or tap to move it, zoom with the buttons or the mouse wheel).
@Composable
actual fun StoreLocationMap(
    latitude: Double,
    longitude: Double,
    onPositionChanged: (Double, Double) -> Unit,
    modifier: Modifier
) {
    val state = remember { TileMapState(latitude, longitude) }
    val onChanged by rememberUpdatedState(onPositionChanged)
    fun report() = onChanged(state.latitude, state.longitude)
    // Follow outside changes (address search, current location).
    LaunchedEffect(latitude, longitude) { state.moveTo(latitude, longitude) }

    BoxWithConstraints(modifier.clipToBounds().mapGestures(state, ::report)) {
        Tiles(state, maxWidth.value, maxHeight.value)
        Icon(
            imageVector = Icons.Default.LocationOn,
            contentDescription = stringResource(Res.string.selected_location),
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.align(Alignment.Center).padding(bottom = 24.dp).size(36.dp)
        )
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            ZoomButton(Icons.Default.Add, "+") {
                state.zoomTo(state.zoom + 1)
                report()
            }
            ZoomButton(Icons.Default.Remove, "−") {
                state.zoomTo(state.zoom - 1)
                report()
            }
        }
        Text(
            MAP_ATTRIBUTION,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)).padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun ZoomButton(icon: ImageVector, description: String, onClick: () -> Unit) =
    SmallFloatingActionButton(onClick = onClick) { Icon(icon, contentDescription = description) }

// Drag to move, tap to centre there, mouse wheel to zoom.
private fun Modifier.mapGestures(state: TileMapState, onMoved: () -> Unit) = this
    .pointerInput(Unit) {
        detectDragGestures(onDragEnd = onMoved) { change, drag ->
            change.consume()
            state.centerX -= drag.x / density
            state.centerY -= drag.y / density
        }
    }
    .pointerInput(Unit) {
        detectTapGestures { offset ->
            state.centerX += offset.x / density - size.width / density / 2
            state.centerY += offset.y / density - size.height / density / 2
            onMoved()
        }
    }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll) continue
                val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (dy != 0f) state.zoomTo(if (dy < 0) state.zoom + 1 else state.zoom - 1)
                event.changes.forEach { it.consume() }
            }
        }
    }

// The tiles covering a width × height (dp) view, loaded from our server's tile proxy.
@Composable
private fun Tiles(state: TileMapState, width: Float, height: Float) {
    val session = AppContainer.instance.session
    val tileUrl = remember { session.serverUrl.trimEnd('/') + "/api/v1/maps/tiles" }
    val platformContext = LocalPlatformContext.current
    val left = state.centerX - width / 2
    val top = state.centerY - height / 2
    val tiles = 2.0.pow(state.zoom).toInt()
    val token = session.accessToken
    for (ty in floor(top / TILE).toInt()..floor((top + height) / TILE).toInt()) {
        if (ty !in 0 until tiles) continue
        for (tx in floor(left / TILE).toInt()..floor((left + width) / TILE).toInt()) {
            val wrapped = ((tx % tiles) + tiles) % tiles
            AsyncImage(
                model = ImageRequest.Builder(platformContext)
                    .data("$tileUrl/${state.zoom}/$wrapped/$ty.png")
                    .apply { if (token != null) httpHeaders(NetworkHeaders.Builder().set("Authorization", "Bearer $token").build()) }
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.offset((tx * TILE - left).toFloat().dp, (ty * TILE - top).toFloat().dp).size(TILE.dp)
            )
        }
    }
}
