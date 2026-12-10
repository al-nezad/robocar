package com.example.falldetector.device

import android.content.Context

/** User choices: explicit location opt-in (off by default) and whether background monitoring is on. */
class ConsentStore(context: Context) {

    private val prefs = context.getSharedPreferences("fall_settings", Context.MODE_PRIVATE)

    var locationConsent: Boolean
        get() = prefs.getBoolean(KEY_LOCATION_CONSENT, false)
        set(value) = prefs.edit().putBoolean(KEY_LOCATION_CONSENT, value).apply()

    /** On by default: the app's purpose is continuous monitoring. Turned off by the Stop button. */
    var monitoringEnabled: Boolean
        get() = prefs.getBoolean(KEY_MONITORING_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_MONITORING_ENABLED, value).apply()

    private companion object {
        const val KEY_LOCATION_CONSENT = "location_consent"
        const val KEY_MONITORING_ENABLED = "monitoring_enabled"
    }
}
