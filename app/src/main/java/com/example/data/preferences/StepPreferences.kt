package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.TrackingMode
import com.example.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.stepSixDataStore by preferencesDataStore(name = "stepsix_prefs")

class StepPreferences(private val context: Context) {

    private object Keys {
        val STEP_BASELINE_DATE = stringPreferencesKey("step_baseline_date")
        val STEP_BASELINE_VALUE = longPreferencesKey("step_baseline_value")
        val LAST_SENSOR_TOTAL = longPreferencesKey("last_sensor_total")
        val PREFERRED_TRACKING_MODE = stringPreferencesKey("preferred_tracking_mode")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val DAILY_STEP_GOAL = longPreferencesKey("daily_step_goal")
        val WEIGHT_KG = doublePreferencesKey("weight_kg")
        val BATTERY_SAVER_DEFAULT = booleanPreferencesKey("battery_saver_default")
    }

    val userProfileFlow: Flow<UserProfile> = context.stepSixDataStore.data.map { prefs ->
        UserProfile(
            displayName = prefs[Keys.DISPLAY_NAME] ?: "Pelari StepSix",
            dailyStepGoal = (prefs[Keys.DAILY_STEP_GOAL] ?: 8000L).coerceIn(1000L, 100000L),
            weightKg = (prefs[Keys.WEIGHT_KG] ?: 65.0).coerceIn(20.0, 300.0),
            batterySaverDefault = prefs[Keys.BATTERY_SAVER_DEFAULT] ?: true,
        )
    }

    val preferredModeFlow: Flow<TrackingMode> = context.stepSixDataStore.data.map { prefs ->
        val raw = prefs[Keys.PREFERRED_TRACKING_MODE]
        if (raw != null) {
            TrackingMode.fromRaw(raw)
        } else if (prefs[Keys.BATTERY_SAVER_DEFAULT] != false) {
            TrackingMode.BATTERY_SAVER
        } else {
            TrackingMode.BALANCED
        }
    }

    val todayStepsFlow: Flow<Long> = context.stepSixDataStore.data.map { prefs ->
        val today = currentDateKey()
        val storedDate = prefs[Keys.STEP_BASELINE_DATE]
        if (storedDate != today) {
            0L
        } else {
            val baseline = prefs[Keys.STEP_BASELINE_VALUE] ?: 0L
            val lastTotal = prefs[Keys.LAST_SENSOR_TOTAL] ?: baseline
            (lastTotal - baseline).coerceAtLeast(0L)
        }
    }

    suspend fun setPreferredMode(mode: TrackingMode) {
        context.stepSixDataStore.edit { prefs ->
            prefs[Keys.PREFERRED_TRACKING_MODE] = mode.name
        }
    }

    suspend fun saveUserProfile(
        displayName: String,
        dailyStepGoal: Long,
        weightKg: Double,
        batterySaverDefault: Boolean,
    ) {
        context.stepSixDataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = displayName.trim().ifBlank { "Pelari StepSix" }.take(60)
            prefs[Keys.DAILY_STEP_GOAL] = dailyStepGoal.coerceIn(1000L, 100000L)
            prefs[Keys.WEIGHT_KG] = weightKg.coerceIn(20.0, 300.0)
            prefs[Keys.BATTERY_SAVER_DEFAULT] = batterySaverDefault
        }
    }

    /**
     * Converts monotonic hardware TYPE_STEP_COUNTER (steps since last boot) into
     * today's steps using a daily baseline, handling device reboots gracefully.
     */
    suspend fun recordHardwareStepReading(stepsSinceBoot: Long): Long {
        val today = currentDateKey()
        var computedToday = 0L
        context.stepSixDataStore.edit { prefs ->
            val storedDate = prefs[Keys.STEP_BASELINE_DATE]
            val previousTotal = prefs[Keys.LAST_SENSOR_TOTAL] ?: stepsSinceBoot

            if (storedDate != today) {
                prefs[Keys.STEP_BASELINE_DATE] = today
                prefs[Keys.STEP_BASELINE_VALUE] = stepsSinceBoot
                prefs[Keys.LAST_SENSOR_TOTAL] = stepsSinceBoot
                computedToday = 0L
            } else {
                val currentBaseline = prefs[Keys.STEP_BASELINE_VALUE] ?: stepsSinceBoot
                if (stepsSinceBoot < previousTotal || stepsSinceBoot < currentBaseline) {
                    val accumulatedBeforeReboot = (previousTotal - currentBaseline).coerceAtLeast(0L)
                    prefs[Keys.STEP_BASELINE_VALUE] = (stepsSinceBoot - accumulatedBeforeReboot)
                }
                prefs[Keys.LAST_SENSOR_TOTAL] = stepsSinceBoot
                val newBaseline = prefs[Keys.STEP_BASELINE_VALUE] ?: stepsSinceBoot
                computedToday = (stepsSinceBoot - newBaseline).coerceAtLeast(0L)
            }
        }
        return computedToday
    }

    suspend fun getTodayStepsSnapshot(): Long = todayStepsFlow.first()

    companion object {
        fun currentDateKey(date: Date = Date()): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
        }
    }
}
