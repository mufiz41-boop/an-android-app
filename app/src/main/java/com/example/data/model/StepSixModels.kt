package com.example.data.model

enum class TrackingMode(
    val title: String,
    val subtitle: String,
    val gpsIntervalMs: Long,
    val maxUpdateDelayMs: Long,
    val minDistanceMeters: Float,
    val estimatedDrainLabel: String,
) {
    HIGH_ACCURACY(
        title = "Presisi Tinggi",
        subtitle = "GPS rapat 2 detik • Rute detail maksimal",
        gpsIntervalMs = 2000L,
        maxUpdateDelayMs = 2000L,
        minDistanceMeters = 3f,
        estimatedDrainLabel = "Daya standar",
    ),
    BALANCED(
        title = "Seimbang",
        subtitle = "GPS 5 detik • Cocok untuk jogging harian",
        gpsIntervalMs = 5000L,
        maxUpdateDelayMs = 5000L,
        minDistanceMeters = 8f,
        estimatedDrainLabel = "Hemat ~25%",
    ),
    BATTERY_SAVER(
        title = "Hemat Baterai",
        subtitle = "Batch GPS 8-24 detik + Sensor Langkah",
        gpsIntervalMs = 8000L,
        maxUpdateDelayMs = 24000L,
        minDistanceMeters = 15f,
        estimatedDrainLabel = "Hemat ~55%",
    );

    companion object {
        fun fromRaw(raw: String?): TrackingMode =
            entries.firstOrNull { it.name == raw } ?: BALANCED
    }
}

data class RoutePoint(
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val altitude: Double = 0.0,
    val speedMps: Double = 0.0,
    val elapsedSec: Long = 0L,
)

data class RunSession(
    val id: String = "",
    val title: String = "",
    val distanceMeters: Double = 0.0,
    val durationSeconds: Long = 0L,
    val steps: Long = 0L,
    val calories: Long = 0L,
    val avgPaceSecPerKm: Long = 0L,
    val elevationGainMeters: Double = 0.0,
    val trackingMode: String = TrackingMode.BALANCED.name,
    val batteryUsedPercent: Long = 0L,
    val routePoints: List<RoutePoint> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis(),
) {
    fun trackingModeEnum(): TrackingMode = TrackingMode.fromRaw(trackingMode)
}

data class DailyStat(
    val dateKey: String = "",
    val totalSteps: Long = 0L,
    val totalDistanceMeters: Double = 0.0,
    val totalDurationSeconds: Long = 0L,
    val totalCalories: Long = 0L,
    val runCount: Long = 0L,
)

data class UserProfile(
    val displayName: String = "Pelari StepSix",
    val dailyStepGoal: Long = 8000L,
    val weightKg: Double = 65.0,
    val batterySaverDefault: Boolean = true,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
