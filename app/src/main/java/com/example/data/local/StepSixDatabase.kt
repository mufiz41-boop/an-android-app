package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.DailyStat
import com.example.data.model.RoutePoint
import com.example.data.model.RunSession
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "runs")
data class RunEntity(
    @PrimaryKey val id: String,
    val title: String,
    val distanceMeters: Double,
    val durationSeconds: Long,
    val steps: Long,
    val calories: Long,
    val avgPaceSecPerKm: Long,
    val elevationGainMeters: Double,
    val trackingMode: String,
    val batteryUsedPercent: Long,
    val routePointsJson: String,
    val createdAtMillis: Long,
) {
    fun toDomain(): RunSession = RunSession(
        id = id,
        title = title,
        distanceMeters = distanceMeters,
        durationSeconds = durationSeconds,
        steps = steps,
        calories = calories,
        avgPaceSecPerKm = avgPaceSecPerKm,
        elevationGainMeters = elevationGainMeters,
        trackingMode = trackingMode,
        batteryUsedPercent = batteryUsedPercent,
        routePoints = decodeRoutePoints(routePointsJson),
        createdAtMillis = createdAtMillis,
    )

    companion object {
        fun fromDomain(run: RunSession): RunEntity = RunEntity(
            id = run.id,
            title = run.title,
            distanceMeters = run.distanceMeters,
            durationSeconds = run.durationSeconds,
            steps = run.steps,
            calories = run.calories,
            avgPaceSecPerKm = run.avgPaceSecPerKm,
            elevationGainMeters = run.elevationGainMeters,
            trackingMode = run.trackingMode,
            batteryUsedPercent = run.batteryUsedPercent,
            routePointsJson = encodeRoutePoints(run.routePoints),
            createdAtMillis = run.createdAtMillis,
        )

        private fun encodeRoutePoints(points: List<RoutePoint>): String {
            val arr = JSONArray()
            for (pt in points) {
                arr.put(
                    JSONObject().apply {
                        put("lat", pt.lat)
                        put("lng", pt.lng)
                        put("alt", pt.altitude)
                        put("spd", pt.speedMps)
                        put("t", pt.elapsedSec)
                    }
                )
            }
            return arr.toString()
        }

        private fun decodeRoutePoints(raw: String): List<RoutePoint> {
            if (raw.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                val list = ArrayList<RoutePoint>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    list.add(
                        RoutePoint(
                            lat = obj.optDouble("lat", 0.0),
                            lng = obj.optDouble("lng", 0.0),
                            altitude = obj.optDouble("alt", 0.0),
                            speedMps = obj.optDouble("spd", 0.0),
                            elapsedSec = obj.optLong("t", 0L),
                        )
                    )
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

@Entity(tableName = "daily_stats")
data class DailyStatEntity(
    @PrimaryKey val dateKey: String,
    val totalSteps: Long,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Long,
    val totalCalories: Long,
    val runCount: Long,
    val updatedAtMillis: Long,
) {
    fun toDomain(): DailyStat = DailyStat(
        dateKey = dateKey,
        totalSteps = totalSteps,
        totalDistanceMeters = totalDistanceMeters,
        totalDurationSeconds = totalDurationSeconds,
        totalCalories = totalCalories,
        runCount = runCount,
    )
}

@Dao
interface StepSixDao {
    @Query("SELECT * FROM runs ORDER BY createdAtMillis DESC")
    fun observeRuns(): Flow<List<RunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: RunEntity)

    @Query("UPDATE runs SET title = :title WHERE id = :runId")
    suspend fun updateRunTitle(runId: String, title: String)

    @Query("DELETE FROM runs WHERE id = :runId")
    suspend fun deleteRunById(runId: String)

    @Query("SELECT * FROM daily_stats ORDER BY dateKey DESC LIMIT 14")
    fun observeDailyStats(): Flow<List<DailyStatEntity>>

    @Query("SELECT * FROM daily_stats WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDailyStat(dateKey: String): DailyStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyStat(stat: DailyStatEntity)
}

@Database(
    entities = [RunEntity::class, DailyStatEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class StepSixDatabase : RoomDatabase() {
    abstract fun stepSixDao(): StepSixDao

    companion object {
        @Volatile
        private var INSTANCE: StepSixDatabase? = null

        fun getInstance(context: Context): StepSixDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StepSixDatabase::class.java,
                    "stepsix_local.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
