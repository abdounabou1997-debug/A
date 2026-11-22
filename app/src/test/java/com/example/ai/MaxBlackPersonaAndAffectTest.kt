package com.example.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class MaxBlackPersonaAndAffectTest {

    @Test
    fun sensorAffectPredictor_classifiesWiredAnxiousAndLateNightIntimate() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val predictor = SensorAffectPredictor(ctx)

        val wired = predictor.evaluateSignals(
            microTremorRms = 1.45f,
            gyroFidgetRadPerSec = 0.95f,
            ambientLux = 220f,
            isNearFace = false,
            typingBurstTempo = 0.90f,
            lexicalValence = 0.05f,
            hourOfDay24 = 15
        )
        assertEquals(PredictedEmotionalState.WIRED_ANXIOUS, wired.state)
        assertTrue(wired.arousal > 0.58f)

        val intimate = predictor.evaluateSignals(
            microTremorRms = 0.12f,
            gyroFidgetRadPerSec = 0.08f,
            ambientLux = 6f,
            isNearFace = true,
            typingBurstTempo = 0.32f,
            lexicalValence = 0.35f,
            hourOfDay24 = 23
        )
        assertEquals(PredictedEmotionalState.LATE_NIGHT_INTIMATE, intimate.state)
        assertTrue(intimate.intimacyProximity >= 0.64f)
    }

    @Test
    fun englishLexiconLearner_learnsIdiomsAndSelectsContextualDeliveryCue() {
        val tempFile = File.createTempFile("english_lexicon_test", ".json").apply { delete() }
        val learner = EnglishLexiconLearner(tempFile)

        val learnedCount = learner.learnFromUtterance(
            text = "Let's spill the tea and break the ice about late night chemistry",
            subject = ConversationSubject.ADULT_INTIMACY,
            seriousness = ConversationSeriousness.INTIMATE_ADULT,
            need = UserNeed.INTIMACY_FLIRT,
            emotion = PredictedEmotionalState.LATE_NIGHT_INTIMATE
        )
        assertTrue("Expected idioms and vocabulary to be learned", learnedCount >= 3)

        val selected = learner.selectContextualExpression(
            subject = ConversationSubject.ADULT_INTIMACY,
            seriousness = ConversationSeriousness.INTIMATE_ADULT,
            need = UserNeed.INTIMACY_FLIRT,
            emotion = PredictedEmotionalState.LATE_NIGHT_INTIMATE
        )
        assertNotNull(selected)
        assertTrue(selected!!.deliveryCue.contains("husky", ignoreCase = true))
        tempFile.delete()
    }

    @Test
    fun maxBlackPersonaEngine_gates18PlusAdultTopicsUntilDarkModeVerifiedAndUsesHuskyAltoProsody() {
        val intimateAffect = SensorAffectSnapshot(
            state = PredictedEmotionalState.LATE_NIGHT_INTIMATE,
            arousal = 0.38f,
            valence = 0.30f,
            intimacyProximity = 0.82f
        )

        val query = "Let's talk openly about sex and lust tonight"
        assertTrue(MaxBlackPersonaEngine.isAdultSubject(query))

        val lockedAnalysis = MaxBlackPersonaEngine.analyzeContext(
            query = query,
            expert = CognitiveExpert.EMPATHIC_CHAT,
            affect = intimateAffect,
            adultModeUnlocked = false
        )
        val lockedReply = MaxBlackPersonaEngine.composeOpener(
            query = query,
            analysis = lockedAnalysis,
            affect = intimateAffect,
            expert = CognitiveExpert.EMPATHIC_CHAT,
            confidence = 0.91f,
            adultModeUnlocked = false,
            online = true,
            viaVoice = false,
            learnedExpression = null
        )
        assertTrue("Locked mode should prompt for 18+ Dark Mode", lockedReply.contains("18+"))

        val unlockedAnalysis = MaxBlackPersonaEngine.analyzeContext(
            query = query,
            expert = CognitiveExpert.EMPATHIC_CHAT,
            affect = intimateAffect,
            adultModeUnlocked = true
        )
        assertEquals(ConversationSeriousness.INTIMATE_ADULT, unlockedAnalysis.seriousness)
        assertTrue("Max Black 18+ voice should use lower husky alto pitch", unlockedAnalysis.prosody.pitch <= 0.85f)
        assertFalse("Unlocked reply should not block user", unlockedAnalysis.prosody.styleLabel.isBlank())

        val unlockedReply = MaxBlackPersonaEngine.composeOpener(
            query = query,
            analysis = unlockedAnalysis,
            affect = intimateAffect,
            expert = CognitiveExpert.EMPATHIC_CHAT,
            confidence = 0.94f,
            adultModeUnlocked = true,
            online = true,
            viaVoice = false,
            learnedExpression = LearnedEnglishExpression(
                phrase = "turn up the heat",
                isIdiom = true,
                subject = ConversationSubject.ADULT_INTIMACY,
                seriousness = ConversationSeriousness.INTIMATE_ADULT,
                need = UserNeed.INTIMACY_FLIRT,
                emotion = PredictedEmotionalState.LATE_NIGHT_INTIMATE,
                deliveryCue = "low husky alto drawl"
            )
        )
        assertTrue(unlockedReply.contains("18+"))
        assertTrue(unlockedReply.contains("turn up the heat"))
    }
}
