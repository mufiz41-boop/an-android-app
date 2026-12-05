package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.RoutePoint
import com.example.data.model.TrackingMode
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class RunTrackingService : Service(), SensorEventListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager
    private var stepCounterSensor: Sensor? = null
    private var stepDetectorSensor: Sensor? = null

    private var initialHardwareSteps: Long? = null
    private var accumulatedStepsBeforePause: Long = 0L
    private var lastLocation: Location? = null
    private var lastAltitudeMeters: Double? = null
    private var currentMode: TrackingMode = TrackingMode.BATTERY_SAVER
    private var locationListening = false
    private var sensorRegistered = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val state = TrackingStateHolder.state.value
            if (state.status != TrackingStatus.RUNNING) return

            for (location in result.locations) {
                processLocationSample(location)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        stepCounterSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        stepDetectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val modeName = intent.getStringExtra(EXTRA_TRACKING_MODE)
                val mode = TrackingMode.fromRaw(modeName)
                startRunTracking(mode)
            }
            ACTION_PAUSE -> pauseRunTracking()
            ACTION_RESUME -> resumeRunTracking()
            ACTION_CHANGE_MODE -> {
                val mode = TrackingMode.fromRaw(intent.getStringExtra(EXTRA_TRACKING_MODE))
                switchTrackingMode(mode)
            }
            ACTION_STOP -> stopRunTracking()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopSensorsAndLocation()
        timerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startRunTracking(mode: TrackingMode) {
        currentMode = mode
        initialHardwareSteps = null
        accumulatedStepsBeforePause = 0L
        lastLocation = null
        lastAltitudeMeters = null

        val batteryPct = readBatteryPercent()
        val weightKg = TrackingStateHolder.state.value.userWeightKg

        TrackingStateHolder.update {
            ActiveTrackingState(
                status = TrackingStatus.RUNNING,
                trackingMode = mode,
                startBatteryPercent = batteryPct,
                currentBatteryPercent = batteryPct,
                userWeightKg = weightKg,
            )
        }

        startForegroundSafely()
        registerStepSensors()
        requestLocationUpdatesForMode(mode)
        startTimerLoop()
    }

    private fun pauseRunTracking() {
        val current = TrackingStateHolder.state.value
        if (current.status != TrackingStatus.RUNNING) return

        accumulatedStepsBeforePause = current.steps
        initialHardwareSteps = null
        timerJob?.cancel()
        stopLocationUpdates()
        unregisterStepSensors()

        TrackingStateHolder.update {
            it.copy(
                status = TrackingStatus.PAUSED,
                currentBatteryPercent = readBatteryPercent(),
            )
        }
        updateNotification()
    }

    private fun resumeRunTracking() {
        val current = TrackingStateHolder.state.value
        if (current.status != TrackingStatus.PAUSED) return

        initialHardwareSteps = null
        TrackingStateHolder.update {
            it.copy(
                status = TrackingStatus.RUNNING,
                currentBatteryPercent = readBatteryPercent(),
            )
        }
        registerStepSensors()
        requestLocationUpdatesForMode(currentMode)
        startTimerLoop()
        updateNotification()
    }

    private fun switchTrackingMode(mode: TrackingMode) {
        currentMode = mode
        TrackingStateHolder.setTrackingMode(mode)
        if (TrackingStateHolder.state.value.status == TrackingStatus.RUNNING) {
            stopLocationUpdates()
            requestLocationUpdatesForMode(mode)
        }
        updateNotification()
    }

    private fun stopRunTracking() {
        timerJob?.cancel()
        stopSensorsAndLocation()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun startForegroundSafely() {
        val notification = buildNotification(TrackingStateHolder.state.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val current = TrackingStateHolder.state.value
                if (current.status == TrackingStatus.RUNNING) {
                    val nextElapsed = current.elapsedSeconds + 1L
                    val avgPace = if (current.distanceMeters >= 20.0) {
                        ((nextElapsed * 1000.0) / current.distanceMeters).toLong().coerceIn(60L, 7200L)
                    } else {
                        0L
                    }
                    val batteryPct = if (nextElapsed % 15L == 0L) readBatteryPercent() else current.currentBatteryPercent
                    val estimatedCalories = calculateCalories(
                        distanceMeters = current.distanceMeters,
                        durationSeconds = nextElapsed,
                        steps = current.steps,
                        weightKg = current.userWeightKg,
                    )
                    TrackingStateHolder.update {
                        it.copy(
                            elapsedSeconds = nextElapsed,
                            avgPaceSecPerKm = avgPace,
                            calories = estimatedCalories,
                            currentBatteryPercent = batteryPct,
                        )
                    }
                    // Throttle notification updates in Battery Saver mode to minimize system wakeups
                    val notifyEverySec = if (currentMode == TrackingMode.BATTERY_SAVER) 5L else 2L
                    if (nextElapsed % notifyEverySec == 0L) {
                        updateNotification()
                    }
                }
            }
        }
    }

    private fun requestLocationUpdatesForMode(mode: TrackingMode) {
        val fineGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            Log.w(TAG, "Location permission not granted; tracking steps and timer only.")
            return
        }

        val priority = when (mode) {
            TrackingMode.HIGH_ACCURACY -> Priority.PRIORITY_HIGH_ACCURACY
            TrackingMode.BALANCED -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
            TrackingMode.BATTERY_SAVER -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        val builder = LocationRequest.Builder(priority, mode.gpsIntervalMs)
            .setMinUpdateIntervalMillis(mode.gpsIntervalMs / 2)
            .setMinUpdateDistanceMeters(mode.minDistanceMeters)

        if (mode == TrackingMode.BATTERY_SAVER) {
            builder.setMaxUpdateDelayMillis(mode.maxUpdateDelayMs)
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                builder.build(),
                locationCallback,
                Looper.getMainLooper()
            )
            locationListening = true
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing location permission when starting updates", e)
        }
    }

    private fun stopLocationUpdates() {
        if (locationListening) {
            fusedLocationClient.removeLocationUpdates(locationCallback)
            locationListening = false
        }
    }

    private fun registerStepSensors() {
        if (sensorRegistered) return
        val activityGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!activityGranted) return

        val delay = if (currentMode == TrackingMode.BATTERY_SAVER) {
            SensorManager.SENSOR_DELAY_NORMAL
        } else {
            SensorManager.SENSOR_DELAY_UI
        }

        val sensor = stepCounterSensor ?: stepDetectorSensor
        if (sensor != null) {
            sensorRegistered = sensorManager.registerListener(this, sensor, delay)
        }
    }

    private fun unregisterStepSensors() {
        if (sensorRegistered) {
            sensorManager.unregisterListener(this)
            sensorRegistered = false
        }
    }

    private fun stopSensorsAndLocation() {
        stopLocationUpdates()
        unregisterStepSensors()
    }

    private fun processLocationSample(location: Location) {
        val current = TrackingStateHolder.state.value
        if (current.status != TrackingStatus.RUNNING) return

        // Update accuracy readout immediately
        val accuracy = if (location.hasAccuracy()) location.accuracy else null
        if (accuracy != null && accuracy > 45f) {
            TrackingStateHolder.update { it.copy(currentAccuracyMeters = accuracy) }
            return
        }

        val prev = lastLocation
        var addedDistance = 0.0
        var addedElevation = 0.0

        if (prev != null) {
            val deltaDist = prev.distanceTo(location).toDouble()
            val dtSec = ((location.time - prev.time) / 1000.0).coerceAtLeast(1.0)
            val derivedSpeed = deltaDist / dtSec

            // Filter GPS jitter and unrealistic jumps (> 12.5 m/s = 45 km/h)
            if (deltaDist >= 2.0 && derivedSpeed <= 12.5) {
                addedDistance = deltaDist
            } else if (deltaDist < 2.0) {
                TrackingStateHolder.update { it.copy(currentAccuracyMeters = accuracy) }
                return
            } else {
                // Spike rejected
                return
            }
        }

        if (location.hasAltitude()) {
            val alt = location.altitude
            val prevAlt = lastAltitudeMeters
            if (prevAlt != null) {
                val gain = alt - prevAlt
                if (gain in 0.8..30.0) {
                    addedElevation = gain
                }
            }
            lastAltitudeMeters = alt
        }

        lastLocation = location

        val speedMps = if (location.hasSpeed() && location.speed > 0f) {
            location.speed.toDouble()
        } else if (prev != null) {
            val dt = ((location.time - prev.time) / 1000.0).coerceAtLeast(1.0)
            (addedDistance / dt).coerceAtMost(12.5)
        } else {
            0.0
        }

        val currentPace = if (speedMps >= 0.4) {
            (1000.0 / speedMps).toLong().coerceIn(90L, 3600L)
        } else {
            0L
        }

        val newPoint = RoutePoint(
            lat = location.latitude,
            lng = location.longitude,
            altitude = if (location.hasAltitude()) location.altitude else (lastAltitudeMeters ?: 0.0),
            speedMps = speedMps,
            elapsedSec = current.elapsedSeconds,
        )

        TrackingStateHolder.update { state ->
            val updatedDist = state.distanceMeters + addedDistance
            val updatedAvgPace = if (updatedDist >= 20.0 && state.elapsedSeconds > 0L) {
                ((state.elapsedSeconds * 1000.0) / updatedDist).toLong().coerceIn(60L, 7200L)
            } else {
                state.avgPaceSecPerKm
            }
            state.copy(
                distanceMeters = updatedDist,
                elevationGainMeters = state.elevationGainMeters + addedElevation,
                currentPaceSecPerKm = currentPace,
                avgPaceSecPerKm = updatedAvgPace,
                currentAccuracyMeters = accuracy,
                routePoints = state.routePoints + newPoint,
            )
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        val current = TrackingStateHolder.state.value
        if (current.status != TrackingStatus.RUNNING) return

        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val reading = event.values[0].toLong()
                val base = initialHardwareSteps
                if (base == null) {
                    initialHardwareSteps = reading
                } else {
                    val delta = (reading - base).coerceAtLeast(0L)
                    TrackingStateHolder.update {
                        it.copy(steps = accumulatedStepsBeforePause + delta)
                    }
                }
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                TrackingStateHolder.update {
                    it.copy(steps = it.steps + 1L)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun readBatteryPercent(): Int {
        val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return if (pct in 0..100) pct else 100
    }

    private fun calculateCalories(
        distanceMeters: Double,
        durationSeconds: Long,
        steps: Long,
        weightKg: Double,
    ): Long {
        val distKm = distanceMeters / 1000.0
        val distCalories = distKm * weightKg * 1.036
        val stepCalories = steps * 0.04
        val timeBase = (durationSeconds / 3600.0) * weightKg * 4.5
        return maxOf(distCalories, stepCalories, timeBase * 0.5).toLong().coerceAtLeast(0L)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pelacakan Lari StepSix",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Menampilkan jarak, durasi, dan mode GPS aktif saat berlari."
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(TrackingStateHolder.state.value))
    }

    private fun buildNotification(state: ActiveTrackingState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleActionIntent = Intent(this, RunTrackingService::class.java).apply {
            action = if (state.status == TrackingStatus.RUNNING) ACTION_PAUSE else ACTION_RESUME
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            1,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val distKm = String.format(Locale.US, "%.2f km", state.distanceMeters / 1000.0)
        val mins = state.elapsedSeconds / 60
        val secs = state.elapsedSeconds % 60
        val timeStr = String.format(Locale.US, "%02d:%02d", mins, secs)
        val statusLabel = if (state.status == TrackingStatus.PAUSED) "Dijeda" else state.trackingMode.title

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("StepSix • $statusLabel")
            .setContentText("$distKm • $timeStr • ${state.steps} langkah")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)
            .addAction(
                0,
                if (state.status == TrackingStatus.RUNNING) "Jeda" else "Lanjutkan",
                togglePendingIntent,
            )
            .build()
    }

    companion object {
        private const val TAG = "RunTrackingService"
        private const val CHANNEL_ID = "stepsix_run_tracking"
        private const val NOTIFICATION_ID = 6001

        const val ACTION_START = "com.example.stepsix.ACTION_START"
        const val ACTION_PAUSE = "com.example.stepsix.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.stepsix.ACTION_RESUME"
        const val ACTION_STOP = "com.example.stepsix.ACTION_STOP"
        const val ACTION_CHANGE_MODE = "com.example.stepsix.ACTION_CHANGE_MODE"
        const val EXTRA_TRACKING_MODE = "extra_tracking_mode"

        fun sendCommand(context: Context, action: String, mode: TrackingMode? = null) {
            val intent = Intent(context, RunTrackingService::class.java).apply {
                this.action = action
                if (mode != null) putExtra(EXTRA_TRACKING_MODE, mode.name)
            }
            if (action == ACTION_START && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
