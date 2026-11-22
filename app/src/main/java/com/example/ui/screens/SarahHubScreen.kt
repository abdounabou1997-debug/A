package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.ai.CameraVisionPipeline
import com.example.ai.CognitiveExpert
import com.example.ai.DynamicVoicePersonalityEngine
import com.example.ai.LexiconLearningSnapshot
import com.example.ai.LiveVisionState
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.PersonalityDriverSnapshot
import com.example.ai.SarahChatMessage
import com.example.ai.SensorAffectSnapshot
import com.example.ai.VoiceInflectionStyle
import com.example.ai.VoiceInteractionPipeline
import com.example.ai.VoiceInteractionState
import com.example.ai.VoicePersonalityProfile
import com.example.ai.VoicePhase
import com.example.core.security.SarahSettingsState
import com.example.integrations.SarahFileArtifact
import com.example.ui.components.CameraVisionOverlayDialog
import com.example.ui.components.ChatSandboxedTerminalDrawer
import com.example.ui.components.ChatTerminalOutputBlock
import com.example.ui.components.SandboxFileManagerDialog
import com.example.ui.components.SarahFileArtifactCard
import com.example.ui.components.SarahHaptics
import com.example.ui.components.SarahUhdAmbientBackdrop
import com.example.ui.components.SarahUhdLivingOrb
import com.example.ui.components.SarahVoiceWaveformCanvas
import com.example.ui.components.StatusPill
import com.example.ui.components.VoiceListeningEdgePulseOverlay
import com.example.ui.components.VoiceListeningStatusBanner
import com.example.ui.components.VoicePulseHalo
import com.example.ui.components.WarmActionChip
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
    onOpenControllerHub: () -> Unit = {}
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showVoiceModal by remember { mutableStateOf(false) }
    var showCameraModal by remember { mutableStateOf(false) }
    var showSandboxTerminalDrawer by remember { mutableStateOf(false) }
    var showSandboxFileManager by remember { mutableStateOf(false) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    var pendingExportArtifact by remember { mutableStateOf<SarahFileArtifact?>(null) }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, streamingText) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
        }
    }

    // Android TextToSpeech with dynamic mood/atmosphere tonality bias
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.US
                engine?.setPitch(0.87f)
                engine?.setSpeechRate(0.94f)
                ttsReady = true
            }
        }
        engine
    }
    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    fun speakOut(
        raw: String,
        pitch: Float = voicePersonalityProfile.pitch,
        speechRate: Float = voicePersonalityProfile.speechRate,
        profile: VoicePersonalityProfile = voicePersonalityProfile
    ) {
        if (!ttsReady) return
        val clean = DynamicVoicePersonalityEngine.shapeSpeechUtterance(raw, profile)
        if (clean.isBlank()) return
        val biasScale = if (profile.isTerminalFormal) 0.2f else 0.35f
        tts.setPitch((pitch + atmosphere.ttsPitchBias * biasScale).coerceIn(0.72f, 1.15f))
        tts.setSpeechRate((speechRate + atmosphere.ttsRateBias * biasScale).coerceIn(0.75f, 1.20f))
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "sarah_${System.currentTimeMillis()}")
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
        if (granted) showVoiceModal = true
        else permissionNotice = "Microphone permission is needed for Voice Mode."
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
                showVoiceModal = true
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Ultra-HD Dynamic Living Ambient Backdrop
        SarahUhdAmbientBackdrop(
            atmosphere = atmosphere,
            isListening = isActivelyListening,
            isGenerating = isGenerating,
            voiceRmsDb = voiceState.rmsDb,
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                            voiceRmsDb = voiceState.rmsDb,
                            size = 38.dp,
                            interactive = false
                        )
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
                            if (settings.voiceAutoSpeak) tts.stop()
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

            // Minimal Conversation Stream
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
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
                                text = "Ask anything, touch the orb to speak, or drop any file.",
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
                            speakOut(msg.text, msg.prosodyPitch, msg.prosodySpeechRate, msgProfile)
                        },
                        onShare = { onShareMessage(msg.text) },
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
                                        text = streamingText,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Minimal quick-start suggestions (only when conversation is fresh)
            AnimatedVisibility(
                visible = messages.size <= 2 && !isGenerating,
                enter = fadeIn(tween(220)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut(tween(160)) + shrinkVertically()
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    listOf(
                        "Generate a PDF summary",
                        "Read a file",
                        "Let's brainstorm"
                    ).forEach { prompt ->
                        WarmActionChip(
                            label = prompt,
                            accentColor = atmosphere.accentPrimary,
                            onClick = {
                                onPromptTextChanged(prompt)
                                onSendMessage(prompt, null, false, null)
                            }
                        )
                    }
                }
            }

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

                    // Subtle quiet tool strip for Camera, Photo, Terminal (minimal visual weight, full accessibility)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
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
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("photo_picker_button")
                        ) {
                            Icon(
                                Icons.Rounded.PhotoLibrary,
                                contentDescription = "Pick Photo",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = { showSandboxTerminalDrawer = !showSandboxTerminalDrawer },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_sandbox_terminal_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = "Sandboxed Local Terminal",
                                tint = if (showSandboxTerminalDrawer) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = {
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
                                tint = if (showSandboxFileManager) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = onOpenControllerHub,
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
                    }
                }
            }
        }

        // Subtle ambient breathing pulse around the main interface while Sarah is listening
        VoiceListeningEdgePulseOverlay(
            isListening = isActivelyListening,
            rmsDb = voiceState.rmsDb,
            modifier = Modifier.fillMaxSize()
        )
    }

    if (showVoiceModal) {
        VoiceDialogueDialog(
            atmosphere = atmosphere,
            voiceState = voiceState,
            voicePersonalityProfile = voicePersonalityProfile,
            voiceInteractionPipeline = voiceInteractionPipeline,
            isGenerating = isGenerating,
            streamingText = streamingText,
            onDismiss = { showVoiceModal = false },
            onTranscriptReady = { spoken ->
                onPromptTextChanged(spoken)
                onSendMessage(spoken, null, true) { reply ->
                    speakOut(reply)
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
            }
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
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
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
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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

@Composable
private fun VoiceDialogueDialog(
    atmosphere: SarahAtmosphere,
    voiceState: VoiceInteractionState,
    voicePersonalityProfile: VoicePersonalityProfile = VoicePersonalityProfile(),
    voiceInteractionPipeline: VoiceInteractionPipeline?,
    isGenerating: Boolean,
    streamingText: String,
    onDismiss: () -> Unit,
    onTranscriptReady: (String) -> Unit
) {
    DisposableEffect(voiceInteractionPipeline) {
        voiceInteractionPipeline?.checkAvailability()
        onDispose {
            voiceInteractionPipeline?.resetSession()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape((atmosphere.cardCornerDp + 6f).dp),
            color = atmosphere.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("voice_dialogue_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sarah",
                        style = MaterialTheme.typography.titleLarge,
                        color = atmosphere.accentPrimary
                    )
                    StatusPill(
                        label = when (voiceState.phase) {
                            VoicePhase.READY, VoicePhase.LISTENING -> "LISTENING"
                            VoicePhase.PROCESSING -> "THINKING"
                            else -> voicePersonalityProfile.inflection.label.uppercase(Locale.US)
                        },
                        color = if (voiceState.isListening) EmeraldHealthy else atmosphere.accentSecondary
                    )
                }

                SarahUhdLivingOrb(
                    atmosphere = atmosphere,
                    isListening = voiceState.isListening,
                    isGenerating = voiceState.isProcessing || isGenerating,
                    voiceRmsDb = voiceState.rmsDb,
                    size = 100.dp,
                    interactive = true
                )

                SarahVoiceWaveformCanvas(
                    isListening = voiceState.isListening,
                    isProcessing = voiceState.isProcessing || isGenerating,
                    rmsDb = voiceState.rmsDb,
                    phase = voiceState.phase,
                    contextMode = voicePersonalityProfile.contextMode,
                    voiceProfile = voicePersonalityProfile,
                    compact = false,
                    canvasHeight = 38.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                val displayText = when {
                    streamingText.isNotBlank() -> streamingText
                    voiceState.partialTranscript.isNotBlank() &&
                        (voiceState.isListening || voiceState.isProcessing) -> voiceState.partialTranscript
                    else -> voiceState.statusMessage
                }
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                val latestVoiceResult = voiceState.latestResult
                if (latestVoiceResult != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("voice_neural_hud"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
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
                                voiceInteractionPipeline?.startListening { utterance ->
                                    onTranscriptReady(utterance.transcript)
                                }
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
                                voiceState.isListening -> "Stop"
                                voiceState.isProcessing -> "Thinking…"
                                else -> "Speak"
                            }
                        )
                    }
                    TextButton(
                        onClick = {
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
