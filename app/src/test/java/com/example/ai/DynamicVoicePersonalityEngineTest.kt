package com.example.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicVoicePersonalityEngineTest {

    @Test
    fun onContextModeChanged_updatesActiveProfilePitchSpeedAndInflection() {
        val engine = DynamicVoicePersonalityEngine()

        val casual = engine.onContextModeChanged(PersonalityContextMode.CASUAL_SARCASM)
        assertEquals(VoiceInflectionStyle.DEADPAN_WIT, casual.inflection)
        assertEquals(PersonalityContextMode.CASUAL_SARCASM, engine.activeProfile.value.contextMode)

        val coding = engine.onContextModeChanged(PersonalityContextMode.TECHNICAL_CODING)
        assertEquals(VoiceInflectionStyle.FORMAL_PRECISION, coding.inflection)
        assertTrue(coding.pitch > casual.pitch)
        assertTrue(coding.speechRate > casual.speechRate)

        val academic = engine.onContextModeChanged(PersonalityContextMode.ACADEMIC_RESEARCH)
        assertEquals(VoiceInflectionStyle.ANALYTICAL_AUTHORITATIVE, academic.inflection)
        assertTrue(academic.speechRate < coding.speechRate)
        assertEquals(academic, engine.activeProfile.value)
    }

    @Test
    fun resolveProfile_terminalCommand_forcesFormalPrecisionEvenInCasualMode() {
        val engine = DynamicVoicePersonalityEngine(PersonalityContextMode.CASUAL_SARCASM)

        val profile = engine.resolveProfile(
            contextMode = PersonalityContextMode.CASUAL_SARCASM,
            weights = PersonalityContextMode.CASUAL_SARCASM.defaultWeights,
            isTerminalCommand = true,
            isCodingOrSystemExpert = true
        )

        assertEquals(VoiceInflectionStyle.FORMAL_PRECISION, profile.inflection)
        assertTrue(profile.isTerminalFormal)
        assertTrue(profile.pitch >= 0.92f)
        assertTrue(profile.speechRate >= 1.00f)

        val shaped = DynamicVoicePersonalityEngine.shapeSpeechUtterance(
            rawText = "Honestly, Executed `uname -a` — clean exit!",
            profile = profile
        )
        assertFalse("Formal shaping should strip casual 'Honestly,' lead-in", shaped.startsWith("Honestly"))
        assertFalse("Formal shaping should normalize exclamation marks", shaped.contains("!"))
    }

    @Test
    fun resolveProfile_empatheticConversation_lowersPitchSlowsPaceAndUsesWarmInflection() {
        val engine = DynamicVoicePersonalityEngine()
        val drainedAffect = SensorAffectSnapshot(
            state = PredictedEmotionalState.EXHAUSTED_DRAINED,
            arousal = 0.20f,
            valence = -0.45f
        )
        val analysis = ConversationalContextAnalysis(
            subject = ConversationSubject.EMOTIONAL_SUPPORT,
            seriousness = ConversationSeriousness.REAL_TALK_SERIOUS,
            need = UserNeed.VENTING,
            prosody = VoiceProsodyProfile(0.84f, 0.87f, "Warm"),
            isAdultTopic = false
        )
        val sentiment = SentimentProfile(
            polarity = -0.55f,
            urgency = 0.2f,
            vulnerability = 0.82f,
            playfulness = 0.0f,
            label = "Vulnerable"
        )

        val empathetic = engine.resolveProfile(
            contextMode = PersonalityContextMode.CASUAL_SARCASM,
            weights = PersonalityTraitWeights(sass = 0.45f, sarcasm = 0.25f, quickWit = 0.65f, warmLoyalty = 0.94f),
            analysis = analysis,
            sentiment = sentiment,
            affect = drainedAffect,
            isTerminalCommand = false
        )

        val formal = engine.resolveProfile(
            contextMode = PersonalityContextMode.TECHNICAL_CODING,
            isTerminalCommand = true,
            updateState = false
        )

        assertEquals(VoiceInflectionStyle.EMPATHETIC_WARM, empathetic.inflection)
        assertFalse(empathetic.isTerminalFormal)
        assertTrue("Empathetic voice should be warmer/lower pitched than formal terminal", empathetic.pitch < formal.pitch)
        assertTrue("Empathetic voice should speak more gently/slowly than formal terminal", empathetic.speechRate < formal.speechRate)

        val shaped = DynamicVoicePersonalityEngine.shapeSpeechUtterance(
            rawText = "I hear you — take a slow breath!!",
            profile = empathetic
        )
        assertTrue(shaped.contains("..."))
        assertFalse(shaped.contains("!!"))
    }

    @Test
    fun resolveProfile_adultNoirUnlockedAndPlayfulBanter_selectsDistinctInflections() {
        val engine = DynamicVoicePersonalityEngine()

        val noir = engine.resolveProfile(
            contextMode = PersonalityContextMode.CASUAL_SARCASM,
            weights = PersonalityTraitWeights(candor18Plus = 0.92f),
            analysis = ConversationalContextAnalysis(
                subject = ConversationSubject.ADULT_INTIMACY,
                seriousness = ConversationSeriousness.INTIMATE_ADULT,
                need = UserNeed.INTIMACY_FLIRT,
                prosody = VoiceProsodyProfile(0.80f, 0.86f, "Noir"),
                isAdultTopic = true
            ),
            adultModeUnlocked = true
        )
        assertEquals(VoiceInflectionStyle.NOIR_VELVET, noir.inflection)
        assertTrue(noir.pitch <= 0.84f)

        val banter = engine.resolveProfile(
            contextMode = PersonalityContextMode.CASUAL_SARCASM,
            weights = PersonalityTraitWeights(sass = 0.95f, sarcasm = 0.90f, quickWit = 0.95f),
            sentiment = SentimentProfile(playfulness = 0.82f, label = "Playful"),
            adultModeUnlocked = false
        )
        assertEquals(VoiceInflectionStyle.ENERGIZED_BANTER, banter.inflection)
        assertTrue(banter.pitch > noir.pitch)
        assertTrue(banter.speechRate > noir.speechRate)
    }

    @Test
    fun formatTerminalCommentary_producesFormalStatusMessage() {
        val engine = DynamicVoicePersonalityEngine()
        val okMsg = engine.formatTerminalCommentary("uname -a", exitCode = 0, isBlocked = false, durationMs = 12L)
        val blockedMsg = engine.formatTerminalCommentary("rm -rf /", exitCode = 2, isBlocked = true, durationMs = 2L)

        assertTrue(okMsg.contains("exit code 0"))
        assertTrue(okMsg.contains("12ms"))
        assertTrue(blockedMsg.contains("Security policy blocked"))
    }
}
