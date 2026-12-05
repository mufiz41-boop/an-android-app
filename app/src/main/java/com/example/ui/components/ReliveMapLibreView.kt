package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.MotionEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.RoutePoint
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val STYLE_OPENFREEMAP_LIBERTY = "https://tiles.openfreemap.org/styles/liberty"
internal const val STEPSIX_SATELLITE_STYLE_JSON = """
{
  "version": 8,
  "name": "StepSix Satellite Relief",
  "sources": {
    "esri-satellite": {
      "type": "raster",
      "tiles": [
        "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"
      ],
      "tileSize": 256,
      "maxzoom": 19
    },
    "esri-roads": {
      "type": "raster",
      "tiles": [
        "https://services.arcgisonline.com/ArcGIS/rest/services/Reference/World_Transportation/MapServer/tile/{z}/{y}/{x}"
      ],
      "tileSize": 256,
      "maxzoom": 19
    },
    "esri-places": {
      "type": "raster",
      "tiles": [
        "https://services.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}"
      ],
      "tileSize": 256,
      "maxzoom": 19
    }
  },
  "layers": [
    {
      "id": "esri-satellite-layer",
      "type": "raster",
      "source": "esri-satellite"
    },
    {
      "id": "esri-roads-layer",
      "type": "raster",
      "source": "esri-roads",
      "paint": {
        "raster-opacity": 0.72
      }
    },
    {
      "id": "esri-places-layer",
      "type": "raster",
      "source": "esri-places",
      "paint": {
        "raster-opacity": 0.92
      }
    }
  ]
}
"""

private const val SRC_GHOST_ROUTE = "stepsix-ghost-route-src"
private const val SRC_ACTIVE_ROUTE = "stepsix-active-route-src"
private const val SRC_START_MARKER = "stepsix-start-marker-src"
private const val SRC_HEAD_MARKER = "stepsix-head-marker-src"

private const val LYR_GHOST_ROUTE = "stepsix-ghost-route-lyr"
private const val LYR_ACTIVE_GLOW = "stepsix-active-glow-lyr"
private const val LYR_ACTIVE_CASING = "stepsix-active-casing-lyr"
private const val LYR_ACTIVE_LINE = "stepsix-active-line-lyr"
private const val LYR_START_MARKER = "stepsix-start-marker-lyr"
private const val LYR_HEAD_HALO = "stepsix-head-halo-lyr"
private const val LYR_HEAD_MARKER = "stepsix-head-marker-lyr"

data class InterpolatedRouteFrame(
    val trailPoints: List<Point>,
    val headLat: Double,
    val headLng: Double,
    val bearing: Double?,
    val altitude: Double,
    val speedMps: Double,
    val elapsedSec: Long,
)

fun interpolateRouteFrame(
    routePoints: List<RoutePoint>,
    progress: Float,
): InterpolatedRouteFrame? {
    if (routePoints.isEmpty()) return null
    if (routePoints.size == 1) {
        val p = routePoints[0]
        return InterpolatedRouteFrame(
            trailPoints = listOf(Point.fromLngLat(p.lng, p.lat)),
            headLat = p.lat,
            headLng = p.lng,
            bearing = null,
            altitude = p.altitude,
            speedMps = p.speedMps,
            elapsedSec = p.elapsedSec,
        )
    }

    val clamped = progress.coerceIn(0f, 1f)
    val exactIndex = clamped * (routePoints.size - 1)
    val idx = exactIndex.toInt().coerceIn(0, routePoints.lastIndex - 1)
    val frac = (exactIndex - idx).toDouble()

    val p0 = routePoints[idx]
    val p1 = routePoints[idx + 1]
    val headLat = p0.lat + (p1.lat - p0.lat) * frac
    val headLng = p0.lng + (p1.lng - p0.lng) * frac
    val alt = p0.altitude + (p1.altitude - p0.altitude) * frac
    val speed = p0.speedMps + (p1.speedMps - p0.speedMps) * frac
    val elapsed = (p0.elapsedSec + (p1.elapsedSec - p0.elapsedSec) * frac).toLong()

    // Look ahead for the next distinct coordinate so camera heading stays smooth
    var bearing: Double? = null
    for (offset in 1..4) {
        val candidateIdx = (idx + offset).coerceAtMost(routePoints.lastIndex)
        val candidate = routePoints[candidateIdx]
        if (kotlin.math.abs(candidate.lat - headLat) > 1e-6 || kotlin.math.abs(candidate.lng - headLng) > 1e-6) {
            bearing = computeGeoBearing(headLat, headLng, candidate.lat, candidate.lng)
            break
        }
    }
    if (bearing == null && idx > 0) {
        val prev = routePoints[idx - 1]
        if (kotlin.math.abs(headLat - prev.lat) > 1e-6 || kotlin.math.abs(headLng - prev.lng) > 1e-6) {
            bearing = computeGeoBearing(prev.lat, prev.lng, headLat, headLng)
        }
    }

    val trail = ArrayList<Point>(idx + 2)
    for (i in 0..idx) {
        trail.add(Point.fromLngLat(routePoints[i].lng, routePoints[i].lat))
    }
    trail.add(Point.fromLngLat(headLng, headLat))

    return InterpolatedRouteFrame(
        trailPoints = trail,
        headLat = headLat,
        headLng = headLng,
        bearing = bearing,
        altitude = alt,
        speedMps = speed,
        elapsedSec = elapsed,
    )
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun ReliveMapLibreView(
    routePoints: List<RoutePoint>,
    modifier: Modifier = Modifier,
    replayProgress: Float = 1f,
    isPlaying: Boolean = false,
    isLiveMode: Boolean = false,
    tilt3D: Boolean = true,
    previewLat: Double? = null,
    previewLng: Double? = null,
    statusBadgeText: String? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember(context) {
        MapLibre.getInstance(context.applicationContext)
        true
    }

    val mapView = remember(context) {
        val options = MapLibreMapOptions.createFromAttributes(context).apply {
            textureMode(true)
        }
        MapView(context, options).apply {
            onCreate(null)
            setOnTouchListener { view, event ->
                if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                }
                false
            }
        }
    }

    var mapInstance by remember(mapView) { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember(mapView) { mutableStateOf<Style?>(null) }
    var isMapDestroyed by remember(mapView) { mutableStateOf(false) }
    var mapLoadFailed by remember(mapView) { mutableStateOf(false) }
    var useSatellite by remember { mutableStateOf(true) }
    var followUser by remember { mutableStateOf(true) }
    var smoothedBearing by remember { mutableStateOf(0.0) }
    val currentIsPlaying by rememberUpdatedState(isPlaying)

    DisposableEffect(lifecycleOwner, mapView) {
        val failListener = MapView.OnDidFailLoadingMapListener {
            if (!isMapDestroyed) {
                mapLoadFailed = true
            }
        }
        mapView.addOnDidFailLoadingMapListener(failListener)

        val observer = LifecycleEventObserver { _, event ->
            if (isMapDestroyed || mapView.isDestroyed) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    mapInstance?.cancelTransitions()
                    mapView.onPause()
                }
                Lifecycle.Event.ON_STOP -> {
                    mapInstance?.cancelTransitions()
                    mapView.onStop()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            isMapDestroyed = true
            try {
                mapInstance?.cancelTransitions()
            } catch (_: Throwable) {
            }
            mapInstance = null
            loadedStyle = null
            mapView.removeOnDidFailLoadingMapListener(failListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (!mapView.isDestroyed) {
                try {
                    mapView.onPause()
                    mapView.onStop()
                } catch (_: Throwable) {
                }
                try {
                    mapView.onDestroy()
                } catch (_: Throwable) {
                }
            }
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            if (isMapDestroyed || mapView.isDestroyed) return@getMapAsync
            mapInstance = map
            map.uiSettings.isCompassEnabled = false
            map.uiSettings.isLogoEnabled = false
            map.uiSettings.isAttributionEnabled = false

            map.addOnCameraMoveStartedListener { reason ->
                if (!isMapDestroyed && reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && !currentIsPlaying) {
                    followUser = false
                }
            }
        }
    }

    LaunchedEffect(mapInstance, useSatellite, isMapDestroyed) {
        if (isMapDestroyed || mapView.isDestroyed) return@LaunchedEffect
        val map = mapInstance ?: return@LaunchedEffect
        loadedStyle = null
        val styleBuilder = if (useSatellite) {
            Style.Builder().fromJson(STEPSIX_SATELLITE_STYLE_JSON)
        } else {
            Style.Builder().fromUri(STYLE_OPENFREEMAP_LIBERTY)
        }
        map.setStyle(styleBuilder) { style ->
            if (isMapDestroyed || mapView.isDestroyed) return@setStyle
            mapLoadFailed = false
            ensureRouteSourcesAndLayers(style)
            loadedStyle = style
        }
    }

    // Update route GeoJSON sources and 3D/2D camera whenever routePoints, replayProgress, tilt3D, or preview coords change
    LaunchedEffect(
        loadedStyle,
        mapInstance,
        isMapDestroyed,
        routePoints,
        replayProgress,
        isPlaying,
        isLiveMode,
        tilt3D,
        previewLat,
        previewLng,
        followUser,
    ) {
        if (isMapDestroyed || mapView.isDestroyed) return@LaunchedEffect
        val style = loadedStyle ?: return@LaunchedEffect
        val map = mapInstance ?: return@LaunchedEffect

        // 1. Update Ghost Route (full route in replay mode)
        val ghostPoints = routePoints.map { Point.fromLngLat(it.lng, it.lat) }
        val ghostCollection = if (!isLiveMode && ghostPoints.size >= 2) {
            FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(ghostPoints)))
        } else {
            FeatureCollection.fromFeatures(emptyArray())
        }
        style.getSourceAs<GeoJsonSource>(SRC_GHOST_ROUTE)?.setGeoJson(ghostCollection)

        // 2. Interpolated active route + runner beacon
        val frame = interpolateRouteFrame(routePoints, if (isLiveMode) 1f else replayProgress)
        if (frame != null) {
            val activeCollection = if (frame.trailPoints.size >= 2) {
                FeatureCollection.fromFeature(
                    Feature.fromGeometry(LineString.fromLngLats(frame.trailPoints))
                )
            } else {
                FeatureCollection.fromFeatures(emptyArray())
            }
            style.getSourceAs<GeoJsonSource>(SRC_ACTIVE_ROUTE)?.setGeoJson(activeCollection)

            val first = routePoints.first()
            style.getSourceAs<GeoJsonSource>(SRC_START_MARKER)?.setGeoJson(
                FeatureCollection.fromFeature(
                    Feature.fromGeometry(Point.fromLngLat(first.lng, first.lat))
                )
            )

            style.getSourceAs<GeoJsonSource>(SRC_HEAD_MARKER)?.setGeoJson(
                FeatureCollection.fromFeature(
                    Feature.fromGeometry(Point.fromLngLat(frame.headLng, frame.headLat))
                )
            )

            // Smooth bearing delta across 0/360 wraparound when a valid heading exists
            if (frame.bearing != null) {
                smoothedBearing = lerpAngleDegrees(smoothedBearing, frame.bearing, 0.18)
            }

            if (isPlaying || (followUser && tilt3D) || (isLiveMode && followUser)) {
                val targetTilt = if (tilt3D) 55.0 else 0.0
                val targetBearing = if (tilt3D && routePoints.size >= 2) smoothedBearing else 0.0
                val cam = CameraPosition.Builder()
                    .target(LatLng(frame.headLat, frame.headLng))
                    .zoom(if (tilt3D) 16.6 else 15.5)
                    .tilt(targetTilt)
                    .bearing(targetBearing)
                    .build()

                if (isPlaying) {
                    map.moveCamera(CameraUpdateFactory.newCameraPosition(cam))
                } else {
                    map.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 500)
                }
            } else if (!isLiveMode && !tilt3D && followUser && routePoints.size >= 2) {
                val boundsBuilder = LatLngBounds.Builder()
                routePoints.forEach { boundsBuilder.include(LatLng(it.lat, it.lng)) }
                val bounds = boundsBuilder.build()
                if (bounds.latitudeSpan > 1e-5 || bounds.longitudeSpan > 1e-5) {
                    val camReset = CameraPosition.Builder()
                        .tilt(0.0)
                        .bearing(0.0)
                        .build()
                    map.moveCamera(CameraUpdateFactory.newCameraPosition(camReset))
                    map.animateCamera(
                        CameraUpdateFactory.newLatLngBounds(bounds, 96),
                        500,
                    )
                } else {
                    val cam = CameraPosition.Builder()
                        .target(LatLng(frame.headLat, frame.headLng))
                        .zoom(16.0)
                        .tilt(0.0)
                        .bearing(0.0)
                        .build()
                    map.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 500)
                }
            }
        } else {
            style.getSourceAs<GeoJsonSource>(SRC_ACTIVE_ROUTE)
                ?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            style.getSourceAs<GeoJsonSource>(SRC_START_MARKER)
                ?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))

            val targetLat = previewLat ?: -6.1754
            val targetLng = previewLng ?: 106.8272
            val hasPreview = previewLat != null && previewLng != null

            if (hasPreview) {
                style.getSourceAs<GeoJsonSource>(SRC_HEAD_MARKER)?.setGeoJson(
                    FeatureCollection.fromFeature(
                        Feature.fromGeometry(Point.fromLngLat(targetLng, targetLat))
                    )
                )
            } else {
                style.getSourceAs<GeoJsonSource>(SRC_HEAD_MARKER)
                    ?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            }

            if (followUser) {
                val cam = CameraPosition.Builder()
                    .target(LatLng(targetLat, targetLng))
                    .zoom(if (hasPreview) 16.0 else 13.0)
                    .tilt(if (tilt3D && hasPreview) 48.0 else 0.0)
                    .bearing(0.0)
                    .build()
                map.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 500)
            }
        }
    }

    Box(
        modifier = modifier.clip(RoundedCornerShape(24.dp)),
    ) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
        )

        if (mapLoadFailed && loadedStyle == null) {
            ReliveRouteCanvas(
                routePoints = routePoints,
                replayProgress = replayProgress,
                isLiveMode = isLiveMode,
                tilt3D = tilt3D,
                emptyTitle = "Peta Offline",
                emptySubtitle = "Koneksi internet dibutuhkan untuk memuat peta jalan 3D.",
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Top-left Mode / Relive Badge
        Surface(
            color = Color(0xCC0B1115),
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Explore,
                    contentDescription = "Peta 3D StepSix",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = statusBadgeText ?: if (tilt3D) "3D RELIVE MAP" else "2D PETA",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Top-right Controls: Map Style Toggle (Satelit / Kota 3D) + Re-center
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
        ) {
            Surface(
                onClick = { useSatellite = !useSatellite },
                color = Color(0xCC0B1115),
                shape = CircleShape,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = "Ganti gaya peta",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (useSatellite) "Satelit" else "Kota 3D",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (!followUser) {
                Surface(
                    color = Color(0xCC0B1115),
                    shape = CircleShape,
                ) {
                    IconButton(
                        onClick = { followUser = true },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = "Pusatkan kembali ke rute",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        if (isLiveMode && routePoints.isEmpty() && previewLat == null) {
            Surface(
                color = Color(0xCC0B1115),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GpsFixed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Menunggu kunci posisi GPS Anda...",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

private fun ensureRouteSourcesAndLayers(style: Style) {
    if (style.getSource(SRC_GHOST_ROUTE) == null) {
        style.addSource(GeoJsonSource(SRC_GHOST_ROUTE))
    }
    if (style.getSource(SRC_ACTIVE_ROUTE) == null) {
        style.addSource(GeoJsonSource(SRC_ACTIVE_ROUTE))
    }
    if (style.getSource(SRC_START_MARKER) == null) {
        style.addSource(GeoJsonSource(SRC_START_MARKER))
    }
    if (style.getSource(SRC_HEAD_MARKER) == null) {
        style.addSource(GeoJsonSource(SRC_HEAD_MARKER))
    }

    if (style.getLayer(LYR_GHOST_ROUTE) == null) {
        style.addLayer(
            LineLayer(LYR_GHOST_ROUTE, SRC_GHOST_ROUTE).apply {
                setProperties(
                    lineColor(AndroidColor.parseColor("#E2E8F0")),
                    lineOpacity(0.55f),
                    lineWidth(3.5f),
                    lineDasharray(arrayOf(2f, 2f)),
                    lineCap(Property.LINE_CAP_ROUND),
                    lineJoin(Property.LINE_JOIN_ROUND),
                )
            }
        )
    }

    if (style.getLayer(LYR_ACTIVE_GLOW) == null) {
        style.addLayer(
            LineLayer(LYR_ACTIVE_GLOW, SRC_ACTIVE_ROUTE).apply {
                setProperties(
                    lineColor(AndroidColor.parseColor("#00E5A3")),
                    lineOpacity(0.38f),
                    lineWidth(14f),
                    lineCap(Property.LINE_CAP_ROUND),
                    lineJoin(Property.LINE_JOIN_ROUND),
                )
            }
        )
    }

    if (style.getLayer(LYR_ACTIVE_CASING) == null) {
        style.addLayer(
            LineLayer(LYR_ACTIVE_CASING, SRC_ACTIVE_ROUTE).apply {
                setProperties(
                    lineColor(AndroidColor.parseColor("#071C17")),
                    lineWidth(8.5f),
                    lineCap(Property.LINE_CAP_ROUND),
                    lineJoin(Property.LINE_JOIN_ROUND),
                )
            }
        )
    }

    if (style.getLayer(LYR_ACTIVE_LINE) == null) {
        style.addLayer(
            LineLayer(LYR_ACTIVE_LINE, SRC_ACTIVE_ROUTE).apply {
                setProperties(
                    lineColor(AndroidColor.parseColor("#00E5A3")),
                    lineWidth(5.0f),
                    lineCap(Property.LINE_CAP_ROUND),
                    lineJoin(Property.LINE_JOIN_ROUND),
                )
            }
        )
    }

    if (style.getLayer(LYR_START_MARKER) == null) {
        style.addLayer(
            CircleLayer(LYR_START_MARKER, SRC_START_MARKER).apply {
                setProperties(
                    circleColor(AndroidColor.parseColor("#00E5A3")),
                    circleRadius(7f),
                    circleStrokeWidth(2.5f),
                    circleStrokeColor(AndroidColor.WHITE),
                )
            }
        )
    }

    if (style.getLayer(LYR_HEAD_HALO) == null) {
        style.addLayer(
            CircleLayer(LYR_HEAD_HALO, SRC_HEAD_MARKER).apply {
                setProperties(
                    circleColor(AndroidColor.parseColor("#FF6B4A")),
                    circleOpacity(0.28f),
                    circleRadius(16f),
                )
            }
        )
    }

    if (style.getLayer(LYR_HEAD_MARKER) == null) {
        style.addLayer(
            CircleLayer(LYR_HEAD_MARKER, SRC_HEAD_MARKER).apply {
                setProperties(
                    circleColor(AndroidColor.parseColor("#FF6B4A")),
                    circleRadius(8f),
                    circleStrokeWidth(3f),
                    circleStrokeColor(AndroidColor.WHITE),
                )
            }
        )
    }
}

private fun computeGeoBearing(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    if (lat1 == lat2 && lng1 == lng2) return 0.0
    val phi1 = Math.toRadians(lat1)
    val phi2 = Math.toRadians(lat2)
    val dLambda = Math.toRadians(lng2 - lng1)
    val y = sin(dLambda) * cos(phi2)
    val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
    val deg = Math.toDegrees(atan2(y, x))
    return (deg + 360.0) % 360.0
}

private fun lerpAngleDegrees(current: Double, target: Double, factor: Double): Double {
    var diff = (target - current) % 360.0
    if (diff < -180.0) diff += 360.0
    if (diff > 180.0) diff -= 360.0
    return (current + diff * factor + 360.0) % 360.0
}
