package com.example.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy

/**
 * Subtle tactile haptic feedback helpers for confirming Sarah's voice listening state.
 */
object SarahHaptics {

    /**
     * Gentle double-tick / confirm haptic emitted when Sarah starts actively listening.
     */
    fun confirmListeningStarted(view: View?, context: Context) {
        runCatching {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
            view?.performHapticFeedback(constant)
        }
        vibrateSubtle(context, isStart = true)
    }

    /**
     * Ultra-light single tick emitted when Sarah captures speech and transitions to processing.
     */
    fun confirmListeningCaptured(view: View?, context: Context) {
        runCatching {
            view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        vibrateSubtle(context, isStart = false)
    }

    @Suppress("DEPRECATION")
    private fun vibrateSubtle(context: Context, isStart: Boolean) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effectId = if (isStart) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK
                vibrator.vibrate(VibrationEffect.createPredefined(effectId))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val durationMs = if (isStart) 20L else 12L
                val amplitude = if (isStart) 64 else 40
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                vibrator.vibrate(if (isStart) 18L else 10L)
            }
        }
    }
}

/**
 * Ambient breathing perimeter glow drawn over the main interface while Sarah is actively listening
 * to a voice command. Non-blocking (does not consume pointer events) and responds to live RMS dB.
 */
@Composable
fun VoiceListeningEdgePulseOverlay(
    isListening: Boolean,
    rmsDb: Float = 0f,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isListening,
        enter = fadeIn(tween(240)),
        exit = fadeOut(tween(280)),
        modifier = modifier
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "voice_edge_pulse")
        val breath by infiniteTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "edge_breath"
        )
        val normalizedRms by animateFloatAsState(
            targetValue = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f),
            animationSpec = tween(140),
            label = "edge_rms"
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("voice_listening_pulse_overlay")
        ) {
            val intensity = (0.28f + breath * 0.32f + normalizedRms * 0.25f).coerceIn(0.2f, 0.85f)
            val strokePx = (3.5.dp.toPx() + normalizedRms * 3.dp.toPx())
            val borderBrush = Brush.linearGradient(
                colors = listOf(
                    CoralPrimary.copy(alpha = intensity),
                    CyanTertiary.copy(alpha = intensity * 0.85f),
                    EmeraldHealthy.copy(alpha = intensity * 0.70f),
                    CoralPrimary.copy(alpha = intensity)
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            drawRoundRect(
                brush = borderBrush,
                cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                style = Stroke(width = strokePx)
            )
        }
    }
}

/**
 * Compact, high-clarity pulsing pill banner displayed on the main interface whenever Sarah
 * is actively listening to a voice command.
 */
@Composable
fun VoiceListeningStatusBanner(
    isListening: Boolean,
    rmsDb: Float = 0f,
    partialTranscript: String = "",
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isListening,
        enter = fadeIn(tween(200)) + expandVertically(),
        exit = fadeOut(tween(180)) + shrinkVertically(),
        modifier = modifier
    ) {
        Surface(
            color = CarbonSurface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, CoralPrimary.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("voice_listening_status_banner")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ConcentricPulseDot(
                    rmsDb = rmsDb,
                    color = CoralPrimary,
                    size = 24.dp
                )
                Text(
                    text = if (partialTranscript.isNotBlank()) {
                        "Listening: \"$partialTranscript\""
                    } else {
                        "Sarah is listening…"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(label = "LIVE MIC", color = EmeraldHealthy)
            }
        }
    }
}

/**
 * Expanding concentric ripple rings around any child composable (e.g., the composer Mic button
 * or Sarah's header avatar) when Sarah is actively listening.
 */
@Composable
fun VoicePulseHalo(
    isListening: Boolean,
    rmsDb: Float = 0f,
    haloSize: Dp = 52.dp,
    pulseColor: Color = CoralPrimary,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voice_halo_pulse")
    val ringProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_progress"
    )
    val rmsBoost by animateFloatAsState(
        targetValue = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f),
        animationSpec = tween(120),
        label = "halo_rms_boost"
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        if (isListening) {
            Canvas(
                modifier = Modifier
                    .size(haloSize)
                    .testTag("voice_pulse_halo_canvas")
            ) {
                val maxRadius = size.minDimension / 2f
                val minRadius = maxRadius * 0.42f

                // Primary ripple wave
                val r1 = minRadius + (maxRadius - minRadius) * ringProgress
                val a1 = (1f - ringProgress) * (0.55f + rmsBoost * 0.30f)
                drawCircle(
                    color = pulseColor.copy(alpha = a1.coerceIn(0f, 0.85f)),
                    radius = r1,
                    style = Stroke(width = 2.2.dp.toPx())
                )

                // Secondary phase-offset ripple wave
                val p2 = (ringProgress + 0.5f) % 1f
                val r2 = minRadius + (maxRadius - minRadius) * p2
                val a2 = (1f - p2) * (0.40f + rmsBoost * 0.25f)
                drawCircle(
                    color = CyanTertiary.copy(alpha = a2.coerceIn(0f, 0.70f)),
                    radius = r2,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }
        content()
    }
}

@Composable
private fun ConcentricPulseDot(
    rmsDb: Float,
    color: Color,
    size: Dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_dot")
    val progress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dot_progress"
    )
    val rmsBoost = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)

    Canvas(modifier = Modifier.size(size)) {
        val maxR = this.size.minDimension / 2f
        val coreR = maxR * (0.36f + rmsBoost * 0.12f)
        val rippleR = coreR + (maxR - coreR) * progress
        val rippleAlpha = (1f - progress) * 0.65f
        drawCircle(
            color = color.copy(alpha = rippleAlpha),
            radius = rippleR
        )
        drawCircle(
            color = color,
            radius = coreR
        )
    }
}
