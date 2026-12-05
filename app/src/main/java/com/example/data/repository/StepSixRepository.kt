package com.example.data.repository

import com.example.data.local.DailyStatEntity
import com.example.data.local.RunEntity
import com.example.data.local.StepSixDao
import com.example.data.model.DailyStat
import com.example.data.model.RoutePoint
import com.example.data.model.RunSession
import com.example.data.model.UserProfile
import com.example.data.preferences.StepPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class StepSixRepository(
    private val dao: StepSixDao,
    private val stepPreferences: StepPreferences,
) {
    fun observeUserProfile(): Flow<UserProfile> = stepPreferences.userProfileFlow

    fun observeRuns(): Flow<List<RunSession>> =
        dao.observeRuns().map { entities -> entities.map { it.toDomain() } }

    fun observeDailyStats(): Flow<List<DailyStat>> =
        dao.observeDailyStats().map { entities -> entities.map { it.toDomain() } }

    suspend fun updateUserPreferences(
        displayName: String,
        dailyStepGoal: Long,
        weightKg: Double,
        batterySaverDefault: Boolean,
    ) {
        stepPreferences.saveUserProfile(
            displayName = displayName,
            dailyStepGoal = dailyStepGoal,
            weightKg = weightKg,
            batterySaverDefault = batterySaverDefault,
        )
    }

    suspend fun saveRunAndDailyStats(
        run: RunSession,
        dateKey: String,
    ): String {
        val runId = run.id.ifBlank { UUID.randomUUID().toString() }
        val boundedRoute = simplifyRoutePoints(run.routePoints, maxPoints = 600)
        val cleanRun = run.copy(
            id = runId,
            title = run.title.trim().ifBlank { "Lari StepSix" }.take(80),
            routePoints = boundedRoute,
            createdAtMillis = if (run.createdAtMillis > 0L) run.createdAtMillis else System.currentTimeMillis(),
        )
        dao.insertRun(RunEntity.fromDomain(cleanRun))

        val existing = dao.getDailyStat(dateKey)
        val nextStat = if (existing != null) {
            existing.copy(
                totalSteps = (existing.totalSteps + cleanRun.steps).coerceAtLeast(0L),
                totalDistanceMeters = (existing.totalDistanceMeters + cleanRun.distanceMeters).coerceAtLeast(0.0),
                totalDurationSeconds = (existing.totalDurationSeconds + cleanRun.durationSeconds).coerceAtLeast(0L),
                totalCalories = (existing.totalCalories + cleanRun.calories).coerceAtLeast(0L),
                runCount = existing.runCount + 1L,
                updatedAtMillis = System.currentTimeMillis(),
            )
        } else {
            DailyStatEntity(
                dateKey = dateKey,
                totalSteps = cleanRun.steps,
                totalDistanceMeters = cleanRun.distanceMeters,
                totalDurationSeconds = cleanRun.durationSeconds,
                totalCalories = cleanRun.calories,
                runCount = 1L,
                updatedAtMillis = System.currentTimeMillis(),
            )
        }
        dao.upsertDailyStat(nextStat)
        return runId
    }

    suspend fun syncTodaySteps(dateKey: String, hardwareStepsToday: Long) {
        val safeSteps = hardwareStepsToday.coerceAtLeast(0L)
        if (safeSteps <= 0L) return
        val existing = dao.getDailyStat(dateKey)
        if (existing != null) {
            if (safeSteps > existing.totalSteps) {
                dao.upsertDailyStat(
                    existing.copy(
                        totalSteps = safeSteps,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                )
            }
        } else {
            dao.upsertDailyStat(
                DailyStatEntity(
                    dateKey = dateKey,
                    totalSteps = safeSteps,
                    totalDistanceMeters = 0.0,
                    totalDurationSeconds = 0L,
                    totalCalories = (safeSteps * 0.04).toLong(),
                    runCount = 0L,
                    updatedAtMillis = System.currentTimeMillis(),
                )
            )
        }
    }

    suspend fun updateRunTitle(runId: String, newTitle: String) {
        val safeTitle = newTitle.trim().ifBlank { "Lari StepSix" }.take(80)
        dao.updateRunTitle(runId, safeTitle)
    }

    suspend fun deleteRun(runId: String) {
        dao.deleteRunById(runId)
    }

    companion object {
        fun simplifyRoutePoints(points: List<RoutePoint>, maxPoints: Int = 600): List<RoutePoint> {
            if (points.size <= maxPoints) return points
            val step = points.size.toDouble() / (maxPoints - 1)
            val sampled = ArrayList<RoutePoint>(maxPoints)
            for (i in 0 until maxPoints - 1) {
                val idx = (i * step).toInt().coerceIn(0, points.lastIndex)
                sampled.add(points[idx])
            }
            sampled.add(points.last())
            return sampled
        }
    }
}
