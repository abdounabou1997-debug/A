package com.example.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ai.PersonalityContextMode
import com.example.ai.PersonalityDriverSnapshot
import com.example.ai.PredictedEmotionalState
import com.example.ai.SensorAffectSnapshot
import com.example.ai.SentimentProfile
import com.example.ui.theme.LocalMoodThemeState
import com.example.ui.theme.MoodThemeEngine
import com.example.ui.theme.SarahMoodThemeState
import com.example.ui.theme.SarahTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MoodThemeEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun resolveFromSignals_mapsMoodsToDistinctColorsAndShapeGeometries() {
        val warmSpec = MoodThemeEngine.resolveFromSignals(
            promptText = "",
            sensorAffect = SensorAffectSnapshot(state = PredictedEmotionalState.CHILL_DEADPAN),
            personalityState = PersonalityDriverSnapshot(),
            stealthDarkMode = false
        )
        val focusSpec = MoodThemeEngine.resolveFromSignals(
            promptText = "",
            sensorAffect = SensorAffectSnapshot(state = PredictedEmotionalState.FOCUSED_LOCKED_IN),
            personalityState = PersonalityDriverSnapshot(activeContextMode = PersonalityContextMode.TECHNICAL_CODING),
            stealthDarkMode = false,
            isTerminalContext = true
        )
        val calmSpec = MoodThemeEngine.resolveFromSignals(
            promptText = "",
            sensorAffect = SensorAffectSnapshot(state = PredictedEmotionalState.EXHAUSTED_DRAINED),
            personalityState = PersonalityDriverSnapshot(lastSentiment = SentimentProfile(vulnerability = 0.72f)),
            stealthDarkMode = false
        )
        val creativeSpec = MoodThemeEngine.resolveFromSignals(
            promptText = "",
            sensorAffect = SensorAffectSnapshot(state = PredictedEmotionalState.ENERGIZED_PLAYFUL),
            personalityState = PersonalityDriverSnapshot(),
            stealthDarkMode = false
        )
        val noirSpec = MoodThemeEngine.resolveFromSignals(
            promptText = "anything",
            sensorAffect = SensorAffectSnapshot(state = PredictedEmotionalState.ENERGIZED_PLAYFUL),
            personalityState = PersonalityDriverSnapshot(),
            stealthDarkMode = true
        )

        assertEquals(SarahMoodThemeState.WARM_DEADPAN, warmSpec.mood)
        assertEquals(SarahMoodThemeState.FOCUSED_ANALYTICAL, focusSpec.mood)
        assertEquals(SarahMoodThemeState.EMPATHETIC_CALM, calmSpec.mood)
        assertEquals(SarahMoodThemeState.PLAYFUL_CREATIVE, creativeSpec.mood)
        assertEquals(SarahMoodThemeState.NOIR_INTIMATE, noirSpec.mood)

        assertNotEquals(warmSpec.colorScheme.primary, focusSpec.colorScheme.primary)
        assertNotEquals(focusSpec.colorScheme.primary, calmSpec.colorScheme.primary)
        assertNotEquals(calmSpec.colorScheme.primary, creativeSpec.colorScheme.primary)
        assertNotEquals(noirSpec.colorScheme.background, warmSpec.colorScheme.background)

        // Focus mode uses sharper prism corners while Empathetic Calm uses softer pillowy corners
        assertTrue(
            "Focused analytical corner geometry should be sharper than warm",
            focusSpec.shapeGeometry.mediumDp < warmSpec.shapeGeometry.mediumDp
        )
        assertTrue(
            "Empathetic calm corner geometry should be softer than warm",
            calmSpec.shapeGeometry.mediumDp > warmSpec.shapeGeometry.mediumDp
        )
        assertTrue(
            "Focused prism borders should be crisper/thicker than calm borders",
            focusSpec.shapeGeometry.borderStrokeDp > calmSpec.shapeGeometry.borderStrokeDp
        )
    }

    @Test
    fun sarahTheme_animatesMaterialColorSchemeAndShapesOnMoodTransition() {
        val currentMood = mutableStateOf(SarahMoodThemeState.WARM_DEADPAN)
        var observedPrimary = Color.Unspecified
        var observedMediumRadiusPx = 0f
        var observedMoodLabel = ""

        composeRule.setContent {
            val spec = MoodThemeEngine.specForMood(currentMood.value)
            SarahTheme(moodSpec = spec) {
                val density = LocalDensity.current
                observedPrimary = MaterialTheme.colorScheme.primary
                observedMoodLabel = LocalMoodThemeState.current?.label.orEmpty()
                val shape = MaterialTheme.shapes.medium as RoundedCornerShape
                observedMediumRadiusPx = shape.topStart.toPx(Size(200f, 200f), density)
                val pxPerDp = with(density) { 1f }
                assertTrue(pxPerDp > 0f)
                assertTrue(LocalLayoutDirectionAvailable)
                Text(observedMoodLabel)
            }
        }

        composeRule.waitForIdle()
        val warmPrimary = observedPrimary
        val warmRadius = observedMediumRadiusPx
        assertEquals("Warm", observedMoodLabel)

        // Transition to Focused Analytical mood -> sharp corners + cyan-blue primary
        composeRule.runOnUiThread {
            currentMood.value = SarahMoodThemeState.FOCUSED_ANALYTICAL
        }
        composeRule.mainClock.advanceTimeBy(1000L)
        composeRule.waitForIdle()

        val focusPrimary = observedPrimary
        val focusRadius = observedMediumRadiusPx
        assertEquals("Focus", observedMoodLabel)
        assertNotEquals(warmPrimary, focusPrimary)
        assertTrue("Animated medium corner radius should tighten for Focus mood", focusRadius < warmRadius)

        // Transition to Empathetic Calm mood -> soft pillowy corners + violet-periwinkle primary
        composeRule.runOnUiThread {
            currentMood.value = SarahMoodThemeState.EMPATHETIC_CALM
        }
        composeRule.mainClock.advanceTimeBy(1000L)
        composeRule.waitForIdle()

        val calmPrimary = observedPrimary
        val calmRadius = observedMediumRadiusPx
        assertEquals("Calm", observedMoodLabel)
        assertNotEquals(focusPrimary, calmPrimary)
        assertTrue("Animated medium corner radius should expand for Calm mood", calmRadius > focusRadius)
    }

    @Test
    fun moodTransitionState_morphsFacetCutGradientsAndOrbitalWeightsSmoothly() {
        val currentMood = mutableStateOf(SarahMoodThemeState.WARM_DEADPAN)
        var observedFacetRatio = -1f
        var observedAngle = -1f
        var observedGradStart = Color.Unspecified
        var observedCrystalWeight = -1f
        var observedOrganicWeight = -1f

        composeRule.setContent {
            val spec = MoodThemeEngine.specForMood(currentMood.value)
            SarahTheme(moodSpec = spec) {
                val tr = com.example.ui.theme.LocalMoodTransitionState.current!!
                observedFacetRatio = tr.facetCutRatio
                observedAngle = tr.gradientAngleDeg
                observedGradStart = tr.gradientStart
                observedCrystalWeight = tr.orbitalWeights.crystal
                observedOrganicWeight = tr.orbitalWeights.organic
                Text("TransitionTest")
            }
        }

        composeRule.waitForIdle()
        assertEquals(0.0f, observedFacetRatio, 0.01f)
        assertEquals(1.0f, observedOrganicWeight, 0.01f)
        val warmGradStart = observedGradStart
        val warmAngle = observedAngle

        // Pause clock to inspect mid-transition interpolation between Warm -> Focus
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread {
            currentMood.value = SarahMoodThemeState.FOCUSED_ANALYTICAL
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.waitForIdle()

        assertTrue(
            "Mid-transition facet cut should be strictly between 0 and 0.62 (got $observedFacetRatio)",
            observedFacetRatio in 0.02f..0.60f
        )
        assertTrue(
            "Mid-transition crystal weight should be blending in (got $observedCrystalWeight)",
            observedCrystalWeight in 0.05f..0.95f
        )
        assertTrue(
            "Mid-transition gradient angle should interpolate smoothly (got $observedAngle)",
            observedAngle > warmAngle && observedAngle < 135f
        )
        assertNotEquals(warmGradStart, observedGradStart)

        // Complete transition
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = true

        assertEquals(0.62f, observedFacetRatio, 0.02f)
        assertEquals(1.0f, observedCrystalWeight, 0.02f)
        assertEquals(135f, observedAngle, 1.0f)

        // Verify MorphingMoodShape produces valid Generic outlines for both rounded and chamfered modes
        val density = androidx.compose.ui.unit.Density(1f)
        val roundOutline = com.example.ui.theme.MorphingMoodShape(
            topStartDp = androidx.compose.ui.unit.Dp(16f),
            topEndDp = androidx.compose.ui.unit.Dp(16f),
            bottomEndDp = androidx.compose.ui.unit.Dp(16f),
            bottomStartDp = androidx.compose.ui.unit.Dp(16f),
            facetCutRatio = 0f
        ).createOutline(Size(120f, 60f), LayoutDirection.Ltr, density)
        val facetOutline = com.example.ui.theme.MorphingMoodShape(
            topStartDp = androidx.compose.ui.unit.Dp(16f),
            topEndDp = androidx.compose.ui.unit.Dp(16f),
            bottomEndDp = androidx.compose.ui.unit.Dp(16f),
            bottomStartDp = androidx.compose.ui.unit.Dp(16f),
            facetCutRatio = 0.62f
        ).createOutline(Size(120f, 60f), LayoutDirection.Ltr, density)
        assertTrue(roundOutline is androidx.compose.ui.graphics.Outline.Generic)
        assertTrue(facetOutline is androidx.compose.ui.graphics.Outline.Generic)
    }

    companion object {
        private val LocalLayoutDirectionAvailable: Boolean
            get() = LayoutDirection.Ltr == LayoutDirection.Ltr
    }
}
