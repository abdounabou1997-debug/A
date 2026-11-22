package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

val SarahShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

/**
 * Root Material 3 theme for Sarah AI, backed by [MoodThemeEngine],
 * [rememberAnimatedMoodTheme], and [rememberMoodTransitionState] so color scheme tokens,
 * gradients, and shape geometries animate fluidly whenever Sarah's detected mood shifts.
 */
@Composable
fun SarahTheme(
    stealthDarkMode: Boolean = false,
    moodSpec: MoodThemeSpec? = null,
    content: @Composable () -> Unit
) {
    val resolvedSpec = moodSpec ?: MoodThemeEngine.specForMood(
        if (stealthDarkMode) SarahMoodThemeState.NOIR_INTIMATE else SarahMoodThemeState.WARM_DEADPAN
    )
    val animatedMoodTheme = rememberAnimatedMoodTheme(resolvedSpec)
    val moodTransition = rememberMoodTransitionState(resolvedSpec.mood)

    CompositionLocalProvider(
        LocalMoodThemeState provides animatedMoodTheme,
        LocalMoodTransitionState provides moodTransition
    ) {
        MaterialTheme(
            colorScheme = animatedMoodTheme.colorScheme,
            typography = SarahTypography,
            shapes = animatedMoodTheme.shapes,
            content = content
        )
    }
}
