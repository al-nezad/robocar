package com.example.falldetector.alert

import org.json.JSONObject
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

/** Serializes a [FallEvent] into the JSON body POSTed to the webhook. Missing values are explicit nulls. */
object FallEventJson {

    const val EVENT_TYPE = "fall_detected"
    /** 2: sensors split into before_impact / after_impact. */
    const val SCHEMA_VERSION = 2

    fun toJson(event: FallEvent): String = JSONObject().apply {
        // AbabilX chat hooks require a human-readable "content" message; structured fields follow.
        put("content", summary(event))
        put("event_id", event.eventId)
        put("event_type", EVENT_TYPE)
        put("schema_version", SCHEMA_VERSION)
        put("timestamp", iso(event.timestampMs))
        put("timestamp_ms", event.timestampMs)
        put("device_id", event.deviceId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        put("app_version", event.appVersionName)
        put("app_version_code", event.appVersionCode)
        put("location", location(event.location, event.timestampMs))
        put("sensors", sensors(event.sensors))
        put("battery", event.battery?.let(::battery) ?: JSONObject.NULL)
        put("network", event.network?.let(::network) ?: JSONObject.NULL)
        // Added after schema 2 (additive, existing fields unchanged).
        put("detection", event.detection?.let(::detection) ?: JSONObject.NULL)
    }.toString()

    private fun detection(d: DetectionInfo): JSONObject = JSONObject().apply {
        put("decision", d.decision)
        put("score", d.score)
        put("confidence", num(d.confidence))
        put("motion_context_before", d.motionContextBefore)
        put("confirmation", d.confirmation.wire)
        put("evidence", JSONObject().apply { d.evidence.forEach { (name, points) -> put(name, points) } })
    }

    /** Plain-text alert shown in the chat. */
    fun summary(event: FallEvent): String = buildString {
        appendLine("🚨 FALL DETECTED")
        appendLine("Time: ${iso(event.timestampMs)}")
        when (val loc = event.location) {
            is LocationInfo.Available -> {
                val lat = "%.6f".format(Locale.US, loc.latitude)
                val lon = "%.6f".format(Locale.US, loc.longitude)
                val accuracy = loc.accuracyM?.let { " ±${it.roundToInt()} m" }.orEmpty()
                val source = if (loc.source == LocationInfo.Source.CURRENT) "current fix" else "last known"
                appendLine("Location: $lat, $lon$accuracy ($source)")
                appendLine("Map: https://maps.google.com/?q=$lat,$lon")
            }
            is LocationInfo.Unavailable -> appendLine("Location: unavailable (${loc.reason.wire})")
        }
        val s = event.sensors
        val freeFall = s.freeFallMs?.let { ms ->
            "free-fall $ms ms" + (s.freeFallMinG?.let { " (min %.2f g)".format(Locale.US, it) }.orEmpty())
        } ?: "free-fall n/a"
        appendLine("Before impact: $freeFall, ${rotationText(s.gyroscopeAvailable, s.rotationBeforeImpactRadS)}")
        val impact = if (s.impactSaturated) {
            "≥%.1f g (sensor limit reached, actual impact higher)".format(Locale.US, s.peakImpactG)
        } else {
            "%.1f g".format(Locale.US, s.peakImpactG)
        }
        appendLine("After impact: impact $impact, ${rotationText(s.gyroscopeAvailable, s.rotationAfterImpactRadS)}")
        event.detection?.let { d ->
            val how = when (d.confirmation) {
                DetectionInfo.Confirmation.NOT_REQUIRED -> ""
                DetectionInfo.Confirmation.USER_REQUESTED_HELP -> ", possible fall: user asked for help"
                DetectionInfo.Confirmation.NO_RESPONSE -> ", possible fall: no response to \"Are you OK?\""
            }
            appendLine("Detection: confidence %d%% (score %d)%s".format(Locale.US, (d.confidence * 100).roundToInt(), d.score, how))
        }
        event.battery?.levelPercent?.let { level ->
            val charging = when (event.battery.charging) {
                true -> " (charging)"
                false -> " (not charging)"
                null -> ""
            }
            appendLine("Battery: $level%$charging")
        }
        event.network?.let { appendLine("Network: ${if (it.connected) it.type else "offline"}") }
        event.deviceId?.takeIf { it.isNotBlank() }?.let { appendLine("Device: $it") }
        appendLine("App: ${event.appVersionName} (${event.appVersionCode})")
        append("Event ID: ${event.eventId}")
    }

    private fun location(info: LocationInfo, eventTimeMs: Long): JSONObject = when (info) {
        is LocationInfo.Available -> JSONObject().apply {
            put("available", true)
            put("source", info.source.wire)
            put("latitude", info.latitude)
            put("longitude", info.longitude)
            put("accuracy_m", num(info.accuracyM))
            put("provider", info.provider ?: JSONObject.NULL)
            put("fix_timestamp", iso(info.fixTimeMs))
            put("fix_age_ms", (eventTimeMs - info.fixTimeMs).coerceAtLeast(0))
        }
        is LocationInfo.Unavailable -> JSONObject().apply {
            put("available", false)
            put("reason", info.reason.wire)
            put("latitude", JSONObject.NULL)
            put("longitude", JSONObject.NULL)
            put("accuracy_m", JSONObject.NULL)
        }
    }

    private fun rotationText(gyroAvailable: Boolean, radS: Float?): String = when {
        !gyroAvailable -> "rotation n/a (no gyroscope)"
        radS == null -> "rotation n/a"
        else -> "rotation %.1f rad/s".format(Locale.US, radS)
    }

    private fun sensors(s: SensorSnapshot): JSONObject = JSONObject().apply {
        put("gyroscope_available", s.gyroscopeAvailable)
        put("sample_rate_hz", s.sampleRateHz ?: JSONObject.NULL)
        put("accel_max_range_g", num(s.accelMaxRangeG))
        put("before_impact", JSONObject().apply {
            put("free_fall_ms", s.freeFallMs ?: JSONObject.NULL)
            put("free_fall_min_g", num(s.freeFallMinG))
            put("rotation_rad_s", num(s.rotationBeforeImpactRadS))
            put("gyroscope", vector(s.gyroBeforeImpact, "rad/s"))
            put("weightless_ms", s.weightlessMs ?: JSONObject.NULL)
            put("est_fall_velocity_m_s", num(s.fallVelocityMs))
            put("launch_peak_g", num(s.launchPeakG))
        })
        put("after_impact", JSONObject().apply {
            put("peak_impact_g", num(s.peakImpactG))
            put("impact_saturated", s.impactSaturated)
            put("accelerometer", vector(s.accelerometer, "m/s^2").apply { put("magnitude_g", num(s.accelMagnitudeG)) })
            put("rotation_rad_s", num(s.rotationAfterImpactRadS))
            put("gyroscope", vector(s.gyroAfterImpact, "rad/s"))
            put("post_fall_movement_std_g", num(s.postFallStdG))
            put("orientation_change_deg", num(s.orientationChangeDeg))
        })
    }

    private fun vector(v: Vector3?, unit: String): JSONObject = JSONObject().apply {
        put("unit", unit)
        put("x", num(v?.x))
        put("y", num(v?.y))
        put("z", num(v?.z))
    }

    private fun battery(b: BatteryInfo): JSONObject = JSONObject().apply {
        put("level_percent", b.levelPercent ?: JSONObject.NULL)
        put("charging", b.charging ?: JSONObject.NULL)
    }

    private fun network(n: NetworkInfo): JSONObject = JSONObject().apply {
        put("connected", n.connected)
        put("type", n.type)
        put("validated", n.validated)
    }

    private fun iso(ms: Long): String = Instant.ofEpochMilli(ms).toString()

    /** Float -> clean Double (no 9.8100004196 noise); null/NaN/Infinity -> JSON null. */
    private fun num(value: Float?): Any =
        if (value == null || value.isNaN() || value.isInfinite()) JSONObject.NULL else value.toString().toDouble()
}
