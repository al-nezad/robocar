package com.example.falldetector.detection

/** Stage A: what the phone was doing before the event. */
enum class MotionContext(val wire: String) {
    /** Lying flat and perfectly still, e.g. on a table: not on a person. */
    RESTING("resting"),
    STILL("still"),
    LIGHT("light_movement"),
    ACTIVE("active"),
    VIGOROUS("vigorous"),
    UNKNOWN("unknown"),
}

/**
 * Everything measured around one candidate impact. Accelerations in g unless noted, rotation in
 * rad/s, vectors are raw samples (accelerometer m/s^2, gyroscope rad/s). Gyroscope values are null
 * without a gyroscope.
 */
data class FallFeatures(
    /** Sensor-clock time of the impact. */
    val impactTimeMs: Long,
    // Stage A
    val contextBefore: MotionContext,
    val contextStdG: Float?,
    // Stage C: before impact
    val fallingMs: Long,
    val weakFallingMs: Long,
    val fallingMinG: Float?,
    val weightlessMs: Long,
    /** Downward speed estimated from the acceleration deficit before impact (m/s, orientation-free). */
    val fallVelocityMs: Float,
    val launchPeakG: Float,
    val rotationBeforeRadS: Float?,
    val gyroBefore: Vec3?,
    // After impact
    val peakImpactG: Float,
    val peakAccel: Vec3,
    val rotationAfterRadS: Float?,
    val gyroAfter: Vec3?,
    // Stage D
    val postStdG: Float?,
    val postGyroMeanRadS: Float?,
    val orientationChangeDeg: Float?,
    /** Phone lies flat (face up/down) after the event, like on a table, bed or floor. */
    val postFlat: Boolean,
)
