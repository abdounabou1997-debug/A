package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.PersonalityContextMode
import com.example.ai.PersonalityDriverSnapshot
import com.example.ai.VoicePersonalityProfile
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NoirVioletPrimary
import com.example.ui.theme.SlateSurface

/**
 * Sarah-Neural Engine Settings component for toggling between conversational Context Modes
 * ('Academic Research', 'Technical Coding', 'Casual Sarcasm (Max Black)') and visualizing
 * the live [com.example.ai.PersonalityDriver] trait weights.
 */
@Composable
fun NeuralContextModeCard(
    personalityState: PersonalityDriverSnapshot,
    onSelectContextMode: (PersonalityContextMode) -> Unit,
    voicePersonalityProfile: VoicePersonalityProfile? = null,
    modifier: Modifier = Modifier
) {
    val activeMode = personalityState.activeContextMode
    val weights = personalityState.effectiveWeights

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, GraphiteBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("neural_context_mode_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Context mode settings",
                        tint = CoralPrimary
                    )
                    Column {
                        Text(
                            text = "Sarah-Neural Context Mode",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Modulates PersonalityDriver trait weighting",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    label = activeMode.shortLabel.uppercase(),
                    color = accentForMode(activeMode)
                )
            }

            // Selectable Context Mode Tiles
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PersonalityContextMode.entries.forEach { mode ->
                    val selected = mode == activeMode
                    val accent = accentForMode(mode)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) accent.copy(alpha = 0.14f) else SlateSurface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) accent else GraphiteBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectContextMode(mode) }
                            .testTag("context_mode_${mode.name}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = iconForMode(mode),
                                contentDescription = mode.displayName,
                                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.displayName,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Live PersonalityDriver Trait Weight Bars
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SlateSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("context_mode_trait_weights")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Active PersonalityDriver Weights",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TraitWeightBar(
                            label = "Sass",
                            value = weights.sass,
                            color = CoralPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TraitWeightBar(
                            label = "Sarcasm",
                            value = weights.sarcasm,
                            color = NoirVioletPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TraitWeightBar(
                            label = "Quick Wit",
                            value = weights.quickWit,
                            color = AmberSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        TraitWeightBar(
                            label = "Warm Loyalty",
                            value = weights.warmLoyalty,
                            color = EmeraldHealthy,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (voicePersonalityProfile != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice_personality_telemetry_card")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = "Voice personality engine",
                                    tint = accentForMode(activeMode),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Voice: ${voicePersonalityProfile.inflection.label}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "Pitch ${"%.2f".format(java.util.Locale.US, voicePersonalityProfile.pitch)}x • Speed ${"%.2f".format(java.util.Locale.US, voicePersonalityProfile.speechRate)}x",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = accentForMode(activeMode)
                            )
                        }
                        Text(
                            text = voicePersonalityProfile.inflection.cadenceHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SarahVoiceWaveformCanvas(
                            isListening = false,
                            isProcessing = true,
                            contextMode = activeMode,
                            voiceProfile = voicePersonalityProfile,
                            compact = true,
                            canvasHeight = 34.dp,
                            modifier = Modifier.testTag("context_mode_waveform_preview")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TraitWeightBar(
    label: String,
    value: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    val animated by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 260),
        label = "trait_weight_$label"
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = color
            )
        }
        LinearProgressIndicator(
            progress = { animated },
            color = color,
            trackColor = CarbonSurface,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )
    }
}

private fun iconForMode(mode: PersonalityContextMode): ImageVector = when (mode) {
    PersonalityContextMode.CASUAL_SARCASM -> Icons.Rounded.AutoAwesome
    PersonalityContextMode.TECHNICAL_CODING -> Icons.Rounded.Code
    PersonalityContextMode.ACADEMIC_RESEARCH -> Icons.AutoMirrored.Rounded.MenuBook
}

private fun accentForMode(mode: PersonalityContextMode): Color = when (mode) {
    PersonalityContextMode.CASUAL_SARCASM -> CoralPrimary
    PersonalityContextMode.TECHNICAL_CODING -> CyanTertiary
    PersonalityContextMode.ACADEMIC_RESEARCH -> EmeraldHealthy
}
