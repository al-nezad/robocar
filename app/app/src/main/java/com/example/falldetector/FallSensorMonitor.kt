package com.example.falldetector

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.example.falldetector.alert.SensorSnapshot
import com.example.falldetector.alert.Vector3
import com.example.falldetector.alert.isClipped
import com.example.falldetector.detection.Decision
import com.example.falldetector.detection.DetectionConfig
import com.example.falldetector.detection.Vec3
import java.util.Locale

/**
 * Sensor collection: feeds accelerometer + gyroscope events to [FallDetector] on a dedicated
 * background thread, so signal processing never blocks the main thread.
 *
 * Battery: while the detector reports the phone lying flat and still ([FallDetector.isResting]),
 * sampling drops to [RESTING_PERIOD_US] with the gyroscope off; the first movement restores
 * [ACTIVE_PERIOD_US]. A phone lying alone cannot be on a falling person, so nothing is lost.
 *
 * [onFall] runs on the main thread with the decision, sensor readings and the impact's wall time.
 */
class FallSensorMonitor(
    context: Context,
    config: DetectionConfig = DetectionConfig(),
    private val onFall: (evaluation: FallDetector.Evaluation, sensors: SensorSnapshot, impactWallTimeMs: Long) -> Unit,
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val accelAvailable: Boolean get() = accelerometer != null
    val gyroAvailable: Boolean get() = gyroscope != null

    private val detector = FallDetector(config, gyroAvailable, ::logEvaluation)
    private val thread = HandlerThread("FallSensors").apply { start() }
    private val sensorHandler = Handler(thread.looper)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var running = false
    private var lowPower = false

    /** Registers sensor listeners (no-op if already running). Returns false if the accelerometer could not be started. */
    fun start(): Boolean {
        if (running) return true
        sensorManager ?: return false
        accelerometer ?: return false
        lowPower = false
        running = register(ACTIVE_PERIOD_US, withGyro = true)
        return running
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        running = false
    }

    /** Stops sensors and the processing thread; the monitor cannot be restarted afterwards. */
    fun close() {
        stop()
        thread.quitSafely()
    }

    /** Ends the current alert (the detector's cooldown still applies). */
    fun reset() {
        sensorHandler.post { detector.reset() }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val timeMs = event.timestamp / 1_000_000
        val v = event.values
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                detector.onAccelerometer(v[0], v[1], v[2], timeMs)?.let(::deliver)
                if (detector.isResting != lowPower) switchPower(detector.isResting)
            }
            Sensor.TYPE_GYROSCOPE -> detector.onGyroscope(v[0], v[1], v[2], timeMs)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    private fun register(periodUs: Int, withGyro: Boolean): Boolean {
        val manager = sensorManager ?: return false
        val accel = accelerometer ?: return false
        val ok = manager.registerListener(this, accel, periodUs, sensorHandler)
        if (ok && withGyro) gyroscope?.let { manager.registerListener(this, it, periodUs, sensorHandler) }
        return ok
    }

    private fun switchPower(resting: Boolean) {
        if (!running) return
        lowPower = resting
        sensorManager?.unregisterListener(this)
        running = if (resting) register(RESTING_PERIOD_US, withGyro = false) else register(ACTIVE_PERIOD_US, withGyro = true)
        Log.i(TAG, if (resting) "phone resting: low-power sampling" else "movement: full-rate sampling")
    }

    private fun deliver(evaluation: FallDetector.Evaluation) {
        val sensors = snapshot(evaluation)
        // Sensor timestamps use the elapsed-realtime clock; convert the impact to wall time.
        val ageMs = SystemClock.elapsedRealtime() - evaluation.features.impactTimeMs
        val impactWallTimeMs = System.currentTimeMillis() - ageMs.coerceAtLeast(0)
        mainHandler.post { onFall(evaluation, sensors, impactWallTimeMs) }
    }

    private fun logEvaluation(e: FallDetector.Evaluation) {
        val f = e.features
        val a = e.assessment
        // Walking produces a rejected candidate about every second: keep those at debug level.
        Log.println(
            if (a.decision == Decision.REJECT) Log.DEBUG else Log.INFO,
            TAG,
            String.format(
                Locale.US,
                "%s score=%d conf=%.2f context=%s falling=%dms weak=%dms minG=%s weightless=%dms v=%.2fm/s " +
                    "launch=%.2fg rotBefore=%s impact=%.2fg rotAfter=%s postStd=%s orient=%s flat=%b evidence=%s",
                a.decision.wire, a.score, a.confidence, f.contextBefore.wire, f.fallingMs, f.weakFallingMs,
                f.fallingMinG.fmt(), f.weightlessMs, f.fallVelocityMs, f.launchPeakG, f.rotationBeforeRadS.fmt(),
                f.peakImpactG, f.rotationAfterRadS.fmt(), f.postStdG.fmt(3), f.orientationChangeDeg.fmt(0),
                f.postFlat, a.evidence.joinToString(",") { "${it.name}${if (it.points > 0) "+" else ""}${it.points}" },
            ),
        )
    }

    private fun Float?.fmt(decimals: Int = 2): String = this?.let { "%.${decimals}f".format(Locale.US, it) } ?: "n/a"

    private fun snapshot(e: FallDetector.Evaluation): SensorSnapshot {
        val f = e.features
        val peak = f.peakAccel.toVector()
        val maxRange = accelerometer?.maximumRange?.takeIf { it > 0f }
        return SensorSnapshot(
            freeFallMs = f.fallingMs,
            freeFallMinG = f.fallingMinG,
            gyroscopeAvailable = gyroAvailable,
            gyroBeforeImpact = f.gyroBefore?.toVector(),
            rotationBeforeImpactRadS = f.rotationBeforeRadS,
            accelerometer = peak,
            accelMagnitudeG = f.peakImpactG,
            peakImpactG = f.peakImpactG,
            gyroAfterImpact = f.gyroAfter?.toVector(),
            rotationAfterImpactRadS = f.rotationAfterRadS,
            postFallStdG = f.postStdG,
            orientationChangeDeg = f.orientationChangeDeg,
            weightlessMs = f.weightlessMs,
            fallVelocityMs = f.fallVelocityMs,
            launchPeakG = f.launchPeakG,
            accelMaxRangeG = maxRange?.div(SensorManager.GRAVITY_EARTH),
            impactSaturated = maxRange != null && peak.isClipped(maxRange),
            sampleRateHz = 1_000_000 / ACTIVE_PERIOD_US,
        )
    }

    private fun Vec3.toVector() = Vector3(x, y, z)

    companion object {
        const val TAG = "FallCandidate"

        /** 200 Hz: impact spikes last ~5-15 ms; the highest rate without HIGH_SAMPLING_RATE_SENSORS limits. */
        const val ACTIVE_PERIOD_US = 5_000

        /** 50 Hz, accelerometer only, while the phone lies still on a surface. */
        const val RESTING_PERIOD_US = 20_000
    }
}
