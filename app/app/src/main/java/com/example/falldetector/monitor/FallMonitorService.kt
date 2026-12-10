package com.example.falldetector.monitor

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.falldetector.FallDetector
import com.example.falldetector.FallDetectorApp
import com.example.falldetector.FallSensorMonitor
import com.example.falldetector.alert.DetectionInfo
import com.example.falldetector.alert.SensorSnapshot
import com.example.falldetector.detection.AmbiguousAction
import com.example.falldetector.detection.Decision

/**
 * Foreground service that keeps fall detection running with the screen off or the app closed.
 * Owns the sensor collector and a partial wake lock (non-wakeup sensor events are otherwise
 * buffered while the CPU sleeps, delaying detection), and handles alerting:
 * a FALL decision raises the red alarm and the webhook at once; an ambiguous one asks
 * "Are you OK?" first (see [AmbiguousAction]).
 */
class FallMonitorService : Service() {

    private class PendingConfirmation(
        val evaluation: FallDetector.Evaluation,
        val sensors: SensorSnapshot,
        val impactWallTimeMs: Long,
    )

    private val app get() = application as FallDetectorApp
    private val config get() = app.detectionConfig
    private var monitor: FallSensorMonitor? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pending: PendingConfirmation? = null
    private val confirmationTimeout = Runnable { escalate(DetectionInfo.Confirmation.NO_RESPONSE) }
    private val alarm by lazy { AlarmPlayer(this, config.alarmSoundDelayMs) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        FallNotifications.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A null intent means the system restarted the service after killing it: resume monitoring.
        when (intent?.action ?: ACTION_START) {
            ACTION_START -> startMonitoring()
            ACTION_STOP -> {
                stopMonitoring()
                return START_NOT_STICKY
            }
            ACTION_RESET -> resetFall()
            ACTION_CONFIRM_OK -> confirmOk()
            ACTION_CONFIRM_HELP -> escalate(DetectionInfo.Confirmation.USER_REQUESTED_HELP)
            ACTION_SIMULATE_FALL -> simulateFall()
        }
        return if (monitor != null) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        alarm.stop()
        mainHandler.removeCallbacks(confirmationTimeout)
        releaseSensors()
        app.fallState.update { it.copy(monitoring = false) }
        super.onDestroy()
    }

    private fun startMonitoring() {
        if (!promoteToForeground()) {
            app.fallState.update { it.copy(monitoring = false, sensorError = "Could not start background monitoring.") }
            stopSelf()
            return
        }
        val sensors = monitor ?: FallSensorMonitor(this, config, ::onDecision).also { monitor = it }
        val error = when {
            !sensors.accelAvailable -> "Accelerometer not available on this device."
            !sensors.start() -> "Could not start the accelerometer."
            else -> null
        }
        if (error != null) {
            app.fallState.update { it.copy(monitoring = false, sensorError = error) }
            stopMonitoring()
            return
        }
        acquireWakeLock()
        app.fallState.update { it.copy(monitoring = true, sensorError = null) }
    }

    private fun stopMonitoring() {
        alarm.stop()
        clearConfirmation()
        releaseSensors()
        app.fallState.update { it.copy(monitoring = false) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun resetFall() {
        monitor?.reset()
        alarm.stop()
        FallNotifications.cancelFallAlarm(this)
        app.fallState.update { it.copy(fallDetected = false, fallEventId = null, alertStatus = null) }
        if (monitor == null) stopSelf()
    }

    /** Stage F: act on the classifier's decision. */
    private fun onDecision(evaluation: FallDetector.Evaluation, sensors: SensorSnapshot, impactWallTimeMs: Long) {
        val ambiguous = evaluation.assessment.decision == Decision.CONFIRM
        when {
            !ambiguous || config.ambiguousAction == AmbiguousAction.ALERT ->
                raiseAlert(sensors, impactWallTimeMs, detectionInfo(evaluation, DetectionInfo.Confirmation.NOT_REQUIRED))
            config.ambiguousAction == AmbiguousAction.IGNORE -> monitor?.reset()
            else -> askForConfirmation(PendingConfirmation(evaluation, sensors, impactWallTimeMs))
        }
    }

    private fun askForConfirmation(request: PendingConfirmation) {
        pending = request
        val deadline = System.currentTimeMillis() + config.confirmationTimeoutMs
        app.fallState.update { it.copy(confirmationDeadlineMs = deadline) }
        FallNotifications.showConfirmationPrompt(this, config.confirmationTimeoutMs)
        alarm.start() // vibration now, sound after alarmSoundDelayMs
        mainHandler.postDelayed(confirmationTimeout, config.confirmationTimeoutMs)
    }

    /** No answer in time, or the user asked for help: treat the ambiguous event as a fall. */
    private fun escalate(confirmation: DetectionInfo.Confirmation) {
        val request = pending ?: return
        clearConfirmation()
        raiseAlert(request.sensors, request.impactWallTimeMs, detectionInfo(request.evaluation, confirmation))
    }

    private fun confirmOk() {
        if (pending == null) return
        Log.i(TAG, "possible fall dismissed by user")
        clearConfirmation()
        alarm.stop()
        FallNotifications.cancelFallAlarm(this)
        monitor?.reset()
        if (monitor == null) stopSelf()
    }

    private fun clearConfirmation() {
        pending = null
        mainHandler.removeCallbacks(confirmationTimeout)
        app.fallState.update { it.copy(confirmationDeadlineMs = null) }
    }

    /** Show the red alarm first, then hand the event to the reporter (never blocks the alarm). */
    private fun raiseAlert(sensors: SensorSnapshot, impactWallTimeMs: Long, detection: DetectionInfo) {
        app.fallState.update {
            it.copy(
                fallDetected = true,
                fallEventId = null,
                alertStatus = if (app.reporter.isConfigured) AlertStatus.PREPARING else AlertStatus.NOT_CONFIGURED,
            )
        }
        FallNotifications.showFallAlarm(this)
        alarm.start() // vibration now, sound after alarmSoundDelayMs; already running after a prompt
        val eventId = app.reporter.report(sensors, impactWallTimeMs, detection) ?: return
        app.fallState.update { if (it.fallDetected) it.copy(fallEventId = eventId) else it }
    }

    /** Test only: red alarm, vibration and sound as for a real fall, but no webhook. */
    private fun simulateFall() {
        if (monitor == null) return
        Log.i(TAG, "simulated fall: alarm only, no webhook")
        clearConfirmation()
        app.fallState.update { it.copy(fallDetected = true, fallEventId = null, alertStatus = AlertStatus.TEST_NOT_SENT) }
        FallNotifications.showFallAlarm(this)
        alarm.start()
    }

    private fun detectionInfo(e: FallDetector.Evaluation, confirmation: DetectionInfo.Confirmation) = DetectionInfo(
        decision = e.assessment.decision.wire,
        score = e.assessment.score,
        confidence = e.assessment.confidence,
        motionContextBefore = e.features.contextBefore.wire,
        evidence = e.assessment.evidence.map { it.name to it.points },
        confirmation = confirmation,
    )

    /** (Re)enters the foreground; also called again when location consent changes. */
    private fun promoteToForeground(): Boolean {
        val withLocation = foregroundTypes(includeLocation = app.locationProvider.isSharingEnabled())
        val notification = FallNotifications.monitoring(this)
        return try {
            ServiceCompat.startForeground(this, FallNotifications.ID_MONITORING, notification, withLocation)
            true
        } catch (e: Exception) {
            // Location type can be refused (e.g. restarted from the background); fall back to health only.
            Log.w(TAG, "startForeground with location failed: ${e.javaClass.simpleName}")
            runCatching {
                ServiceCompat.startForeground(
                    this,
                    FallNotifications.ID_MONITORING,
                    notification,
                    foregroundTypes(includeLocation = false),
                )
            }.isSuccess
        }
    }

    private fun foregroundTypes(includeLocation: Boolean): Int {
        var types = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        }
        if (includeLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        return types
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = ContextCompat.getSystemService(this, PowerManager::class.java) ?: return
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FallDetector:monitoring").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseSensors() {
        monitor?.close()
        monitor = null
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    companion object {
        private const val TAG = "FallMonitorService"
        const val ACTION_START = "com.example.falldetector.action.START"
        const val ACTION_STOP = "com.example.falldetector.action.STOP"
        const val ACTION_RESET = "com.example.falldetector.action.RESET"
        const val ACTION_CONFIRM_OK = "com.example.falldetector.action.CONFIRM_OK"
        const val ACTION_CONFIRM_HELP = "com.example.falldetector.action.CONFIRM_HELP"
        const val ACTION_SIMULATE_FALL = "com.example.falldetector.action.SIMULATE_FALL"

        fun intent(context: Context, action: String): Intent =
            Intent(context, FallMonitorService::class.java).setAction(action)

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, intent(context, ACTION_START))
        }

        fun stop(context: Context) {
            runCatching { context.startService(intent(context, ACTION_STOP)) }
        }

        fun reset(context: Context) {
            runCatching { context.startService(intent(context, ACTION_RESET)) }
        }

        fun confirmOk(context: Context) {
            runCatching { context.startService(intent(context, ACTION_CONFIRM_OK)) }
        }

        fun confirmHelp(context: Context) {
            runCatching { context.startService(intent(context, ACTION_CONFIRM_HELP)) }
        }
    }
}
