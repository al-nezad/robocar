package com.example.falldetector

import com.example.falldetector.detection.Assessment
import com.example.falldetector.detection.Decision
import com.example.falldetector.detection.DetectionConfig
import com.example.falldetector.detection.FallClassifier
import com.example.falldetector.detection.FallFeatures
import com.example.falldetector.detection.FeatureExtractor
import com.example.falldetector.detection.SampleBuffer
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt

/**
 * Multi-stage fall detection pipeline (pure Kotlin, no Android dependencies, unit testable).
 * Placement-independent: the phone may be in a hand, pocket, on a belt or in a bag.
 *
 *  A. Motion context: buffers several seconds of samples and tracks whether the phone lies still
 *     on a surface ([isResting], also used for low-power sampling).
 *  B. Candidate: any sample at least [DetectionConfig.impactTriggerG]. A larger peak within
 *     [DetectionConfig.settleMs] re-anchors the candidate (a stumble followed by the real impact,
 *     or a throw followed by the landing, is judged on the main impact); later impacts become
 *     candidates of their own, so a pending candidate never hides the real fall.
 *  C/D. [DetectionConfig.postWindowMs] after the impact the samples before and after it are measured
 *     by [FeatureExtractor] (fall sequence, rotation, posture change, post-event movement).
 *  E. [FallClassifier] scores the evidence; no single peak decides.
 *  F. FALL or CONFIRM decisions are returned to the caller, which raises the alert or asks for
 *     confirmation. Afterwards new candidates are suppressed until [reset] and for
 *     [DetectionConfig.cooldownMs], so one event never alerts twice.
 *
 * Every evaluated candidate, accepted or not, is passed to [onEvaluation] for logging and tuning.
 */
class FallDetector(
    val config: DetectionConfig = DetectionConfig(),
    gyroAvailable: Boolean = true,
    private val onEvaluation: (Evaluation) -> Unit = {},
) {

    data class Evaluation(val features: FallFeatures, val assessment: Assessment)

    private val capacity = (config.historyMs * MAX_RATE_HZ / 1_000).toInt()
    private val accel = SampleBuffer(capacity)
    private val gyro = if (gyroAvailable) SampleBuffer(capacity) else null
    private val extractor = FeatureExtractor(config)
    private val classifier = FallClassifier(config)

    private class Candidate(var anchorMs: Long, var peakG: Float)

    /** Candidates waiting for their post-impact window, oldest first; none is ever swallowed by another. */
    private val pending = ArrayDeque<Candidate>()
    private var alertActive = false
    private var cooldownUntilMs = Long.MIN_VALUE

    // Stage A: low-pass gravity estimate and stillness tracking.
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = 0f
    private var lastAccelMs: Long? = null
    private var stillSinceMs: Long? = null

    /** True while the phone has lain flat and still for [DetectionConfig.restingModeAfterMs]. */
    var isResting: Boolean = false
        private set

    /**
     * Feeds one accelerometer sample (m/s^2, sensor-clock ms). Returns an [Evaluation] when a fall
     * (or an ambiguous event needing confirmation) is decided, otherwise null.
     */
    fun onAccelerometer(x: Float, y: Float, z: Float, timeMs: Long): Evaluation? {
        val g = sqrt(x * x + y * y + z * z) / GRAVITY
        accel.add(timeMs, x, y, z, g)
        trackMotion(x, y, z, g, timeMs)

        while (pending.isNotEmpty() && timeMs - pending.first().anchorMs >= config.postWindowMs) {
            evaluate(pending.removeFirst().anchorMs)?.let {
                pending.clear()
                return it
            }
        }

        if (alertActive || timeMs < cooldownUntilMs || g < config.impactTriggerG) return null
        val last = pending.lastOrNull()
        if (last != null && timeMs - last.anchorMs < config.settleMs) {
            // Same event: judge it on its largest peak (stumble then fall, throw then landing).
            if (g > last.peakG) {
                last.anchorMs = timeMs
                last.peakG = g
            }
        } else {
            // A later, separate impact (e.g. the landing after a step) gets its own evaluation.
            pending.addLast(Candidate(timeMs, g))
        }
        return null
    }

    /** Feeds one gyroscope sample (rad/s, sensor-clock ms). */
    fun onGyroscope(x: Float, y: Float, z: Float, timeMs: Long) {
        gyro?.add(timeMs, x, y, z, sqrt(x * x + y * y + z * z))
    }

    /** Ends the current alert so monitoring resumes; the cooldown still applies. */
    fun reset() {
        alertActive = false
        pending.clear()
    }

    private fun evaluate(impactMs: Long): Evaluation? {
        val features = extractor.extract(impactMs, accel, gyro)
        val evaluation = Evaluation(features, classifier.assess(features))
        onEvaluation(evaluation)
        if (evaluation.assessment.decision == Decision.REJECT) return null
        alertActive = true
        cooldownUntilMs = impactMs + config.cooldownMs
        return evaluation
    }

    private fun trackMotion(x: Float, y: Float, z: Float, g: Float, timeMs: Long) {
        val last = lastAccelMs
        lastAccelMs = timeMs
        if (last == null) {
            gravityX = x
            gravityY = y
            gravityZ = z
            return
        }
        val dt = ((timeMs - last) / 1000f).coerceIn(0f, 1f)
        val alpha = dt / (config.gravityTimeConstantS + dt)
        gravityX += alpha * (x - gravityX)
        gravityY += alpha * (y - gravityY)
        gravityZ += alpha * (z - gravityZ)

        val dx = x - gravityX
        val dy = y - gravityY
        val dz = z - gravityZ
        val deviation = sqrt(dx * dx + dy * dy + dz * dz) / GRAVITY
        if (abs(g - 1f) >= config.restingMaxDeviationG || deviation >= config.restingMaxDeviationG) {
            stillSinceMs = null
            isResting = false
            return
        }
        val since = stillSinceMs ?: timeMs.also { stillSinceMs = it }
        val norm = sqrt(gravityX * gravityX + gravityY * gravityY + gravityZ * gravityZ)
        val tilt = if (norm > 0f) Math.toDegrees(acos((abs(gravityZ) / norm).coerceIn(0f, 1f)).toDouble()) else 90.0
        isResting = timeMs - since >= config.restingModeAfterMs && tilt <= config.flatMaxTiltDeg
    }

    private companion object {
        const val GRAVITY = 9.80665f

        /** Buffer sizing: highest sampling rate the buffers must hold for [DetectionConfig.historyMs]. */
        const val MAX_RATE_HZ = 500
    }
}
