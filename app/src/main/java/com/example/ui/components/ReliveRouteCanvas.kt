package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.RoutePoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Relive-inspired interactive GPS route canvas with topographic contour lines,
 * pace-colored trail segments, optional 3D perspective tilt, and live/replay beacon.
 */
@Composable
fun ReliveRouteCanvas(
    routePoints: List<RoutePoint>,
    modifier: Modifier = Modifier,
    replayProgress: Float = 1f,
    isLiveMode: Boolean = false,
    tilt3D: Boolean = false,
    emptyTitle: String = "Menunggu Titik GPS",
    emptySubtitle: String = "Mulai bergerak di area terbuka untuk melihat jejak rute langsung.",
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val surfaceColor = MaterialTheme.colorScheme.surfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    val contourColor = primaryColor.copy(alpha = 0.08f)

    val pulseTransition = rememberInfiniteTransition(label = "gps_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 2.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_scale",
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_alpha",
    )

    val bounds = remember(routePoints) {
        if (routePoints.isEmpty()) null else computeBounds(routePoints)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A1419),
                        Color(0xFF102128),
                        surfaceColor.copy(alpha = 0.9f),
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Topographic coordinate grid
            val cols = 8
            val rows = 6
            for (i in 1 until cols) {
                val x = (w / cols) * i
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1f,
                )
            }
            for (j in 1 until rows) {
                val y = (h / rows) * j
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f,
                )
            }

            // Aesthetic topographic contour waves
            for (ring in 1..4) {
                val contourPath = Path()
                val baseY = h * (0.18f * ring)
                contourPath.moveTo(0f, baseY)
                var x = 0f
                while (x <= w) {
                    val wave = sin((x / w) * 2.0 * PI + ring * 0.9).toFloat() * (14f + ring * 4f)
                    contourPath.lineTo(x, baseY + wave)
                    x += 24f
                }
                drawPath(
                    path = contourPath,
                    color = contourColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            if (routePoints.isNotEmpty() && bounds != null) {
                val padX = w * 0.14f
                val padY = h * 0.16f
                val usableW = (w - padX * 2f).coerceAtLeast(1f)
                val usableH = (h - padY * 2f).coerceAtLeast(1f)

                val latSpan = max(bounds.maxLat - bounds.minLat, 0.00045)
                val lngSpan = max(bounds.maxLng - bounds.minLng, 0.00045)

                fun project(pt: RoutePoint): Offset {
                    val nx = ((pt.lng - bounds.minLng) / lngSpan).toFloat()
                    val ny = 1f - ((pt.lat - bounds.minLat) / latSpan).toFloat()
                    if (!tilt3D) {
                        return Offset(padX + nx * usableW, padY + ny * usableH)
                    }
                    // Subtle Relive-style 3D perspective foreshortening (top narrower, bottom wider)
                    val perspectiveScale = 0.72f + 0.28f * ny
                    val centeredX = (nx - 0.5f) * perspectiveScale + 0.5f
                    val compressedY = ny * 0.86f + 0.07f
                    return Offset(padX + centeredX * usableW, padY + compressedY * usableH)
                }

                val projected = routePoints.map(::project)

                // Full route subtle ghost preview in Replay mode
                if (!isLiveMode && projected.size >= 2) {
                    val ghostPath = Path().apply {
                        moveTo(projected.first().x, projected.first().y)
                        for (i in 1 until projected.size) {
                            lineTo(projected[i].x, projected[i].y)
                        }
                    }
                    drawPath(
                        path = ghostPath,
                        color = Color.White.copy(alpha = 0.14f),
                        style = Stroke(
                            width = 5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f),
                        ),
                    )
                }

                val clampedProgress = replayProgress.coerceIn(0f, 1f)
                val visibleCount = if (projected.size <= 1) {
                    projected.size
                } else {
                    (1 + ((projected.size - 1) * clampedProgress).toInt()).coerceIn(1, projected.size)
                }

                // Draw glowing shadow + pace-colored segments up to visibleCount
                if (visibleCount >= 2) {
                    val glowPath = Path().apply {
                        moveTo(projected[0].x, projected[0].y)
                        for (i in 1 until visibleCount) {
                            lineTo(projected[i].x, projected[i].y)
                        }
                    }
                    drawPath(
                        path = glowPath,
                        color = primaryColor.copy(alpha = 0.25f),
                        style = Stroke(
                            width = 14.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    for (i in 1 until visibleCount) {
                        val speed = routePoints[i].speedMps
                        val segColor = when {
                            speed >= 3.2 -> primaryColor
                            speed >= 2.0 -> tertiaryColor
                            else -> secondaryColor
                        }
                        drawLine(
                            color = segColor,
                            start = projected[i - 1],
                            end = projected[i],
                            strokeWidth = 5.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Start waypoint marker
                val startPt = projected.first()
                drawCircle(
                    color = Color.White,
                    radius = 7.dp.toPx(),
                    center = startPt,
                )
                drawCircle(
                    color = primaryColor,
                    radius = 4.5.dp.toPx(),
                    center = startPt,
                )

                // Active / Replay head marker
                val headPt = projected[(visibleCount - 1).coerceAtLeast(0)]
                drawCircle(
                    color = secondaryColor.copy(alpha = pulseAlpha),
                    radius = 10.dp.toPx() * pulseScale,
                    center = headPt,
                )
                drawCircle(
                    color = Color.White,
                    radius = 8.5.dp.toPx(),
                    center = headPt,
                )
                drawCircle(
                    color = secondaryColor,
                    radius = 5.5.dp.toPx(),
                    center = headPt,
                )
            }
        }

        // Top-left Compass badge
        Surface(
            color = Color.Black.copy(alpha = 0.45f),
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Explore,
                    contentDescription = "Kompas Peta Rute",
                    tint = primaryColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (tilt3D) "3D RELIVE" else "GPS LIVE",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (routePoints.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GpsFixed,
                    contentDescription = null,
                    tint = primaryColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(34.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = emptyTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = emptySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }
    }
}

/**
 * Compact route thumbnail for Run History cards.
 */
@Composable
fun MiniRouteThumbnail(
    routePoints: List<RoutePoint>,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0E1B22)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            if (routePoints.size < 2) {
                drawCircle(
                    color = primaryColor.copy(alpha = 0.5f),
                    radius = 5.dp.toPx(),
                    center = center,
                )
                return@Canvas
            }
            val bounds = computeBounds(routePoints)
            val latSpan = max(bounds.maxLat - bounds.minLat, 0.0003)
            val lngSpan = max(bounds.maxLng - bounds.minLng, 0.0003)

            val path = Path()
            routePoints.forEachIndexed { idx, pt ->
                val x = ((pt.lng - bounds.minLng) / lngSpan).toFloat() * size.width
                val y = (1f - ((pt.lat - bounds.minLat) / latSpan).toFloat()) * size.height
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }

            drawPath(
                path = path,
                color = primaryColor,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val first = routePoints.first()
            val last = routePoints.last()
            val sx = ((first.lng - bounds.minLng) / lngSpan).toFloat() * size.width
            val sy = (1f - ((first.lat - bounds.minLat) / latSpan).toFloat()) * size.height
            val ex = ((last.lng - bounds.minLng) / lngSpan).toFloat() * size.width
            val ey = (1f - ((last.lat - bounds.minLat) / latSpan).toFloat()) * size.height
            drawCircle(color = Color.White, radius = 3.dp.toPx(), center = Offset(sx, sy))
            drawCircle(color = secondaryColor, radius = 3.dp.toPx(), center = Offset(ex, ey))
        }
    }
}

private data class GeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLng: Double,
    val maxLng: Double,
)

private fun computeBounds(points: List<RoutePoint>): GeoBounds {
    var minLat = Double.MAX_VALUE
    var maxLat = -Double.MAX_VALUE
    var minLng = Double.MAX_VALUE
    var maxLng = -Double.MAX_VALUE
    for (p in points) {
        if (p.lat < minLat) minLat = p.lat
        if (p.lat > maxLat) maxLat = p.lat
        if (p.lng < minLng) minLng = p.lng
        if (p.lng > maxLng) maxLng = p.lng
    }
    // Aspect-correct longitude span near equator/mid-latitudes
    val midLat = (minLat + maxLat) / 2.0
    val cosLat = cos(Math.toRadians(midLat)).coerceAtLeast(0.25)
    val lngHalf = ((maxLng - minLng) / 2.0) * cosLat
    val latHalf = (maxLat - minLat) / 2.0
    val halfSpan = max(latHalf, lngHalf).coerceAtLeast(0.00025)
    val midLng = (minLng + maxLng) / 2.0
    return GeoBounds(
        minLat = midLat - halfSpan,
        maxLat = midLat + halfSpan,
        minLng = midLng - halfSpan / cosLat,
        maxLng = midLng + halfSpan / cosLat,
    )
}
