package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.controller.ControllerMappedAction
import com.example.controller.ControllerProfile
import com.example.controller.ControllerProfileCategory
import com.example.controller.DualShock4Button
import com.example.controller.DualShock4StateSnapshot
import com.example.controller.HapticProfilePreset
import com.example.ui.components.StatusPill
import com.example.ui.controller.RealTimeButtonMappingOverlay
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.SarahAtmosphere
import com.example.ui.theme.SarahAtmospherePresets
import java.util.Locale

/**
 * Minimalist Ultra-HD DualShock 4 Predictive Cursor & Device Control Hub inside Sarah AI.
 *
 * Designed for low cognitive load:
 * - Instant hardware link, battery telemetry & zero-lag prediction badge
 * - Live UHD Touchpad surface driving [QuantumPredictiveCursorEngine]
 * - Single-tap profile switcher, haptic presets, offline mode & cloud sync
 * - Sarah Device-Spec Auto-Tuner & toggleable Real-Time Button Mapping Overlay
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DualShock4ControlHubScreen(
    controllerState: DualShock4StateSnapshot,
    activeProfile: ControllerProfile,
    profiles: List<ControllerProfile>,
    atmosphere: SarahAtmosphere = SarahAtmospherePresets.WarmHearth,
    onSelectProfile: (String) -> Unit,
    onCreateProfile: (String, ControllerProfileCategory) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onUpdateSensitivity: (cursorSens: Float, touchpadSens: Float, deadzone: Float, horizonMs: Float) -> Unit,
    onSelectHapticPreset: (HapticProfilePreset) -> Unit,
    onRemapButton: (DualShock4Button, ControllerMappedAction) -> Unit,
    onTestButton: (DualShock4Button) -> Unit,
    onTouchpadDelta: (dx: Float, dy: Float) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onToggleCursor: (Boolean) -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onSyncProfilesCloud: () -> Unit,
    onAutoTuneWithSarah: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestBluetoothPermission: () -> Unit,
    onSpeakToSarah: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showArchitectureDetails by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Minimalist Hero Link & Battery Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = atmosphere.surface.copy(alpha = 0.88f),
                border = BorderStroke(
                    1.dp,
                    if (controllerState.lowBatteryAlert) AmberWarning.copy(alpha = 0.75f) else atmosphere.border.copy(alpha = 0.7f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ds4_status_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = (if (controllerState.connected) EmeraldHealthy else atmosphere.accentPrimary).copy(alpha = 0.16f),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.SportsEsports,
                                        contentDescription = "DualShock 4 Driver",
                                        tint = if (controllerState.connected) EmeraldHealthy else atmosphere.accentPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = controllerState.deviceName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = controllerState.connectionTransport,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        StatusPill(
                            label = if (controllerState.connected) "LINKED" else "STANDBY",
                            color = if (controllerState.connected) EmeraldHealthy else CyanTertiary
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            label = "BAT ${controllerState.controllerBatteryPct}%",
                            color = if (controllerState.lowBatteryAlert) CoralPrimary else EmeraldHealthy
                        )
                        StatusPill(
                            label = "-${"%.1f".format(Locale.US, controllerState.predictedLatencySavedMs)}ms LAG",
                            color = atmosphere.accentPrimary
                        )
                        StatusPill(
                            label = "${controllerState.effectivePollingHz}Hz" + if (controllerState.thermalGovernorActive) " ECO" else "",
                            color = if (controllerState.thermalGovernorActive) AmberWarning else CyanTertiary
                        )
                        StatusPill(
                            label = if (controllerState.isOfflineMode) "OFFLINE" else "CLOUD SYNC",
                            color = if (controllerState.isOfflineMode) AmberWarning else atmosphere.accentSecondary
                        )
                    }

                    if (controllerState.lowBatteryAlert) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CoralPrimary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, CoralPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BatteryAlert,
                                    contentDescription = "Low controller battery alert",
                                    tint = CoralPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "DS4 battery at ${controllerState.controllerBatteryPct}%. Power-saving governor enabled.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!controllerState.bluetoothPermissionGranted) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CyanTertiary.copy(alpha = 0.15f),
                                border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .minimumInteractiveComponentSize()
                                    .clickable { onRequestBluetoothPermission() }
                                    .testTag("ds4_grant_bt_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bluetooth,
                                        contentDescription = "Grant Bluetooth Access",
                                        tint = CyanTertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Pair / BT Telemetry",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanTertiary
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = (if (controllerState.accessibilityEnabled) EmeraldHealthy else atmosphere.accentPrimary).copy(alpha = 0.16f),
                            border = BorderStroke(
                                1.dp,
                                (if (controllerState.accessibilityEnabled) EmeraldHealthy else atmosphere.accentPrimary).copy(alpha = 0.48f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .minimumInteractiveComponentSize()
                                .clickable { onOpenAccessibilitySettings() }
                                .testTag("ds4_accessibility_cta")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccessibilityNew,
                                    contentDescription = "Enable Accessibility Cursor Driver",
                                    tint = if (controllerState.accessibilityEnabled) EmeraldHealthy else atmosphere.accentPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (controllerState.accessibilityEnabled) "System Cursor Active" else "Enable System Cursor",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (controllerState.accessibilityEnabled) EmeraldHealthy else atmosphere.accentPrimary
                                )
                            }
                        }
                    }
                }
            }

            // 2. UHD Predictive Touchpad & Quick Overlay Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = atmosphere.surface.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Predictive Touchpad Surface",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Drag to steer • Coherence ${(controllerState.quantumCoherence * 100).toInt()}% • ${controllerState.lastDispatchedAction}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Cursor",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Switch(
                                checked = controllerState.cursorEnabled,
                                onCheckedChange = onToggleCursor,
                                modifier = Modifier.testTag("ds4_cursor_switch")
                            )
                        }
                    }

                    // Live Interactive Touchpad Canvas
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = atmosphere.bgBase.copy(alpha = 0.72f),
                        border = BorderStroke(1.2.dp, atmosphere.accentPrimary.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    onTouchpadDelta(dragAmount.x * 2.2f, dragAmount.y * 2.2f)
                                }
                            }
                            .testTag("ds4_touchpad_surface")
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            val specs = controllerState.deviceSpecs
                            val normX = (controllerState.cursorX / specs.screenWidthPx.coerceAtLeast(1)).coerceIn(0.04f, 0.96f)
                            val normY = (controllerState.cursorY / specs.screenHeightPx.coerceAtLeast(1)).coerceIn(0.06f, 0.94f)
                            val predNormX = (controllerState.predictedX / specs.screenWidthPx.coerceAtLeast(1)).coerceIn(0.04f, 0.96f)
                            val predNormY = (controllerState.predictedY / specs.screenHeightPx.coerceAtLeast(1)).coerceIn(0.06f, 0.94f)

                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            atmosphere.accentPrimary.copy(alpha = 0.14f),
                                            Color.Transparent
                                        ),
                                        center = Offset(size.width * predNormX, size.height * predNormY),
                                        radius = size.minDimension * 0.65f
                                    )
                                )
                                val actualPt = Offset(size.width * normX, size.height * normY)
                                val predPt = Offset(size.width * predNormX, size.height * predNormY)
                                drawLine(
                                    color = atmosphere.accentSecondary.copy(alpha = 0.8f),
                                    start = actualPt,
                                    end = predPt,
                                    strokeWidth = 3f
                                )
                                drawCircle(
                                    color = atmosphere.accentPrimary.copy(alpha = 0.3f),
                                    radius = 22f,
                                    center = predPt
                                )
                                drawCircle(
                                    color = atmosphere.accentPrimary,
                                    radius = 12f,
                                    center = predPt,
                                    style = Stroke(width = 3.2f)
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 5f,
                                    center = predPt
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mouse,
                                    contentDescription = null,
                                    tint = atmosphere.accentPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "(${controllerState.predictedX.toInt()}, ${controllerState.predictedY.toInt()})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = atmosphere.surfaceElevated.copy(alpha = 0.9f),
                                    border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .minimumInteractiveComponentSize()
                                        .clickable { onTestButton(DualShock4Button.CROSS) }
                                        .testTag("ds4_touchpad_click_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.TouchApp,
                                            contentDescription = "Simulate Cursor Click",
                                            tint = atmosphere.accentPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(6.dp))
                                        Text("Click (✕)", style = MaterialTheme.typography.labelMedium)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = atmosphere.accentSecondary.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, atmosphere.accentSecondary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .minimumInteractiveComponentSize()
                                        .clickable { onToggleOverlay(!controllerState.overlayVisible) }
                                        .testTag("ds4_open_mapping_overlay_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Layers,
                                            contentDescription = "Open Real-Time Button Mapping Overlay",
                                            tint = atmosphere.accentSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(6.dp))
                                        Text("Map Overlay", style = MaterialTheme.typography.labelMedium, color = atmosphere.accentSecondary)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = atmosphere.accentPrimary.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .minimumInteractiveComponentSize()
                                        .clickable { onSpeakToSarah() }
                                        .testTag("ds4_talk_sarah_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = "Speak to Sarah via DS4 Mic",
                                            tint = atmosphere.accentPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(6.dp))
                                        Text("Sarah Mic", style = MaterialTheme.typography.labelMedium, color = atmosphere.accentPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Profiles, Haptics & Cloud / Offline Sync Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = atmosphere.surface.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Profiles & Haptics",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    val nextNum = profiles.size + 1
                                    onCreateProfile("Custom Profile $nextNum", ControllerProfileCategory.GAMING_PRECISION)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ds4_add_profile_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Create new DS4 profile",
                                    tint = atmosphere.accentPrimary
                                )
                            }
                            if (profiles.size > 1) {
                                IconButton(
                                    onClick = { onDeleteProfile(activeProfile.id) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("ds4_delete_profile_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete active custom profile",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        profiles.forEach { profile ->
                            val selected = profile.id == activeProfile.id
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) atmosphere.accentPrimary else atmosphere.surfaceElevated.copy(alpha = 0.72f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) atmosphere.accentPrimary else atmosphere.border.copy(alpha = 0.55f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .minimumInteractiveComponentSize()
                                    .clickable { onSelectProfile(profile.id) }
                                    .testTag("ds4_profile_chip_${profile.id}")
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) Color(0xFF120F0E) else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = profile.category.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Color(0xFF231917) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Haptic Preset Pills
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Vibration,
                            contentDescription = null,
                            tint = atmosphere.accentSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Haptic Profile",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HapticProfilePreset.entries.forEach { preset ->
                            val selected = activeProfile.hapticPreset == preset
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) atmosphere.accentSecondary.copy(alpha = 0.24f) else atmosphere.surfaceElevated.copy(alpha = 0.65f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) atmosphere.accentSecondary else atmosphere.border.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .minimumInteractiveComponentSize()
                                    .clickable { onSelectHapticPreset(preset) }
                                    .testTag("ds4_haptic_${preset.name.lowercase()}")
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) atmosphere.accentSecondary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }

                    // Offline Travel Mode + Cloud Sync Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (controllerState.isOfflineMode) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                                contentDescription = null,
                                tint = if (controllerState.isOfflineMode) AmberWarning else EmeraldHealthy,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Offline Travel Mode",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = controllerState.cloudSyncNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Switch(
                            checked = controllerState.isOfflineMode,
                            onCheckedChange = onToggleOfflineMode,
                            modifier = Modifier.testTag("ds4_offline_switch")
                        )
                    }

                    Button(
                        onClick = onSyncProfilesCloud,
                        enabled = !controllerState.isSyncingCloud,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = atmosphere.accentPrimary.copy(alpha = 0.16f),
                            contentColor = atmosphere.accentPrimary
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("ds4_cloud_sync_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = if (controllerState.isSyncingCloud) "Syncing Profiles…" else "Sync Profiles Across Devices",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // 4. Minimal Sensitivity & Prediction Calibration + Device Spec Auto-Tuner
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = atmosphere.surface.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Precision & Quantum Latency Calibration",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    CalibrationSliderRow(
                        label = "Touchpad & Stick Sensitivity",
                        valueLabel = "${"%.2f".format(Locale.US, activeProfile.cursorSensitivity)}x",
                        value = activeProfile.cursorSensitivity,
                        range = 0.4f..3.0f,
                        accent = atmosphere.accentPrimary,
                        onValueChange = { next ->
                            onUpdateSensitivity(next, next * 1.05f, activeProfile.deadzone, activeProfile.predictionHorizonMs)
                        }
                    )

                    CalibrationSliderRow(
                        label = "Quantum Predictive Lead",
                        valueLabel = "${activeProfile.predictionHorizonMs.toInt()} ms",
                        value = activeProfile.predictionHorizonMs,
                        range = 0f..28f,
                        accent = atmosphere.accentSecondary,
                        onValueChange = { next ->
                            onUpdateSensitivity(activeProfile.cursorSensitivity, activeProfile.touchpadSensitivity, activeProfile.deadzone, next)
                        }
                    )

                    CalibrationSliderRow(
                        label = "Analog Deadzone",
                        valueLabel = "${(activeProfile.deadzone * 100).toInt()}%",
                        value = activeProfile.deadzone,
                        range = 0.02f..0.28f,
                        accent = CyanTertiary,
                        onValueChange = { next ->
                            onUpdateSensitivity(activeProfile.cursorSensitivity, activeProfile.touchpadSensitivity, next, activeProfile.predictionHorizonMs)
                        }
                    )

                    // Sarah Device Spec Auto-Tuner
                    val specs = controllerState.deviceSpecs
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = atmosphere.surfaceElevated.copy(alpha = 0.76f),
                        border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Memory,
                                        contentDescription = null,
                                        tint = atmosphere.accentPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = specs.modelName,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                        Text(
                                            text = "${specs.totalRamMb / 1024}GB RAM • ${specs.cpuCores} Cores • ${specs.refreshRateHz}Hz • Thermal ${specs.thermalStatusLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = onAutoTuneWithSarah,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = atmosphere.accentSecondary,
                                    contentColor = Color(0xFF101413)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("ds4_auto_tune_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = "Auto-Tune Smoothness for Device",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            // 5. Collapsible Architecture & Data Flow Pipeline Card (kept folded for minimalist UI)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = atmosphere.surface.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { showArchitectureDetails = !showArchitectureDetails }
                    .testTag("ds4_architecture_toggle")
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = atmosphere.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Driver Architecture & Data Flow",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Icon(
                            imageVector = if (showArchitectureDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle architecture details",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(
                        visible = showArchitectureDetails,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "1. HID / Bluetooth Bridge → Captures 125–250Hz DS4 sticks, touchpad & battery state.",
                                "2. Quantum Predictive Engine → Kalman + Bloch phase weights extrapolate zero-lag cursor.",
                                "3. Thermal & CPU Governor → Caps polling on thermal/battery stress to stop throttling.",
                                "4. Accessibility Cursor Service → Dispatches system-wide taps, swipes & global actions.",
                                "5. Offline Room + Cloud Sync → Persists profiles locally & syncs securely to Firestore."
                            ).forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        // Real-Time Button Mapping Floating Overlay
        RealTimeButtonMappingOverlay(
            visible = controllerState.overlayVisible,
            profile = activeProfile,
            controllerState = controllerState,
            atmosphere = atmosphere,
            onRemapButton = onRemapButton,
            onTestButton = onTestButton,
            onSpeakToSarahFromController = onSpeakToSarah,
            onDismiss = { onToggleOverlay(false) },
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
private fun CalibrationSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent
            )
        )
    }
}
