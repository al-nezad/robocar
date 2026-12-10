package com.example.falldetector

import com.example.falldetector.detection.Decision
import com.example.falldetector.detection.DetectionConfig
import com.example.falldetector.detection.MotionContext
import com.example.falldetector.detection.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * End-to-end scenarios through the whole pipeline with synthetic sensor streams (200 Hz unless
 * noted). Accelerations in m/s^2, rotation in rad/s. Signals are simplified models of the listed
 * activities; real-world tuning uses the FallCandidate logs.
 */
class FallDetectorTest {

    private class Sim(config: DetectionConfig = DetectionConfig(), gyro: Boolean = true, val stepMs: Long = 5) {
        val evaluations = mutableListOf<FallDetector.Evaluation>()
        val detector = FallDetector(config, gyro) { evaluations += it }
        val decisions = mutableListOf<Pair<Long, FallDetector.Evaluation>>()
        var t = 0L
        var impactAt = 0L

        fun phase(ms: Long, gyro: (Int) -> Float = { 0.05f }, accel: (Int) -> Vec3) {
            val end = t + ms
            var k = 0
            while (t < end) {
                detector.onGyroscope(gyro(k), 0f, 0f, t)
                val a = accel(k++)
                detector.onAccelerometer(a.x, a.y, a.z, t)?.let { decisions += t to it }
                t += stepMs
            }
        }

        fun phase(ms: Long, gyro: Float, accel: (Int) -> Vec3) = phase(ms, { gyro }, accel)

        fun impact(peakG: Float, ms: Long = 10, axis: Vec3 = Vec3(0f, 0f, 1f)) {
            impactAt = t
            phase(ms, 0.5f) { along(axis, peakG) }
        }

        val decision: Decision? get() = decisions.lastOrNull()?.second?.assessment?.decision
        val lastEvaluation: FallDetector.Evaluation get() = evaluations.last()
    }

    // Signal building blocks ------------------------------------------------------------------

    private companion object {
        const val G = 9.80665f
        val X = Vec3(1f, 0f, 0f)
        val Y = Vec3(0f, 1f, 0f)
        val Z = Vec3(0f, 0f, 1f)
        val HAND = Vec3(0f, 0.8f, 0.6f) // phone held, screen tilted towards the user

        fun along(axis: Vec3, g: Float) = Vec3(axis.x * g * G, axis.y * g * G, axis.z * g * G)

        /** Body micro-movement: deterministic wobble of [amp] g around 1 g. */
        fun wobble(axis: Vec3, k: Int, amp: Float) = along(axis, 1f + amp * sin(k * 2.1f))
    }

    private fun Sim.sittingStill(ms: Long = 3_500, axis: Vec3 = X) = phase(ms, 0.05f) { wobble(axis, it, 0.01f) }
    private fun Sim.holding(ms: Long = 3_500) = phase(ms, 0.1f) { wobble(HAND, it, 0.02f) }
    private fun Sim.restingOnTable(ms: Long) = phase(ms, 0f) { along(Z, 1f) }
    private fun Sim.lyingDown(axis: Vec3 = Z, ms: Long = 3_600) {
        phase(300, 1f) { along(axis, if (it % 2 == 0) 0.7f else 1.3f) } // settling
        phase(ms - 300, 0.1f) { along(axis, if (it % 2 == 0) 1.03f else 0.97f) }
    }
    private fun Sim.lyingAlone(ms: Long = 3_600) {
        phase(300, 2f) { along(Z, if (it % 2 == 0) 0.5f else 1.5f) } // bounces
        phase(ms - 300, 0f) { along(Z, 1f) }
    }

    private fun Sim.chairFall() {
        sittingStill()
        phase(300, 2.5f) { along(X, 0.4f) }
        impact(4f)
        lyingDown()
    }

    // Genuine falls ----------------------------------------------------------------------------

    @Test
    fun chairFall_trouserPocket_isDetected() {
        val s = Sim()
        s.chairFall()
        assertEquals(Decision.FALL, s.decision)
        val (at, e) = s.decisions.single()
        assertEquals(s.impactAt + 3_000, at) // decided once the post-fall window is complete
        val f = e.features
        assertEquals(s.impactAt, f.impactTimeMs)
        assertEquals(MotionContext.STILL, f.contextBefore)
        assertEquals(300L, f.fallingMs)
        assertEquals(0L, f.weightlessMs)
        assertEquals(1.76f, f.fallVelocityMs, 0.05f)
        assertEquals(2.5f, f.rotationBeforeRadS!!, 0.01f)
        assertEquals(4f, f.peakImpactG, 0.01f)
        assertEquals(90f, f.orientationChangeDeg!!, 1f)
        assertTrue(f.postStdG!! < 0.1f)
        assertTrue(e.assessment.confidence > 0.8f)
    }

    @Test
    fun fallWhileHoldingPhone_withoutFreeFall_isDetected() {
        val s = Sim()
        s.holding()
        s.phase(200, 6f) { along(HAND, 0.75f) } // arm follows the body: no free-fall
        s.impact(6f, axis = X)
        s.lyingDown(axis = X)
        assertEquals(Decision.FALL, s.decision)
        assertEquals(0L, s.lastEvaluation.features.fallingMs)
    }

    @Test
    fun fallWithPhoneInBag_cushioned_isDetected() {
        val s = Sim()
        s.phase(3_500, 0.3f) { wobble(Y, it, 0.03f) }
        s.phase(150, 2f) { along(Y, 0.7f) }
        s.impact(3.2f, ms = 20)
        s.lyingDown(axis = Vec3(0.866f, 0.5f, 0f))
        assertEquals(Decision.FALL, s.decision)
    }

    @Test
    fun stumbleThenFall_isJudgedOnTheMainImpact() {
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(20, 1f) { along(Y, 2.6f) } // stumble step triggers a candidate...
        s.phase(300, 1f) { along(Y, 1f) }
        s.phase(300, 3f) { along(Y, 0.4f) }
        s.impact(4f) // ...re-anchored to the real impact
        s.lyingDown()
        assertEquals(Decision.FALL, s.decision)
        assertEquals(s.impactAt, s.decisions.single().second.features.impactTimeMs)
    }

    @Test
    fun stepBeforeTheFall_doesNotHideTheFall() {
        // Field bug: a step's impact started a candidate and the real landing 1.8 s later was
        // swallowed as "movement after impact".
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(20, 1f) { along(Y, 2.6f) }
        s.phase(1_500, 0.3f) { wobble(Y, it, 0.02f) }
        s.phase(300, 6f) { along(Y, 0.4f) }
        s.impact(3.5f)
        s.lyingDown()
        assertEquals(Decision.FALL, s.decision)
        assertEquals(s.impactAt, s.decisions.single().second.features.impactTimeMs)
        assertEquals(2, s.evaluations.size)
    }

    @Test
    fun cushionedStandingFall_pocket_isDetected() {
        // Field: standing falls onto a mattress landed at 2.6-2.9 g after tipping over at 6-8 rad/s.
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(200, 7f) { along(Y, 0.75f) }
        s.impact(2.8f)
        s.lyingDown()
        assertEquals(Decision.FALL, s.decision)
    }

    @Test
    fun deliberateFallOntoMattress_pocket_isDetected() {
        // Field: the hip drops almost freely (170 ms weightless) after a knee-buckle spike,
        // then the person lies still breathing.
        val s = Sim()
        s.phase(3_500, 0.3f) { wobble(Y, it, 0.02f) }
        s.phase(60, 3f) { along(Y, 3.1f) }
        s.phase(170, 10f) { along(Y, 0.03f) }
        s.phase(60, 10f) { along(Y, 0.5f) }
        s.impact(8f)
        s.phase(300, 1f) { along(Z, if (it % 2 == 0) 0.7f else 1.3f) }
        s.phase(3_300, 0.1f) { along(Z, if (it % 2 == 0) 1.02f else 0.98f) }
        assertEquals(Decision.FALL, s.decision)
    }

    @Test
    fun noGyroscope_stillDetects() {
        val s = Sim(gyro = false)
        s.chairFall()
        assertEquals(Decision.FALL, s.decision)
        assertNull(s.lastEvaluation.features.rotationBeforeRadS)
    }

    @Test
    fun lowSamplingRate_50Hz_stillDetects() {
        val s = Sim(stepMs = 20)
        s.sittingStill()
        s.phase(300, 2.5f) { along(X, 0.4f) }
        s.impact(4f, ms = 20)
        s.lyingDown()
        assertEquals(Decision.FALL, s.decision)
    }

    @Test
    fun ambiguousEvent_needsConfirmation() {
        // Falling phase, but an impact below 2.5 g; posture change and lying still afterwards.
        val s = Sim()
        s.sittingStill()
        s.phase(200, 2f) { along(X, 0.6f) }
        s.impact(2.4f)
        s.lyingDown()
        assertEquals(Decision.CONFIRM, s.decision)
    }

    // Phone moving on its own -------------------------------------------------------------------

    @Test
    fun phoneRestingUntouched_noCandidates_andLowPowerAfterAMinute() {
        val s = Sim()
        s.restingOnTable(59_000)
        assertFalse(s.detector.isResting)
        s.restingOnTable(2_000)
        assertTrue(s.detector.isResting)
        assertTrue(s.evaluations.isEmpty())
        s.phase(20, 0.5f) { along(Y, 1.2f) } // picked up
        assertFalse(s.detector.isResting)
    }

    @Test
    fun phoneTossedOntoBed_isRejected() {
        val s = Sim()
        s.holding()
        s.phase(100, 2f) { along(HAND, 1.8f) }
        s.phase(400, 6f) { along(Z, 0.03f) }
        s.impact(3.5f)
        s.lyingAlone()
        assertNull(s.decision)
        assertTrue(s.lastEvaluation.assessment.evidence.any { it.name == "phone_in_flight" })
    }

    @Test
    fun gentleSpinningToss_isRejected() {
        // Field data: tossed phones spin at 23-40 rad/s, centripetal force keeps them above 0.25 g.
        val s = Sim()
        s.holding()
        s.phase(300, 25f) { along(X, 0.35f) }
        s.impact(15f)
        s.lyingAlone()
        assertNull(s.decision)
        assertTrue(s.lastEvaluation.assessment.evidence.any { it.name == "phone_spinning_freely" })
    }

    @Test
    fun hardThrow_launchSpike_isRejected() {
        val s = Sim()
        s.holding()
        s.phase(150, 4f) { along(Y, 3.5f) } // throwing motion (also a first candidate)
        s.phase(400, 10f) { along(X, 0.4f) }
        s.impact(6f) // landing re-anchors the candidate
        s.lyingAlone()
        assertNull(s.decision)
        assertTrue(s.lastEvaluation.assessment.evidence.any { it.name == "throw_launch" })
    }

    @Test
    fun phoneDroppedOntoHardFloor_isRejected() {
        val s = Sim()
        s.holding()
        s.phase(450, 1f) { along(Z, 0.02f) }
        s.impact(16f)
        s.lyingAlone()
        assertNull(s.decision)
    }

    @Test
    fun phoneKnockedOffTable_isRejected() {
        val s = Sim()
        s.restingOnTable(3_500)
        s.phase(100, 0.5f) { along(Z, 1.1f) }
        s.phase(350, 3f) { along(Z, 0f) }
        s.impact(10f)
        s.lyingAlone()
        assertNull(s.decision)
        assertEquals(MotionContext.RESTING, s.lastEvaluation.features.contextBefore)
    }

    @Test
    fun pickedUpAndPutDown_isRejected() {
        val s = Sim()
        s.restingOnTable(3_500)
        s.phase(500, 1f) { along(HAND, 1.3f) }
        s.holding(2_000)
        s.phase(20, 0.5f) { along(Z, 2.1f) } // set down firmly: a candidate, but no fall sequence
        s.restingOnTable(4_000)
        assertNull(s.decision)
    }

    @Test
    fun placedInPocket_isRejected() {
        val s = Sim()
        s.holding()
        s.phase(300, 3f) { along(Y, 1.2f) }
        s.impact(2.2f, ms = 20, axis = Y) // typical pocket jolt; >= 2.5 g with a posture change may ask "Are you OK?"
        s.phase(4_000, 0.1f) { wobble(Y, it, 0.01f) }
        assertNull(s.decision)
    }

    @Test
    fun accidentalBump_singlePeakAlone_isRejected() {
        val s = Sim()
        s.holding()
        s.impact(4f, axis = Y)
        s.holding(4_000)
        assertNull(s.decision)
        assertFalse(s.lastEvaluation.assessment.fallSequence)
    }

    @Test
    fun abruptRotation_noCandidate() {
        val s = Sim()
        s.holding()
        s.phase(200, 15f) { along(HAND, 1.5f) }
        s.holding(4_000)
        assertTrue(s.evaluations.isEmpty())
    }

    // Everyday activity ---------------------------------------------------------------------------

    @Test
    fun walking_isRejected() {
        val s = Sim()
        s.phase(20_000, 3f) { k ->
            when (k % 100) { // 500 ms steps
                in 0..3 -> along(Y, 2.7f) // heel strike
                in 4..33 -> along(Y, 0.6f) // swing
                else -> along(Y, 1.15f)
            }
        }
        assertTrue(s.evaluations.isNotEmpty())
        assertTrue(s.decisions.isEmpty())
    }

    @Test
    fun running_isRejected() {
        val s = Sim()
        s.phase(20_000, 6f) { k ->
            when (k % 70) { // 350 ms strides
                in 0..3 -> along(Y, 4.5f)
                in 4..49 -> along(Y, 1.3f)
                else -> along(Y, 0.2f) // flight phase
            }
        }
        assertTrue(s.decisions.isEmpty())
    }

    @Test
    fun jumping_isRejected() {
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(300, 1f) { along(Y, 0.7f) }
        s.phase(200, 1f) { along(Y, 2.0f) }
        s.phase(400, 1f) { along(Y, 0.05f) }
        s.impact(5f, ms = 20, axis = Y)
        s.phase(4_000, 0.1f) { wobble(Y, it, 0.01f) }
        assertNull(s.decision)
    }

    @Test
    fun smallHopInPocket_isRejected() {
        // Field: little jumps alerted. Short flight, push-off, thigh swing, landing upright again.
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(200, 2f) { along(Y, 0.85f) } // crouch
        s.phase(150, 4f) { along(Y, 2.2f) } // push-off
        s.phase(150, 4f) { along(Y, 0.05f) } // feet off the ground
        s.impact(3.5f, ms = 20, axis = Y)
        s.phase(4_000, 0.2f) { wobble(Y, it, 0.01f) }
        assertNull(s.decision)
        val evidence = s.lastEvaluation.assessment.evidence.map { it.name }
        assertTrue(evidence.containsAll(listOf("airborne_briefly", "push_off", "orientation_unchanged")))
    }

    @Test
    fun walkingDownStairs_isRejected() {
        val s = Sim()
        s.phase(20_000, 2.5f) { k ->
            when (k % 120) { // 600 ms steps
                in 0..23 -> along(Y, 0.5f)
                in 24..27 -> along(Y, 3.2f)
                else -> along(Y, 1.1f)
            }
        }
        assertTrue(s.decisions.isEmpty())
    }

    @Test
    fun sittingDownHard_onlyAsksForConfirmation() {
        // Known trade-off: with the phone in a pocket this looks like a soft fall onto a bed.
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(200, 2f) { along(Y, 0.7f) }
        s.impact(2.3f, ms = 20, axis = X)
        s.sittingStill(4_000)
        assertEquals(Decision.CONFIRM, s.decision) // never an immediate alert
    }

    @Test
    fun sittingDownGently_noCandidate() {
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(400, 1f) { along(Y, 0.85f) }
        s.phase(40, 1f) { along(X, 1.7f) }
        s.sittingStill(4_000)
        assertTrue(s.evaluations.isEmpty())
    }

    @Test
    fun softPocketFallOntoMattress_asksForConfirmation() {
        // Field: 2.1-2.5 g landings, slow tipping (2.6-3.7 rad/s), posture change, then still.
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(100, 3f) { along(Y, 0.7f) }
        s.impact(2.2f, ms = 20)
        s.lyingDown()
        assertEquals(Decision.CONFIRM, s.decision)
    }

    @Test
    fun lyingDownOnBed_noCandidate() {
        val s = Sim()
        s.phase(3_500, 0.1f) { wobble(Y, it, 0.01f) }
        s.phase(800, 1f) { along(Y, 0.85f) }
        s.phase(100, 1f) { along(X, 1.6f) }
        s.lyingDown(axis = X)
        assertTrue(s.evaluations.isEmpty())
    }

    @Test
    fun vehicleVibrationWithPotholes_isRejected() {
        val s = Sim()
        s.phase(20_000, 0.3f) { k ->
            when (k % 1_000) { // pothole every 5 s
                in 0..11 -> along(X, 0.75f)
                in 12..15 -> along(X, 2.8f)
                else -> wobble(X, k, 0.08f)
            }
        }
        assertTrue(s.decisions.isEmpty())
    }

    @Test
    fun cycling_isRejected() {
        val s = Sim()
        s.phase(20_000, 4f) { k ->
            val bump = k % 600 in 0..3 // road bump every 3 s
            if (bump) along(Z, 3f) else along(Z, 1f + 0.6f * sin(2 * PI.toFloat() * 1.3f * k * 0.005f))
        }
        assertTrue(s.decisions.isEmpty())
    }

    // One alert per event ---------------------------------------------------------------------------

    @Test
    fun cooldown_preventsRepeatedAlerts() {
        val s = Sim()
        s.chairFall()
        assertEquals(1, s.decisions.size)

        s.detector.reset()
        s.chairFall() // within 30 s of the first impact
        assertEquals(1, s.decisions.size)

        s.sittingStill(25_000)
        s.chairFall()
        assertEquals(2, s.decisions.size)
    }

    @Test
    fun activeAlert_suppressesNewCandidatesUntilReset() {
        val s = Sim()
        s.chairFall()
        s.sittingStill(30_000)
        s.chairFall()
        assertEquals(1, s.decisions.size)
    }
}
