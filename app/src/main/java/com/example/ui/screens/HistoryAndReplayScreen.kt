package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.RunSession
import com.example.data.model.TrackingMode
import com.example.data.model.UiState
import com.example.media.ReliveStoryVideoExporter
import com.example.ui.components.ReliveMapLibreView
import com.example.ui.components.interpolateRouteFrame
import com.example.ui.util.formatDistanceKm
import com.example.ui.util.formatDuration
import com.example.ui.util.formatInteger
import com.example.ui.util.formatPace
import com.example.ui.util.formatTimestampDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun RunHistoryScreen(
    runsState: UiState<List<RunSession>>,
    onOpenRunDetail: (RunSession) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (runsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = runsState.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            is UiState.Success -> {
                val runs = runsState.data
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Column {
                            Text(
                                text = "Riwayat & Replay Rute",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "${runs.size} sesi lari tersimpan di perangkat",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (runs.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DirectionsRun,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(44.dp),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Belum Ada Riwayat Rute",
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Rekam lari pertamamu di tab Lari untuk menikmati pemutaran rute GPS ala Relive.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(runs, key = { it.id }) { run ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                RunSummaryCard(
                                    run = run,
                                    onClick = { onOpenRunDetail(run) },
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.BatterySaver,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "${run.trackingModeEnum().title} • Daya -${run.batteryUsedPercent}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = "${formatInteger(run.steps)} langkah",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunReplayDetailScreen(
    run: RunSession?,
    onBack: () -> Unit,
    onRenameRun: (String) -> Unit,
    onDeleteRun: () -> Unit,
) {
    if (run == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Data lari tidak ditemukan.")
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = onBack) { Text("Kembali") }
            }
        }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isPlaying by remember { mutableStateOf(run.routePoints.size >= 2) }
    var replayProgress by remember { mutableFloatStateOf(if (run.routePoints.size >= 2) 0f else 1f) }
    var speedMultiplier by remember { mutableIntStateOf(2) }
    var is3DMode by remember { mutableStateOf(true) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var titleInput by remember(run.title) { mutableStateOf(run.title) }

    var isExportingVideo by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }
    var exportedStoryFile by remember(run.id) { mutableStateOf<File?>(null) }
    var exportStatusMessage by remember(run.id) { mutableStateOf<String?>(null) }
    var exportErrorMessage by remember(run.id) { mutableStateOf<String?>(null) }

    val legacySaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4"),
        onResult = { uri ->
            val cached = exportedStoryFile ?: return@rememberLauncherForActivityResult
            if (uri != null) {
                scope.launch {
                    try {
                        ReliveStoryVideoExporter.copyFileToUri(context, cached, uri)
                        exportStatusMessage = "Video Story berhasil disimpan!"
                        exportErrorMessage = null
                    } catch (t: Throwable) {
                        exportErrorMessage = t.localizedMessage ?: "Gagal menyimpan file video."
                    }
                }
            }
        },
    )

    fun startStoryExport(shareAfterExport: Boolean) {
        if (isExportingVideo) return
        scope.launch {
            isExportingVideo = true
            exportErrorMessage = null
            try {
                val existing = exportedStoryFile?.takeIf { it.exists() }
                val mp4File = if (existing != null) {
                    existing
                } else {
                    exportProgress = 0.02f
                    val result = ReliveStoryVideoExporter.exportStoryMp4(
                        context = context,
                        run = run,
                        onProgress = { progress -> exportProgress = progress },
                    )
                    exportedStoryFile = result.cacheFile
                    result.cacheFile
                }

                if (shareAfterExport) {
                    ReliveStoryVideoExporter.launchShareStoryIntent(context, mp4File, run.title)
                    exportStatusMessage = "Siap dibagikan ke Instagram / WhatsApp Story."
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ReliveStoryVideoExporter.saveToGalleryQPlus(context, mp4File, run.title)
                        exportStatusMessage = "Video Story 9:16 tersimpan di Galeri (Movies/StepSix)."
                    } else {
                        val suggested = "StepSix_Story_${System.currentTimeMillis()}.mp4"
                        legacySaveLauncher.launch(suggested)
                    }
                }
            } catch (t: Throwable) {
                exportErrorMessage = t.localizedMessage ?: "Gagal membuat video Story."
            } finally {
                isExportingVideo = false
            }
        }
    }

    LaunchedEffect(isPlaying, speedMultiplier, run.id) {
        while (isPlaying && run.routePoints.size >= 2) {
            delay(32L)
            val step = 0.0045f * speedMultiplier
            val next = replayProgress + step
            if (next >= 1f) {
                replayProgress = 1f
                isPlaying = false
            } else {
                replayProgress = next
            }
        }
    }

    val currentFrame = remember(run.routePoints, replayProgress) {
        interpolateRouteFrame(run.routePoints, replayProgress)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = run.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                    )
                    Text(
                        text = formatTimestampDate(run.createdAtMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("replay_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali ke riwayat",
                    )
                }
            },
            actions = {
                IconButton(
                    onClick = {
                        titleInput = run.title
                        showRenameDialog = true
                    },
                    modifier = Modifier.testTag("rename_run_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Ubah nama lari",
                    )
                }
                IconButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier.testTag("delete_run_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Hapus lari",
                        tint = MaterialTheme.colorScheme.error,
                    )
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
                // Relive-style Interactive 3D MapLibre Route Replay
                ReliveMapLibreView(
                    routePoints = run.routePoints,
                    replayProgress = replayProgress,
                    isPlaying = isPlaying,
                    isLiveMode = false,
                    tilt3D = is3DMode,
                    statusBadgeText = if (is3DMode) "3D RELIVE FLYOVER" else "2D PETA RUTE",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                )

                // Relive Playback Controls Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        if (replayProgress >= 0.99f && !isPlaying) {
                                            replayProgress = 0f
                                            isPlaying = true
                                        } else {
                                            isPlaying = !isPlaying
                                        }
                                    },
                                    enabled = run.routePoints.size >= 2,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("replay_play_pause_button"),
                                ) {
                                    Icon(
                                        imageVector = when {
                                            replayProgress >= 0.99f && !isPlaying -> Icons.Rounded.Replay
                                            isPlaying -> Icons.Rounded.Pause
                                            else -> Icons.Rounded.PlayArrow
                                        },
                                        contentDescription = if (isPlaying) "Jeda replay" else "Putar replay",
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        when {
                                            replayProgress >= 0.99f && !isPlaying -> "Ulangi"
                                            isPlaying -> "Jeda"
                                            else -> "Putar Relive"
                                        }
                                    )
                                }

                                FilterChip(
                                    selected = is3DMode,
                                    onClick = { is3DMode = !is3DMode },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.ViewInAr,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    label = { Text(if (is3DMode) "3D" else "2D") },
                                    modifier = Modifier.testTag("replay_3d_toggle"),
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(1, 2, 4).forEach { speed ->
                                    FilterChip(
                                        selected = speedMultiplier == speed,
                                        onClick = { speedMultiplier = speed },
                                        label = { Text("${speed}x") },
                                        modifier = Modifier.testTag("replay_speed_${speed}x"),
                                    )
                                }
                            }
                        }

                        if (run.routePoints.size >= 2) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Slider(
                                value = replayProgress,
                                onValueChange = {
                                    isPlaying = false
                                    replayProgress = it
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("replay_scrubber_slider"),
                            )
                            if (currentFrame != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Waktu: ${formatDuration(currentFrame.elapsedSec)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Kecepatan: %.1f km/j",
                                            currentFrame.speedMps * 3.6,
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Elevasi: ${currentFrame.altitude.roundToInt()} m",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Sesi ini direkam tanpa rute GPS (kurang dari 2 titik koordinat).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Story Video Export & Share Card (9:16 Portrait MP4)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MovieCreation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Video Rekam Jejak Story (9:16)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Ekspor MP4 animasi rute & statistik siap upload IG/WA Story.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (isExportingVideo) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = { exportProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = "Merender video Story ${(exportProgress * 100).roundToInt()}%...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { startStoryExport(shareAfterExport = false) },
                                enabled = !isExportingVideo,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("download_story_video_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Unduh MP4")
                            }

                            OutlinedButton(
                                onClick = { startStoryExport(shareAfterExport = true) },
                                enabled = !isExportingVideo,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("share_story_video_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Bagikan Story")
                            }
                        }

                        if (exportStatusMessage != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = exportStatusMessage!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        if (exportErrorMessage != null) {
                            Text(
                                text = exportErrorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                // Full Run Stats Grid
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Ringkasan Performa",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DetailStatTile("Jarak", "${formatDistanceKm(run.distanceMeters)} km", Modifier.weight(1f))
                            DetailStatTile("Durasi", formatDuration(run.durationSeconds), Modifier.weight(1f))
                            DetailStatTile("Pace Rata-rata", "${formatPace(run.avgPaceSecPerKm)} /km", Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DetailStatTile("Langkah", formatInteger(run.steps), Modifier.weight(1f))
                            DetailStatTile("Kalori", "${run.calories} kkal", Modifier.weight(1f))
                            DetailStatTile("Elevasi (+)", "${run.elevationGainMeters.roundToInt()} m", Modifier.weight(1f))
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.BatterySaver,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Mode: ${run.trackingModeEnum().title}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                                Text(
                                    text = "Baterai dipakai: ${run.batteryUsedPercent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Ubah Nama Rute") },
            text = {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { if (it.length <= 80) titleInput = it },
                    label = { Text("Judul Lari") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRenameDialog = false
                        onRenameRun(titleInput)
                    },
                    modifier = Modifier.testTag("confirm_rename_run_button"),
                ) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Batal") }
            },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Hapus Riwayat Lari?") },
            text = { Text("Data rute GPS dan statistik sesi '${run.title}' akan dihapus permanen.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteRun()
                    },
                    modifier = Modifier.testTag("confirm_delete_run_button"),
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Batal") }
            },
        )
    }
}

@Composable
private fun DetailStatTile(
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
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
