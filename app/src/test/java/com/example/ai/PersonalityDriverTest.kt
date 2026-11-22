package com.example.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalityDriverTest {

    @Test
    fun modulateResponse_playfulSentimentBoostsSassSarcasmAndQuickWit() {
        val driver = PersonalityDriver()
        val playfulAffect = SensorAffectSnapshot(
            state = PredictedEmotionalState.ENERGIZED_PLAYFUL,
            arousal = 0.62f,
            valence = 0.45f
        )
        val query = "Haha roast me with your best sarcastic joke!"
        val context = MaxBlackPersonaEngine.analyzeContext(
            query = query,
            expert = CognitiveExpert.EMPATHIC_CHAT,
            affect = playfulAffect,
            adultModeUnlocked = false
        )

        val result = driver.modulateResponse(
            rawResponse = "You want a joke?",
            query = query,
            context = context,
            affect = playfulAffect,
            adultModeUnlocked = false
        )

        assertEquals("Playful", result.sentiment.label)
        assertTrue(result.effectiveWeights.sass >= 0.90f)
        assertTrue(result.effectiveWeights.sarcasm >= 0.90f)
        assertTrue(result.effectiveWeights.quickWit >= 0.90f)
        assertTrue(result.modulatedResponse.length > "You want a joke?".length)
        assertEquals(1L, driver.state.value.totalModulations)
    }

    @Test
    fun modulateResponse_vulnerableSentimentLowersSarcasmAndRaisesWarmLoyalty() {
        val driver = PersonalityDriver()
        val drainedAffect = SensorAffectSnapshot(
            state = PredictedEmotionalState.EXHAUSTED_DRAINED,
            arousal = 0.18f,
            valence = -0.35f
        )
        val query = "I am completely stressed, exhausted, and overwhelmed today"
        val context = MaxBlackPersonaEngine.analyzeContext(
            query = query,
            expert = CognitiveExpert.EMPATHIC_CHAT,
            affect = drainedAffect,
            adultModeUnlocked = false
        )

        val result = driver.modulateResponse(
            rawResponse = "Take a breath.",
            query = query,
            context = context,
            affect = drainedAffect,
            adultModeUnlocked = false
        )

        assertEquals("Vulnerable", result.sentiment.label)
        assertTrue(
            "Sarcasm should drop sharply when user is vulnerable",
            result.effectiveWeights.sarcasm < result.baseWeights.sarcasm - 0.35f
        )
        assertTrue(
            "Warm loyalty should rise sharply when user is vulnerable",
            result.effectiveWeights.warmLoyalty >= 0.85f
        )
    }

    @Test
    fun setTraitWeightAndReset_updatesStateFlowCorrectly() {
        val driver = PersonalityDriver()
        driver.setTraitWeight(PersonalityTrait.SASS, 0.99f)
        driver.setTraitWeight(PersonalityTrait.SARCASM, 0.42f)

        assertEquals(0.99f, driver.state.value.baseWeights.sass, 0.001f)
        assertEquals(0.42f, driver.state.value.baseWeights.sarcasm, 0.001f)

        driver.resetToMaxBlackBaseline()
        assertEquals(0.84f, driver.state.value.baseWeights.sass, 0.001f)
        assertEquals(0.86f, driver.state.value.baseWeights.sarcasm, 0.001f)
    }

    @Test
    fun setContextMode_switchesBetweenAcademicTechnicalAndCasualSarcasmWeights() {
        val driver = PersonalityDriver()

        driver.setContextMode(PersonalityContextMode.ACADEMIC_RESEARCH)
        assertEquals(PersonalityContextMode.ACADEMIC_RESEARCH, driver.state.value.activeContextMode)
        assertTrue(driver.state.value.effectiveWeights.sarcasm <= 0.15f)
        assertTrue(driver.state.value.effectiveWeights.sass <= 0.20f)

        driver.setContextMode(PersonalityContextMode.TECHNICAL_CODING)
        assertEquals(PersonalityContextMode.TECHNICAL_CODING, driver.state.value.activeContextMode)
        assertTrue(driver.state.value.effectiveWeights.quickWit >= 0.75f)
        assertTrue(driver.state.value.effectiveWeights.sarcasm <= 0.35f)

        driver.setContextMode(PersonalityContextMode.CASUAL_SARCASM)
        assertEquals(PersonalityContextMode.CASUAL_SARCASM, driver.state.value.activeContextMode)
        assertTrue(driver.state.value.effectiveWeights.sass >= 0.85f)
        assertTrue(driver.state.value.effectiveWeights.sarcasm >= 0.85f)
    }
}
