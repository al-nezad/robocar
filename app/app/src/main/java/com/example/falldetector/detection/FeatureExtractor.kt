package com.example.falldetector.detection

import kotlin.math.max
import kotlin.math.min

/**
 * Stages C and D: measures the buffered samples around one impact. Works at any sampling rate
 * (all windows are in milliseconds) and with or without a gyroscope.
 */
internal class FeatureExtractor(private val c: DetectionConfig) {

    private data class Run(val startMs: Long, val durationMs: Long, val minG: Float)

    fun extract(impactMs: Long, accel: SampleBuffer, gyro: SampleBuffer?): FallFeatures {
        // Before impact: low-g analysis on a 3-sample median filter (removes single-sample noise,
        // keeps dips of 80 ms and more). Impact peaks are taken from raw samples.
        val pre = accel.range(impactMs - c.preWindowMs, impactMs - 1)
        val filtered = medianFiltered(accel, pre)
        val strong = longestRun(accel, pre, filtered, c.fallingThresholdG, impactMs)
        val weak = longestRun(accel, pre, filtered, c.weakFallingThresholdG, impactMs)
        val weightless = longestRun(accel, pre, filtered, c.weightlessThresholdG, impactMs)

        val fallStart = (strong?.takeIf { it.durationMs >= c.minFallingMs }
            ?: weak?.takeIf { it.durationMs >= c.minWeakFallingMs })?.startMs
        val launch = fallStart?.let { s -> accel.peak(s - c.throwLaunchWindowMs, s - 1)?.let(accel::magnitude) } ?: 0f

        val rotationFrom = fallStart?.minus(c.preFallRotationMs) ?: (impactMs - c.preWindowMs)
        val rotBefore = gyro?.peak(rotationFrom, impactMs - c.impactShockGuardMs)
        val rotAfter = gyro?.peak(impactMs + c.postImpactShockGuardMs, impactMs + c.peakWindowMs)
        val peak = accel.peak(impactMs - 20, impactMs + c.peakWindowMs)

        val contextFrom = impactMs - c.preWindowMs - c.contextWindowMs
        val contextUntil = impactMs - c.preWindowMs - 1
        val contextStats = accel.stats(contextFrom, contextUntil)
        val contextGyro = gyro?.stats(contextFrom, contextUntil)

        val postFrom = impactMs + c.settleMs
        val postUntil = impactMs + c.postWindowMs - 1
        val postStats = accel.stats(postFrom, postUntil)
        val postGyro = gyro?.stats(postFrom, postUntil)

        return FallFeatures(
            impactTimeMs = impactMs,
            contextBefore = context(contextStats, contextGyro?.meanMagnitude),
            contextStdG = contextStats?.stdMagnitude,
            fallingMs = strong?.durationMs ?: 0,
            weakFallingMs = weak?.durationMs ?: 0,
            fallingMinG = filtered.minOrNull(),
            weightlessMs = weightless?.durationMs ?: 0,
            fallVelocityMs = fallVelocity(accel, pre, filtered),
            launchPeakG = launch,
            rotationBeforeRadS = gyro?.let { g -> rotBefore?.let(g::magnitude) },
            gyroBefore = gyro?.let { g -> rotBefore?.let(g::vector) },
            peakImpactG = peak?.let(accel::magnitude) ?: 0f,
            peakAccel = peak?.let(accel::vector) ?: Vec3(0f, 0f, 0f),
            rotationAfterRadS = gyro?.let { g -> rotAfter?.let(g::magnitude) },
            gyroAfter = gyro?.let { g -> rotAfter?.let(g::vector) },
            postStdG = postStats?.stdMagnitude,
            postGyroMeanRadS = postGyro?.meanMagnitude,
            orientationChangeDeg = contextStats?.let { before -> postStats?.let { before.mean.angleTo(it.mean) } },
            postFlat = postStats?.mean?.tiltFromFlatDeg()?.let { it <= c.flatMaxTiltDeg } ?: false,
        )
    }

    private fun context(stats: WindowStats?, gyroMean: Float?): MotionContext {
        if (stats == null || stats.count < 10) return MotionContext.UNKNOWN
        val motionless = stats.stdMagnitude <= c.restingMaxStdG && (gyroMean == null || gyroMean <= c.restingMaxGyroRadS)
        val flat = stats.mean.tiltFromFlatDeg()?.let { it <= c.flatMaxTiltDeg } ?: false
        return when {
            motionless && flat -> MotionContext.RESTING
            stats.stdMagnitude < c.contextStillStdG -> MotionContext.STILL
            stats.stdMagnitude < c.contextLightStdG -> MotionContext.LIGHT
            stats.stdMagnitude < c.contextActiveStdG -> MotionContext.ACTIVE
            else -> MotionContext.VIGOROUS
        }
    }

    private fun medianFiltered(buffer: SampleBuffer, range: IntRange): FloatArray {
        if (range.isEmpty()) return FloatArray(0)
        return FloatArray(range.last - range.first + 1) { j ->
            val i = range.first + j
            val a = buffer.magnitude(max(0, i - 1))
            val b = buffer.magnitude(i)
            val d = buffer.magnitude(min(buffer.size - 1, i + 1))
            max(min(a, b), min(max(a, b), d))
        }
    }

    /** Longest run below [threshold]; a run still open at the end lasts until the impact. */
    private fun longestRun(buffer: SampleBuffer, range: IntRange, filtered: FloatArray, threshold: Float, endMs: Long): Run? {
        var best: Run? = null
        var start = -1
        var minG = Float.MAX_VALUE
        fun close(endTime: Long) {
            val run = Run(buffer.time(start), endTime - buffer.time(start), minG)
            if (best == null || run.durationMs > best!!.durationMs) best = run
            start = -1
        }
        for (i in range) {
            val v = filtered[i - range.first]
            if (v < threshold) {
                if (start < 0) {
                    start = i
                    minG = v
                } else {
                    minG = min(minG, v)
                }
            } else if (start >= 0) {
                close(buffer.time(i))
            }
        }
        if (start >= 0) close(endMs)
        return best
    }

    /**
     * Largest downward speed built up before the impact: maximum sum of (1 - SVM) * g * dt over any
     * stretch (Kadane). Orientation-free; assumes the motion is mostly vertical while falling.
     */
    private fun fallVelocity(buffer: SampleBuffer, range: IntRange, filtered: FloatArray): Float {
        var best = 0f
        var current = 0f
        var previous: Long? = null
        for (i in range) {
            val t = buffer.time(i)
            val dt = previous?.let { ((t - it) / 1000f).coerceIn(0f, MAX_DT_S) } ?: 0f
            previous = t
            current = max(0f, current + (1f - filtered[i - range.first]) * GRAVITY * dt)
            best = max(best, current)
        }
        return best
    }

    private companion object {
        const val GRAVITY = 9.80665f
        const val MAX_DT_S = 0.05f
    }
}
