package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PeachGlow
import com.example.ui.theme.SlateSurface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Subtle warm atmospheric gradient background for modern, cohesive depth.
 */
fun Modifier.warmAmbientBackground(
    topGlowColor: Color = CoralPrimary,
    secondaryGlowColor: Color = AmberSecondary
): Modifier = this.drawBehind {
    drawRect(color = ObsidianBg)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                topGlowColor.copy(alpha = 0.13f),
                secondaryGlowColor.copy(alpha = 0.05f),
                Color.Transparent
            ),
            center = Offset(size.width * 0.85f, size.height * 0.08f),
            radius = size.maxDimension * 0.72f
        ),
        center = Offset(size.width * 0.85f, size.height * 0.08f),
        radius = size.maxDimension * 0.72f
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                secondaryGlowColor.copy(alpha = 0.08f),
                Color.Transparent
            ),
            center = Offset(size.width * 0.12f, size.height * 0.88f),
            radius = size.maxDimension * 0.55f
        ),
        center = Offset(size.width * 0.12f, size.height * 0.88f),
        radius = size.maxDimension * 0.55f
    )
}

/**
 * Tactile spring-animated interactive pill/button container with subtle scale bounce on press.
 */
@Composable
fun WarmActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    accentColor: Color = CoralPrimary,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "chip_scale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.22f) else SlateSurface.copy(alpha = 0.92f),
        animationSpec = tween(220),
        label = "chip_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.7f) else GraphiteBorder,
        animationSpec = tween(220),
        label = "chip_border"
    )

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            leadingIcon?.invoke()
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * Modern tactile card wrapper with smooth spring elevation/scale feedback.
 */
@Composable
fun WarmInteractiveCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = CarbonSurface,
    borderColor: Color = GraphiteBorder,
    shape: RoundedCornerShape = RoundedCornerShape(20.dp),
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "card_scale"
    )
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        content = content
    )
}

@Composable
fun SarahNeuralOrb(
    isActive: Boolean,
    voiceRmsDb: Float = 0f,
    size: Dp = 110.dp,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "sarah_orb")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 1500 else 3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.90f,
        targetValue = if (isActive) 1.10f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 700 else 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val smoothRms by animateFloatAsState(
        targetValue = if (isActive) (voiceRmsDb.coerceIn(0f, 12f) / 12f) * 0.22f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "rms_smooth"
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = (this.size.minDimension / 2f) * 0.68f
            val r = baseRadius * (pulse + smoothRms)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CoralPrimary.copy(alpha = if (isActive) 0.44f else 0.22f),
                        AmberSecondary.copy(alpha = if (isActive) 0.22f else 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = r * 1.48f
                ),
                center = center,
                radius = r * 1.48f
            )

            // Warm outer orbital halo
            drawCircle(
                color = AmberSecondary.copy(alpha = 0.42f),
                radius = r * 1.12f,
                center = center,
                style = Stroke(width = 2.5f)
            )

            // Smooth harmonic ribbon ring
            val wavePath = Path()
            val steps = 56
            for (i in 0..steps) {
                val angle = (i.toFloat() / steps) * (2f * PI.toFloat())
                val wobble = sin(angle * 4f + phase) * (if (isActive) 6.5f + smoothRms * 22f else 2.2f)
                val rad = r + wobble
                val px = center.x + cos(angle) * rad
                val py = center.y + sin(angle) * rad
                if (i == 0) wavePath.moveTo(px, py) else wavePath.lineTo(px, py)
            }
            wavePath.close()
            drawPath(
                path = wavePath,
                brush = Brush.sweepGradient(
                    colors = listOf(CoralPrimary, AmberSecondary, PeachGlow, CyanTertiary, CoralPrimary),
                    center = center
                ),
                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
            )

            // Inner glowing hearth core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFE5CC), AmberSecondary, CoralPrimary),
                    center = center,
                    radius = r * 0.44f
                ),
                radius = r * 0.44f,
                center = center
            )
        }
    }
}

@Composable
fun TelemetrySparklineCard(
    title: String,
    valueLabel: String,
    samples: List<Float>,
    accentColor: Color = CoralPrimary,
    modifier: Modifier = Modifier
) {
    val drawProgress = remember { Animatable(0f) }
    LaunchedEffect(samples.size) {
        drawProgress.snapTo(0.25f)
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, GraphiteBorder),
        tonalElevation = 2.dp,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusPill(
                    label = valueLabel,
                    color = accentColor
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
            ) {
                val data = if (samples.size >= 2) samples else listOf(14f, 18f, 13f, 11f)
                val maxV = (data.maxOrNull() ?: 1f).coerceAtLeast(1f)
                val minV = (data.minOrNull() ?: 0f)
                val span = (maxV - minV).coerceAtLeast(1f)
                val stepX = this.size.width / (data.size - 1).coerceAtLeast(1)

                val points = data.mapIndexed { idx, v ->
                    val x = idx * stepX * drawProgress.value
                    val norm = (v - minV) / span
                    val y = this.size.height - (norm * (this.size.height - 14f)) - 7f
                    Offset(x, y)
                }

                val linePath = Path()
                val fillPath = Path()
                points.forEachIndexed { idx, pt ->
                    if (idx == 0) {
                        linePath.moveTo(pt.x, pt.y)
                        fillPath.moveTo(pt.x, this.size.height)
                        fillPath.lineTo(pt.x, pt.y)
                    } else {
                        val prev = points[idx - 1]
                        val midX = (prev.x + pt.x) / 2f
                        linePath.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                        fillPath.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                    }
                    if (idx == points.lastIndex) {
                        fillPath.lineTo(pt.x, this.size.height)
                        fillPath.close()
                    }
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(accentColor.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
                drawPath(
                    path = linePath,
                    brush = Brush.horizontalGradient(listOf(AmberSecondary, accentColor)),
                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                )
                points.lastOrNull()?.let { endPt ->
                    drawCircle(
                        color = accentColor.copy(alpha = 0.28f),
                        radius = 10f,
                        center = endPt
                    )
                    drawCircle(
                        color = accentColor,
                        radius = 4.5f,
                        center = endPt
                    )
                }
            }
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    color: Color = EmeraldHealthy,
    modifier: Modifier = Modifier
) {
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(240),
        label = "pill_color"
    )
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = animatedColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, animatedColor.copy(alpha = 0.40f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = animatedColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
