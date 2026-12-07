package com.example.manhunt

import android.annotation.SuppressLint
import android.graphics.Color
import android.location.LocationManager
import android.view.MotionEvent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.TilesOverlay

private fun MapPoint.geoPoint() = GeoPoint(latitude, longitude)

@Composable
internal fun RoundMap(
    zone: GameZone?,
    players: List<RoundPlayer>,
    focus: MapPoint?,
    darkTiles: Boolean,
    onSelect: ((MapPoint) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hunterLabel = stringResource(R.string.hunter)
    val runnerLabel = stringResource(R.string.runner)
    val mapLabel = stringResource(R.string.round_map)
    val currentSelect = rememberUpdatedState(onSelect)
    val map = remember(context) {
        Configuration.getInstance().apply {
            userAgentValue = "Manhunt Android (https://github.com/krtinecko/Manhunt)"
            osmdroidBasePath = File(context.cacheDir, "osm")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
            tileDownloadThreads = 2
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            minZoomLevel = 4.0
            maxZoomLevel = 19.0
            controller.setZoom(if (zone == null) 9.0 else 16.0)
            controller.setCenter(zone?.center?.geoPoint() ?: GeoPoint(49.8, 15.5))
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> view.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
    }

    DisposableEffect(map) {
        map.onResume()
        onDispose {
            map.onPause()
            map.onDetach()
        }
    }

    LaunchedEffect(focus, map) {
        if (focus != null) {
            map.controller.setZoom(maxOf(map.zoomLevelDouble, 16.0))
            map.controller.setCenter(focus.geoPoint())
        }
    }

    val attribution = remember(context) { CopyrightOverlay(context) }
    val editor = remember {
        MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(point: GeoPoint): Boolean {
                val select = currentSelect.value ?: return false
                select(MapPoint(point.latitude, point.longitude))
                return true
            }
            override fun longPressHelper(point: GeoPoint): Boolean = false
        })
    }

    AndroidView(
        factory = { map },
        modifier = modifier.fillMaxWidth().height(270.dp).clip(RoundedCornerShape(18.dp))
            .semantics { contentDescription = mapLabel },
        update = {
            map.overlayManager.tilesOverlay.setColorFilter(if (darkTiles) TilesOverlay.INVERT_COLORS else null)
            map.overlays.clear()
            map.overlays.add(editor)
            if (zone != null) {
                val circle = Polygon(map).apply {
                    points = Polygon.pointsAsCircle(zone.center.geoPoint(), zone.radius.toDouble())
                    fillPaint.color = Color.argb(45, 237, 177, 52)
                    outlinePaint.color = Color.rgb(141, 91, 4)
                    outlinePaint.strokeWidth = 4f
                    infoWindow = null
                }
                map.overlays.add(circle)
            }
            players.forEach { player ->
                val location = player.point ?: return@forEach
                val marker = Marker(map).apply {
                    position = location.geoPoint()
                    title = player.nickname.ifBlank { if (player.isHost) hunterLabel else runnerLabel }
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                map.overlays.add(marker)
            }
            map.overlays.add(attribution)
            map.invalidate()
        }
    )
}

@SuppressLint("MissingPermission")
internal suspend fun currentMapPoint(context: android.content.Context): MapPoint? {
    if (!context.hasGameLocationPermission()) return null
    val manager = context.getSystemService(LocationManager::class.java)
    val fine = androidx.core.content.ContextCompat.checkSelfPermission(
        context, android.Manifest.permission.ACCESS_FINE_LOCATION
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull {
        manager.isProviderEnabled(it) && (it != LocationManager.GPS_PROVIDER || fine)
    } ?: return null
    return try {
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(
                manager, provider, signal, androidx.core.content.ContextCompat.getMainExecutor(context)
            ) { location ->
                continuation.resume(location?.let { MapPoint(it.latitude, it.longitude) })
            }
        }
    } catch (_: SecurityException) {
        null
    }
}
