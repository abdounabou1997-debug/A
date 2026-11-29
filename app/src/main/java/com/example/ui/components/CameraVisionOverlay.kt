package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ai.CameraVisionPipeline
import com.example.ai.DetectedPhysicalObject
import com.example.ai.LiveVisionFrameResult
import com.example.ai.LiveVisionState
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NoirVioletPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Full-screen Material 3 dialog wrapper hosting [CameraVisionOverlay] with predictive back support.
 */
@Composable
fun CameraVisionOverlayDialog(
    liveVisionState: LiveVisionState,
    cameraVisionPipeline: CameraVisionPipeline?,
    onDismiss: () -> Unit,
    onImageCaptured: (Bitmap) -> Unit,
    onAnalyzeWithSarah: ((LiveVisionFrameResult) -> Unit)? = null,
    headTrackingActive: Boolean = false,
    headTrackingCursorX: Float = 0.5f,
    headTrackingCursorY: Float = 0.5f,
    headTrackingDwellProgress: Float = 0f,
    onToggleHeadTracking: ((Boolean) -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)
        Surface(
            color = ObsidianBg,
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, GraphiteBorder),
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .testTag("camera_vision_dialog")
        ) {
            CameraVisionOverlay(
                liveVisionState = liveVisionState,
                cameraVisionPipeline = cameraVisionPipeline,
                onClose = onDismiss,
                onImageCaptured = onImageCaptured,
                onAnalyzeWithSarah = onAnalyzeWithSarah,
                headTrackingActive = headTrackingActive,
                headTrackingCursorX = headTrackingCursorX,
                headTrackingCursorY = headTrackingCursorY,
                headTrackingDwellProgress = headTrackingDwellProgress,
                onToggleHeadTracking = onToggleHeadTracking,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Interactive CameraX viewfinder + live [CameraVisionPipeline] neural analysis overlay.
 *
 * Binds CameraX [Preview], [ImageCapture], and [androidx.camera.core.ImageAnalysis] to the active
 * lifecycle, renders a responsive warm neural reticle, and exposes real-time Sarah-Neural v1 frame
 * metrics, lens switching, pause/resume streaming, torch toggle, instant Hebbian reinforcement, and
 * frame capture.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CameraVisionOverlay(
    liveVisionState: LiveVisionState,
    cameraVisionPipeline: CameraVisionPipeline?,
    onClose: () -> Unit,
    onImageCaptured: (Bitmap) -> Unit,
    modifier: Modifier = Modifier,
    onAnalyzeWithSarah: ((LiveVisionFrameResult) -> Unit)? = null,
    onConsolidateScene: (() -> Unit)? = null,
    headTrackingActive: Boolean = false,
    headTrackingCursorX: Float = 0.5f,
    headTrackingCursorY: Float = 0.5f,
    headTrackingDwellProgress: Float = 0f,
    onToggleHeadTracking: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    var useFrontCamera by remember { mutableStateOf(headTrackingActive) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isAnalysisPaused by remember { mutableStateOf(liveVisionState.isPaused) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(liveVisionState.isPaused) {
        isAnalysisPaused = liveVisionState.isPaused
    }

    DisposableEffect(cameraVisionPipeline) {
        cameraVisionPipeline?.markSessionStarted()
        onDispose {
            runCatching {
                boundCamera?.cameraControl?.enableTorch(false)
                boundProvider?.unbindAll()
            }
            cameraVisionPipeline?.resetSession()
        }
    }

    // Rebind CameraX cleanly whenever the lens direction or lifecycle changes
    LaunchedEffect(previewView, useFrontCamera, lifecycleOwner, cameraVisionPipeline) {
        val view = previewView ?: return@LaunchedEffect
        val selector = if (useFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        runCatching {
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            cameraProviderFuture.addListener({
                runCatching {
                    val provider = cameraProviderFuture.get()
                    boundProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = view.surfaceProvider
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    imageCapture = capture
                    val analysis = cameraVisionPipeline?.createImageAnalysis(scope)

                    provider.unbindAll()
                    val camera = if (analysis != null) {
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            capture,
                            analysis
                        )
                    } else {
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            capture
                        )
                    }
                    boundCamera = camera
                    hasFlashUnit = camera.cameraInfo.hasFlashUnit()
                    if (!hasFlashUnit) {
                        torchEnabled = false
                    } else if (torchEnabled) {
                        camera.cameraControl.enableTorch(true)
                    }
                    cameraError = null
                }.onFailure { err ->
                    cameraError = "Camera unavailable: ${err.localizedMessage ?: "hardware error"}"
                }
            }, ContextCompat.getMainExecutor(context))
        }.onFailure { err ->
            cameraError = "Camera initialization unavailable: ${err.localizedMessage ?: "unsupported"}"
        }
    }

    // Sync torch control with bound camera
    LaunchedEffect(torchEnabled, boundCamera, hasFlashUnit) {
        if (hasFlashUnit) {
            runCatching {
                boundCamera?.cameraControl?.enableTorch(torchEnabled)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .testTag("camera_vision_overlay")
    ) {
        // Live CameraX PreviewView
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

        // Live Detected Object Bounding Boxes Overlay
        val detectedForBoxes = if (!isAnalysisPaused) {
            liveVisionState.latestResult?.detectedObjects.orEmpty()
        } else {
            emptyList()
        }
        if (detectedForBoxes.isNotEmpty()) {
            DetectedObjectBoxesOverlay(
                objects = detectedForBoxes,
                mirrorHorizontal = useFrontCamera,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("camera_object_boxes_overlay")
            )
        }

        // Responsive Neural Reticle & Atmospheric Framing Overlay
        NeuralViewfinderReticle(
            isStreaming = liveVisionState.isActive && !isAnalysisPaused,
            edgeDensity = liveVisionState.latestResult?.vision?.edgeDensity ?: 0f,
            hebbianPulsing = liveVisionState.latestResult?.hebbianUpdated == true,
            modifier = Modifier.fillMaxSize()
        )

        if (headTrackingActive) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("camera_head_cursor_reticle")
            ) {
                val pt = Offset(
                    x = headTrackingCursorX.coerceIn(0.03f, 0.97f) * size.width,
                    y = headTrackingCursorY.coerceIn(0.03f, 0.97f) * size.height
                )
                drawCircle(
                    color = EmeraldHealthy.copy(alpha = 0.25f),
                    radius = 24.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = CyanTertiary,
                    radius = 12.dp.toPx(),
                    center = pt,
                    style = Stroke(width = 2.5.dp.toPx())
                )
                if (headTrackingDwellProgress > 0.02f) {
                    val arcR = 20.dp.toPx()
                    drawArc(
                        color = EmeraldHealthy,
                        startAngle = -90f,
                        sweepAngle = 360f * headTrackingDwellProgress.coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = Offset(pt.x - arcR, pt.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                drawCircle(color = EmeraldHealthy, radius = 4.dp.toPx(), center = pt)
            }
        }

        // Subtle warm edge gradient vignettes for legible floating controls & HUD
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(ObsidianBg.copy(alpha = 0.85f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, ObsidianBg.copy(alpha = 0.92f))
                    )
                )
        )

        // Top Floating Header & Camera Controls
        Surface(
            color = CarbonSurface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, GraphiteBorder.copy(alpha = 0.85f)),
            tonalElevation = 4.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.camera_vision_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = CoralPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatusPill(
                        label = when {
                            isAnalysisPaused -> stringResource(R.string.camera_status_paused)
                            liveVisionState.isActive -> stringResource(
                                R.string.camera_status_live,
                                liveVisionState.framesProcessed
                            )
                            else -> stringResource(R.string.camera_status_ready)
                        },
                        color = when {
                            isAnalysisPaused -> AmberSecondary
                            liveVisionState.isActive -> EmeraldHealthy
                            else -> CyanTertiary
                        }
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            val nextPaused = !isAnalysisPaused
                            isAnalysisPaused = nextPaused
                            cameraVisionPipeline?.setPaused(nextPaused)
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("camera_toggle_analysis_button")
                    ) {
                        Icon(
                            imageVector = if (isAnalysisPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = stringResource(
                                if (isAnalysisPaused) R.string.camera_resume_analysis_desc
                                else R.string.camera_pause_analysis_desc
                            ),
                            tint = if (isAnalysisPaused) EmeraldHealthy else AmberSecondary
                        )
                    }

                    IconButton(
                        onClick = { useFrontCamera = !useFrontCamera },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("camera_flip_lens_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cameraswitch,
                            contentDescription = stringResource(R.string.camera_flip_lens_desc),
                            tint = CyanTertiary
                        )
                    }

                    if (hasFlashUnit) {
                        IconButton(
                            onClick = { torchEnabled = !torchEnabled },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("camera_toggle_torch_button")
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = stringResource(
                                    if (torchEnabled) R.string.camera_torch_on_desc
                                    else R.string.camera_torch_off_desc
                                ),
                                tint = if (torchEnabled) AmberSecondary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("camera_overlay_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.camera_close_desc),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Non-blocking error notice pill (e.g., camera unavailable on headless device)
        AnimatedVisibility(
            visible = cameraError != null,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 84.dp, start = 20.dp, end = 20.dp)
        ) {
            cameraError?.let { err ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SlateSurface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, CoralPrimary.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Bottom Telemetry HUD & Capture Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val latest = liveVisionState.latestResult
            Surface(
                color = CarbonSurface.copy(alpha = 0.90f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    1.dp,
                    if (isAnalysisPaused) AmberSecondary.copy(alpha = 0.45f)
                    else CyanTertiary.copy(alpha = 0.50f)
                ),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_vision_hud")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (latest != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = latest.vision.sceneClassification,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            StatusPill(
                                label = "${latest.inference.expert.label} ${(latest.inference.confidence * 100).toInt()}%",
                                color = CoralPrimary
                            )
                        }

                        Text(
                            text = "Sobel Edges ${(latest.vision.edgeDensity * 100).toInt()}% • " +
                                "Lum ${latest.vision.meanLuminance.toInt()} • " +
                                "Contrast ${latest.vision.rmsContrast.toInt()} • " +
                                "${"%.1f".format(Locale.US, latest.fps)} FPS (${latest.processingLatencyMs}ms)",
                            style = MaterialTheme.typography.bodySmall,
                            color = CyanTertiary
                        )

                        if (latest.detectedObjects.isNotEmpty() || latest.environmentCategory.isNotBlank()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.testTag("camera_detected_objects_hud")
                            ) {
                                StatusPill(
                                    label = latest.detectorModel,
                                    color = NoirVioletPrimary
                                )
                                if (latest.environmentCategory.isNotBlank()) {
                                    StatusPill(
                                        label = "ENV: ${latest.environmentCategory}",
                                        color = EmeraldHealthy
                                    )
                                }
                                latest.detectedObjects.take(3).forEach { obj ->
                                    StatusPill(
                                        label = "${obj.label} • ${obj.dominantColorName} ${(obj.confidence * 100).toInt()}%",
                                        color = AmberSecondary
                                    )
                                }
                                if (liveVisionState.totalKgTriplesIngested > 0L) {
                                    StatusPill(
                                        label = "+${liveVisionState.totalKgTriplesIngested} KG META",
                                        color = CoralPrimary
                                    )
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            latest.vision.dominantColors.take(3).forEach { cluster ->
                                val swatch = runCatching {
                                    Color(android.graphics.Color.parseColor(cluster.hex))
                                }.getOrDefault(CyanTertiary)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                    )
                                    Text(
                                        text = "${cluster.name} ${(cluster.ratio * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (liveVisionState.hebbianConsolidations > 0L) {
                                StatusPill(
                                    label = stringResource(
                                        R.string.camera_hebbian_count,
                                        liveVisionState.hebbianConsolidations
                                    ),
                                    color = EmeraldHealthy
                                )
                            }
                        }

                        // Interactive neural quick-actions on the active scene
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WarmActionChip(
                                label = stringResource(R.string.camera_consolidate_cta),
                                accentColor = EmeraldHealthy,
                                onClick = {
                                    onConsolidateScene?.invoke()
                                    if (cameraVisionPipeline != null) {
                                        scope.launch {
                                            cameraVisionPipeline.reinforceCurrentScene()
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Psychology,
                                        contentDescription = null,
                                        tint = EmeraldHealthy,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("camera_consolidate_scene_button")
                            )

                            if (onAnalyzeWithSarah != null) {
                                WarmActionChip(
                                    label = stringResource(R.string.camera_ask_sarah_cta),
                                    selected = true,
                                    accentColor = CoralPrimary,
                                    onClick = { onAnalyzeWithSarah(latest) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = CoralPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("camera_ask_sarah_button")
                                )
                            }
                        }
                    } else {
                        Text(
                            text = liveVisionState.lastError ?: stringResource(
                                if (isAnalysisPaused) R.string.camera_paused_hint
                                else R.string.camera_streaming_hint
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (onToggleHeadTracking != null) {
                        WarmActionChip(
                            label = if (headTrackingActive) {
                                "${stringResource(R.string.camera_head_cursor_cta)}: ON"
                            } else {
                                stringResource(R.string.camera_head_cursor_cta)
                            },
                            selected = headTrackingActive,
                            accentColor = EmeraldHealthy,
                            onClick = {
                                val next = !headTrackingActive
                                if (next) useFrontCamera = true
                                onToggleHeadTracking(next)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.AccessibilityNew,
                                    contentDescription = null,
                                    tint = EmeraldHealthy,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("camera_toggle_head_cursor_button")
                        )
                    }
                }
            }

            // Primary Capture Button with smooth tactile spring press
            val captureInteraction = remember { MutableInteractionSource() }
            val capturePressed by captureInteraction.collectIsPressedAsState()
            val captureScale by animateFloatAsState(
                targetValue = if (capturePressed) 0.96f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "capture_btn_scale"
            )

            Button(
                onClick = {
                    val cap = imageCapture ?: return@Button
                    cap.takePicture(
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val bmp = decodeAndRotateCapturedImage(image)
                                image.close()
                                if (bmp != null) {
                                    if (cameraVisionPipeline != null) {
                                        scope.launch {
                                            runCatching {
                                                cameraVisionPipeline.processFrameBitmap(
                                                    bitmap = bmp,
                                                    rotationDegrees = 0,
                                                    forceHebbian = true
                                                )
                                            }
                                        }
                                    }
                                    onImageCaptured(bmp)
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                cameraError = exception.localizedMessage
                            }
                        }
                    )
                },
                interactionSource = captureInteraction,
                colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .minimumInteractiveComponentSize()
                    .semantics(mergeDescendants = true) {}
                    .graphicsLayer {
                        scaleX = captureScale
                        scaleY = captureScale
                    }
                    .testTag("capture_camera_frame_button")
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.camera_capture_analyze_cta))
            }
        }
    }
}

@Composable
private fun DetectedObjectBoxesOverlay(
    objects: List<DetectedPhysicalObject>,
    mirrorHorizontal: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = listOf(CoralPrimary, CyanTertiary, AmberSecondary, EmeraldHealthy, NoirVioletPrimary)
    BoxWithConstraints(modifier = modifier) {
        val wDp = maxWidth
        val hDp = maxHeight
        objects.take(4).forEachIndexed { idx, obj ->
            val box = obj.boundingBoxNorm
            if (box.size >= 4) {
                val rawLeft = box[0].coerceIn(0f, 0.92f)
                val rawTop = box[1].coerceIn(0f, 0.92f)
                val rawRight = box[2].coerceIn(rawLeft + 0.06f, 1f)
                val rawBottom = box[3].coerceIn(rawTop + 0.06f, 1f)

                val leftFrac = if (mirrorHorizontal) (1f - rawRight).coerceIn(0f, 0.92f) else rawLeft
                val rightFrac = if (mirrorHorizontal) (1f - rawLeft).coerceIn(leftFrac + 0.06f, 1f) else rawRight

                val boxLeft = wDp * leftFrac
                val boxTop = hDp * rawTop
                val boxW = (wDp * (rightFrac - leftFrac)).coerceAtLeast(56.dp)
                val boxH = (hDp * (rawBottom - rawTop)).coerceAtLeast(40.dp)
                val accent = palette[idx % palette.size]

                Box(
                    modifier = Modifier
                        .offset(x = boxLeft, y = boxTop)
                        .size(width = boxW, height = boxH)
                ) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.85f)),
                        modifier = Modifier.fillMaxSize()
                    ) {}
                    Surface(
                        color = ObsidianBg.copy(alpha = 0.82f),
                        shape = RoundedCornerShape(topStart = 10.dp, bottomEnd = 10.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
                        modifier = Modifier.align(Alignment.TopStart)
                    ) {
                        Text(
                            text = "${obj.label} ${(obj.confidence * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NeuralViewfinderReticle(
    isStreaming: Boolean,
    edgeDensity: Float,
    hebbianPulsing: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "vision_reticle")
    val sweepFraction by transition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_sweep"
    )
    val reticleAlpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "reticle_alpha"
    )
    val smoothReticleScale by animateFloatAsState(
        targetValue = 1f + (edgeDensity.coerceIn(0f, 1f) * 0.18f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "reticle_scale"
    )
    val bracketColor by animateColorAsState(
        targetValue = when {
            !isStreaming -> AmberSecondary.copy(alpha = 0.65f)
            hebbianPulsing -> CoralPrimary
            else -> CyanTertiary
        },
        animationSpec = tween(300),
        label = "bracket_color"
    )

    Canvas(modifier = modifier) {
        val boxW = size.width * 0.68f
        val boxH = size.height * 0.40f
        val left = (size.width - boxW) / 2f
        val top = size.height * 0.20f
        val right = left + boxW
        val bottom = top + boxH
        val corner = 26.dp.toPx()

        // Warm corner framing brackets
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        val path = Path().apply {
            // Top-left
            moveTo(left, top + corner)
            lineTo(left, top)
            lineTo(left + corner, top)
            // Top-right
            moveTo(right - corner, top)
            lineTo(right, top)
            lineTo(right, top + corner)
            // Bottom-right
            moveTo(right, bottom - corner)
            lineTo(right, bottom)
            lineTo(right - corner, bottom)
            // Bottom-left
            moveTo(left + corner, bottom)
            lineTo(left, bottom)
            lineTo(left, bottom - corner)
        }
        drawPath(
            path = path,
            color = bracketColor.copy(alpha = if (isStreaming) reticleAlpha else 0.55f),
            style = stroke
        )

        // Center neural focus reticle
        val center = Offset(size.width / 2f, top + boxH / 2f)
        val ringRadius = (minOf(boxW, boxH) * 0.14f) * smoothReticleScale
        drawCircle(
            color = CoralPrimary.copy(alpha = if (isStreaming) 0.38f else 0.18f),
            radius = ringRadius,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(
            color = AmberSecondary.copy(alpha = if (isStreaming) 0.65f else 0.30f),
            radius = 4.dp.toPx(),
            center = center
        )

        // Active neural scan beam
        if (isStreaming) {
            val scanY = size.height * sweepFraction
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        CoralPrimary.copy(alpha = 0.55f),
                        AmberSecondary.copy(alpha = 0.85f),
                        CyanTertiary.copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    startX = left,
                    endX = right
                ),
                topLeft = Offset(left, scanY),
                size = Size(boxW, 2.5.dp.toPx())
            )
        }
    }
}

private fun decodeAndRotateCapturedImage(image: ImageProxy): Bitmap? {
    val rawBitmap = try {
        val buffer = image.planes.firstOrNull()?.buffer
        if (buffer != null) {
            buffer.rewind()
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: runCatching { image.toBitmap() }.getOrNull()
        } else {
            runCatching { image.toBitmap() }.getOrNull()
        }
    } catch (_: Throwable) {
        null
    } ?: return null

    val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360
    if (rotation == 0) return rawBitmap

    return try {
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        Bitmap.createBitmap(
            rawBitmap,
            0,
            0,
            rawBitmap.width,
            rawBitmap.height,
            matrix,
            true
        ).also { rotated ->
            if (rotated !== rawBitmap && !rawBitmap.isRecycled) {
                rawBitmap.recycle()
            }
        }
    } catch (_: Throwable) {
        rawBitmap
    }
}
