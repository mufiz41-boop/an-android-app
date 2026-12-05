package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.DailyStat
import com.example.data.model.RunSession
import com.example.data.model.TrackingMode
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.preferences.StepPreferences
import com.example.data.repository.StepSixRepository
import com.example.service.ActiveTrackingState
import com.example.service.TrackingStateHolder
import com.example.service.TrackingStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StepSixViewModel(
    private val repository: StepSixRepository,
    private val stepPreferences: StepPreferences,
) : ViewModel() {

    val userProfile: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile()
        .map<UserProfile, UiState<UserProfile?>> { profile ->
            TrackingStateHolder.setUserWeight(profile.weightKg)
            UiState.Success(profile)
        }
        .catch { err ->
            emit(UiState.Error(err.localizedMessage ?: "Gagal memuat profil"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val runsState: StateFlow<UiState<List<RunSession>>> = repository.observeRuns()
        .map<List<RunSession>, UiState<List<RunSession>>> { UiState.Success(it) }
        .catch { err ->
            emit(UiState.Error(err.localizedMessage ?: "Gagal memuat riwayat lari"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val dailyStatsState: StateFlow<UiState<List<DailyStat>>> = repository.observeDailyStats()
        .map<List<DailyStat>, UiState<List<DailyStat>>> { UiState.Success(it) }
        .catch { err ->
            emit(UiState.Error(err.localizedMessage ?: "Gagal memuat statistik harian"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val activeTracking: StateFlow<ActiveTrackingState> = TrackingStateHolder.state

    val preferredMode: StateFlow<TrackingMode> = stepPreferences.preferredModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = TrackingMode.BATTERY_SAVER,
        )

    val hardwareTodaySteps: StateFlow<Long> = stepPreferences.todayStepsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = 0L,
        )

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    init {
        viewModelScope.launch {
            preferredMode.collect { mode ->
                if (TrackingStateHolder.state.value.status == TrackingStatus.IDLE) {
                    TrackingStateHolder.setTrackingMode(mode)
                }
            }
        }
    }

    fun selectTrackingMode(mode: TrackingMode) {
        TrackingStateHolder.setTrackingMode(mode)
        viewModelScope.launch {
            stepPreferences.setPreferredMode(mode)
        }
    }

    fun syncHardwareStepsToLocalDb(stepsToday: Long) {
        if (stepsToday <= 0L) return
        viewModelScope.launch {
            val todayKey = StepPreferences.currentDateKey()
            repository.syncTodaySteps(todayKey, stepsToday)
        }
    }

    fun saveFinishedRun(
        title: String,
        trackingSnapshot: ActiveTrackingState,
        onSaved: (String) -> Unit,
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val safeTitle = title.trim().ifBlank { "Lari StepSix" }.take(80)
                val run = RunSession(
                    title = safeTitle,
                    distanceMeters = trackingSnapshot.distanceMeters,
                    durationSeconds = trackingSnapshot.elapsedSeconds,
                    steps = trackingSnapshot.steps,
                    calories = trackingSnapshot.calories,
                    avgPaceSecPerKm = trackingSnapshot.avgPaceSecPerKm,
                    elevationGainMeters = trackingSnapshot.elevationGainMeters,
                    trackingMode = trackingSnapshot.trackingMode.name,
                    batteryUsedPercent = trackingSnapshot.batteryUsedPercent,
                    routePoints = trackingSnapshot.routePoints,
                    createdAtMillis = System.currentTimeMillis(),
                )
                val dateKey = StepPreferences.currentDateKey()
                val newRunId = repository.saveRunAndDailyStats(run, dateKey)
                TrackingStateHolder.resetToIdle(
                    mode = trackingSnapshot.trackingMode,
                    weightKg = trackingSnapshot.userWeightKg,
                )
                _actionMessage.value = "Sesi lari tersimpan!"
                onSaved(newRunId)
            } catch (e: Exception) {
                _actionMessage.value = "Gagal menyimpan lari: ${e.localizedMessage ?: "Coba lagi"}"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun discardFinishedRun(trackingSnapshot: ActiveTrackingState) {
        TrackingStateHolder.resetToIdle(
            mode = trackingSnapshot.trackingMode,
            weightKg = trackingSnapshot.userWeightKg,
        )
    }

    fun renameRun(runId: String, newTitle: String) {
        viewModelScope.launch {
            repository.updateRunTitle(runId, newTitle)
            _actionMessage.value = "Nama rute diperbarui."
        }
    }

    fun deleteRun(runId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteRun(runId)
            _actionMessage.value = "Riwayat lari dihapus."
            onDeleted()
        }
    }

    fun updateUserPreferences(
        displayName: String,
        dailyStepGoal: Long,
        weightKg: Double,
        batterySaverDefault: Boolean,
    ) {
        viewModelScope.launch {
            repository.updateUserPreferences(
                displayName = displayName,
                dailyStepGoal = dailyStepGoal,
                weightKg = weightKg,
                batterySaverDefault = batterySaverDefault,
            )
            TrackingStateHolder.setUserWeight(weightKg)
            if (batterySaverDefault) {
                selectTrackingMode(TrackingMode.BATTERY_SAVER)
            }
            _actionMessage.value = "Pengaturan disimpan."
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
