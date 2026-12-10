package com.example.falldetector.detection

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float) {

    fun magnitude(): Float = sqrt(x * x + y * y + z * z)

    /** Angle to [other] in degrees; null if either vector is zero. */
    fun angleTo(other: Vec3): Float? {
        val n = magnitude() * other.magnitude()
        if (n == 0f) return null
        val cos = ((x * other.x + y * other.y + z * other.z) / n).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos).toDouble()).toFloat()
    }

    /** Tilt of this (gravity) vector from the device z axis, either face up or face down. */
    fun tiltFromFlatDeg(): Float? {
        val n = magnitude()
        if (n == 0f) return null
        return Math.toDegrees(acos((abs(z) / n).coerceIn(0f, 1f).toDouble())).toFloat()
    }
}

data class WindowStats(val count: Int, val meanMagnitude: Float, val stdMagnitude: Float, val mean: Vec3)

/**
 * Fixed-capacity ring buffer of timestamped 3-axis samples; the oldest sample is overwritten when
 * full. Primitive arrays keep the 200 Hz path allocation-free. Timestamps must not decrease.
 */
class SampleBuffer(private val capacity: Int) {

    private val times = LongArray(capacity)
    private val xs = FloatArray(capacity)
    private val ys = FloatArray(capacity)
    private val zs = FloatArray(capacity)
    private val mags = FloatArray(capacity)
    private var head = 0

    var size = 0
        private set

    fun add(timeMs: Long, x: Float, y: Float, z: Float, magnitude: Float) {
        val slot: Int
        if (size < capacity) {
            slot = (head + size) % capacity
            size++
        } else {
            slot = head
            head = (head + 1) % capacity
        }
        times[slot] = timeMs
        xs[slot] = x
        ys[slot] = y
        zs[slot] = z
        mags[slot] = magnitude
    }

    fun clear() {
        head = 0
        size = 0
    }

    private fun slot(i: Int) = (head + i) % capacity

    fun time(i: Int): Long = times[slot(i)]
    fun magnitude(i: Int): Float = mags[slot(i)]
    fun vector(i: Int): Vec3 = slot(i).let { Vec3(xs[it], ys[it], zs[it]) }

    /** First index with time >= [timeMs] ([size] if none). */
    fun indexAtOrAfter(timeMs: Long): Int {
        var lo = 0
        var hi = size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (time(mid) < timeMs) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** Indices with [fromMs] <= time <= [untilMs] (possibly empty). */
    fun range(fromMs: Long, untilMs: Long): IntRange =
        indexAtOrAfter(fromMs) until indexAtOrAfter(untilMs + 1)

    /** Index of the largest magnitude in the window, or null if empty. */
    fun peak(fromMs: Long, untilMs: Long): Int? {
        var best = -1
        for (i in range(fromMs, untilMs)) if (best < 0 || magnitude(i) > magnitude(best)) best = i
        return best.takeIf { it >= 0 }
    }

    fun stats(fromMs: Long, untilMs: Long): WindowStats? {
        val r = range(fromMs, untilMs)
        if (r.isEmpty()) return null
        var mean = 0.0
        var m2 = 0.0
        var sx = 0.0
        var sy = 0.0
        var sz = 0.0
        var n = 0
        for (i in r) {
            val s = slot(i)
            n++
            val d = mags[s] - mean
            mean += d / n
            m2 += d * (mags[s] - mean)
            sx += xs[s]
            sy += ys[s]
            sz += zs[s]
        }
        val std = if (n > 1) sqrt(m2 / (n - 1)) else 0.0
        return WindowStats(n, mean.toFloat(), std.toFloat(), Vec3((sx / n).toFloat(), (sy / n).toFloat(), (sz / n).toFloat()))
    }
}
