package com.example.falldetector.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FallClassifierTest {

    private val classifier = FallClassifier()

    private fun features(
        fallingMs: Long = 0,
        weakFallingMs: Long = fallingMs,
        minG: Float = 0.9f,
        weightlessMs: Long = 0,
        velocity: Float = 0.5f * (1f - minG) * 9.80665f * fallingMs / 1000f,
        launch: Float = 1f,
        rotation: Float? = null,
        impact: Float,
        postStd: Float? = null,
        orientation: Float? = null,
        context: MotionContext = MotionContext.STILL,
        postFlat: Boolean = false,
    ) = FallFeatures(
        impactTimeMs = 0,
        contextBefore = context,
        contextStdG = null,
        fallingMs = fallingMs,
        weakFallingMs = weakFallingMs,
        fallingMinG = minG,
        weightlessMs = weightlessMs,
        fallVelocityMs = velocity,
        launchPeakG = launch,
        rotationBeforeRadS = rotation,
        gyroBefore = null,
        peakImpactG = impact,
        peakAccel = Vec3(0f, 0f, impact * 9.80665f),
        rotationAfterRadS = null,
        gyroAfter = null,
        postStdG = postStd,
        postGyroMeanRadS = null,
        orientationChangeDeg = orientation,
        postFlat = postFlat,
    )

    /**
     * Replay of FallCandidate logs from field tests (Galaxy S24 Ultra, 2026-10-19 04:28-04:34):
     * chair falls onto a mattress with the phone in a trouser pocket, bed throws, spinning tosses,
     * and falls followed by getting up. Labels as reviewed from the logs.
     */
    @Test
    fun fieldRecordings_chairFalls_areDetected() {
        val falls = listOf(
            features(fallingMs = 94, minG = 0.50f, launch = 2.15f, rotation = 6.55f, impact = 3.13f, postStd = 0.097f, orientation = 33f),
            features(fallingMs = 145, minG = 0.45f, launch = 1.06f, rotation = 3.99f, impact = 6.58f, postStd = 0.188f, orientation = 47f),
            features(fallingMs = 153, minG = 0.42f, launch = 2.17f, rotation = 4.48f, impact = 3.23f, postStd = 0.231f, orientation = 36f),
            features(fallingMs = 85, minG = 0.27f, launch = 1.07f, rotation = 4.71f, impact = 3.25f, postStd = 0.209f, orientation = 52f),
            features(fallingMs = 85, minG = 0.25f, launch = 1.67f, rotation = 9.23f, impact = 3.84f, postStd = 0.046f, orientation = 86f),
        )
        falls.forEach { assertEquals(it.toString(), Decision.FALL, classifier.assess(it).decision) }
    }

    @Test
    fun fieldRecordings_spinningTosses_areRejected() {
        val tosses = listOf(
            features(fallingMs = 179, minG = 0.34f, launch = 1.14f, rotation = 40.10f, impact = 17.40f, postStd = 0.234f, orientation = 88f),
            features(fallingMs = 85, minG = 0.28f, launch = 1.44f, rotation = 34.67f, impact = 17.44f, postStd = 0.089f, orientation = 128f),
            features(fallingMs = 422, minG = 0.10f, weightlessMs = 9, launch = 1.75f, rotation = 23.25f, impact = 14.57f, postStd = 0.197f, orientation = 36f),
            features(fallingMs = 490, minG = 0.15f, weightlessMs = 13, launch = 1.73f, rotation = 26.48f, impact = 16.40f, postStd = 0.010f, orientation = 175f),
        )
        tosses.forEach { assertEquals(it.toString(), Decision.REJECT, classifier.assess(it).decision) }
    }

    @Test
    fun fieldRecordings_bedThrows_areRejected() {
        val throws = listOf(
            features(fallingMs = 235, minG = 0.03f, weightlessMs = 201, launch = 1.91f, rotation = 3.43f, impact = 5.26f),
            features(fallingMs = 333, minG = 0.01f, weightlessMs = 311, launch = 1.00f, rotation = 4.57f, impact = 5.72f),
            features(fallingMs = 346, minG = 0.01f, weightlessMs = 307, launch = 0.99f, rotation = 2.01f, impact = 5.05f),
            features(fallingMs = 308, minG = 0.01f, weightlessMs = 273, launch = 1.01f, rotation = 1.42f, impact = 8.05f),
            features(fallingMs = 333, minG = 0.01f, weightlessMs = 269, launch = 0.99f, rotation = 1.38f, impact = 12.11f),
            features(fallingMs = 440, minG = 0.01f, weightlessMs = 371, launch = 0.95f, rotation = 0.82f, impact = 5.17f),
            features(fallingMs = 439, minG = 0.02f, weightlessMs = 375, launch = 1.01f, rotation = 1.73f, impact = 14.19f),
            features(fallingMs = 427, minG = 0.01f, weightlessMs = 414, launch = 2.74f, rotation = 4.47f, impact = 6.04f),
            features(fallingMs = 380, minG = 0.02f, weightlessMs = 329, launch = 1.01f, rotation = 5.00f, impact = 9.06f),
            features(fallingMs = 363, minG = 0.01f, weightlessMs = 337, launch = 2.45f, rotation = 5.10f, impact = 6.27f),
        )
        // Even with the most fall-like post-event signals the flight alone rules them out.
        throws.forEach {
            val worstCase = it.copy(postStdG = 0.05f, orientationChangeDeg = 90f)
            assertEquals(it.toString(), Decision.REJECT, classifier.assess(worstCase).decision)
        }
    }

    @Test
    fun fieldRecordings_gettingUpAfterImpact_isRejected() {
        val gotUp = listOf(
            features(fallingMs = 167, minG = 0.26f, launch = 1.20f, rotation = 8.84f, impact = 3.26f, postStd = 0.486f, orientation = 20f),
            features(fallingMs = 183, minG = 0.34f, launch = 1.11f, rotation = 3.05f, impact = 4.24f, postStd = 0.715f, orientation = 25f),
            features(fallingMs = 136, minG = 0.47f, launch = 0.87f, rotation = 2.07f, impact = 6.81f, postStd = 0.661f, orientation = 2f),
            features(fallingMs = 115, minG = 0.40f, launch = 1.75f, rotation = 5.12f, impact = 3.83f, postStd = 1.007f, orientation = 30f),
            features(fallingMs = 123, minG = 0.46f, launch = 1.02f, rotation = 3.32f, impact = 3.52f, postStd = 0.638f, orientation = 85f),
        )
        gotUp.forEach { assertEquals(it.toString(), Decision.REJECT, classifier.assess(it).decision) }
    }

    /** Second field round (2026-10-19 04:58-05:00): standing falls onto a mattress, 7 ft phone drops. */
    @Test
    fun fieldRecordings_cushionedStandingFalls_areDetected() {
        val falls = listOf(
            features(fallingMs = 0, weakFallingMs = 60, minG = 0.74f, velocity = 0.55f, rotation = 7.91f, impact = 2.91f, postStd = 0.264f, orientation = 42f),
            features(fallingMs = 73, weakFallingMs = 133, minG = 0.43f, velocity = 0.51f, rotation = 6.14f, impact = 2.61f, postStd = 0.182f, orientation = 63f),
        )
        falls.forEach { assertEquals(it.toString(), Decision.FALL, classifier.assess(it).decision) }
    }

    @Test
    fun fieldRecordings_phoneDroppedFromSevenFeet_isRejected() {
        val drops = listOf(
            features(fallingMs = 363, minG = 0.08f, weightlessMs = 268, velocity = 2.96f, launch = 1.6f, rotation = 16.49f, impact = 19.88f, postStd = 0.001f, orientation = 8f, postFlat = true),
            features(fallingMs = 602, minG = 0.02f, weightlessMs = 474, velocity = 6.05f, launch = 1.06f, rotation = 1.40f, impact = 16.66f, postStd = 0.308f, orientation = 25f),
        )
        drops.forEach { assertEquals(it.toString(), Decision.REJECT, classifier.assess(it).decision) }
    }

    /** Third field round (05:15-05:16): small jumps with the phone in a trouser pocket, all alerted before. */
    @Test
    fun fieldRecordings_smallJumpsInPocket_areRejected() {
        val jumps = listOf(
            features(fallingMs = 98, weakFallingMs = 196, minG = 0.30f, velocity = 0.87f, launch = 2.26f, rotation = 3.84f, impact = 3.01f, postStd = 0.106f, orientation = 63f, context = MotionContext.VIGOROUS),
            features(fallingMs = 115, weakFallingMs = 136, minG = 0.33f, velocity = 0.58f, launch = 1.84f, rotation = 5.46f, impact = 3.01f, postStd = 0.177f, orientation = 11f, context = MotionContext.VIGOROUS),
            features(fallingMs = 222, weakFallingMs = 230, minG = 0.03f, weightlessMs = 141, velocity = 1.76f, launch = 1.81f, rotation = 1.80f, impact = 5.82f, postStd = 0.330f, orientation = 7f, context = MotionContext.ACTIVE),
        )
        jumps.forEach { assertEquals(it.toString(), Decision.REJECT, classifier.assess(it).decision) }
    }

    @Test
    fun fieldRecordings_retestFalls_stillDetected() {
        val falls = listOf(
            features(fallingMs = 0, weakFallingMs = 167, minG = 0.68f, velocity = 1.31f, launch = 0.91f, rotation = 5.84f, impact = 3.84f, postStd = 0.256f, orientation = 53f, context = MotionContext.LIGHT),
            features(fallingMs = 55, weakFallingMs = 153, minG = 0.10f, weightlessMs = 21, velocity = 1.39f, launch = 0.98f, rotation = 6.86f, impact = 13.23f, postStd = 0.014f, orientation = 25f, context = MotionContext.LIGHT),
        )
        falls.forEach { assertEquals(it.toString(), Decision.FALL, classifier.assess(it).decision) }
    }

    /** Fourth field round (05:21-05:22): pocket falls onto a mattress mixed with jumps. */
    @Test
    fun fieldRecordings_deliberatePocketFallOntoMattress_isDetected() {
        val fall = features(
            fallingMs = 290, weakFallingMs = 303, minG = 0.03f, weightlessMs = 179, velocity = 2.27f, launch = 3.11f,
            rotation = 11.03f, impact = 10.14f, postStd = 0.016f, orientation = 47f, context = MotionContext.ACTIVE,
        )
        val a = classifier.assess(fall)
        assertEquals(a.toString(), Decision.FALL, a.decision)
        assertFalse(a.evidence.any { it.name == "airborne_briefly" || it.name == "throw_launch" })
    }

    @Test
    fun fieldRecordings_round4JumpsAndGettingUp_areRejected() {
        val others = listOf(
            features(fallingMs = 269, weakFallingMs = 298, minG = 0.03f, weightlessMs = 184, velocity = 2.15f, launch = 6.20f, rotation = 10.11f, impact = 12.02f, postStd = 0.421f, orientation = 47f, context = MotionContext.VIGOROUS),
            features(fallingMs = 252, weakFallingMs = 269, minG = 0.10f, weightlessMs = 140, velocity = 1.80f, launch = 10.0f, rotation = 16.0f, impact = 6.56f, postStd = 0.807f, orientation = 17f, context = MotionContext.VIGOROUS),
            features(fallingMs = 252, weakFallingMs = 269, minG = 0.03f, weightlessMs = 166, velocity = 2.10f, launch = 3.47f, rotation = 9.26f, impact = 6.21f, postStd = 0.095f, orientation = 15f, context = MotionContext.ACTIVE),
            features(fallingMs = 106, weakFallingMs = 196, minG = 0.46f, velocity = 1.00f, launch = 1.09f, rotation = 6.89f, impact = 2.06f, postStd = 1.062f, orientation = 91f, context = MotionContext.LIGHT),
            features(fallingMs = 294, weakFallingMs = 302, minG = 0.03f, weightlessMs = 239, velocity = 2.85f, launch = 2.88f, rotation = 13.48f, impact = 11.18f, postStd = 0.813f, orientation = 37f, context = MotionContext.VIGOROUS),
        )
        others.forEach { assertEquals(it.toString(), Decision.REJECT, classifier.assess(it).decision) }
    }

    /** Fifth field round (06:43-06:49): soft pocket falls onto a mattress landing at 2.1-2.5 g. */
    @Test
    fun fieldRecordings_softPocketFalls_askForConfirmation() {
        val soft = listOf(
            features(fallingMs = 0, weakFallingMs = 68, minG = 0.66f, velocity = 0.23f, launch = 1.42f, rotation = 2.98f, impact = 2.22f, postStd = 0.067f, orientation = 30f),
            features(fallingMs = 64, weakFallingMs = 103, minG = 0.55f, velocity = 0.41f, launch = 1.43f, rotation = 2.59f, impact = 2.09f, postStd = 0.226f, orientation = 43f, context = MotionContext.ACTIVE),
            features(fallingMs = 0, weakFallingMs = 30, minG = 0.67f, velocity = 0.16f, rotation = 3.68f, impact = 2.46f, postStd = 0.215f, orientation = 82f, context = MotionContext.LIGHT),
        )
        soft.forEach {
            val a = classifier.assess(it)
            assertEquals(it.toString(), Decision.CONFIRM, a.decision)
            assertTrue(a.evidence.any { e -> e.name == "soft_landing_with_posture_change" })
        }
    }

    @Test
    fun fieldRecordings_round5_settlingOnMattress_isDetected_gettingUpIsNot() {
        val settling = features(fallingMs = 0, weakFallingMs = 30, minG = 0.73f, velocity = 0.15f, rotation = 6.86f, impact = 2.70f, postStd = 0.358f, orientation = 72f, context = MotionContext.ACTIVE)
        assertEquals(Decision.FALL, classifier.assess(settling).decision)
        val gotUp = features(fallingMs = 103, weakFallingMs = 128, minG = 0.44f, velocity = 0.60f, launch = 2.14f, rotation = 4.53f, impact = 2.58f, postStd = 0.435f, orientation = 80f, context = MotionContext.LIGHT)
        assertEquals(Decision.REJECT, classifier.assess(gotUp).decision)
        val upright = features(fallingMs = 0, weakFallingMs = 124, minG = 0.70f, velocity = 0.50f, launch = 1.06f, rotation = 3.33f, impact = 2.14f, postStd = 0.008f, orientation = 13f, context = MotionContext.ACTIVE)
        assertEquals(Decision.REJECT, classifier.assess(upright).decision)
    }

    @Test
    fun singleImpactWithoutFallSequence_isNeverAFall() {
        val a = classifier.assess(features(impact = 4.4f, rotation = 0.5f, postStd = 0.05f, orientation = 90f))
        assertFalse(a.fallSequence)
        assertEquals(Decision.REJECT, a.decision)
    }

    @Test
    fun freeFallAndRotationAreNotRequired() {
        val a = classifier.assess(features(impact = 6f, postStd = 0.05f, orientation = 90f, velocity = 1.2f))
        assertTrue(a.fallSequence)
        assertEquals(Decision.FALL, a.decision)
    }

    @Test
    fun phoneRestingBefore_isStrongEvidenceAgainst() {
        val f = features(fallingMs = 300, minG = 0.4f, rotation = 3f, impact = 5f, postStd = 0.05f, orientation = 90f)
        assertEquals(Decision.FALL, classifier.assess(f).decision)
        assertEquals(Decision.REJECT, classifier.assess(f.copy(contextBefore = MotionContext.RESTING)).decision)
    }

    @Test
    fun lyingDeadStillAndFlat_lowersScore() {
        val f = features(fallingMs = 300, minG = 0.4f, rotation = 3f, impact = 3.5f, postStd = 0.05f, orientation = 90f)
        val person = classifier.assess(f)
        val alone = classifier.assess(f.copy(postStdG = 0.002f, postFlat = true))
        assertEquals(person.score - 3, alone.score) // loses person_down (+1), gains lying_alone (-2)
    }

    @Test
    fun confidenceGrowsWithScore() {
        val weak = classifier.assess(features(fallingMs = 200, minG = 0.6f, rotation = 2f, impact = 2.4f, postStd = 0.03f, orientation = 90f))
        val strong = classifier.assess(features(fallingMs = 300, minG = 0.3f, rotation = 4f, impact = 6f, postStd = 0.03f, orientation = 90f))
        assertEquals(Decision.CONFIRM, weak.decision)
        assertEquals(Decision.FALL, strong.decision)
        assertTrue(strong.confidence > weak.confidence)
    }
}
