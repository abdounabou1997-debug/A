package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ai.PersonalityContextMode
import com.example.ai.VoiceInteractionPipeline
import com.example.ai.VoiceInteractionState
import com.example.ai.VoicePersonalityProfile
import com.example.ai.VoicePhase
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.SarahAtmosphere
import com.example.ui.theme.SarahAtmospherePresets
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Pure-Kotlin real-time microphone metering and symmetric spectrum shaping helpers
 * for [VoiceWaveformOverlay].
 */
object VoiceOverlayWaveformMath {

    const val DEFAULT_BAR_COUNT = 28
    private const val MIN_FLOOR = 0.06f

    fun normalizeAudioLevel(rmsDb: Float): Float {
        return VoiceInteractionPipeline.normalizeAudioLevel(rmsDb)
    }

    /**
     * Converts chronological microphone [history] plus instantaneous [currentLevel]
     * into a balanced [barCount]-element amplitude array in [0.06f, 1.0f].
     */
    fun buildDisplaySamples(
        history: List<Float>,
        currentLevel: Float,
        barCount: Int = DEFAULT_BAR_COUNT,
        isListening: Boolean,
        isProcessing: Boolean,
        phaseRadians: Float
    ): List<Float> {
        val count = barCount.coerceAtLeast(8)
        val clampedLevel = currentLevel.coerceIn(0f, 1f)
        val center = (count - 1) / 2f

        return List(count) { idx ->
            val normPos = idx.toFloat() / (count - 1).toFloat()
            val distFromCenter = abs(idx - center) / center.coerceAtLeast(1f)
            val gaussianWeight = exp((-distFromCenter * distFromCenter * 2.3f).toDouble()).toFloat()
            val hannWindow = (0.30f + 0.70f * sin(normPos * PI).toFloat()).coerceIn(0.22f, 1f)

            when {
                isListening -> {
                    val historySample = if (history.isNotEmpty()) {
                        val ageIdx = ((1f - distFromCenter) * (history.size - 1)).toInt()
                            .coerceIn(0, history.size - 1)
                        history[ageIdx].coerceIn(0f, 1f)
                    } else {
                        clampedLevel
                    }
                    val shimmer = 0.05f * abs(sin(phaseRadians * 1.35f + idx * 0.58f))
                    val liveCore = clampedLevel * (0.55f + 0.45f * gaussianWeight)
                    val blended = (liveCore * 0.58f + historySample * 0.42f + shimmer) * hannWindow
                    blended.coerceIn(0.08f, 1.0f)
                }

                isProcessing -> {
                    val carrier = 0.24f + 0.40f * abs(sin(phaseRadians * 1.45f + idx * 0.44f))
                    (carrier * hannWindow).coerceIn(0.10f, 0.86f)
                }

                else -> {
                    val calm = 0.07f + 0.04f * abs(sin(phaseRadians * 0.6f + idx * 0.35f))
                    (calm * hannWindow).coerceIn(MIN_FLOOR, 0.20f)
                }
            }
        }
    }

    fun computePeakCaps(
        samples: List<Float>,
        previousCaps: List<Float>,
        decayRate: Float = 0.90f
    ): List<Float> {
        return List(samples.size) { i ->
            val s = samples[i].coerceIn(0f, 1f)
            val prev = previousCaps.getOrNull(i) ?: MIN_FLOOR
            maxOf(s, prev * decayRate).coerceIn(MIN_FLOOR, 1.0f)
        }
    }

    fun computeOverlayGlowAlpha(
        normalizedLevel: Float,
        isListening: Boolean,
        isProcessing: Boolean
    ): Float {
        return when {
            isListening -> (0.26f + normalizedLevel.coerceIn(0f, 1f) * 0.54f).coerceIn(0.26f, 0.82f)
            isProcessing -> 0.42f
            else -> 0.16f
        }
    }
}

/**
 * Minimal, distraction-free Compose visual waveform overlay for the voice interaction interface.
 *
 * Designed with zero telemetry clutter: renders pure fluid mirrored spectrum bars, dual
 * harmonic Bezier ribbons, and an energy aura driven directly by real-time microphone input levels.
 */
@Composable
fun VoiceWaveformOverlay(
    visible: Boolean,
    voiceState: VoiceInteractionState,
    atmosphere: SarahAtmosphere = SarahAtmospherePresets.WarmHearth,
    contextMode: PersonalityContextMode = PersonalityContextMode.CASUAL_SARCASM,
    voiceProfile: VoicePersonalityProfile? = null,
    overrideRmsDb: Float? = null,
    isSpeaking: Boolean = false,
    embeddedInDialog: Boolean = false,
    compact: Boolean = false,
    canvasHeight: Dp = if (compact) 32.dp else if (embeddedInDialog) 48.dp else 56.dp,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
            slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 4 },
        exit = fadeOut(tween(180)) +
            slideOutVertically(tween(200)) { it / 4 },
        modifier = modifier
    ) {
        val isListening = voiceState.isListening ||
            voiceState.phase == VoicePhase.READY ||
            voiceState.phase == VoicePhase.LISTENING
        val isProcessing = voiceState.isProcessing && !isListening

        val effectiveRmsDb = overrideRmsDb ?: voiceState.rmsDb
        val liveNormalized = remember(effectiveRmsDb, voiceState.normalizedAudioLevel, isListening) {
            if (overrideRmsDb != null) {
                VoiceOverlayWaveformMath.normalizeAudioLevel(overrideRmsDb)
            } else if (voiceState.normalizedAudioLevel > 0f) {
                voiceState.normalizedAudioLevel.coerceIn(0f, 1f)
            } else if (isListening) {
                VoiceOverlayWaveformMath.normalizeAudioLevel(effectiveRmsDb)
            } else {
                0f
            }
        }

        val smoothedLevel by animateFloatAsState(
            targetValue = liveNormalized,
            animationSpec = tween(durationMillis = 75, easing = LinearEasing),
            label = "voice_overlay_rms_smooth"
        )

        var fallbackHistory by remember { mutableStateOf(emptyList<Float>()) }
        LaunchedEffect(liveNormalized, isListening) {
            if (voiceState.audioLevelHistory.isEmpty()) {
                fallbackHistory = if (isListening) {
                    (fallbackHistory + liveNormalized).takeLast(VoiceOverlayWaveformMath.DEFAULT_BAR_COUNT)
                } else {
                    emptyList()
                }
            }
        }
        val activeHistory = voiceState.audioLevelHistory.ifEmpty { fallbackHistory }

        val waveSpec = remember(contextMode, voiceProfile, voiceState.phase, isListening, isProcessing, isSpeaking) {
            VoiceWaveformSampler.resolveContextWaveSpec(
                contextMode = contextMode,
                voiceProfile = voiceProfile,
                phase = voiceState.phase,
                isListening = isListening,
                isProcessing = isProcessing || isSpeaking
            )
        }

        val infiniteTransition = rememberInfiniteTransition(label = "voice_overlay_wave_loop")
        val phaseRadians by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = waveSpec.cycleDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "voice_overlay_phase"
        )

        val barSamples = remember(activeHistory, smoothedLevel, isListening, isProcessing, isSpeaking, phaseRadians, compact) {
            VoiceOverlayWaveformMath.buildDisplaySamples(
                history = activeHistory,
                currentLevel = smoothedLevel,
                barCount = if (compact) 22 else VoiceOverlayWaveformMath.DEFAULT_BAR_COUNT,
                isListening = isListening,
                isProcessing = isProcessing || isSpeaking,
                phaseRadians = phaseRadians
            )
        }

        val glowAlpha = VoiceOverlayWaveformMath.computeOverlayGlowAlpha(
            normalizedLevel = smoothedLevel,
            isListening = isListening,
            isProcessing = isProcessing || isSpeaking
        )

        val primaryColor = when {
            voiceState.phase == VoicePhase.ERROR -> CrimsonAlert
            isListening -> CoralPrimary
            isProcessing || isSpeaking -> waveSpec.primaryColor
            else -> atmosphere.accentPrimary
        }
        val secondaryColor = if (isListening) CyanTertiary else waveSpec.secondaryColor
        val tertiaryColor = if (isListening) EmeraldHealthy else waveSpec.tertiaryColor

        val containerModifier = if (embeddedInDialog) {
            Modifier.fillMaxWidth()
        } else {
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        }

        val semanticState = when {
            isListening -> "listening"
            isProcessing -> "processing"
            isSpeaking -> "speaking"
            else -> "standby"
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (embeddedInDialog) {
                Color.Transparent
            } else {
                CarbonSurface.copy(alpha = 0.84f)
            },
            border = if (embeddedInDialog) {
                null
            } else {
                BorderStroke(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = glowAlpha),
                            secondaryColor.copy(alpha = glowAlpha * 0.85f),
                            tertiaryColor.copy(alpha = glowAlpha * 0.70f)
                        )
                    )
                )
            },
            shadowElevation = if (embeddedInDialog) 0.dp else 6.dp,
            modifier = containerModifier
                .testTag(if (embeddedInDialog) "voice_dialog_waveform_overlay" else "voice_waveform_overlay")
        ) {
            Box(
                modifier = Modifier
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = if (isListening) 0.10f + smoothedLevel * 0.12f else 0.04f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(
                        horizontal = if (embeddedInDialog) 4.dp else 14.dp,
                        vertical = if (embeddedInDialog) 2.dp else 8.dp
                    )
            ) {
                VoiceRealtimeWaveformCanvas(
                    barSamples = barSamples,
                    normalizedLevel = smoothedLevel,
                    peakLevel = maxOf(voiceState.peakAudioLevel, smoothedLevel),
                    phaseRadians = phaseRadians,
                    isListening = isListening,
                    isProcessing = isProcessing || isSpeaking,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    tertiaryColor = tertiaryColor,
                    waveSpec = waveSpec,
                    canvasHeight = canvasHeight,
                    compact = compact,
                    accessibilityLabel = "Real-time voice waveform ($semanticState)"
                )
            }
        }
    }
}

@Composable
private fun VoiceRealtimeWaveformCanvas(
    barSamples: List<Float>,
    normalizedLevel: Float,
    peakLevel: Float,
    phaseRadians: Float,
    isListening: Boolean,
    isProcessing: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    waveSpec: VoiceContextWaveSpec,
    canvasHeight: Dp,
    compact: Boolean,
    accessibilityLabel: String
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(canvasHeight)
            .semantics { contentDescription = accessibilityLabel }
            .testTag("voice_waveform_overlay_canvas")
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val centerY = h * 0.5f
        val maxHalfHeight = (h * 0.46f).coerceAtLeast(4f)
        val brush = Brush.horizontalGradient(
            colors = listOf(tertiaryColor, primaryColor, secondaryColor, tertiaryColor)
        )

        // Subtle center radial energy halo scaled by live mic level
        if (isListening || isProcessing) {
            val auraRadius = (w * 0.36f * (0.55f + normalizedLevel * 0.65f)).coerceAtLeast(20f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.20f + normalizedLevel * 0.16f),
                        secondaryColor.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, centerY),
                    radius = auraRadius
                ),
                center = Offset(w * 0.5f, centerY),
                radius = auraRadius
            )
        }

        // Mirrored fluid audio spectrum capsules
        val count = barSamples.size.coerceAtLeast(2)
        val stepX = w / count.toFloat()
        val barWidth = (stepX * 0.44f).coerceIn(2.dp.toPx(), 5.5.dp.toPx())
        val barRadius = barWidth * 0.5f

        for (i in 0 until count) {
            val sample = barSamples[i].coerceIn(0.06f, 1f)
            val halfH = (sample * maxHalfHeight).coerceAtLeast(1.8.dp.toPx())
            val cx = i * stepX + stepX * 0.5f

            drawRoundRect(
                brush = brush,
                topLeft = Offset(cx - barWidth * 0.5f, centerY - halfH),
                size = Size(barWidth, halfH * 2f),
                cornerRadius = CornerRadius(barRadius, barRadius),
                alpha = if (isListening) 0.48f + sample * 0.44f else if (isProcessing) 0.40f else 0.20f
            )
        }

        // Dual counter-phase continuous harmonic curves modulated by live RMS envelope
        val curveSamples = 52
        val primaryPoints = ArrayList<Offset>(curveSamples + 1)
        val ghostPoints = ArrayList<Offset>(curveSamples + 1)
        val envelope = when {
            isListening -> (0.26f + normalizedLevel * 0.78f + peakLevel * 0.14f).coerceIn(0.26f, 1.15f)
            isProcessing -> 0.56f
            else -> 0.16f
        }

        for (s in 0..curveSamples) {
            val u = s.toFloat() / curveSamples.toFloat()
            val x = u * w
            val barIdx = (u * (count - 1)).toInt().coerceIn(0, count - 1)
            val localMod = if (isListening) {
                (envelope * 0.58f + barSamples[barIdx] * 0.64f).coerceIn(0.2f, 1.2f)
            } else {
                envelope
            }

            val disp1 = VoiceWaveformSampler.evaluateContextWaveDisplacement(
                u = u,
                phaseRadians = phaseRadians * 1.15f,
                amplitudeEnvelope = localMod,
                cycles = waveSpec.cycles,
                harmonic2Amp = waveSpec.harmonic2Amp,
                harmonic3Amp = waveSpec.harmonic3Amp,
                squareness = waveSpec.squareness * 0.45f,
                ribbonDirection = 1f
            )
            val disp2 = VoiceWaveformSampler.evaluateContextWaveDisplacement(
                u = u,
                phaseRadians = phaseRadians * 0.85f + 1.2f,
                amplitudeEnvelope = localMod * 0.60f,
                cycles = (waveSpec.cycles * 0.8f).coerceAtLeast(1.2f),
                harmonic2Amp = waveSpec.harmonic2Amp * 0.7f,
                harmonic3Amp = waveSpec.harmonic3Amp * 0.5f,
                squareness = 0f,
                ribbonDirection = -1f
            )
            primaryPoints.add(Offset(x, centerY - disp1 * maxHalfHeight * 0.88f))
            ghostPoints.add(Offset(x, centerY - disp2 * maxHalfHeight * 0.80f))
        }

        drawPath(
            path = smoothWavePath(ghostPoints),
            brush = Brush.horizontalGradient(
                listOf(secondaryColor.copy(alpha = 0.40f), tertiaryColor.copy(alpha = 0.44f))
            ),
            style = Stroke(
                width = if (compact) 1.0.dp.toPx() else 1.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
        drawPath(
            path = smoothWavePath(primaryPoints),
            brush = brush,
            style = Stroke(
                width = if (compact) 1.6.dp.toPx() else 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            ),
            alpha = if (isListening || isProcessing) 0.96f else 0.62f
        )
    }
}

private fun smoothWavePath(points: List<Offset>): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points.first().x, points.first().y)
    for (i in 0 until points.size - 1) {
        val p0 = points[i]
        val p1 = points[i + 1]
        quadraticTo(p0.x, p0.y, (p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
    }
    lineTo(points.last().x, points.last().y)
}
