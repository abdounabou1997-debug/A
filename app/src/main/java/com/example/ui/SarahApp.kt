package com.example.ui

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import com.example.IncomingLaunchRequest
import com.example.MainActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.MLPTrainingLoop
import com.example.ai.NeuralAnomalyKind
import com.example.ai.SarahCognitiveOrchestrator
import com.example.ai.SarahConversationalAction
import com.example.ai.SarahConversationalRouter
import com.example.ai.VoicePhase
import com.example.ai.WeightPruningService
import com.example.core.security.AdminAccessPolicy
import com.example.core.security.SarahPreferences
import com.example.data.cloud.SarahCloudRepository
import com.example.data.local.SarahDatabase
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.GoogleSignInHelper
import com.example.ui.components.NeuralAlertToastHost
import com.example.ui.components.StatusPill
import com.example.ui.components.computeNeuralPulseState
import com.example.ui.components.warmAmbientBackground
import com.example.ui.screens.AdminOpsScreen
import com.example.ui.screens.HeadTrackingScreen
import com.example.ui.screens.MemorySkillsScreen
import com.example.ui.screens.SarahHubScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.NoirPitchBlack
import com.example.ui.theme.SarahTheme
import com.example.worker.FirestoreBackupWorker
import com.example.worker.SarahEvolutionWorker
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

/**
 * On-demand skill surfaces summoned only by talking to Sarah (plus owner-only Admin Ops).
 */
enum class SarahSkillOverlay(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    MEMORY("memory_skills", "Memory & Growth", "Knowledge Graph, Skills & D3 Trends", Icons.Rounded.Psychology),
    WORKSPACE("workspace_hub", "Workspace", "GitHub, Web Research & Local Files", Icons.Rounded.Hub),
    TERMINAL("terminal_console", "Neural Terminal", "Interactive Console & Voice Commands", Icons.Rounded.Terminal),
    CONTROLLER("ds4_control", "DualShock 4", "Predictive Cursor, Mapping & Sync", Icons.Rounded.SportsEsports),
    HEAD_TRACKING("head_tracking", "Head & Gaze Control", "Hands-Free Camera Navigation", Icons.Rounded.AccessibilityNew),
    SHORTCUTS("command_shortcuts", "Command Shortcuts", "Voice-Triggered Multi-Step Chains", Icons.Rounded.Bolt),
    ADMIN_OPS("admin_ops", "Admin Console", "Owner Only • ${AdminAccessPolicy.OWNER_NAME}", Icons.Rounded.AdminPanelSettings)
}

@Composable
fun AppNavigation(
    launchRequest: IncomingLaunchRequest? = null,
    onConsumeLaunchRequest: () -> Unit = {}
) {
    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf<FirebaseUser?>(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    AnimatedContent(
        targetState = user?.uid,
        transitionSpec = {
            fadeIn(tween(260, easing = FastOutSlowInEasing)) togetherWith
                fadeOut(tween(180))
        },
        label = "auth_root_transition"
    ) { activeUid ->
        if (activeUid == null || user == null) {
            AuthScreen(
                onAuthSuccess = {
                    currentUser = auth.currentUser
                }
            )
        } else {
            key(activeUid) {
                MainSarahWorkspace(
                    currentUserId = activeUid,
                    userEmail = user.email,
                    userEmailVerified = user.isEmailVerified,
                    userDisplayName = user.displayName,
                    launchRequest = launchRequest,
                    onConsumeLaunchRequest = onConsumeLaunchRequest
                )
            }
        }
    }
}

@Composable
private fun MainSarahWorkspace(
    currentUserId: String,
    userEmail: String?,
    userEmailVerified: Boolean = false,
    userDisplayName: String? = null,
    launchRequest: IncomingLaunchRequest? = null,
    onConsumeLaunchRequest: () -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val isOwnerAdmin = remember(userEmail, userEmailVerified) {
        AdminAccessPolicy.isOwnerAdmin(userEmail, userEmailVerified)
    }

    val viewModel: SarahViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val db = SarahDatabase.getInstance(appContext)
                val cloud = SarahCloudRepository(appContext)
                val prefs = SarahPreferences(appContext)
                val orchestrator = SarahCognitiveOrchestrator(
                    context = appContext,
                    db = db,
                    cloud = cloud,
                    prefs = prefs
                )
                SarahViewModel(
                    currentUserId = currentUserId,
                    orchestrator = orchestrator,
                    db = db,
                    cloud = cloud,
                    prefs = prefs,
                    readSystemRamMb = {
                        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                        val info = ActivityManager.MemoryInfo()
                        am?.getMemoryInfo(info)
                        (info.availMem / (1024L * 1024L)) to (info.totalMem / (1024L * 1024L))
                    }
                )
            }
        }
    )

    LaunchedEffect(currentUserId) {
        SarahEvolutionWorker.schedulePeriodic(appContext)
        WeightPruningService.schedulePeriodic(appContext)
        FirestoreBackupWorker.schedulePeriodic(appContext)
    }

    val modelMetrics by viewModel.modelMetrics.collectAsStateWithLifecycle()
    val knowledgeTriples by viewModel.knowledgeTriples.collectAsStateWithLifecycle()
    val ngramTransitions by viewModel.ngramTransitions.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()
    val activeTraces by viewModel.activeTraces.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val githubState by viewModel.githubState.collectAsStateWithLifecycle()
    val webState by viewModel.webState.collectAsStateWithLifecycle()
    val storageState by viewModel.storageState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val evolutions by viewModel.evolutions.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val incidents by viewModel.incidents.collectAsStateWithLifecycle()
    val learningNotices by viewModel.learningNotices.collectAsStateWithLifecycle()
    val terminalHistory by viewModel.terminalHistory.collectAsStateWithLifecycle()
    val weightMatrices by viewModel.weightMatrices.collectAsStateWithLifecycle()
    val activationState by viewModel.activationState.collectAsStateWithLifecycle()
    val hebbianNodes by viewModel.hebbianNodes.collectAsStateWithLifecycle()
    val architectureSnapshot by viewModel.architectureSnapshot.collectAsStateWithLifecycle()
    val mlpServiceStatus by viewModel.mlpServiceStatus.collectAsStateWithLifecycle()
    val pruningServiceStatus by viewModel.pruningServiceStatus.collectAsStateWithLifecycle()
    val liveVisionState by viewModel.liveVisionState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val voiceCommandState by viewModel.voiceCommandState.collectAsStateWithLifecycle()
    val shadowSarahState by viewModel.shadowSarahState.collectAsStateWithLifecycle()
    val sensorAffect by viewModel.sensorAffect.collectAsStateWithLifecycle()
    val lexiconSnapshot by viewModel.lexiconSnapshot.collectAsStateWithLifecycle()
    val personalityState by viewModel.personalityState.collectAsStateWithLifecycle()
    val voicePersonalityProfile by viewModel.voicePersonalityProfile.collectAsStateWithLifecycle()
    val githubMonitorState by viewModel.githubMonitorState.collectAsStateWithLifecycle()
    val controllerState by viewModel.controllerState.collectAsStateWithLifecycle()
    val activeControllerProfile by viewModel.activeControllerProfile.collectAsStateWithLifecycle()
    val controllerProfiles by viewModel.controllerProfiles.collectAsStateWithLifecycle()
    val commandShortcuts by viewModel.commandShortcuts.collectAsStateWithLifecycle()
    val shortcutExecutionState by viewModel.shortcutExecutionState.collectAsStateWithLifecycle()
    val headTrackingState by viewModel.headTrackingState.collectAsStateWithLifecycle()
    val kgBackupState by viewModel.kgBackupState.collectAsStateWithLifecycle()
    val syncSummary by viewModel.syncSummary.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val syncProgress by viewModel.syncProgress.collectAsStateWithLifecycle()
    val batteryPower by viewModel.batteryPowerState.collectAsStateWithLifecycle()
    val inferenceLatency by viewModel.inferenceLatency.collectAsStateWithLifecycle()
    val activeNeuralAlert by viewModel.activeNeuralAlert.collectAsStateWithLifecycle()
    val recentNeuralAlerts by viewModel.recentNeuralAlerts.collectAsStateWithLifecycle()
    val neuralLogEvents by viewModel.neuralLogEvents.collectAsStateWithLifecycle()
    val isNeuralLogPaused by viewModel.isNeuralLogPaused.collectAsStateWithLifecycle()
    val localSnapshots by viewModel.localSnapshots.collectAsStateWithLifecycle()
    val isCreatingSnapshot by viewModel.isCreatingSnapshot.collectAsStateWithLifecycle()
    val quantumDiagnostics by viewModel.quantumDiagnostics.collectAsStateWithLifecycle()
    val workspaceFiles by viewModel.workspaceFiles.collectAsStateWithLifecycle()
    val sceneDirectorState by viewModel.sceneDirectorState.collectAsStateWithLifecycle()
    val thermalState by viewModel.thermalState.collectAsStateWithLifecycle()
    val networkGateState by viewModel.networkGateState.collectAsStateWithLifecycle()
    val v2ActionLog by viewModel.v2ActionLog.collectAsStateWithLifecycle()
    val benchReport by viewModel.benchReport.collectAsStateWithLifecycle()
    val isRunningBench by viewModel.isRunningBench.collectAsStateWithLifecycle()
    val predictiveSuggestions by viewModel.predictiveSuggestions.collectAsStateWithLifecycle()
    val isDeletingAccount by viewModel.isDeletingAccount.collectAsStateWithLifecycle()
    val appsDoctorReport by viewModel.appsDoctorReport.collectAsStateWithLifecycle()
    val appsCliLastOutput by viewModel.appsCliLastOutput.collectAsStateWithLifecycle()

    LaunchedEffect(hebbianNodes.size) {
        viewModel.refreshQuantumDiagnostics()
    }

    // Single-interface state: null = primary Sarah conversational hub; non-null = summoned skill view
    var activeOverlay by remember { mutableStateOf<SarahSkillOverlay?>(null) }
    var memoryInitialTab by remember { mutableIntStateOf(0) }
    var cameraTriggerCount by remember { mutableIntStateOf(0) }
    var voiceTriggerCount by remember { mutableIntStateOf(0) }
    var voiceStopTriggerCount by remember { mutableIntStateOf(0) }
    var filePickerTriggerCount by remember { mutableIntStateOf(0) }
    var fileManagerTriggerCount by remember { mutableIntStateOf(0) }
    var noirConfirmTriggerCount by remember { mutableIntStateOf(0) }
    var livePromptSignal by remember { mutableStateOf("") }
    var pendingCloudTurn by remember { mutableStateOf<PendingCloudChatTurn?>(null) }
    var isCameraModalOpen by remember { mutableStateOf(false) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingHeadTrackCalibrateAfterPerm by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshControllerHardware()
    }

    val appsCliMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshAppsDoctor()
    }

    val headTrackCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        val a11y = controllerState.accessibilityEnabled ||
            com.example.controller.SarahControllerAccessibilityService.isServiceActive
        viewModel.refreshHeadTrackingReadiness(granted, a11y)
        if (granted) {
            if (pendingHeadTrackCalibrateAfterPerm) {
                viewModel.startHeadTrackingCalibration()
            } else {
                viewModel.toggleHeadTracking(true)
            }
        } else {
            viewModel.toggleHeadTracking(false)
        }
        pendingHeadTrackCalibrateAfterPerm = false
    }

    LaunchedEffect(activeOverlay, isCameraModalOpen, headTrackingState.config.enabled) {
        hasCameraPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        val a11y = controllerState.accessibilityEnabled ||
            com.example.controller.SarahControllerAccessibilityService.isServiceActive
        viewModel.refreshHeadTrackingReadiness(hasCameraPermission, a11y)
    }

    val stageCameraActive = sceneDirectorState.isStageVisible &&
        sceneDirectorState.current.scene == com.example.ai.v2.SceneType.CAMERA
    val headTrackingNeedsBackgroundCamera = (headTrackingState.config.enabled ||
        headTrackingState.status == com.example.headtracking.HeadTrackingStatus.CALIBRATING) &&
        hasCameraPermission &&
        activeOverlay != SarahSkillOverlay.HEAD_TRACKING &&
        !isCameraModalOpen &&
        !stageCameraActive

    if (headTrackingNeedsBackgroundCamera) {
        HeadTrackingBackgroundCameraHost(
            cameraVisionPipeline = viewModel.cameraVisionPipeline
        )
    }

    LaunchedEffect(Unit) {
        viewModel.controllerVoiceEvents.collect {
            activeOverlay = null
            voiceTriggerCount += 1
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toolAndroidIntents.collect { outcome ->
            val intent = outcome.androidIntent ?: return@collect
            runCatching {
                val chooser = outcome.chooserTitle?.let {
                    Intent.createChooser(intent, it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                } ?: intent
                context.startActivity(chooser)
            }.onFailure {
                snackbarHostState.showSnackbar("No system handler available: ${outcome.summary}")
            }
        }
    }

    LaunchedEffect(launchRequest?.id) {
        val req = launchRequest ?: return@LaunchedEffect
        activeOverlay = null
        when (req.action) {
            MainActivity.ACTION_OPEN_VOICE -> {
                voiceTriggerCount += 1
            }
            MainActivity.ACTION_OPEN_CAMERA -> {
                cameraTriggerCount += 1
            }
            MainActivity.ACTION_OPEN_SOCIETY -> {
                viewModel.openStageScene(
                    com.example.ai.v2.SceneType.TABLE_CHART,
                    "Future Society Studio"
                )
            }
            MainActivity.ACTION_SHARED_INPUT -> {
                val imageUri = req.sharedImageUri
                if (imageUri != null) {
                    val bmp = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            ImageDecoder.decodeBitmap(
                                ImageDecoder.createSource(context.contentResolver, imageUri)
                            ) { decoder, _, _ ->
                                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            }
                        } else {
                            @Suppress("DEPRECATION")
                            MediaStore.Images.Media.getBitmap(context.contentResolver, imageUri)
                        }
                    }.getOrNull()
                    if (bmp != null) {
                        val prompt = req.sharedText?.takeIf { it.isNotBlank() }
                            ?: "Analyze this shared image from another app."
                        viewModel.sendMessage(prompt, bmp, false, null)
                    } else {
                        snackbarHostState.showSnackbar("Could not read shared image.")
                    }
                } else {
                    val sharedText = req.sharedText?.trim().orEmpty()
                    if (sharedText.isNotBlank()) {
                        viewModel.sendMessage(
                            "Evaluate & verify this shared content: $sharedText",
                            null,
                            false,
                            null
                        )
                    }
                }
            }
        }
        onConsumeLaunchRequest()
    }

    val targetMoodSpec = remember(
        livePromptSignal,
        sensorAffect,
        personalityState,
        settings.stealthDarkMode,
        voicePersonalityProfile.isTerminalFormal
    ) {
        com.example.ui.theme.MoodThemeEngine.resolveFromSignals(
            promptText = livePromptSignal,
            sensorAffect = sensorAffect,
            personalityState = personalityState,
            stealthDarkMode = settings.stealthDarkMode,
            isTerminalContext = voicePersonalityProfile.isTerminalFormal
        )
    }
    val targetAtmosphere = remember(livePromptSignal, sensorAffect, personalityState, settings.stealthDarkMode) {
        com.example.ui.theme.SarahAtmosphereResolver.resolve(
            promptText = livePromptSignal,
            sensorAffect = sensorAffect,
            personalityState = personalityState,
            stealthDarkMode = settings.stealthDarkMode
        )
    }
    val animatedAtmosphere = com.example.ui.theme.rememberAnimatedAtmosphere(targetAtmosphere)

    val latestSynapticEvent = neuralLogEvents.firstOrNull()
    val neuralPulse = remember(
        isGenerating,
        activeTraces.size,
        voiceState.phase,
        voiceState.isListening,
        liveVisionState.isActive,
        mlpServiceStatus.phase,
        pruningServiceStatus.phase,
        isCreatingSnapshot,
        isSyncing,
        isRunningBench,
        githubState.isLoading,
        webState.isLoading,
        latestSynapticEvent?.sequenceNumber
    ) {
        computeNeuralPulseState(
            isGenerating = isGenerating,
            activeTracesCount = activeTraces.size,
            isVoiceProcessing = voiceState.phase == VoicePhase.PROCESSING,
            isListening = voiceState.isListening || voiceState.phase == VoicePhase.LISTENING || voiceState.phase == VoicePhase.READY,
            isVisionActive = liveVisionState.isActive,
            isMlpRunning = mlpServiceStatus.phase == MLPTrainingLoop.LoopPhase.RUNNING,
            isPruning = pruningServiceStatus.phase == WeightPruningService.PruningPhase.PRUNING,
            isCreatingSnapshot = isCreatingSnapshot,
            isSyncing = isSyncing,
            isRunningBench = isRunningBench,
            isRemoteLoading = githubState.isLoading || webState.isLoading,
            latestSynapticEvent = latestSynapticEvent
        )
    }

    fun shareText(content: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Shared from Sarah AI")
            putExtra(Intent.EXTRA_TEXT, content)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share from Sarah"))
        }
    }

    fun shareFileArtifact(artifact: com.example.integrations.SarahFileArtifact) {
        viewModel.buildFileShareIntent(artifact).onSuccess { intent ->
            runCatching {
                context.startActivity(Intent.createChooser(intent, "Share ${artifact.fileName}"))
            }
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    LaunchedEffect(activeNeuralAlert?.id) {
        val alert = activeNeuralAlert
        if (alert != null && isOwnerAdmin) {
            runCatching {
                Toast.makeText(
                    appContext,
                    "${alert.title} (${alert.remediationStatus.label}): ${alert.remediationAction}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    if (activeOverlay != null) {
        BackHandler {
            activeOverlay = null
        }
    } else if (sceneDirectorState.isStageVisible) {
        BackHandler {
            viewModel.sceneDirector.goBack()
        }
    }

    val unreadNoticesCount = remember(learningNotices) {
        learningNotices.count { !it.isRead }
    }

    SarahTheme(
        stealthDarkMode = settings.stealthDarkMode,
        moodSpec = targetMoodSpec
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(animatedAtmosphere.bgBase)
        ) {
            val isWide = maxWidth >= 600.dp

            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0)
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = if (isWide) {
                        Modifier
                            .widthIn(max = 840.dp)
                            .fillMaxSize()
                    } else {
                        Modifier.fillMaxSize()
                    }

                    AnimatedContent(
                        targetState = activeOverlay,
                        transitionSpec = {
                            val slideSpec = spring<IntOffset>(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                            (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                slideInVertically(animationSpec = slideSpec) { height -> height / 14 }) togetherWith
                                (fadeOut(tween(150)) +
                                    slideOutVertically(animationSpec = tween(160)) { height -> height / 16 })
                        },
                        label = "sarah_single_interface_transition"
                    ) { overlay ->
                        when (overlay) {
                            null -> SarahHubScreen(
                                messages = messages,
                                isGenerating = isGenerating,
                                streamingText = streamingText,
                                activeTraces = activeTraces,
                                modelMetrics = modelMetrics,
                                isOnline = telemetry.isOnline,
                                unreadNoticesCount = unreadNoticesCount,
                                settings = settings,
                                liveVisionState = liveVisionState,
                                cameraVisionPipeline = viewModel.cameraVisionPipeline,
                                voiceState = voiceState,
                                voiceInteractionPipeline = viewModel.voiceInteractionPipeline,
                                atmosphere = animatedAtmosphere,
                                isOwnerAdmin = isOwnerAdmin,
                                userDisplayName = if (isOwnerAdmin) AdminAccessPolicy.OWNER_NAME else userDisplayName,
                                externalCameraTrigger = cameraTriggerCount,
                                externalVoiceTrigger = voiceTriggerCount,
                                externalVoiceStopTrigger = voiceStopTriggerCount,
                                externalFilePickerTrigger = filePickerTriggerCount,
                                externalFileManagerTrigger = fileManagerTriggerCount,
                                externalNoirConfirmTrigger = noirConfirmTriggerCount,
                                onToggleNoirMode = { enabled -> viewModel.toggleStealthDarkMode(enabled) },
                                onConfirmNoirAdultAge = viewModel::confirmAdultAgeAndSummonDarkMode,
                                onSetCloudMemoryLevel = viewModel::setCloudMemoryLevel,
                                isDeletingAccount = isDeletingAccount,
                                onDeleteAccount = {
                                    viewModel.deleteAccountAndAllData(context, credentialManager)
                                },
                                neuralPulse = neuralPulse,
                                workspaceFiles = workspaceFiles,
                                onPromptTextChanged = { livePromptSignal = it },
                                userEmail = userEmail,
                                stageState = sceneDirectorState,
                                thermalState = thermalState,
                                networkGateState = networkGateState,
                                v2ActionLog = v2ActionLog,
                                benchReport = benchReport,
                                isRunningBench = isRunningBench,
                                onStageUiEvent = { evt -> viewModel.sceneDirector.sendUiEvent(evt) },
                                onLaunchStageSkill = { sceneType ->
                                    when (sceneType) {
                                        com.example.ai.v2.SceneType.CAMERA -> cameraTriggerCount += 1
                                        else -> {
                                            if (sceneDirectorState.current.scene == sceneType) {
                                                viewModel.sceneDirector.toggleExpanded()
                                            } else {
                                                viewModel.openStageScene(sceneType, sceneType.label)
                                            }
                                        }
                                    }
                                },
                                onSignOut = {
                                    GoogleSignInHelper.signOut(credentialManager, scope)
                                },
                                onClearActionLog = viewModel::clearV2ActionLog,
                                terminalHistory = terminalHistory,
                                auditLogs = auditLogs,
                                neuralLogEvents = neuralLogEvents,
                                isCloudSyncing = isSyncing,
                                cloudSyncSummary = syncSummary?.let {
                                    "KG ↑${it.associationsPushed} ↓${it.associationsPulled} • Mem ↑${it.memoriesPushed} ↓${it.memoriesPulled}"
                                }.orEmpty(),
                                memories = memories,
                                knowledgeTriples = knowledgeTriples,
                                githubState = githubState,
                                webState = webState,
                                storageState = storageState,
                                latencyHistoryMs = telemetry.latencyHistoryMs,
                                predictiveSuggestions = predictiveSuggestions,
                                onPredictiveSuggestionClick = viewModel::executePredictiveSuggestion,
                                acousticBargeInMonitor = viewModel.acousticBargeInMonitor,
                                onOpenOwnerAdmin = {
                                    if (isOwnerAdmin) {
                                        activeOverlay = SarahSkillOverlay.ADMIN_OPS
                                    }
                                },
                                onShareMessage = { text -> shareText(text) },
                                onReadPickedFile = { uri, onDone -> viewModel.readPickedFile(uri, onDone) },
                                onShareFileArtifact = { artifact -> shareFileArtifact(artifact) },
                                onCopyFileArtifact = { artifact -> viewModel.copyFileToClipboard(artifact) },
                                onExportFileArtifact = { artifact, uri -> viewModel.exportFileArtifactToSaf(artifact, uri) },
                                onReadFilePreview = { artifact -> viewModel.readDocumentPreviewContent(artifact) },
                                onCreateSandboxFile = { name, body, ext -> viewModel.createSandboxDocument(name, body, ext) },
                                onEditSandboxFile = { artifact, updated -> viewModel.saveEditedSandboxDocument(artifact, updated) },
                                onDuplicateSandboxFile = { artifact -> viewModel.duplicateSandboxDocument(artifact) },
                                onRenameSandboxFile = { artifact, newName -> viewModel.renameSandboxDocument(artifact, newName) },
                                onDeleteSandboxFile = { artifact -> viewModel.deleteSandboxDocument(artifact) },
                                onRefreshSandboxFiles = { viewModel.refreshWorkspaceFiles() },
                                onSendMessage = { text, bmp, viaVoice, onDone ->
                                    livePromptSignal = text
                                    val lowerTrim = text.trim().lowercase(java.util.Locale.US)
                                    if (bmp == null && (lowerTrim == "full screen" || lowerTrim == "expand stage" || lowerTrim == "fullscreen")) {
                                        if (sceneDirectorState.isStageVisible) {
                                            viewModel.sceneDirector.toggleExpanded(true)
                                        } else {
                                            viewModel.openStageScene(com.example.ai.v2.SceneType.DIAGNOSTICS, "Hardware & Diagnostics")
                                            viewModel.sceneDirector.toggleExpanded(true)
                                        }
                                        return@SarahHubScreen
                                    }
                                    if (bmp == null && (lowerTrim == "go back" || lowerTrim == "close stage")) {
                                        if (sceneDirectorState.isStageVisible) {
                                            viewModel.sceneDirector.goBack()
                                            return@SarahHubScreen
                                        }
                                    }
                                    val action = if (bmp == null) SarahConversationalRouter.detectAction(text) else null
                                    when (action) {
                                        is SarahConversationalAction.OpenAdmin -> {
                                            if (isOwnerAdmin) {
                                                val reply = "Welcome back, ${AdminAccessPolicy.OWNER_NAME}. Opening your private Admin & Operations console."
                                                viewModel.recordConversationalExchange(text, reply, listOf("Owner Verified", "Admin Ops"))
                                                onDone?.invoke(reply)
                                                activeOverlay = SarahSkillOverlay.ADMIN_OPS
                                            } else {
                                                val reply = "Access denied — the Admin & Operations console is exclusively restricted to ${AdminAccessPolicy.OWNER_NAME}."
                                                viewModel.recordConversationalExchange(text, reply, listOf("Access Restricted"))
                                                onDone?.invoke(reply)
                                            }
                                        }
                                        is SarahConversationalAction.OpenMemory -> {
                                            val reply = "Projecting your Memory, Knowledge Graph & Learning Map onto the Stage."
                                            viewModel.recordConversationalExchange(text, reply, listOf("Memory", "KG Stage"))
                                            onDone?.invoke(reply)
                                            memoryInitialTab = action.initialTab
                                            viewModel.openStageScene(com.example.ai.v2.SceneType.MEMORY_MAP, "Memory & Knowledge Graph")
                                        }
                                        is SarahConversationalAction.OpenWorkspace -> {
                                            val targetScene = when {
                                                lowerTrim.contains("web") || lowerTrim.contains("search") || lowerTrim.contains("research") ->
                                                    com.example.ai.v2.SceneType.WEB_RESEARCH
                                                lowerTrim.contains("file") || lowerTrim.contains("storage") || lowerTrim.contains("folder") ->
                                                    com.example.ai.v2.SceneType.FILES
                                                else -> com.example.ai.v2.SceneType.GITHUB
                                            }
                                            val reply = "Projecting ${targetScene.label} natively onto your interactive Stage."
                                            viewModel.recordConversationalExchange(text, reply, listOf("Stage", targetScene.label))
                                            onDone?.invoke(reply)
                                            viewModel.openStageScene(targetScene, targetScene.label)
                                        }
                                        is SarahConversationalAction.OpenTerminal -> {
                                            val reply = "Sandboxed Terminal Stage is live right here."
                                            viewModel.recordConversationalExchange(text, reply, listOf("Terminal Stage"))
                                            onDone?.invoke(reply)
                                            viewModel.openStageScene(com.example.ai.v2.SceneType.TERMINAL, "Sandboxed Terminal")
                                        }
                                        is SarahConversationalAction.OpenCamera -> {
                                            val reply = "Opening Camera Vision so I can see what's around you."
                                            viewModel.recordConversationalExchange(text, reply, listOf("CameraX Vision"))
                                            onDone?.invoke(reply)
                                            cameraTriggerCount += 1
                                        }
                                        is SarahConversationalAction.OpenVoice -> {
                                            val reply = "Hands-free voice mode is live. Talk to me."
                                            viewModel.recordConversationalExchange(text, reply, listOf("Voice Waveform", "Hands-Free"))
                                            onDone?.invoke(reply)
                                            voiceTriggerCount += 1
                                        }
                                        is SarahConversationalAction.StopHandsFreeVoice -> {
                                            val reply = "Alright, shutting down hands-free mic. Tap the orb whenever you miss me."
                                            viewModel.recordConversationalExchange(text, reply, listOf("Voice Off"))
                                            onDone?.invoke(reply)
                                            voiceStopTriggerCount += 1
                                        }
                                        is SarahConversationalAction.SetVoiceAutoSpeak -> {
                                            viewModel.toggleCapability(voiceAutoSpeak = action.enabled)
                                            val reply = if (action.enabled) {
                                                "Vocal replies are back on — good choice, silence was getting boring."
                                            } else {
                                                "Got it, keeping my voice muted for now."
                                            }
                                            viewModel.recordConversationalExchange(
                                                text,
                                                reply,
                                                listOf(if (action.enabled) "Voice ON" else "Voice Muted")
                                            )
                                            if (action.enabled) onDone?.invoke(reply)
                                        }
                                        is SarahConversationalAction.OpenController -> {
                                            viewModel.refreshControllerHardware()
                                            val reply = "Opening your DualShock 4 Predictive Cursor & Mapping Hub."
                                            viewModel.recordConversationalExchange(text, reply, listOf("DualShock 4", "Predictive Cursor"))
                                            onDone?.invoke(reply)
                                            activeOverlay = SarahSkillOverlay.CONTROLLER
                                        }
                                        is SarahConversationalAction.OpenHeadTracking -> {
                                            val a11y = controllerState.accessibilityEnabled ||
                                                com.example.controller.SarahControllerAccessibilityService.isServiceActive
                                            viewModel.refreshHeadTrackingReadiness(hasCameraPermission, a11y)
                                            val reply = "Opening Head-Tracking & Gaze Control so you can steer and click hands-free."
                                            viewModel.recordConversationalExchange(text, reply, listOf("Head & Gaze", "Accessibility"))
                                            onDone?.invoke(reply)
                                            activeOverlay = SarahSkillOverlay.HEAD_TRACKING
                                        }
                                        is SarahConversationalAction.SetHeadTracking -> {
                                            if (action.enabled) {
                                                if (hasCameraPermission) {
                                                    if (action.calibrate) {
                                                        viewModel.startHeadTrackingCalibration()
                                                    } else {
                                                        viewModel.toggleHeadTracking(true)
                                                    }
                                                } else {
                                                    pendingHeadTrackCalibrateAfterPerm = action.calibrate
                                                    headTrackCameraLauncher.launch(Manifest.permission.CAMERA)
                                                }
                                                val reply = if (action.calibrate) {
                                                    "Head-Tracking calibration started — look straight at screen center for 1 second."
                                                } else {
                                                    "Head & Gaze Navigation is active. Tilt your head to move the cursor and hold steady or blink to click."
                                                }
                                                viewModel.recordConversationalExchange(text, reply, listOf("Head & Gaze ON"))
                                                onDone?.invoke(reply)
                                                activeOverlay = SarahSkillOverlay.HEAD_TRACKING
                                            } else {
                                                viewModel.toggleHeadTracking(false)
                                                val reply = "Head & Gaze Navigation paused."
                                                viewModel.recordConversationalExchange(text, reply, listOf("Head & Gaze OFF"))
                                                onDone?.invoke(reply)
                                            }
                                        }
                                        is SarahConversationalAction.OpenShortcuts -> {
                                            val reply = "Opening Command Shortcuts so you can chain actions to voice triggers."
                                            viewModel.recordConversationalExchange(text, reply, listOf("Command Shortcuts", "Voice Macros"))
                                            onDone?.invoke(reply)
                                            activeOverlay = SarahSkillOverlay.SHORTCUTS
                                        }
                                        is SarahConversationalAction.OpenFilePicker -> {
                                            val reply = "Pick any file from your device and I'll read and prepare it for you."
                                            viewModel.recordConversationalExchange(text, reply, listOf("File Studio"))
                                            onDone?.invoke(reply)
                                            filePickerTriggerCount += 1
                                        }
                                        is SarahConversationalAction.GenerateFile -> {
                                            viewModel.generateWorkspaceFile(
                                                userPrompt = text,
                                                fileName = action.fileName,
                                                formatExt = action.formatExt,
                                                onCompleteReply = onDone
                                            )
                                        }
                                        is SarahConversationalAction.ModifyFile -> {
                                            viewModel.modifyWorkspaceFile(
                                                userPrompt = text,
                                                fileNameHint = action.fileNameHint,
                                                instruction = action.instruction,
                                                appendMode = action.appendMode,
                                                onCompleteReply = onDone
                                            )
                                        }
                                        is SarahConversationalAction.CopyFile -> {
                                            viewModel.copyWorkspaceFile(
                                                userPrompt = text,
                                                sourceHint = action.sourceHint,
                                                targetName = action.targetName,
                                                onCompleteReply = onDone
                                            )
                                        }
                                        is SarahConversationalAction.ShareFile -> {
                                            val artifact = viewModel.findFileForShare(action.fileNameHint)
                                            if (artifact != null) {
                                                val reply = "Sharing **${artifact.fileName}** right now."
                                                viewModel.recordConversationalExchange(text, reply, listOf("Share File"), fileArtifact = artifact)
                                                onDone?.invoke(reply)
                                                shareFileArtifact(artifact)
                                            } else {
                                                val reply = "No file is ready to share yet — ask me to generate or open a file first."
                                                viewModel.recordConversationalExchange(text, reply, listOf("Share File"))
                                                onDone?.invoke(reply)
                                            }
                                        }
                                        is SarahConversationalAction.ListFiles -> {
                                            viewModel.listWorkspaceFilesInChat(text, onDone)
                                            fileManagerTriggerCount += 1
                                        }
                                        is SarahConversationalAction.SetPerformanceProfile -> {
                                            viewModel.setQuantumPerformanceProfile(action.profile, action.autoBalanced)
                                            val reply = if (action.autoBalanced) {
                                                "Balanced Quantum Auto-Governor is ON — I'll automatically balance speed, deep reasoning strength, and battery life."
                                            } else {
                                                "Switched my Quantum Thinking engine to ${action.profile.label}."
                                            }
                                            viewModel.recordConversationalExchange(text, reply, listOf("Quantum Engine", action.profile.label))
                                            onDone?.invoke(reply)
                                        }
                                        is SarahConversationalAction.SwitchContextMode -> {
                                            viewModel.selectPersonalityContextMode(action.mode)
                                            val reply = "Switched my mode to ${action.mode.displayName}."
                                            viewModel.recordConversationalExchange(text, reply, listOf("PersonalityDriver", action.mode.shortLabel))
                                            onDone?.invoke(reply)
                                        }
                                        is SarahConversationalAction.SetLocalOnlyMode -> {
                                            viewModel.setLocalOnlyMode(action.enabled)
                                            val reply = if (action.enabled) {
                                                "Local-Only Privacy Mode is now ON. Everything stays purely on your device."
                                            } else {
                                                "Local-Only Privacy Mode is now OFF. Cloud sync is re-enabled."
                                            }
                                            viewModel.recordConversationalExchange(
                                                text,
                                                reply,
                                                listOf(if (action.enabled) "LOCAL-ONLY" else "CLOUD SYNC")
                                            )
                                            onDone?.invoke(reply)
                                        }
                                        is SarahConversationalAction.SetNoirMode -> {
                                            if (action.enable) {
                                                if (settings.adultModeVerified) {
                                                    viewModel.toggleStealthDarkMode(true)
                                                    val reply = "Pitch-black Sarah-Noir (18+) is awake. Lights down, filter off — what are we getting into?"
                                                    viewModel.recordConversationalExchange(
                                                        text,
                                                        reply,
                                                        listOf("Sarah-Noir 18+", "Velvet Voice")
                                                    )
                                                    onDone?.invoke(reply)
                                                } else {
                                                    val reply = "I'm ready to take the lights down—just confirm you're 18+ on screen and Sarah-Noir is yours."
                                                    viewModel.recordConversationalExchange(
                                                        text,
                                                        reply,
                                                        listOf("Sarah-Noir 18+ Gate")
                                                    )
                                                    onDone?.invoke(reply)
                                                    noirConfirmTriggerCount += 1
                                                }
                                            } else {
                                                viewModel.toggleStealthDarkMode(false)
                                                val reply = "Stepping back out into the light. Sarah-Noir 18+ tucked away cleanly."
                                                viewModel.recordConversationalExchange(
                                                    text,
                                                    reply,
                                                    listOf("Warm Mode")
                                                )
                                                onDone?.invoke(reply)
                                            }
                                        }
                                        is SarahConversationalAction.ExportKnowledgeGraph -> {
                                            viewModel.exportKnowledgeGraphNow()
                                            val reply = "Exporting your Knowledge Graph to a local JSON backup file now."
                                            viewModel.recordConversationalExchange(text, reply, listOf("KG JSON Backup"))
                                            onDone?.invoke(reply)
                                        }
                                        is SarahConversationalAction.ShareLastResponse -> {
                                            val lastSarahMsg = messages.lastOrNull { !it.isUser }?.text
                                            if (lastSarahMsg != null) {
                                                val reply = "Opening the share sheet with my latest response."
                                                viewModel.recordConversationalExchange(text, reply, listOf("Share"))
                                                onDone?.invoke(reply)
                                                shareText(lastSarahMsg)
                                            } else {
                                                val reply = "Ask me to generate something first, and I'll share it right away."
                                                viewModel.recordConversationalExchange(text, reply, listOf("Share"))
                                                onDone?.invoke(reply)
                                            }
                                        }
                                        is SarahConversationalAction.SignOut -> {
                                            GoogleSignInHelper.signOut(credentialManager, scope)
                                        }
                                        null -> {
                                            if (!settings.localOnlyMode && telemetry.isOnline && !settings.cloudConsentAccepted) {
                                                pendingCloudTurn = PendingCloudChatTurn(text, bmp, viaVoice, onDone)
                                            } else {
                                                viewModel.sendMessage(text, bmp, viaVoice, onDone)
                                            }
                                        }
                                    }
                                },
                                onFeedback = { id, pos -> viewModel.giveFeedback(id, pos) },
                                onToggleVoiceAutoSpeak = { enabled ->
                                    viewModel.toggleCapability(voiceAutoSpeak = enabled)
                                },
                                onOpenNotices = {
                                    viewModel.markLearningNoticesRead()
                                    viewModel.openStageScene(com.example.ai.v2.SceneType.LEARNED, "What I Learned")
                                },
                                sensorAffect = sensorAffect,
                                lexiconSnapshot = lexiconSnapshot,
                                personalityState = personalityState,
                                voicePersonalityProfile = voicePersonalityProfile,
                                controllerConnected = controllerState.connected,
                                onOpenControllerHub = {
                                    viewModel.refreshControllerHardware()
                                    activeOverlay = SarahSkillOverlay.CONTROLLER
                                },
                                onOpenShortcuts = {
                                    activeOverlay = SarahSkillOverlay.SHORTCUTS
                                },
                                headTrackingState = headTrackingState,
                                showInAppHeadCursor = headTrackingState.config.enabled &&
                                    !(controllerState.accessibilityEnabled || com.example.controller.SarahControllerAccessibilityService.isServiceActive),
                                onOpenHeadTracking = {
                                    activeOverlay = SarahSkillOverlay.HEAD_TRACKING
                                },
                                onToggleHeadTrackingQuick = { enabled ->
                                    if (enabled && !hasCameraPermission) {
                                        pendingHeadTrackCalibrateAfterPerm = false
                                        headTrackCameraLauncher.launch(Manifest.permission.CAMERA)
                                    } else {
                                        viewModel.toggleHeadTracking(enabled)
                                    }
                                },
                                onCameraModalVisibilityChanged = { visible ->
                                    isCameraModalOpen = visible
                                },
                                modifier = contentModifier
                            )

                            else -> {
                                // Enforce owner-only guard even on state restoration
                                val safeOverlay = if (overlay == SarahSkillOverlay.ADMIN_OPS && !isOwnerAdmin) {
                                    null
                                } else {
                                    overlay
                                }
                                if (safeOverlay == null) {
                                    LaunchedEffect(Unit) { activeOverlay = null }
                                } else {
                                    Column(modifier = contentModifier) {
                                        SkillOverlayTopBar(
                                            overlay = safeOverlay,
                                            onBackToSarah = { activeOverlay = null }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                        ) {
                                            when (safeOverlay) {
                                                SarahSkillOverlay.MEMORY -> MemorySkillsScreen(
                                                    memories = memories,
                                                    skills = skills,
                                                    evolutions = evolutions,
                                                    triples = knowledgeTriples,
                                                    notices = learningNotices,
                                                    weightMatrices = weightMatrices,
                                                    activationState = activationState,
                                                    hebbianNodes = hebbianNodes,
                                                    architectureSnapshot = architectureSnapshot,
                                                    mlpServiceStatus = mlpServiceStatus,
                                                    pruningServiceStatus = pruningServiceStatus,
                                                    ngramTransitions = ngramTransitions,
                                                    initialTab = memoryInitialTab,
                                                    onDeleteMemory = viewModel::deleteMemory,
                                                    onUpdateEvolutionStatus = viewModel::updateEvolutionStatus,
                                                    onMarkNoticesRead = viewModel::markLearningNoticesRead,
                                                    onRunSelfImprovement = viewModel::triggerSelfImprovementCycle,
                                                    onStartMlpBackgroundService = { viewModel.launchMlpTrainingService(appContext) },
                                                    onRunWeightPruning = { viewModel.runWeightPruningNow(appContext) },
                                                    kgBackupState = kgBackupState,
                                                    autoExportKnowledgeGraph = settings.autoExportKnowledgeGraph,
                                                    onToggleAutoExportKg = viewModel::toggleAutoExportKnowledgeGraph,
                                                    onExportKnowledgeGraphNow = viewModel::exportKnowledgeGraphNow,
                                                    onExportKnowledgeGraphToSaf = viewModel::exportKnowledgeGraphToSafUri,
                                                    lexiconSnapshot = lexiconSnapshot,
                                                    modifier = Modifier.fillMaxSize()
                                                )

                                                SarahSkillOverlay.WORKSPACE -> WorkspaceScreen(
                                                    githubState = githubState,
                                                    webState = webState,
                                                    storageState = storageState,
                                                    settings = settings,
                                                    onSaveGithubToken = viewModel::saveAndVerifyGithubToken,
                                                    onLoadMyRepos = viewModel::loadGithubRepos,
                                                    onSearchPublicRepos = viewModel::searchPublicGithubRepos,
                                                    onOpenRepo = viewModel::openGithubRepo,
                                                    onOpenFile = viewModel::openGithubFile,
                                                    onSelectRepoSection = viewModel::selectGithubRepoSection,
                                                    onLoadRepoIssues = viewModel::loadGithubRepoIssues,
                                                    onLoadRepoPrSummary = viewModel::loadGithubRepoPullRequests,
                                                    onRefreshGithubActivity = { viewModel.refreshGithubWorkspaceActivity() },
                                                    onAskSarahAboutGithub = { prompt ->
                                                        activeOverlay = null
                                                        viewModel.sendMessage(prompt)
                                                    },
                                                    onRunWebResearch = viewModel::runWebResearch,
                                                    onRefineBrowserContent = viewModel::refineFromBrowserContent,
                                                    onIndexDocument = viewModel::indexStorageDocument,
                                                    onIndexFolder = viewModel::indexStorageFolder,
                                                    shadowSarahState = shadowSarahState,
                                                    onToggleStealthDarkMode = { enabled -> viewModel.toggleStealthDarkMode(enabled) },
                                                    onConfirmAdultAge = viewModel::confirmAdultAgeAndSummonDarkMode,
                                                    onProbeTorProxy = viewModel::probeTorProxy,
                                                    onBrowseOnionUrl = viewModel::browseOnionSafely,
                                                    appsDoctorReport = appsDoctorReport,
                                                    appsCliLastOutput = appsCliLastOutput,
                                                    auditLogs = auditLogs,
                                                    onRunAppsCliCommand = viewModel::executeAppsCliFromWorkspace,
                                                    onRefreshAppsDoctor = viewModel::refreshAppsDoctor,
                                                    onOpenAccessibilitySettings = {
                                                        com.example.controller.SarahControllerAccessibilityService.openAccessibilitySettings(appContext)
                                                    },
                                                    onOpenNotificationSettings = {
                                                        com.example.appscli.LiveNotificationBridge.openNotificationListenerSettings(appContext)
                                                    },
                                                    onRequestVoicePermission = {
                                                        appsCliMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                    },
                                                    modifier = Modifier.fillMaxSize()
                                                )

                                                SarahSkillOverlay.TERMINAL -> TerminalScreen(
                                                    history = terminalHistory,
                                                    settings = settings,
                                                    modelMetrics = modelMetrics,
                                                    architectureSnapshot = architectureSnapshot,
                                                    voiceCommandState = voiceCommandState,
                                                    onStartVoiceCommand = viewModel::startVoiceCommandListening,
                                                    onStopVoiceCommand = viewModel::stopVoiceCommandListening,
                                                    onToggleVoiceAutoExecute = viewModel::toggleVoiceCommandAutoExecute,
                                                    onVoicePermissionDenied = viewModel::reportVoiceCommandPermissionDenied,
                                                    githubMonitorState = githubMonitorState,
                                                    onWatchGithubRepo = viewModel::watchGithubRepo,
                                                    onUnwatchGithubRepo = viewModel::unwatchGithubRepo,
                                                    onPollGithubMonitor = viewModel::pollGithubMonitorNow,
                                                    onToggleGithubMonitor = viewModel::toggleGithubMonitorService,
                                                    onExecuteCommand = viewModel::executeTerminal,
                                                    onUpdateConfig = viewModel::updateTerminalConfig,
                                                    modifier = Modifier.fillMaxSize()
                                                )

                                                SarahSkillOverlay.CONTROLLER -> com.example.ui.screens.DualShock4ControlHubScreen(
                                                    controllerState = controllerState,
                                                    activeProfile = activeControllerProfile,
                                                    profiles = controllerProfiles,
                                                    atmosphere = animatedAtmosphere,
                                                    onSelectProfile = viewModel::selectControllerProfile,
                                                    onCreateProfile = viewModel::createControllerProfile,
                                                    onDeleteProfile = viewModel::deleteControllerProfile,
                                                    onUpdateSensitivity = viewModel::updateControllerSensitivity,
                                                    onSelectHapticPreset = viewModel::selectControllerHapticPreset,
                                                    onRemapButton = viewModel::remapControllerButton,
                                                    onTestButton = viewModel::testControllerButton,
                                                    onTouchpadDelta = viewModel::sendControllerTouchpadDelta,
                                                    onToggleOverlay = viewModel::toggleControllerOverlay,
                                                    onToggleCursor = viewModel::toggleControllerCursor,
                                                    onToggleOfflineMode = viewModel::toggleControllerOfflineMode,
                                                    onSyncProfilesCloud = viewModel::syncControllerProfilesCloud,
                                                    onAutoTuneWithSarah = viewModel::autoTuneControllerForDevice,
                                                    onOpenAccessibilitySettings = {
                                                        com.example.controller.SarahControllerAccessibilityService.openAccessibilitySettings(appContext)
                                                    },
                                                    onRequestBluetoothPermission = {
                                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                            btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                                        } else {
                                                            viewModel.refreshControllerHardware()
                                                        }
                                                    },
                                                    onSpeakToSarah = {
                                                        activeOverlay = null
                                                        voiceTriggerCount += 1
                                                    },
                                                    modifier = Modifier.fillMaxSize()
                                                )

                                                SarahSkillOverlay.HEAD_TRACKING -> HeadTrackingScreen(
                                                    headTrackingState = headTrackingState,
                                                    controllerState = controllerState,
                                                    cameraVisionPipeline = viewModel.cameraVisionPipeline,
                                                    atmosphere = animatedAtmosphere,
                                                    onToggleEnabled = viewModel::toggleHeadTracking,
                                                    onStartCalibration = viewModel::startHeadTrackingCalibration,
                                                    onResetCalibration = viewModel::resetHeadTrackingCalibration,
                                                    onResumeFromPause = viewModel::resumeHeadTracking,
                                                    onUpdateConfig = viewModel::updateHeadTrackingConfig,
                                                    onRefreshReadiness = viewModel::refreshHeadTrackingReadiness,
                                                    onOpenAccessibilitySettings = {
                                                        com.example.controller.SarahControllerAccessibilityService.openAccessibilitySettings(appContext)
                                                    },
                                                    onBack = { activeOverlay = null },
                                                    modifier = Modifier.fillMaxSize()
                                                )

                                                SarahSkillOverlay.SHORTCUTS -> com.example.ui.screens.CommandShortcutScreen(
                                                    userId = currentUserId,
                                                    shortcuts = commandShortcuts,
                                                    executionState = shortcutExecutionState,
                                                    isLocalOnly = settings.localOnlyMode,
                                                    isOnline = telemetry.isOnline,
                                                    onRunShortcut = { shortcutId ->
                                                        viewModel.runCommandShortcutById(shortcutId, viaVoice = false)
                                                    },
                                                    onRunVoiceTriggerPhrase = { phrase ->
                                                        viewModel.runCommandShortcutByUtterance(phrase, viaVoice = true)
                                                    },
                                                    onApprovePausedShortcut = viewModel::approvePausedCommandShortcut,
                                                    onCancelPausedShortcut = viewModel::cancelPausedCommandShortcut,
                                                    onDismissExecutionMonitor = viewModel::dismissShortcutExecutionMonitor,
                                                    onToggleShortcutEnabled = viewModel::toggleCommandShortcutEnabled,
                                                    onSaveShortcut = viewModel::saveCommandShortcut,
                                                    onDuplicateShortcut = viewModel::duplicateCommandShortcut,
                                                    onDeleteShortcut = viewModel::deleteCommandShortcut,
                                                    onAddStarterTemplate = viewModel::addStarterShortcutTemplate,
                                                    onSyncCloud = viewModel::syncCommandShortcutsCloud,
                                                    onBack = { activeOverlay = null },
                                                    modifier = Modifier.fillMaxSize()
                                                )

                                                SarahSkillOverlay.ADMIN_OPS -> AdminOpsScreen(
                                                    userEmail = userEmail,
                                                    telemetry = telemetry,
                                                    modelMetrics = modelMetrics,
                                                    settings = settings,
                                                    incidents = incidents,
                                                    auditLogs = auditLogs,
                                                    weightMatrices = weightMatrices,
                                                    activationState = activationState,
                                                    hebbianNodes = hebbianNodes,
                                                    syncSummary = syncSummary,
                                                    isSyncing = isSyncing,
                                                    syncProgress = syncProgress,
                                                    batteryPower = batteryPower,
                                                    inferenceLatency = inferenceLatency,
                                                    recentNeuralAlertsCount = recentNeuralAlerts.size,
                                                    personalityState = personalityState,
                                                    voicePersonalityProfile = voicePersonalityProfile,
                                                    onSelectContextMode = viewModel::selectPersonalityContextMode,
                                                    onToggleLocalOnlyMode = viewModel::setLocalOnlyMode,
                                                    quantumDiagnostics = quantumDiagnostics,
                                                    onRunQuantumPrune = viewModel::runQuantumPruningNow,
                                                    onCollapseQuantumEntanglement = viewModel::collapseQuantumEntanglement,
                                                    onRunQuantumTrainStep = viewModel::runQuantumTrainingStep,
                                                    onRunLatencyProbe = viewModel::fireNeuralDiagnosticPulse,
                                                    onClearLatencyMonitor = viewModel::clearInferenceLatency,
                                                    onRunSelfHealCheck = { viewModel.triggerSelfHealingCheck(NeuralAnomalyKind.SYNAPTIC_FIRING_ERROR) },
                                                    pruningServiceStatus = pruningServiceStatus,
                                                    neuralLogEvents = neuralLogEvents,
                                                    isNeuralLogPaused = isNeuralLogPaused,
                                                    onToggleNeuralLogPaused = viewModel::toggleNeuralLogPaused,
                                                    onClearNeuralLog = viewModel::clearNeuralLog,
                                                    onFireNeuralProbe = viewModel::fireNeuralDiagnosticPulse,
                                                    localSnapshots = localSnapshots,
                                                    isCreatingSnapshot = isCreatingSnapshot,
                                                    onSaveLocalSnapshot = viewModel::saveLocalNeuralSnapshot,
                                                    onExportSnapshotToUri = viewModel::exportNeuralSnapshotToUri,
                                                    onDeleteLocalSnapshot = viewModel::deleteLocalNeuralSnapshot,
                                                    onRefreshBatteryTelemetry = viewModel::refreshBatteryPowerTelemetry,
                                                    onResetBatteryTelemetry = viewModel::resetBatteryPowerTelemetry,
                                                    onToggleBatteryEcoMode = viewModel::toggleBatteryEcoMode,
                                                    onSyncNow = { strategy -> viewModel.syncDataWithConflictResolution(strategy) },
                                                    onToggleCapability = { web, gh, storage, evo ->
                                                        viewModel.toggleCapability(
                                                            allowWeb = web,
                                                            allowGithub = gh,
                                                            allowStorage = storage,
                                                            allowEvolution = evo
                                                        )
                                                    },
                                                    onResolveIncident = viewModel::resolveIncident,
                                                    onRunRecovery = viewModel::runRecoveryTool,
                                                    onSignOut = {
                                                        GoogleSignInHelper.signOut(credentialManager, scope)
                                                    },
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isOwnerAdmin) {
                NeuralAlertToastHost(
                    alert = activeNeuralAlert,
                    onDismiss = viewModel::dismissNeuralAlert,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            pendingCloudTurn?.let { turn ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { pendingCloudTurn = null },
                    title = { Text("Enable Hybrid Cloud Brain (Gemini)?") },
                    text = {
                        Text(
                            "Your message, recent chat and selected memories are sent to Google (Gemini). " +
                                "Current memory scope: ${settings.cloudMemoryLevel.label} (${settings.cloudMemoryLevel.description})."
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.Button(
                            onClick = {
                                pendingCloudTurn = null
                                viewModel.setCloudConsentAccepted(true) {
                                    viewModel.sendMessage(turn.text, turn.bitmap, turn.viaVoice, turn.onDone)
                                }
                            },
                            modifier = Modifier.testTag("cloud_consent_allow_button")
                        ) {
                            Text("Allow Cloud Brain")
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                pendingCloudTurn = null
                                viewModel.setLocalOnlyMode(true)
                                viewModel.sendMessage(turn.text, turn.bitmap, turn.viaVoice, turn.onDone)
                            },
                            modifier = Modifier.testTag("cloud_consent_local_only_button")
                        ) {
                            Text("Stay Local-Only")
                        }
                    },
                    modifier = Modifier.testTag("cloud_consent_dialog")
                )
            }
        }
    }
}

private data class PendingCloudChatTurn(
    val text: String,
    val bitmap: Bitmap?,
    val viaVoice: Boolean,
    val onDone: ((String) -> Unit)?
)

@Composable
private fun SkillOverlayTopBar(
    overlay: SarahSkillOverlay,
    onBackToSarah: () -> Unit
) {
    Surface(
        color = CarbonSurface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, GraphiteBorder.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("skill_overlay_topbar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBackToSarah,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("overlay_back_to_sarah")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to Sarah",
                    tint = CoralPrimary
                )
            }
            Icon(
                imageVector = overlay.icon,
                contentDescription = null,
                tint = if (overlay == SarahSkillOverlay.ADMIN_OPS) CoralPrimary else CyanTertiary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = overlay.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = overlay.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (overlay == SarahSkillOverlay.ADMIN_OPS) {
                StatusPill(label = "OWNER", color = CoralPrimary)
            }
        }
    }
}

/**
 * Keeps front-camera head-pose analysis running seamlessly across Sarah workspaces whenever
 * Head-Tracking is active and no dedicated visual camera UI is currently open.
 */
@Composable
private fun HeadTrackingBackgroundCameraHost(
    cameraVisionPipeline: com.example.ai.CameraVisionPipeline
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(lifecycleOwner, cameraVisionPipeline) {
        var disposed = false
        val future = runCatching { ProcessCameraProvider.getInstance(context) }.getOrNull()
        future?.addListener({
            if (disposed) return@addListener
            runCatching {
                val provider = future.get()
                boundProvider = provider
                val analysis = cameraVisionPipeline.createImageAnalysis(
                    scope = scope,
                    runFullVision = false
                )
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    analysis
                )
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            runCatching { boundProvider?.unbindAll() }
            cameraVisionPipeline.resetSession()
        }
    }
}
