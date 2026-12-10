package com.example.falldetector.detection

/** What to do when the evidence is ambiguous (score between [DetectionConfig.confirmScore] and [DetectionConfig.fallScore]). */
enum class AmbiguousAction {
    /** Ask "Are you OK?" with a countdown; alert on timeout or "Send alert". */
    PROMPT,

    /** Treat as a fall. */
    ALERT,

    /** Drop it. */
    IGNORE,
}

/**
 * Points each piece of evidence adds to the fall score (Stage E). Positive = looks like a person
 * falling, negative = looks like the phone moving on its own or normal activity.
 */
data class EvidenceWeights(
    val impactModerate: Int = 2,
    val impactStrong: Int = 3,
    val fallingStrong: Int = 2,
    val fallingWeak: Int = 1,
    val velocityModerate: Int = 1,
    val velocityHigh: Int = 2,
    val bodyRotation: Int = 1,
    val bodyRotationFast: Int = 2,
    val orientationChanged: Int = 1,
    val personDown: Int = 1,
    /** Ending in the same posture (jump, bump, vibration); field jumps 7-11°, falls 25-86°. */
    val orientationUnchanged: Int = -3,
    /** Feet off the ground: field jumps 141 ms weightless, body falls 0-21 ms. */
    val airborneBriefly: Int = -3,
    /** Jumping or running just before. */
    val vigorousBefore: Int = -2,
    /** Push-off just before the low-g phase (jump take-off). */
    val pushOff: Int = -1,
    val phoneInFlight: Int = -8,
    val throwLaunch: Int = -4,
    val freeSpin: Int = -3,
    val extremeSpin: Int = -6,
    val activeAfterImpact: Int = -5,
    val restingBefore: Int = -4,
    val lyingAloneAfter: Int = -2,
)

/**
 * All detection thresholds. Defaults are calibrated against field tests on a Galaxy S24 Ultra
 * (LSM6DSV, 200 Hz): chair falls onto a mattress with the phone in a trouser pocket, bed throws,
 * spinning tosses, and getting up after a fall. Times in ms, accelerations in g, rotation in rad/s.
 */
data class DetectionConfig(
    // Stage A: motion context before the event (window ending preWindowMs before impact).
    val contextWindowMs: Long = 2_000,
    val restingMaxStdG: Float = 0.0025f,
    val restingMaxGyroRadS: Float = 0.015f,
    val flatMaxTiltDeg: Float = 8f,
    val contextStillStdG: Float = 0.05f,
    val contextLightStdG: Float = 0.15f,
    val contextActiveStdG: Float = 0.4f,

    // Stage B: candidate trigger.
    /** Low on purpose: cushioned falls (mattress, field tests) land at 2.5-2.9 g. Scoring decides. */
    val impactTriggerG: Float = 2.0f,

    // Stage C: fall sequence before the impact.
    val preWindowMs: Long = 1_200,
    val fallingThresholdG: Float = 0.65f,
    val minFallingMs: Long = 80,
    val weakFallingThresholdG: Float = 0.8f,
    val minWeakFallingMs: Long = 60,
    val weightlessThresholdG: Float = 0.25f,
    val weightlessMinMs: Long = 180,
    /** Shorter weightless stretches from this long on mean a hop: the body left the ground. */
    val airborneMinMs: Long = 80,
    /** Push-off between this and [throwLaunchG] just before the fall counts as a jump take-off. */
    val pushOffG: Float = 2.0f,
    /** Above stumble heel strikes (~2.5 g); field falls showed at most 2.2 g just before falling. */
    val throwLaunchG: Float = 3.0f,
    val throwLaunchWindowMs: Long = 300,
    val velocityModerateMs: Float = 1.0f,
    val velocityHighMs: Float = 1.8f,
    val rotationMinRadS: Float = 1.5f,
    /** Tipping over: field falls 4-9 rad/s, sitting down about 2 rad/s. */
    val rotationFastRadS: Float = 4f,
    val freeSpinRadS: Float = 15f,
    val extremeSpinRadS: Float = 20f,
    val preFallRotationMs: Long = 500,
    val impactShockGuardMs: Long = 15,
    /** Sensitive on purpose: cushioned field falls landed at 2.6-3.1 g. */
    val impactModerateG: Float = 2.5f,
    val impactStrongG: Float = 4.0f,
    /** An impact this hard counts as a plausible fall sequence even without dip or rotation. */
    val sequenceImpactG: Float = 4.5f,
    /** Impact peak and after-impact rotation are taken from this window after the impact. */
    val peakWindowMs: Long = 300,
    val postImpactShockGuardMs: Long = 30,

    // Stage D: after the impact.
    val settleMs: Long = 1_000,
    /** Decision time after the impact. */
    val postWindowMs: Long = 3_000,
    /** Field: people down up to 0.36 g (settling on a mattress), people getting up 0.43 g and more. */
    val maxPostFallStdG: Float = 0.40f,
    val deadStillStdG: Float = 0.004f,
    /**
     * A person lying still after the event moves a little (breathing), unlike a phone alone (<= 0.004 g)
     * or someone standing again. Field pocket fall onto a mattress: 0.016 g; jumps 0.106-0.33 g.
     */
    val lyingStillMinStdG: Float = 0.005f,
    val lyingStillMaxStdG: Float = 0.08f,
    /** Field standing falls into a mattress changed the phone's orientation by 42-63°. */
    val orientationChangedDeg: Float = 35f,
    val orientationUnchangedDeg: Float = 20f,

    // Stage E: scoring.
    val weights: EvidenceWeights = EvidenceWeights(),
    val fallScore: Int = 6,
    val confirmScore: Int = 5,
    /**
     * Soft pocket falls (cushioned landing below impactModerateG, field 2.1-2.5 g) look like sitting
     * down hard. With a posture change and stillness afterwards they ask "Are you OK?" from this score.
     */
    val softFallMinScore: Int = 3,
    val softFallMinOrientationDeg: Float = 30f,
    /** Without a dip or downward speed, a soft fall needs at least this posture change. */
    val softFallLargeOrientationDeg: Float = 60f,

    // Stage F: alerting.
    val cooldownMs: Long = 30_000,
    val ambiguousAction: AmbiguousAction = AmbiguousAction.PROMPT,
    val confirmationTimeoutMs: Long = 30_000,
    /** Alarm: vibration starts at once, the sound this long after the fall is detected. */
    val alarmSoundDelayMs: Long = 10_000,

    // Battery: low-power sampling while the phone lies flat and still.
    val restingModeAfterMs: Long = 60_000,
    val restingMaxDeviationG: Float = 0.03f,
    val gravityTimeConstantS: Float = 0.5f,

    /** Sensor history kept for analysis; must cover context + pre + post windows. */
    val historyMs: Long = 7_000,
)
