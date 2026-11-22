package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ai.PersonalityContextMode
import com.example.ai.VoiceInflectionStyle
import com.example.ai.VoicePersonalityProfile
import com.example.ai.VoicePhase
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NoirVioletPrimary
import com.example.ui.theme.SlateSurface
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/**
 * Morphable visual and harmonic synthesis signature for a Sarah AI [PersonalityContextMode]
 * or active [VoiceInflectionStyle].
 */
@Immutable
data class VoiceContextWaveSpec(
    val styleId: String,
    val badgeLabel: String,
    val primaryColor: Color,
    val secondaryColor: Color,
    val tertiaryColor: Color,
    val cycles: Float,
    val harmonic2Amp: Float,
    val harmonic3Amp: Float,
    val squareness: Float,
    val ribbonSpread: Float,
    val fillAlpha: Float,
    val glowWidthDp: Float,
    val cycleDurationMs: Int,
    val gridDensity: Int
)

/**
 * Pure-Kotlin audio amplitude, harmonic synthesis, and wave-path math helper for [SarahVoiceWaveformCanvas].
 */
object VoiceWaveformSampler {

    const val DEFAULT_BAR_COUNT = 32
    const val WAVE_PATH_SAMPLES = 64

    /**
     * Normalizes Android SpeechRecognizer RMS dB values (~ -2 dB to +12 dB) into [0f, 1f].
     */
    fun normalizeRmsDb(rmsDb: Float): Float {
        if (!rmsDb.isFinite()) return 0f
        return ((rmsDb + 2f) / 14f).coerceIn(0f, 1f)
    }

    /**
     * Appends [normalizedAmplitude] to a fixed-capacity sliding ring buffer.
     */
    fun appendSample(
        history: List<Float>,
        normalizedAmplitude: Float,
        capacity: Int = DEFAULT_BAR_COUNT
    ): List<Float> {
        val safeCap = capacity.coerceAtLeast(4)
        val clamped = normalizedAmplitude.coerceIn(0f, 1f)
        val base = if (history.size < safeCap) {
            List(safeCap - history.size) { 0.08f } + history
        } else {
            history.takeLast(safeCap)
        }
        return (base.drop(1) + clamped)
    }

    /**
     * Computes a Hann-windowed, phase-modulated bar height fraction in [0.08f, 1.0f]
     * for responsive visual feedback during listening, neural processing, and idle states.
     */
    fun computeBarHeightFraction(
        sample: Float,
        index: Int,
        totalBars: Int,
        phaseRadians: Float,
        isListening: Boolean,
        isProcessing: Boolean
    ): Float {
        val n = totalBars.coerceAtLeast(2)
        val t = index.toFloat() / (n - 1).toFloat()
        val window = (0.35f + 0.65f * sin(t * PI).toFloat()).coerceIn(0.25f, 1f)

        return when {
            isListening -> {
                val ripple = 0.08f * sin(phaseRadians + index * 0.55f)
                ((sample.coerceIn(0.05f, 1f) * 0.88f + abs(ripple)) * window).coerceIn(0.10f, 1.0f)
            }
            isProcessing -> {
                val wave = 0.28f + 0.42f * abs(sin(phaseRadians * 1.4f + index * 0.42f))
                (wave * window).coerceIn(0.12f, 0.92f)
            }
            else -> {
                val idleBreath = 0.12f + 0.06f * abs(sin(phaseRadians * 0.5f + index * 0.35f))
                (idleBreath * window).coerceIn(0.08f, 0.26f)
            }
        }
    }

    /**
     * Resolves the synthesis wave geometry, harmonic ratios, colors, and cadence for the active
     * [PersonalityContextMode] and [VoicePersonalityProfile].
     */
    fun resolveContextWaveSpec(
        contextMode: PersonalityContextMode,
        voiceProfile: VoicePersonalityProfile? = null,
        phase: VoicePhase = VoicePhase.IDLE,
        isListening: Boolean = false,
        isProcessing: Boolean = false
    ): VoiceContextWaveSpec {
        val effectiveMode = voiceProfile?.contextMode ?: contextMode
        val inflection = voiceProfile?.inflection

        val base = when {
            voiceProfile?.isTerminalFormal == true ||
                inflection == VoiceInflectionStyle.FORMAL_PRECISION ||
                effectiveMode == PersonalityContextMode.TECHNICAL_CODING -> VoiceContextWaveSpec(
                styleId = "FORMAL_CODING",
                badgeLabel = if (voiceProfile?.isTerminalFormal == true) "FORMAL • TERMINAL" else "FORMAL • CODING",
                primaryColor = CyanTertiary,
                secondaryColor = Color(0xFF6366F1),
                tertiaryColor = EmeraldHealthy,
                cycles = 4.2f,
                harmonic2Amp = 0.24f,
                harmonic3Amp = 0.28f,
                squareness = 0.72f,
                ribbonSpread = 0.22f,
                fillAlpha = 0.20f,
                glowWidthDp = 5.5f,
                cycleDurationMs = 950,
                gridDensity = 8
            )

            inflection == VoiceInflectionStyle.ANALYTICAL_AUTHORITATIVE ||
                effectiveMode == PersonalityContextMode.ACADEMIC_RESEARCH -> VoiceContextWaveSpec(
                styleId = "ANALYTICAL_ACADEMIC",
                badgeLabel = "ANALYTICAL • ACADEMIC",
                primaryColor = EmeraldHealthy,
                secondaryColor = Color(0xFF5EEAD4),
                tertiaryColor = CyanTertiary,
                cycles = 2.6f,
                harmonic2Amp = 0.36f,
                harmonic3Amp = 0.14f,
                squareness = 0.16f,
                ribbonSpread = 0.44f,
                fillAlpha = 0.24f,
                glowWidthDp = 6.5f,
                cycleDurationMs = 1550,
                gridDensity = 6
            )

            inflection == VoiceInflectionStyle.EMPATHETIC_WARM -> VoiceContextWaveSpec(
                styleId = "EMPATHETIC_WARM",
                badgeLabel = "EMPATHETIC • WARM",
                primaryColor = NoirVioletPrimary,
                secondaryColor = Color(0xFF93C5FD),
                tertiaryColor = Color(0xFF6EE7B7),
                cycles = 1.6f,
                harmonic2Amp = 0.18f,
                harmonic3Amp = 0.05f,
                squareness = 0.0f,
                ribbonSpread = 0.52f,
                fillAlpha = 0.30f,
                glowWidthDp = 9.0f,
                cycleDurationMs = 2100,
                gridDensity = 0
            )

            inflection == VoiceInflectionStyle.NOIR_VELVET -> VoiceContextWaveSpec(
                styleId = "NOIR_VELVET",
                badgeLabel = "NOIR • VELVET",
                primaryColor = Color(0xFFA855F7),
                secondaryColor = EmeraldHealthy,
                tertiaryColor = CyanTertiary,
                cycles = 2.0f,
                harmonic2Amp = 0.26f,
                harmonic3Amp = 0.08f,
                squareness = 0.05f,
                ribbonSpread = 0.56f,
                fillAlpha = 0.26f,
                glowWidthDp = 8.0f,
                cycleDurationMs = 1950,
                gridDensity = 2
            )

            inflection == VoiceInflectionStyle.ENERGIZED_BANTER -> VoiceContextWaveSpec(
                styleId = "ENERGIZED_BANTER",
                badgeLabel = "PLAYFUL • BANTER",
                primaryColor = Color(0xFFFB7185),
                secondaryColor = AmberSecondary,
                tertiaryColor = CoralPrimary,
                cycles = 3.5f,
                harmonic2Amp = 0.32f,
                harmonic3Amp = 0.22f,
                squareness = 0.08f,
                ribbonSpread = 0.38f,
                fillAlpha = 0.26f,
                glowWidthDp = 7.5f,
                cycleDurationMs = 880,
                gridDensity = 3
            )

            else -> VoiceContextWaveSpec(
                styleId = "DEADPAN_WIT",
                badgeLabel = "DEADPAN • MAX BLACK",
                primaryColor = CoralPrimary,
                secondaryColor = AmberSecondary,
                tertiaryColor = Color(0xFF6DD3B5),
                cycles = 2.4f,
                harmonic2Amp = 0.22f,
                harmonic3Amp = 0.12f,
                squareness = 0.04f,
                ribbonSpread = 0.36f,
                fillAlpha = 0.24f,
                glowWidthDp = 7.0f,
                cycleDurationMs = 1400,
                gridDensity = 2
            )
        }

        // Modulate slight rate acceleration when live mic or synthesis is active
        val activeDuration = when {
            isListening -> (base.cycleDurationMs * 0.80f).toInt().coerceAtLeast(650)
            isProcessing -> (base.cycleDurationMs * 0.90f).toInt().coerceAtLeast(700)
            else -> base.cycleDurationMs
        }

        return if (phase == VoicePhase.ERROR) {
            base.copy(
                primaryColor = CrimsonAlert,
                secondaryColor = AmberSecondary,
                cycleDurationMs = activeDuration
            )
        } else {
            base.copy(cycleDurationMs = activeDuration)
        }
    }

    /**
     * Evaluates normalized vertical wave displacement in [-1f, 1f] at horizontal position [u] in [0f, 1f],
     * blending fundamental + 2nd + 3rd harmonic carriers, waveshaping squareness, and edge windowing.
     */
    fun evaluateContextWaveDisplacement(
        u: Float,
        phaseRadians: Float,
        amplitudeEnvelope: Float,
        cycles: Float,
        harmonic2Amp: Float,
        harmonic3Amp: Float,
        squareness: Float,
        ribbonDirection: Float = 1f
    ): Float {
        val clampedU = u.coerceIn(0f, 1f)
        val env = sin(clampedU * PI).toFloat().coerceAtLeast(0f).pow(0.78f)
        val theta = (clampedU * cycles * 2.0 * PI).toFloat() + phaseRadians * ribbonDirection

        val h1 = sin(theta)
        val h2 = harmonic2Amp * sin(theta * 2.0f + 0.65f * ribbonDirection)
        val h3 = harmonic3Amp * sin(theta * 3.0f - 0.45f)
        val raw = ((h1 + h2 + h3) / (1f + abs(harmonic2Amp) + abs(harmonic3Amp))).coerceIn(-1f, 1f)

        // Smoothly shapes pure sine into crisp architectural/digital plateaus as squareness -> 1f
        val k = squareness.coerceIn(0f, 1f) * 3.4f
        val shaped = if (k > 0.01f) {
            (raw * (1f + k)) / (1f + k * abs(raw))
        } else {
            raw
        }

        return (shaped * env * amplitudeEnvelope.coerceIn(0.08f, 1.25f)).coerceIn(-1f, 1f)
    }
}

/**
 * High-fidelity Jetpack Compose [Canvas] voice waveform visualization for Sarah AI's voice synthesis.
 *
 * Uses smooth path animations and `updateTransition` across harmonic frequencies, wave squareness,
 * counter-phase ribbons, gradient fills, and glow halos to visually reflect the active
 * [PersonalityContextMode] and [VoicePersonalityProfile] alongside live microphone/TTS telemetry.
 */
@Composable
fun SarahVoiceWaveformCanvas(
    isListening: Boolean,
    isProcessing: Boolean,
    rmsDb: Float = 0f,
    phase: VoicePhase = VoicePhase.IDLE,
    externalSamples: List<Float> = emptyList(),
    contextMode: PersonalityContextMode = PersonalityContextMode.CASUAL_SARCASM,
    voiceProfile: VoicePersonalityProfile? = null,
    compact: Boolean = false,
    canvasHeight: Dp = if (compact) 36.dp else 66.dp,
    modifier: Modifier = Modifier
) {
    val barCount = if (compact) 24 else VoiceWaveformSampler.DEFAULT_BAR_COUNT
    var rollingSamples by remember(barCount) {
        mutableStateOf(List(barCount) { 0.08f })
    }

    LaunchedEffect(rmsDb, isListening, isProcessing, externalSamples) {
        if (externalSamples.isEmpty()) {
            val amp = when {
                isListening -> VoiceWaveformSampler.normalizeRmsDb(rmsDb).coerceAtLeast(0.16f)
                isProcessing -> 0.56f
                else -> 0.12f
            }
            rollingSamples = VoiceWaveformSampler.appendSample(rollingSamples, amp, barCount)
        }
    }

    val activeSamples = remember(externalSamples, rollingSamples, barCount) {
        if (externalSamples.isNotEmpty()) {
            if (externalSamples.size >= barCount) {
                externalSamples.takeLast(barCount)
            } else {
                List(barCount - externalSamples.size) { 0.08f } + externalSamples
            }
        } else {
            rollingSamples
        }
    }

    val targetSpec = remember(contextMode, voiceProfile, phase, isListening, isProcessing) {
        VoiceWaveformSampler.resolveContextWaveSpec(
            contextMode = contextMode,
            voiceProfile = voiceProfile,
            phase = phase,
            isListening = isListening,
            isProcessing = isProcessing
        )
    }

    // Smooth Compose transition morphing wave geometry & palette when Context Mode changes
    val waveTransition = updateTransition(
        targetState = targetSpec,
        label = "voice_context_wave_morph"
    )
    val morphFloatSpec = tween<Float>(durationMillis = 560, easing = FastOutSlowInEasing)
    val morphColorSpec = tween<Color>(durationMillis = 520, easing = FastOutSlowInEasing)

    val animPrimaryColor by waveTransition.animateColor(transitionSpec = { morphColorSpec }, label = "wave_c1") { it.primaryColor }
    val animSecondaryColor by waveTransition.animateColor(transitionSpec = { morphColorSpec }, label = "wave_c2") { it.secondaryColor }
    val animTertiaryColor by waveTransition.animateColor(transitionSpec = { morphColorSpec }, label = "wave_c3") { it.tertiaryColor }
    val animCycles by waveTransition.animateFloat(transitionSpec = { morphFloatSpec }, label = "wave_cycles") { it.cycles }
    val animH2 by waveTransition.animateFloat(transitionSpec = { morphFloatSpec }, label = "wave_h2") { it.harmonic2Amp }
    val animH3 by waveTransition.animateFloat(transitionSpec = { morphFloatSpec }, label = "wave_h3") { it.harmonic3Amp }
    val animSquareness by waveTransition.animateFloat(transitionSpec = { morphFloatSpec }, label = "wave_sq") { it.squareness }
    val animSpread by waveTransition.animateFloat(transitionSpec = { morphFloatSpec }, label = "wave_spread") { it.ribbonSpread }
    val animFillAlpha by waveTransition.animateFloat(transitionSpec = { morphFloatSpec }, label = "wave_fill") { it.fillAlpha }
    val animGlowDp by waveTransition.animateFloat(transitionSpec = { morphFloatSpec }, label = "wave_glow") { it.glowWidthDp }

    val infiniteTransition = rememberInfiniteTransition(label = "sarah_voice_wave_transition")
    val phaseRadians by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = targetSpec.cycleDurationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sarah_voice_wave_phase"
    )

    val statusText = when {
        isListening -> "LIVE AUDIO • ${String.format(Locale.US, "%.1f", rmsDb)} dB"
        isProcessing -> "SARAH-NEURAL SYNTHESIS"
        phase == VoicePhase.ERROR -> "AUDIO INPUT ERROR"
        else -> "VOICE WAVEFORM STANDBY"
    }

    val statusColor = when {
        phase == VoicePhase.ERROR -> CrimsonAlert
        isListening || isProcessing -> animPrimaryColor
        else -> animSecondaryColor
    }

    val activeEnergyEnvelope = remember(activeSamples, isListening, isProcessing) {
        val avg = activeSamples.average().toFloat().coerceIn(0.08f, 1.0f)
        when {
            isListening -> (0.45f + avg * 0.72f).coerceIn(0.45f, 1.0f)
            isProcessing -> 0.72f
            else -> 0.24f
        }
    }

    Surface(
        shape = RoundedCornerShape(if (compact) 10.dp else 14.dp),
        color = SlateSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isListening || isProcessing) animPrimaryColor.copy(alpha = 0.60f) else GraphiteBorder
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 5.dp else 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)
        ) {
            if (!compact) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Neural Audio Oscilloscope",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = statusColor
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedContent(
                        targetState = targetSpec.badgeLabel,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                        label = "voice_context_badge_anim"
                    ) { badge ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = animPrimaryColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, animPrimaryColor.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("voice_waveform_context_badge")
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = animPrimaryColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (voiceProfile != null) {
                        Text(
                            text = "${"%.2f".format(Locale.US, voiceProfile.pitch)}x pitch • ${"%.2f".format(Locale.US, voiceProfile.speechRate)}x",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = animSecondaryColor
                        )
                    }
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(canvasHeight)
                    .semantics {
                        contentDescription = "Real-time voice waveform (${targetSpec.badgeLabel}): $statusText"
                    }
                    .testTag("sarah_voice_waveform_canvas")
            ) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                val centerY = h / 2f
                val maxHalfHeight = (h * 0.44f).coerceAtLeast(4f)
                val gradientColors = if (isListening || isProcessing || phase == VoicePhase.ERROR) {
                    listOf(animPrimaryColor, animSecondaryColor, animTertiaryColor)
                } else {
                    listOf(
                        animPrimaryColor.copy(alpha = 0.70f),
                        animSecondaryColor.copy(alpha = 0.70f),
                        animTertiaryColor.copy(alpha = 0.70f)
                    )
                }
                val waveBrush = Brush.horizontalGradient(colors = gradientColors)

                // 1. Center baseline + calibrated Context Mode tick marks
                drawLine(
                    color = GraphiteBorder.copy(alpha = 0.72f),
                    start = Offset(0f, centerY),
                    end = Offset(w, centerY),
                    strokeWidth = 1.dp.toPx()
                )
                val ticks = targetSpec.gridDensity
                if (ticks > 0 && !compact) {
                    val tickHalf = 3.5.dp.toPx()
                    for (tIdx in 1 until ticks) {
                        val tx = w * (tIdx.toFloat() / ticks.toFloat())
                        drawLine(
                            color = animPrimaryColor.copy(alpha = 0.22f),
                            start = Offset(tx, centerY - tickHalf),
                            end = Offset(tx, centerY + tickHalf),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }

                // 2. Context-aware mirrored spectrum bars
                val count = activeSamples.size.coerceAtLeast(2)
                val stepX = w / count.toFloat()
                val barWidth = (stepX * 0.44f).coerceAtLeast(1.8.dp.toPx())
                val cornerPx = (barWidth / 2f) * (1f - animSquareness * 0.65f)

                for (i in 0 until count) {
                    val sample = activeSamples[i]
                    val fraction = VoiceWaveformSampler.computeBarHeightFraction(
                        sample = sample,
                        index = i,
                        totalBars = count,
                        phaseRadians = phaseRadians,
                        isListening = isListening,
                        isProcessing = isProcessing
                    )
                    val halfBarH = (fraction * maxHalfHeight * 0.85f).coerceAtLeast(1.8.dp.toPx())
                    val centerX = i * stepX + stepX / 2f

                    drawRoundRect(
                        brush = waveBrush,
                        topLeft = Offset(centerX - barWidth / 2f, centerY - halfBarH),
                        size = Size(barWidth, halfBarH * 2f),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        alpha = if (isListening || isProcessing) 0.34f else 0.18f
                    )
                }

                // 3. Evaluate continuous smooth harmonic synthesis paths
                val pathSamples = VoiceWaveformSampler.WAVE_PATH_SAMPLES
                val primaryPoints = ArrayList<Offset>(pathSamples + 1)
                val secondaryPoints = ArrayList<Offset>(pathSamples + 1)
                val mirrorBottomPoints = ArrayList<Offset>(pathSamples + 1)

                var peakPoint: Offset? = null
                var maxAbsDisplacement = -1f

                for (s in 0..pathSamples) {
                    val u = s.toFloat() / pathSamples.toFloat()
                    val x = u * w
                    val barIdx = (u * (count - 1)).toInt().coerceIn(0, count - 1)
                    val localEnvelope = if (isListening) {
                        (0.32f + activeSamples[barIdx] * 0.82f).coerceIn(0.32f, 1.15f)
                    } else {
                        activeEnergyEnvelope
                    }

                    val dispPrimary = VoiceWaveformSampler.evaluateContextWaveDisplacement(
                        u = u,
                        phaseRadians = phaseRadians,
                        amplitudeEnvelope = localEnvelope,
                        cycles = animCycles,
                        harmonic2Amp = animH2,
                        harmonic3Amp = animH3,
                        squareness = animSquareness,
                        ribbonDirection = 1f
                    )
                    val dispSecondary = VoiceWaveformSampler.evaluateContextWaveDisplacement(
                        u = u,
                        phaseRadians = phaseRadians * 0.82f + 1.1f,
                        amplitudeEnvelope = localEnvelope * (0.55f + animSpread * 0.55f),
                        cycles = (animCycles * 0.78f).coerceAtLeast(1.2f),
                        harmonic2Amp = animH2 * 0.75f,
                        harmonic3Amp = animH3 * 0.5f,
                        squareness = animSquareness * 0.7f,
                        ribbonDirection = -1f
                    )

                    val py = centerY - dispPrimary * maxHalfHeight
                    val sy = centerY - dispSecondary * maxHalfHeight
                    val my = centerY + abs(dispPrimary) * maxHalfHeight * 0.55f

                    val pt = Offset(x, py)
                    primaryPoints.add(pt)
                    secondaryPoints.add(Offset(x, sy))
                    mirrorBottomPoints.add(Offset(x, my))

                    if (abs(dispPrimary) > maxAbsDisplacement) {
                        maxAbsDisplacement = abs(dispPrimary)
                        peakPoint = pt
                    }
                }

                // 4. Translucent vertical gradient ribbon fill under the primary curve
                val ribbonPath = Path().apply {
                    moveTo(primaryPoints.first().x, centerY)
                    for (i in 0 until primaryPoints.size - 1) {
                        val p0 = primaryPoints[i]
                        val p1 = primaryPoints[i + 1]
                        val mid = Offset((p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f)
                        quadraticTo(p0.x, p0.y, mid.x, mid.y)
                    }
                    lineTo(primaryPoints.last().x, centerY)
                    for (i in mirrorBottomPoints.size - 1 downTo 1) {
                        val p0 = mirrorBottomPoints[i]
                        val p1 = mirrorBottomPoints[i - 1]
                        val mid = Offset((p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f)
                        quadraticTo(p0.x, p0.y, mid.x, mid.y)
                    }
                    close()
                }
                drawPath(
                    path = ribbonPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            animPrimaryColor.copy(alpha = animFillAlpha),
                            animSecondaryColor.copy(alpha = animFillAlpha * 0.35f),
                            Color.Transparent
                        )
                    )
                )

                // 5. Secondary harmonic ghost wave path
                val secondaryPath = buildSmoothBezierPath(secondaryPoints)
                drawPath(
                    path = secondaryPath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            animSecondaryColor.copy(alpha = 0.45f),
                            animTertiaryColor.copy(alpha = 0.50f),
                            animPrimaryColor.copy(alpha = 0.45f)
                        )
                    ),
                    style = Stroke(
                        width = if (compact) 1.2.dp.toPx() else 1.7.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // 6. Primary synthesis wave outer halo glow + crisp core stroke
                val primaryPath = buildSmoothBezierPath(primaryPoints)
                drawPath(
                    path = primaryPath,
                    brush = waveBrush,
                    style = Stroke(
                        width = if (compact) (animGlowDp * 0.55f).dp.toPx() else animGlowDp.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    ),
                    alpha = if (isListening || isProcessing) 0.24f else 0.12f
                )
                drawPath(
                    path = primaryPath,
                    brush = waveBrush,
                    style = Stroke(
                        width = if (compact) 1.8.dp.toPx() else 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    ),
                    alpha = if (isListening || isProcessing) 0.98f else 0.72f
                )

                // 7. Peak harmonic energy spark indicator
                if ((isListening || isProcessing) && peakPoint != null) {
                    drawCircle(
                        color = animPrimaryColor.copy(alpha = 0.32f),
                        radius = if (compact) 4.5.dp.toPx() else 6.5.dp.toPx(),
                        center = peakPoint
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.92f),
                        radius = if (compact) 1.8.dp.toPx() else 2.5.dp.toPx(),
                        center = peakPoint
                    )
                }
            }
        }
    }
}

private fun buildSmoothBezierPath(points: List<Offset>): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points.first().x, points.first().y)
    for (i in 0 until points.size - 1) {
        val p0 = points[i]
        val p1 = points[i + 1]
        val midX = (p0.x + p1.x) / 2f
        val midY = (p0.y + p1.y) / 2f
        quadraticTo(p0.x, p0.y, midX, midY)
    }
    lineTo(points.last().x, points.last().y)
}
