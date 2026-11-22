package com.example.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InferenceLatencyMonitorTest {

    @Test
    fun record_computesPercentilesAverageTrendAndHealth() {
        val monitor = InferenceLatencyMonitor(maxSamples = 10, slaTargetMs = 25f)
        assertEquals(LatencyHealthStatus.IDLE, monitor.snapshot.value.healthStatus)

        monitor.record(10.0f, "Coding & GitHub")
        monitor.record(12.0f, "Coding & GitHub")
        monitor.record(14.0f, "Memory & Knowledge")
        val snap = monitor.record(16.0f, "Math & Logic")

        assertEquals(4, snap.samples.size)
        assertEquals(4L, snap.totalInferences)
        assertEquals(16.0f, snap.latestMs, 1e-3f)
        assertEquals(13.0f, snap.averageMs, 1e-3f)
        assertEquals(12.0f, snap.p50Ms, 1e-3f)
        assertEquals(16.0f, snap.p95Ms, 1e-3f)
        assertEquals(10.0f, snap.minMs, 1e-3f)
        assertEquals(16.0f, snap.maxMs, 1e-3f)
        assertEquals(4.0f, snap.trendDeltaMs, 1e-3f) // recent avg (15) - older avg (11)
        assertEquals(LatencyHealthStatus.OPTIMAL, snap.healthStatus)
    }

    @Test
    fun record_transitionsToElevatedAndHighAndRespectsRingBuffer() {
        val monitor = InferenceLatencyMonitor(maxSamples = 4, slaTargetMs = 25f)

        monitor.record(10f, "Empathic Chat")
        monitor.record(30f, "Empathic Chat")
        monitor.record(40f, "Web Research")
        val elevated = monitor.record(45f, "Web Research")
        assertEquals(LatencyHealthStatus.ELEVATED, elevated.healthStatus)

        val high = monitor.record(82f, "Coding & GitHub")
        assertEquals(4, high.samples.size)
        assertEquals(5L, high.totalInferences)
        assertEquals(2L, high.samples.first().sequenceNumber)
        assertEquals(LatencyHealthStatus.HIGH, high.healthStatus)

        monitor.clear()
        assertTrue(monitor.snapshot.value.samples.isEmpty())
        assertEquals(0L, monitor.snapshot.value.totalInferences)
        assertEquals(LatencyHealthStatus.IDLE, monitor.snapshot.value.healthStatus)
    }
}
