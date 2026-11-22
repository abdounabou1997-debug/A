package com.example.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceWaveformSamplerTest {

    @Test
    fun normalizeRmsDb_mapsSpeechRecognizerRangeToUnitInterval() {
        assertEquals(0f, VoiceWaveformSampler.normalizeRmsDb(-2f), 0.001f)
        assertEquals(0.5f, VoiceWaveformSampler.normalizeRmsDb(5f), 0.001f)
        assertEquals(1f, VoiceWaveformSampler.normalizeRmsDb(12f), 0.001f)
        assertEquals(0f, VoiceWaveformSampler.normalizeRmsDb(Float.NaN), 0.001f)
    }

    @Test
    fun appendSample_maintainsFixedCapacityRingBuffer() {
        var buffer = emptyList<Float>()
        repeat(40) { idx ->
            buffer = VoiceWaveformSampler.appendSample(buffer, idx / 40f, capacity = 16)
        }
        assertEquals(16, buffer.size)
        assertEquals(39f / 40f, buffer.last(), 0.001f)
    }

    @Test
    fun computeBarHeightFraction_respondsToListeningProcessingAndIdleStates() {
        val listeningCenter = VoiceWaveformSampler.computeBarHeightFraction(
            sample = 0.90f,
            index = 16,
            totalBars = 32,
            phaseRadians = 1.0f,
            isListening = true,
            isProcessing = false
        )
        val idleCenter = VoiceWaveformSampler.computeBarHeightFraction(
            sample = 0.90f,
            index = 16,
            totalBars = 32,
            phaseRadians = 1.0f,
            isListening = false,
            isProcessing = false
        )
        val processingCenter = VoiceWaveformSampler.computeBarHeightFraction(
            sample = 0.10f,
            index = 16,
            totalBars = 32,
            phaseRadians = 1.2f,
            isListening = false,
            isProcessing = true
        )

        assertTrue("Listening amplitude should exceed idle", listeningCenter > idleCenter * 2f)
        assertTrue("Processing wave should exceed idle baseline", processingCenter > idleCenter)
    }
}
