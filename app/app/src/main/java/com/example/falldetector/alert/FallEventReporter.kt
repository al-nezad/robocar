package com.example.falldetector.alert

import android.content.Context
import android.util.Log
import com.example.falldetector.BuildConfig
import com.example.falldetector.device.DeviceStatus
import com.example.falldetector.device.LocationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Builds a [FallEvent] and hands it to WorkManager. Runs off the UI path: the red screen is
 * shown before any of this starts, and nothing here blocks on the network.
 */
class FallEventReporter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val locationProvider: LocationProvider,
    private val config: WebhookConfig,
    private val deviceId: String?,
) {

    val isConfigured: Boolean get() = config.isConfigured

    /** Returns the new event id, or null when the webhook is not configured (nothing is collected or sent). */
    fun report(
        sensors: SensorSnapshot,
        timestampMs: Long = System.currentTimeMillis(),
        detection: DetectionInfo? = null,
    ): String? {
        if (!config.isConfigured) {
            Log.w(TAG, "Fall detected but webhook not configured; no alert sent")
            return null
        }
        val eventId = UUID.randomUUID().toString()
        val battery = DeviceStatus.battery(context)
        val network = DeviceStatus.network(context)

        scope.launch {
            val event = FallEvent(
                eventId = eventId,
                timestampMs = timestampMs,
                sensors = sensors,
                location = locationProvider.locate(),
                battery = battery,
                network = network,
                deviceId = deviceId?.takeIf { it.isNotBlank() },
                appVersionName = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
                detection = detection,
            )
            FallEventUploadWorker.enqueue(context, eventId, FallEventJson.toJson(event))
        }
        return eventId
    }

    private companion object {
        const val TAG = "FallEventReporter"
    }
}
