package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat
import com.example.ai.AcousticBargeInMonitor
import com.example.ai.CameraVisionPipeline
import com.example.ai.CognitiveExpert
import com.example.ai.KnowledgeTriple
import com.example.ai.LexiconLearningSnapshot
import com.example.ai.LiveVisionState
import com.example.ai.MaxBlackSpeechSnapshot
import com.example.ai.MaxBlackVoiceSynthesizer
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.PersonalityDriverSnapshot
import com.example.ai.SarahChatMessage
import com.example.ai.SensorAffectSnapshot
import com.example.ai.SynapticFiringEvent
import com.example.ai.VoiceInflectionStyle
import com.example.ai.VoiceInteractionPipeline
import com.example.ai.VoiceInteractionState
import com.example.ai.VoicePersonalityProfile
import com.example.ai.VoicePhase
import com.example.ai.v2.ActionLogEntry
import com.example.ai.v2.BenchReport
import com.example.ai.v2.CognitiveClarityMode
import com.example.ai.v2.NetworkGateSnapshot
import com.example.ai.v2.PredictiveActionSuggestion
import com.example.ai.v2.ProsodyPlanParser
import com.example.ai.v2.SceneDirectorState
import com.example.ai.v2.SceneType
import com.example.ai.v2.ThermalGovernanceState
import com.example.ai.v2.ThermalSeverity
import com.example.ai.v2.UiEvent
import com.example.core.security.CloudMemoryLevel
import com.example.core.security.SarahSettingsState
import com.example.data.local.AuditLogEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.TerminalHistoryEntity
import com.example.integrations.SarahFileArtifact
import com.example.ui.GitHubBrowserState
import com.example.ui.StorageWorkspaceState
import com.example.ui.WebWorkspaceState
import com.example.ui.components.AmbientNeuralPulseEdgeOverlay
import com.example.ui.components.CameraVisionOverlayDialog
import com.example.ui.components.ChatSandboxedTerminalDrawer
import com.example.ui.components.ChatTerminalOutputBlock
import com.example.ui.components.NeuralPulseState
import com.example.ui.components.RichSarahMessageText
import com.example.ui.components.SandboxFileManagerDialog
import com.example.ui.components.SarahFileArtifactCard
import com.example.ui.components.SarahHaptics
import com.example.ui.components.SarahStageHost
import com.example.ui.components.SarahUhdAmbientBackdrop
import com.example.ui.components.SarahUhdLivingOrb
import com.example.ui.components.StatusPill
import com.example.ui.components.VoiceListeningEdgePulseOverlay
import com.example.ui.components.VoiceListeningStatusBanner
import com.example.ui.components.VoicePulseHalo
import com.example.ui.components.VoiceWaveformOverlay
import com.example.ui.components.WarmActionChip
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.SarahAtmosphere
import com.example.ui.theme.SarahAtmospherePresets
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SarahHubScreen(
    messages: List<SarahChatMessage>,
    isGenerating: Boolean,
    streamingText: String,
    activeTraces: List<String>,
    modelMetrics: ModelWorkspaceMetrics?,
    isOnline: Boolean,
    unreadNoticesCount: Int,
    settings: SarahSettingsState,
    onSendMessage: (String, Bitmap?, Boolean, ((String) -> Unit)?) -> Unit,
    onFeedback: (String, Boolean) -> Unit,
    onToggleVoiceAutoSpeak: (Boolean) -> Unit,
    onOpenNotices: () -> Unit,
    modifier: Modifier = Modifier,
    liveVisionState: LiveVisionState = LiveVisionState(),
    cameraVisionPipeline: CameraVisionPipeline? = null,
    voiceState: VoiceInteractionState = VoiceInteractionState(),
    voiceInteractionPipeline: VoiceInteractionPipeline? = null,
    sensorAffect: SensorAffectSnapshot = SensorAffectSnapshot(),
    lexiconSnapshot: LexiconLearningSnapshot = LexiconLearningSnapshot(),
    personalityState: PersonalityDriverSnapshot = PersonalityDriverSnapshot(),
    voicePersonalityProfile: VoicePersonalityProfile = VoicePersonalityProfile(),
    atmosphere: SarahAtmosphere = SarahAtmospherePresets.WarmHearth,
    isOwnerAdmin: Boolean = false,
    userDisplayName: String? = null,
    externalCameraTrigger: Int = 0,
    externalVoiceTrigger: Int = 0,
    externalVoiceStopTrigger: Int = 0,
    externalFilePickerTrigger: Int = 0,
    externalFileManagerTrigger: Int = 0,
    workspaceFiles: List<SarahFileArtifact> = emptyList(),
    onPromptTextChanged: (String) -> Unit = {},
    onOpenOwnerAdmin: () -> Unit = {},
    onShareMessage: (String) -> Unit = {},
    onReadPickedFile: (Uri, ((String) -> Unit)?) -> Unit = { _, _ -> },
    onShareFileArtifact: (SarahFileArtifact) -> Unit = {},
    onCopyFileArtifact: (SarahFileArtifact) -> Unit = {},
    onExportFileArtifact: (SarahFileArtifact, Uri) -> Unit = { _, _ -> },
    onReadFilePreview: (SarahFileArtifact) -> String = { it.previewText },
    onCreateSandboxFile: (String, String, String) -> Unit = { _, _, _ -> },
    onEditSandboxFile: (SarahFileArtifact, String) -> Unit = { _, _ -> },
    onDuplicateSandboxFile: (SarahFileArtifact) -> Unit = {},
    onRenameSandboxFile: (SarahFileArtifact, String) -> Unit = { _, _ -> },
    onDeleteSandboxFile: (SarahFileArtifact) -> Unit = {},
    onRefreshSandboxFiles: () -> Unit = {},
    controllerConnected: Boolean = false,
    onOpenControllerHub: () -> Unit = {},
    onOpenShortcuts: () -> Unit = {},
    headTrackingState: com.example.headtracking.HeadTrackingState = com.example.headtracking.HeadTrackingState(),
    showInAppHeadCursor: Boolean = false,
    onOpenHeadTracking: () -> Unit = {},
    onToggleHeadTrackingQuick: (Boolean) -> Unit = {},
    onCameraModalVisibilityChanged: (Boolean) -> Unit = {},
    userEmail: String? = null,
    stageState: SceneDirectorState = SceneDirectorState(),
    thermalState: ThermalGovernanceState = ThermalGovernanceState(),
    networkGateState: NetworkGateSnapshot = NetworkGateSnapshot(),
    v2ActionLog: List<ActionLogEntry> = emptyList(),
    benchReport: BenchReport? = null,
    isRunningBench: Boolean = false,
    onStageUiEvent: (UiEvent) -> Unit = {},
    onLaunchStageSkill: (SceneType) -> Unit = {},
    onSignOut: () -> Unit = {},
    onClearActionLog: () -> Unit = {},
    terminalHistory: List<TerminalHistoryEntity> = emptyList(),
    auditLogs: List<AuditLogEntity> = emptyList(),
    neuralLogEvents: List<SynapticFiringEvent> = emptyList(),
    isCloudSyncing: Boolean = false,
    cloudSyncSummary: String = "",
    memories: List<MemoryChunkEntity> = emptyList(),
    knowledgeTriples: List<KnowledgeTriple> = emptyList(),
    githubState: GitHubBrowserState = GitHubBrowserState(),
    webState: WebWorkspaceState = WebWorkspaceState(),
    storageState: StorageWorkspaceState = StorageWorkspaceState(),
    latencyHistoryMs: List<Float> = emptyList(),
    predictiveSuggestions: List<PredictiveActionSuggestion> = emptyList(),
    onPredictiveSuggestionClick: (PredictiveActionSuggestion) -> Unit = {},
    acousticBargeInMonitor: AcousticBargeInMonitor? = null,
    externalNoirConfirmTrigger: Int = 0,
    onToggleNoirMode: (Boolean) -> Unit = {},
    onConfirmNoirAdultAge: () -> Unit = {},
    onSetCloudMemoryLevel: (CloudMemoryLevel) -> Unit = {},
    isDeletingAccount: Boolean = false,
    onDeleteAccount: () -> Unit = {},
    neuralPulse: NeuralPulseState = NeuralPulseState()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var inputText by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showVoiceModal by remember { mutableStateOf(false) }
    var showCameraModal by remember { mutableStateOf(false) }
    var showSandboxTerminalDrawer by remember { mutableStateOf(false) }
    var showSandboxFileManager by remember { mutableStateOf(false) }
    var showEscapeHatchSheet by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var showNoirAgeConfirmDialog by remember { mutableStateOf(false) }
    var handsFreeVoiceEnabled by remember { mutableStateOf(true) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    var pendingExportArtifact by remember { mutableStateOf<SarahFileArtifact?>(null) }
    var backdropRippleOrigin by remember { mutableStateOf<Offset?>(null) }
    val backdropRippleProgress = remember { Animatable(1f) }

    LaunchedEffect(externalNoirConfirmTrigger) {
        if (externalNoirConfirmTrigger > 0) {
            showNoirAgeConfirmDialog = true
        }
    }

    LaunchedEffect(showCameraModal) {
        onCameraModalVisibilityChanged(showCameraModal)
    }

    DisposableEffect(Unit) {
        onDispose {
            onCameraModalVisibilityChanged(false)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, streamingText) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
        }
    }

    // Clear human-like Max Black voice synthesis with US-English female voice selection & utterance tracking
    val voiceSynthesizer = remember(context) { MaxBlackVoiceSynthesizer(context.applicationContext) }
    val speechSnapshot by voiceSynthesizer.snapshot.collectAsState()
    val fallbackBargeInFlow = remember { MutableStateFlow(com.example.ai.AcousticBargeInState()) }
    val bargeInState by (acousticBargeInMonitor?.state ?: fallbackBargeInFlow).collectAsState()
    LaunchedEffect(speechSnapshot.isSpeaking, handsFreeVoiceEnabled, acousticBargeInMonitor) {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (speechSnapshot.isSpeaking && handsFreeVoiceEnabled && hasMic && acousticBargeInMonitor != null) {
            acousticBargeInMonitor.startMonitoring(
                isSarahSpeakingProvider = { speechSnapshot.isSpeaking }
            ) {
                voiceSynthesizer.stop()
                if (showVoiceModal) {
                    voiceInteractionPipeline?.resumeHandsFreeListening()
                }
            }
        } else {
            acousticBargeInMonitor?.stopMonitoring()
        }
    }
    DisposableEffect(acousticBargeInMonitor) {
        onDispose {
            acousticBargeInMonitor?.stopMonitoring()
        }
    }
    DisposableEffect(voiceSynthesizer) {
        onDispose {
            voiceSynthesizer.shutdown()
        }
    }

    fun speakOut(
        raw: String,
        pitch: Float = voicePersonalityProfile.pitch,
        speechRate: Float = voicePersonalityProfile.speechRate,
        profile: VoicePersonalityProfile = voicePersonalityProfile,
        onCompleted: (() -> Unit)? = null
    ): Boolean {
        return voiceSynthesizer.speak(
            rawText = raw,
            pitch = pitch,
            speechRate = speechRate,
            profile = profile,
            ttsPitchBias = atmosphere.ttsPitchBias,
            ttsRateBias = atmosphere.ttsRateBias,
            onCompleted = onCompleted
        )
    }

    // Zero-permission Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                attachedBitmap = bmp
            }
        }
    }

    // Zero-permission SAF Universal File Picker (any file type: PDF, JSON, CSV, TXT, Code, Images, ZIP, Binaries)
    val anyFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onReadPickedFile(uri) { reply ->
                if (settings.voiceAutoSpeak) speakOut(reply)
            }
        }
    }

    // Zero-permission SAF Export Launcher
    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val artifact = pendingExportArtifact
        pendingExportArtifact = null
        if (uri != null && artifact != null) {
            onExportFileArtifact(artifact, uri)
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            handsFreeVoiceEnabled = true
            showVoiceModal = true
        } else {
            permissionNotice = "Microphone permission is needed for hands-free voice commands."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showCameraModal = true
        else permissionNotice = "Camera permission is needed for Camera Vision."
    }

    LaunchedEffect(externalCameraTrigger) {
        if (externalCameraTrigger > 0) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (granted) showCameraModal = true else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(externalFilePickerTrigger) {
        if (externalFilePickerTrigger > 0) {
            anyFilePickerLauncher.launch(arrayOf("*/*"))
        }
    }

    LaunchedEffect(externalFileManagerTrigger) {
        if (externalFileManagerTrigger > 0) {
            onRefreshSandboxFiles()
            showSandboxFileManager = true
        }
    }

    val view = LocalView.current
    val isActivelyListening = voiceState.isListening ||
        voiceState.phase == VoicePhase.READY ||
        voiceState.phase == VoicePhase.LISTENING

    LaunchedEffect(isActivelyListening) {
        if (isActivelyListening) {
            SarahHaptics.confirmListeningStarted(view, context)
        }
    }

    LaunchedEffect(voiceState.phase) {
        if (voiceState.phase == VoicePhase.PROCESSING) {
            SarahHaptics.confirmListeningCaptured(view, context)
        }
    }

    LaunchedEffect(externalVoiceTrigger) {
        if (externalVoiceTrigger > 0) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                SarahHaptics.confirmListeningStarted(view, context)
                handsFreeVoiceEnabled = true
                showVoiceModal = true
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    LaunchedEffect(externalVoiceStopTrigger) {
        if (externalVoiceStopTrigger > 0) {
            voiceInteractionPipeline?.cancelListening()
            showVoiceModal = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    backdropRippleOrigin = down.position
                    scope.launch {
                        backdropRippleProgress.snapTo(0f)
                        backdropRippleProgress.animateTo(1f, tween(durationMillis = 680, easing = FastOutSlowInEasing))
                    }
                }
            }
    ) {
        // Ultra-HD Dynamic Living Ambient Backdrop with interactive touch ripples & Neural Pulse
        SarahUhdAmbientBackdrop(
            atmosphere = atmosphere,
            isListening = isActivelyListening,
            isGenerating = isGenerating,
            voiceRmsDb = voiceState.rmsDb,
            rippleCenter = backdropRippleOrigin,
            rippleProgress = backdropRippleProgress.value,
            neuralPulse = neuralPulse,
            modifier = Modifier.fillMaxSize()
        )

        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal, clean top bar — zero telemetry clutter
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showEscapeHatchSheet = true }
                            .minimumInteractiveComponentSize()
                            .testTag("sarah_escape_hatch_trigger"),
                        contentAlignment = Alignment.Center
                    ) {
                        VoicePulseHalo(
                            isListening = isActivelyListening,
                            rmsDb = voiceState.rmsDb,
                            haloSize = 44.dp
                        ) {
                            SarahUhdLivingOrb(
                                atmosphere = atmosphere,
                                isListening = isActivelyListening,
                                isGenerating = isGenerating,
                                isBackgroundProcessing = neuralPulse.isActive,
                                voiceRmsDb = voiceState.rmsDb,
                                size = 38.dp,
                                interactive = false
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Sarah",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val moodTransition = com.example.ui.theme.LocalMoodTransitionState.current
                        val pillShape = moodTransition?.pillShape ?: RoundedCornerShape(12.dp)
                        Surface(
                            shape = pillShape,
                            color = atmosphere.accentPrimary.copy(alpha = 0.14f),
                            border = BorderStroke(
                                width = 1.dp,
                                color = atmosphere.accentPrimary.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .clip(pillShape)
                                .then(
                                    if (moodTransition != null) {
                                        Modifier.background(
                                            brush = moodTransition.surfaceGradientBrush(alpha = 0.24f),
                                            shape = pillShape
                                        )
                                    } else Modifier
                                )
                                .testTag("sarah_mood_tonality_pill")
                        ) {
                            AnimatedContent(
                                targetState = atmosphere.tonalityLabel,
                                transitionSpec = {
                                    (fadeIn(tween(240)) + slideInVertically { it / 3 }) togetherWith
                                        (fadeOut(tween(180)) + slideOutVertically { -it / 3 })
                                },
                                label = "mood_tonality_label"
                            ) { label ->
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = atmosphere.accentPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (networkGateState.localOnlyEnabled) {
                            StatusPill(label = "0B LOCAL", color = EmeraldHealthy)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (unreadNoticesCount > 0) {
                        IconButton(
                            onClick = onOpenNotices,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("learning_notices_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = "Unread notices",
                                tint = atmosphere.accentSecondary
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (stageState.isStageVisible) {
                                onStageUiEvent(UiEvent.CloseStage)
                            } else {
                                onStageUiEvent(UiEvent.OpenScene(SceneType.MEMORY_MAP, title = "Cognitive Workspace"))
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("stage_dock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = if (stageState.isStageVisible) "Hide Interactive Stage" else "Open Interactive Stage",
                            tint = if (stageState.isStageVisible) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { showEscapeHatchSheet = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sarah_escape_hatch_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Session controls & diagnostics",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            if (settings.voiceAutoSpeak) voiceSynthesizer.stop()
                            onToggleVoiceAutoSpeak(!settings.voiceAutoSpeak)
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (settings.voiceAutoSpeak) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                            contentDescription = "Toggle vocal replies",
                            tint = if (settings.voiceAutoSpeak) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isOwnerAdmin) {
                        IconButton(
                            onClick = onOpenOwnerAdmin,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("owner_admin_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = "Owner Admin Console",
                                tint = atmosphere.accentPrimary
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = permissionNotice != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                permissionNotice?.let { msg ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { permissionNotice = null }) { Text("Dismiss") }
                        }
                    }
                }
            }

            // Adaptive Interactive Workspace: Live Stage + Conversational Stream
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val useSplitStage = maxWidth >= 680.dp && stageState.isStageVisible && !stageState.isExpanded

                val stageElement: @Composable (Modifier) -> Unit = { stageMod ->
                    SarahStageHost(
                        stageState = stageState,
                        thermalState = thermalState,
                        networkGate = networkGateState,
                        settings = settings,
                        benchReport = benchReport,
                        isRunningBench = isRunningBench,
                        atmosphere = atmosphere,
                        onUiEvent = onStageUiEvent,
                        onLaunchSkillSurface = onLaunchStageSkill,
                        onShareText = onShareMessage,
                        terminalHistory = terminalHistory,
                        memories = memories,
                        knowledgeTriples = knowledgeTriples,
                        modelMetrics = modelMetrics,
                        githubState = githubState,
                        webState = webState,
                        storageState = storageState,
                        workspaceFiles = workspaceFiles,
                        liveVisionState = liveVisionState,
                        cameraVisionPipeline = cameraVisionPipeline,
                        latencyHistoryMs = latencyHistoryMs,
                        v2ActionLog = v2ActionLog,
                        auditLogs = auditLogs,
                        neuralLogEvents = neuralLogEvents,
                        isCloudSyncing = isCloudSyncing,
                        cloudSyncSummary = cloudSyncSummary,
                        onOpenFilePicker = { anyFilePickerLauncher.launch(arrayOf("*/*")) },
                        onShareFileArtifact = onShareFileArtifact,
                        onLaunchCameraOverlay = {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            if (granted) showCameraModal = true else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        voiceState = voiceState,
                        voiceInteractionPipeline = voiceInteractionPipeline,
                        onSubmitNaturalLanguage = { prompt, fromVoice ->
                            onSendMessage(prompt, null, fromVoice) { reply ->
                                if (settings.voiceAutoSpeak) speakOut(reply)
                            }
                        },
                        modifier = stageMod
                    )
                }

                val conversationElement: @Composable (Modifier) -> Unit = { streamMod ->
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = streamMod
                    ) {
                        if (messages.size <= 2 && !isGenerating) {
                            item(key = "welcoming_hero") {
                                val firstName = userDisplayName?.trim()?.substringBefore(" ")?.takeIf { it.isNotBlank() }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 14.dp)
                                        .testTag("sarah_welcome_hero"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    SarahUhdLivingOrb(
                                        atmosphere = atmosphere,
                                        isListening = isActivelyListening,
                                        isGenerating = isGenerating,
                                        isBackgroundProcessing = neuralPulse.isActive,
                                        voiceRmsDb = voiceState.rmsDb,
                                        size = 136.dp,
                                        interactive = true,
                                        onTapOrb = {
                                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                            if (granted) {
                                                SarahHaptics.confirmListeningStarted(view, context)
                                                showVoiceModal = true
                                            } else {
                                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        modifier = Modifier.testTag("sarah_uhd_living_orb")
                                    )
                                    Text(
                                        text = if (firstName != null) "Hey $firstName" else "Hi, I'm Sarah",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Say anything. Discover what I can do.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        items(messages, key = { it.id }) { msg ->
                            MinimalMessageBubble(
                                message = msg,
                                atmosphere = atmosphere,
                                onSpeak = {
                                    val msgProfile = if (msg.terminalBlock != null || msg.expert == CognitiveExpert.SYSTEM_TERMINAL) {
                                        voicePersonalityProfile.copy(
                                            inflection = VoiceInflectionStyle.FORMAL_PRECISION,
                                            pitch = msg.prosodyPitch,
                                            speechRate = msg.prosodySpeechRate,
                                            isTerminalFormal = true
                                        )
                                    } else {
                                        voicePersonalityProfile.copy(
                                            pitch = msg.prosodyPitch,
                                            speechRate = msg.prosodySpeechRate
                                        )
                                    }
                                    speakOut(msg.prosodySpokenText, msg.prosodyPitch, msg.prosodySpeechRate, msgProfile)
                                },
                                onShare = { onShareMessage(ProsodyPlanParser.stripMarkers(msg.text)) },
                                onRerunCommand = { cmd -> onSendMessage(cmd, null, false, null) },
                                onShareFile = onShareFileArtifact,
                                onCopyFile = onCopyFileArtifact,
                                onExportFile = { artifact ->
                                    pendingExportArtifact = artifact
                                    exportFileLauncher.launch(artifact.fileName)
                                },
                                onQuickEditFile = { artifact ->
                                    inputText = "Modify ${artifact.fileName}: "
                                    onPromptTextChanged(inputText)
                                },
                                onInspectCodeInStage = { lang, code ->
                                    onStageUiEvent(UiEvent.InspectCodeSnippet(lang, code))
                                },
                                modifier = Modifier.animateItem()
                            )
                        }

                        if (isGenerating) {
                            item(key = "streaming_bubble") {
                                Surface(
                                    shape = RoundedCornerShape(atmosphere.bubbleCornerDp.dp),
                                    color = atmosphere.surface.copy(alpha = 0.86f),
                                    border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.40f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            SarahUhdLivingOrb(
                                                atmosphere = atmosphere,
                                                isGenerating = true,
                                                size = 28.dp,
                                                interactive = false
                                            )
                                            Text(
                                                text = "Thinking…",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = atmosphere.accentPrimary
                                            )
                                        }
                                        if (streamingText.isNotBlank()) {
                                            Text(
                                                text = ProsodyPlanParser.stripMarkers(streamingText),
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (useSplitStage) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        stageElement(
                            Modifier
                                .weight(0.46f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 8.dp)
                        )
                        conversationElement(
                            Modifier
                                .weight(0.54f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        AnimatedVisibility(
                            visible = stageState.isStageVisible,
                            enter = slideInVertically(tween(240)) { -it / 2 } + fadeIn(tween(220)) + expandVertically(),
                            exit = slideOutVertically(tween(180)) { -it / 2 } + fadeOut(tween(180)) + shrinkVertically()
                        ) {
                            stageElement(
                                Modifier
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .then(
                                        if (stageState.isExpanded) {
                                            Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 520.dp)
                                                .verticalScroll(rememberScrollState())
                                        } else {
                                            Modifier.fillMaxWidth()
                                        }
                                    )
                            )
                        }
                        if (!stageState.isExpanded) {
                            conversationElement(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // Keep fresh conversation uncluttered: capabilities & skills emerge naturally as the user interacts with Sarah.

            // Collapsible Sandboxed Local Terminal Quick-Launch Drawer
            AnimatedVisibility(
                visible = showSandboxTerminalDrawer,
                enter = fadeIn(tween(180)) + expandVertically(),
                exit = fadeOut(tween(140)) + shrinkVertically()
            ) {
                ChatSandboxedTerminalDrawer(
                    onRunCommand = { cmd ->
                        showSandboxTerminalDrawer = false
                        onSendMessage(cmd, null, false) { reply ->
                            if (settings.voiceAutoSpeak) speakOut(reply)
                        }
                    },
                    onClose = { showSandboxTerminalDrawer = false }
                )
            }

            // Attached Visual Preview Strip
            attachedBitmap?.let { bmp ->
                Surface(
                    color = atmosphere.surfaceElevated.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(atmosphere.cardCornerDp.dp),
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Attached visual frame",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Text(
                            text = "Image attached",
                            style = MaterialTheme.typography.labelLarge,
                            color = atmosphere.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { attachedBitmap = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove image")
                        }
                    }
                }
            }

            // Predictive Cognitive Horizon Strip — genuine contextual next-step actions
            AnimatedVisibility(
                visible = predictiveSuggestions.isNotEmpty() && messages.size > 2 && !isGenerating && !stageState.isExpanded,
                enter = fadeIn(tween(200)) + expandVertically(),
                exit = fadeOut(tween(140)) + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("predictive_horizon_strip"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    predictiveSuggestions.forEach { suggestion ->
                        Surface(
                            onClick = { onPredictiveSuggestionClick(suggestion) },
                            shape = RoundedCornerShape(999.dp),
                            color = atmosphere.accentPrimary.copy(alpha = 0.13f),
                            border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.40f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("horizon_chip_${suggestion.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = atmosphere.accentPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = suggestion.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = suggestion.rationale,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanTertiary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Inline Acoustic Barge-In Bar — live spoken caption & 1-tap voice interrupt
            AnimatedVisibility(
                visible = speechSnapshot.isSpeaking && !showVoiceModal,
                enter = fadeIn(tween(180)) + expandVertically(),
                exit = fadeOut(tween(140)) + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = atmosphere.surfaceElevated.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.50f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("inline_voice_barge_in_bar")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = atmosphere.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = speechSnapshot.activeVoiceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = atmosphere.accentPrimary,
                                    maxLines = 1
                                )
                                if (speechSnapshot.currentUtterancePreview.isNotBlank()) {
                                    Text(
                                        text = speechSnapshot.currentUtterancePreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { voiceSynthesizer.stop() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("inline_voice_barge_in_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Stop speaking",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Interrupt")
                            }
                        }
                        LinearProgressIndicator(
                            progress = { speechSnapshot.progressFraction.coerceIn(0f, 1f) },
                            color = atmosphere.accentPrimary,
                            trackColor = atmosphere.border.copy(alpha = 0.35f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                }
            }

            // Live Voice Listening Confirmation Banner
            VoiceListeningStatusBanner(
                isListening = isActivelyListening,
                rmsDb = voiceState.rmsDb,
                partialTranscript = voiceState.partialTranscript
            )

            // Clean Floating Adaptive Composer
            val canSend = !isGenerating && (inputText.isNotBlank() || attachedBitmap != null)
            val sendBgColor by animateColorAsState(
                targetValue = if (canSend) atmosphere.accentPrimary else atmosphere.surfaceElevated,
                animationSpec = tween(240),
                label = "send_btn_bg"
            )
            val sendInteraction = remember { MutableInteractionSource() }
            val sendPressed by sendInteraction.collectIsPressedAsState()
            val sendScale by animateFloatAsState(
                targetValue = when {
                    sendPressed -> 0.90f
                    canSend -> 1.04f
                    else -> 1f
                },
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                label = "send_btn_scale"
            )

            val moodStroke = com.example.ui.theme.LocalMoodThemeState.current?.borderStrokeDp ?: 1.dp
            val composerTransition = com.example.ui.theme.LocalMoodTransitionState.current
            val composerShape = composerTransition?.containerShape ?: MaterialTheme.shapes.extraLarge
            val composerBorder = composerTransition?.borderGradientBrush(
                alpha = if (isActivelyListening) 0.85f else 0.52f
            )
            Surface(
                color = atmosphere.surface.copy(alpha = 0.88f),
                border = if (composerBorder != null) {
                    BorderStroke(width = moodStroke, brush = composerBorder)
                } else {
                    BorderStroke(
                        width = moodStroke,
                        color = if (isActivelyListening) atmosphere.accentPrimary.copy(alpha = 0.72f) else atmosphere.border.copy(alpha = 0.75f)
                    )
                },
                shape = composerShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { anyFilePickerLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("attach_any_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = "Read or attach any file",
                                tint = atmosphere.accentPrimary
                            )
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = {
                                inputText = it
                                onPromptTextChanged(it)
                            },
                            placeholder = {
                                Text(
                                    "Talk to Sarah…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            singleLine = false,
                            maxLines = 3,
                            shape = RoundedCornerShape(atmosphere.composerCornerDp.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ComposeColor.Transparent,
                                unfocusedBorderColor = ComposeColor.Transparent,
                                focusedContainerColor = ComposeColor.Transparent,
                                unfocusedContainerColor = ComposeColor.Transparent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_input_field")
                        )

                        VoicePulseHalo(
                            isListening = isActivelyListening,
                            rmsDb = voiceState.rmsDb,
                            haloSize = 48.dp
                        ) {
                            IconButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        SarahHaptics.confirmListeningStarted(view, context)
                                        showVoiceModal = true
                                    } else {
                                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("voice_mode_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Voice Mode",
                                    tint = if (isActivelyListening) EmeraldHealthy else atmosphere.accentSecondary
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = sendBgColor,
                            modifier = Modifier.graphicsLayer {
                                scaleX = sendScale
                                scaleY = sendScale
                            }
                        ) {
                            IconButton(
                                enabled = canSend,
                                interactionSource = sendInteraction,
                                onClick = {
                                    val prompt = inputText
                                    val bmp = attachedBitmap
                                    inputText = ""
                                    attachedBitmap = null
                                    onPromptTextChanged(prompt)
                                    onSendMessage(prompt, bmp, false) { reply ->
                                        if (settings.voiceAutoSpeak) speakOut(reply)
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("send_message_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send to Sarah",
                                    tint = if (canSend) ComposeColor(0xFF120F0E) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Whisper-quiet subtle tool strip (muted glass tints that awaken on interaction)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                if (granted) showCameraModal = true else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("camera_vision_button")
                        ) {
                            Icon(
                                Icons.Rounded.CameraAlt,
                                contentDescription = "Camera Vision",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("photo_picker_button")
                        ) {
                            Icon(
                                Icons.Rounded.PhotoLibrary,
                                contentDescription = "Pick Photo",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showSandboxTerminalDrawer = !showSandboxTerminalDrawer
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_sandbox_terminal_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = "Sandboxed Local Terminal",
                                tint = if (showSandboxTerminalDrawer) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRefreshSandboxFiles()
                                showSandboxFileManager = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_sandbox_file_manager_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = "Sandbox File Manager",
                                tint = if (showSandboxFileManager) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenControllerHub()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_controller_hub_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = "DualShock 4 Control Hub",
                                tint = if (controllerConnected) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenShortcuts()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_command_shortcuts_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = "Command Shortcuts",
                                tint = atmosphere.accentPrimary.copy(alpha = 0.88f),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenHeadTracking()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_head_tracking_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccessibilityNew,
                                contentDescription = "Head & Gaze Navigation",
                                tint = if (headTrackingState.config.enabled) EmeraldHealthy else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }

        // Subtle ambient cognitive Neural Pulse aura reacting to Sarah's live background activity
        AmbientNeuralPulseEdgeOverlay(
            neuralPulse = neuralPulse,
            atmosphere = atmosphere,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle ambient breathing pulse around the main interface while Sarah is listening
        VoiceListeningEdgePulseOverlay(
            isListening = isActivelyListening,
            rmsDb = voiceState.rmsDb,
            modifier = Modifier.fillMaxSize()
        )

        // Floating Real-Time Microphone Waveform Overlay over the interface when listening outside the modal
        VoiceWaveformOverlay(
            visible = !showVoiceModal && (isActivelyListening || voiceState.isProcessing),
            voiceState = voiceState,
            atmosphere = atmosphere,
            contextMode = voicePersonalityProfile.contextMode,
            voiceProfile = voicePersonalityProfile,
            overrideRmsDb = if (!voiceState.isListening && bargeInState.isMonitoring) bargeInState.liveMicRmsDb else null,
            isSpeaking = speechSnapshot.isSpeaking,
            embeddedInDialog = false,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp)
                .padding(bottom = 180.dp)
                .widthIn(max = 420.dp)
        )

        // Lightweight in-app Head Cursor + Dwell indicator when system accessibility overlay isn't active yet
        if (headTrackingState.config.enabled && showInAppHeadCursor) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("in_app_head_cursor_overlay")
            ) {
                val pt = Offset(
                    x = headTrackingState.normalizedCursorX.coerceIn(0.03f, 0.97f) * size.width,
                    y = headTrackingState.normalizedCursorY.coerceIn(0.03f, 0.97f) * size.height
                )
                drawCircle(
                    color = atmosphere.accentPrimary.copy(alpha = 0.24f),
                    radius = 22.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = CyanTertiary,
                    radius = 12.dp.toPx(),
                    center = pt,
                    style = Stroke(width = 2.dp.toPx())
                )
                if (headTrackingState.dwellProgress > 0.02f) {
                    val arcR = 19.dp.toPx()
                    drawArc(
                        color = EmeraldHealthy,
                        startAngle = -90f,
                        sweepAngle = 360f * headTrackingState.dwellProgress.coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = Offset(pt.x - arcR, pt.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                drawCircle(color = atmosphere.accentPrimary, radius = 4.dp.toPx(), center = pt)
            }
        }
    }

    if (showVoiceModal) {
        VoiceDialogueDialog(
            atmosphere = atmosphere,
            voiceState = voiceState,
            voicePersonalityProfile = voicePersonalityProfile,
            speechSnapshot = speechSnapshot,
            overrideRmsDb = if (!voiceState.isListening && bargeInState.isMonitoring) bargeInState.liveMicRmsDb else null,
            handsFreeEnabled = handsFreeVoiceEnabled,
            onToggleHandsFree = { enabled ->
                handsFreeVoiceEnabled = enabled
                voiceInteractionPipeline?.setHandsFreeMode(enabled)
            },
            voiceInteractionPipeline = voiceInteractionPipeline,
            isGenerating = isGenerating,
            streamingText = streamingText,
            onInterruptSpeech = {
                voiceSynthesizer.stop()
            },
            onDismiss = {
                voiceSynthesizer.stop()
                showVoiceModal = false
            },
            onTranscriptReady = { spoken ->
                onPromptTextChanged(spoken)
                onSendMessage(spoken, null, true) { reply ->
                    val shouldContinueHandsFree = showVoiceModal && handsFreeVoiceEnabled
                    val spoke = speakOut(reply) {
                        if (showVoiceModal && handsFreeVoiceEnabled) {
                            voiceInteractionPipeline?.resumeHandsFreeListening()
                        }
                    }
                    if (!spoke && shouldContinueHandsFree) {
                        voiceInteractionPipeline?.resumeHandsFreeListening()
                    }
                }
            }
        )
    }

    if (showCameraModal) {
        CameraVisionOverlayDialog(
            liveVisionState = liveVisionState,
            cameraVisionPipeline = cameraVisionPipeline,
            onDismiss = { showCameraModal = false },
            onImageCaptured = { bmp ->
                attachedBitmap = bmp
                showCameraModal = false
            },
            onAnalyzeWithSarah = { frameResult ->
                showCameraModal = false
                val summaryPrompt = "Analyze live camera scene: ${frameResult.vision.sceneClassification}. " +
                    "Visual descriptor: ${frameResult.visualDescriptorPrompt}"
                onSendMessage(summaryPrompt, null, false) { reply ->
                    if (settings.voiceAutoSpeak) speakOut(reply)
                }
            },
            headTrackingActive = headTrackingState.config.enabled,
            headTrackingCursorX = headTrackingState.normalizedCursorX,
            headTrackingCursorY = headTrackingState.normalizedCursorY,
            headTrackingDwellProgress = headTrackingState.dwellProgress,
            onToggleHeadTracking = onToggleHeadTrackingQuick
        )
    }

    if (showSandboxFileManager) {
        SandboxFileManagerDialog(
            files = workspaceFiles,
            atmosphere = atmosphere,
            onReadPreviewContent = onReadFilePreview,
            onImportDeviceFile = { anyFilePickerLauncher.launch(arrayOf("*/*")) },
            onCreateDocument = onCreateSandboxFile,
            onSaveEditedDocument = onEditSandboxFile,
            onDuplicateFile = onDuplicateSandboxFile,
            onRenameFile = onRenameSandboxFile,
            onCopyFileContent = onCopyFileArtifact,
            onExportFile = { artifact ->
                pendingExportArtifact = artifact
                exportFileLauncher.launch(artifact.fileName)
            },
            onShareFile = onShareFileArtifact,
            onDeleteFile = onDeleteSandboxFile,
            onDismiss = { showSandboxFileManager = false }
        )
    }

    if (showEscapeHatchSheet) {
        SarahEscapeHatchDialog(
            userDisplayName = userDisplayName,
            userEmail = userEmail,
            settings = settings,
            thermalState = thermalState,
            networkGate = networkGateState,
            actionLog = v2ActionLog,
            atmosphere = atmosphere,
            clarityMode = stageState.clarityMode,
            onToggleLocalOnly = { enabled -> onStageUiEvent(UiEvent.ToggleLocalOnly(enabled)) },
            onToggleNoirMode = { enabled ->
                if (enabled && !settings.adultModeVerified) {
                    showEscapeHatchSheet = false
                    showNoirAgeConfirmDialog = true
                } else {
                    onToggleNoirMode(enabled)
                }
            },
            onSetSassLevel = { level -> onStageUiEvent(UiEvent.SetSassLevel(level)) },
            onSelectClarityMode = { mode -> onStageUiEvent(UiEvent.SetClarityMode(mode)) },
            onOpenStageScene = { scene ->
                showEscapeHatchSheet = false
                onStageUiEvent(UiEvent.OpenScene(scene, title = scene.label))
            },
            onOpenShortcuts = {
                showEscapeHatchSheet = false
                onOpenShortcuts()
            },
            onOpenHeadTracking = {
                showEscapeHatchSheet = false
                onOpenHeadTracking()
            },
            onRunBenchmark = {
                showEscapeHatchSheet = false
                onStageUiEvent(UiEvent.OpenScene(SceneType.DIAGNOSTICS, title = "Hardware & Bench"))
                onStageUiEvent(UiEvent.RunBenchmark)
            },
            onClearActionLog = onClearActionLog,
            onSetCloudMemoryLevel = onSetCloudMemoryLevel,
            isDeletingAccount = isDeletingAccount,
            onRequestDeleteAccount = {
                showEscapeHatchSheet = false
                showDeleteAccountDialog = true
            },
            onSignOut = {
                showEscapeHatchSheet = false
                onSignOut()
            },
            onDismiss = { showEscapeHatchSheet = false }
        )
    }

    if (showDeleteAccountDialog) {
        SarahDeleteAccountConfirmDialog(
            atmosphere = atmosphere,
            isDeleting = isDeletingAccount,
            onConfirmDelete = {
                showDeleteAccountDialog = false
                onDeleteAccount()
            },
            onDismiss = { if (!isDeletingAccount) showDeleteAccountDialog = false }
        )
    }

    if (showNoirAgeConfirmDialog) {
        SarahNoirAgeConfirmDialog(
            atmosphere = atmosphere,
            onConfirm18Plus = {
                showNoirAgeConfirmDialog = false
                onConfirmNoirAdultAge()
            },
            onDismiss = { showNoirAgeConfirmDialog = false }
        )
    }
}

@Composable
private fun SarahDeleteAccountConfirmDialog(
    atmosphere: SarahAtmosphere,
    isDeleting: Boolean,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = atmosphere.surface.copy(alpha = 0.98f),
            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.70f)),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .testTag("delete_account_confirm_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "Delete Account & All Vault Data?",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = "You will be asked to re-authenticate with Google before anything is erased. " +
                        "Once verified, Sarah will permanently delete your Firebase Auth session, your cloud memories/skills/weights/profiles, " +
                        "and all local Room tables, DataStore settings, Keystore encryption keys, and local model directories. " +
                        "Note: immutable audit_logs are protected from client deletion by server security rules.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isDeleting,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("delete_account_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = onConfirmDelete,
                        enabled = !isDeleting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("delete_account_confirm_button")
                    ) {
                        if (isDeleting) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onError
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Delete Everything", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SarahNoirAgeConfirmDialog(
    atmosphere: SarahAtmosphere,
    onConfirm18Plus: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = ComposeColor(0xFF0A060B),
            border = BorderStroke(
                width = 1.4.dp,
                brush = Brush.linearGradient(
                    listOf(
                        ComposeColor(0xFFFF3D6E).copy(alpha = 0.85f),
                        atmosphere.accentTertiary.copy(alpha = 0.55f)
                    )
                )
            ),
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 440.dp)
                .testTag("sarah_noir_age_confirm_dialog")
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DarkMode,
                        contentDescription = null,
                        tint = ComposeColor(0xFFFF3D6E)
                    )
                    Text(
                        text = "Sarah-Noir • 18+",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = ComposeColor(0xFFFFE4EC)
                    )
                }
                Text(
                    text = "Entering Pitch-Black Obsidian lowers Sarah's voice into her husky velvet alto, transforms the theme into Noir Velvet, and unlocks unfiltered 18+ banter.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ComposeColor(0xFFD6C2CE)
                )
                Text(
                    text = "Please confirm you are 18 years or older before unlocking Sarah-Noir.",
                    style = MaterialTheme.typography.labelLarge,
                    color = ComposeColor(0xFFFF7A9E)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Stay Light")
                    }
                    Button(
                        onClick = onConfirm18Plus,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ComposeColor(0xFFFF3D6E),
                            contentColor = ComposeColor(0xFF0A060B)
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .minimumInteractiveComponentSize()
                            .testTag("noir_confirm_18_button")
                    ) {
                        Text("I am 18+ • Enter Noir", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SarahEscapeHatchDialog(
    userDisplayName: String?,
    userEmail: String?,
    settings: SarahSettingsState,
    thermalState: ThermalGovernanceState,
    networkGate: NetworkGateSnapshot,
    actionLog: List<ActionLogEntry>,
    atmosphere: SarahAtmosphere,
    clarityMode: CognitiveClarityMode = CognitiveClarityMode.MAX_DEADPAN,
    onToggleLocalOnly: (Boolean) -> Unit,
    onToggleNoirMode: (Boolean) -> Unit = {},
    onSetSassLevel: (Int) -> Unit,
    onSelectClarityMode: (CognitiveClarityMode) -> Unit = {},
    onOpenStageScene: (SceneType) -> Unit,
    onOpenShortcuts: () -> Unit = {},
    onOpenHeadTracking: () -> Unit = {},
    onRunBenchmark: () -> Unit,
    onClearActionLog: () -> Unit,
    onSetCloudMemoryLevel: (CloudMemoryLevel) -> Unit = {},
    isDeletingAccount: Boolean = false,
    onRequestDeleteAccount: () -> Unit = {},
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    var showHiddenStageTools by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = atmosphere.surface.copy(alpha = 0.97f),
            border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.50f)),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
                .testTag("sarah_escape_hatch_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName ?: "Sarah Session",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = userEmail ?: "Google Authenticated Vault",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close session controls")
                    }
                }

                HorizontalDivider(color = atmosphere.border.copy(alpha = 0.45f))

                // Local-Only NetworkGate Switch + Bytes Readout
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = atmosphere.surfaceElevated,
                    border = BorderStroke(1.dp, if (networkGate.localOnlyEnabled) EmeraldHealthy else atmosphere.border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = if (networkGate.localOnlyEnabled) EmeraldHealthy else AmberSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text("Local-Only Privacy", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                text = if (networkGate.localOnlyEnabled) {
                                    "0 bytes transmitted today • Blocked: ${networkGate.blockedRequestsCount}"
                                } else {
                                    "Hybrid active • Sent today: ${networkGate.totalBytesSentToday} B"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = networkGate.localOnlyEnabled,
                            onCheckedChange = onToggleLocalOnly,
                            modifier = Modifier.testTag("escape_hatch_local_only_switch")
                        )
                    }
                }

                // Cloud Memory Minimization Selector (default NONE)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Memories sent to cloud: ${settings.cloudMemoryLevel.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanTertiary
                    )
                    Text(
                        text = settings.cloudMemoryLevel.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CloudMemoryLevel.entries.forEach { level ->
                            val selected = level == settings.cloudMemoryLevel
                            Surface(
                                onClick = { onSetCloudMemoryLevel(level) },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) CyanTertiary.copy(alpha = 0.20f) else atmosphere.surfaceElevated,
                                border = BorderStroke(1.dp, if (selected) CyanTertiary else atmosphere.border),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("cloud_memory_level_${level.key}")
                            ) {
                                Text(
                                    text = level.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) CyanTertiary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                // Sarah-Noir 18+ Velvet Toggle
                val noirCrimson = ComposeColor(0xFFFF3D6E)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (settings.stealthDarkMode) ComposeColor(0xFF140812) else atmosphere.surfaceElevated,
                    border = BorderStroke(1.dp, if (settings.stealthDarkMode) noirCrimson.copy(alpha = 0.72f) else atmosphere.border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DarkMode,
                                    contentDescription = null,
                                    tint = if (settings.stealthDarkMode) noirCrimson else atmosphere.accentPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text("Sarah-Noir (18+)", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                text = if (settings.stealthDarkMode && settings.adultModeVerified) {
                                    "Pitch-Black Obsidian • Husky 18+ Velvet candor active"
                                } else {
                                    "Pitch-black theme & unfiltered 18+ husky cadence"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.stealthDarkMode && settings.adultModeVerified,
                            onCheckedChange = onToggleNoirMode,
                            modifier = Modifier.testTag("escape_hatch_noir_18_switch")
                        )
                    }
                }

                // Sass Level 0..3 Slider
                Column {
                    Text(
                        text = "Wit & Cadence: ${settings.sassLevel}/3 (${if (settings.sassLevel == 0) "Plain Warm" else "Max Deadpan"})",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = settings.sassLevel.toFloat(),
                        onValueChange = { onSetSassLevel(it.toInt()) },
                        valueRange = 0f..3f,
                        steps = 2,
                        modifier = Modifier.testTag("escape_hatch_sass_slider")
                    )
                }

                // Neuro-Adaptive & Cultural Clarity Modes
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Clarity Style: ${clarityMode.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = atmosphere.accentPrimary
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CognitiveClarityMode.entries.forEach { mode ->
                            val selected = mode == clarityMode
                            Surface(
                                onClick = { onSelectClarityMode(mode) },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) atmosphere.accentPrimary.copy(alpha = 0.20f) else atmosphere.surfaceElevated,
                                border = BorderStroke(1.dp, if (selected) atmosphere.accentPrimary else atmosphere.border),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("escape_hatch_clarity_${mode.id}")
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                // Progressive disclosure: hidden Stage workspaces & diagnostics stay tucked away until requested
                Surface(
                    onClick = { showHiddenStageTools = !showHiddenStageTools },
                    shape = RoundedCornerShape(14.dp),
                    color = atmosphere.surfaceElevated.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Peek Under the Hood",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = if (showHiddenStageTools) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle hidden Stage tools",
                            tint = atmosphere.accentPrimary
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showHiddenStageTools,
                    enter = fadeIn(tween(180)) + expandVertically(),
                    exit = fadeOut(tween(140)) + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatusPill(
                            label = "Governor: ${thermalState.compactSummary()}",
                            color = if (thermalState.severity >= ThermalSeverity.SEVERE) MaterialTheme.colorScheme.error else CyanTertiary
                        )
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf(
                                Triple(SceneType.TERMINAL, "Terminal", Icons.Rounded.Terminal),
                                Triple(SceneType.MEMORY_MAP, "Memory & KG", Icons.Rounded.Psychology),
                                Triple(SceneType.GITHUB, "GitHub", Icons.Rounded.Code),
                                Triple(SceneType.WEB_RESEARCH, "Web", Icons.Rounded.Language),
                                Triple(SceneType.FILES, "Files", Icons.Rounded.FolderOpen),
                                Triple(SceneType.TABLE_CHART, "Society", Icons.Rounded.AutoAwesome)
                            ).forEach { (scene, label, icon) ->
                                OutlinedButton(
                                    onClick = { onOpenStageScene(scene) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("escape_hatch_scene_${scene.id}")
                                ) {
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(label)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenShortcuts,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("escape_hatch_shortcuts_button")
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Shortcuts")
                            }
                            OutlinedButton(
                                onClick = onOpenHeadTracking,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("escape_hatch_head_tracking_button")
                            ) {
                                Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Head & Gaze")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onRunBenchmark,
                                colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("escape_hatch_diagnostics_button")
                            ) {
                                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Run Bench")
                            }
                            OutlinedButton(
                                onClick = { onOpenStageScene(SceneType.LEARNED) },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("escape_hatch_learned_button")
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Learned")
                            }
                        }
                    }
                }

                // Recent v2 Action Log
                if (actionLog.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Action Log (${actionLog.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanTertiary
                        )
                        TextButton(
                            onClick = onClearActionLog,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("escape_hatch_clear_log_button")
                        ) {
                            Text("Clear Log")
                        }
                    }
                    actionLog.take(4).forEach { entry ->
                        Text(
                            text = "[${entry.lane.badge}] ${entry.action} -> ${entry.outcome}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("escape_hatch_sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out of Google Session")
                }

                OutlinedButton(
                    onClick = onRequestDeleteAccount,
                    enabled = !isDeletingAccount,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("escape_hatch_delete_account_button")
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isDeletingAccount) "Deleting Account & Vault…" else "Delete my account and data")
                }
            }
        }
    }
}

@Composable
private fun MinimalMessageBubble(
    message: SarahChatMessage,
    atmosphere: SarahAtmosphere,
    onSpeak: () -> Unit,
    onShare: () -> Unit,
    onRerunCommand: (String) -> Unit,
    onShareFile: (SarahFileArtifact) -> Unit,
    onCopyFile: (SarahFileArtifact) -> Unit,
    onExportFile: (SarahFileArtifact) -> Unit,
    onQuickEditFile: (SarahFileArtifact) -> Unit,
    onInspectCodeInStage: (String, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val corner = atmosphere.bubbleCornerDp.dp
    val moodStroke = com.example.ui.theme.LocalMoodThemeState.current?.borderStrokeDp ?: 1.dp
    val moodTransition = com.example.ui.theme.LocalMoodTransitionState.current
    val containerColor = if (message.isUser) {
        atmosphere.accentPrimary.copy(alpha = 0.18f)
    } else {
        atmosphere.surface.copy(alpha = 0.84f)
    }
    val borderColor = if (message.isUser) {
        atmosphere.accentPrimary.copy(alpha = 0.45f)
    } else {
        atmosphere.border.copy(alpha = 0.65f)
    }
    val bubbleShape = moodTransition?.messageBubbleShape(message.isUser) ?: RoundedCornerShape(
        topStart = corner,
        topEnd = corner,
        bottomStart = if (message.isUser) corner else 6.dp,
        bottomEnd = if (message.isUser) 6.dp else corner
    )
    val bubbleBorder = if (moodTransition != null && message.isUser) {
        BorderStroke(moodStroke, moodTransition.borderGradientBrush(alpha = 0.60f))
    } else {
        BorderStroke(moodStroke, borderColor)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = bubbleShape,
            color = containerColor,
            border = bubbleBorder,
            modifier = Modifier
                .fillMaxWidth(if (message.isUser) 0.84f else 0.94f)
                .then(
                    if (moodTransition != null && message.isUser) {
                        Modifier.background(
                            brush = moodTransition.surfaceGradientBrush(alpha = 0.14f),
                            shape = bubbleShape
                        )
                    } else Modifier
                )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RichSarahMessageText(
                    rawText = ProsodyPlanParser.stripMarkers(message.text),
                    atmosphere = atmosphere,
                    onInspectCodeInStage = if (!message.isUser) onInspectCodeInStage else null
                )

                message.fileArtifact?.let { artifact ->
                    SarahFileArtifactCard(
                        artifact = artifact,
                        atmosphere = atmosphere,
                        onShare = { onShareFile(artifact) },
                        onCopy = { onCopyFile(artifact) },
                        onExport = { onExportFile(artifact) },
                        onQuickEdit = { onQuickEditFile(artifact) }
                    )
                }

                message.terminalBlock?.let { block ->
                    ChatTerminalOutputBlock(
                        block = block,
                        onRerunCommand = onRerunCommand
                    )
                }

                if (!message.isUser) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val provenanceSuffix = message.provenanceTag?.let { " • $it" }.orEmpty()
                        Text(
                            text = "${message.inferenceLane.badge} • ${message.latencyMs}ms$provenanceSuffix",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = CyanTertiary.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onShare,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("share_message_${message.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Share reply",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = onSpeak,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Speak reply",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceDialogueDialog(
    atmosphere: SarahAtmosphere,
    voiceState: VoiceInteractionState,
    voicePersonalityProfile: VoicePersonalityProfile = VoicePersonalityProfile(),
    speechSnapshot: MaxBlackSpeechSnapshot = MaxBlackSpeechSnapshot(),
    overrideRmsDb: Float? = null,
    handsFreeEnabled: Boolean = true,
    onToggleHandsFree: (Boolean) -> Unit = {},
    voiceInteractionPipeline: VoiceInteractionPipeline?,
    isGenerating: Boolean,
    streamingText: String,
    onInterruptSpeech: () -> Unit = {},
    onDismiss: () -> Unit,
    onTranscriptReady: (String) -> Unit
) {
    val context = LocalContext.current

    fun beginListeningCycle() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        onInterruptSpeech()
        voiceInteractionPipeline?.setHandsFreeMode(handsFreeEnabled)
        voiceInteractionPipeline?.startListening { utterance ->
            onTranscriptReady(utterance.transcript)
        }
    }

    LaunchedEffect(voiceInteractionPipeline) {
        voiceInteractionPipeline?.checkAvailability()
        beginListeningCycle()
    }

    DisposableEffect(voiceInteractionPipeline) {
        onDispose {
            voiceInteractionPipeline?.resetSession()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape((atmosphere.cardCornerDp + 6f).dp),
            color = atmosphere.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 480.dp)
                .testTag("voice_dialogue_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Sarah",
                            style = MaterialTheme.typography.titleMedium,
                            color = atmosphere.accentPrimary
                        )
                        Text(
                            text = speechSnapshot.activeVoiceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    StatusPill(
                        label = when {
                            speechSnapshot.isSpeaking -> "SPEAKING"
                            voiceState.phase == VoicePhase.READY || voiceState.phase == VoicePhase.LISTENING -> "LISTENING"
                            voiceState.phase == VoicePhase.PROCESSING || isGenerating -> "THINKING"
                            handsFreeEnabled -> "HANDS-FREE"
                            else -> voicePersonalityProfile.inflection.label.uppercase(Locale.US)
                        },
                        color = when {
                            voiceState.isListening -> EmeraldHealthy
                            speechSnapshot.isSpeaking -> atmosphere.accentPrimary
                            else -> atmosphere.accentSecondary
                        }
                    )
                }

                SarahUhdLivingOrb(
                    atmosphere = atmosphere,
                    isListening = voiceState.isListening,
                    isGenerating = voiceState.isProcessing || isGenerating || speechSnapshot.isSpeaking,
                    voiceRmsDb = voiceState.rmsDb,
                    size = 64.dp,
                    interactive = true,
                    onTapOrb = {
                        if (voiceState.isListening) {
                            voiceInteractionPipeline?.stopListening()
                        } else {
                            beginListeningCycle()
                        }
                    }
                )

                VoiceWaveformOverlay(
                    visible = true,
                    voiceState = voiceState,
                    atmosphere = atmosphere,
                    contextMode = voicePersonalityProfile.contextMode,
                    voiceProfile = voicePersonalityProfile,
                    overrideRmsDb = overrideRmsDb,
                    isSpeaking = speechSnapshot.isSpeaking,
                    embeddedInDialog = true,
                    canvasHeight = 44.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                val displayText = when {
                    speechSnapshot.isSpeaking && streamingText.isBlank() ->
                        "Speaking as Max Black… tap the orb to interrupt."
                    streamingText.isNotBlank() -> streamingText
                    voiceState.partialTranscript.isNotBlank() &&
                        (voiceState.isListening || voiceState.isProcessing) -> voiceState.partialTranscript
                    else -> voiceState.statusMessage
                }
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )

                if (!voiceState.privacyNotice.isNullOrBlank()) {
                    val noticeColor = if (voiceState.offlineSpeechPackMissing) AmberSecondary else EmeraldHealthy
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = noticeColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, noticeColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_modal_privacy_notice")
                    ) {
                        Text(
                            text = voiceState.privacyNotice,
                            style = MaterialTheme.typography.labelSmall,
                            color = noticeColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Surface(
                    onClick = { onToggleHandsFree(!handsFreeEnabled) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (handsFreeEnabled) EmeraldHealthy.copy(alpha = 0.16f) else atmosphere.surfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (handsFreeEnabled) EmeraldHealthy.copy(alpha = 0.55f) else atmosphere.border
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("voice_hands_free_toggle")
                ) {
                    Text(
                        text = if (handsFreeEnabled) "Hands-Free ON • Auto-listen" else "Hands-Free OFF • Tap to enable",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (handsFreeEnabled) EmeraldHealthy else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                val latestVoiceResult = voiceState.latestResult
                if (latestVoiceResult != null) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_neural_hud"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusPill(
                            label = "ROUTED ${voiceState.utterancesProcessed}",
                            color = atmosphere.accentPrimary
                        )
                        StatusPill(
                            label = "ASR ${(latestVoiceResult.recognitionConfidence * 100f).toInt()}%",
                            color = atmosphere.accentSecondary
                        )
                        StatusPill(
                            label = "Hebbian x${latestVoiceResult.hebbianStepsTotal}",
                            color = atmosphere.accentTertiary
                        )
                        if (latestVoiceResult.triplesLearned > 0) {
                            StatusPill(
                                label = "+${latestVoiceResult.triplesLearned} KG",
                                color = EmeraldHealthy
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            if (voiceState.isListening) {
                                voiceInteractionPipeline?.stopListening()
                            } else {
                                beginListeningCycle()
                            }
                        },
                        enabled = !voiceState.isProcessing && !isGenerating,
                        colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("voice_listen_button")
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                speechSnapshot.isSpeaking -> "Interrupt"
                                voiceState.isListening -> "Stop"
                                voiceState.isProcessing -> "Thinking…"
                                else -> "Speak"
                            }
                        )
                    }
                    TextButton(
                        onClick = {
                            onInterruptSpeech()
                            voiceInteractionPipeline?.cancelListening()
                            onDismiss()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("voice_close_button")
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}
