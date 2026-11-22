package com.example.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.ai.PersonalityContextMode
import com.example.ai.VoiceInflectionStyle
import com.example.ai.VoicePersonalityProfile
import com.example.ai.VoicePhase
import com.example.ui.components.SarahVoiceWaveformCanvas
import com.example.ui.components.VoiceWaveformSampler
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.SarahTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SarahVoiceWaveformCanvasTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun resolveContextWaveSpec_mapsContextModesAndInflectionsDistinctly() {
        val deadpanSpec = VoiceWaveformSampler.resolveContextWaveSpec(
            contextMode = PersonalityContextMode.CASUAL_SARCASM,
            voiceProfile = VoicePersonalityProfile(
                contextMode = PersonalityContextMode.CASUAL_SARCASM,
                inflection = VoiceInflectionStyle.DEADPAN_WIT
            )
        )
        val codingSpec = VoiceWaveformSampler.resolveContextWaveSpec(
            contextMode = PersonalityContextMode.TECHNICAL_CODING,
            voiceProfile = VoicePersonalityProfile(
                contextMode = PersonalityContextMode.TECHNICAL_CODING,
                inflection = VoiceInflectionStyle.FORMAL_PRECISION
            )
        )
        val terminalSpec = VoiceWaveformSampler.resolveContextWaveSpec(
            contextMode = PersonalityContextMode.CASUAL_SARCASM,
            voiceProfile = VoicePersonalityProfile(
                contextMode = PersonalityContextMode.CASUAL_SARCASM,
                inflection = VoiceInflectionStyle.FORMAL_PRECISION,
                isTerminalFormal = true
            )
        )
        val academicSpec = VoiceWaveformSampler.resolveContextWaveSpec(
            contextMode = PersonalityContextMode.ACADEMIC_RESEARCH,
            voiceProfile = VoicePersonalityProfile(
                contextMode = PersonalityContextMode.ACADEMIC_RESEARCH,
                inflection = VoiceInflectionStyle.ANALYTICAL_AUTHORITATIVE
            )
        )
        val empatheticSpec = VoiceWaveformSampler.resolveContextWaveSpec(
            contextMode = PersonalityContextMode.CASUAL_SARCASM,
            voiceProfile = VoicePersonalityProfile(
                contextMode = PersonalityContextMode.CASUAL_SARCASM,
                inflection = VoiceInflectionStyle.EMPATHETIC_WARM
            )
        )
        val errorSpec = VoiceWaveformSampler.resolveContextWaveSpec(
            contextMode = PersonalityContextMode.TECHNICAL_CODING,
            phase = VoicePhase.ERROR
        )

        assertEquals("DEADPAN • MAX BLACK", deadpanSpec.badgeLabel)
        assertEquals("FORMAL • CODING", codingSpec.badgeLabel)
        assertEquals("FORMAL • TERMINAL", terminalSpec.badgeLabel)
        assertEquals("ANALYTICAL • ACADEMIC", academicSpec.badgeLabel)
        assertEquals("EMPATHETIC • WARM", empatheticSpec.badgeLabel)

        // Architectural / Coding wave is higher frequency, crisper, and uses more grid ticks
        assertTrue(codingSpec.cycles > academicSpec.cycles)
        assertTrue(academicSpec.cycles > empatheticSpec.cycles)
        assertTrue(codingSpec.squareness > empatheticSpec.squareness)
        assertTrue(codingSpec.gridDensity > empatheticSpec.gridDensity)
        assertTrue(empatheticSpec.glowWidthDp > codingSpec.glowWidthDp)

        assertNotEquals(deadpanSpec.primaryColor, codingSpec.primaryColor)
        assertNotEquals(codingSpec.primaryColor, academicSpec.primaryColor)
        assertNotEquals(academicSpec.primaryColor, empatheticSpec.primaryColor)
        assertEquals(CrimsonAlert, errorSpec.primaryColor)
    }

    @Test
    fun evaluateContextWaveDisplacement_staysBoundedTapersEdgesAndShapesSquareness() {
        val edgeStart = VoiceWaveformSampler.evaluateContextWaveDisplacement(
            u = 0f,
            phaseRadians = 0.8f,
            amplitudeEnvelope = 1.0f,
            cycles = 3.2f,
            harmonic2Amp = 0.25f,
            harmonic3Amp = 0.15f,
            squareness = 0.72f
        )
        val edgeEnd = VoiceWaveformSampler.evaluateContextWaveDisplacement(
            u = 1f,
            phaseRadians = 0.8f,
            amplitudeEnvelope = 1.0f,
            cycles = 3.2f,
            harmonic2Amp = 0.25f,
            harmonic3Amp = 0.15f,
            squareness = 0.72f
        )
        assertTrue(abs(edgeStart) < 0.001f)
        assertTrue(abs(edgeEnd) < 0.001f)

        val sineMid = VoiceWaveformSampler.evaluateContextWaveDisplacement(
            u = 0.37f,
            phaseRadians = 0.4f,
            amplitudeEnvelope = 0.85f,
            cycles = 2.0f,
            harmonic2Amp = 0.2f,
            harmonic3Amp = 0.1f,
            squareness = 0f
        )
        val squaredMid = VoiceWaveformSampler.evaluateContextWaveDisplacement(
            u = 0.37f,
            phaseRadians = 0.4f,
            amplitudeEnvelope = 0.85f,
            cycles = 2.0f,
            harmonic2Amp = 0.2f,
            harmonic3Amp = 0.1f,
            squareness = 0.72f
        )

        assertTrue(sineMid in -1f..1f)
        assertTrue(squaredMid in -1f..1f)
        // Waveshaping expands mid-amplitude toward crisp architectural plateaus
        assertTrue(abs(squaredMid) > abs(sineMid))
    }

    @Test
    fun waveformCanvas_updatesContextBadgeAndProsodyReadoutOnContextModeChange() {
        val contextModeState = mutableStateOf(PersonalityContextMode.CASUAL_SARCASM)
        val voiceProfileState = mutableStateOf(
            VoicePersonalityProfile(
                contextMode = PersonalityContextMode.CASUAL_SARCASM,
                inflection = VoiceInflectionStyle.DEADPAN_WIT,
                pitch = 0.87f,
                speechRate = 0.94f
            )
        )

        composeRule.setContent {
            SarahTheme {
                SarahVoiceWaveformCanvas(
                    isListening = false,
                    isProcessing = true,
                    rmsDb = 5.2f,
                    phase = VoicePhase.PROCESSING,
                    contextMode = contextModeState.value,
                    voiceProfile = voiceProfileState.value,
                    compact = false
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sarah_voice_waveform_canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_waveform_context_badge").assertIsDisplayed()
        composeRule.onNodeWithText("DEADPAN • MAX BLACK").assertIsDisplayed()
        composeRule.onNodeWithText("0.87x pitch • 0.94x").assertIsDisplayed()

        // Transition to Technical Coding (Formal Precision)
        composeRule.runOnUiThread {
            contextModeState.value = PersonalityContextMode.TECHNICAL_CODING
            voiceProfileState.value = VoicePersonalityProfile(
                contextMode = PersonalityContextMode.TECHNICAL_CODING,
                inflection = VoiceInflectionStyle.FORMAL_PRECISION,
                pitch = 0.96f,
                speechRate = 1.05f
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("FORMAL • CODING").assertIsDisplayed()
        composeRule.onNodeWithText("0.96x pitch • 1.05x").assertIsDisplayed()

        // Transition to Academic Research (Analytical Authoritative)
        composeRule.runOnUiThread {
            contextModeState.value = PersonalityContextMode.ACADEMIC_RESEARCH
            voiceProfileState.value = VoicePersonalityProfile(
                contextMode = PersonalityContextMode.ACADEMIC_RESEARCH,
                inflection = VoiceInflectionStyle.ANALYTICAL_AUTHORITATIVE,
                pitch = 0.92f,
                speechRate = 0.96f
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ANALYTICAL • ACADEMIC").assertIsDisplayed()

        // Transition to Empathetic Warm conversation
        composeRule.runOnUiThread {
            contextModeState.value = PersonalityContextMode.CASUAL_SARCASM
            voiceProfileState.value = VoicePersonalityProfile(
                contextMode = PersonalityContextMode.CASUAL_SARCASM,
                inflection = VoiceInflectionStyle.EMPATHETIC_WARM,
                pitch = 0.84f,
                speechRate = 0.88f
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EMPATHETIC • WARM").assertIsDisplayed()
    }
}
