package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsAccessibility
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ai.CameraVisionPipeline
import com.example.controller.DualShock4StateSnapshot
import com.example.controller.SarahControllerAccessibilityService
import com.example.headtracking.HeadTrackingConfig
import com.example.headtracking.HeadTrackingState
import com.example.headtracking.HeadTrackingStatus
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SarahAtmosphere
import com.example.ui.theme.SarahAtmospherePresets
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeadTrackingScreen(
    headTrackingState: HeadTrackingState,
    controllerState: DualShock4StateSnapshot,
    cameraVisionPipeline: CameraVisionPipeline?,
    atmosphere: SarahAtmosphere = SarahAtmospherePresets.WarmHearth,
    onToggleEnabled: (Boolean) -> Unit,
    onStartCalibration: () -> Unit,
    onResetCalibration: () -> Unit,
    onResumeFromPause: () -> Unit,
    onUpdateConfig: (HeadTrackingConfig) -> Unit,
    onRefreshReadiness: (cameraGranted: Boolean, accessibilityActive: Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var testDwellHits by remember { mutableIntStateOf(0) }
    var testScrollHits by remember { mutableIntStateOf(0) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        onRefreshReadiness(granted, SarahControllerAccessibilityService.isServiceActive)
    }

    LaunchedEffect(hasCameraPermission, controllerState.accessibilityEnabled) {
        onRefreshReadiness(
            hasCameraPermission,
            controllerState.accessibilityEnabled || SarahControllerAccessibilityService.isServiceActive
        )
    }

    DisposableEffect(cameraVisionPipeline) {
        onDispose {
            runCatching { boundProvider?.unbindAll() }
            cameraVisionPipeline?.resetSession()
        }
    }

    // Bind Front CameraX Preview + high-rate Head-Pose ImageAnalysis while this workspace is active
    LaunchedEffect(previewView, hasCameraPermission, lifecycleOwner, cameraVisionPipeline) {
        val view = previewView ?: return@LaunchedEffect
        if (!hasCameraPermission || cameraVisionPipeline == null) return@LaunchedEffect
        runCatching {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    boundProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = view.surfaceProvider
                    }
                    val analysis = cameraVisionPipeline.createImageAnalysis(
                        scope = scope,
                        runFullVision = false
                    )
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
                        preview,
                        analysis
                    )
                    cameraError = null
                }.onFailure { err ->
                    cameraError = err.localizedMessage ?: "Front camera unavailable"
                }
            }, ContextCompat.getMainExecutor(context))
        }.onFailure { err ->
            cameraError = err.localizedMessage ?: "CameraX unavailable"
        }
    }

    val cfg = headTrackingState.config
    val isTracking = cfg.enabled
    val isCalibrating = headTrackingState.status == HeadTrackingStatus.CALIBRATING
    val isPaused = headTrackingState.status == HeadTrackingStatus.PAUSED
    val accessibilityReady = controllerState.accessibilityEnabled || SarahControllerAccessibilityService.isServiceActive

    val statusColor by animateColorAsState(
        targetValue = when (headTrackingState.status) {
            HeadTrackingStatus.ACTIVE -> EmeraldHealthy
            HeadTrackingStatus.CALIBRATING -> CyanTertiary
            HeadTrackingStatus.PAUSED, HeadTrackingStatus.NO_FACE -> AmberWarning
            HeadTrackingStatus.OFF -> atmosphere.accentSecondary
        },
        animationSpec = tween(250),
        label = "head_track_status_color"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Assistive Status & Control Card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = atmosphere.surface.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("head_tracking_hero_card")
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
                            color = statusColor.copy(alpha = 0.16f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.AccessibilityNew,
                                    contentDescription = stringResource(R.string.head_tracking_title),
                                    tint = statusColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.head_tracking_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = headTrackingState.lastActionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    StatusPill(
                        label = headTrackingState.status.label.uppercase(Locale.US),
                        color = statusColor
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        label = if (headTrackingState.faceDetected) "FACE LOCKED" else "NO FACE",
                        color = if (headTrackingState.faceDetected) EmeraldHealthy else AmberWarning
                    )
                    StatusPill(
                        label = "${"%.1f".format(Locale.US, headTrackingState.fps)} FPS",
                        color = CyanTertiary
                    )
                    StatusPill(
                        label = "YAW ${"%.1f".format(Locale.US, headTrackingState.smoothedYawDeg)}°",
                        color = atmosphere.accentPrimary
                    )
                    StatusPill(
                        label = "PITCH ${"%.1f".format(Locale.US, headTrackingState.smoothedPitchDeg)}°",
                        color = atmosphere.accentSecondary
                    )
                    StatusPill(
                        label = "CLICKS ${headTrackingState.triggersFired}",
                        color = EmeraldHealthy
                    )
                }

                // Large accessibility-friendly primary toggle & calibrate buttons (min 52dp height)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (!hasCameraPermission) {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            } else if (isPaused) {
                                onResumeFromPause()
                            } else {
                                onToggleEnabled(!isTracking)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isTracking && !isPaused) AmberWarning else atmosphere.accentPrimary,
                            contentColor = ObsidianBg
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("head_tracking_toggle_button")
                    ) {
                        Icon(
                            imageVector = when {
                                !hasCameraPermission -> Icons.Rounded.CameraAlt
                                isTracking && !isPaused -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                !hasCameraPermission -> stringResource(R.string.head_tracking_grant_camera_cta)
                                isPaused -> "Resume Control"
                                isTracking -> stringResource(R.string.head_tracking_stop_cta)
                                else -> stringResource(R.string.head_tracking_start_cta)
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (!hasCameraPermission) {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            } else {
                                onStartCalibration()
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("head_tracking_calibrate_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = null,
                            tint = CyanTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isCalibrating) "Calibrating…" else stringResource(R.string.head_tracking_calibrate_cta),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isCalibrating) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { headTrackingState.calibrationProgress.coerceIn(0f, 1f) },
                            color = CyanTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .testTag("head_tracking_calibration_progress")
                        )
                        Text(
                            text = "Keep head relaxed looking at the center (${headTrackingState.calibrationSamplesCollected}/8)",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanTertiary
                        )
                    }
                }
            }
        }

        // 2. Permissions & System-Wide Accessibility Checklist
        if (!hasCameraPermission || !accessibilityReady) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = AmberWarning.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("head_tracking_readiness_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = "Setup required",
                            tint = AmberWarning
                        )
                        Text(
                            text = "One-Time Hands-Free Permissions",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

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
                                imageVector = if (hasCameraPermission) Icons.Rounded.CheckCircle else Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = if (hasCameraPermission) EmeraldHealthy else AmberWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (hasCameraPermission) "Front Camera Active" else "Front Camera Needed for Head Pose",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (!hasCameraPermission) {
                            OutlinedButton(
                                onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("head_tracking_grant_camera_button")
                            ) {
                                Text("Allow")
                            }
                        }
                    }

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
                                imageVector = if (accessibilityReady) Icons.Rounded.CheckCircle else Icons.Rounded.SettingsAccessibility,
                                contentDescription = null,
                                tint = if (accessibilityReady) EmeraldHealthy else AmberWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (accessibilityReady) {
                                    "Accessibility System Overlay & Tap Driver Active"
                                } else {
                                    "Enable Sarah Accessibility to move cursor & click in ALL apps"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (!accessibilityReady) {
                            Button(
                                onClick = onOpenAccessibilitySettings,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberWarning,
                                    contentColor = ObsidianBg
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("head_tracking_enable_a11y_button")
                            ) {
                                Text("Enable", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        // 3. Live Front-Camera Viewfinder + Head Pose & Gaze Reticle Preview
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = atmosphere.surface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = CyanTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Live Front Camera & Gaze Reticle",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedButton(
                        onClick = onResetCalibration,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("head_tracking_reset_cal_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset Zero")
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianBg)
                        .testTag("head_tracking_preview_canvas")
                ) {
                    if (hasCameraPermission) {
                        AndroidView(
                            factory = { ctx ->
                                PreviewView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                    previewView = this
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    HeadPoseReticleOverlay(
                        headTrackingState = headTrackingState,
                        accentPrimary = atmosphere.accentPrimary,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (!hasCameraPermission) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = AmberWarning,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = cameraError ?: "Grant front camera permission to track head pose & eye blinks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (cameraError != null) {
                        Surface(
                            color = ObsidianBg.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = cameraError.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarning,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Eye Openness & Dwell Progress Telemetry Bars
                val pose = headTrackingState.latestPose
                val leftOpen = (pose?.leftEyeOpenProb ?: -1f).coerceIn(0f, 1f)
                val rightOpen = (pose?.rightEyeOpenProb ?: -1f).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Left Eye ${if ((pose?.leftEyeOpenProb ?: -1f) < 0f) "—" else "${(leftOpen * 100).toInt()}%"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(
                            progress = { if ((pose?.leftEyeOpenProb ?: -1f) < 0f) 0f else leftOpen },
                            color = CyanTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Right Eye ${if ((pose?.rightEyeOpenProb ?: -1f) < 0f) "—" else "${(rightOpen * 100).toInt()}%"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(
                            progress = { if ((pose?.rightEyeOpenProb ?: -1f) < 0f) 0f else rightOpen },
                            color = EmeraldHealthy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Dwell ${(headTrackingState.dwellProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = CoralPrimary
                        )
                        LinearProgressIndicator(
                            progress = { headTrackingState.dwellProgress.coerceIn(0f, 1f) },
                            color = CoralPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                }

                // Interactive Dwell Practice Targets (large 56dp hands-free hit zones)
                Text(
                    text = "Practice Targets (point cursor & dwell or blink)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { testDwellHits += 1 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldHealthy.copy(alpha = 0.22f),
                            contentColor = EmeraldHealthy
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("head_tracking_practice_tap_button")
                    ) {
                        Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tap Test ($testDwellHits)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { testScrollHits += 1 },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("head_tracking_practice_secondary_button")
                    ) {
                        Text("Action Test ($testScrollHits)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 4. Sensitivity & Timing Tuning
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = atmosphere.surface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Movement & Dwell Timing",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                HeadTrackSliderRow(
                    label = "Horizontal Speed",
                    valueText = "${"%.2f".format(Locale.US, cfg.sensitivityX)}x",
                    value = cfg.sensitivityX,
                    range = 0.5f..3.0f,
                    accent = atmosphere.accentPrimary,
                    tag = "head_track_sens_x_slider",
                    onValueChange = { v -> onUpdateConfig(cfg.copy(sensitivityX = v)) }
                )

                HeadTrackSliderRow(
                    label = "Vertical Speed",
                    valueText = "${"%.2f".format(Locale.US, cfg.sensitivityY)}x",
                    value = cfg.sensitivityY,
                    range = 0.5f..3.0f,
                    accent = atmosphere.accentSecondary,
                    tag = "head_track_sens_y_slider",
                    onValueChange = { v -> onUpdateConfig(cfg.copy(sensitivityY = v)) }
                )

                HeadTrackSliderRow(
                    label = "Dwell-to-Click Hold",
                    valueText = "${cfg.dwellTimeMs} ms",
                    value = cfg.dwellTimeMs.toFloat(),
                    range = 450f..2200f,
                    accent = CyanTertiary,
                    tag = "head_track_dwell_ms_slider",
                    onValueChange = { v -> onUpdateConfig(cfg.copy(dwellTimeMs = v.toLong())) }
                )

                HeadTrackSliderRow(
                    label = "Center Stability Deadzone",
                    valueText = "${"%.1f".format(Locale.US, cfg.deadzoneDeg)}°",
                    value = cfg.deadzoneDeg,
                    range = 0.5f..8.0f,
                    accent = EmeraldHealthy,
                    tag = "head_track_deadzone_slider",
                    onValueChange = { v -> onUpdateConfig(cfg.copy(deadzoneDeg = v)) }
                )
            }
        }

        // 5. Gesture Triggers & Accessibility Ergonomics
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = atmosphere.surface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Hands-Free Trigger Gestures",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                HeadTrackToggleRow(
                    title = "Dwell-to-Click",
                    subtitle = "Hold head cursor steady on any button to tap",
                    checked = cfg.dwellClickEnabled,
                    tag = "head_track_dwell_switch",
                    onCheckedChange = { onUpdateConfig(cfg.copy(dwellClickEnabled = it)) }
                )
                HorizontalDivider(color = atmosphere.border.copy(alpha = 0.35f))

                HeadTrackToggleRow(
                    title = "Intentional Blink-to-Click",
                    subtitle = "Close both eyes ~0.3s to tap immediately",
                    checked = cfg.blinkClickEnabled,
                    tag = "head_track_blink_switch",
                    onCheckedChange = { onUpdateConfig(cfg.copy(blinkClickEnabled = it)) }
                )
                HorizontalDivider(color = atmosphere.border.copy(alpha = 0.35f))

                HeadTrackToggleRow(
                    title = "Left Wink -> System Back",
                    subtitle = "Hold left eye wink ~0.3s to navigate back",
                    checked = cfg.winkBackEnabled,
                    tag = "head_track_wink_switch",
                    onCheckedChange = { onUpdateConfig(cfg.copy(winkBackEnabled = it)) }
                )
                HorizontalDivider(color = atmosphere.border.copy(alpha = 0.35f))

                HeadTrackToggleRow(
                    title = "Edge Pitch Auto-Scroll",
                    subtitle = "Look up/down at top or bottom edge to scroll pages",
                    checked = cfg.headTiltScrollEnabled,
                    tag = "head_track_scroll_switch",
                    onCheckedChange = { onUpdateConfig(cfg.copy(headTiltScrollEnabled = it)) }
                )
                HorizontalDivider(color = atmosphere.border.copy(alpha = 0.35f))

                HeadTrackToggleRow(
                    title = "Eyes-Closed Safety Pause",
                    subtitle = "Close both eyes for 1.4s to pause or resume cursor",
                    checked = cfg.eyesClosedPauseEnabled,
                    tag = "head_track_pause_switch",
                    onCheckedChange = { onUpdateConfig(cfg.copy(eyesClosedPauseEnabled = it)) }
                )
                HorizontalDivider(color = atmosphere.border.copy(alpha = 0.35f))

                HeadTrackToggleRow(
                    title = "Smile -> Sarah Voice Mic",
                    subtitle = "Big smile triggers hands-free Sarah voice listening",
                    checked = cfg.smileVoiceEnabled,
                    tag = "head_track_smile_switch",
                    onCheckedChange = { onUpdateConfig(cfg.copy(smileVoiceEnabled = it)) }
                )
                HorizontalDivider(color = atmosphere.border.copy(alpha = 0.35f))

                HeadTrackToggleRow(
                    title = "Invert Horizontal Axis",
                    subtitle = "Flip left/right head steering direction",
                    checked = cfg.invertX,
                    tag = "head_track_invert_x_switch",
                    onCheckedChange = { onUpdateConfig(cfg.copy(invertX = it)) }
                )
                HorizontalDivider(color = atmosphere.border.copy(alpha = 0.35f))

                HeadTrackToggleRow(
                    title = "Invert Vertical Axis",
                    subtitle = "Flip up/down head pitch direction",
                    checked = cfg.invertY,
                    tag = "head_track_invert_y_switch",
                    onCheckedChange = { onUpdateConfig(cfg.copy(invertY = it)) }
                )
            }
        }
    }
}

@Composable
private fun HeadPoseReticleOverlay(
    headTrackingState: HeadTrackingState,
    accentPrimary: Color,
    modifier: Modifier = Modifier
) {
    val cursorX by animateFloatAsState(
        targetValue = headTrackingState.normalizedCursorX.coerceIn(0.04f, 0.96f),
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "preview_cursor_x"
    )
    val cursorY by animateFloatAsState(
        targetValue = headTrackingState.normalizedCursorY.coerceIn(0.04f, 0.96f),
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "preview_cursor_y"
    )

    Canvas(modifier = modifier) {
        // Subtle vignette so reticle remains readable over camera feed
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.34f))
            )
        )

        // Neutral calibration crosshair
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        drawLine(
            color = Color.White.copy(alpha = 0.25f),
            start = Offset(center.x - 16.dp.toPx(), center.y),
            end = Offset(center.x + 16.dp.toPx(), center.y),
            strokeWidth = 1.5.dp.toPx()
        )
        drawLine(
            color = Color.White.copy(alpha = 0.25f),
            start = Offset(center.x, center.y - 16.dp.toPx()),
            end = Offset(center.x, center.y + 16.dp.toPx()),
            strokeWidth = 1.5.dp.toPx()
        )

        // Mirrored detected face bounding box
        val box = headTrackingState.latestPose?.faceBoundsNorm.orEmpty()
        if (box.size >= 4) {
            val left = (1f - box[2]).coerceIn(0f, 0.92f) * size.width
            val top = box[1].coerceIn(0f, 0.92f) * size.height
            val right = (1f - box[0]).coerceIn(0.08f, 1f) * size.width
            val bottom = box[3].coerceIn(0.08f, 1f) * size.height
            drawRoundRect(
                color = CyanTertiary.copy(alpha = 0.72f),
                topLeft = Offset(left, top),
                size = Size((right - left).coerceAtLeast(24f), (bottom - top).coerceAtLeast(24f)),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )
        }

        // Live head-steered reticle + dwell ring
        val px = size.width * cursorX
        val py = size.height * cursorY
        drawCircle(
            color = accentPrimary.copy(alpha = 0.25f),
            radius = 22.dp.toPx(),
            center = Offset(px, py)
        )
        drawCircle(
            color = CoralPrimary,
            radius = 12.dp.toPx(),
            center = Offset(px, py),
            style = Stroke(width = 2.5.dp.toPx())
        )
        if (headTrackingState.dwellProgress > 0.02f) {
            val r = 19.dp.toPx()
            drawArc(
                color = EmeraldHealthy,
                startAngle = -90f,
                sweepAngle = 360f * headTrackingState.dwellProgress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(px - r, py - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        drawCircle(
            color = Color.White,
            radius = 4.dp.toPx(),
            center = Offset(px, py)
        )
    }
}

@Composable
private fun HeadTrackSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    tag: String,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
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
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
        )
    }
}

@Composable
private fun HeadTrackToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(tag)
        )
    }
}
