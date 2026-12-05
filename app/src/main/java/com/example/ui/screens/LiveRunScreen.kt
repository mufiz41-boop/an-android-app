package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.TrackingMode
import com.example.service.ActiveTrackingState
import com.example.service.RunTrackingService
import com.example.service.TrackingStateHolder
import com.example.service.TrackingStatus
import com.example.ui.components.ReliveMapLibreView
import com.example.ui.util.defaultRunTitleForHour
import com.example.ui.util.formatDistanceKm
import com.example.ui.util.formatDuration
import com.example.ui.util.formatInteger
import com.example.ui.util.formatPace
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.Calendar
import kotlin.math.roundToInt

@Composable
fun LiveRunScreen(
    trackingState: ActiveTrackingState,
    isSaving: Boolean,
    onSelectTrackingMode: (TrackingMode) -> Unit,
    onSaveRun: (title: String, snapshot: ActiveTrackingState) -> Unit,
    onDiscardRun: (snapshot: ActiveTrackingState) -> Unit,
) {
    val context = LocalContext.current

    fun checkLocationGranted(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    var hasLocationPermission by remember { mutableStateOf(checkLocationGranted()) }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var is3DMap by remember { mutableStateOf(true) }
    var showFinishDialog by remember { mutableStateOf(false) }
    var runTitleInput by remember {
        mutableStateOf(defaultRunTitleForHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)))
    }

    @SuppressLint("MissingPermission")
    fun fetchInitialLocationPreview() {
        if (!checkLocationGranted()) return
        val client = LocationServices.getFusedLocationProviderClient(context)
        client.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                TrackingStateHolder.setPreviewLocation(loc.latitude, loc.longitude)
            } else {
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                    .addOnSuccessListener { freshLoc ->
                        if (freshLoc != null) {
                            TrackingStateHolder.setPreviewLocation(freshLoc.latitude, freshLoc.longitude)
                        }
                    }
            }
        }
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission && trackingState.previewLat == null) {
            fetchInitialLocationPreview()
        }
    }

    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { results ->
            val granted = (results[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
                (results[Manifest.permission.ACCESS_COARSE_LOCATION] == true) ||
                checkLocationGranted()
            hasLocationPermission = granted
            if (granted) {
                permissionDeniedOnce = false
                RunTrackingService.sendCommand(
                    context = context,
                    action = RunTrackingService.ACTION_START,
                    mode = trackingState.trackingMode,
                )
            } else {
                permissionDeniedOnce = true
            }
        },
    )

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // GPS Signal & Power Mode Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GpsFixed,
                        contentDescription = "Status GPS",
                        tint = if (hasLocationPermission) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                    val gpsLabel = when {
                        !hasLocationPermission -> "Izin GPS Belum Aktif"
                        trackingState.currentAccuracyMeters != null ->
                            "Akurasi GPS ±${trackingState.currentAccuracyMeters.roundToInt()} m"
                        trackingState.status == TrackingStatus.RUNNING -> "Mencari Sinyal GPS..."
                        else -> "GPS Siap"
                    }
                    Text(
                        text = gpsLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = is3DMap,
                        onClick = { is3DMap = !is3DMap },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.ViewInAr,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(if (is3DMap) "3D" else "2D") },
                        modifier = Modifier.testTag("live_map_3d_toggle"),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = trackingState.trackingMode.estimatedDrainLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // GPS Mode Selector (Presisi / Seimbang / Hemat Baterai)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TrackingMode.entries.forEach { mode ->
                    val selected = trackingState.trackingMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onSelectTrackingMode(mode)
                            if (trackingState.status != TrackingStatus.IDLE) {
                                RunTrackingService.sendCommand(
                                    context = context,
                                    action = RunTrackingService.ACTION_CHANGE_MODE,
                                    mode = mode,
                                )
                            }
                        },
                        leadingIcon = if (mode == TrackingMode.BATTERY_SAVER) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.BatterySaver,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else null,
                        label = {
                            Text(
                                text = when (mode) {
                                    TrackingMode.HIGH_ACCURACY -> "Presisi"
                                    TrackingMode.BALANCED -> "Seimbang"
                                    TrackingMode.BATTERY_SAVER -> "Hemat Daya"
                                },
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_chip_${mode.name.lowercase()}"),
                    )
                }
            }

            // Live Relive-style Real MapLibre 3D/2D Map
            ReliveMapLibreView(
                routePoints = trackingState.routePoints,
                isLiveMode = true,
                tilt3D = is3DMap,
                previewLat = trackingState.previewLat,
                previewLng = trackingState.previewLng,
                statusBadgeText = if (is3DMap) "GPS LIVE 3D" else "GPS LIVE 2D",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp),
            )

            if (permissionDeniedOnce && !hasLocationPermission) {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Izin lokasi ditolak. Aktifkan lokasi agar rute GPS dapat direkam.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { permissionLauncher.launch(requiredPermissions) }) {
                            Text("Izinkan")
                        }
                    }
                }
            }

            // Primary Telemetry Card (Distance & Duration)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(24.dp),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "JARAK (KM)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatDistanceKm(trackingState.distanceMeters),
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "DURASI",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatDuration(trackingState.elapsedSeconds),
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryCell(
                            label = "PACE (/KM)",
                            value = formatPace(
                                if (trackingState.currentPaceSecPerKm > 0L) trackingState.currentPaceSecPerKm
                                else trackingState.avgPaceSecPerKm
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryCell(
                            label = "LANGKAH",
                            value = formatInteger(trackingState.steps),
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryCell(
                            label = "KALORI",
                            value = "${trackingState.calories}",
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryCell(
                            label = "ELEVASI (+M)",
                            value = "${trackingState.elevationGainMeters.roundToInt()} m",
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryCell(
                            label = "TITIK GPS",
                            value = "${trackingState.routePoints.size}",
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryCell(
                            label = "BATERAI PAKAI",
                            value = "-${trackingState.batteryUsedPercent}%",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Action Controls
            when (trackingState.status) {
                TrackingStatus.IDLE -> {
                    Button(
                        onClick = {
                            if (checkLocationGranted()) {
                                hasLocationPermission = true
                                RunTrackingService.sendCommand(
                                    context = context,
                                    action = RunTrackingService.ACTION_START,
                                    mode = trackingState.trackingMode,
                                )
                            } else {
                                permissionLauncher.launch(requiredPermissions)
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .testTag("start_run_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Mulai Lari",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                TrackingStatus.RUNNING -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                RunTrackingService.sendCommand(
                                    context = context,
                                    action = RunTrackingService.ACTION_PAUSE,
                                )
                            },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("pause_run_button"),
                        ) {
                            Icon(imageVector = Icons.Rounded.Pause, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Jeda", style = MaterialTheme.typography.titleMedium)
                        }
                        Button(
                            onClick = {
                                RunTrackingService.sendCommand(
                                    context = context,
                                    action = RunTrackingService.ACTION_PAUSE,
                                )
                                runTitleInput = defaultRunTitleForHour(
                                    Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                                )
                                showFinishDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("stop_run_button"),
                        ) {
                            Icon(imageVector = Icons.Rounded.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Selesai", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                TrackingStatus.PAUSED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = {
                                RunTrackingService.sendCommand(
                                    context = context,
                                    action = RunTrackingService.ACTION_RESUME,
                                )
                            },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("resume_run_button"),
                        ) {
                            Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Lanjutkan", style = MaterialTheme.typography.titleMedium)
                        }
                        Button(
                            onClick = {
                                runTitleInput = defaultRunTitleForHour(
                                    Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                                )
                                showFinishDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("finish_paused_run_button"),
                        ) {
                            Icon(imageVector = Icons.Rounded.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Simpan", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }

    if (showFinishDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSaving) showFinishDialog = false },
            title = { Text("Simpan Sesi Lari?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "${formatDistanceKm(trackingState.distanceMeters)} km • ${formatDuration(trackingState.elapsedSeconds)} • ${formatInteger(trackingState.steps)} langkah",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = runTitleInput,
                        onValueChange = { if (it.length <= 80) runTitleInput = it },
                        label = { Text("Nama Rute Lari") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("run_title_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSaving,
                    onClick = {
                        RunTrackingService.sendCommand(context, RunTrackingService.ACTION_STOP)
                        showFinishDialog = false
                        onSaveRun(runTitleInput, trackingState)
                    },
                    modifier = Modifier.testTag("confirm_save_run_button"),
                ) {
                    Text(if (isSaving) "Menyimpan..." else "Simpan Rute")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = !isSaving,
                        onClick = {
                            RunTrackingService.sendCommand(context, RunTrackingService.ACTION_STOP)
                            showFinishDialog = false
                            onDiscardRun(trackingState)
                        },
                        modifier = Modifier.testTag("discard_run_button"),
                    ) {
                        Text("Buang", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(
                        enabled = !isSaving,
                        onClick = { showFinishDialog = false },
                    ) {
                        Text("Batal")
                    }
                }
            },
        )
    }
}

@Composable
private fun TelemetryCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
