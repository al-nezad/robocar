package com.example.falldetector

import android.app.Application
import android.app.NotificationManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.falldetector.alert.FallEventUploadWorker
import com.example.falldetector.monitor.AlarmPlayer
import com.example.falldetector.monitor.AlertStatus
import com.example.falldetector.monitor.FallMonitorService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class FallUiState(
    val monitoring: Boolean = false,
    val fallDetected: Boolean = false,
    val alertStatus: AlertStatus? = null,
    val sensorError: String? = null,
    val gyroAvailable: Boolean = true,
    val locationSharing: Boolean = false,
    val webhookConfigured: Boolean = false,
    val notificationsAllowed: Boolean = true,
    val fullScreenAlarmAllowed: Boolean = true,
    val batteryUnrestricted: Boolean = true,
    /** Do Not Disturb access: lets the alarm switch the phone from silent to sound. */
    val silentSwitchAllowed: Boolean = true,
    /** Set while an ambiguous event waits for "Are you OK?" (wall-clock deadline). */
    val confirmationDeadlineMs: Long? = null,
)

/** System settings that affect background reliability; refreshed whenever the screen resumes. */
private data class DeviceSettings(
    val locationSharing: Boolean,
    val notificationsAllowed: Boolean,
    val fullScreenAlarmAllowed: Boolean,
    val batteryUnrestricted: Boolean,
    val silentSwitchAllowed: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FallViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FallDetectorApp
    private val gyroAvailable = ContextCompat.getSystemService(app, SensorManager::class.java)
        ?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

    private val settings = MutableStateFlow(readSettings())

    /** Delivery status from WorkManager for the current fall's event, if any. */
    private val deliveryStatus: Flow<AlertStatus?> = app.fallState.state
        .map { it.fallEventId }
        .distinctUntilChanged()
        .flatMapLatest { eventId ->
            if (eventId == null) {
                flowOf(null)
            } else {
                WorkManager.getInstance(app)
                    .getWorkInfosForUniqueWorkFlow(FallEventUploadWorker.uniqueWorkName(eventId))
                    .map { infos -> infos.firstOrNull()?.toAlertStatus() }
            }
        }

    val state: StateFlow<FallUiState> =
        combine(app.fallState.state, deliveryStatus, settings) { monitor, delivery, device ->
            FallUiState(
                monitoring = monitor.monitoring,
                fallDetected = monitor.fallDetected,
                alertStatus = if (monitor.fallDetected) delivery ?: monitor.alertStatus else null,
                sensorError = monitor.sensorError,
                gyroAvailable = gyroAvailable,
                locationSharing = device.locationSharing,
                webhookConfigured = app.reporter.isConfigured,
                notificationsAllowed = device.notificationsAllowed,
                fullScreenAlarmAllowed = device.fullScreenAlarmAllowed,
                batteryUnrestricted = device.batteryUnrestricted,
                silentSwitchAllowed = device.silentSwitchAllowed,
                confirmationDeadlineMs = monitor.confirmationDeadlineMs,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, FallUiState())

    /** Starts the background service if the user has not turned monitoring off. */
    fun startIfEnabled() {
        if (app.consentStore.monitoringEnabled) FallMonitorService.start(app)
    }

    fun startMonitoring() {
        app.consentStore.monitoringEnabled = true
        FallMonitorService.start(app)
    }

    fun stopMonitoring() {
        app.consentStore.monitoringEnabled = false
        FallMonitorService.stop(app)
    }

    fun refreshSettings() {
        settings.value = readSettings()
    }

    /** Called after the user answered the consent dialog / permission prompt. */
    fun setLocationSharing(enabled: Boolean) {
        app.consentStore.locationConsent = enabled
        refreshSettings()
        // Re-enter the foreground so the service gains (or drops) location access.
        if (app.fallState.state.value.monitoring) FallMonitorService.start(app)
    }

    fun confirmOk() = FallMonitorService.confirmOk(app)

    fun confirmNeedHelp() = FallMonitorService.confirmHelp(app)

    fun resetFall() {
        // The alert keeps sending in the background; only the alarm and detector reset.
        FallMonitorService.reset(app)
        app.fallState.update { it.copy(fallDetected = false, fallEventId = null, alertStatus = null) }
    }

    private fun readSettings(): DeviceSettings {
        val notifications = NotificationManagerCompat.from(app).areNotificationsEnabled()
        val fullScreen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.getSystemService(app, NotificationManager::class.java)?.canUseFullScreenIntent() ?: true
        } else {
            true
        }
        val battery = ContextCompat.getSystemService(app, PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(app.packageName) ?: true
        return DeviceSettings(
            locationSharing = app.locationProvider.isSharingEnabled(),
            notificationsAllowed = notifications,
            fullScreenAlarmAllowed = fullScreen,
            batteryUnrestricted = battery,
            silentSwitchAllowed = AlarmPlayer.canSwitchFromSilent(app),
        )
    }

    private fun WorkInfo.toAlertStatus(): AlertStatus = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
            if (runAttemptCount > 0) AlertStatus.RETRYING else AlertStatus.SENDING
        WorkInfo.State.RUNNING -> AlertStatus.SENDING
        WorkInfo.State.SUCCEEDED -> AlertStatus.SENT
        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> AlertStatus.FAILED
    }
}
