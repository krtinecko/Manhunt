package com.example.manhunt

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.provider.Settings
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.location.LocationManagerCompat
import androidx.core.view.doOnLayout
import java.io.File
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline

private fun MapPoint.geoPoint() = GeoPoint(latitude, longitude)

@Composable
internal fun RoundMap(
    zone: List<MapPoint>,
    players: List<RoundPlayer>,
    onSelect: ((MapPoint) -> Unit)?,
    modifier: Modifier = Modifier,
    centerInitially: Boolean = false,
    preview: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mapLabel = stringResource(R.string.round_map)
    val locateLabel = stringResource(R.string.focus_map)
    val currentSelect = rememberUpdatedState(onSelect)
    val zoneIsEmpty = rememberUpdatedState(zone.isEmpty())
    var currentFix by remember { mutableStateOf<Location?>(null) }
    var recenter by remember { mutableIntStateOf(0) }
    var locating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val manager = remember(context) { context.getSystemService(android.location.LocationManager::class.java) }
    val map = remember(context, preview) {
        Configuration.getInstance().apply {
            userAgentValue = "Manhunt Android (https://github.com/krtinecko/Manhunt)"
            osmdroidBasePath = File(context.cacheDir, "osm")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
            tileDownloadThreads = 2
        }
        object : MapView(context) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean =
                !preview && super.dispatchTouchEvent(event)
        }.apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 4.0
            maxZoomLevel = 19.0
            controller.setZoom(if (zone.isEmpty()) 9.0 else 16.0)
            controller.setCenter(zone.firstOrNull()?.geoPoint() ?: GeoPoint(49.8, 15.5))
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> view.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
    }

    fun locate() {
        if (locating) return
        scope.launch {
            locating = true
            error = null
            try {
                val fix = context.requestLocation(15_000, 3_000f) ?: context.recentLocation(90_000, 3_000f)
                if (fix == null) error = R.string.map_location_unavailable
                else {
                    currentFix = fix
                    recenter++
                }
            } finally {
                locating = false
            }
        }
    }

    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (LocationManagerCompat.isLocationEnabled(manager) && context.hasGameLocationPermission()) locate()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!context.hasGameLocationPermission()) {
            error = R.string.map_location_permission
        } else if (LocationManagerCompat.isLocationEnabled(manager)) {
            locate()
        } else {
            settings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
    }

    DisposableEffect(map) {
        map.onResume()
        if (zone.size >= 3) map.doOnLayout {
            if (map.width > 64 && map.height > 64) {
                map.zoomToBoundingBox(BoundingBox.fromGeoPoints(zone.map(MapPoint::geoPoint)), false, 32)
            }
        }
        onDispose {
            map.onPause()
            map.onDetach()
        }
    }

    LaunchedEffect(centerInitially) {
        if (centerInitially && context.hasGameLocationPermission()) {
            val fix = context.requestLocation(6_000, 3_000f)
            if (fix != null && zoneIsEmpty.value && recenter == 0) {
                currentFix = fix
                recenter++
            }
        }
    }

    LaunchedEffect(recenter, map) {
        currentFix?.let { fix ->
            val zoom = if (fix.accuracy <= 120f) 17.0 else 14.0
            map.controller.setZoom(zoom)
            map.controller.setCenter(GeoPoint(fix.latitude, fix.longitude))
        }
    }

    val attribution = remember(context) {
        CopyrightOverlay(context).apply { setTextColor(Color.BLACK) }
    }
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

    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).semantics { contentDescription = mapLabel }) {
        AndroidView(
            factory = { map },
            modifier = Modifier.matchParentSize(),
            update = {
                map.overlays.clear()
                map.overlays.add(editor)
                if (zone.size >= 3) {
                    map.overlays.add(Polygon(map).apply {
                        points = zone.map(MapPoint::geoPoint)
                        fillPaint.color = Color.argb(48, 34, 118, 236)
                        outlinePaint.color = Color.rgb(27, 98, 202)
                        outlinePaint.strokeWidth = 5f
                        infoWindow = null
                        setOnClickListener { _, _, _ -> false }
                    })
                } else if (zone.size == 2) {
                    map.overlays.add(Polyline(map).apply {
                        setPoints(zone.map(MapPoint::geoPoint))
                        outlinePaint.color = Color.rgb(27, 98, 202)
                        outlinePaint.strokeWidth = 5f
                        infoWindow = null
                        setOnClickListener { _, _, _ -> false }
                    })
                }
                val density = context.resources.displayMetrics.density
                if (onSelect != null) {
                    zone.forEach { point -> map.overlays.add(map.dot(point.geoPoint(), 15f * density)) }
                }
                players.forEach { player ->
                    val location = player.point ?: return@forEach
                    map.overlays.add(map.dot(location.geoPoint(), 18f * density, player.nickname))
                }
                currentFix?.let { fix ->
                    val location = GeoPoint(fix.latitude, fix.longitude)
                    if (fix.accuracy > 0) map.overlays.add(Polygon(map).apply {
                        points = Polygon.pointsAsCircle(location, fix.accuracy.toDouble())
                        fillPaint.color = Color.argb(35, 38, 127, 239)
                        outlinePaint.color = Color.TRANSPARENT
                        setOnClickListener { _, _, _ -> false }
                    })
                    map.overlays.add(map.dot(location, 21f * density))
                }
                map.overlays.add(attribution)
                map.invalidate()
            }
        )
        if (!preview) FilledTonalIconButton(
            onClick = {
                if (!context.hasGameLocationPermission()) {
                    if (error == R.string.map_location_permission) settings.launch(applicationSettings(context))
                    else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                } else if (!LocationManagerCompat.isLocationEnabled(manager)) {
                    settings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } else locate()
            },
            enabled = !locating,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 26.dp)
                .size(48.dp).semantics { contentDescription = locateLabel }
        ) {
            val ink = MaterialTheme.colorScheme.onSecondaryContainer
            if (locating) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            else Canvas(Modifier.size(24.dp)) {
                drawCircle(ink, radius = size.minDimension * .34f, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                drawCircle(ink, radius = size.minDimension * .13f)
                listOf(
                    androidx.compose.ui.geometry.Offset(center.x, 0f),
                    androidx.compose.ui.geometry.Offset(center.x, size.height),
                    androidx.compose.ui.geometry.Offset(0f, center.y),
                    androidx.compose.ui.geometry.Offset(size.width, center.y)
                ).forEach { end -> drawLine(ink, center + (end - center) * .68f, end, 2.dp.toPx()) }
            }
        }
        error?.let { message ->
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).padding(10.dp),
                shape = RoundedCornerShape(10.dp)
            ) { Text(stringResource(message), modifier = Modifier.padding(10.dp)) }
        }
    }
}

private fun MapView.dot(point: GeoPoint, size: Float, label: String? = null): Marker =
    Marker(this).apply {
        position = point
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        icon = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.rgb(38, 127, 239))
            setStroke((size * .14f).toInt().coerceAtLeast(1), Color.WHITE)
            setSize(size.toInt(), size.toInt())
        }
        if (label != null) title = label
        else setOnMarkerClickListener { _, _ -> false }
    }
