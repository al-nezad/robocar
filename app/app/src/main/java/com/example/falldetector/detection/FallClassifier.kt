package com.example.falldetector.detection

import kotlin.math.exp

enum class Decision(val wire: String) {
    FALL("fall"),
    CONFIRM("needs_confirmation"),
    REJECT("rejected"),
}

data class Evidence(val name: String, val points: Int)

/**
 * Result of Stage E. [confidence] is a heuristic 0..1 mapping of [score], not a calibrated
 * probability: motion sensors alone cannot separate every phone drop from every human fall.
 */
data class Assessment(
    val decision: Decision,
    val score: Int,
    val confidence: Float,
    val evidence: List<Evidence>,
    val fallSequence: Boolean,
)

/** Stage E: turns features into a score from independent pieces of evidence, then a decision. */
class FallClassifier(private val c: DetectionConfig = DetectionConfig()) {

    fun assess(f: FallFeatures): Assessment {
        val w = c.weights
        val evidence = mutableListOf<Evidence>()
        fun add(name: String, points: Int) {
            if (points != 0) evidence += Evidence(name, points)
        }

        val strongFall = f.fallingMs >= c.minFallingMs
        val weakFall = f.weakFallingMs >= c.minWeakFallingMs
        val rotation = f.rotationBeforeRadS

        // Stage C gate: an impact alone is never a fall. Free-fall and rotation are not required,
        // but at least one sign of the body going down must precede the impact.
        val fallSequence = strongFall || weakFall ||
            (rotation != null && rotation >= c.rotationMinRadS) ||
            f.fallVelocityMs >= c.velocityModerateMs ||
            f.peakImpactG >= c.sequenceImpactG

        // Signs of a person falling.
        when {
            f.peakImpactG >= c.impactStrongG -> add("impact_strong", w.impactStrong)
            f.peakImpactG >= c.impactModerateG -> add("impact_moderate", w.impactModerate)
        }
        when {
            strongFall -> add("falling_phase", w.fallingStrong)
            weakFall -> add("partial_falling_phase", w.fallingWeak)
        }
        when {
            f.fallVelocityMs >= c.velocityHighMs -> add("fall_velocity_high", w.velocityHigh)
            f.fallVelocityMs >= c.velocityModerateMs -> add("fall_velocity", w.velocityModerate)
        }
        if (rotation != null) {
            when {
                rotation > c.extremeSpinRadS -> add("phone_spinning_freely", w.extremeSpin)
                rotation > c.freeSpinRadS -> add("phone_spinning", w.freeSpin)
                rotation >= c.rotationFastRadS -> add("body_tipping_over", w.bodyRotationFast)
                rotation >= c.rotationMinRadS -> add("body_rotation", w.bodyRotation)
            }
        }
        f.orientationChangeDeg?.let { angle ->
            when {
                angle >= c.orientationChangedDeg -> add("orientation_changed", w.orientationChanged)
                angle < c.orientationUnchangedDeg -> add("orientation_unchanged", w.orientationUnchanged)
            }
        }

        // Signs of the phone moving on its own, or of ordinary activity.
        // A body that drops almost freely (deliberate fall onto a mattress, pocket at the hip) looks
        // briefly airborne and may show a knee-buckle spike first. If the event ends with a person
        // lying down, those are not signs of a hop or a throw.
        val endedLyingDown = (f.orientationChangeDeg ?: 0f) >= c.orientationChangedDeg &&
            f.postStdG != null && f.postStdG >= c.lyingStillMinStdG && f.postStdG <= c.lyingStillMaxStdG
        when {
            f.weightlessMs >= c.weightlessMinMs -> add("phone_in_flight", w.phoneInFlight)
            f.weightlessMs >= c.airborneMinMs && !endedLyingDown -> add("airborne_briefly", w.airborneBriefly)
        }
        when {
            f.launchPeakG >= c.throwLaunchG && !endedLyingDown -> add("throw_launch", w.throwLaunch)
            f.launchPeakG >= c.pushOffG -> add("push_off", w.pushOff)
        }
        when (f.contextBefore) {
            MotionContext.RESTING -> add("phone_resting_before", w.restingBefore)
            MotionContext.VIGOROUS -> add("vigorous_before", w.vigorousBefore)
            else -> Unit
        }
        f.postStdG?.let { std ->
            when {
                std > c.maxPostFallStdG -> add("active_after_impact", w.activeAfterImpact)
                std <= c.deadStillStdG && f.postFlat -> add("lying_alone_on_surface", w.lyingAloneAfter)
                std > c.deadStillStdG -> add("person_down", w.personDown)
            }
        }

        val score = evidence.sumOf { it.points }

        // Soft landing (mattress, sofa) followed by a posture change and stillness: as likely a soft
        // fall as sitting down hard, so ask rather than ignore.
        val orientation = f.orientationChangeDeg ?: 0f
        val fallMotion = strongFall || weakFall || f.fallVelocityMs >= c.velocityModerateMs
        val softFall = f.peakImpactG < c.impactModerateG &&
            orientation >= c.softFallMinOrientationDeg &&
            (fallMotion || orientation >= c.softFallLargeOrientationDeg) &&
            f.postStdG != null && f.postStdG > c.deadStillStdG && f.postStdG <= c.maxPostFallStdG

        val decision = when {
            !fallSequence -> Decision.REJECT
            score >= c.fallScore -> Decision.FALL
            score >= c.confirmScore -> Decision.CONFIRM
            softFall && score >= c.softFallMinScore -> Decision.CONFIRM.also {
                evidence += Evidence("soft_landing_with_posture_change", 0)
            }
            else -> Decision.REJECT
        }
        val midpoint = (c.fallScore + c.confirmScore) / 2f
        val confidence = (1.0 / (1.0 + exp(-(score - midpoint) / 1.2))).toFloat()
        return Assessment(decision, score, confidence, evidence, fallSequence)
    }
}
