package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ai.PersonalityDriverSnapshot
import com.example.ai.SensorAffectSnapshot

/**
 * Semantic Mood states driving Sarah AI's Material 3 [ColorScheme] and [Shapes] geometry.
 */
enum class SarahMoodThemeState(val displayLabel: String) {
    WARM_DEADPAN("Warm"),
    FOCUSED_ANALYTICAL("Focus"),
    EMPATHETIC_CALM("Calm"),
    PLAYFUL_CREATIVE("Creative"),
    CRAFT_PRECISION("Craft"),
    NOIR_INTIMATE("Noir")
}

@Immutable
data class MoodShapeGeometry(
    val extraSmallDp: Float,
    val smallDp: Float,
    val mediumDp: Float,
    val largeDp: Float,
    val extraLargeDp: Float,
    val borderStrokeDp: Float
) {
    fun toShapes(): Shapes = Shapes(
        extraSmall = RoundedCornerShape(extraSmallDp.dp),
        small = RoundedCornerShape(smallDp.dp),
        medium = RoundedCornerShape(mediumDp.dp),
        large = RoundedCornerShape(largeDp.dp),
        extraLarge = RoundedCornerShape(extraLargeDp.dp)
    )
}

@Immutable
data class MoodThemeSpec(
    val mood: SarahMoodThemeState,
    val atmosphereMood: SarahAtmosphereMood,
    val colorScheme: ColorScheme,
    val shapeGeometry: MoodShapeGeometry
)

@Immutable
data class AnimatedMoodThemeState(
    val mood: SarahMoodThemeState,
    val label: String,
    val colorScheme: ColorScheme,
    val shapes: Shapes,
    val borderStrokeDp: Dp
)

val LocalMoodThemeState = compositionLocalOf<AnimatedMoodThemeState?> { null }

/**
 * Dynamic Mood Theme Engine that maps Sarah AI's detected emotional/cognitive mood
 * onto distinct Material 3 color palettes and expressive corner-radius shape geometries.
 */
object MoodThemeEngine {

    private val WarmDeadpanScheme = darkColorScheme(
        primary = CoralPrimary,
        onPrimary = CoralOnPrimary,
        primaryContainer = CoralContainer,
        onPrimaryContainer = CoralOnContainer,
        secondary = AmberSecondary,
        onSecondary = AmberOnSecondary,
        secondaryContainer = AmberContainer,
        onSecondaryContainer = AmberOnContainer,
        tertiary = CyanTertiary,
        onTertiary = CyanOnTertiary,
        tertiaryContainer = CyanContainer,
        onTertiaryContainer = CyanOnContainer,
        background = ObsidianBg,
        onBackground = TextPrimary,
        surface = CarbonSurface,
        onSurface = TextPrimary,
        surfaceVariant = SlateSurface,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = ObsidianBg,
        surfaceContainerLow = CarbonSurface,
        surfaceContainer = SlateSurface,
        surfaceContainerHigh = ElevatedSurface,
        surfaceContainerHighest = ElevatedSurface,
        outline = GraphiteBorder,
        outlineVariant = GraphiteBorder,
        error = CrimsonAlert,
        onError = CoralOnPrimary,
        errorContainer = CrimsonContainer,
        onErrorContainer = CoralOnContainer
    )

    private val FocusedAnalyticalScheme = darkColorScheme(
        primary = Color(0xFF38BDF8),
        onPrimary = Color(0xFF041D2D),
        primaryContainer = Color(0xFF12304A),
        onPrimaryContainer = Color(0xFFD0F0FF),
        secondary = Color(0xFF818CF8),
        onSecondary = Color(0xFF10153A),
        secondaryContainer = Color(0xFF202754),
        onSecondaryContainer = Color(0xFFE0E4FF),
        tertiary = Color(0xFF2DD4BF),
        onTertiary = Color(0xFF03231E),
        tertiaryContainer = Color(0xFF123630),
        onTertiaryContainer = Color(0xFFC4FAF1),
        background = Color(0xFF0A0F1A),
        onBackground = Color(0xFFF1F5F9),
        surface = Color(0xFF111827),
        onSurface = Color(0xFFF1F5F9),
        surfaceVariant = Color(0xFF1A2336),
        onSurfaceVariant = Color(0xFFB6C2D6),
        surfaceContainerLowest = Color(0xFF0A0F1A),
        surfaceContainerLow = Color(0xFF111827),
        surfaceContainer = Color(0xFF1A2336),
        surfaceContainerHigh = Color(0xFF23304A),
        surfaceContainerHighest = Color(0xFF2B3A55),
        outline = Color(0xFF2B3A55),
        outlineVariant = Color(0xFF24324A),
        error = CrimsonAlert,
        onError = CoralOnPrimary,
        errorContainer = CrimsonContainer,
        onErrorContainer = CoralOnContainer
    )

    private val EmpatheticCalmScheme = darkColorScheme(
        primary = Color(0xFFA78BFA),
        onPrimary = Color(0xFF1D0D40),
        primaryContainer = Color(0xFF2B214D),
        onPrimaryContainer = Color(0xFFECE4FF),
        secondary = Color(0xFF93C5FD),
        onSecondary = Color(0xFF09213D),
        secondaryContainer = Color(0xFF1B2E4B),
        onSecondaryContainer = Color(0xFFDCEBFF),
        tertiary = Color(0xFF6EE7B7),
        onTertiary = Color(0xFF052418),
        tertiaryContainer = Color(0xFF15382B),
        onTertiaryContainer = Color(0xFFD3FCEB),
        background = Color(0xFF0E1118),
        onBackground = Color(0xFFF3F4F8),
        surface = Color(0xFF161A24),
        onSurface = Color(0xFFF3F4F8),
        surfaceVariant = Color(0xFF1F2533),
        onSurfaceVariant = Color(0xFFC2C8D8),
        surfaceContainerLowest = Color(0xFF0E1118),
        surfaceContainerLow = Color(0xFF161A24),
        surfaceContainer = Color(0xFF1F2533),
        surfaceContainerHigh = Color(0xFF283042),
        surfaceContainerHighest = Color(0xFF323B4F),
        outline = Color(0xFF323B4F),
        outlineVariant = Color(0xFF2A3244),
        error = CrimsonAlert,
        onError = CoralOnPrimary,
        errorContainer = CrimsonContainer,
        onErrorContainer = CoralOnContainer
    )

    private val PlayfulCreativeScheme = darkColorScheme(
        primary = Color(0xFFFB7185),
        onPrimary = Color(0xFF330612),
        primaryContainer = Color(0xFF471B2A),
        onPrimaryContainer = Color(0xFFFFDCE2),
        secondary = Color(0xFFFBBF24),
        onSecondary = Color(0xFF2E1E00),
        secondaryContainer = Color(0xFF422F10),
        onSecondaryContainer = Color(0xFFFFEDC2),
        tertiary = Color(0xFFC084FC),
        onTertiary = Color(0xFF250742),
        tertiaryContainer = Color(0xFF371A54),
        onTertiaryContainer = Color(0xFFF2E2FF),
        background = Color(0xFF160E14),
        onBackground = Color(0xFFFDF4F8),
        surface = Color(0xFF21161F),
        onSurface = Color(0xFFFDF4F8),
        surfaceVariant = Color(0xFF2D1E2A),
        onSurfaceVariant = Color(0xFFD6BFD0),
        surfaceContainerLowest = Color(0xFF160E14),
        surfaceContainerLow = Color(0xFF21161F),
        surfaceContainer = Color(0xFF2D1E2A),
        surfaceContainerHigh = Color(0xFF392635),
        surfaceContainerHighest = Color(0xFF4A3144),
        outline = Color(0xFF4A3144),
        outlineVariant = Color(0xFF3D2838),
        error = CrimsonAlert,
        onError = CoralOnPrimary,
        errorContainer = CrimsonContainer,
        onErrorContainer = CoralOnContainer
    )

    private val CraftPrecisionScheme = darkColorScheme(
        primary = Color(0xFF34D399),
        onPrimary = Color(0xFF032418),
        primaryContainer = Color(0xFF133629),
        onPrimaryContainer = Color(0xFFCFFCEB),
        secondary = Color(0xFF5EEAD4),
        onSecondary = Color(0xFF042420),
        secondaryContainer = Color(0xFF143631),
        onSecondaryContainer = Color(0xFFD2FCF5),
        tertiary = Color(0xFFFDE68A),
        onTertiary = Color(0xFF292102),
        tertiaryContainer = Color(0xFF3B3111),
        onTertiaryContainer = Color(0xFFFFF5CC),
        background = Color(0xFF0C1412),
        onBackground = Color(0xFFF0F9F6),
        surface = Color(0xFF131F1C),
        onSurface = Color(0xFFF0F9F6),
        surfaceVariant = Color(0xFF1C2C28),
        onSurfaceVariant = Color(0xFFB5CEC7),
        surfaceContainerLowest = Color(0xFF0C1412),
        surfaceContainerLow = Color(0xFF131F1C),
        surfaceContainer = Color(0xFF1C2C28),
        surfaceContainerHigh = Color(0xFF253A35),
        surfaceContainerHighest = Color(0xFF2E4740),
        outline = Color(0xFF2E4740),
        outlineVariant = Color(0xFF243A34),
        error = CrimsonAlert,
        onError = CoralOnPrimary,
        errorContainer = CrimsonContainer,
        onErrorContainer = CoralOnContainer
    )

    private val NoirIntimateScheme = darkColorScheme(
        primary = NoirVioletPrimary,
        onPrimary = NoirOnViolet,
        primaryContainer = NoirVioletContainer,
        onPrimaryContainer = NoirOnVioletContainer,
        secondary = NoirEmeraldAccent,
        onSecondary = CyanOnTertiary,
        secondaryContainer = CyanContainer,
        onSecondaryContainer = CyanOnContainer,
        tertiary = CyanTertiary,
        onTertiary = CyanOnTertiary,
        tertiaryContainer = CyanContainer,
        onTertiaryContainer = CyanOnContainer,
        background = NoirPitchBlack,
        onBackground = NoirTextPrimary,
        surface = NoirSurface,
        onSurface = NoirTextPrimary,
        surfaceVariant = NoirSurfaceVariant,
        onSurfaceVariant = NoirTextSecondary,
        surfaceContainerLowest = NoirPitchBlack,
        surfaceContainerLow = NoirSurface,
        surfaceContainer = NoirSurfaceVariant,
        surfaceContainerHigh = NoirElevated,
        surfaceContainerHighest = NoirElevated,
        outline = NoirBorder,
        outlineVariant = NoirBorder,
        error = CrimsonAlert,
        onError = CoralOnPrimary,
        errorContainer = CrimsonContainer,
        onErrorContainer = CoralOnContainer
    )

    fun specForMood(mood: SarahMoodThemeState): MoodThemeSpec = when (mood) {
        SarahMoodThemeState.WARM_DEADPAN -> MoodThemeSpec(
            mood = mood,
            atmosphereMood = SarahAtmosphereMood.WARM_HEARTH,
            colorScheme = WarmDeadpanScheme,
            shapeGeometry = MoodShapeGeometry(
                extraSmallDp = 10f,
                smallDp = 14f,
                mediumDp = 20f,
                largeDp = 24f,
                extraLargeDp = 30f,
                borderStrokeDp = 1.0f
            )
        )
        SarahMoodThemeState.FOCUSED_ANALYTICAL -> MoodThemeSpec(
            mood = mood,
            atmosphereMood = SarahAtmosphereMood.ELECTRIC_FOCUS,
            colorScheme = FocusedAnalyticalScheme,
            shapeGeometry = MoodShapeGeometry(
                extraSmallDp = 4f,
                smallDp = 8f,
                mediumDp = 12f,
                largeDp = 16f,
                extraLargeDp = 20f,
                borderStrokeDp = 1.35f
            )
        )
        SarahMoodThemeState.EMPATHETIC_CALM -> MoodThemeSpec(
            mood = mood,
            atmosphereMood = SarahAtmosphereMood.VELVET_CALM,
            colorScheme = EmpatheticCalmScheme,
            shapeGeometry = MoodShapeGeometry(
                extraSmallDp = 12f,
                smallDp = 18f,
                mediumDp = 24f,
                largeDp = 30f,
                extraLargeDp = 36f,
                borderStrokeDp = 0.85f
            )
        )
        SarahMoodThemeState.PLAYFUL_CREATIVE -> MoodThemeSpec(
            mood = mood,
            atmosphereMood = SarahAtmosphereMood.SOLAR_CREATIVE,
            colorScheme = PlayfulCreativeScheme,
            shapeGeometry = MoodShapeGeometry(
                extraSmallDp = 12f,
                smallDp = 16f,
                mediumDp = 22f,
                largeDp = 28f,
                extraLargeDp = 34f,
                borderStrokeDp = 1.15f
            )
        )
        SarahMoodThemeState.CRAFT_PRECISION -> MoodThemeSpec(
            mood = mood,
            atmosphereMood = SarahAtmosphereMood.STUDIO_CRAFT,
            colorScheme = CraftPrecisionScheme,
            shapeGeometry = MoodShapeGeometry(
                extraSmallDp = 6f,
                smallDp = 10f,
                mediumDp = 16f,
                largeDp = 20f,
                extraLargeDp = 24f,
                borderStrokeDp = 1.2f
            )
        )
        SarahMoodThemeState.NOIR_INTIMATE -> MoodThemeSpec(
            mood = mood,
            atmosphereMood = SarahAtmosphereMood.NOIR_OBSIDIAN,
            colorScheme = NoirIntimateScheme,
            shapeGeometry = MoodShapeGeometry(
                extraSmallDp = 8f,
                smallDp = 10f,
                mediumDp = 16f,
                largeDp = 22f,
                extraLargeDp = 26f,
                borderStrokeDp = 1.1f
            )
        )
    }

    fun moodForAtmosphere(mood: SarahAtmosphereMood): SarahMoodThemeState = when (mood) {
        SarahAtmosphereMood.WARM_HEARTH -> SarahMoodThemeState.WARM_DEADPAN
        SarahAtmosphereMood.ELECTRIC_FOCUS -> SarahMoodThemeState.FOCUSED_ANALYTICAL
        SarahAtmosphereMood.VELVET_CALM -> SarahMoodThemeState.EMPATHETIC_CALM
        SarahAtmosphereMood.SOLAR_CREATIVE -> SarahMoodThemeState.PLAYFUL_CREATIVE
        SarahAtmosphereMood.STUDIO_CRAFT -> SarahMoodThemeState.CRAFT_PRECISION
        SarahAtmosphereMood.NOIR_OBSIDIAN -> SarahMoodThemeState.NOIR_INTIMATE
    }

    fun resolveFromSignals(
        promptText: String,
        sensorAffect: SensorAffectSnapshot,
        personalityState: PersonalityDriverSnapshot,
        stealthDarkMode: Boolean,
        isTerminalContext: Boolean = false
    ): MoodThemeSpec {
        if (stealthDarkMode) {
            return specForMood(SarahMoodThemeState.NOIR_INTIMATE)
        }
        if (isTerminalContext && promptText.trim().isEmpty()) {
            return specForMood(SarahMoodThemeState.FOCUSED_ANALYTICAL)
        }
        val atmosphere = SarahAtmosphereResolver.resolve(
            promptText = promptText,
            sensorAffect = sensorAffect,
            personalityState = personalityState,
            stealthDarkMode = stealthDarkMode
        )
        return specForMood(moodForAtmosphere(atmosphere.mood))
    }
}

/**
 * Smoothly animates Material 3 color tokens and shape corner geometry across mood transitions
 * using Compose color tweens and spring corner interpolation.
 */
@Composable
fun rememberAnimatedMoodTheme(targetSpec: MoodThemeSpec): AnimatedMoodThemeState {
    val colorSpec = tween<Color>(durationMillis = 620, easing = FastOutSlowInEasing)
    val shapeSpring = spring<Dp>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val targetScheme = targetSpec.colorScheme
    val targetGeo = targetSpec.shapeGeometry

    val primary by animateColorAsState(targetScheme.primary, colorSpec, label = "mood_primary")
    val onPrimary by animateColorAsState(targetScheme.onPrimary, colorSpec, label = "mood_on_primary")
    val primaryContainer by animateColorAsState(targetScheme.primaryContainer, colorSpec, label = "mood_primary_c")
    val onPrimaryContainer by animateColorAsState(targetScheme.onPrimaryContainer, colorSpec, label = "mood_on_primary_c")

    val secondary by animateColorAsState(targetScheme.secondary, colorSpec, label = "mood_secondary")
    val onSecondary by animateColorAsState(targetScheme.onSecondary, colorSpec, label = "mood_on_secondary")
    val secondaryContainer by animateColorAsState(targetScheme.secondaryContainer, colorSpec, label = "mood_secondary_c")
    val onSecondaryContainer by animateColorAsState(targetScheme.onSecondaryContainer, colorSpec, label = "mood_on_secondary_c")

    val tertiary by animateColorAsState(targetScheme.tertiary, colorSpec, label = "mood_tertiary")
    val onTertiary by animateColorAsState(targetScheme.onTertiary, colorSpec, label = "mood_on_tertiary")
    val tertiaryContainer by animateColorAsState(targetScheme.tertiaryContainer, colorSpec, label = "mood_tertiary_c")
    val onTertiaryContainer by animateColorAsState(targetScheme.onTertiaryContainer, colorSpec, label = "mood_on_tertiary_c")

    val background by animateColorAsState(targetScheme.background, colorSpec, label = "mood_bg")
    val onBackground by animateColorAsState(targetScheme.onBackground, colorSpec, label = "mood_on_bg")
    val surface by animateColorAsState(targetScheme.surface, colorSpec, label = "mood_surface")
    val onSurface by animateColorAsState(targetScheme.onSurface, colorSpec, label = "mood_on_surface")
    val surfaceVariant by animateColorAsState(targetScheme.surfaceVariant, colorSpec, label = "mood_surface_v")
    val onSurfaceVariant by animateColorAsState(targetScheme.onSurfaceVariant, colorSpec, label = "mood_on_surface_v")
    val surfaceContainerLowest by animateColorAsState(targetScheme.surfaceContainerLowest, colorSpec, label = "mood_sc_lowest")
    val surfaceContainerLow by animateColorAsState(targetScheme.surfaceContainerLow, colorSpec, label = "mood_sc_low")
    val surfaceContainer by animateColorAsState(targetScheme.surfaceContainer, colorSpec, label = "mood_sc")
    val surfaceContainerHigh by animateColorAsState(targetScheme.surfaceContainerHigh, colorSpec, label = "mood_sc_high")
    val surfaceContainerHighest by animateColorAsState(targetScheme.surfaceContainerHighest, colorSpec, label = "mood_sc_highest")
    val outline by animateColorAsState(targetScheme.outline, colorSpec, label = "mood_outline")
    val outlineVariant by animateColorAsState(targetScheme.outlineVariant, colorSpec, label = "mood_outline_v")

    val extraSmallDp by animateDpAsState(targetGeo.extraSmallDp.dp, shapeSpring, label = "mood_shape_xs")
    val smallDp by animateDpAsState(targetGeo.smallDp.dp, shapeSpring, label = "mood_shape_s")
    val mediumDp by animateDpAsState(targetGeo.mediumDp.dp, shapeSpring, label = "mood_shape_m")
    val largeDp by animateDpAsState(targetGeo.largeDp.dp, shapeSpring, label = "mood_shape_l")
    val extraLargeDp by animateDpAsState(targetGeo.extraLargeDp.dp, shapeSpring, label = "mood_shape_xl")
    val borderStrokeDp by animateDpAsState(targetGeo.borderStrokeDp.dp, shapeSpring, label = "mood_border_dp")

    val animatedScheme = targetScheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant
    )

    val animatedShapes = Shapes(
        extraSmall = RoundedCornerShape(extraSmallDp),
        small = RoundedCornerShape(smallDp),
        medium = RoundedCornerShape(mediumDp),
        large = RoundedCornerShape(largeDp),
        extraLarge = RoundedCornerShape(extraLargeDp)
    )

    return AnimatedMoodThemeState(
        mood = targetSpec.mood,
        label = targetSpec.mood.displayLabel,
        colorScheme = animatedScheme,
        shapes = animatedShapes,
        borderStrokeDp = borderStrokeDp
    )
}
