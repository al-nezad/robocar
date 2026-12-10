package com.example.falldetector.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleBufferTest {

    private fun buffer(count: Int, capacity: Int = 10) = SampleBuffer(capacity).apply {
        repeat(count) { i -> add(i * 10L, i.toFloat(), 0f, 0f, i.toFloat()) }
    }

    @Test
    fun keepsNewestSamplesWhenFull() {
        val b = buffer(15)
        assertEquals(10, b.size)
        assertEquals(50L, b.time(0))
        assertEquals(140L, b.time(9))
    }

    @Test
    fun rangeIsInclusiveByTime() {
        val b = buffer(15)
        val r = b.range(60, 90)
        assertEquals(listOf(60L, 70L, 80L, 90L), r.map(b::time))
        assertTrue(b.range(200, 300).isEmpty())
        assertTrue(b.range(0, 40).isEmpty()) // already overwritten
    }

    @Test
    fun peakAndStats() {
        val b = buffer(5)
        assertEquals(4, b.peak(0, 100))
        assertNull(b.peak(500, 600))
        val s = b.stats(0, 40)!!
        assertEquals(5, s.count)
        assertEquals(2f, s.meanMagnitude, 1e-6f)
        assertEquals(1.5811f, s.stdMagnitude, 1e-3f)
        assertEquals(2f, s.mean.x, 1e-6f)
    }

    @Test
    fun vectorAngles() {
        assertEquals(90f, Vec3(1f, 0f, 0f).angleTo(Vec3(0f, 0f, 1f))!!, 1e-3f)
        assertEquals(0f, Vec3(0f, 0f, -9.8f).tiltFromFlatDeg()!!, 1e-3f) // face down counts as flat
        assertEquals(45f, Vec3(1f, 0f, 1f).tiltFromFlatDeg()!!, 1e-3f)
    }
}
