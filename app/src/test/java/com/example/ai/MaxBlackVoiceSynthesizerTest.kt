package com.example.ai

import android.speech.tts.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MaxBlackVoiceSynthesizerTest {

    @Test
    fun selectBestMaxBlackVoice_prefersHighQualityOfflineUsEnglishFemaleVoice(): Unit {
        val maleVoice = Voice(
            "en-us-x-iom-local",
            Locale.US,
            Voice.QUALITY_VERY_HIGH,
            Voice.LATENCY_NORMAL,
            false,
            emptySet()
        )
        val nonUsVoice = Voice(
            "en-gb-x-gba-local",
            Locale.UK,
            Voice.QUALITY_VERY_HIGH,
            Voice.LATENCY_NORMAL,
            false,
            emptySet()
        )
        val networkFemale = Voice(
            "en-us-x-tpf-network",
            Locale.US,
            Voice.QUALITY_VERY_HIGH,
            Voice.LATENCY_NORMAL,
            true,
            emptySet()
        )
        val localFemaleClear = Voice(
            "en-us-x-sfg-local",
            Locale.US,
            Voice.QUALITY_VERY_HIGH,
            Voice.LATENCY_LOW,
            false,
            emptySet()
        )

        val chosen = MaxBlackVoiceSynthesizer.selectBestMaxBlackVoice(
            listOf(maleVoice, nonUsVoice, networkFemale, localFemaleClear),
            Locale.US
        )
        assertNotNull(chosen)
        assertEquals("en-us-x-sfg-local", chosen!!.name)
    }

    @Test
    fun calibrateHumanProsody_keepsClearAltoToneWithoutMuddyLowPitch(): Unit {
        val casualProfile = DynamicVoicePersonalityEngine.baselineForContextMode(PersonalityContextMode.CASUAL_SARCASM)
        val (pitch, rate) = MaxBlackVoiceSynthesizer.calibrateHumanProsody(
            requestedPitch = 0.72f,
            requestedRate = 0.94f,
            profile = casualProfile
        )
        assertTrue("Pitch should stay clear >= 0.88f in casual mode, got $pitch", pitch >= 0.88f)
        assertTrue("Rate should be brisk conversational speed >= 0.94f, got $rate", rate >= 0.94f)
    }

    @Test
    fun formatClearSpokenUtterance_cleansUrlsCodeAndStageNotesForNaturalSpeech(): Unit {
        val casual = DynamicVoicePersonalityEngine.baselineForContextMode(PersonalityContextMode.CASUAL_SARCASM)
        val raw = "Alright, look at `snake_case_var` at https://example.com/docs *(Delivery [Max Black • deadpan]: \"boom\")* — works... finally!"
        val clean = MaxBlackVoiceSynthesizer.formatClearSpokenUtterance(raw, casual)

        assertFalse(clean.contains("https://"))
        assertFalse(clean.contains("*(Delivery"))
        assertFalse(clean.contains("_"))
        assertFalse(clean.contains("..."))
        assertTrue(clean.contains("a link on screen"))
        assertTrue(clean.contains("snake case var"))
    }
}
