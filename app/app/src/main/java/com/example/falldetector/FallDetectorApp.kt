package com.example.falldetector

import android.app.Application
import com.example.falldetector.alert.FallEventReporter
import com.example.falldetector.alert.WebhookConfig
import com.example.falldetector.detection.DetectionConfig
import com.example.falldetector.device.ConsentStore
import com.example.falldetector.device.LocationProvider
import com.example.falldetector.monitor.FallStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds app-wide singletons. Event reporting uses [appScope] so it outlives the screen. */
class FallDetectorApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val fallState = FallStateHolder()

    /** Detection thresholds, scoring and alerting policy (cooldown, confirmation of ambiguous events). */
    val detectionConfig = DetectionConfig()

    val consentStore by lazy { ConsentStore(this) }

    val locationProvider by lazy { LocationProvider(this, consentStore) }

    val reporter by lazy {
        FallEventReporter(
            context = this,
            scope = appScope,
            locationProvider = locationProvider,
            config = WebhookConfig.fromBuildConfig(),
            deviceId = BuildConfig.ABABILX_DEVICE_ID,
        )
    }
}
