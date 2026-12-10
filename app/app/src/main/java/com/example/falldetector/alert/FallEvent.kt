package com.example.falldetector.alert

import kotlin.math.abs

data class Vector3(val x: Float, val y: Float, val z: Float)

/** Each accelerometer axis clips at the sensor's full-scale range; >= 98% of it counts as clipped. */
fun Vector3.isClipped(maxRange: Float): Boolean {
    val limit = maxRange * 0.98f
    return abs(x) >= limit || abs(y) >= limit || abs(z) >= limit
}

/**
 * Sensor readings of a detected fall, split into before and after the impact.
 * [accelerometer] is the raw sample at the impact peak. Gyroscope vectors are the raw samples at the
 * rotation peak of each phase; before-impact rotation is what detection used.
 */
data class SensorSnapshot(
    // Before impact
    val freeFallMs: Long?,
    val freeFallMinG: Float?,
    val gyroscopeAvailable: Boolean,
    val gyroBeforeImpact: Vector3?,
    val rotationBeforeImpactRadS: Float?,
    // After impact
    val accelerometer: Vector3,
    val accelMagnitudeG: Float,
    val peakImpactG: Float,
    val gyroAfterImpact: Vector3?,
    val rotationAfterImpactRadS: Float?,
    /** Movement after the fall (SVM standard deviation, g); low means the person stayed down. */
    val postFallStdG: Float? = null,
    /** Change in phone orientation between before the fall and after it, degrees. */
    val orientationChangeDeg: Float? = null,
    /** Time spent fully weightless before impact (the phone itself in flight). */
    val weightlessMs: Long? = null,
    /** Downward speed estimated before impact, m/s. */
    val fallVelocityMs: Float? = null,
    /** Highest acceleration just before the falling phase, g (a throw shows a launch spike). */
    val launchPeakG: Float? = null,
    /** Accelerometer full-scale range in g; impacts at this limit are clipped. */
    val accelMaxRangeG: Float? = null,
    /** True when the peak hit the sensor's range limit, so the real impact was higher. */
    val impactSaturated: Boolean = false,
    val sampleRateHz: Int? = null,
)

sealed interface LocationInfo {

    data class Available(
        val latitude: Double,
        val longitude: Double,
        val accuracyM: Float?,
        val fixTimeMs: Long,
        val provider: String?,
        val source: Source,
    ) : LocationInfo

    data class Unavailable(val reason: Reason) : LocationInfo

    enum class Source(val wire: String) {
        CURRENT("current_fix"),
        LAST_KNOWN("last_known"),
    }

    enum class Reason(val wire: String) {
        NO_CONSENT("no_consent"),
        PERMISSION_DENIED("permission_denied"),
        LOCATION_DISABLED("location_disabled"),
        NO_FIX("no_fix"),
        ERROR("error"),
    }
}

data class BatteryInfo(val levelPercent: Int?, val charging: Boolean?)

data class NetworkInfo(val connected: Boolean, val type: String, val validated: Boolean)

/** Everything sent to the webhook for one detected fall. */
data class FallEvent(
    val eventId: String,
    val timestampMs: Long,
    val sensors: SensorSnapshot,
    val location: LocationInfo,
    val battery: BatteryInfo?,
    val network: NetworkInfo?,
    val deviceId: String?,
    val appVersionName: String,
    val appVersionCode: Int,
    val detection: DetectionInfo? = null,
)

/** How the alert was decided: classifier result and, for ambiguous events, the confirmation outcome. */
data class DetectionInfo(
    /** "fall" or "needs_confirmation" (the classifier decision). */
    val decision: String,
    val score: Int,
    val confidence: Float,
    val motionContextBefore: String,
    /** Evidence names with their points, e.g. "falling_phase" to 2. */
    val evidence: List<Pair<String, Int>>,
    val confirmation: Confirmation,
) {
    enum class Confirmation(val wire: String) {
        NOT_REQUIRED("not_required"),
        USER_REQUESTED_HELP("user_requested_help"),
        NO_RESPONSE("no_response_timeout"),
    }
}
