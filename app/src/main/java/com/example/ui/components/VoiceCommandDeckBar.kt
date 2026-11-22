package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.PersonalityContextMode
import com.example.ai.VoiceCommandModuleState
import com.example.ai.VoicePersonalityProfile
import com.example.ai.VoicePhase
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SlateSurface

/**
 * Compact real-time Voice-to-Text Command Deck embedded in the Terminal Emulator,
 * displaying live audio RMS waveform bars, partial/final transcript, and Sarah-Neural v1 routing.
 */
@Composable
fun VoiceCommandDeckBar(
    state: VoiceCommandModuleState,
    onToggleAutoExecute: () -> Unit,
    onRunResolvedCommand: (String) -> Unit,
    contextMode: PersonalityContextMode = PersonalityContextMode.TECHNICAL_CODING,
    voiceProfile: VoicePersonalityProfile? = null,
    modifier: Modifier = Modifier
) {
    val accent = when {
        state.isListening -> CoralPrimary
        state.isProcessing -> AmberSecondary
        state.phase == VoicePhase.ERROR -> CrimsonAlert
        state.latestResolution != null -> EmeraldHealthy
        else -> CyanTertiary
    }

    val badgeLabel = when {
        state.isListening -> "LISTENING"
        state.isProcessing -> "NEURAL PARSE"
        state.phase == VoicePhase.ERROR -> "MIC ERROR"
        state.totalVoiceCommands > 0L -> "${state.totalVoiceCommands} PIPED"
        else -> "VOICE READY"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CarbonSurface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("voice_command_module_bar")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (state.isListening) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                        contentDescription = "Voice-to-text command module",
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Voice → Sarah-Neural v1",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatusPill(label = badgeLabel, color = accent)
                }

                Spacer(Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (state.autoExecute) EmeraldHealthy.copy(alpha = 0.16f) else SlateSurface,
                    border = BorderStroke(1.dp, if (state.autoExecute) EmeraldHealthy else GraphiteBorder),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onToggleAutoExecute)
                        .testTag("voice_cmd_auto_toggle")
                ) {
                    Text(
                        text = if (state.autoExecute) "AUTO-RUN ON" else "AUTO-RUN OFF",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (state.autoExecute) EmeraldHealthy else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Live Canvas waveform while listening or processing
            AnimatedVisibility(visible = (state.isListening || state.isProcessing) && state.rmsWaveform.isNotEmpty()) {
                SarahVoiceWaveformCanvas(
                    isListening = state.isListening,
                    isProcessing = state.isProcessing,
                    rmsDb = state.rmsDb,
                    phase = state.phase,
                    externalSamples = state.rmsWaveform,
                    contextMode = contextMode,
                    voiceProfile = voiceProfile,
                    compact = true,
                    canvasHeight = 32.dp,
                    modifier = Modifier.testTag("voice_cmd_waveform")
                )
            }

            // Live transcript / status line
            val displayLine = when {
                state.liveTranscript.isNotBlank() && state.isListening -> "\"${state.liveTranscript}\""
                state.latestResolution != null -> {
                    val res = state.latestResolution
                    "\"${res.rawTranscript}\" → ${res.resolvedCommand} (${res.expertLabel} ${(res.confidence * 100).toInt()}%)"
                }
                else -> state.statusMessage
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = displayLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = if (state.phase == VoicePhase.ERROR) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                val latest = state.latestResolution
                if (latest != null && !state.autoExecute) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = CyanTertiary.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, CyanTertiary),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onRunResolvedCommand(latest.resolvedCommand) }
                            .testTag("voice_cmd_manual_dispatch")
                    ) {
                        Text(
                            text = "Run",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = CyanTertiary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
