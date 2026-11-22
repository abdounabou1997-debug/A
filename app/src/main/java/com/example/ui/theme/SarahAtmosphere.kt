package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.example.ai.PersonalityContextMode
import com.example.ai.PersonalityDriverSnapshot
import com.example.ai.PredictedEmotionalState
import com.example.ai.SensorAffectSnapshot
import java.util.Locale

enum class AtmosphereGeometry {
    ORGANIC_ORB,
    CRYSTAL_PRISM,
    SERENE_HALO,
    HARMONIC_BLOOM,
    STUDIO_WAVE,
    NOIR_LENS
}

enum class SarahAtmosphereMood(val tonalityLabel: String) {
    WARM_HEARTH("Warm"),
    ELECTRIC_FOCUS("Focus"),
    VELVET_CALM("Calm"),
    SOLAR_CREATIVE("Creative"),
    STUDIO_CRAFT("Craft"),
    NOIR_OBSIDIAN("Noir")
}

@Immutable
data class SarahAtmosphere(
    val mood: SarahAtmosphereMood,
    val tonalityLabel: String,
    val bgBase: Color,
    val bgGlowPrimary: Color,
    val bgGlowSecondary: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val accentPrimary: Color,
    val accentSecondary: Color,
    val accentTertiary: Color,
    val bubbleCornerDp: Float,
    val composerCornerDp: Float,
    val cardCornerDp: Float,
    val harmonicLobes: Int,
    val pulseDurationMs: Int,
    val glowIntensity: Float,
    val geometryStyle: AtmosphereGeometry,
    val ttsPitchBias: Float,
    val ttsRateBias: Float
)

object SarahAtmospherePresets {

    val WarmHearth = SarahAtmosphere(
        mood = SarahAtmosphereMood.WARM_HEARTH,
        tonalityLabel = "Warm",
        bgBase = Color(0xFF110E0D),
        bgGlowPrimary = Color(0xFFFF7A59),
        bgGlowSecondary = Color(0xFFFFBE73),
        surface = Color(0xFF1B1614),
        surfaceElevated = Color(0xFF261F1C),
        border = Color(0xFF3E332E),
        accentPrimary = Color(0xFFFF7A59),
        accentSecondary = Color(0xFFFFBE73),
        accentTertiary = Color(0xFF6DD3B5),
        bubbleCornerDp = 22f,
        composerCornerDp = 26f,
        cardCornerDp = 22f,
        harmonicLobes = 4,
        pulseDurationMs = 2600,
        glowIntensity = 0.24f,
        geometryStyle = AtmosphereGeometry.ORGANIC_ORB,
        ttsPitchBias = 0.0f,
        ttsRateBias = 0.0f
    )

    val ElectricFocus = SarahAtmosphere(
        mood = SarahAtmosphereMood.ELECTRIC_FOCUS,
        tonalityLabel = "Focus",
        bgBase = Color(0xFF0A0F1A),
        bgGlowPrimary = Color(0xFF38BDF8),
        bgGlowSecondary = Color(0xFF6366F1),
        surface = Color(0xFF111827),
        surfaceElevated = Color(0xFF1A2336),
        border = Color(0xFF2B3A55),
        accentPrimary = Color(0xFF38BDF8),
        accentSecondary = Color(0xFF818CF8),
        accentTertiary = Color(0xFF2DD4BF),
        bubbleCornerDp = 14f,
        composerCornerDp = 18f,
        cardCornerDp = 16f,
        harmonicLobes = 6,
        pulseDurationMs = 1900,
        glowIntensity = 0.28f,
        geometryStyle = AtmosphereGeometry.CRYSTAL_PRISM,
        ttsPitchBias = 0.03f,
        ttsRateBias = 0.04f
    )

    val VelvetCalm = SarahAtmosphere(
        mood = SarahAtmosphereMood.VELVET_CALM,
        tonalityLabel = "Calm",
        bgBase = Color(0xFF0E1118),
        bgGlowPrimary = Color(0xFF93C5FD),
        bgGlowSecondary = Color(0xFFA78BFA),
        surface = Color(0xFF161A24),
        surfaceElevated = Color(0xFF1F2533),
        border = Color(0xFF323B4F),
        accentPrimary = Color(0xFFA78BFA),
        accentSecondary = Color(0xFF93C5FD),
        accentTertiary = Color(0xFF6EE7B7),
        bubbleCornerDp = 28f,
        composerCornerDp = 30f,
        cardCornerDp = 26f,
        harmonicLobes = 3,
        pulseDurationMs = 3600,
        glowIntensity = 0.20f,
        geometryStyle = AtmosphereGeometry.SERENE_HALO,
        ttsPitchBias = -0.04f,
        ttsRateBias = -0.06f
    )

    val SolarCreative = SarahAtmosphere(
        mood = SarahAtmosphereMood.SOLAR_CREATIVE,
        tonalityLabel = "Creative",
        bgBase = Color(0xFF160E14),
        bgGlowPrimary = Color(0xFFFB7185),
        bgGlowSecondary = Color(0xFFFBBF24),
        surface = Color(0xFF21161F),
        surfaceElevated = Color(0xFF2D1E2A),
        border = Color(0xFF4A3144),
        accentPrimary = Color(0xFFFB7185),
        accentSecondary = Color(0xFFFBBF24),
        accentTertiary = Color(0xFFC084FC),
        bubbleCornerDp = 26f,
        composerCornerDp = 28f,
        cardCornerDp = 24f,
        harmonicLobes = 5,
        pulseDurationMs = 2000,
        glowIntensity = 0.30f,
        geometryStyle = AtmosphereGeometry.HARMONIC_BLOOM,
        ttsPitchBias = 0.05f,
        ttsRateBias = 0.03f
    )

    val StudioCraft = SarahAtmosphere(
        mood = SarahAtmosphereMood.STUDIO_CRAFT,
        tonalityLabel = "Craft",
        bgBase = Color(0xFF0C1412),
        bgGlowPrimary = Color(0xFF34D399),
        bgGlowSecondary = Color(0xFF2DD4BF),
        surface = Color(0xFF131F1C),
        surfaceElevated = Color(0xFF1C2C28),
        border = Color(0xFF2E4740),
        accentPrimary = Color(0xFF34D399),
        accentSecondary = Color(0xFF5EEAD4),
        accentTertiary = Color(0xFFFDE68A),
        bubbleCornerDp = 16f,
        composerCornerDp = 20f,
        cardCornerDp = 18f,
        harmonicLobes = 4,
        pulseDurationMs = 2300,
        glowIntensity = 0.24f,
        geometryStyle = AtmosphereGeometry.STUDIO_WAVE,
        ttsPitchBias = 0.01f,
        ttsRateBias = 0.02f
    )

    val NoirObsidian = SarahAtmosphere(
        mood = SarahAtmosphereMood.NOIR_OBSIDIAN,
        tonalityLabel = "Noir",
        bgBase = Color(0xFF030306),
        bgGlowPrimary = Color(0xFFA855F7),
        bgGlowSecondary = Color(0xFF34D399),
        surface = Color(0xFF0B0A11),
        surfaceElevated = Color(0xFF141220),
        border = Color(0xFF2C2542),
        accentPrimary = Color(0xFFA855F7),
        accentSecondary = Color(0xFF34D399),
        accentTertiary = Color(0xFF38BDF8),
        bubbleCornerDp = 18f,
        composerCornerDp = 22f,
        cardCornerDp = 18f,
        harmonicLobes = 5,
        pulseDurationMs = 2800,
        glowIntensity = 0.26f,
        geometryStyle = AtmosphereGeometry.NOIR_LENS,
        ttsPitchBias = -0.05f,
        ttsRateBias = -0.04f
    )
}

object SarahAtmosphereResolver {

    /**
     * Dynamically resolves Sarah's visual atmosphere (colors, geometric shape,
     * motion cadence, and vocal tonality) from the live prompt + detected mood.
     */
    fun resolve(
        promptText: String,
        sensorAffect: SensorAffectSnapshot,
        personalityState: PersonalityDriverSnapshot,
        stealthDarkMode: Boolean
    ): SarahAtmosphere {
        if (stealthDarkMode) return SarahAtmospherePresets.NoirObsidian

        val lower = promptText.trim().lowercase(Locale.US)

        // 1. Prompt-driven instant shifts (highest priority for immediate interactivity)
        if (lower.isNotEmpty()) {
            val isFilePrompt = listOf(
                "file", "pdf", "json", "csv", "zip", "document", "export", "copy", "share", "modify", "edit", "save", "markdown"
            ).any { lower.contains(it) }
            if (isFilePrompt) return SarahAtmospherePresets.StudioCraft

            val isCodeOrMath = listOf(
                "code", "kotlin", "python", "bug", "debug", "compile", "algorithm", "math", "calculate", "sql", "terminal", "github", "quantum", "api"
            ).any { lower.contains(it) }
            if (isCodeOrMath) return SarahAtmospherePresets.ElectricFocus

            val isCalmOrVulnerable = listOf(
                "tired", "stressed", "anxious", "sad", "calm", "breathe", "sleep", "relax", "overwhelmed", "quiet", "peace", "help me relax"
            ).any { lower.contains(it) }
            if (isCalmOrVulnerable) return SarahAtmospherePresets.VelvetCalm

            val isCreativeOrJoy = listOf(
                "create", "imagine", "story", "poem", "design", "art", "music", "fun", "joke", "happy", "love", "idea", "brainstorm", "spark"
            ).any { lower.contains(it) }
            if (isCreativeOrJoy) return SarahAtmospherePresets.SolarCreative
        }

        // 2. Context mode & sensor/sentiment mood fallback
        return when {
            personalityState.activeContextMode == PersonalityContextMode.TECHNICAL_CODING ->
                SarahAtmospherePresets.ElectricFocus
            personalityState.activeContextMode == PersonalityContextMode.ACADEMIC_RESEARCH ->
                SarahAtmospherePresets.StudioCraft
            personalityState.lastSentiment.vulnerability >= 0.45f ||
                sensorAffect.state == PredictedEmotionalState.EXHAUSTED_DRAINED ||
                sensorAffect.state == PredictedEmotionalState.WIRED_ANXIOUS ->
                SarahAtmospherePresets.VelvetCalm
            sensorAffect.state == PredictedEmotionalState.LATE_NIGHT_INTIMATE ->
                SarahAtmospherePresets.NoirObsidian
            sensorAffect.state == PredictedEmotionalState.ENERGIZED_PLAYFUL ||
                personalityState.lastSentiment.playfulness >= 0.65f ->
                SarahAtmospherePresets.SolarCreative
            sensorAffect.state == PredictedEmotionalState.FOCUSED_LOCKED_IN ->
                SarahAtmospherePresets.ElectricFocus
            else -> SarahAtmospherePresets.WarmHearth
        }
    }
}

@Composable
fun rememberAnimatedAtmosphere(target: SarahAtmosphere): SarahAtmosphere {
    val colorSpec = tween<Color>(durationMillis = 680, easing = FastOutSlowInEasing)
    val floatSpec = tween<Float>(durationMillis = 520, easing = FastOutSlowInEasing)

    val bgBase by animateColorAsState(target.bgBase, colorSpec, label = "atm_bg_base")
    val bgGlowPrimary by animateColorAsState(target.bgGlowPrimary, colorSpec, label = "atm_glow_1")
    val bgGlowSecondary by animateColorAsState(target.bgGlowSecondary, colorSpec, label = "atm_glow_2")
    val surface by animateColorAsState(target.surface, colorSpec, label = "atm_surface")
    val surfaceElevated by animateColorAsState(target.surfaceElevated, colorSpec, label = "atm_surface_el")
    val border by animateColorAsState(target.border, colorSpec, label = "atm_border")
    val accentPrimary by animateColorAsState(target.accentPrimary, colorSpec, label = "atm_acc_1")
    val accentSecondary by animateColorAsState(target.accentSecondary, colorSpec, label = "atm_acc_2")
    val accentTertiary by animateColorAsState(target.accentTertiary, colorSpec, label = "atm_acc_3")

    val bubbleCorner by animateFloatAsState(target.bubbleCornerDp, floatSpec, label = "atm_bubble_r")
    val composerCorner by animateFloatAsState(target.composerCornerDp, floatSpec, label = "atm_composer_r")
    val cardCorner by animateFloatAsState(target.cardCornerDp, floatSpec, label = "atm_card_r")
    val glowIntensity by animateFloatAsState(target.glowIntensity, floatSpec, label = "atm_glow_int")

    return target.copy(
        bgBase = bgBase,
        bgGlowPrimary = bgGlowPrimary,
        bgGlowSecondary = bgGlowSecondary,
        surface = surface,
        surfaceElevated = surfaceElevated,
        border = border,
        accentPrimary = accentPrimary,
        accentSecondary = accentSecondary,
        accentTertiary = accentTertiary,
        bubbleCornerDp = bubbleCorner,
        composerCornerDp = composerCorner,
        cardCornerDp = cardCorner,
        glowIntensity = glowIntensity
    )
}
