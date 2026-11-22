package com.example.ui.controller

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.controller.ControllerMappedAction
import com.example.controller.ControllerProfile
import com.example.controller.DualShock4Button
import com.example.controller.DualShock4StateSnapshot
import com.example.ui.theme.SarahAtmosphere

/**
 * Minimalist translucent HUD overlay for real-time DualShock 4 button remapping and quick actions.
 * Can be toggled live from the OPTIONS button on the DualShock 4 or from the DS4 Control Hub.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RealTimeButtonMappingOverlay(
    visible: Boolean,
    profile: ControllerProfile,
    controllerState: DualShock4StateSnapshot,
    atmosphere: SarahAtmosphere,
    onRemapButton: (DualShock4Button, ControllerMappedAction) -> Unit,
    onTestButton: (DualShock4Button) -> Unit,
    onSpeakToSarahFromController: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.94f),
        exit = fadeOut() + scaleOut(targetScale = 0.94f),
        modifier = modifier
    ) {
        var selectedButton by remember { mutableStateOf(DualShock4Button.CROSS) }
        val activeAction = profile.buttonMappings[selectedButton] ?: ControllerMappedAction.MOUSE_LEFT_CLICK

        val overlayButtons = remember {
            listOf(
                DualShock4Button.CROSS,
                DualShock4Button.CIRCLE,
                DualShock4Button.SQUARE,
                DualShock4Button.TRIANGLE,
                DualShock4Button.L1,
                DualShock4Button.R1,
                DualShock4Button.L2,
                DualShock4Button.R2,
                DualShock4Button.TOUCHPAD_CLICK,
                DualShock4Button.PS,
                DualShock4Button.OPTIONS,
                DualShock4Button.SHARE
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = atmosphere.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.2.dp, atmosphere.accentPrimary.copy(alpha = 0.55f)),
                tonalElevation = 10.dp,
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .testTag("ds4_realtime_mapping_overlay")
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = atmosphere.accentPrimary.copy(alpha = 0.16f),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = atmosphere.accentPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "Live Mapping HUD",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${profile.name} • ${controllerState.effectivePollingHz}Hz • ${controllerState.lastDispatchedAction}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ds4_overlay_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close Live Mapping Overlay",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // DualShock 4 Button Selector Grid
                    Text(
                        text = "1. Select Controller Input",
                        style = MaterialTheme.typography.labelMedium,
                        color = atmosphere.accentSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        overlayButtons.forEach { button ->
                            val isSelected = selectedButton == button
                            val isPressed = button in controllerState.activeButtons
                            val mapped = profile.buttonMappings[button]?.shortLabel ?: "Unset"
                            Surface(
                                onClick = { selectedButton = button },
                                shape = RoundedCornerShape(16.dp),
                                color = when {
                                    isPressed -> atmosphere.accentSecondary.copy(alpha = 0.30f)
                                    isSelected -> atmosphere.accentPrimary.copy(alpha = 0.20f)
                                    else -> atmosphere.surfaceElevated.copy(alpha = 0.72f)
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.4.dp else 1.dp,
                                    color = if (isSelected) atmosphere.accentPrimary else atmosphere.border.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ds4_map_btn_${button.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = button.shortLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = mapped,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Action Selector Grid
                    Text(
                        text = "2. Assign Action for ${selectedButton.displayName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = atmosphere.accentSecondary
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ControllerMappedAction.entries.forEach { action ->
                            val isCurrent = activeAction == action
                            Surface(
                                onClick = { onRemapButton(selectedButton, action) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isCurrent) atmosphere.accentPrimary else atmosphere.surfaceElevated.copy(alpha = 0.78f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isCurrent) atmosphere.accentPrimary else atmosphere.border.copy(alpha = 0.55f)
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ds4_assign_action_${action.name.lowercase()}")
                            ) {
                                Text(
                                    text = action.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isCurrent) Color(0xFF120F0E) else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }

                    // Quick Test & Sarah Voice Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = { onTestButton(selectedButton) },
                            shape = RoundedCornerShape(16.dp),
                            color = atmosphere.accentSecondary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, atmosphere.accentSecondary.copy(alpha = 0.48f)),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("ds4_overlay_test_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Vibration,
                                    contentDescription = null,
                                    tint = atmosphere.accentSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Test ${selectedButton.shortLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = atmosphere.accentSecondary
                                )
                            }
                        }

                        Surface(
                            onClick = onSpeakToSarahFromController,
                            shape = RoundedCornerShape(16.dp),
                            color = atmosphere.accentPrimary.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.50f)),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("ds4_overlay_sarah_mic_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Speak to Sarah via controller",
                                    tint = atmosphere.accentPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Sarah Voice",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = atmosphere.accentPrimary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mouse,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Cursor (${controllerState.predictedX.toInt()}, ${controllerState.predictedY.toInt()}) • Haptic: ${profile.hapticPreset.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
