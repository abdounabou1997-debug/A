package com.example.ui.components

import com.example.ai.SynapticEventType
import com.example.ai.SynapticFiringEvent
import com.example.data.local.HebbianMemoryNodeEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SynapticHeatmapAnalyzerTest {

    @Test
    fun buildSnapshot_ranksHottestTopicAndAppliesLiveEventBoost() {
        val now = 1_700_000_000_000L
        val nodes = listOf(
            HebbianMemoryNodeEntity(
                nodeId = "n1",
                conceptLabel = "Kotlin Coroutines",
                domain = "Coding",
                source = "github",
                vector64Csv = "0.1,0.2",
                activationEnergy = 0.92f,
                synapticWeight = 0.88f,
                firingCount = 24L,
                lastFiredAtMs = now - 5_000L
            ),
            HebbianMemoryNodeEntity(
                nodeId = "n2",
                conceptLabel = "Dormant Archive",
                domain = "Storage",
                source = "storage",
                vector64Csv = "0.1,0.1",
                activationEnergy = 0.14f,
                synapticWeight = 0.20f,
                firingCount = 1L,
                lastFiredAtMs = now - 3_600_000L
            )
        )
        val liveEvents = listOf(
            SynapticFiringEvent(
                sequenceNumber = 1L,
                timestampMs = now - 2_000L,
                type = SynapticEventType.FORWARD_PASS,
                expertLabel = "Coding",
                conceptLabel = "Kotlin Coroutines",
                activeNeurons = 42,
                totalNeurons = 64,
                confidence = 0.93f,
                synapticEnergy = 1.4f
            ),
            SynapticFiringEvent(
                sequenceNumber = 2L,
                timestampMs = now - 1_000L,
                type = SynapticEventType.HEBBIAN_OJA,
                expertLabel = "Coding",
                conceptLabel = "Kotlin Coroutines",
                activeNeurons = 46,
                totalNeurons = 64,
                confidence = 0.95f,
                synapticEnergy = 1.6f
            )
        )

        val snapshot = SynapticHeatmapAnalyzer.buildSnapshot(
            hebbianNodes = nodes,
            recentEvents = liveEvents,
            nowMs = now
        )

        assertEquals(2, snapshot.cells.size)
        assertEquals("Kotlin Coroutines", snapshot.primaryFocusTopic)
        assertEquals("Coding", snapshot.primaryFocusDomain)
        assertTrue(snapshot.cells.first().intensity > snapshot.cells.last().intensity)
        assertTrue(snapshot.cells.first().recentEventBoost > 0f)
        assertEquals(1, snapshot.hotNodeCount)
    }

    @Test
    fun buildSnapshot_fallsBackToLiveEventsWhenHebbianNodesEmpty() {
        val now = 1_700_000_000_000L
        val liveEvents = listOf(
            SynapticFiringEvent(
                sequenceNumber = 1L,
                timestampMs = now - 1_000L,
                type = SynapticEventType.FORWARD_PASS,
                expertLabel = "Research",
                conceptLabel = "Quantum Encryption",
                activeNeurons = 38,
                totalNeurons = 64,
                confidence = 0.89f,
                synapticEnergy = 1.2f
            )
        )

        val snapshot = SynapticHeatmapAnalyzer.buildSnapshot(
            hebbianNodes = emptyList(),
            recentEvents = liveEvents,
            nowMs = now
        )

        assertEquals(1, snapshot.cells.size)
        assertEquals("Quantum Encryption", snapshot.primaryFocusTopic)
        assertTrue(snapshot.peakIntensity > 0.5f)
    }
}
