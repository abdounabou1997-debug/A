package com.example.ui.theme

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom Compose [Shape] that smoothly morphs corner geometry between soft organic curves
 * (`facetCutRatio == 0f`) and crisp architectural chamfer/prism facets (`facetCutRatio -> 1f`),
 * supporting independent per-corner radii.
 */
@Immutable
data class MorphingMoodShape(
    val topStartDp: Dp,
    val topEndDp: Dp,
    val bottomEndDp: Dp,
    val bottomStartDp: Dp,
    val facetCutRatio: Float = 0f
) : Shape {

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val w = size.width
        val h = size.height
        val maxR = min(w, h) / 2f
        val cut = facetCutRatio.coerceIn(0f, 1f)

        val rawTs = with(density) { topStartDp.toPx() }.coerceIn(0f, maxR)
        val rawTe = with(density) { topEndDp.toPx() }.coerceIn(0f, maxR)
        val rawBe = with(density) { bottomEndDp.toPx() }.coerceIn(0f, maxR)
        val rawBs = with(density) { bottomStartDp.toPx() }.coerceIn(0f, maxR)

        val ts = if (layoutDirection == LayoutDirection.Ltr) rawTs else rawTe
        val te = if (layoutDirection == LayoutDirection.Ltr) rawTe else rawTs
        val be = if (layoutDirection == LayoutDirection.Ltr) rawBe else rawBs
        val bs = if (layoutDirection == LayoutDirection.Ltr) rawBs else rawBe

        // Bezier handle ratio: 0.55228f approximates a circular arc; 0f draws a straight chamfer facet.
        val handle = 0.55228475f * (1f - cut)

        val path = Path().apply {
            moveTo(ts, 0f)
            lineTo(w - te, 0f)
            if (te > 0f) {
                cubicTo(
                    w - te * (1f - handle), 0f,
                    w, te * (1f - handle),
                    w, te
                )
            }
            lineTo(w, h - be)
            if (be > 0f) {
                cubicTo(
                    w, h - be * (1f - handle),
                    w - be * (1f - handle), h,
                    w - be, h
                )
            }
            lineTo(bs, h)
            if (bs > 0f) {
                cubicTo(
                    bs * (1f - handle), h,
                    0f, h - bs * (1f - handle),
                    0f, h - bs
                )
            }
            lineTo(0f, ts)
            if (ts > 0f) {
                cubicTo(
                    0f, ts * (1f - handle),
                    ts * (1f - handle), 0f,
                    ts, 0f
                )
            }
            close()
        }
        return Outline.Generic(path)
    }
}

@Immutable
data class GeometryMorphWeights(
    val organic: Float,
    val crystal: Float,
    val serene: Float,
    val bloom: Float,
    val studio: Float,
    val noir: Float
)

val LocalMoodTransitionState = compositionLocalOf<MoodTransitionState?> { null }

@Immutable
data class MoodTransitionState(
    val mood: SarahMoodThemeState,
    val containerShape: Shape,
    val pillShape: Shape,
    val bubbleCornerDp: Dp,
    val facetCutRatio: Float,
    val gradientAngleDeg: Float,
    val gradientStart: Color,
    val gradientMid: Color,
    val gradientEnd: Color,
    val borderStart: Color,
    val borderEnd: Color,
    val glowRadiusFraction: Float,
    val orbitalWeights: GeometryMorphWeights
) {
    fun surfaceGradientBrush(alpha: Float = 0.22f): Brush =
        angledBrush(
            colors = listOf(
                gradientStart.copy(alpha = alpha),
                gradientMid.copy(alpha = alpha * 0.72f),
                gradientEnd.copy(alpha = alpha * 0.45f)
            ),
            angleDeg = gradientAngleDeg
        )

    fun accentGradientBrush(alpha: Float = 1f): Brush =
        angledBrush(
            colors = listOf(
                gradientStart.copy(alpha = alpha),
                gradientMid.copy(alpha = alpha),
                gradientEnd.copy(alpha = alpha)
            ),
            angleDeg = gradientAngleDeg
        )

    fun borderGradientBrush(alpha: Float = 0.65f): Brush =
        angledBrush(
            colors = listOf(
                borderStart.copy(alpha = alpha),
                borderEnd.copy(alpha = alpha * 0.55f),
                borderStart.copy(alpha = alpha * 0.80f)
            ),
            angleDeg = gradientAngleDeg + 45f
        )

    fun messageBubbleShape(isUser: Boolean): Shape {
        val tailDp = (bubbleCornerDp * 0.28f).coerceAtLeast(4.dp)
        return MorphingMoodShape(
            topStartDp = bubbleCornerDp,
            topEndDp = bubbleCornerDp,
            bottomStartDp = if (isUser) bubbleCornerDp else tailDp,
            bottomEndDp = if (isUser) tailDp else bubbleCornerDp,
            facetCutRatio = facetCutRatio
        )
    }

    private fun angledBrush(colors: List<Color>, angleDeg: Float): Brush {
        val rad = (angleDeg * PI / 180.0).toFloat()
        val dx = cos(rad)
        val dy = sin(rad)
        return Brush.linearGradient(
            colors = colors,
            start = Offset(
                x = if (dx >= 0f) 0f else Float.POSITIVE_INFINITY,
                y = if (dy >= 0f) 0f else Float.POSITIVE_INFINITY
            ),
            end = Offset(
                x = if (dx >= 0f) 900f * dx.coerceAtLeast(0.15f) else 0f,
                y = if (dy >= 0f) 900f * dy.coerceAtLeast(0.15f) else 0f
            )
        )
    }
}

/**
 * Coordinates a multi-property Compose [updateTransition] across corner shapes,
 * chamfer/prism facet ratios, multi-stop color gradients, gradient sweep angles,
 * and harmonic orb morphing weights whenever [mood] changes.
 */
@Composable
fun rememberMoodTransitionState(mood: SarahMoodThemeState): MoodTransitionState {
    val transition = updateTransition(targetState = mood, label = "sarah_mood_morph_transition")

    val colorAnimSpec = tween<Color>(durationMillis = 680, easing = FastOutSlowInEasing)
    val floatAnimSpec = tween<Float>(durationMillis = 640, easing = FastOutSlowInEasing)
    val dpSpringSpec = spring<Dp>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    val topStartDp by transition.animateDp(transitionSpec = { dpSpringSpec }, label = "ts_dp") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 24.dp
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 10.dp
            SarahMoodThemeState.EMPATHETIC_CALM -> 30.dp
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 28.dp
            SarahMoodThemeState.CRAFT_PRECISION -> 16.dp
            SarahMoodThemeState.NOIR_INTIMATE -> 20.dp
        }
    }
    val topEndDp by transition.animateDp(transitionSpec = { dpSpringSpec }, label = "te_dp") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 24.dp
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 10.dp
            SarahMoodThemeState.EMPATHETIC_CALM -> 30.dp
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 14.dp
            SarahMoodThemeState.CRAFT_PRECISION -> 16.dp
            SarahMoodThemeState.NOIR_INTIMATE -> 14.dp
        }
    }
    val bottomEndDp by transition.animateDp(transitionSpec = { dpSpringSpec }, label = "be_dp") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 24.dp
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 10.dp
            SarahMoodThemeState.EMPATHETIC_CALM -> 30.dp
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 28.dp
            SarahMoodThemeState.CRAFT_PRECISION -> 16.dp
            SarahMoodThemeState.NOIR_INTIMATE -> 20.dp
        }
    }
    val bottomStartDp by transition.animateDp(transitionSpec = { dpSpringSpec }, label = "bs_dp") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 24.dp
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 10.dp
            SarahMoodThemeState.EMPATHETIC_CALM -> 30.dp
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 14.dp
            SarahMoodThemeState.CRAFT_PRECISION -> 16.dp
            SarahMoodThemeState.NOIR_INTIMATE -> 14.dp
        }
    }
    val bubbleCornerDp by transition.animateDp(transitionSpec = { dpSpringSpec }, label = "bubble_dp") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 22.dp
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 12.dp
            SarahMoodThemeState.EMPATHETIC_CALM -> 28.dp
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 26.dp
            SarahMoodThemeState.CRAFT_PRECISION -> 16.dp
            SarahMoodThemeState.NOIR_INTIMATE -> 18.dp
        }
    }
    val pillCornerDp by transition.animateDp(transitionSpec = { dpSpringSpec }, label = "pill_dp") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 20.dp
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 6.dp
            SarahMoodThemeState.EMPATHETIC_CALM -> 24.dp
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 22.dp
            SarahMoodThemeState.CRAFT_PRECISION -> 10.dp
            SarahMoodThemeState.NOIR_INTIMATE -> 12.dp
        }
    }

    val facetCutRatio by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "facet_cut") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 0.0f
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 0.62f
            SarahMoodThemeState.EMPATHETIC_CALM -> 0.0f
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 0.10f
            SarahMoodThemeState.CRAFT_PRECISION -> 0.35f
            SarahMoodThemeState.NOIR_INTIMATE -> 0.28f
        }
    }

    val gradientAngleDeg by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "grad_angle") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 32f
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 135f
            SarahMoodThemeState.EMPATHETIC_CALM -> 90f
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 25f
            SarahMoodThemeState.CRAFT_PRECISION -> 160f
            SarahMoodThemeState.NOIR_INTIMATE -> 120f
        }
    }

    val glowRadiusFraction by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "glow_frac") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> 0.78f
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> 0.66f
            SarahMoodThemeState.EMPATHETIC_CALM -> 0.90f
            SarahMoodThemeState.PLAYFUL_CREATIVE -> 0.86f
            SarahMoodThemeState.CRAFT_PRECISION -> 0.72f
            SarahMoodThemeState.NOIR_INTIMATE -> 0.74f
        }
    }

    val gradientStart by transition.animateColor(transitionSpec = { colorAnimSpec }, label = "grad_start") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> Color(0xFFFF7A59)
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> Color(0xFF38BDF8)
            SarahMoodThemeState.EMPATHETIC_CALM -> Color(0xFFA78BFA)
            SarahMoodThemeState.PLAYFUL_CREATIVE -> Color(0xFFFB7185)
            SarahMoodThemeState.CRAFT_PRECISION -> Color(0xFF34D399)
            SarahMoodThemeState.NOIR_INTIMATE -> Color(0xFFA855F7)
        }
    }
    val gradientMid by transition.animateColor(transitionSpec = { colorAnimSpec }, label = "grad_mid") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> Color(0xFFFFBE73)
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> Color(0xFF818CF8)
            SarahMoodThemeState.EMPATHETIC_CALM -> Color(0xFF93C5FD)
            SarahMoodThemeState.PLAYFUL_CREATIVE -> Color(0xFFFBBF24)
            SarahMoodThemeState.CRAFT_PRECISION -> Color(0xFF5EEAD4)
            SarahMoodThemeState.NOIR_INTIMATE -> Color(0xFF6366F1)
        }
    }
    val gradientEnd by transition.animateColor(transitionSpec = { colorAnimSpec }, label = "grad_end") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> Color(0xFF6DD3B5)
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> Color(0xFF2DD4BF)
            SarahMoodThemeState.EMPATHETIC_CALM -> Color(0xFF6EE7B7)
            SarahMoodThemeState.PLAYFUL_CREATIVE -> Color(0xFFC084FC)
            SarahMoodThemeState.CRAFT_PRECISION -> Color(0xFFFDE68A)
            SarahMoodThemeState.NOIR_INTIMATE -> Color(0xFF34D399)
        }
    }
    val borderStart by transition.animateColor(transitionSpec = { colorAnimSpec }, label = "border_start") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> Color(0xFFFF9E7D)
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> Color(0xFF38BDF8)
            SarahMoodThemeState.EMPATHETIC_CALM -> Color(0xFFA78BFA)
            SarahMoodThemeState.PLAYFUL_CREATIVE -> Color(0xFFFB7185)
            SarahMoodThemeState.CRAFT_PRECISION -> Color(0xFF34D399)
            SarahMoodThemeState.NOIR_INTIMATE -> Color(0xFFA855F7)
        }
    }
    val borderEnd by transition.animateColor(transitionSpec = { colorAnimSpec }, label = "border_end") {
        when (it) {
            SarahMoodThemeState.WARM_DEADPAN -> Color(0xFF423630)
            SarahMoodThemeState.FOCUSED_ANALYTICAL -> Color(0xFF6366F1)
            SarahMoodThemeState.EMPATHETIC_CALM -> Color(0xFF93C5FD)
            SarahMoodThemeState.PLAYFUL_CREATIVE -> Color(0xFFFBBF24)
            SarahMoodThemeState.CRAFT_PRECISION -> Color(0xFF2DD4BF)
            SarahMoodThemeState.NOIR_INTIMATE -> Color(0xFF34D399)
        }
    }

    // Smooth cross-morphing weights for the 6 living orb geometry topologies
    val wOrganic by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "w_organic") {
        if (it == SarahMoodThemeState.WARM_DEADPAN) 1f else 0f
    }
    val wCrystal by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "w_crystal") {
        if (it == SarahMoodThemeState.FOCUSED_ANALYTICAL) 1f else 0f
    }
    val wSerene by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "w_serene") {
        if (it == SarahMoodThemeState.EMPATHETIC_CALM) 1f else 0f
    }
    val wBloom by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "w_bloom") {
        if (it == SarahMoodThemeState.PLAYFUL_CREATIVE) 1f else 0f
    }
    val wStudio by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "w_studio") {
        if (it == SarahMoodThemeState.CRAFT_PRECISION) 1f else 0f
    }
    val wNoir by transition.animateFloat(transitionSpec = { floatAnimSpec }, label = "w_noir") {
        if (it == SarahMoodThemeState.NOIR_INTIMATE) 1f else 0f
    }

    return MoodTransitionState(
        mood = transition.currentState,
        containerShape = MorphingMoodShape(
            topStartDp = topStartDp,
            topEndDp = topEndDp,
            bottomEndDp = bottomEndDp,
            bottomStartDp = bottomStartDp,
            facetCutRatio = facetCutRatio
        ),
        pillShape = MorphingMoodShape(
            topStartDp = pillCornerDp,
            topEndDp = pillCornerDp,
            bottomEndDp = pillCornerDp,
            bottomStartDp = pillCornerDp,
            facetCutRatio = facetCutRatio * 0.85f
        ),
        bubbleCornerDp = bubbleCornerDp,
        facetCutRatio = facetCutRatio,
        gradientAngleDeg = gradientAngleDeg,
        gradientStart = gradientStart,
        gradientMid = gradientMid,
        gradientEnd = gradientEnd,
        borderStart = borderStart,
        borderEnd = borderEnd,
        glowRadiusFraction = glowRadiusFraction,
        orbitalWeights = GeometryMorphWeights(
            organic = wOrganic,
            crystal = wCrystal,
            serene = wSerene,
            bloom = wBloom,
            studio = wStudio,
            noir = wNoir
        )
    )
}
