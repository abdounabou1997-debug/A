package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AtmosphereGeometry
import com.example.ui.theme.GeometryMorphWeights
import com.example.ui.theme.LocalMoodTransitionState
import com.example.ui.theme.SarahAtmosphere
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-bleed Ultra-High-Definition volumetric ambient canvas.
 * Smoothly shifts colors, atmospheric depth, caustic arcs, and micro-luminescence
 * in response to Sarah's detected mood, user prompt, and voice energy.
 */
@Composable
fun SarahUhdAmbientBackdrop(
    atmosphere: SarahAtmosphere,
    isListening: Boolean,
    isGenerating: Boolean,
    voiceRmsDb: Float,
    modifier: Modifier = Modifier,
    rippleCenter: Offset? = null,
    rippleProgress: Float = 1f
) {
    val transition = rememberInfiniteTransition(label = "uhd_backdrop")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 11000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "uhd_drift"
    )
    val energy by animateFloatAsState(
        targetValue = when {
            isListening -> 0.85f + (voiceRmsDb.coerceIn(0f, 12f) / 12f) * 0.45f
            isGenerating -> 0.70f
            else -> 0.25f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "uhd_energy"
    )

    val moodTransition = LocalMoodTransitionState.current

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = atmosphere.bgBase)

        val w = size.width
        val h = size.height
        val maxDim = size.maxDimension

        if (moodTransition != null) {
            drawRect(
                brush = moodTransition.surfaceGradientBrush(alpha = (0.12f + energy * 0.10f).coerceAtMost(0.24f))
            )
        }

        val glowScale = moodTransition?.glowRadiusFraction ?: 0.78f
        val gradStartColor = moodTransition?.gradientStart ?: atmosphere.bgGlowPrimary
        val gradMidColor = moodTransition?.gradientMid ?: atmosphere.bgGlowSecondary
        val gradEndColor = moodTransition?.gradientEnd ?: atmosphere.accentTertiary

        // Primary volumetric nebula mesh
        val primaryCenter = Offset(
            x = w * (0.76f + 0.08f * cos(drift)),
            y = h * (0.14f + 0.05f * sin(drift * 0.8f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    gradStartColor.copy(alpha = (atmosphere.glowIntensity * (0.75f + energy * 0.45f)).coerceAtMost(0.42f)),
                    gradMidColor.copy(alpha = atmosphere.glowIntensity * 0.28f),
                    Color.Transparent
                ),
                center = primaryCenter,
                radius = maxDim * glowScale
            ),
            center = primaryCenter,
            radius = maxDim * glowScale
        )

        // Secondary counter-balanced atmospheric aura
        val secondaryCenter = Offset(
            x = w * (0.18f + 0.07f * sin(drift * 0.7f)),
            y = h * (0.82f + 0.06f * cos(drift * 0.9f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    gradMidColor.copy(alpha = (atmosphere.glowIntensity * 0.55f).coerceAtMost(0.28f)),
                    gradEndColor.copy(alpha = atmosphere.glowIntensity * 0.16f),
                    Color.Transparent
                ),
                center = secondaryCenter,
                radius = maxDim * (glowScale * 0.84f)
            ),
            center = secondaryCenter,
            radius = maxDim * (glowScale * 0.84f)
        )

        // Interactive bioluminescent star-motes drifting organically
        for (idx in 0 until 14) {
            val seedAngle = idx * 1.618f * PI.toFloat()
            val orbitX = (0.12f + ((idx * 19) % 76) / 100f) + 0.03f * cos(drift + seedAngle)
            val orbitY = (0.10f + ((idx * 29) % 80) / 100f) + 0.03f * sin(drift * 0.9f + seedAngle)
            val moteCenter = Offset(w * orbitX, h * orbitY)
            val shimmer = 0.22f + 0.28f * (0.5f + 0.5f * sin(drift * 1.7f + seedAngle))
            val moteColor = when (idx % 3) {
                0 -> gradStartColor
                1 -> gradMidColor
                else -> gradEndColor
            }
            drawCircle(
                color = moteColor.copy(alpha = (shimmer * (0.45f + energy * 0.55f)).coerceAtMost(0.42f)),
                radius = (2.2f + (idx % 3) * 1.4f),
                center = moteCenter
            )
        }

        // Subtle UHD caustic light horizon arc
        val arcPath = Path()
        val steps = 64
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = w * t
            val wave = sin(t * PI.toFloat() * 2f + drift) * (18f + energy * 24f)
            val y = h * 0.22f + wave
            if (i == 0) arcPath.moveTo(x, y) else arcPath.lineTo(x, y)
        }
        drawPath(
            path = arcPath,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    gradStartColor.copy(alpha = 0.09f + energy * 0.06f),
                    gradEndColor.copy(alpha = 0.08f),
                    Color.Transparent
                )
            ),
            style = Stroke(width = 1.5f, cap = StrokeCap.Round)
        )

        // Touch-reactive luminous shockwave ripple across the ambient surface
        if (rippleCenter != null && rippleProgress < 0.99f) {
            val fade = (1f - rippleProgress).coerceIn(0f, 1f)
            val radius = (maxDim * 0.42f * rippleProgress).coerceAtLeast(18f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        gradStartColor.copy(alpha = 0.22f * fade),
                        gradEndColor.copy(alpha = 0.10f * fade),
                        Color.Transparent
                    ),
                    center = rippleCenter,
                    radius = radius
                ),
                center = rippleCenter,
                radius = radius
            )
            drawCircle(
                color = gradStartColor.copy(alpha = 0.36f * fade),
                radius = radius * 0.72f,
                center = rippleCenter,
                style = Stroke(width = (2.5f * fade).coerceAtLeast(0.8f))
            )
        }
    }
}

/**
 * Interactive Ultra-High-Definition Living Core.
 * Morphs shape, harmonic geometry, refraction rings, and color spectrum
 * based on Sarah's detected mood & prompt, and reacts to user touch & drag.
 */
@Composable
fun SarahUhdLivingOrb(
    atmosphere: SarahAtmosphere,
    isListening: Boolean = false,
    isGenerating: Boolean = false,
    voiceRmsDb: Float = 0f,
    size: Dp = 132.dp,
    interactive: Boolean = true,
    onTapOrb: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val rippleProgress = remember { Animatable(1f) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    val smoothDragX by animateFloatAsState(
        targetValue = dragOffset.x,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "orb_drag_x"
    )
    val smoothDragY by animateFloatAsState(
        targetValue = dragOffset.y,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "orb_drag_y"
    )

    val transition = rememberInfiniteTransition(label = "uhd_living_orb")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isListening || isGenerating) 1800 else atmosphere.pulseDurationMs * 2,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_phase"
    )
    val breath by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = if (isListening || isGenerating) 1.09f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isListening) 680 else atmosphere.pulseDurationMs,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breath"
    )
    val rmsBoost by animateFloatAsState(
        targetValue = if (isListening) (voiceRmsDb.coerceIn(0f, 12f) / 12f) * 0.20f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "orb_rms"
    )

    val pointerModifier = if (interactive) {
        Modifier
            .pointerInput(Unit) {
                detectTapGestures {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    scope.launch {
                        rippleProgress.snapTo(0f)
                        rippleProgress.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
                    }
                    onTapOrb?.invoke()
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { dragOffset = Offset.Zero },
                    onDragCancel = { dragOffset = Offset.Zero },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragOffset = Offset(
                            x = (dragOffset.x + dragAmount.x * 0.35f).coerceIn(-28f, 28f),
                            y = (dragOffset.y + dragAmount.y * 0.35f).coerceIn(-28f, 28f)
                        )
                    }
                )
            }
    } else {
        Modifier
    }

    val moodOrbWeights = LocalMoodTransitionState.current?.orbitalWeights

    Box(
        modifier = modifier
            .size(size)
            .then(pointerModifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(
                x = this.size.width / 2f + smoothDragX,
                y = this.size.height / 2f + smoothDragY
            )
            val baseR = (this.size.minDimension / 2f) * 0.62f * (breath + rmsBoost)
            val activeFactor = if (isListening || isGenerating) 1.55f else 1.0f

            // 1. Soft multi-layered volumetric outer halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        atmosphere.accentPrimary.copy(alpha = 0.36f),
                        atmosphere.accentSecondary.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseR * 1.58f
                ),
                center = center,
                radius = baseR * 1.58f
            )

            // 2. Interactive touch ripple ring
            val rp = rippleProgress.value
            if (rp < 0.99f) {
                drawCircle(
                    color = atmosphere.accentSecondary.copy(alpha = (1f - rp) * 0.55f),
                    radius = baseR * (0.85f + rp * 0.90f),
                    center = center,
                    style = Stroke(width = (3.5f * (1f - rp)).coerceAtLeast(1f))
                )
            }

            // 3. UHD 180-segment morphing geometric contour (outer luminous shell)
            val outerPath = buildMorphingPath(
                center = center,
                radius = baseR,
                geometry = atmosphere.geometryStyle,
                lobes = atmosphere.harmonicLobes,
                phase = phase,
                amplitude = baseR * 0.085f * activeFactor,
                morphWeights = moodOrbWeights
            )
            drawPath(
                path = outerPath,
                brush = Brush.radialGradient(
                    colors = listOf(
                        atmosphere.accentPrimary.copy(alpha = 0.24f),
                        atmosphere.accentSecondary.copy(alpha = 0.12f),
                        atmosphere.accentTertiary.copy(alpha = 0.04f)
                    ),
                    center = center,
                    radius = baseR * 1.15f
                )
            )
            drawPath(
                path = outerPath,
                brush = Brush.sweepGradient(
                    colors = listOf(
                        atmosphere.accentPrimary,
                        atmosphere.accentSecondary,
                        atmosphere.accentTertiary,
                        atmosphere.accentPrimary
                    ),
                    center = center
                ),
                style = Stroke(
                    width = (this.size.minDimension * 0.028f).coerceIn(2.2f, 5.2f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // 4. Counter-rotating inner caustic ribbon
            val innerPath = buildMorphingPath(
                center = center,
                radius = baseR * 0.74f,
                geometry = atmosphere.geometryStyle,
                lobes = (atmosphere.harmonicLobes + 1).coerceAtMost(7),
                phase = -phase * 1.3f,
                amplitude = baseR * 0.06f * activeFactor,
                morphWeights = moodOrbWeights
            )
            drawPath(
                path = innerPath,
                brush = Brush.sweepGradient(
                    colors = listOf(
                        atmosphere.accentTertiary.copy(alpha = 0.80f),
                        Color.White.copy(alpha = 0.65f),
                        atmosphere.accentPrimary.copy(alpha = 0.80f),
                        atmosphere.accentTertiary.copy(alpha = 0.80f)
                    ),
                    center = center
                ),
                style = Stroke(
                    width = (this.size.minDimension * 0.015f).coerceIn(1.3f, 2.8f),
                    cap = StrokeCap.Round
                ),
                blendMode = BlendMode.Screen
            )

            // 5. Specular crystalline core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        atmosphere.accentSecondary.copy(alpha = 0.85f),
                        atmosphere.accentPrimary.copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - baseR * 0.12f, center.y - baseR * 0.12f),
                    radius = baseR * 0.52f
                ),
                radius = baseR * 0.44f,
                center = center
            )
        }
    }
}

private fun DrawScope.buildMorphingPath(
    center: Offset,
    radius: Float,
    geometry: AtmosphereGeometry,
    lobes: Int,
    phase: Float,
    amplitude: Float,
    morphWeights: GeometryMorphWeights? = null
): Path {
    val path = Path()
    val steps = 180
    val twoPi = (2.0 * PI).toFloat()

    val w = morphWeights ?: when (geometry) {
        AtmosphereGeometry.ORGANIC_ORB -> GeometryMorphWeights(1f, 0f, 0f, 0f, 0f, 0f)
        AtmosphereGeometry.CRYSTAL_PRISM -> GeometryMorphWeights(0f, 1f, 0f, 0f, 0f, 0f)
        AtmosphereGeometry.SERENE_HALO -> GeometryMorphWeights(0f, 0f, 1f, 0f, 0f, 0f)
        AtmosphereGeometry.HARMONIC_BLOOM -> GeometryMorphWeights(0f, 0f, 0f, 1f, 0f, 0f)
        AtmosphereGeometry.STUDIO_WAVE -> GeometryMorphWeights(0f, 0f, 0f, 0f, 1f, 0f)
        AtmosphereGeometry.NOIR_LENS -> GeometryMorphWeights(0f, 0f, 0f, 0f, 0f, 1f)
    }

    for (i in 0..steps) {
        val theta = (i.toFloat() / steps) * twoPi
        val mOrganic = if (w.organic > 0.001f) {
            (sin(theta * lobes + phase) * amplitude * 0.75f +
                cos(theta * 2f - phase * 0.6f) * amplitude * 0.35f) * w.organic
        } else 0f

        val mCrystal = if (w.crystal > 0.001f) {
            val facet = abs(cos(theta * (lobes / 2f) + phase * 0.25f))
            ((facet - 0.5f) * amplitude * 1.45f) * w.crystal
        } else 0f

        val mSerene = if (w.serene > 0.001f) {
            (sin(theta * 2f + phase * 0.5f) * amplitude * 0.42f) * w.serene
        } else 0f

        val mBloom = if (w.bloom > 0.001f) {
            (sin(theta * lobes + phase) * amplitude * 1.15f +
                sin(theta * (lobes * 2) - phase * 1.4f) * amplitude * 0.32f) * w.bloom
        } else 0f

        val mStudio = if (w.studio > 0.001f) {
            (cos(theta * 4f + phase * 0.4f) * amplitude * 0.65f +
                sin(theta * 8f - phase) * amplitude * 0.22f) * w.studio
        } else 0f

        val mNoir = if (w.noir > 0.001f) {
            (cos(theta * 3f + phase * 0.8f) * amplitude * 0.82f) * w.noir
        } else 0f

        val r = radius + mOrganic + mCrystal + mSerene + mBloom + mStudio + mNoir
        val px = center.x + cos(theta) * r
        val py = center.y + sin(theta) * r
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    return path
}
