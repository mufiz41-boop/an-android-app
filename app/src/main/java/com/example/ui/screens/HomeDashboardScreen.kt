package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.DailyStat
import com.example.data.model.RunSession
import com.example.data.model.TrackingMode
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.preferences.StepPreferences
import com.example.ui.components.ChartBarPoint
import com.example.ui.components.DailyStepGoalRing
import com.example.ui.components.MiniRouteThumbnail
import com.example.ui.components.WeeklyPerformanceChart
import com.example.ui.util.formatDateKeyShort
import com.example.ui.util.formatDistanceKm
import com.example.ui.util.formatDuration
import com.example.ui.util.formatInteger
import com.example.ui.util.formatPace
import com.example.ui.util.formatTimestampDate
import java.util.Calendar
import java.util.Locale

private enum class StatMetricTab(val label: String) {
    STEPS("Langkah"),
    DISTANCE("Jarak (km)"),
    CALORIES("Kalori"),
}

@Composable
fun HomeDashboardScreen(
    profileState: UiState<UserProfile?>,
    runsState: UiState<List<RunSession>>,
    dailyStatsState: UiState<List<DailyStat>>,
    hardwareTodaySteps: Long,
    preferredMode: TrackingMode,
    hasActivityPermission: Boolean,
    stepSensorAvailable: Boolean,
    onActivityPermissionResult: () -> Unit,
    onToggleBatterySaver: (Boolean) -> Unit,
    onStartRunClick: () -> Unit,
    onOpenRunDetail: (RunSession) -> Unit,
    onOpenAllHistory: () -> Unit,
) {
    val profile = (profileState as? UiState.Success)?.data
    val runs = (runsState as? UiState.Success)?.data.orEmpty()
    val stats = (dailyStatsState as? UiState.Success)?.data.orEmpty()

    val todayKey = remember { StepPreferences.currentDateKey() }
    val todayStat = remember(stats, todayKey) { stats.firstOrNull { it.dateKey == todayKey } }
    val todaySteps = maxOf(hardwareTodaySteps, todayStat?.totalSteps ?: 0L)
    val dailyGoal = profile?.dailyStepGoal ?: 8000L

    var selectedMetricTab by remember { mutableStateOf(StatMetricTab.STEPS) }

    val activityPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { onActivityPermissionResult() },
    )

    val chartBars = remember(stats, selectedMetricTab, todayKey, todaySteps) {
        buildLast7DaysBars(
            stats = stats,
            todayKey = todayKey,
            todaySteps = todaySteps,
            metric = selectedMetricTab,
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Halo, ${profile?.displayName ?: "Pelari"}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Siap melangkah hari ini?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        color = if (preferredMode == TrackingMode.BATTERY_SAVER) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BatterySaver,
                                contentDescription = null,
                                tint = if (preferredMode == TrackingMode.BATTERY_SAVER) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = preferredMode.title,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (preferredMode == TrackingMode.BATTERY_SAVER) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                            )
                        }
                    }
                }
            }

            // Activity Recognition permission prompt (Android 10+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasActivityPermission && stepSensorAvailable) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sensors,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Column {
                                    Text(
                                        text = "Aktifkan Sensor Langkah",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = "Izinkan akses aktivitas fisik agar langkah harian terhitung otomatis.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                },
                                modifier = Modifier.testTag("grant_activity_permission_button"),
                            ) {
                                Text("Izinkan")
                            }
                        }
                    }
                }
            }

            // Daily Step Goal Ring + Today's Telemetry
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        DailyStepGoalRing(
                            currentSteps = todaySteps,
                            goalSteps = dailyGoal,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TodayMiniStat(
                                icon = Icons.AutoMirrored.Rounded.DirectionsRun,
                                label = "Jarak",
                                value = "${formatDistanceKm(todayStat?.totalDistanceMeters ?: 0.0)} km",
                                modifier = Modifier.weight(1f),
                            )
                            TodayMiniStat(
                                icon = Icons.Rounded.LocalFireDepartment,
                                label = "Kalori",
                                value = "${todayStat?.totalCalories ?: (todaySteps * 0.04).toLong()} kkal",
                                modifier = Modifier.weight(1f),
                            )
                            TodayMiniStat(
                                icon = Icons.Rounded.Timer,
                                label = "Durasi",
                                value = formatDuration(todayStat?.totalDurationSeconds ?: 0L),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Quick Start Run + Battery Saver Switch Card
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Mode Hemat Baterai",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Batch GPS 8-24 dtk + sensor langkah agar irit daya",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = preferredMode == TrackingMode.BATTERY_SAVER,
                                onCheckedChange = onToggleBatterySaver,
                                modifier = Modifier.testTag("home_battery_saver_switch"),
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onStartRunClick,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("home_start_run_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Mulai Lari GPS Sekarang",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // 7-Day Performance Chart
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "Statistik Performa 7 Hari",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatMetricTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = selectedMetricTab == tab,
                                    onClick = { selectedMetricTab = tab },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("stat_tab_${tab.name.lowercase()}"),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        WeeklyPerformanceChart(bars = chartBars)
                    }
                }
            }

            // Recent Runs Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Aktivitas Lari Terbaru",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (runs.isNotEmpty()) {
                        TextButton(
                            onClick = onOpenAllHistory,
                            modifier = Modifier.testTag("see_all_runs_button"),
                        ) {
                            Text("Lihat Semua")
                        }
                    }
                }
            }

            when (runsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = runsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (runs.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                ),
                                shape = RoundedCornerShape(20.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DirectionsRun,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Belum ada catatan lari",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "Tekan 'Mulai Lari GPS Sekarang' untuk merekam rute pertamamu.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(runs.take(3), key = { it.id }) { run ->
                            RunSummaryCard(
                                run = run,
                                onClick = { onOpenRunDetail(run) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayMiniStat(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun RunSummaryCard(
    run: RunSession,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("run_card_${run.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MiniRouteThumbnail(
                routePoints = run.routePoints,
                modifier = Modifier.size(72.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = run.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = formatTimestampDate(run.createdAtMillis),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "${formatDistanceKm(run.distanceMeters)} km",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = formatDuration(run.durationSeconds),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${formatPace(run.avgPaceSecPerKm)} /km",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Buka detail rute",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun buildLast7DaysBars(
    stats: List<DailyStat>,
    todayKey: String,
    todaySteps: Long,
    metric: StatMetricTab,
): List<ChartBarPoint> {
    val statByDate = stats.associateBy { it.dateKey }
    val cal = Calendar.getInstance()
    val result = ArrayList<ChartBarPoint>(7)
    for (offset in 6 downTo 0) {
        val dayCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
        val key = StepPreferences.currentDateKey(dayCal.time)
        val stat = statByDate[key]
        val isToday = key == todayKey

        val value: Float
        val formatted: String
        when (metric) {
            StatMetricTab.STEPS -> {
                val stepsVal = if (isToday) maxOf(todaySteps, stat?.totalSteps ?: 0L) else (stat?.totalSteps ?: 0L)
                value = stepsVal.toFloat()
                formatted = if (stepsVal >= 1000L) {
                    String.format(Locale.US, "%.1fk", stepsVal / 1000f)
                } else {
                    stepsVal.toString()
                }
            }
            StatMetricTab.DISTANCE -> {
                val km = ((stat?.totalDistanceMeters ?: 0.0) / 1000.0).toFloat()
                value = km
                formatted = String.format(Locale.US, "%.1f", km)
            }
            StatMetricTab.CALORIES -> {
                val cals = stat?.totalCalories ?: if (isToday) (todaySteps * 0.04).toLong() else 0L
                value = cals.toFloat()
                formatted = cals.toString()
            }
        }
        result.add(
            ChartBarPoint(
                label = formatDateKeyShort(key),
                value = value,
                formattedValue = formatted,
                isToday = isToday,
            )
        )
    }
    return result
}
