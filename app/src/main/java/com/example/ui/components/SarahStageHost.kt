package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.UploadFile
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ai.CameraVisionPipeline
import com.example.ai.KnowledgeTriple
import com.example.ai.LiveVisionState
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.SynapticFiringEvent
import com.example.ai.VoiceInteractionPipeline
import com.example.ai.VoiceInteractionState
import com.example.ai.v2.ActionLogEntry
import com.example.ai.v2.BenchReport
import com.example.ai.v2.CognitiveClarityMode
import com.example.ai.v2.FutureSocietyDomain
import com.example.ai.v2.NetworkGate
import com.example.ai.v2.NetworkGateSnapshot
import com.example.ai.v2.SarahToolRegistry
import com.example.ai.v2.SceneDirectorState
import com.example.ai.v2.SceneType
import com.example.ai.v2.ThermalGovernanceState
import com.example.ai.v2.ThermalSeverity
import com.example.ai.v2.UiEvent
import com.example.core.security.SarahSettingsState
import com.example.data.local.AuditLogEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.TerminalHistoryEntity
import com.example.integrations.SarahFileArtifact
import com.example.ui.GitHubBrowserState
import com.example.ui.StorageWorkspaceState
import com.example.ui.WebWorkspaceState
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.SarahAtmosphere
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Adaptive Futuristic Interactive Stage rendered natively inside the single Sarah v2 interface.
 * Renders rich interactive consoles, code browsers, research cards, memory graphs, files, live vision,
 * confirmations, timers, drafts, charts, and hardware diagnostics without forcing overlay screen switches.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SarahStageHost(
    stageState: SceneDirectorState,
    thermalState: ThermalGovernanceState,
    networkGate: NetworkGateSnapshot,
    settings: SarahSettingsState,
    benchReport: BenchReport?,
    isRunningBench: Boolean,
    atmosphere: SarahAtmosphere,
    onUiEvent: (UiEvent) -> Unit,
    onLaunchSkillSurface: (SceneType) -> Unit,
    onShareText: (String) -> Unit,
    modifier: Modifier = Modifier,
    terminalHistory: List<TerminalHistoryEntity> = emptyList(),
    memories: List<MemoryChunkEntity> = emptyList(),
    knowledgeTriples: List<KnowledgeTriple> = emptyList(),
    modelMetrics: ModelWorkspaceMetrics? = null,
    githubState: GitHubBrowserState = GitHubBrowserState(),
    webState: WebWorkspaceState = WebWorkspaceState(),
    storageState: StorageWorkspaceState = StorageWorkspaceState(),
    workspaceFiles: List<SarahFileArtifact> = emptyList(),
    liveVisionState: LiveVisionState = LiveVisionState(),
    cameraVisionPipeline: CameraVisionPipeline? = null,
    latencyHistoryMs: List<Float> = emptyList(),
    v2ActionLog: List<ActionLogEntry> = emptyList(),
    auditLogs: List<AuditLogEntity> = emptyList(),
    neuralLogEvents: List<SynapticFiringEvent> = emptyList(),
    isCloudSyncing: Boolean = false,
    cloudSyncSummary: String = "",
    onOpenFilePicker: () -> Unit = {},
    onShareFileArtifact: (SarahFileArtifact) -> Unit = {},
    onLaunchCameraOverlay: () -> Unit = { onLaunchSkillSurface(SceneType.CAMERA) },
    voiceState: VoiceInteractionState = VoiceInteractionState(),
    voiceInteractionPipeline: VoiceInteractionPipeline? = null,
    onSubmitNaturalLanguage: (String, Boolean) -> Unit = { prompt, _ -> onUiEvent(UiEvent.AskSarah(prompt)) }
) {
    if (!stageState.isStageVisible) return

    val activeScene = stageState.current
    var stageDictatedText by remember { mutableStateOf("") }
    var stageDictationRevision by remember { mutableIntStateOf(0) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activeScene.scene, stageState.timelineItems.size) {
        if (activeScene.scene == SceneType.TIMELINE && stageState.timelineItems.isNotEmpty()) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    Surface(
        shape = RoundedCornerShape((atmosphere.cardCornerDp + 4f).dp),
        color = atmosphere.surface.copy(alpha = 0.94f),
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(
                    atmosphere.accentPrimary.copy(alpha = 0.65f),
                    CyanTertiary.copy(alpha = 0.45f)
                )
            )
        ),
        tonalElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("sarah_stage_host")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Stage Header: Title + Back + Expand + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (stageState.backStack.isNotEmpty() || stageState.isExpanded) {
                        IconButton(
                            onClick = { onUiEvent(UiEvent.GoBackScene) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("stage_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Previous scene",
                                tint = atmosphere.accentPrimary
                            )
                        }
                    }
                    Column {
                        Text(
                            text = activeScene.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activeScene.scene.label.uppercase(Locale.US)} • ${thermalState.severity.label}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = CyanTertiary
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val inTerminalMode = activeScene.scene == SceneType.TERMINAL
                    IconButton(
                        onClick = {
                            if (inTerminalMode) {
                                if (stageState.backStack.isNotEmpty()) {
                                    onUiEvent(UiEvent.GoBackScene)
                                } else {
                                    onUiEvent(UiEvent.CloseStage)
                                }
                            } else {
                                onUiEvent(
                                    UiEvent.OpenScene(
                                        scene = SceneType.TERMINAL,
                                        title = "Retro Admin Terminal",
                                        subtitle = "CRT Sandbox • System Logs"
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("stage_terminal_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = if (inTerminalMode) "Exit terminal mode" else "Slide into Terminal Mode",
                            tint = if (inTerminalMode) EmeraldHealthy else CyanTertiary
                        )
                    }
                    if (activeScene.scene.fullScreenCapable) {
                        IconButton(
                            onClick = { onUiEvent(UiEvent.ToggleExpanded) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("stage_expand_button")
                        ) {
                            Icon(
                                imageVector = if (stageState.isExpanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                contentDescription = if (stageState.isExpanded) "Collapse stage" else "Expand full screen",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = { onUiEvent(UiEvent.CloseStage) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("stage_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close stage",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Recent Scene History Strip
            if (stageState.history.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stageState.history.reversed().forEach { hist ->
                        val selected = hist.request.scene == activeScene.scene
                        Surface(
                            onClick = {
                                onUiEvent(
                                    UiEvent.OpenScene(
                                        scene = hist.request.scene,
                                        title = hist.request.title,
                                        subtitle = hist.request.subtitle
                                    )
                                )
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) atmosphere.accentPrimary.copy(alpha = 0.22f) else atmosphere.surfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) atmosphere.accentPrimary else atmosphere.border.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = hist.request.scene.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = atmosphere.border.copy(alpha = 0.45f))

            // Dynamic Scene Content (slides smoothly when entering Terminal Mode)
            AnimatedContent(
                targetState = activeScene.scene,
                transitionSpec = {
                    if (targetState == SceneType.TERMINAL) {
                        (slideInVertically(tween(260)) { it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutVertically(tween(180)) { -it / 5 } + fadeOut(tween(180)))
                    } else {
                        fadeIn(tween(200)) togetherWith fadeOut(tween(160))
                    }
                },
                label = "stage_scene_content",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (stageState.isExpanded) 460.dp else 270.dp)
                    .verticalScroll(rememberScrollState())
            ) { sceneType ->
                when (sceneType) {
                    SceneType.CONFIRM -> {
                        val pending = stageState.pendingConfirmation
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("stage_scene_confirm")
                        ) {
                            Text(
                                text = pending?.humanSummary ?: "Confirm action before continuing.",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = pending?.riskNote ?: "Tier B action requires explicit approval.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        pending?.let { onUiEvent(UiEvent.ApproveTool(it.id)) }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealthy),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_approve_button")
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Approve", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pending?.let { onUiEvent(UiEvent.DismissTool(it.id)) }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_dismiss_button")
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }

                    SceneType.TERMINAL -> {
                        var cmdInput by remember { mutableStateOf("") }
                        LaunchedEffect(stageDictationRevision) {
                            if (stageDictationRevision > 0 && activeScene.scene == SceneType.TERMINAL) {
                                cmdInput = stageDictatedText
                            }
                        }
                        RetroTerminalStageView(
                            cmdInput = cmdInput,
                            onCmdInputChange = { cmdInput = it },
                            terminalPrompt = settings.terminalPrompt,
                            terminalHistory = terminalHistory,
                            auditLogs = auditLogs,
                            v2ActionLog = v2ActionLog,
                            neuralLogEvents = neuralLogEvents,
                            thermalState = thermalState,
                            networkGate = networkGate,
                            isExpanded = stageState.isExpanded,
                            onExecuteCommand = { command -> onUiEvent(UiEvent.ExecuteTerminal(command)) }
                        )
                    }

                    SceneType.MEMORY_MAP -> {
                        var queryText by remember { mutableStateOf("") }
                        var showRawChunks by remember { mutableStateOf(false) }
                        LaunchedEffect(stageDictationRevision) {
                            if (stageDictationRevision > 0 && activeScene.scene == SceneType.MEMORY_MAP) {
                                queryText = stageDictatedText
                            }
                        }
                        val filteredMemories = remember(memories, queryText) {
                            if (queryText.isBlank()) memories.take(6)
                            else memories.filter {
                                it.content.contains(queryText, ignoreCase = true) ||
                                    it.tagsCsv.contains(queryText, ignoreCase = true)
                            }.take(8)
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("stage_scene_memory_map")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                WarmActionChip(
                                    label = "Memory Stream",
                                    accentColor = if (!showRawChunks) EmeraldHealthy else CyanTertiary,
                                    onClick = { showRawChunks = false },
                                    modifier = Modifier.testTag("stage_memory_tab_stream")
                                )
                                WarmActionChip(
                                    label = "Chunks (${memories.size})",
                                    accentColor = if (showRawChunks) atmosphere.accentPrimary else CyanTertiary,
                                    onClick = { showRawChunks = true },
                                    modifier = Modifier.testTag("stage_memory_tab_chunks")
                                )
                                StatusPill(label = "${knowledgeTriples.size} KG", color = CyanTertiary)
                                modelMetrics?.let {
                                    StatusPill(label = "${it.epochsTrained} Ep", color = EmeraldHealthy)
                                }
                            }

                            OutlinedTextField(
                                value = queryText,
                                onValueChange = { queryText = it },
                                placeholder = { Text("Search knowledge segments & memories...") },
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stage_memory_search_input")
                            )

                            if (!showRawChunks) {
                                MemoryStreamVisualizer(
                                    knowledgeTriples = knowledgeTriples,
                                    memories = memories,
                                    networkGate = networkGate,
                                    atmosphere = atmosphere,
                                    isExpanded = stageState.isExpanded,
                                    queryText = queryText,
                                    isCloudSyncing = isCloudSyncing,
                                    cloudSyncSummary = cloudSyncSummary,
                                    onInspectSegment = { segment ->
                                        onUiEvent(
                                            UiEvent.AskSarah(
                                                "Summarize my cloud-synced knowledge graph segment '${segment.segmentKey}' (${segment.entries.size} attributes)."
                                            )
                                        )
                                    },
                                    onTriggerConsolidate = { onUiEvent(UiEvent.TriggerSelfImprovement) }
                                )
                            } else {
                                if (filteredMemories.isEmpty()) {
                                    Text(
                                        text = "No matching memories yet. Keep talking or run replay consolidation.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = if (stageState.isExpanded) 280.dp else 140.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        filteredMemories.forEach { mem ->
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = atmosphere.surfaceElevated,
                                                border = BorderStroke(1.dp, atmosphere.border),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "[${mem.source.uppercase(Locale.US)}]" + if (mem.syncedToCloud) " • CLOUD" else "",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                            color = if (mem.syncedToCloud) EmeraldHealthy else atmosphere.accentPrimary
                                                        )
                                                        Text(
                                                            text = mem.content.take(140),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { onUiEvent(UiEvent.DeleteMemory(mem.id)) },
                                                        modifier = Modifier.minimumInteractiveComponentSize()
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DeleteOutline,
                                                            contentDescription = "Delete memory",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onUiEvent(UiEvent.TriggerSelfImprovement) },
                                    colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_memory_replay_button")
                                ) {
                                    Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Consolidate")
                                }
                                OutlinedButton(
                                    onClick = { onUiEvent(UiEvent.ExportKnowledgeGraph) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_memory_export_button")
                                ) {
                                    Text("Export KG")
                                }
                            }
                        }
                    }

                    SceneType.GITHUB, SceneType.CODE -> {
                        var repoSearch by remember { mutableStateOf("") }
                        var showActivityFeed by remember(githubState.selectedRepo?.fullName, githubState.repos.size, githubState.activitySnapshot != null) {
                            mutableStateOf(githubState.activitySnapshot != null || githubState.repos.isEmpty())
                        }
                        LaunchedEffect(stageDictationRevision) {
                            if (
                                stageDictationRevision > 0 &&
                                (activeScene.scene == SceneType.GITHUB || activeScene.scene == SceneType.CODE)
                            ) {
                                repoSearch = stageDictatedText
                            }
                        }
                        LaunchedEffect(sceneType, githubState.selectedRepo?.fullName) {
                            if (
                                sceneType == SceneType.GITHUB &&
                                githubState.activitySnapshot == null &&
                                !githubState.isActivityLoading &&
                                !networkGate.localOnlyEnabled &&
                                settings.allowGithubAccess &&
                                (settings.hasGithubToken || settings.watchedGithubRepos.isNotEmpty() || githubState.selectedRepo != null)
                            ) {
                                onUiEvent(UiEvent.RefreshGithubActivity)
                            }
                        }
                        val openFile = githubState.openFileName
                        val openCode = githubState.openFileContent
                        val snippet = stageState.inspectedCodeSnippet
                        val clipboard = LocalClipboardManager.current
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag(if (sceneType == SceneType.CODE) "stage_scene_code" else "stage_scene_github")
                        ) {
                            if (snippet != null && (sceneType == SceneType.CODE || (openFile == null && githubState.selectedRepo == null))) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = atmosphere.surfaceElevated,
                                    border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("stage_inspected_snippet_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = snippet.first.ifBlank { "code" }.uppercase(Locale.US),
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                                color = CyanTertiary
                                            )
                                            IconButton(
                                                onClick = { clipboard.setText(AnnotatedString(snippet.second)) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy snippet")
                                            }
                                        }
                                        Text(
                                            text = snippet.second,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = if (stageState.isExpanded) 280.dp else 160.dp)
                                                .horizontalScroll(rememberScrollState())
                                                .verticalScroll(rememberScrollState())
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                onUiEvent(
                                                    UiEvent.AskSarah(
                                                        "Explain and check for edge cases in this ${snippet.first.ifBlank { "code" }} snippet:\n```${snippet.first}\n${snippet.second.take(1500)}\n```"
                                                    )
                                                )
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Ask Sarah to Audit Snippet")
                                        }
                                    }
                                }
                            }
                            if (networkGate.localOnlyEnabled) {
                                StatusPill(label = "0B LOCAL LOCK • Showing Cached Code Only", color = EmeraldHealthy)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = repoSearch,
                                    onValueChange = { repoSearch = it },
                                    placeholder = { Text("Search GitHub or enter owner/repo...") },
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Rounded.Hub, contentDescription = null, tint = CyanTertiary) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("stage_github_search_input")
                                )
                                Button(
                                    onClick = {
                                        val clean = repoSearch.trim()
                                        if (clean.contains("/") && !clean.contains(" ")) {
                                            onUiEvent(UiEvent.OpenGithubRepoSlug(clean))
                                        } else if (clean.isNotEmpty()) {
                                            showActivityFeed = false
                                            onUiEvent(UiEvent.SearchGithub(clean))
                                        } else {
                                            onUiEvent(UiEvent.LoadMyGithubRepos)
                                        }
                                    },
                                    enabled = !githubState.isLoading && !networkGate.localOnlyEnabled,
                                    colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_github_go_button")
                                ) {
                                    Icon(Icons.Rounded.Search, contentDescription = "Search GitHub")
                                }
                            }

                            if (githubState.isLoading) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            githubState.error?.let { err ->
                                Text(err, style = MaterialTheme.typography.bodySmall, color = AmberSecondary)
                            }

                            if (openFile != null && !openCode.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = atmosphere.surfaceElevated,
                                    border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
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
                                                Icon(Icons.Rounded.Code, contentDescription = null, tint = CyanTertiary, modifier = Modifier.size(16.dp))
                                                Text(
                                                    text = openFile,
                                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                                    color = CyanTertiary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            githubState.lastFileAnalysis?.let { an ->
                                                StatusPill(
                                                    label = "${an.symbols.language} • +${an.triplesLearned} KG",
                                                    color = EmeraldHealthy
                                                )
                                            }
                                        }
                                        Text(
                                            text = openCode.take(if (stageState.isExpanded) 1800 else 650),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = if (stageState.isExpanded) 280.dp else 150.dp)
                                                .verticalScroll(rememberScrollState())
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                onUiEvent(
                                                    UiEvent.AskSarah(
                                                        "Review $openFile from ${githubState.selectedRepo?.fullName ?: "repo"} and suggest clean improvements."
                                                    )
                                                )
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Ask Sarah to Review File")
                                        }
                                    }
                                }
                            } else if (githubState.selectedRepo != null) {
                                val repo = githubState.selectedRepo
                                Text(
                                    text = "${repo.fullName} (${repo.language ?: "Multi"} ★${repo.stars})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = atmosphere.accentPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("Files", "Issues", "PRs", "Activity").forEachIndexed { idx, label ->
                                        val active = githubState.selectedRepoSection == idx
                                        Surface(
                                            onClick = { onUiEvent(UiEvent.SelectGithubRepoSection(idx)) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (active) atmosphere.accentPrimary.copy(alpha = 0.2f) else atmosphere.surfaceElevated,
                                            border = BorderStroke(1.dp, if (active) atmosphere.accentPrimary else atmosphere.border),
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .testTag("stage_github_repo_section_$idx")
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (active) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                }

                                when (githubState.selectedRepoSection) {
                                    3 -> {
                                        GitHubActivityFeedCard(
                                            snapshot = githubState.activitySnapshot,
                                            isLoading = githubState.isActivityLoading,
                                            error = githubState.activityError,
                                            localOnlyLocked = networkGate.localOnlyEnabled,
                                            hasToken = settings.hasGithubToken,
                                            onRefresh = { onUiEvent(UiEvent.RefreshGithubActivity) },
                                            onOpenRepoSlug = { slug -> onUiEvent(UiEvent.OpenGithubRepoSlug(slug)) },
                                            onAskSarahAboutActivity = { prompt -> onUiEvent(UiEvent.AskSarah(prompt)) },
                                            compactStageMode = !stageState.isExpanded,
                                            atmosphere = atmosphere
                                        )
                                    }
                                    1 -> {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = if (stageState.isExpanded) 260.dp else 150.dp)
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            if (githubState.issues.isEmpty()) {
                                                Text(
                                                    text = "No open issues loaded for ${repo.fullName}.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                githubState.issues.take(10).forEach { issue ->
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = atmosphere.surfaceElevated,
                                                        border = BorderStroke(1.dp, atmosphere.border),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(modifier = Modifier.padding(8.dp)) {
                                                            Text(
                                                                text = "#${issue.number} ${issue.title}",
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                text = "${issue.state.uppercase(Locale.US)} • @${issue.user?.login ?: "unknown"}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = AmberSecondary
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    2 -> {
                                        val summary = githubState.prActivitySummary
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = if (stageState.isExpanded) 260.dp else 150.dp)
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            if (summary == null) {
                                                Text(
                                                    text = "Loading PR activity for ${repo.fullName}...",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                Text(
                                                    text = summary.headline,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = CyanTertiary
                                                )
                                                summary.pullRequests.take(8).forEach { pr ->
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = atmosphere.surfaceElevated,
                                                        border = BorderStroke(1.dp, atmosphere.border),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(modifier = Modifier.padding(8.dp)) {
                                                            Text(
                                                                text = "#${pr.number} ${pr.title}",
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                text = "@${pr.user?.login ?: "unknown"} • ${if (!pr.mergedAt.isNullOrBlank()) "MERGED" else pr.state.uppercase(Locale.US)}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = EmeraldHealthy
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    else -> {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 170.dp)
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            githubState.directoryItems.take(10).forEach { entry ->
                                                Surface(
                                                    onClick = { onUiEvent(UiEvent.OpenGithubFilePath(entry.path)) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = atmosphere.surfaceElevated,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .minimumInteractiveComponentSize()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "${if (entry.type == "dir") "DIR" else "FILE"}  ${entry.name}",
                                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        onClick = { showActivityFeed = true },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (showActivityFeed) atmosphere.accentPrimary.copy(alpha = 0.2f) else atmosphere.surfaceElevated,
                                        border = BorderStroke(1.dp, if (showActivityFeed) atmosphere.accentPrimary else atmosphere.border),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("stage_github_tab_activity")
                                    ) {
                                        Text(
                                            text = "Activity & Status",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (showActivityFeed) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                        )
                                    }
                                    Surface(
                                        onClick = { showActivityFeed = false },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (!showActivityFeed) atmosphere.accentPrimary.copy(alpha = 0.2f) else atmosphere.surfaceElevated,
                                        border = BorderStroke(1.dp, if (!showActivityFeed) atmosphere.accentPrimary else atmosphere.border),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("stage_github_tab_repos")
                                    ) {
                                        Text(
                                            text = if (githubState.repos.isEmpty()) "Repositories" else "Repos (${githubState.repos.size})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (!showActivityFeed) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                        )
                                    }
                                }

                                if (showActivityFeed) {
                                    GitHubActivityFeedCard(
                                        snapshot = githubState.activitySnapshot,
                                        isLoading = githubState.isActivityLoading,
                                        error = githubState.activityError,
                                        localOnlyLocked = networkGate.localOnlyEnabled,
                                        hasToken = settings.hasGithubToken,
                                        onRefresh = { onUiEvent(UiEvent.RefreshGithubActivity) },
                                        onOpenRepoSlug = { slug -> onUiEvent(UiEvent.OpenGithubRepoSlug(slug)) },
                                        onAskSarahAboutActivity = { prompt -> onUiEvent(UiEvent.AskSarah(prompt)) },
                                        compactStageMode = !stageState.isExpanded,
                                        atmosphere = atmosphere
                                    )
                                } else if (githubState.repos.isNotEmpty()) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 180.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        githubState.repos.take(6).forEach { r ->
                                            Surface(
                                                onClick = { onUiEvent(UiEvent.OpenGithubRepoSlug(r.fullName)) },
                                                shape = RoundedCornerShape(10.dp),
                                                color = atmosphere.surfaceElevated,
                                                border = BorderStroke(1.dp, atmosphere.border),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .minimumInteractiveComponentSize()
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp)) {
                                                    Text(
                                                        text = "${r.fullName} (★${r.stars})",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = atmosphere.accentPrimary
                                                    )
                                                    r.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                                        Text(
                                                            text = desc,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = activeScene.subtitle.ifBlank {
                                            "Enter an `owner/repo` slug or keyword above to inspect code, commits & PRs directly on Stage."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    SceneType.WEB_RESEARCH -> {
                        var webQuery by remember { mutableStateOf("") }
                        LaunchedEffect(stageDictationRevision) {
                            if (stageDictationRevision > 0 && activeScene.scene == SceneType.WEB_RESEARCH) {
                                webQuery = stageDictatedText
                            }
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("stage_scene_web_research")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Security, contentDescription = null, tint = EmeraldHealthy, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (networkGate.localOnlyEnabled) {
                                        "NetworkGate Locked (0B) — Web fetching disabled."
                                    } else {
                                        "Untrusted-Data Shield Active • Extracted facts only"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (networkGate.localOnlyEnabled) EmeraldHealthy else CyanTertiary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = webQuery,
                                    onValueChange = { webQuery = it },
                                    placeholder = { Text("Topic or https:// URL to synthesize...") },
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null, tint = CyanTertiary) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("stage_web_search_input")
                                )
                                Button(
                                    onClick = {
                                        val clean = webQuery.trim()
                                        if (clean.isNotEmpty()) {
                                            webQuery = ""
                                            onUiEvent(UiEvent.RunWebResearch(clean))
                                        }
                                    },
                                    enabled = !webState.isLoading && webQuery.isNotBlank() && !networkGate.localOnlyEnabled,
                                    colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_web_run_button")
                                ) {
                                    Icon(Icons.Rounded.Search, contentDescription = "Run web research")
                                }
                            }

                            if (webState.isLoading) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            webState.error?.let { err ->
                                Text(err, style = MaterialTheme.typography.bodySmall, color = AmberSecondary)
                            }
                            val res = webState.lastResult
                            if (res != null) {
                                val sanitizedBody = SarahToolRegistry.wrapUntrustedData(res.sourceUrl, res.summaryText)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = atmosphere.surfaceElevated,
                                    border = BorderStroke(1.dp, atmosphere.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = res.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = atmosphere.accentPrimary
                                        )
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusPill(label = "${res.fetchMs}ms", color = CyanTertiary)
                                            webState.lastRefinement?.let { ref ->
                                                StatusPill(label = "+${ref.triplesLearned} KG Triples", color = EmeraldHealthy)
                                            }
                                        }
                                        Text(
                                            text = sanitizedBody.take(700),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        OutlinedButton(
                                            onClick = { onShareText("${res.title}\n${res.sourceUrl}\n\n${res.summaryText}") },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Share Research Brief")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SceneType.FILES -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("stage_scene_files")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onOpenFilePicker,
                                    colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_files_pick_button")
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Read Device File")
                                }
                                OutlinedButton(
                                    onClick = {
                                        onUiEvent(
                                            UiEvent.CreateQuickNote(
                                                title = "sarah_brief_${System.currentTimeMillis() % 1000}",
                                                body = "# Sarah Field Note\n\nThermal: ${thermalState.compactSummary()}\nKG Links: ${knowledgeTriples.size}\n"
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_files_create_note_button")
                                ) {
                                    Text("New Brief (.md)")
                                }
                            }

                            if (workspaceFiles.isEmpty() && storageState.indexedFiles.isEmpty()) {
                                Text(
                                    text = "No files in your Stage workspace yet. Pick a device document or ask Sarah to generate one.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    workspaceFiles.take(6).forEach { file ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = atmosphere.surfaceElevated,
                                            border = BorderStroke(1.dp, atmosphere.border),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = CyanTertiary, modifier = Modifier.size(18.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = file.fileName,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${file.formatBadge} • ${file.sizeBytes} B",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onShareFileArtifact(file) },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(Icons.Rounded.Share, contentDescription = "Share ${file.fileName}")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SceneType.CAMERA -> {
                        val latest = liveVisionState.latestResult
                        val context = LocalContext.current
                        val lifecycleOwner = LocalLifecycleOwner.current
                        val scope = rememberCoroutineScope()
                        val hasCameraPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED

                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("stage_scene_camera")
                        ) {
                            if (hasCameraPermission && cameraVisionPipeline != null) {
                                var previewView by remember { mutableStateOf<PreviewView?>(null) }
                                var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

                                DisposableEffect(cameraVisionPipeline) {
                                    onDispose {
                                        runCatching { boundProvider?.unbindAll() }
                                        cameraVisionPipeline.resetSession()
                                    }
                                }

                                LaunchedEffect(previewView, lifecycleOwner, cameraVisionPipeline) {
                                    val view = previewView ?: return@LaunchedEffect
                                    runCatching {
                                        val future = ProcessCameraProvider.getInstance(context)
                                        future.addListener({
                                            runCatching {
                                                val provider = future.get()
                                                boundProvider = provider
                                                val preview = Preview.Builder().build().also {
                                                    it.surfaceProvider = view.surfaceProvider
                                                }
                                                val analysis = cameraVisionPipeline.createImageAnalysis(scope)
                                                provider.unbindAll()
                                                provider.bindToLifecycle(
                                                    lifecycleOwner,
                                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                                    preview,
                                                    analysis
                                                )
                                            }
                                        }, ContextCompat.getMainExecutor(context))
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (stageState.isExpanded) 280.dp else 170.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(atmosphere.bgBase)
                                ) {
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
                                    if (latest != null && latest.detectedObjects.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(8.dp)
                                        ) {
                                            latest.detectedObjects.take(3).forEach { obj ->
                                                StatusPill(
                                                    label = "${obj.label} ${(obj.confidence * 100).toInt()}%",
                                                    color = CyanTertiary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (latest != null) {
                                Text(
                                    text = latest.vision.sceneClassification,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = atmosphere.accentPrimary
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill(label = "Frames ${liveVisionState.framesProcessed}", color = CyanTertiary)
                                    StatusPill(label = "Hebbian x${liveVisionState.hebbianConsolidations}", color = EmeraldHealthy)
                                    StatusPill(label = "KG +${liveVisionState.totalKgTriplesIngested}", color = AmberSecondary)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    latest.vision.dominantColors.take(4).forEach { swatch ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            val parsedColor = runCatching {
                                                Color(android.graphics.Color.parseColor(swatch.hex))
                                            }.getOrDefault(CyanTertiary)
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(parsedColor)
                                            )
                                            Text(swatch.name, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "CameraX on-device object recognition & Knowledge Graph pipeline ready.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onLaunchCameraOverlay,
                                    colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("stage_camera_launch_button")
                                ) {
                                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (hasCameraPermission) "Full Vision Overlay" else "Open Camera Lens")
                                }
                                if (latest != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onUiEvent(
                                                UiEvent.AskSarah(
                                                    "Analyze what you observed: ${latest.vision.sceneClassification} (${latest.visualDescriptorPrompt})"
                                                )
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Text("Ask About View")
                                    }
                                }
                            }
                        }
                    }

                    SceneType.DIAGNOSTICS -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("stage_scene_diagnostics")
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusPill(
                                    label = thermalState.compactSummary(),
                                    color = if (thermalState.severity >= ThermalSeverity.SEVERE) MaterialTheme.colorScheme.error else EmeraldHealthy
                                )
                                StatusPill(
                                    label = thermalState.hardware.isaVariant,
                                    color = CyanTertiary
                                )
                                StatusPill(
                                    label = if (networkGate.localOnlyEnabled) "NetworkGate: 0 B (LOCKED)" else "Out Today: ${networkGate.totalBytesSentToday} B",
                                    color = if (networkGate.localOnlyEnabled) EmeraldHealthy else AmberSecondary
                                )
                            }

                            if (networkGate.localOnlyEnabled) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = EmeraldHealthy.copy(alpha = 0.10f),
                                    border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("stage_diagnostics_auth_exception_note")
                                ) {
                                    Text(
                                        text = NetworkGate.AUTH_TOKEN_REFRESH_EXCEPTION_NOTE,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                                if (!voiceState.privacyNotice.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = AmberSecondary.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.40f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("stage_diagnostics_speech_notice")
                                    ) {
                                        Text(
                                            text = voiceState.privacyNotice,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AmberSecondary,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }

                            stageState.energyFootprint?.let { footprint ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = atmosphere.surfaceElevated.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("stage_energy_footprint_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Eco Compute Telemetry • ${footprint.localReflexSharePercent}% Local Reflex",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = EmeraldHealthy
                                        )
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "Last Turn: %.2f mWh • Session: %.2f mWh",
                                                footprint.estimatedTurnMilliWattHours,
                                                footprint.sessionTotalMilliWattHours
                                            ),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                        )
                                        Text(
                                            text = footprint.sustainabilityGuidance,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            // Real observed latency sparkline Canvas
                            if (latencyHistoryMs.size >= 2) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = atmosphere.surfaceElevated.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, atmosphere.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        val lastMs = latencyHistoryMs.lastOrNull()?.toInt() ?: 0
                                        Text(
                                            text = "Observed Turn Latency Sparkline (latest ${lastMs}ms)",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = CyanTertiary
                                        )
                                        Canvas(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(42.dp)
                                        ) {
                                            val maxVal = (latencyHistoryMs.maxOrNull() ?: 1f).coerceAtLeast(10f)
                                            val minVal = (latencyHistoryMs.minOrNull() ?: 0f)
                                            val span = (maxVal - minVal).coerceAtLeast(1f)
                                            val stepX = size.width / (latencyHistoryMs.size - 1).coerceAtLeast(1)
                                            val path = Path()
                                            latencyHistoryMs.forEachIndexed { idx, v ->
                                                val x = idx * stepX
                                                val normY = 1f - ((v - minVal) / span).coerceIn(0f, 1f)
                                                val y = 6.dp.toPx() + normY * (size.height - 12.dp.toPx())
                                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                                drawCircle(
                                                    color = atmosphere.accentPrimary,
                                                    radius = 3.dp.toPx(),
                                                    center = Offset(x, y)
                                                )
                                            }
                                            drawPath(
                                                path = path,
                                                color = CyanTertiary,
                                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                                            )
                                        }
                                    }
                                }
                            }

                            benchReport?.let { rep ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = atmosphere.surfaceElevated.copy(alpha = 0.9f),
                                    border = BorderStroke(1.dp, atmosphere.border)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        rep.toSummaryLines().forEach { line ->
                                            Text(
                                                text = line,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            if (v2ActionLog.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = atmosphere.surfaceElevated.copy(alpha = 0.72f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "Recent Governor Actions",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CyanTertiary
                                        )
                                        v2ActionLog.take(3).forEach { entry ->
                                            Text(
                                                text = "[${entry.lane.badge}] ${entry.action} -> ${entry.outcome}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = { onUiEvent(UiEvent.RunBenchmark) },
                                enabled = !isRunningBench,
                                colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("stage_run_bench_button")
                            ) {
                                if (isRunningBench) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Benchmarking Hardware & Lane 0...")
                                } else {
                                    Icon(Icons.Rounded.Speed, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Run Real Hardware Benchmark")
                                }
                            }
                        }
                    }

                    SceneType.TIMELINE -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("stage_scene_timeline")
                        ) {
                            if (stageState.timelineItems.isEmpty()) {
                                Text(
                                    text = "No active timers or alarms. Say \"set a timer for 5 minutes\".",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                stageState.timelineItems.forEach { item ->
                                    val remainSec = ((item.targetEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
                                    val mins = remainSec / 60L
                                    val secs = remainSec % 60L
                                    val progress = if (item.totalSeconds > 0L) {
                                        (1f - remainSec.toFloat() / item.totalSeconds.toFloat()).coerceIn(0f, 1f)
                                    } else 1f
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = atmosphere.surfaceElevated,
                                        border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.4f))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                                    Icon(Icons.Rounded.Timer, contentDescription = null, tint = atmosphere.accentPrimary)
                                                    Column {
                                                        Text(item.label, style = MaterialTheme.typography.titleSmall)
                                                        Text(
                                                            text = String.format(Locale.US, "%s • %02d:%02d remaining", item.kind, mins, secs),
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                            color = CyanTertiary
                                                        )
                                                    }
                                                }
                                                TextButton(
                                                    onClick = { onUiEvent(UiEvent.CancelTimelineItem(item.id)) },
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("stage_cancel_timeline_${item.id}")
                                                ) {
                                                    Text("Cancel")
                                                }
                                            }
                                            LinearProgressIndicator(
                                                progress = { progress },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SceneType.COMPOSE -> {
                        val draft = stageState.activeDraft
                        var bodyText by remember(draft?.id) { mutableStateOf(draft?.body.orEmpty()) }
                        LaunchedEffect(stageDictationRevision) {
                            if (stageDictationRevision > 0 && activeScene.scene == SceneType.COMPOSE) {
                                bodyText = stageDictatedText
                                draft?.let { onUiEvent(UiEvent.UpdateDraftBody(it.id, stageDictatedText)) }
                            }
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("stage_scene_compose")
                        ) {
                            Text(
                                text = "Recipient: ${draft?.to ?: "Recipient"} (${draft?.channel ?: "Draft"})",
                                style = MaterialTheme.typography.labelLarge,
                                color = CyanTertiary
                            )
                            OutlinedTextField(
                                value = bodyText,
                                onValueChange = {
                                    bodyText = it
                                    if (draft != null) {
                                        onUiEvent(UiEvent.UpdateDraftBody(draft.id, it))
                                    }
                                },
                                label = { Text("Editable Message Draft") },
                                minLines = 3,
                                maxLines = 6,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stage_draft_input")
                            )
                            Button(
                                onClick = { onShareText(bodyText) },
                                colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("stage_share_draft_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Share Draft via Device")
                            }
                        }
                    }

                    SceneType.SETTINGS_INLINE -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("stage_scene_settings")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Local-Only Privacy (NetworkGate)", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (settings.localOnlyMode) "Zero outbound traffic enforced (0 B)" else "Cloud sync & web active",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.localOnlyMode,
                                    onCheckedChange = { onUiEvent(UiEvent.ToggleLocalOnly(it)) },
                                    modifier = Modifier.testTag("stage_local_only_switch")
                                )
                            }
                            Column {
                                Text(
                                    text = "Sass Cadence Level: ${settings.sassLevel}/3 (${if (settings.sassLevel == 0) "Plain Warm" else "Deadpan Wit"})",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Slider(
                                    value = settings.sassLevel.toFloat(),
                                    onValueChange = { onUiEvent(UiEvent.SetSassLevel(it.toInt())) },
                                    valueRange = 0f..3f,
                                    steps = 2,
                                    modifier = Modifier.testTag("stage_sass_slider")
                                )
                            }
                        }
                    }

                    SceneType.LEARNED -> {
                        val digest = stageState.learnedDigest
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("stage_scene_learned")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = EmeraldHealthy)
                                Text(
                                    text = digest?.headline ?: "Recent Learning Highlights",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            (digest?.bullets ?: listOf("Hebbian plasticity and Knowledge Graph updated cleanly.")).forEach { bullet ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = atmosphere.surfaceElevated,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "• $bullet",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }

                    SceneType.TABLE_CHART -> {
                        val chart = stageState.tableChart
                        var selectedDomain by remember {
                            mutableStateOf(stageState.societyReport?.domain ?: FutureSocietyDomain.TRUTH_SHIELD)
                        }
                        var societyInput by remember { mutableStateOf("") }
                        LaunchedEffect(stageDictationRevision) {
                            if (stageDictationRevision > 0 && activeScene.scene == SceneType.TABLE_CHART) {
                                societyInput = stageDictatedText
                            }
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("stage_scene_table_chart")
                        ) {
                            chart?.barValues?.forEach { (label, frac) ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelMedium)
                                        Text("${(frac * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                                    }
                                    LinearProgressIndicator(
                                        progress = { frac.coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                    )
                                }
                            }
                            chart?.rows?.forEach { row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(atmosphere.surfaceElevated.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(row.getOrElse(0) { "" }, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        row.getOrElse(1) { "" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = atmosphere.accentPrimary
                                    )
                                }
                            }

                            // Future Society Studio (Civic Truth Shield, Circular Eco, Deep Focus, Future Skills)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = atmosphere.surfaceElevated.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stage_future_society_studio")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Future Society Studio",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = CyanTertiary
                                        )
                                        StatusPill(
                                            label = stageState.clarityMode.shortBadge,
                                            color = atmosphere.accentPrimary
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FutureSocietyDomain.entries.forEach { domain ->
                                            val active = selectedDomain == domain
                                            WarmActionChip(
                                                label = domain.badge,
                                                accentColor = if (active) atmosphere.accentPrimary else CyanTertiary,
                                                onClick = { selectedDomain = domain },
                                                modifier = Modifier.testTag("society_domain_${domain.id}")
                                            )
                                        }
                                    }

                                    Text(
                                        text = selectedDomain.objective,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = societyInput,
                                            onValueChange = { societyInput = it },
                                            placeholder = {
                                                Text(
                                                    when (selectedDomain) {
                                                        FutureSocietyDomain.TRUTH_SHIELD -> "Paste a claim or URL to verify..."
                                                        FutureSocietyDomain.ECO_CIRCULAR -> "Device/product repair vs replace check..."
                                                        FutureSocietyDomain.DEEP_FOCUS_WELLBEING -> "Work goal or burnout check-in..."
                                                        FutureSocietyDomain.FUTURE_SKILLS_COACH -> "Role or skill to future-proof..."
                                                    }
                                                )
                                            },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("stage_society_input")
                                        )
                                        Button(
                                            onClick = {
                                                onUiEvent(UiEvent.RunFutureSocietyBrief(selectedDomain, societyInput))
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("stage_society_run_button")
                                        ) {
                                            Text("Run")
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CognitiveClarityMode.entries.forEach { mode ->
                                            val chosen = stageState.clarityMode == mode
                                            WarmActionChip(
                                                label = mode.label,
                                                accentColor = if (chosen) EmeraldHealthy else atmosphere.accentSecondary,
                                                onClick = { onUiEvent(UiEvent.SetClarityMode(mode)) },
                                                modifier = Modifier.testTag("stage_clarity_${mode.id}")
                                            )
                                        }
                                    }

                                    stageState.societyReport?.let { rep ->
                                        HorizontalDivider(color = atmosphere.border.copy(alpha = 0.45f))
                                        Text(
                                            text = rep.headline,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = atmosphere.accentPrimary
                                        )
                                        Text(
                                            text = rep.verdict,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusPill(label = rep.poweredBy, color = CyanTertiary)
                                            StatusPill(
                                                label = "Prov #${rep.provenance.artifactHashShort}",
                                                color = EmeraldHealthy
                                            )
                                        }
                                        rep.verifiedClaims.take(2).forEach { claim ->
                                            Text("✓ $claim", style = MaterialTheme.typography.labelSmall, color = EmeraldHealthy)
                                        }
                                        rep.watchouts.take(2).forEach { warn ->
                                            Text("! $warn", style = MaterialTheme.typography.labelSmall, color = AmberSecondary)
                                        }
                                        rep.actionSteps.take(2).forEach { step ->
                                            Text("→ $step", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SceneType.PROGRESS -> {
                        val prog = stageState.progressData
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("stage_scene_progress")
                        ) {
                            Text(prog?.stepLabel ?: "Executing task...", style = MaterialTheme.typography.bodyMedium)
                            if (prog?.indeterminate == true) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(
                                    progress = { (prog?.progress ?: 0.5f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    SceneType.RESULT_CARD, SceneType.ORB -> {
                        val card = stageState.resultCard
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("stage_scene_result_card")
                        ) {
                            Text(
                                text = card?.headline ?: activeScene.subtitle.ifBlank { "Summary" },
                                style = MaterialTheme.typography.titleSmall,
                                color = atmosphere.accentPrimary
                            )
                            Text(
                                text = card?.body ?: "No details recorded yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            OutlinedButton(
                                onClick = { onShareText(card?.shareText ?: activeScene.title) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share Summary")
                            }
                        }
                    }
                }
            }

            StageVoiceInputDock(
                activeScene = activeScene.scene,
                atmosphere = atmosphere,
                voiceState = voiceState,
                voiceInteractionPipeline = voiceInteractionPipeline,
                activeDraftId = stageState.activeDraft?.id,
                activeDraftBody = stageState.activeDraft?.body.orEmpty(),
                onDictateToSceneField = { dictated ->
                    stageDictatedText = dictated
                    stageDictationRevision += 1
                },
                onRouteSceneEvent = onUiEvent,
                onSubmitNaturalLanguage = onSubmitNaturalLanguage
            )
        }
    }
}
