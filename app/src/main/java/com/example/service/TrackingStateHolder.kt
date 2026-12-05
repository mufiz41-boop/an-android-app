package com.example.service

import com.example.data.model.RoutePoint
import com.example.data.model.TrackingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TrackingStatus {
    IDLE,
    RUNNING,
    PAUSED,
}

data class ActiveTrackingState(
    val status: TrackingStatus = TrackingStatus.IDLE,
    val trackingMode: TrackingMode = TrackingMode.BATTERY_SAVER,
    val distanceMeters: Double = 0.0,
    val elapsedSeconds: Long = 0L,
    val steps: Long = 0L,
    val calories: Long = 0L,
    val currentPaceSecPerKm: Long = 0L,
    val avgPaceSecPerKm: Long = 0L,
    val elevationGainMeters: Double = 0.0,
    val currentAccuracyMeters: Float? = null,
    val startBatteryPercent: Int = 100,
    val currentBatteryPercent: Int = 100,
    val routePoints: List<RoutePoint> = emptyList(),
    val userWeightKg: Double = 65.0,
    val previewLat: Double? = null,
    val previewLng: Double? = null,
) {
    val batteryUsedPercent: Long
        get() = (startBatteryPercent - currentBatteryPercent).coerceIn(0, 100).toLong()
}

object TrackingStateHolder {
    private val _state = MutableStateFlow(ActiveTrackingState())
    val state: StateFlow<ActiveTrackingState> = _state.asStateFlow()

    fun update(transform: (ActiveTrackingState) -> ActiveTrackingState) {
        _state.update(transform)
    }

    fun setTrackingMode(mode: TrackingMode) {
        _state.update { it.copy(trackingMode = mode) }
    }

    fun setUserWeight(weightKg: Double) {
        _state.update { it.copy(userWeightKg = weightKg.coerceIn(20.0, 300.0)) }
    }

    fun setPreviewLocation(lat: Double, lng: Double) {
        _state.update { it.copy(previewLat = lat, previewLng = lng) }
    }

    fun resetToIdle(mode: TrackingMode = _state.value.trackingMode, weightKg: Double = _state.value.userWeightKg) {
        val lastLat = _state.value.previewLat
        val lastLng = _state.value.previewLng
        _state.value = ActiveTrackingState(
            status = TrackingStatus.IDLE,
            trackingMode = mode,
            userWeightKg = weightKg,
            previewLat = lastLat,
            previewLng = lastLng,
        )
    }
}
