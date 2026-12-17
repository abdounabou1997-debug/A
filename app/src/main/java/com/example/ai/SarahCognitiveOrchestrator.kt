package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.core.security.SarahCryptoManager
import com.example.core.security.SarahPreferences
import com.example.core.security.SarahSettingsState
import com.example.data.cloud.SarahCloudRepository
import com.example.data.local.AuditLogEntity
import com.example.data.local.IncidentAlertEntity
import com.example.data.local.LearningNoticeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.example.data.local.SkillEvolutionEntity
import com.example.data.local.SkillNodeEntity
import com.example.data.sync.ConflictResolutionStrategy
import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncSummary
import com.example.integrations.GitHubContentDto
import com.example.integrations.GitHubIntegrationTool
import com.example.integrations.GitHubIssuesReport
import com.example.integrations.GitHubMonitorService
import com.example.integrations.GitHubProjectActivityService
import com.example.integrations.GitHubPullRequestActivitySummary
import com.example.integrations.GitHubRepoDto
import com.example.integrations.GitHubService
import com.example.integrations.GitHubWorkspaceActivityModule
import com.example.integrations.GitHubWorkspaceActivitySnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.example.integrations.IndexedStorageFile
import com.example.integrations.RepositoryBrowseSnapshot
import com.example.integrations.RepositoryFileAnalysis
import com.example.integrations.StorageIndexer
import com.example.integrations.WebRefinementReport
import com.example.integrations.WebResearchService
import com.example.integrations.WebResearchTool
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import java.util.Locale
import java.util.UUID

data class SarahChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val expert: CognitiveExpert = CognitiveExpert.EMPATHIC_CHAT,
    val confidence: Float = 0f,
    val toolTraces: List<String> = emptyList(),
    val latencyMs: Long = 0L,
    val feedbackGiven: Boolean? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val prosodyPitch: Float = 0.87f,
    val prosodySpeechRate: Float = 0.94f,
    val terminalBlock: TerminalExecutionBlock? = null,
    val fileArtifact: com.example.integrations.SarahFileArtifact? = null,
    val inferenceLane: com.example.ai.v2.InferenceLane = com.example.ai.v2.InferenceLane.LANE_1_FAST,
    val prosodySpokenText: String = text,
    val provenanceTag: String? = null
)

sealed interface SarahStreamUpdate {
    data class Trace(val step: String) : SarahStreamUpdate
    data class Token(val accumulatedText: String) : SarahStreamUpdate
    data class Complete(val message: SarahChatMessage) : SarahStreamUpdate
}

class SarahCognitiveOrchestrator(
    private val context: Context,
    private val db: SarahDatabase,
    private val cloud: SarahCloudRepository,
    private val prefs: SarahPreferences,
    val installer: SarahModelInstaller = SarahModelInstaller(context),
    val neuralRepository: NeuralStateRepository = NeuralStateRepository(db.neuralStateDao()),
    val batteryUsageService: BatteryUsageService = BatteryUsageService(context).also {
        BatteryUsageService.setActiveInstance(it)
    },
    val neuralEngine: SarahNeuralEngine = SarahNeuralEngine(
        installer = installer,
        neuralRepository = neuralRepository,
        batteryUsageService = batteryUsageService
    ),
    val gitHubService: GitHubService = GitHubService(),
    val gitHubIntegrationTool: GitHubIntegrationTool = GitHubIntegrationTool(gitHubService),
    val gitHubActivityService: GitHubProjectActivityService = GitHubProjectActivityService(gitHubService),
    val gitHubMonitorService: GitHubMonitorService = GitHubMonitorService(
        context = context,
        db = db,
        prefs = prefs,
        activityService = gitHubActivityService,
        neuralEngine = neuralEngine
    ),
    val gitHubWorkspaceActivityModule: GitHubWorkspaceActivityModule = GitHubWorkspaceActivityModule(gitHubService),
    val webResearchTool: WebResearchTool = WebResearchTool(),
    val webService: WebResearchService = WebResearchService(webResearchTool),
    val storageIndexer: StorageIndexer = StorageIndexer(context),
    val dataSyncManager: DataSyncManager = DataSyncManager(
        db = db,
        cloud = cloud,
        installer = installer,
        encodeVector64Csv = { txt -> neuralEngine.compressTo64Csv(neuralEngine.encode(txt)) },
        onWeightsUpdatedFromCloud = { neuralEngine.ensureInitialized() },
        exportAssociations = { neuralEngine.exportLearnedAssociations() },
        importAssociations = { triples, ngrams -> neuralEngine.importLearnedAssociations(triples, ngrams) }
    ),
    val snapshotManager: NeuralSnapshotManager = NeuralSnapshotManager(
        context = context,
        db = db,
        neuralRepository = neuralRepository,
        neuralEngine = neuralEngine,
        installer = installer
    ),
    val sensorAffectPredictor: SensorAffectPredictor = SensorAffectPredictor(context),
    val englishLexiconLearner: EnglishLexiconLearner = EnglishLexiconLearner(context),
    val personalityDriver: PersonalityDriver = PersonalityDriver(),
    val sandboxedTerminal: SandboxedSystemTerminal = SandboxedSystemTerminal(context),
    val quantumThinkingEngine: com.example.ai.quantum.QuantumThinkingEngine = com.example.ai.quantum.QuantumThinkingEngine(),
    val humanInteractiveEngine: HumanInteractiveEngine = HumanInteractiveEngine(),
    val voicePersonalityEngine: DynamicVoicePersonalityEngine = DynamicVoicePersonalityEngine(),
    val controllerHub: com.example.controller.DualShock4ControllerHub = com.example.controller.DualShock4ControllerHub.getOrCreate(context),
    val controllerSyncManager: com.example.controller.ControllerProfileSyncManager =
        com.example.controller.ControllerProfileSyncManager(
            dao = db.controllerProfileDao(),
            cloud = cloud
        )
) {

    val appContext: Context
        get() = context.applicationContext

    val monitorScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Sarah v2 Hybrid Architecture Components
    val thermalGovernor = com.example.ai.v2.ThermalGovernor(context)
    val networkGate = com.example.ai.v2.NetworkGate.shared
    val v2ActionLog = com.example.ai.v2.V2ActionLog()
    val sceneDirector = com.example.ai.v2.SceneDirector()
    val hybridLlmAdapter = com.example.ai.v2.OnDeviceHybridLlmAdapter(neuralEngine, thermalGovernor)
    val benchRunner = com.example.ai.v2.SarahBenchRunner(neuralEngine, thermalGovernor)
    val hybridCognitiveEngine = com.example.ai.v2.HybridCognitiveEngine(thermalGovernor, networkGate, v2ActionLog)
    val geminiHybridBrain = com.example.ai.v2.SarahGeminiHybridBrain(networkGate)
    val futureSocietyEngine = com.example.ai.v2.FutureSocietyEngine(geminiHybridBrain, networkGate)
    val appsCliEngine = com.example.appscli.SarahAppsCliEngine(context)
    val shortcutSyncManager = com.example.shortcuts.CommandShortcutSyncManager(
        dao = db.commandShortcutDao(),
        cloud = cloud
    )
    val shortcutEngine = com.example.shortcuts.CommandShortcutEngine(shortcutSyncManager)
    val facePoseEstimator: com.example.headtracking.FacePoseEstimator = com.example.headtracking.MlKitFacePoseEstimator()
    val headGazeController: com.example.headtracking.HeadGazeNavigationController =
        com.example.headtracking.HeadGazeNavigationController(
            sink = com.example.headtracking.DualShock4HeadGazeSink(controllerHub),
            onConfigChanged = { cfg ->
                monitorScope.launch {
                    prefs.saveHeadTrackingConfig(cfg)
                }
            }
        )

    fun createShortcutExecutionEnvironment(): com.example.shortcuts.ShortcutExecutionEnvironment {
        return com.example.shortcuts.ShortcutExecutionEnvironment(
            executeAppsCli = { command, confirmed ->
                val effectiveCmd = if (confirmed && !command.contains("--confirm")) {
                    "$command --confirm"
                } else {
                    command
                }
                appsCliEngine.execute(effectiveCmd, fromAiTool = false)
            },
            dispatchLaunchIntent = { intent, summary, chooserTitle ->
                dispatchAppsCliLaunchIntent(intent, summary, chooserTitle)
            },
            executeTerminal = { uid, command ->
                executeTerminalCommand(uid, command)
            },
            executeAskSarah = { uid, prompt ->
                var finalReply = ""
                respondStreaming(
                    userId = uid,
                    query = prompt,
                    attachedBitmap = null,
                    viaVoice = false,
                    allowShortcutMatch = false
                ).collect { upd ->
                    if (upd is SarahStreamUpdate.Complete) {
                        finalReply = upd.message.text
                    }
                }
                finalReply.ifBlank { "Completed ask step." }
            },
            setLocalOnlyMode = { enabled ->
                prefs.setLocalOnlyMode(enabled)
                networkGate.setLocalOnly(enabled)
            },
            recordAudit = { uid, action, pipeline, detail, status, latencyMs ->
                recordAudit(uid, action, pipeline, detail, status, latencyMs)
            }
        )
    }

    @Volatile
    private var pendingTerminalAppsCliCommand: String? = null

    private val appsCliToolNames = setOf(
        "apps_discover",
        "apps_control",
        "screen_inspect",
        "screen_interact",
        "notifications_cli"
    )

    /** Tools whose own result sentence is the answer (calculator, converter, builds, shell, system hand-offs). */
    private val resultReplyToolNames = setOf(
        "navigate", "compose_email", "open_url", "open_settings", "calculate", "convert_units",
        "create_event", "github_build", "github_runs", "shell_exec", "flashlight"
    )

    @Volatile
    private var agentApproval: kotlinx.coroutines.CompletableDeferred<Boolean>? = null

    @Volatile
    private var agentApprovalCall: com.example.ai.v2.ValidatedToolCall? = null

    /**
     * Resolves an approval the agent loop is waiting on (Approve/Deny on the card, or "yes"/"no").
     * Returns true if the agent was waiting, so callers must not also execute the tool themselves.
     */
    fun resolveAgentApproval(approved: Boolean): Boolean {
        val waiting = agentApproval ?: return false
        return waiting.complete(approved)
    }

    private fun buildAgentApprover() = com.example.ai.agent.AgentApprover { request ->
        val decision = kotlinx.coroutines.CompletableDeferred<Boolean>()
        agentApproval = decision
        agentApprovalCall = request.call
        sceneDirector.showConfirmation(
            com.example.ai.v2.PendingToolConfirmation(
                call = request.call,
                humanSummary = request.summary,
                riskNote = "Agent \u2022 ${request.risk}. Tap Approve, or say 'yes'."
            )
        )
        try {
            kotlinx.coroutines.withTimeout(180_000L) { decision.await() }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            false
        } finally {
            agentApproval = null
            agentApprovalCall = null
            sceneDirector.clearConfirmation()
        }
    }

    private val _toolAndroidIntents = MutableSharedFlow<com.example.ai.v2.ToolExecutionOutcome>(extraBufferCapacity = 8)
    val toolAndroidIntents = _toolAndroidIntents.asSharedFlow()

    fun isNetworkOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun bootstrapForUser(userId: String): ModelWorkspaceMetrics {
        val metrics = neuralEngine.ensureInitialized()
        runCatching { gitHubMonitorService.syncFromPreferences() }
        runCatching {
            val savedSettings = prefs.settingsFlow.first()
            val savedMode = runCatching {
                PersonalityContextMode.valueOf(savedSettings.personalityContextMode)
            }.getOrDefault(PersonalityContextMode.CASUAL_SARCASM)
            personalityDriver.setContextMode(savedMode)
            voicePersonalityEngine.onContextModeChanged(
                mode = savedMode,
                adultModeUnlocked = savedSettings.stealthDarkMode && savedSettings.adultModeVerified
            )
            val profiles = controllerSyncManager.ensureSeeded(
                userId = userId,
                activeProfileIdHint = savedSettings.activeControllerProfileId
            )
            profiles.firstOrNull { it.isActive }?.let { controllerHub.updateProfile(it) }
            controllerHub.setOfflineMode(savedSettings.ds4OfflineMode || savedSettings.localOnlyMode)
            controllerHub.setLowBatteryThreshold(savedSettings.ds4LowBatteryThreshold)
            networkGate.setLocalOnly(savedSettings.localOnlyMode)
            thermalGovernor.sampleNow()
            if (savedSettings.persistedStageJson.isNotBlank()) {
                sceneDirector.restoreSnapshotJson(savedSettings.persistedStageJson)
            }
            headGazeController.applyConfig(savedSettings.headTrackingConfig, notifyPersistence = false)
        }
        runCatching { shortcutSyncManager.ensureSeeded(userId) }
        val existingSkills = db.skillDao().getSkillsSnapshot(userId)
        if (existingSkills.isEmpty()) {
            val seedSkills = listOf(
                SkillNodeEntity(
                    id = "skill_coding_ast",
                    userId = userId,
                    name = "Kotlin & GitHub Inspector",
                    domain = "Coding",
                    proficiency = 0.78,
                    usageCount = 1L,
                    promptTemplate = "Inspect repo files, trace symbols, propose clean refactors.",
                    version = 1L
                ),
                SkillNodeEntity(
                    id = "skill_web_synth",
                    userId = userId,
                    name = "Live Web Synthesis",
                    domain = "Research",
                    proficiency = 0.72,
                    usageCount = 1L,
                    promptTemplate = "Fetch live HTML/API abstracts, strip noise, extract KG triples.",
                    version = 1L
                ),
                SkillNodeEntity(
                    id = "skill_saf_indexer",
                    userId = userId,
                    name = "SAF Storage Indexing",
                    domain = "Storage",
                    proficiency = 0.74,
                    usageCount = 1L,
                    promptTemplate = "Read permitted SAF files safely into 384-d semantic vectors.",
                    version = 1L
                ),
                SkillNodeEntity(
                    id = "skill_vision_sobel",
                    userId = userId,
                    name = "On-Device Vision Telemetry",
                    domain = "Multimodal",
                    proficiency = 0.69,
                    usageCount = 1L,
                    promptTemplate = "Analyze palette, Sobel edge density, contrast, and scene layout.",
                    version = 1L
                ),
                SkillNodeEntity(
                    id = "skill_empathic_wit",
                    userId = userId,
                    name = "Max Black Deadpan & Real-Talk",
                    domain = "Companion",
                    proficiency = 0.88,
                    usageCount = 1L,
                    promptTemplate = "Channel Max Black's sharp Brooklyn sarcasm, husky alto timing, and fierce loyalty.",
                    version = 1L
                ),
                SkillNodeEntity(
                    id = "skill_english_pragmatics",
                    userId = userId,
                    name = "English Pragmatics & Idiom Mastery",
                    domain = "Language",
                    proficiency = 0.76,
                    usageCount = 1L,
                    promptTemplate = "Continuously learn English words, idioms, and context-matched vocal delivery cues.",
                    version = 1L
                )
            )
            seedSkills.forEach { db.skillDao().upsertSkill(it) }
            db.opsDao().insertNotice(
                LearningNoticeEntity(
                    userId = userId,
                    title = "Sarah-Neural v1 Installed Locally",
                    summary = "I unpacked my 384-d semantic encoder, trainable MLP weights, and Knowledge Graph into ${metrics.installedPath} (${metrics.totalBytes / 1024} KB). Ready to learn from you!",
                    metricDelta = "${metrics.parameterCount} params"
                )
            )
            recordAudit(
                userId = userId,
                action = "MODEL_INSTALL",
                pipeline = "LOCAL",
                detail = "Initialized Sarah-Neural v1 (${metrics.totalBytes} bytes) at ${metrics.installedPath}",
                status = "SUCCESS",
                latencyMs = 18L
            )
        }
        return metrics
    }

    fun respondStreaming(
        userId: String,
        query: String,
        attachedBitmap: Bitmap? = null,
        viaVoice: Boolean = false,
        recentHistory: List<Pair<Boolean, String>> = emptyList(),
        allowShortcutMatch: Boolean = true
    ): Flow<SarahStreamUpdate> = flow {
        val startMs = System.currentTimeMillis()
        val settings = prefs.settingsFlow.first()
        val traces = mutableListOf<String>()
        val online = !settings.localOnlyMode && isNetworkOnline()
        if (settings.localOnlyMode) {
            traces.add("Local-Only Privacy")
        }

        emit(SarahStreamUpdate.Trace("Fusing hardware sensors & cadence kinematics..."))
        val affectSnapshot = sensorAffectPredictor.recordInteractionCadence(query)
        val adultModeUnlocked = settings.stealthDarkMode && settings.adultModeVerified
        traces.add("Affect: ${affectSnapshot.state.shortBadge}")
        if (adultModeUnlocked) {
            traces.add("18+ Dark Mode")
        }

        // Sandboxed Terminal Interception directly inside Chat (!cmd, /run cmd, exec: cmd, etc.)
        val chatTerminalCmd = if (attachedBitmap == null) sandboxedTerminal.extractChatCommand(query) else null
        if (chatTerminalCmd != null) {
            emit(SarahStreamUpdate.Trace("Executing in Sandboxed Terminal (/sandbox)..."))
            val cmdStart = System.currentTimeMillis()
            val block = if (sandboxedTerminal.isLocalSystemCommand(chatTerminalCmd)) {
                sandboxedTerminal.execute(chatTerminalCmd)
            } else {
                val (out, code) = executeTerminalCommand(userId, chatTerminalCmd)
                TerminalExecutionBlock(
                    command = chatTerminalCmd,
                    output = out,
                    exitCode = code,
                    durationMs = (System.currentTimeMillis() - cmdStart).coerceAtLeast(1L),
                    workingDir = SandboxedSystemTerminal.VIRTUAL_SANDBOX_PATH,
                    isBlocked = code == 2 || code == 126,
                    blockedReason = if (code == 2 || code == 126) out else null
                )
            }
            val terminalVoice = voicePersonalityEngine.resolveProfile(
                contextMode = personalityDriver.state.value.activeContextMode,
                weights = personalityDriver.state.value.effectiveWeights,
                affect = affectSnapshot,
                isTerminalCommand = true,
                isCodingOrSystemExpert = true,
                adultModeUnlocked = adultModeUnlocked
            )
            traces.add("Sandbox Terminal")
            traces.add("Voice: ${terminalVoice.inflection.label}")
            traces.add(if (block.isBlocked) "EXIT BLOCKED" else "EXIT ${block.exitCode}")

            val commentary = voicePersonalityEngine.formatTerminalCommentary(
                command = chatTerminalCmd,
                exitCode = block.exitCode,
                isBlocked = block.isBlocked,
                durationMs = block.durationMs
            )

            val totalLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            recordAudit(
                userId = userId,
                action = "SANDBOX_TERMINAL_CHAT",
                pipeline = "TERMINAL",
                detail = "cmd='$chatTerminalCmd' exit=${block.exitCode} blocked=${block.isBlocked} voice=${terminalVoice.inflection.name}",
                status = if (block.isBlocked) "DENIED" else if (block.exitCode == 0) "SUCCESS" else "WARNING",
                latencyMs = totalLatency
            )

            emit(
                SarahStreamUpdate.Complete(
                    SarahChatMessage(
                        isUser = false,
                        text = commentary,
                        expert = CognitiveExpert.SYSTEM_TERMINAL,
                        confidence = if (block.exitCode == 0) 0.99f else 0.85f,
                        toolTraces = traces,
                        latencyMs = totalLatency,
                        prosodyPitch = terminalVoice.pitch,
                        prosodySpeechRate = terminalVoice.speechRate,
                        terminalBlock = block
                    )
                )
            )
            return@flow
        }

        // Command Shortcut Confirmation / Trigger Chain Interception
        if (attachedBitmap == null && allowShortcutMatch) {
            val shortcutEnv = createShortcutExecutionEnvironment()
            val pendingShortcutState = shortcutEngine.executionState.value
            if (pendingShortcutState.isPausedForConfirmation) {
                if (shortcutEngine.isConfirmationUtterance(query)) {
                    emit(SarahStreamUpdate.Trace("Resuming confirmed shortcut '${pendingShortcutState.shortcutName}'..."))
                    val resumed = shortcutEngine.approveAndResumePending(userId, shortcutEnv)
                    if (resumed != null) {
                        val reply = com.example.shortcuts.CommandShortcutEngine.formatExecutionMarkdown(resumed)
                        val totalLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        traces.add("Shortcut Resumed")
                        emit(
                            SarahStreamUpdate.Complete(
                                SarahChatMessage(
                                    isUser = false,
                                    text = reply,
                                    expert = CognitiveExpert.SYSTEM_TERMINAL,
                                    confidence = if (resumed.status == com.example.shortcuts.ShortcutExecutionStatus.COMPLETED) 0.99f else 0.88f,
                                    toolTraces = traces,
                                    latencyMs = totalLatency,
                                    prosodySpokenText = resumed.summaryMessage
                                )
                            )
                        )
                        return@flow
                    }
                } else if (shortcutEngine.isCancelUtterance(query)) {
                    val cancelled = shortcutEngine.cancelPendingShortcut(userId, shortcutEnv)
                    if (cancelled != null) {
                        val totalLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        emit(
                            SarahStreamUpdate.Complete(
                                SarahChatMessage(
                                    isUser = false,
                                    text = cancelled.summaryMessage,
                                    expert = CognitiveExpert.SYSTEM_TERMINAL,
                                    confidence = 0.95f,
                                    toolTraces = traces + "Shortcut Cancelled",
                                    latencyMs = totalLatency
                                )
                            )
                        )
                        return@flow
                    }
                }
            }

            val matchedShortcut = shortcutEngine.findEnabledMatch(userId, query)
            if (matchedShortcut != null) {
                emit(SarahStreamUpdate.Trace("Running Shortcut Chain '${matchedShortcut.name}' (${matchedShortcut.steps.size} steps)..."))
                val finalState = shortcutEngine.executeShortcut(
                    userId = userId,
                    shortcut = matchedShortcut,
                    env = shortcutEnv,
                    viaVoice = viaVoice
                )
                traces.add("Shortcut: ${matchedShortcut.name}")
                traces.add("Steps: ${finalState.stepOutcomes.size}/${matchedShortcut.steps.size}")
                val reply = com.example.shortcuts.CommandShortcutEngine.formatExecutionMarkdown(finalState)
                val totalLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                emit(
                    SarahStreamUpdate.Complete(
                        SarahChatMessage(
                            isUser = false,
                            text = reply,
                            expert = CognitiveExpert.SYSTEM_TERMINAL,
                            confidence = if (finalState.status == com.example.shortcuts.ShortcutExecutionStatus.COMPLETED) 0.99f else 0.88f,
                            toolTraces = traces,
                            latencyMs = totalLatency,
                            prosodySpokenText = finalState.summaryMessage
                        )
                    )
                )
                return@flow
            }
        }

        emit(SarahStreamUpdate.Trace("Routing via Sarah-Neural MLP (384→64→8) & v2 3-Lane Governor..."))
        val inference = neuralEngine.processInput(query)
        val effectiveExpert = if (attachedBitmap != null) CognitiveExpert.VISION_AUDIO else inference.expert
        traces.add("Expert: ${effectiveExpert.label} (${(inference.confidence * 100).toInt()}%)")

        val v2Decision = if (attachedBitmap == null) {
            hybridCognitiveEngine.routePrompt(
                query = query,
                contextMode = personalityDriver.state.value.activeContextMode,
                sassLevel = settings.sassLevel,
                userName = "Boss",
                pendingConfirmation = sceneDirector.state.value.pendingConfirmation,
                inferenceHint = inference
            )
        } else {
            null
        }

        if (v2Decision is com.example.ai.v2.LaneRouteDecision.ReflexHandled) {
            v2Decision.timelineItem?.let { sceneDirector.addTimelineItem(it, openScene = true) }
            v2Decision.draftItem?.let { sceneDirector.showDraft(it) }
            v2Decision.pendingConfirmation?.let { sceneDirector.showConfirmation(it) }
            v2Decision.sceneToOpen?.let {
                if (v2Decision.pendingConfirmation == null &&
                    v2Decision.timelineItem == null &&
                    v2Decision.draftItem == null
                ) {
                    sceneDirector.open(it)
                }
            }
            var toolReplyOverride: String? = null
            if (v2Decision.toolCall != null && v2Decision.pendingConfirmation == null &&
                v2Decision.toolCall == agentApprovalCall && resolveAgentApproval(true)
            ) {
                toolReplyOverride = "Approved. Carrying on."
            } else if (v2Decision.toolCall != null && v2Decision.pendingConfirmation == null) {
                val execOut = executeApprovedV2Tool(userId, v2Decision.toolCall)
                val executedToolName = v2Decision.toolCall.tool.name
                if (executedToolName in appsCliToolNames) {
                    toolReplyOverride = stripUntrustedDelimitersForDisplay(execOut)
                } else if (executedToolName in resultReplyToolNames) {
                    toolReplyOverride = execOut
                }
            }
            val rawReply = toolReplyOverride ?: v2Decision.immediateReply
            val cleanVisible = com.example.ai.v2.ProsodyPlanParser.stripMarkers(rawReply)
            val totalLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            traces.add(v2Decision.trace)
            emit(
                SarahStreamUpdate.Complete(
                    SarahChatMessage(
                        isUser = false,
                        text = cleanVisible,
                        expert = effectiveExpert,
                        confidence = 0.96f,
                        toolTraces = traces,
                        latencyMs = totalLatency,
                        inferenceLane = v2Decision.lane,
                        prosodySpokenText = rawReply
                    )
                )
            )
            return@flow
        }

        val contextAnalysis = MaxBlackPersonaEngine.analyzeContext(
            query = query,
            expert = effectiveExpert,
            affect = affectSnapshot,
            adultModeUnlocked = adultModeUnlocked
        )
        val learnedEnglishCount = englishLexiconLearner.learnFromUtterance(
            text = query,
            subject = contextAnalysis.subject,
            seriousness = contextAnalysis.seriousness,
            need = contextAnalysis.need,
            emotion = affectSnapshot.state
        )
        val contextualExpression = englishLexiconLearner.selectContextualExpression(
            subject = contextAnalysis.subject,
            seriousness = contextAnalysis.seriousness,
            need = contextAnalysis.need,
            emotion = affectSnapshot.state
        )
        if (learnedEnglishCount > 0) {
            traces.add("English +$learnedEnglishCount expr")
        }

        // 0.5 Advanced Quantum Thinking Pass (Grover Amplitude Amplification + Adaptive System-1/2 Compute)
        val quantumThought = quantumThinkingEngine.think(
            query = query,
            embedding384 = inference.embedding384,
            expertDistribution = inference.expertDistribution,
            matchedFacts = inference.matchedGraphFacts,
            personalityWeights = personalityDriver.state.value.effectiveWeights,
            batterySnapshot = batteryUsageService.state.value
        )
        traces.add("Quantum: ${quantumThought.profileUsed.label} (${quantumThought.dominantSkill.label})")

        // 1. Retrieve relevant offline Room memories via 64-d Cosine + Quantum Phase Interference
        emit(SarahStreamUpdate.Trace("Querying Room semantic memory & Knowledge Graph..."))
        val allMemories = db.memoryDao().getMemoriesSnapshot(userId)
        val queryWords = neuralEngine.tokenizeWords(query).toSet()
        val queryPhase = (query.hashCode().toDouble() % 628.0) / 100.0
        val recalledMemories = allMemories.map { mem ->
            val cos = neuralEngine.cosineSimilarityCsv(inference.embedding384, mem.vectorCsv)
            val memWords = neuralEngine.tokenizeWords(mem.content).toSet()
            val lex = if (queryWords.isNotEmpty()) queryWords.intersect(memWords).size.toFloat() / queryWords.size else 0f
            val classical = (cos * 0.65f) + (lex * 0.35f) + (mem.importance.toFloat() * 0.1f)
            val score = quantumThinkingEngine.computeQuantumMemoryScore(classical, queryPhase, mem.importance)
            mem to score
        }.filter { it.second > 0.18f }
            .sortedByDescending { it.second }
            .take(3)

        if (recalledMemories.isNotEmpty()) {
            traces.add("Memory hits: ${recalledMemories.size}")
        }

        // 2. Vision pipeline if bitmap attached
        var visionSection: String? = null
        if (attachedBitmap != null) {
            emit(SarahStreamUpdate.Trace("Running Sobel edge & color-cluster vision pipeline..."))
            val vision = SarahVisionAnalyzer.analyzeBitmap(attachedBitmap)
            visionSection = vision.summaryNarrative
            traces.add("Vision: ${vision.sceneClassification}")
            persistMemory(
                userId = userId,
                content = "Visual observation (${vision.aspectLabel}): ${vision.sceneClassification}. Colors: ${vision.dominantColors.joinToString { it.name }}",
                source = "vision",
                tags = listOf("vision", "camera"),
                importance = 0.78
            )
            recordAudit(
                userId = userId,
                action = "VISION_ANALYZE",
                pipeline = "VISION",
                detail = "Analyzed ${vision.width}x${vision.height} frame (${vision.sceneClassification})",
                status = "SUCCESS",
                latencyMs = System.currentTimeMillis() - startMs
            )
        }

        // 3. Tool Dispatch: Web Research
        var webSection: String? = null
        val urlMatch = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE).find(query)
        val wantsWeb = effectiveExpert == CognitiveExpert.WEB_RESEARCH ||
            urlMatch != null ||
            query.lowercase(Locale.US).startsWith("research ") ||
            query.lowercase(Locale.US).startsWith("search ")
        if (wantsWeb && attachedBitmap == null) {
            if (!settings.allowWebResearch) {
                traces.add("Web Research blocked by Security Policy")
                recordAudit(userId, "WEB_ACCESS_DENIED", "SECURITY", "Web research blocked by capability toggle", "DENIED", 2L)
            } else if (!online) {
                traces.add("Offline: using local memory & KG")
                recordIncident(userId, "INFO", "WebPipeline", "Offline mode active; web query fell back to local Sarah-Neural memory.", "FLUSH_SYNC_QUEUE")
            } else {
                emit(SarahStreamUpdate.Trace("Fetching & parsing live web intelligence via WebResearchTool..."))
                val targetInput = if (urlMatch != null) {
                    urlMatch.value
                } else {
                    query.replace(Regex("^(search|research|web|lookup)\\s+", RegexOption.IGNORE_CASE), "").trim().ifBlank { query }
                }
                webResearchTool.fetchAndRefine(targetInput, neuralEngine).onSuccess { report ->
                    val web = report.researchResult
                    traces.add("Web: ${web.title.take(28)} (${web.fetchMs}ms, +${report.triplesLearned} KG)")
                    webSection = "**Live Web Research — ${web.title}**\nSource: ${web.sourceUrl}\n\n${web.summaryText.take(900)}"
                    persistMemory(
                        userId = userId,
                        content = "Web [${web.title}]: ${web.summaryText.take(1200)}",
                        source = "web",
                        tags = listOf("web", "research"),
                        importance = 0.85
                    )
                    recordAudit(
                        userId = userId,
                        action = "WEB_FETCH_REFINE",
                        pipeline = "WEB",
                        detail = "Refined ${web.sourceUrl} (+${report.triplesLearned} triples, loss ${"%.4f".format(Locale.US, report.lossBefore)}->${"%.4f".format(Locale.US, report.lossAfter)})",
                        status = "SUCCESS",
                        latencyMs = web.fetchMs
                    )
                }.onFailure { err ->
                    traces.add("Web error: ${err.localizedMessage?.take(24)}")
                    recordAudit(userId, "WEB_FETCH_ERR", "WEB", err.localizedMessage ?: "Fetch failed", "ERROR", 10L)
                }
            }
        }

        // 4. Tool Dispatch: GitHub (Repo Search, Issues, Pull Request Activity, & Code Inspection)
        var githubSection: String? = null
        val lowerQuery = query.lowercase(Locale.US)
        val repoMatch = Regex("\\b([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)\\b").find(query)
        val wantsPrSummary = lowerQuery.contains("pull request") ||
            Regex("\\b(pr|prs)\\b").containsMatchIn(lowerQuery)
        val wantsIssues = lowerQuery.contains("issue") || lowerQuery.contains("bugs")
        val wantsRepoSearch = (lowerQuery.contains("search") || lowerQuery.contains("find")) &&
            (lowerQuery.contains("repo") || lowerQuery.contains("github"))
        val wantsGithub = effectiveExpert == CognitiveExpert.CODING_GITHUB ||
            repoMatch != null ||
            lowerQuery.contains("github") ||
            wantsPrSummary ||
            wantsIssues
        if (wantsGithub && attachedBitmap == null) {
            if (!settings.allowGithubAccess) {
                traces.add("GitHub blocked by Security Policy")
                recordAudit(userId, "GITHUB_DENIED", "SECURITY", "GitHub access blocked by capability toggle", "DENIED", 2L)
            } else if (online) {
                val pat = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat)
                val tokenOrNull = pat.ifBlank { null }
                if (repoMatch != null && wantsPrSummary) {
                    val parts = repoMatch.groupValues[1].split("/")
                    emit(SarahStreamUpdate.Trace("Summarizing pull request activity for ${parts[0]}/${parts[1]}..."))
                    gitHubActivityService.summarizePullRequestActivity(
                        owner = parts[0],
                        repo = parts[1],
                        state = "all",
                        token = tokenOrNull,
                        neuralEngine = neuralEngine
                    ).onSuccess { prSummary ->
                        githubSection = prSummary.narrativeSummary
                        traces.add("GitHub PRs: ${prSummary.totalCount} (${prSummary.mergedCount} merged)")
                        persistMemory(
                            userId = userId,
                            content = "GitHub PR activity ${parts[0]}/${parts[1]}: ${prSummary.headline}\n${prSummary.narrativeSummary}".take(1400),
                            source = "github_prs",
                            tags = listOf("github", "pull_requests", parts[1]),
                            importance = 0.85
                        )
                        recordAudit(
                            userId = userId,
                            action = "GITHUB_PR_SUMMARY",
                            pipeline = "GITHUB",
                            detail = "${parts[0]}/${parts[1]}: ${prSummary.totalCount} PRs (${prSummary.openCount} open, ${prSummary.mergedCount} merged)",
                            status = "SUCCESS",
                            latencyMs = prSummary.latencyMs
                        )
                    }.onFailure { err ->
                        traces.add("GitHub PR error")
                        recordAudit(userId, "GITHUB_PR_ERR", "GITHUB", err.localizedMessage ?: "PR fetch failed", "ERROR", 40L)
                    }
                } else if (repoMatch != null && wantsIssues) {
                    val parts = repoMatch.groupValues[1].split("/")
                    val issueState = when {
                        lowerQuery.contains("closed") -> "closed"
                        lowerQuery.contains("all") -> "all"
                        else -> "open"
                    }
                    emit(SarahStreamUpdate.Trace("Listing $issueState issues for ${parts[0]}/${parts[1]}..."))
                    gitHubActivityService.listRepositoryIssues(
                        owner = parts[0],
                        repo = parts[1],
                        state = issueState,
                        token = tokenOrNull,
                        neuralEngine = neuralEngine
                    ).onSuccess { report ->
                        githubSection = report.summaryText
                        traces.add("GitHub Issues: ${report.issues.size} ($issueState)")
                        persistMemory(
                            userId = userId,
                            content = "GitHub issues ${parts[0]}/${parts[1]}: ${report.summaryText}".take(1400),
                            source = "github_issues",
                            tags = listOf("github", "issues", parts[1]),
                            importance = 0.84
                        )
                        recordAudit(
                            userId = userId,
                            action = "GITHUB_LIST_ISSUES",
                            pipeline = "GITHUB",
                            detail = "${parts[0]}/${parts[1]}: ${report.issues.size} $issueState issues",
                            status = "SUCCESS",
                            latencyMs = report.latencyMs
                        )
                    }.onFailure { err ->
                        traces.add("GitHub issues error")
                        recordAudit(userId, "GITHUB_ISSUES_ERR", "GITHUB", err.localizedMessage ?: "Issues fetch failed", "ERROR", 40L)
                    }
                } else if (repoMatch != null) {
                    val parts = repoMatch.groupValues[1].split("/")
                    emit(SarahStreamUpdate.Trace("Browsing & analyzing GitHub ${parts[0]}/${parts[1]} via GitHubIntegrationTool..."))
                    gitHubIntegrationTool.browseRepositoryTree(
                        owner = parts[0],
                        repo = parts[1],
                        path = "",
                        token = tokenOrNull,
                        neuralEngine = neuralEngine
                    ).onSuccess { snapshot ->
                        val tree = snapshot.entries.take(12).joinToString("\n") {
                            "  ${if (it.type == "dir") "📁" else "📄"} ${it.name}"
                        }
                        val analysisRes = gitHubIntegrationTool.analyzeRepositoryContext(
                            owner = parts[0],
                            repo = parts[1],
                            token = tokenOrNull,
                            queryContext = query,
                            neuralEngine = neuralEngine
                        ).getOrNull()

                        githubSection = buildString {
                            appendLine("**GitHub Repository `${parts[0]}/${parts[1]}`**")
                            appendLine(tree)
                            analysisRes?.let { analysis ->
                                appendLine()
                                appendLine(analysis.summaryReport)
                            }
                        }.trim()
                        val totalTriples = snapshot.triplesLearned + (analysisRes?.triplesLearned ?: 0)
                        traces.add("GitHub: ${snapshot.entries.size} entries (+$totalTriples KG)")
                        persistMemory(
                            userId = userId,
                            content = "GitHub repo ${parts[0]}/${parts[1]}: ${snapshot.summaryText}\n${analysisRes?.summaryReport.orEmpty()}".take(1400),
                            source = "github",
                            tags = listOf("github", parts[1]),
                            importance = 0.87
                        )
                        recordAudit(
                            userId = userId,
                            action = "GITHUB_CONTEXT_ANALYZE",
                            pipeline = "GITHUB",
                            detail = "Analyzed ${parts[0]}/${parts[1]} (+$totalTriples KG triples)",
                            status = "SUCCESS",
                            latencyMs = snapshot.latencyMs + (analysisRes?.latencyMs ?: 0L)
                        )
                    }.onFailure { err ->
                        traces.add("GitHub error")
                        recordAudit(userId, "GITHUB_ERR", "GITHUB", err.localizedMessage ?: "GitHub error", "ERROR", 40L)
                    }
                } else if (wantsRepoSearch) {
                    val searchTerms = query
                        .replace(Regex("(?i)\\b(search|find|github|repositories|repository|repos|repo|for|on|me|please|sarah)\\b"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .ifBlank { query.trim() }
                    emit(SarahStreamUpdate.Trace("Searching GitHub repositories for '$searchTerms'..."))
                    gitHubActivityService.searchRepositories(searchTerms, tokenOrNull).onSuccess { report ->
                        githubSection = report.summaryText
                        traces.add("GitHub Search: ${report.repositories.size} repos")
                        recordAudit(
                            userId = userId,
                            action = "GITHUB_SEARCH_REPOS",
                            pipeline = "GITHUB",
                            detail = "Searched '$searchTerms' (${report.repositories.size} repos)",
                            status = "SUCCESS",
                            latencyMs = report.latencyMs
                        )
                    }.onFailure { err ->
                        traces.add("GitHub search error")
                        recordAudit(userId, "GITHUB_SEARCH_ERR", "GITHUB", err.localizedMessage ?: "Search failed", "ERROR", 40L)
                    }
                } else if (pat.isNotBlank()) {
                    emit(SarahStreamUpdate.Trace("Fetching your authenticated GitHub repos..."))
                    gitHubIntegrationTool.listMyRepos(pat).onSuccess { repos ->
                        val summary = repos.take(8).joinToString("\n") {
                            "• **${it.fullName}** (${it.language ?: "Multi"}, ★${it.stars}) — ${it.description ?: "No description"}"
                        }
                        githubSection = "**Your GitHub Repositories (${repos.size} recent)**\n$summary"
                        traces.add("GitHub: ${repos.size} repos")
                        recordAudit(userId, "GITHUB_LIST", "GITHUB", "Loaded ${repos.size} repos via encrypted PAT", "SUCCESS", 90L)
                    }
                }
            }
        }

        // 5. Hybrid Gemini Streaming + Local Sarah-Neural Max Black Fallback
        val delegatedRoute = v2Decision as? com.example.ai.v2.LaneRouteDecision.DelegateToCognitiveEngine
        val activeLane = delegatedRoute?.lane ?: if (attachedBitmap != null) {
            com.example.ai.v2.InferenceLane.LANE_2_DEEP
        } else {
            com.example.ai.v2.InferenceLane.LANE_1_FAST
        }
        val activeClarityMode = sceneDirector.state.value.clarityMode
        val combinedToolContext = listOfNotNull(visionSection, webSection, githubSection)
            .joinToString("\n\n")
            .takeIf { it.isNotBlank() }

        var geminiReply: String? = null
        var usedCloudModel: String? = null
        var cloudFailureNote: String? = null

        // Agent loop: plan, call tools, observe, repeat (cloud planner; Local-Only keeps the old behaviour).
        val agentLevel = com.example.ai.agent.AutonomyLevel.parse(settings.agentAutonomy)
            ?: com.example.ai.agent.AutonomyLevel.BALANCED
        val agentExplicit = com.example.ai.agent.AgentTriggers.explicit(query)
        if (online && !settings.localOnlyMode && settings.cloudConsentAccepted &&
            agentLevel != com.example.ai.agent.AutonomyLevel.OFF && attachedBitmap == null &&
            (agentExplicit || com.example.ai.agent.AgentTriggers.shouldEngage(query))
        ) {
            val agentGoal = com.example.ai.agent.AgentTriggers.stripPrefix(query).ifBlank { query }
            emit(SarahStreamUpdate.Trace("Agent: planning (${agentLevel.label} autonomy)..."))
            val agentStarted = System.currentTimeMillis()
            var agentFinal: String? = null
            var agentFailure: String? = null
            var agentToolCount = 0
            var agentTrail: List<String> = emptyList()
            com.example.ai.agent.AgentLoop(
                brain = com.example.ai.agent.GeminiAgentBrain(geminiHybridBrain),
                runner = com.example.ai.agent.AgentToolRunner { call ->
                    val toolText = executeApprovedV2Tool(userId, call)
                    com.example.ai.agent.AgentToolOutcome(!com.example.ai.agent.AgentPolicy.looksFailed(toolText), toolText)
                },
                approver = buildAgentApprover(),
                config = com.example.ai.agent.AgentConfig(
                    autonomy = agentLevel,
                    allowedTools = com.example.ai.agent.AgentPolicy.allowedToolNames(
                        shareDeviceContentWithCloud = settings.cloudMemoryLevel != com.example.core.security.CloudMemoryLevel.NONE
                    )
                )
            ).run(
                goal = agentGoal,
                context = recentHistory.takeLast(4).joinToString("\n") { (isUser, txt) ->
                    "${if (isUser) "User" else "Sarah"}: ${txt.take(200)}"
                }
            ).collect { ev ->
                when (ev) {
                    is com.example.ai.agent.AgentEvent.Thinking -> emit(SarahStreamUpdate.Trace("Agent step ${ev.step}..."))
                    is com.example.ai.agent.AgentEvent.AwaitingApproval ->
                        emit(SarahStreamUpdate.Trace("Agent is asking your approval: ${ev.request.summary}"))
                    is com.example.ai.agent.AgentEvent.ToolRequested -> emit(SarahStreamUpdate.Trace("Agent running ${ev.name}..."))
                    is com.example.ai.agent.AgentEvent.ToolFinished ->
                        emit(SarahStreamUpdate.Trace("Agent: ${ev.name} ${if (ev.ok) "done" else "failed"}"))
                    is com.example.ai.agent.AgentEvent.Rejected -> emit(SarahStreamUpdate.Trace("Agent: ${ev.name} was rejected"))
                    is com.example.ai.agent.AgentEvent.Declined -> emit(SarahStreamUpdate.Trace("Agent: you declined ${ev.name}"))
                    is com.example.ai.agent.AgentEvent.Final -> {
                        agentFinal = ev.text
                        agentToolCount = ev.toolsUsed
                        agentTrail = ev.trail
                    }
                    is com.example.ai.agent.AgentEvent.Failed -> {
                        agentFailure = ev.reason
                        agentToolCount = ev.toolsUsed
                        agentTrail = ev.trail
                    }
                }
            }
            recordAudit(
                userId, "AGENT_RUN", "AGENT",
                "goal=${agentGoal.take(80)} | tools=$agentToolCount | ${agentTrail.joinToString(", ")}".take(300),
                if (agentFinal != null) "SUCCESS" else "ERROR",
                System.currentTimeMillis() - agentStarted
            )
            // A run that used no tools is just chat: let the normal persona-and-memory turn answer instead.
            if (agentToolCount > 0 || agentExplicit) {
                geminiReply = agentFinal ?: buildString {
                    append("I couldn't finish that")
                    if (agentTrail.isNotEmpty()) append(" (so far: ${agentTrail.joinToString(", ")})")
                    append(": ${agentFailure ?: "something went wrong"}")
                }
                usedCloudModel = "agent"
            }
        }

        if (geminiReply.isNullOrBlank() && online && !settings.localOnlyMode && settings.cloudConsentAccepted) {
            emit(SarahStreamUpdate.Trace("Streaming grounded reasoning via Firebase AI (${activeLane.badge})..."))
            geminiHybridBrain.streamHybridTurn(
                query = query,
                expert = effectiveExpert,
                lane = activeLane,
                sassLevel = settings.sassLevel,
                clarityMode = activeClarityMode,
                recalledMemories = recalledMemories,
                kgFacts = inference.matchedGraphFacts,
                toolContext = combinedToolContext,
                attachedBitmap = attachedBitmap,
                recentHistory = recentHistory,
                memoryLevel = settings.cloudMemoryLevel
            ).collect { ev ->
                when (ev) {
                    is com.example.ai.v2.GeminiTurnEvent.Token -> {
                        emit(
                            SarahStreamUpdate.Token(
                                com.example.ai.v2.ProsodyPlanParser.stripMarkers(ev.accumulatedText)
                            )
                        )
                    }
                    is com.example.ai.v2.GeminiTurnEvent.Complete -> {
                        geminiReply = ev.fullText
                        usedCloudModel = ev.modelUsed
                    }
                    is com.example.ai.v2.GeminiTurnEvent.Failed -> {
                        cloudFailureNote = ev.reason
                    }
                }
            }
        } else if (online && !settings.localOnlyMode && !settings.cloudConsentAccepted) {
            traces.add("Cloud consent pending — local-only turn")
        }

        val voiceProfile = voicePersonalityEngine.resolveProfile(
            contextMode = personalityDriver.state.value.activeContextMode,
            weights = personalityDriver.state.value.effectiveWeights,
            analysis = contextAnalysis,
            sentiment = personalityDriver.state.value.lastSentiment,
            affect = affectSnapshot,
            isTerminalCommand = false,
            isCodingOrSystemExpert = effectiveExpert == CognitiveExpert.SYSTEM_TERMINAL || effectiveExpert == CognitiveExpert.CODING_GITHUB,
            adultModeUnlocked = adultModeUnlocked
        )
        val humanPlan = humanInteractiveEngine.planExpressiveDelivery(
            query = query,
            affect = affectSnapshot,
            basePitch = voiceProfile.pitch,
            baseRate = voiceProfile.speechRate,
            viaVoice = viaVoice
        )

        val rawProsodyReply: String
        val cleanVisibleReply: String
        if (!geminiReply.isNullOrBlank()) {
            rawProsodyReply = geminiReply.orEmpty()
            cleanVisibleReply = com.example.ai.v2.ProsodyPlanParser.stripMarkers(rawProsodyReply)
            traces.add("Gemini ${usedCloudModel ?: com.example.ai.v2.SarahGeminiHybridBrain.MODEL_FAST}")
            traces.add("Clarity: ${activeClarityMode.shortBadge}")
        } else {
            emit(SarahStreamUpdate.Trace("Synthesizing Max Black on-device persona response..."))
            val markovFlourish = neuralEngine.generateMarkovInsight(queryWords.firstOrNull() ?: "sarah")
            val rawReply = buildSarahResponse(
                query = query,
                inference = inference,
                effectiveExpert = effectiveExpert,
                recalledMemories = recalledMemories,
                visionSection = visionSection,
                webSection = webSection,
                githubSection = githubSection,
                markovFlourish = markovFlourish,
                online = online,
                viaVoice = viaVoice,
                contextAnalysis = contextAnalysis,
                affect = affectSnapshot,
                adultModeUnlocked = adultModeUnlocked,
                learnedExpression = contextualExpression
            )
            val modulation = personalityDriver.modulateResponse(
                rawResponse = rawReply,
                query = query,
                context = contextAnalysis,
                affect = affectSnapshot,
                adultModeUnlocked = adultModeUnlocked
            )
            val continuityTopic = humanInteractiveEngine.recentContinuityHint(query)
            val enrichedReply = buildString {
                humanPlan.backchannelPrefix?.let { append(it) }
                append(modulation.modulatedResponse)
                if (quantumThought.reasoningBrief.isNotBlank() &&
                    quantumThought.profileUsed == com.example.ai.quantum.QuantumPerformanceProfile.DEEP_STRENGTH
                ) {
                    append("\n\n")
                    append(quantumThought.reasoningBrief)
                }
                if (continuityTopic != null && !modulation.modulatedResponse.contains(continuityTopic, ignoreCase = true)) {
                    append("\n(Building on $continuityTopic.)")
                }
            }
            rawProsodyReply = if (delegatedRoute != null && activeClarityMode == com.example.ai.v2.CognitiveClarityMode.MAX_DEADPAN) {
                com.example.ai.v2.SassPersonaEngine.applyPersonaCadence(
                    factualAnswer = enrichedReply,
                    userQuery = query,
                    selection = delegatedRoute.personaSelection
                )
            } else {
                enrichedReply
            }
            cleanVisibleReply = com.example.ai.v2.ProsodyPlanParser.stripMarkers(rawProsodyReply)
            traces.add("Driver: ${modulation.modulationTrace}")
            if (settings.localOnlyMode) {
                traces.add("0B Local On-Device")
            } else if (!cloudFailureNote.isNullOrBlank()) {
                traces.add("Cloud note: ${cloudFailureNote.orEmpty().take(38)}")
            }
        }

        delegatedRoute?.let { traces.add(it.trace) }
        traces.add("Voice: ${voiceProfile.inflection.label}")
        traces.add("Human: ${humanPlan.styleCue}")

        // Open dynamic Stage card if v2 intent or active tool pipeline surfaced an interactive scene
        val resolvedSceneReq = when {
            visionSection != null -> com.example.ai.v2.SceneRequest(
                scene = com.example.ai.v2.SceneType.CAMERA,
                title = "Live Vision Analysis",
                subtitle = visionSection.lineSequence().firstOrNull().orEmpty().take(72)
            )
            githubSection != null -> com.example.ai.v2.SceneRequest(
                scene = com.example.ai.v2.SceneType.GITHUB,
                title = "GitHub Context",
                subtitle = repoMatch?.groupValues?.getOrNull(1) ?: "Repositories & Code"
            )
            webSection != null -> com.example.ai.v2.SceneRequest(
                scene = com.example.ai.v2.SceneType.WEB_RESEARCH,
                title = "Web Research",
                subtitle = webSection.lineSequence().firstOrNull().orEmpty().take(72)
            )
            else -> delegatedRoute?.suggestedScene
        }
        resolvedSceneReq?.let { sceneReq ->
            when (sceneReq.scene) {
                com.example.ai.v2.SceneType.LEARNED -> {
                    val triples = runCatching { neuralEngine.getKnowledgeTriples() }.getOrDefault(emptyList())
                    val bullets = buildList {
                        triples.takeLast(2).forEach { t ->
                            add("${t.subject} ${t.predicate.replace('_', ' ')} ${t.obj}")
                        }
                        recalledMemories.take(2).forEach { (m, _) ->
                            add(m.content.take(96).replace("\n", " "))
                        }
                    }.distinct().take(3).ifEmpty {
                        listOf("On-device Hebbian weights & 384-d episodic vectors active and syncing cleanly.")
                    }
                    sceneDirector.showLearnedDigest(
                        com.example.ai.v2.StageLearnedDigest(
                            headline = "What I Learned Recently",
                            bullets = bullets
                        )
                    )
                }
                com.example.ai.v2.SceneType.TABLE_CHART -> {
                    val snapMetrics = runCatching { neuralEngine.getMetrics() }.getOrNull()
                    sceneDirector.showTableChart(
                        com.example.ai.v2.StageTableChartData(
                            title = "On-Device Neural Telemetry",
                            headers = listOf("Metric", "Value"),
                            rows = listOf(
                                listOf("Epochs", "${snapMetrics?.epochsTrained ?: 0}"),
                                listOf("KG Triples", "${snapMetrics?.kgTripleCount ?: 0}"),
                                listOf("Updates", "${snapMetrics?.totalUpdates ?: 0}"),
                                listOf("Thermal", thermalGovernor.state.value.severity.label)
                            ),
                            barValues = listOf(
                                "Accuracy" to (snapMetrics?.mlpTrainingAccuracy ?: 0.8f),
                                "Confidence" to inference.confidence,
                                "Coherence" to quantumThought.coherenceScore.toFloat().coerceIn(0f, 1f)
                            )
                        )
                    )
                }
                else -> sceneDirector.open(sceneReq)
            }
        }

        // Stream chunks locally ONLY when cloud streaming didn't already emit incremental tokens
        if (geminiReply.isNullOrBlank()) {
            val words = cleanVisibleReply.split(" ")
            val sb = StringBuilder()
            val chunkSize = quantumThought.profileUsed.streamChunkWords
            val chunkDelay = quantumThought.profileUsed.streamDelayMs
            var idx = 0
            while (idx < words.size) {
                val end = (idx + chunkSize).coerceAtMost(words.size)
                for (k in idx until end) {
                    if (sb.isNotEmpty()) sb.append(" ")
                    sb.append(words[k])
                }
                emit(SarahStreamUpdate.Token(sb.toString()))
                delay(chunkDelay)
                idx = end
            }
        }

        // 6. Online learning: distill interaction into local model, English lexicon, working memory & Room skills
        humanInteractiveEngine.recordTurn(query, effectiveExpert, affectSnapshot)
        neuralEngine.learnFromText(query, if (viaVoice) "voice" else "chat")
        persistMemory(
            userId = userId,
            content = "Q: $query\nA: ${cleanVisibleReply.take(500)}",
            source = if (viaVoice) "voice" else "chat",
            tags = listOf(effectiveExpert.domain.lowercase(Locale.US), if (viaVoice) "voice" else "chat"),
            importance = 0.72
        )
        incrementSkillUsage(userId, effectiveExpert.domain)
        if (learnedEnglishCount > 0) {
            incrementSkillUsage(userId, "Language")
        }

        val totalLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val energySnap = futureSocietyEngine.recordTurnEnergy(
            lane = activeLane,
            usedCloudGemini = usedCloudModel != null,
            latencyMs = totalLatency,
            batterySnapshot = batteryUsageService.state.value,
            thermalState = thermalGovernor.state.value
        )
        sceneDirector.updateEnergyFootprint(energySnap)

        val provenance = futureSocietyEngine.buildProvenanceReceipt(
            prompt = query,
            expert = effectiveExpert,
            memorySourcesCount = recalledMemories.size,
            kgFactsCount = inference.matchedGraphFacts.size,
            usedCloudModel = usedCloudModel,
            replyText = cleanVisibleReply
        )
        traces.add("Prov: #${provenance.artifactHashShort}")

        recordAudit(
            userId = userId,
            action = if (viaVoice) "VOICE_INFERENCE" else if (usedCloudModel != null) "HYBRID_GEMINI_INFERENCE" else "LOCAL_INFERENCE",
            pipeline = if (viaVoice) "VOICE" else if (usedCloudModel != null) "HYBRID_AI" else "LOCAL",
            detail = "Lane=${activeLane.badge} Cloud=${usedCloudModel ?: "LOCAL"} Expert=${effectiveExpert.label} prov=#${provenance.artifactHashShort} energy=${"%.2f".format(Locale.US, energySnap.estimatedTurnMilliWattHours)}mWh",
            status = "SUCCESS",
            latencyMs = totalLatency
        )

        emit(
            SarahStreamUpdate.Complete(
                SarahChatMessage(
                    isUser = false,
                    text = cleanVisibleReply,
                    expert = effectiveExpert,
                    confidence = maxOf(inference.confidence, quantumThought.coherenceScore.toFloat()),
                    toolTraces = traces,
                    latencyMs = totalLatency,
                    prosodyPitch = humanPlan.pitch,
                    prosodySpeechRate = humanPlan.speechRate,
                    inferenceLane = activeLane,
                    prosodySpokenText = rawProsodyReply,
                    provenanceTag = "#${provenance.artifactHashShort} • ${provenance.processingMode}"
                )
            )
        )
    }

    suspend fun runFutureSocietyAnalysis(
        domain: com.example.ai.v2.FutureSocietyDomain,
        inputText: String
    ): com.example.ai.v2.FutureSocietyReport {
        val kg = runCatching { neuralEngine.getKnowledgeTriples() }.getOrDefault(emptyList())
        val currentSettings = prefs.settingsFlow.first()
        val report = futureSocietyEngine.runSocietyBrief(
            domain = domain,
            inputText = inputText,
            isOnline = isNetworkOnline() && !currentSettings.localOnlyMode,
            kgFacts = kg,
            thermalState = thermalGovernor.state.value,
            cloudConsentAccepted = currentSettings.cloudConsentAccepted
        )
        sceneDirector.showSocietyReport(report, openScene = true)
        v2ActionLog.record(
            lane = com.example.ai.v2.InferenceLane.LANE_1_FAST,
            action = "society_${domain.id}",
            tier = com.example.ai.v2.ToolPermissionTier.TIER_A_AUTO,
            outcome = report.provenance.artifactHashShort
        )
        return report
    }

    suspend fun executeApprovedV2Tool(userId: String, call: com.example.ai.v2.ValidatedToolCall): String {
        if (call.tool.name in appsCliToolNames) {
            val cliCmd = buildAppsCliFromToolCall(call)
            val outcome = appsCliEngine.execute(cliCmd, fromAiTool = true)
            recordAudit(
                userId = userId,
                action = outcome.auditActionName,
                pipeline = "APPS_CLI",
                detail = "tool=${call.tool.name} exit=${outcome.exitCode} cmd='$cliCmd'",
                status = when {
                    outcome.blockedSecureScreen -> "DENIED"
                    outcome.requiresConfirmation -> "WARNING"
                    outcome.exitCode == 0 -> "SUCCESS"
                    else -> "WARNING"
                },
                latencyMs = 6L
            )
            v2ActionLog.record(
                lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                action = "${call.tool.name}:${outcome.actionCategory.lowercase(Locale.US)}",
                tier = call.tool.tier,
                outcome = when {
                    outcome.blockedSecureScreen -> "BLOCKED_SECURE"
                    outcome.requiresConfirmation -> "AWAITING_CONFIRM"
                    outcome.exitCode == 0 -> "EXECUTED"
                    else -> "ERROR_${outcome.exitCode}"
                }
            )
            if (outcome.requiresConfirmation) {
                val confirmedCall = call.copy(args = call.args + ("confirm" to "true"))
                sceneDirector.showConfirmation(
                    com.example.ai.v2.PendingToolConfirmation(
                        call = confirmedCall,
                        humanSummary = outcome.confirmationSummary ?: "Confirm ${call.tool.name}",
                        riskNote = outcome.confirmationRiskNote ?: "Sensitive device action. Say 'yes' or tap Approve."
                    )
                )
                return outcome.humanText
            }
            outcome.launchIntent?.let { intent ->
                dispatchAppsCliLaunchIntent(intent, outcome.humanText, outcome.chooserTitle)
            }
            sceneDirector.clearConfirmation()
            return outcome.humanText
        }

        if (call.tool.name == "github_build" || call.tool.name == "github_runs") {
            val ciText = executeGitHubCiTool(userId, call)
            v2ActionLog.record(
                lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                action = call.tool.name,
                tier = call.tool.tier,
                outcome = "EXECUTED"
            )
            sceneDirector.clearConfirmation()
            return ciText
        }

        if (call.tool.name == "shell_exec") {
            val settings = prefs.settingsFlow.first()
            val command = call.args["command"].orEmpty()
            val started = System.currentTimeMillis()
            val (shellText, shellExit) = runRealShell(command, settings.localOnlyMode, agentInitiated = true)
            recordAudit(
                userId, "SHELL_EXEC", "SHELL", command.take(120),
                if (shellExit == 0) "SUCCESS" else "ERROR", System.currentTimeMillis() - started
            )
            v2ActionLog.record(
                lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                action = "shell_exec",
                tier = call.tool.tier,
                outcome = if (shellExit == 0) "EXECUTED" else "ERROR"
            )
            sceneDirector.clearConfirmation()
            return shellText
        }

        val sysOutcome = com.example.ai.v2.SarahToolExecutor.executeSystemTool(context, call)
        val resultSummary = when (call.tool.name) {
            "set_alarm" -> {
                val time = call.args["time"] ?: "7:00 AM"
                val label = call.args["label"] ?: "Sarah Alarm"
                sceneDirector.addTimelineItem(
                    com.example.ai.v2.StageTimelineItem(
                        label = "$label ($time)",
                        kind = "Alarm",
                        targetEpochMs = System.currentTimeMillis() + 3600_000L,
                        totalSeconds = 3600L
                    ),
                    openScene = true
                )
                sysOutcome.androidIntent?.let { _toolAndroidIntents.tryEmit(sysOutcome) }
                sysOutcome.summary
            }
            "set_local_only" -> {
                val enable = call.args["enabled"].equals("true", ignoreCase = true)
                prefs.setLocalOnlyMode(enable)
                networkGate.setLocalOnly(enable)
                if (enable) "Local-Only mode locked ON (0 bytes outbound)." else "Local-Only mode disabled."
            }
            "run_command" -> {
                val cmd = call.args["command"].orEmpty()
                val (out, _) = executeTerminalCommand(userId, cmd)
                out
            }
            else -> {
                sysOutcome.androidIntent?.let { _toolAndroidIntents.tryEmit(sysOutcome) }
                sysOutcome.summary
            }
        }
        v2ActionLog.record(
            lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
            action = call.tool.name,
            tier = call.tool.tier,
            outcome = "EXECUTED"
        )
        sceneDirector.clearConfirmation()
        return resultSummary
    }

    /**
     * Linux builds via GitHub Actions: `github_build` dispatches a workflow on GitHub's Ubuntu runners and
     * `github_runs` reports recent runs plus their artifacts. Nothing is executed on the phone.
     */
    private suspend fun executeGitHubCiTool(
        userId: String,
        call: com.example.ai.v2.ValidatedToolCall
    ): String {
        val settings = prefs.settingsFlow.first()
        if (!settings.allowGithubAccess) {
            recordAudit(userId, "GITHUB_DENIED", "SECURITY", "CI tool blocked by capability toggle", "DENIED", 2L)
            return "GitHub access is switched off in Sarah's security settings."
        }
        if (settings.localOnlyMode || !isNetworkOnline()) {
            return "I need an internet connection with Local-Only mode off to reach GitHub."
        }
        val repo = com.example.integrations.GitHubBuilds.parseRepo(call.args["repo"].orEmpty())
            ?: return "That doesn't look like a GitHub repository. Use the form owner/name."
        val token = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat).ifBlank { null }
            ?: return "I need your GitHub token first. Save it in the Workspace GitHub vault."

        if (call.tool.name == "github_build") {
            val workflow = call.args["workflow"].orEmpty().trim()
            if (!com.example.integrations.GitHubBuilds.isSafeWorkflow(workflow)) {
                return "The workflow must be a file name such as android.yml."
            }
            val requestedRef = call.args["ref"].orEmpty().trim()
            val ref = requestedRef.ifEmpty {
                gitHubService.getRepoMetadata(repo.owner, repo.repo, token).getOrNull()?.defaultBranch ?: "main"
            }
            if (!com.example.integrations.GitHubBuilds.isSafeRef(ref)) {
                return "That branch name isn't valid."
            }
            val started = System.currentTimeMillis()
            return gitHubService.dispatchWorkflow(repo.owner, repo.repo, workflow, ref, token).fold(
                onSuccess = {
                    recordAudit(
                        userId, "GITHUB_BUILD_DISPATCH", "GITHUB",
                        "${repo.slug} $workflow@$ref", "SUCCESS", System.currentTimeMillis() - started
                    )
                    "Started $workflow on ${repo.slug}@$ref on a Linux runner. Ask me for the build status in a few minutes."
                },
                onFailure = { err ->
                    recordAudit(
                        userId, "GITHUB_BUILD_ERR", "GITHUB",
                        err.localizedMessage ?: "dispatch failed", "ERROR", System.currentTimeMillis() - started
                    )
                    err.localizedMessage ?: "I couldn't start the build."
                }
            )
        }

        val runs = gitHubService.listWorkflowRuns(repo.owner, repo.repo, perPage = 5, token = token)
            .getOrElse { return "I couldn't read the builds: ${it.localizedMessage ?: "request failed"}" }
        val latestFinished = runs.firstOrNull { it.status == "completed" }
        val artifacts = latestFinished?.let {
            gitHubService.listRunArtifacts(repo.owner, repo.repo, it.id, token).getOrDefault(emptyList())
        }.orEmpty()
        recordAudit(userId, "GITHUB_BUILD_STATUS", "GITHUB", "${repo.slug}: ${runs.size} runs", "SUCCESS", 40L)
        return com.example.integrations.GitHubBuilds.describeRuns(repo, runs, latestFinished, artifacts)
    }

    /**
     * Runs one command with a real shell inside Sarah's private sandbox folder. Commands typed by the user
     * use the lighter policy; commands chosen by Sarah (tool calls) also can't touch the app's private data.
     */
    private suspend fun runRealShell(command: String, localOnly: Boolean, agentInitiated: Boolean): Pair<String, Int> {
        val shell = SandboxShell(context)
        val roots = listOfNotNull(
            context.filesDir.parentFile?.absolutePath,
            context.filesDir.parentFile?.canonicalPath
        ).distinct()
        val verdict = ShellPolicy.evaluate(
            command = command,
            localOnly = localOnly,
            agentInitiated = agentInitiated,
            protectedRoots = roots,
            allowedWithinProtected = shell.sandboxPath
        )
        if (verdict is ShellPolicy.Verdict.Denied) {
            return "SHELL DENIED: ${verdict.reason}" to 126
        }
        val result = shell.run(command)
        return result.render() to result.exitCode
    }

    private fun stripUntrustedDelimitersForDisplay(text: String): String {
        return text.lines()
            .filterNot { it.startsWith("<<<UNTRUSTED_DATA") || it.startsWith("<<<END_UNTRUSTED_DATA") }
            .joinToString("\n")
            .trim()
    }

    private fun quoteCliArg(arg: String): String {
        val trimmed = arg.trim()
        return if (trimmed.isEmpty()) "\"\"" else if (trimmed.any { it.isWhitespace() || it == '"' }) {
            "\"${trimmed.replace("\"", "\\\"")}\""
        } else {
            trimmed
        }
    }

    private fun buildAppsCliFromToolCall(call: com.example.ai.v2.ValidatedToolCall): String {
        val confirmFlag = if (call.args["confirm"].equals("true", ignoreCase = true)) " --confirm" else ""
        return when (call.tool.name) {
            "apps_discover" -> {
                val sub = call.args["subcommand"]?.lowercase(Locale.US) ?: "list"
                val allFlag = if (call.args["all"].equals("true", ignoreCase = true)) " --all" else ""
                val refreshFlag = if (call.args["refresh"].equals("true", ignoreCase = true)) " --refresh" else ""
                when (sub) {
                    "doctor" -> "doctor"
                    "search" -> "apps search ${quoteCliArg(call.args["query"] ?: call.args["target"] ?: "")}"
                    "info" -> "apps info ${quoteCliArg(call.args["target"] ?: call.args["query"] ?: "")}"
                    "guide" -> "apps guide ${quoteCliArg(call.args["target"] ?: call.args["query"] ?: "")}$refreshFlag"
                    else -> "apps list$allFlag"
                }
            }
            "apps_control" -> {
                val sub = call.args["subcommand"]?.lowercase(Locale.US) ?: "open"
                val pkg = quoteCliArg(call.args["pkg"].orEmpty())
                if (sub == "intent") {
                    val action = call.args["action"]?.lowercase(Locale.US) ?: "view"
                    val extras = call.args["extras"]?.trim().orEmpty()
                    val extrasPart = if (extras.isNotBlank()) " $extras" else ""
                    "apps intent $pkg $action$extrasPart$confirmFlag"
                } else {
                    "apps open $pkg"
                }
            }
            "screen_inspect" -> "screen read"
            "screen_interact" -> {
                val action = call.args["action"]?.lowercase(Locale.US) ?: "read"
                when (action) {
                    "tap" -> "screen tap ${quoteCliArg(call.args["target"].orEmpty())}$confirmFlag"
                    "type" -> "screen type ${quoteCliArg(call.args["text"] ?: call.args["target"] ?: "")}$confirmFlag"
                    "scroll" -> "screen scroll ${call.args["direction"]?.lowercase(Locale.US) ?: "down"}"
                    "back" -> "screen back"
                    "home" -> "screen home"
                    else -> "screen read"
                }
            }
            "notifications_cli" -> {
                val sub = call.args["subcommand"]?.lowercase(Locale.US) ?: "list"
                if (sub == "open") {
                    "notifications open ${quoteCliArg(call.args["id"].orEmpty())}$confirmFlag"
                } else {
                    "notifications list"
                }
            }
            else -> "doctor"
        }
    }

    private fun dispatchAppsCliLaunchIntent(
        intent: android.content.Intent,
        summary: String,
        chooserTitle: String? = null
    ) {
        val outcome = com.example.ai.v2.ToolExecutionOutcome(
            summary = summary,
            androidIntent = intent,
            chooserTitle = chooserTitle
        )
        if (_toolAndroidIntents.subscriptionCount.value > 0) {
            _toolAndroidIntents.tryEmit(outcome)
        } else {
            runCatching {
                val finalIntent = chooserTitle?.let {
                    android.content.Intent.createChooser(intent, it)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                } ?: intent
                context.startActivity(finalIntent)
            }
        }
    }

    private fun buildConfirmToolCallForAppsCli(confirmedCmd: String): com.example.ai.v2.ValidatedToolCall? {
        val parsed = (com.example.appscli.AppsCliParser.parse(confirmedCmd) as? com.example.appscli.AppsCliParser.ParseResult.Success)
            ?.command ?: return null
        val json = when (parsed) {
            is com.example.appscli.AppsCliCommand.AppsIntent ->
                org.json.JSONObject().put("tool", "apps_control").put(
                    "args",
                    org.json.JSONObject()
                        .put("subcommand", "intent")
                        .put("pkg", parsed.packageOrName)
                        .put("action", parsed.action)
                        .put("extras", parsed.extras.joinToString(" ") { quoteCliArg(it) })
                        .put("confirm", "true")
                )
            is com.example.appscli.AppsCliCommand.ScreenTap ->
                org.json.JSONObject().put("tool", "screen_interact").put(
                    "args",
                    org.json.JSONObject()
                        .put("action", "tap")
                        .put("target", parsed.target)
                        .put("confirm", "true")
                )
            is com.example.appscli.AppsCliCommand.NotificationsOpen ->
                org.json.JSONObject().put("tool", "notifications_cli").put(
                    "args",
                    org.json.JSONObject()
                        .put("subcommand", "open")
                        .put("id", parsed.id)
                        .put("confirm", "true")
                )
            else -> return null
        }
        return (com.example.ai.v2.SarahToolRegistry.validateJsonCall(json.toString())
            as? com.example.ai.v2.ToolValidationResult.Valid)?.call
    }

    private fun buildSarahResponse(
        query: String,
        inference: InferenceResult,
        effectiveExpert: CognitiveExpert,
        recalledMemories: List<Pair<MemoryChunkEntity, Float>>,
        visionSection: String?,
        webSection: String?,
        githubSection: String?,
        markovFlourish: String,
        online: Boolean,
        viaVoice: Boolean,
        contextAnalysis: ConversationalContextAnalysis,
        affect: SensorAffectSnapshot,
        adultModeUnlocked: Boolean,
        learnedExpression: LearnedEnglishExpression?
    ): String {
        val opener = MaxBlackPersonaEngine.composeOpener(
            query = query,
            analysis = contextAnalysis,
            affect = affect,
            expert = effectiveExpert,
            confidence = inference.confidence,
            adultModeUnlocked = adultModeUnlocked,
            online = online,
            viaVoice = viaVoice,
            learnedExpression = learnedExpression
        )

        return buildString {
            appendLine(opener)
            inference.mathResult?.let { ans ->
                appendLine()
                appendLine("**Computed Result:** `$ans`")
            }
            visionSection?.let {
                appendLine()
                appendLine(it)
            }
            webSection?.let {
                appendLine()
                appendLine(it)
            }
            githubSection?.let {
                appendLine()
                appendLine(it)
            }
            if (inference.matchedGraphFacts.isNotEmpty()) {
                appendLine()
                appendLine("**Knowledge Graph Connections:**")
                inference.matchedGraphFacts.forEach { triple ->
                    appendLine("• *${triple.subject}* ${triple.predicate.replace('_', ' ')} *${triple.obj}*")
                }
            }
            if (recalledMemories.isNotEmpty()) {
                appendLine()
                appendLine("**Relevant Memory Recall:**")
                recalledMemories.forEach { (mem, score) ->
                    appendLine("• [${mem.source.uppercase(Locale.US)} • ${(score * 100).toInt()}%] ${mem.content.take(180).replace("\n", " ")}")
                }
            }
            if (visionSection == null && webSection == null && githubSection == null && inference.mathResult == null &&
                inference.matchedGraphFacts.isEmpty() && recalledMemories.isEmpty() && !contextAnalysis.isAdultTopic
            ) {
                appendLine()
                appendLine("Logged that into local episodic memory & updated my English lexicon: *\"$markovFlourish\"*")
                appendLine("Tip: Drop a URL, a GitHub `owner/repo`, flip on 18+ Dark Mode in **Workspace → Shadow**, or tap 👍/👎 so my weights get even sharper.")
            }
        }.trim()
    }

    suspend fun applyFeedback(userId: String, query: String, expert: CognitiveExpert, positive: Boolean): Float {
        val loss = neuralEngine.updateWeights(query, expert, positive)
        val delta = if (positive) 0.03 else -0.02
        val skills = db.skillDao().getSkillsSnapshot(userId)
        val matching = skills.firstOrNull { it.domain.equals(expert.domain, ignoreCase = true) }
        if (matching != null) {
            val updated = matching.copy(
                proficiency = (matching.proficiency + delta).coerceIn(0.1, 0.99),
                usageCount = matching.usageCount + 1L,
                syncedToCloud = false,
                updatedAtMs = System.currentTimeMillis()
            )
            db.skillDao().upsertSkill(updated)
            val currentSettings = prefs.settingsFlow.first()
            if (!currentSettings.localOnlyMode) {
                runCatching {
                    cloud.upsertSkill(
                        skillId = updated.id,
                        name = updated.name,
                        domain = updated.domain,
                        proficiency = updated.proficiency,
                        usageCount = updated.usageCount,
                        promptTemplate = updated.promptTemplate,
                        version = updated.version
                    )
                    db.skillDao().markSkillSynced(updated.id)
                }
            }
        }
        recordAudit(
            userId = userId,
            action = if (positive) "SGD_REINFORCE_POS" else "SGD_REINFORCE_NEG",
            pipeline = "LOCAL",
            detail = "Trained ${expert.label} weights via online SGD (loss=${"%.4f".format(Locale.US, loss)})",
            status = "SUCCESS",
            latencyMs = 6L
        )
        return loss
    }

    suspend fun ingestIndexedFile(userId: String, file: IndexedStorageFile): Int {
        val learned = neuralEngine.learnFromText(file.excerpt, "storage")
        persistMemory(
            userId = userId,
            content = "Storage File [${file.displayName} | ${file.mimeType}]: ${file.excerpt.take(1500)}",
            source = "storage",
            tags = listOf("storage", file.displayName.substringAfterLast('.', "file")),
            importance = 0.86
        )
        recordAudit(
            userId = userId,
            action = "SAF_INDEX_FILE",
            pipeline = "STORAGE",
            detail = "Indexed ${file.displayName} (${file.sizeBytes}B, +$learned KG triples)",
            status = "SUCCESS",
            latencyMs = 15L
        )
        return learned
    }

    suspend fun persistMemory(
        userId: String,
        content: String,
        source: String,
        tags: List<String>,
        importance: Double
    ): MemoryChunkEntity {
        val vec384 = neuralEngine.encode(content)
        val csv64 = neuralEngine.compressTo64Csv(vec384)
        val entity = MemoryChunkEntity(
            userId = userId,
            content = content,
            source = source,
            tagsCsv = tags.joinToString(","),
            vectorCsv = csv64,
            importance = importance,
            syncedToCloud = false
        )
        db.memoryDao().upsertMemory(entity)
        val currentSettings = prefs.settingsFlow.first()
        if (!currentSettings.localOnlyMode) {
            runCatching {
                cloud.createMemory(
                    memoryId = entity.id,
                    content = entity.content,
                    source = entity.source,
                    tags = tags,
                    importance = entity.importance,
                    syncedFromLocal = true
                )
                db.memoryDao().markMemorySynced(entity.id)
            }
        }
        return entity
    }

    suspend fun incrementSkillUsage(userId: String, domain: String) {
        val skills = db.skillDao().getSkillsSnapshot(userId)
        val skill = skills.firstOrNull { it.domain.equals(domain, ignoreCase = true) } ?: return
        val updated = skill.copy(
            usageCount = skill.usageCount + 1L,
            proficiency = (skill.proficiency + 0.005).coerceAtMost(0.99),
            syncedToCloud = false,
            updatedAtMs = System.currentTimeMillis()
        )
        db.skillDao().upsertSkill(updated)
    }

    suspend fun recordAudit(
        userId: String,
        action: String,
        pipeline: String,
        detail: String,
        status: String,
        latencyMs: Long
    ) {
        val settings = prefs.settingsFlow.first()
        val now = System.currentTimeMillis()
        val hash = SarahCryptoManager.computeChainedAuditHash(
            prevHash = settings.lastAuditHash,
            action = action,
            pipeline = pipeline,
            detail = detail,
            timestampMs = now
        )
        prefs.updateLastAuditHash(hash)
        val entry = AuditLogEntity(
            userId = userId,
            action = action,
            pipeline = pipeline,
            detail = detail,
            status = status,
            latencyMs = latencyMs,
            integrityHash = hash,
            syncedToCloud = false,
            createdAtMs = now
        )
        db.opsDao().insertAuditLog(entry)
        if (!settings.localOnlyMode) {
            runCatching {
                cloud.appendAuditLog(
                    logId = entry.id,
                    action = entry.action,
                    pipeline = entry.pipeline,
                    detail = entry.detail,
                    status = entry.status,
                    latencyMs = entry.latencyMs,
                    integrityHash = entry.integrityHash
                )
                db.opsDao().markAuditSynced(entry.id)
            }
        }
    }

    suspend fun recordIncident(
        userId: String,
        severity: String,
        component: String,
        message: String,
        recoveryAction: String
    ) {
        val alert = IncidentAlertEntity(
            userId = userId,
            severity = severity,
            component = component,
            message = message,
            recoveryAction = recoveryAction,
            status = "open",
            syncedToCloud = false
        )
        db.opsDao().upsertIncident(alert)
        if (!prefs.settingsFlow.first().localOnlyMode) {
            runCatching {
                cloud.createIncident(
                    incidentId = alert.id,
                    severity = alert.severity,
                    component = alert.component,
                    message = alert.message,
                    recoveryAction = alert.recoveryAction
                )
                db.opsDao().upsertIncident(alert.copy(syncedToCloud = true))
            }
        }
    }

    suspend fun executeTerminalCommand(userId: String, rawCmd: String): Pair<String, Int> {
        val start = System.currentTimeMillis()
        val cmd = rawCmd.trim()
        if (cmd.isBlank()) return "" to 0
        val parts = cmd.split(Regex("\\s+"))
        val verb = parts[0].lowercase(Locale.US)
        val argStr = cmd.drop(verb.length).trim()
        val settings = prefs.settingsFlow.first()
        if (verb != "ask") {
            voicePersonalityEngine.resolveProfile(
                contextMode = personalityDriver.state.value.activeContextMode,
                weights = personalityDriver.state.value.effectiveWeights,
                isTerminalCommand = true,
                isCodingOrSystemExpert = true,
                adultModeUnlocked = settings.stealthDarkMode && settings.adultModeVerified
            )
        }

        var auditPipelineOverride: String? = null
        var auditActionOverride: String? = null

        val result: Pair<String, Int> = when (verb) {
            "help" -> buildString {
                appendLine("Sarah-Neural Console v1.0 — Available Commands:")
                appendLine("  apps list [--all] [--json]        Discover installed apps")
                appendLine("  apps info <pkg|name> [--json]     Inspect app package details & intents")
                appendLine("  apps open <pkg|name> [--json]     Launch app (e.g. gmail, maps, youtube)")
                appendLine("  apps search <name> [--json]       Search installed apps by name/pkg")
                appendLine("  apps intent <pkg> <share|view|send> [extras]  Dispatch typed app intent")
                appendLine("  apps guide <pkg|name> [--refresh] Show/cache voice playbook per app")
                appendLine("  screen read|tap|type|scroll|back|home [--json]  Control UI screen")
                appendLine("  notifications list|open <id> [--json]           Read/open notifications")
                appendLine("  doctor [--json]                   Check permissions for Full Voice Mode")
                appendLine("  shortcut list|run <trigger>|confirm|templates   Run chained voice macros")
                appendLine("  headtrack status|start|stop|calibrate|reset     Control Head & Gaze cursor")
                appendLine("  agent [level]        Show or set agent autonomy (off, cautious, balanced, hands-on)")
                appendLine("  sh <command>         Run a real shell command in Sarah's private sandbox (20 s, no network tools)")
                appendLine("  status               Show local neural & cloud sync telemetry")
                appendLine("  health check         Execute multi-point Sarah-Neural diagnostic health check")
                appendLine("  tensors [slice]      View internal state tensors (ReLU, Softmax, Hebbian, Room)")
                appendLine("  weight reset         Reset local & Room weight matrices to calibrated baseline")
                appendLine("  model inspect        Inspect filesDir/sarah_model/ weight matrices & norms")
                appendLine("  model train          Run experience replay MLP training loop")
                appendLine("  model service        Start MLPTrainingLoop Background Service pass")
                appendLine("  model prune          Prune near-zero activation nodes in Room & weights")
                appendLine("  model hebbian [txt]  Run Oja-Hebbian plasticity & inspect synaptic norm")
                appendLine("  memory search <q>    Semantic cosine + lexical search in Room")
                appendLine("  skills list          List learned skills & proficiency scores")
                appendLine("  skills evolve <topic> Propose a new self-authored skill upgrade")
                appendLine("  github repos         List repositories using encrypted PAT")
                appendLine("  github search <q>    Search GitHub repositories")
                appendLine("  github issues <o/r>  List open/closed/all issues for a repository")
                appendLine("  github prs <o/r>     Summarize pull request activity for a repository")
                appendLine("  github digest <o/r>  Combined issues & pull requests summary")
                appendLine("  monitor status|poll  Monitor watched GitHub repos & summarize issues/PRs")
                appendLine("  monitor add|rm <o/r> Watch or unwatch a GitHub repository")
                appendLine("  monitor start|stop   Start or stop automated background repo polling")
                appendLine("  github inspect <o/r> Browse repo tree & extract neural architecture")
                appendLine("  github read <o/r> <p> Retrieve & analyze repo file with Sarah-Neural")
                appendLine("  web fetch <url>      Fetch & index live web page")
                appendLine("  web search <query>   Query live web knowledge & extract KG triples")
                appendLine("  audit tail           Show last 6 SHA-256 chained audit logs")
                appendLine("  sync [strategy]      Run bidirectional Room<->Firestore & weight FedAvg sync")
                appendLine("  flush sync           Push & reconcile all pending offline Room data")
                appendLine("  ask <prompt>         Query Sarah-Neural directly")
                appendLine("  uname / uptime / free / df / cpu / ps / net / ls / cat / pwd / date / whoami / env / echo / sysinfo")
                append("  clear                Clear terminal output buffer")
            } to 0

            "status" -> {
                val m = neuralEngine.getMetrics()
                val unsynced = countPendingSync(userId)
                buildString {
                    appendLine("Core Engine   : Sarah-Neural-v1 (${m.parameterCount} params)")
                    appendLine("Model Path    : ${m.installedPath}")
                    appendLine("Disk Footprint: ${m.totalBytes / 1024} KB (Healthy=${m.isHealthy})")
                    appendLine("Epochs / Loss : ${m.epochsTrained} epochs | loss=${"%.4f".format(Locale.US, m.lastTrainingLoss)}")
                    appendLine("Network / Sync: ${if (isNetworkOnline()) "ONLINE" else "OFFLINE"} | pending=$unsynced")
                    append("GitHub Vault  : ${if (settings.hasGithubToken) "AES-256-GCM PAT Active" else "Not configured"}")
                } to 0
            }

            "model" -> when (parts.getOrNull(1)?.lowercase(Locale.US)) {
                "inspect" -> {
                    val m = neuralEngine.getMetrics()
                    val hebb = neuralEngine.getHebbianTelemetry()
                    val roomMatrices = neuralRepository.getWeightMatricesSnapshot()
                    val roomAct = neuralEngine.getPersistedActivationState()
                    val roomNodes = neuralEngine.getHebbianMemoryNodes()
                    buildString {
                        appendLine("Local Storage Directory: ${m.installedPath}")
                        m.artifacts.forEach { art ->
                            appendLine("  • ${art.fileName.padEnd(28)} ${art.sizeBytes} B  (${art.description})")
                        }
                        appendLine("Room SQLite Neural Store: ${roomMatrices.size} matrices | ${roomNodes.size} Hebbian nodes")
                        roomAct?.let { act ->
                            appendLine("Persisted Activation   : ${act.activeExpertLabel} (${(act.confidence * 100).toInt()}%) | energy=${"%.3f".format(Locale.US, act.synapticEnergy)}")
                        }
                        appendLine("MLP Accuracy: ${(m.mlpTrainingAccuracy * 100).toInt()}% | Loss: ${"%.4f".format(Locale.US, m.lastTrainingLoss)}")
                        appendLine("Hebbian Synapses: steps=${hebb.stepsTotal} | ||W_lat||F=${"%.3f".format(Locale.US, hebb.latentFrobeniusNorm)} | ||H||F=${"%.3f".format(Locale.US, hebb.bridgeFrobeniusNorm)} | active=${(hebb.activeSynapseRatio * 100).toInt()}%")
                        append("KG Triples: ${m.kgTripleCount} | N-Gram States: ${m.ngramStatesCount}")
                    } to 0
                }
                "train" -> {
                    val mems = db.memoryDao().getMemoriesSnapshot(userId)
                    val rep = neuralEngine.updateWeightsBatch(mems)
                    "Replay Complete: ${rep.samplesTrained} samples | loss ${"%.4f".format(Locale.US, rep.avgLossBefore)} → ${"%.4f".format(Locale.US, rep.avgLossAfter)} | acc=${(rep.accuracyAfter * 100).toInt()}% | hebbian=${rep.hebbianUpdatesTotal} (${rep.durationMs}ms)" to 0
                }
                "service" -> {
                    MLPTrainingLoop.start(context, userId, epochs = 4, asForeground = false)
                    "Started MLPTrainingLoop Background Service (phase=${MLPTrainingLoop.statusFlow.value.phase}). Check Neural State tab for live metrics." to 0
                }
                "hebbian" -> {
                    val sample = parts.drop(2).joinToString(" ")
                        .ifBlank { "self-improving on-device neural architecture and memory recall" }
                    val t = neuralEngine.triggerHebbianLearning(sample, CognitiveExpert.MEMORY_RECALL, reward = 0.9f)
                    "Hebbian Plasticity Updated: steps=${t.stepsTotal} | ||W_lat||F=${"%.3f".format(Locale.US, t.latentFrobeniusNorm)} | ||H_bridge||F=${"%.3f".format(Locale.US, t.bridgeFrobeniusNorm)} | active=${(t.activeSynapseRatio * 100).toInt()}%" to 0
                }
                "tensors", "state" -> inspectStateTensorsForTerminal(parts.getOrNull(2))
                "health", "diagnose", "diagnostics" -> executeDiagnosticHealthCheck(userId, settings)
                "reset" -> executeManualWeightResetForTerminal()
                "prune" -> executeWeightPruningForTerminal(userId)
                else -> "Usage: model inspect | model train | model service | model prune | model hebbian [prompt] | model tensors | model health | model reset" to 1
            }

            "prune" -> executeWeightPruningForTerminal(userId)

            "tensors", "tensor" -> inspectStateTensorsForTerminal(parts.getOrNull(1))

            "health", "diagnose", "diagnostics" -> executeDiagnosticHealthCheck(userId, settings)

            "weight" -> when (parts.getOrNull(1)?.lowercase(Locale.US)) {
                "reset" -> executeManualWeightResetForTerminal()
                "inspect", "tensors" -> inspectStateTensorsForTerminal(parts.getOrNull(2))
                else -> "Usage: weight reset | weight tensors" to 1
            }

            "reset" -> {
                val sub = parts.getOrNull(1)?.lowercase(Locale.US)
                if (sub == null || sub == "weights" || sub == "model") {
                    executeManualWeightResetForTerminal()
                } else {
                    "Usage: reset weights | weight reset | model reset" to 1
                }
            }

            "memory" -> {
                val q = cmd.removePrefix("memory").trim().removePrefix("search").trim()
                val vec = neuralEngine.encode(q)
                val hits = db.memoryDao().getMemoriesSnapshot(userId)
                    .map { it to neuralEngine.cosineSimilarityCsv(vec, it.vectorCsv) }
                    .sortedByDescending { it.second }
                    .take(5)
                if (hits.isEmpty()) "No local memories indexed yet." to 0
                else hits.joinToString("\n") { (m, s) ->
                    "[${m.source.uppercase(Locale.US)} ${(s * 100).toInt()}%] ${m.content.take(120).replace("\n", " ")}"
                } to 0
            }

            "skills" -> when (parts.getOrNull(1)?.lowercase(Locale.US)) {
                "list" -> {
                    val list = db.skillDao().getSkillsSnapshot(userId)
                    list.joinToString("\n") {
                        "• ${it.name} [${it.domain}] — ${(it.proficiency * 100).toInt()}% (${it.usageCount} runs, v${it.version})"
                    } to 0
                }
                "evolve" -> {
                    val topic = parts.drop(2).joinToString(" ").ifBlank { "Memory & Reasoning" }
                    val evo = SkillEvolutionEntity(
                        userId = userId,
                        title = "Prompt & Heuristic Evolution: $topic",
                        moduleName = "SarahCognitiveRouter",
                        rationale = "Triggered via terminal `skills evolve` to refine domain routing and KG weights for $topic.",
                        proposedDiff = "+ Add boosted bigram anchor for '$topic'\n+ Increase KG 2-hop weight by +0.08",
                        status = "pending"
                    )
                    db.skillDao().upsertEvolution(evo)
                    runCatching {
                        cloud.createEvolution(evo.id, evo.title, evo.moduleName, evo.rationale, evo.proposedDiff, "pending")
                    }
                    "Created evolution proposal [${evo.id.take(8)}] for '$topic'. Review it in Memory & Skills!" to 0
                }
                else -> "Usage: skills list | skills evolve <topic>" to 1
            }

            "github", "gh" -> {
                if (settings.localOnlyMode) {
                    "DENIED: Local-Only Privacy Mode is active — GitHub network access is disabled." to 2
                } else if (!settings.allowGithubAccess) {
                    "DENIED: GitHub access is disabled in Admin Ops Security Policy." to 2
                } else {
                    val pat = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat)
                    when (parts.getOrNull(1)?.lowercase(Locale.US)) {
                        "repos" -> {
                            if (pat.isBlank()) "No encrypted GitHub PAT configured. Add one in Workspace tab." to 1
                            else gitHubIntegrationTool.listMyRepos(pat).fold(
                                onSuccess = { repos ->
                                    repos.take(10).joinToString("\n") {
                                        "${it.fullName} (${it.language ?: "?"}) ★${it.stars}"
                                    } to 0
                                },
                                onFailure = { "GitHub API error: ${it.localizedMessage}" to 1 }
                            )
                        }
                        "inspect", "browse" -> {
                            val ownerRepo = parts.getOrNull(2).orEmpty()
                            val path = parts.getOrNull(3).orEmpty()
                            val slash = ownerRepo.split("/")
                            if (slash.size != 2) {
                                "Usage: github inspect <owner/repo> [path]" to 1
                            } else {
                                gitHubIntegrationTool.browseRepositoryTree(
                                    owner = slash[0],
                                    repo = slash[1],
                                    path = path,
                                    token = pat.ifBlank { null },
                                    neuralEngine = neuralEngine
                                ).fold(
                                    onSuccess = { snap ->
                                        "${snap.summaryText}\n• Learned +${snap.triplesLearned} KG triples" to 0
                                    },
                                    onFailure = { "Browse failed: ${it.localizedMessage}" to 1 }
                                )
                            }
                        }
                        "read" -> {
                            val ownerRepo = parts.getOrNull(2).orEmpty()
                            val path = parts.getOrNull(3).orEmpty()
                            val slash = ownerRepo.split("/")
                            if (slash.size != 2 || path.isBlank()) {
                                "Usage: github read <owner/repo> <file/path>" to 1
                            } else {
                                gitHubIntegrationTool.retrieveAndAnalyzeFile(
                                    owner = slash[0],
                                    repo = slash[1],
                                    path = path,
                                    token = pat.ifBlank { null },
                                    neuralEngine = neuralEngine
                                ).fold(
                                    onSuccess = { analysis ->
                                        "${analysis.summaryReport}\n---\n${analysis.content.take(1200)}" to 0
                                    },
                                    onFailure = { "Read failed: ${it.localizedMessage}" to 1 }
                                )
                            }
                        }
                        "search" -> {
                            val q = parts.drop(2).joinToString(" ")
                            if (q.isBlank()) "Usage: github search <query>" to 1
                            else gitHubActivityService.searchRepositories(q, pat.ifBlank { null }).fold(
                                onSuccess = { it.summaryText to 0 },
                                onFailure = { "GitHub search failed: ${it.localizedMessage}" to 1 }
                            )
                        }
                        "issues" -> {
                            val ownerRepo = parts.getOrNull(2).orEmpty()
                            val state = parts.getOrNull(3) ?: "open"
                            val slash = ownerRepo.split("/")
                            if (slash.size != 2) "Usage: github issues <owner/repo> [open|closed|all]" to 1
                            else gitHubActivityService.listRepositoryIssues(
                                owner = slash[0],
                                repo = slash[1],
                                state = state,
                                token = pat.ifBlank { null },
                                neuralEngine = neuralEngine
                            ).fold(
                                onSuccess = { it.summaryText to 0 },
                                onFailure = { "Issues fetch failed: ${it.localizedMessage}" to 1 }
                            )
                        }
                        "prs", "pulls" -> {
                            val ownerRepo = parts.getOrNull(2).orEmpty()
                            val state = parts.getOrNull(3) ?: "all"
                            val slash = ownerRepo.split("/")
                            if (slash.size != 2) "Usage: github prs <owner/repo> [open|closed|all]" to 1
                            else gitHubActivityService.summarizePullRequestActivity(
                                owner = slash[0],
                                repo = slash[1],
                                state = state,
                                token = pat.ifBlank { null },
                                neuralEngine = neuralEngine
                            ).fold(
                                onSuccess = { it.narrativeSummary to 0 },
                                onFailure = { "PR summary failed: ${it.localizedMessage}" to 1 }
                            )
                        }
                        "digest", "summary" -> executeGithubMonitorSubcommand(
                            userId = userId,
                            pat = pat,
                            subArgs = listOf("summary") + parts.drop(2)
                        )
                        "watch" -> executeGithubMonitorSubcommand(
                            userId = userId,
                            pat = pat,
                            subArgs = listOf("add") + parts.drop(2)
                        )
                        "unwatch" -> executeGithubMonitorSubcommand(
                            userId = userId,
                            pat = pat,
                            subArgs = listOf("remove") + parts.drop(2)
                        )
                        "monitor" -> executeGithubMonitorSubcommand(
                            userId = userId,
                            pat = pat,
                            subArgs = parts.drop(2)
                        )
                        else -> "Usage: github repos | search <q> | issues <o/r> | prs <o/r> | digest <o/r> | monitor <status|add|rm|summary|poll|start|stop> | inspect <o/r> | read <o/r> <path>" to 1
                    }
                }
            }

            "monitor" -> {
                if (settings.localOnlyMode) {
                    "DENIED: Local-Only Privacy Mode is active — GitHub repository monitoring is disabled." to 2
                } else if (!settings.allowGithubAccess) {
                    "DENIED: GitHub access is disabled in Admin Ops Security Policy." to 2
                } else {
                    val pat = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat)
                    executeGithubMonitorSubcommand(
                        userId = userId,
                        pat = pat,
                        subArgs = parts.drop(1)
                    )
                }
            }

            "web" -> {
                if (settings.localOnlyMode) {
                    "DENIED: Local-Only Privacy Mode is active — Live Web Research is disabled." to 2
                } else if (!settings.allowWebResearch) {
                    "DENIED: Web research is disabled in Admin Ops Security Policy." to 2
                } else {
                    when (parts.getOrNull(1)?.lowercase(Locale.US)) {
                        "fetch" -> {
                            val url = parts.getOrNull(2).orEmpty()
                            if (url.isBlank()) "Usage: web fetch <https://...>" to 1
                            else runWebResearchAndRefine(userId, url).fold(
                                onSuccess = { rep ->
                                    "${rep.researchResult.title} (${rep.researchResult.wordCount} words, +${rep.triplesLearned} KG triples, loss ${"%.4f".format(Locale.US, rep.lossAfter)})\n${rep.researchResult.summaryText.take(1000)}" to 0
                                },
                                onFailure = { "Web fetch error: ${it.localizedMessage}" to 1 }
                            )
                        }
                        "search" -> {
                            val q = parts.drop(2).joinToString(" ")
                            if (q.isBlank()) "Usage: web search <topic>" to 1
                            else runWebResearchAndRefine(userId, q).fold(
                                onSuccess = { rep ->
                                    "${rep.researchResult.title} (${rep.researchResult.sourceUrl}, +${rep.triplesLearned} triples, hebbian=${rep.hebbianStepsAfter})\n${rep.researchResult.summaryText.take(900)}" to 0
                                },
                                onFailure = { "Search error: ${it.localizedMessage}" to 1 }
                            )
                        }
                        else -> "Usage: web fetch <url> | web search <query>" to 1
                    }
                }
            }

            "agent" -> {
                val arg = parts.getOrNull(1)
                val level = com.example.ai.agent.AutonomyLevel.parse(arg)
                val current = com.example.ai.agent.AutonomyLevel.parse(settings.agentAutonomy)
                    ?: com.example.ai.agent.AutonomyLevel.BALANCED
                when {
                    arg == null -> buildString {
                        appendLine("Agent autonomy: ${current.label} - ${current.blurb}")
                        appendLine("Change it with: agent off | cautious | balanced | hands-on")
                        append("Ask for a multi-step job in chat, or start a message with 'agent:' to force it.")
                    } to 0
                    level == null -> "Usage: agent [off|cautious|balanced|hands-on]" to 2
                    else -> {
                        prefs.setAgentAutonomy(level.label)
                        "Agent autonomy set to ${level.label}. ${level.blurb}" to 0
                    }
                }
            }

            "sh", "bash" -> {
                auditPipelineOverride = "SHELL"
                auditActionOverride = "SHELL_EXEC"
                if (argStr.isBlank()) {
                    "Usage: sh <command>   (runs in Sarah's private sandbox folder, 20 s limit, no network tools)" to 2
                } else {
                    runRealShell(argStr, settings.localOnlyMode, agentInitiated = false)
                }
            }

            "audit" -> {
                val logs = db.opsDao().observeAuditLogs(userId).first().take(6)
                if (logs.isEmpty()) "Audit log is empty." to 0
                else logs.joinToString("\n") {
                    "[${it.status}] ${it.pipeline}:${it.action} (${it.latencyMs}ms) #${it.integrityHash.take(10)}"
                } to 0
            }

            "flush" -> {
                val summary = flushPendingSyncDetailed(userId)
                formatSyncSummaryForTerminal(summary) to if (summary.errors.isEmpty()) 0 else 1
            }

            "sync" -> {
                val strategyArg = parts.getOrNull(1)?.uppercase(Locale.US)
                val strategy = when (strategyArg) {
                    "LOCAL", "LOCAL_WINS" -> ConflictResolutionStrategy.LOCAL_WINS
                    "REMOTE", "REMOTE_WINS" -> ConflictResolutionStrategy.REMOTE_WINS
                    "EPOCH", "HIGHER_EPOCH_WINS" -> ConflictResolutionStrategy.HIGHER_EPOCH_WINS
                    "LWW", "LAST_WRITE_WINS" -> ConflictResolutionStrategy.LAST_WRITE_WINS
                    else -> ConflictResolutionStrategy.FEDERATED_AVG
                }
                val summary = flushPendingSyncDetailed(userId, strategy)
                formatSyncSummaryForTerminal(summary) to if (summary.errors.isEmpty()) 0 else 1
            }

            "ask" -> {
                if (argStr.isBlank()) "Usage: ask <your question>" to 1
                else {
                    var finalMsg = ""
                    respondStreaming(userId, argStr).collect { upd ->
                        if (upd is SarahStreamUpdate.Complete) finalMsg = upd.message.text
                    }
                    finalMsg to 0
                }
            }

            "shortcut", "shortcuts", "macro", "macros" -> {
                shortcutSyncManager.ensureSeeded(userId)
                val sub = parts.getOrNull(1)?.lowercase(Locale.US) ?: "list"
                when (sub) {
                    "list", "ls" -> {
                        val all = shortcutSyncManager.getShortcutsSnapshot(userId)
                        if (all.isEmpty()) {
                            "No command shortcuts saved yet." to 0
                        } else {
                            all.joinToString("\n") { sc ->
                                val stateTag = if (sc.isEnabled) "ON " else "OFF"
                                "[$stateTag] ${sc.name} (trigger=\"${sc.triggerPhrase}\", ${sc.steps.size} steps, runs=${sc.runCount})"
                            } to 0
                        }
                    }
                    "templates" -> {
                        com.example.shortcuts.CommandShortcut.starterTemplates(userId)
                            .joinToString("\n") { t ->
                                "• ${t.name} — say \"${t.triggerPhrase}\" (${t.steps.size} steps)"
                            } to 0
                    }
                    "confirm", "approve", "resume" -> {
                        val resumed = shortcutEngine.approveAndResumePending(userId, createShortcutExecutionEnvironment())
                        if (resumed == null) {
                            "No paused shortcut awaiting confirmation." to 1
                        } else {
                            val code = when (resumed.status) {
                                com.example.shortcuts.ShortcutExecutionStatus.COMPLETED -> 0
                                com.example.shortcuts.ShortcutExecutionStatus.BLOCKED -> 2
                                com.example.shortcuts.ShortcutExecutionStatus.PAUSED_CONFIRMATION -> 3
                                else -> 1
                            }
                            com.example.shortcuts.CommandShortcutEngine.formatExecutionMarkdown(resumed) to code
                        }
                    }
                    "cancel", "stop" -> {
                        val cancelled = shortcutEngine.cancelPendingShortcut(userId, createShortcutExecutionEnvironment())
                        if (cancelled == null) {
                            "No paused shortcut to cancel." to 1
                        } else {
                            cancelled.summaryMessage to 0
                        }
                    }
                    "run", "exec", "trigger" -> {
                        val target = parts.drop(2).joinToString(" ").trim()
                        if (target.isBlank()) {
                            "Usage: shortcut run <trigger|name|id>" to 1
                        } else {
                            val found = shortcutEngine.findByQuery(userId, target)
                            if (found == null) {
                                "No command shortcut matched '$target'. Run `shortcut list`." to 1
                            } else {
                                val res = shortcutEngine.executeShortcut(
                                    userId = userId,
                                    shortcut = found,
                                    env = createShortcutExecutionEnvironment(),
                                    viaVoice = false
                                )
                                val code = when (res.status) {
                                    com.example.shortcuts.ShortcutExecutionStatus.COMPLETED -> 0
                                    com.example.shortcuts.ShortcutExecutionStatus.BLOCKED -> 2
                                    com.example.shortcuts.ShortcutExecutionStatus.PAUSED_CONFIRMATION -> 3
                                    else -> 1
                                }
                                com.example.shortcuts.CommandShortcutEngine.formatExecutionMarkdown(res) to code
                            }
                        }
                    }
                    else -> {
                        val fallbackFound = shortcutEngine.findByQuery(userId, argStr)
                        if (fallbackFound != null) {
                            val res = shortcutEngine.executeShortcut(
                                userId = userId,
                                shortcut = fallbackFound,
                                env = createShortcutExecutionEnvironment(),
                                viaVoice = false
                            )
                            val code = when (res.status) {
                                com.example.shortcuts.ShortcutExecutionStatus.COMPLETED -> 0
                                com.example.shortcuts.ShortcutExecutionStatus.BLOCKED -> 2
                                com.example.shortcuts.ShortcutExecutionStatus.PAUSED_CONFIRMATION -> 3
                                else -> 1
                            }
                            com.example.shortcuts.CommandShortcutEngine.formatExecutionMarkdown(res) to code
                        } else {
                            "Usage: shortcut list | shortcut templates | shortcut run <trigger|name> | shortcut confirm | shortcut cancel" to 1
                        }
                    }
                }
            }

            "headtrack", "headtracking", "gaze" -> {
                val sub = parts.getOrNull(1)?.lowercase(Locale.US) ?: "status"
                when (sub) {
                    "status", "info" -> {
                        val st = headGazeController.state.value
                        buildString {
                            appendLine("Head & Gaze Control: ${st.status.label} (enabled=${st.config.enabled})")
                            appendLine("  Backend      : ${st.detectorBackend}")
                            appendLine("  Permissions  : camera=${st.cameraPermissionGranted} | accessibility=${st.accessibilityServiceEnabled}")
                            appendLine("  Cursor /Pose : (${"%.2f".format(Locale.US, st.normalizedCursorX)}, ${"%.2f".format(Locale.US, st.normalizedCursorY)}) yaw=${"%.1f".format(Locale.US, st.smoothedYawDeg)}° pitch=${"%.1f".format(Locale.US, st.smoothedPitchDeg)}°")
                            appendLine("  Calibration  : yaw0=${"%.1f".format(Locale.US, st.config.calibratedCenterYawDeg)}° pitch0=${"%.1f".format(Locale.US, st.config.calibratedCenterPitchDeg)}°")
                            append("  Dwell / Speed: ${st.config.dwellTimeMs}ms | sens=(${"%.2f".format(Locale.US, st.config.sensitivityX)}x, ${"%.2f".format(Locale.US, st.config.sensitivityY)}x) | triggers=${st.triggersFired}")
                        } to 0
                    }
                    "start", "on", "enable" -> {
                        headGazeController.setEnabled(true)
                        "Head & Gaze Navigation enabled (dwell=${headGazeController.state.value.config.dwellTimeMs}ms)." to 0
                    }
                    "stop", "off", "disable" -> {
                        headGazeController.setEnabled(false)
                        "Head & Gaze Navigation paused (standby)." to 0
                    }
                    "calibrate", "cal", "center" -> {
                        headGazeController.startCalibration(enableAfterCalibration = true)
                        "Calibrating neutral center pose (look straight at center for ~1s)..." to 0
                    }
                    "reset", "zero" -> {
                        headGazeController.resetCalibration()
                        "Head & Gaze center calibration reset to 0°." to 0
                    }
                    "resume" -> {
                        headGazeController.resumeFromPause()
                        "Resumed Head & Gaze Navigation." to 0
                    }
                    "dwell" -> {
                        val ms = parts.getOrNull(2)?.toLongOrNull()
                        if (ms == null) {
                            "Usage: headtrack dwell <450..2200>" to 1
                        } else {
                            val nextCfg = headGazeController.state.value.config.copy(dwellTimeMs = ms).clamped()
                            headGazeController.applyConfig(nextCfg, notifyPersistence = true)
                            "Set Head-Tracking dwell click hold to ${nextCfg.dwellTimeMs}ms." to 0
                        }
                    }
                    "sensitivity", "sens", "speed" -> {
                        val s = parts.getOrNull(2)?.toFloatOrNull()
                        if (s == null) {
                            "Usage: headtrack sensitivity <0.5..3.0>" to 1
                        } else {
                            val nextCfg = headGazeController.state.value.config.copy(sensitivityX = s, sensitivityY = s).clamped()
                            headGazeController.applyConfig(nextCfg, notifyPersistence = true)
                            "Set Head-Tracking speed to ${"%.2f".format(Locale.US, nextCfg.sensitivityX)}x." to 0
                        }
                    }
                    else -> "Usage: headtrack status | start | stop | calibrate | reset | dwell <ms> | sensitivity <0.5..3.0>" to 1
                }
            }

            "confirm", "approve" -> {
                val pendingCmd = pendingTerminalAppsCliCommand
                if (pendingCmd.isNullOrBlank()) {
                    "No pending Apps CLI action awaiting confirmation." to 1
                } else {
                    pendingTerminalAppsCliCommand = null
                    val parsed = com.example.appscli.AppsCliParser.parse(pendingCmd)
                    val asJson = (parsed as? com.example.appscli.AppsCliParser.ParseResult.Success)?.command?.asJson
                        ?: pendingCmd.contains("--json")
                    val outcome = appsCliEngine.execute(pendingCmd, fromAiTool = false)
                    outcome.launchIntent?.let { dispatchAppsCliLaunchIntent(it, outcome.humanText, outcome.chooserTitle) }
                    sceneDirector.clearConfirmation()
                    auditPipelineOverride = "APPS_CLI"
                    auditActionOverride = outcome.auditActionName
                    v2ActionLog.record(
                        lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                        action = outcome.auditActionName,
                        tier = com.example.ai.v2.ToolPermissionTier.TIER_B_CONFIRM,
                        outcome = if (outcome.exitCode == 0) "CONFIRMED" else "ERROR_${outcome.exitCode}"
                    )
                    outcome.renderOutput(asJson) to outcome.exitCode
                }
            }

            else -> {
                if (com.example.appscli.AppsCliCommandRegistry.isAppsCliCommand(cmd)) {
                    val parsed = com.example.appscli.AppsCliParser.parse(cmd)
                    val asJson = (parsed as? com.example.appscli.AppsCliParser.ParseResult.Success)?.command?.asJson
                        ?: (parsed as? com.example.appscli.AppsCliParser.ParseResult.Error)?.asJson
                        ?: cmd.split(Regex("\\s+")).any { it == "--json" || it == "-j" }
                    val outcome = appsCliEngine.execute(cmd, fromAiTool = false)
                    auditPipelineOverride = "APPS_CLI"
                    auditActionOverride = outcome.auditActionName
                    if (outcome.requiresConfirmation) {
                        pendingTerminalAppsCliCommand = outcome.pendingConfirmationCommand
                        outcome.pendingConfirmationCommand?.let { confirmCmd ->
                            buildConfirmToolCallForAppsCli(confirmCmd)?.let { vCall ->
                                sceneDirector.showConfirmation(
                                    com.example.ai.v2.PendingToolConfirmation(
                                        call = vCall,
                                        humanSummary = outcome.confirmationSummary ?: "Confirm Apps CLI action",
                                        riskNote = outcome.confirmationRiskNote ?: "Sensitive action requires confirmation."
                                    )
                                )
                            }
                        }
                    } else {
                        pendingTerminalAppsCliCommand = null
                        outcome.launchIntent?.let {
                            dispatchAppsCliLaunchIntent(it, outcome.humanText, outcome.chooserTitle)
                        }
                    }
                    v2ActionLog.record(
                        lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                        action = outcome.auditActionName,
                        tier = if (outcome.requiresConfirmation) {
                            com.example.ai.v2.ToolPermissionTier.TIER_B_CONFIRM
                        } else {
                            com.example.ai.v2.ToolPermissionTier.TIER_A_AUTO
                        },
                        outcome = when {
                            outcome.blockedSecureScreen -> "BLOCKED_SECURE"
                            outcome.requiresConfirmation -> "AWAITING_CONFIRM"
                            outcome.exitCode == 0 -> "EXECUTED"
                            else -> "ERROR_${outcome.exitCode}"
                        }
                    )
                    outcome.renderOutput(asJson) to outcome.exitCode
                } else if (sandboxedTerminal.isLocalSystemCommand(cmd)) {
                    val block = sandboxedTerminal.execute(cmd)
                    block.output to block.exitCode
                } else {
                    // Treat unknown input as natural-language query or math expression
                    val math = neuralEngine.tryEvaluateMath(cmd)
                    if (math != null) {
                        "Result: $math" to 0
                    } else {
                        "Unknown command '$verb'. Type `help` for commands or `ask $cmd` to talk with Sarah." to 1
                    }
                }
            }
        }

        val duration = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        recordAudit(
            userId = userId,
            action = auditActionOverride ?: "TERMINAL_${verb.uppercase(Locale.US).take(24)}",
            pipeline = auditPipelineOverride ?: "TERMINAL",
            detail = "cmd='$cmd' exit=${result.second}",
            status = when (result.second) {
                0 -> "SUCCESS"
                2 -> "DENIED"
                else -> "WARNING"
            },
            latencyMs = duration
        )
        return result
    }

    private suspend fun executeGithubMonitorSubcommand(
        userId: String,
        pat: String,
        subArgs: List<String>
    ): Pair<String, Int> {
        val action = subArgs.firstOrNull()?.lowercase(Locale.US) ?: "status"
        return when (action) {
            "status", "list", "ls" -> gitHubMonitorService.formatStatusForTerminal() to 0

            "add", "watch" -> {
                val repoArg = subArgs.getOrNull(1).orEmpty()
                if (repoArg.isBlank()) {
                    "Usage: github monitor add <owner/repo>" to 1
                } else {
                    gitHubMonitorService.watchRepository(
                        rawRepo = repoArg,
                        userId = userId,
                        fetchImmediately = true
                    ).fold(
                        onSuccess = { digest ->
                            if (digest != null) {
                                "Now monitoring `${digest.fullName}`:\n${digest.terminalSummary}" to 0
                            } else {
                                "Added `$repoArg` to GitHub monitor watchlist." to 0
                            }
                        },
                        onFailure = { "Monitor add failed: ${it.localizedMessage}" to 1 }
                    )
                }
            }

            "remove", "rm", "unwatch", "del" -> {
                val repoArg = subArgs.getOrNull(1).orEmpty()
                if (repoArg.isBlank()) {
                    "Usage: github monitor remove <owner/repo>" to 1
                } else {
                    gitHubMonitorService.unwatchRepository(repoArg).fold(
                        onSuccess = { remaining ->
                            "Removed `$repoArg` from monitor watchlist. Remaining: ${if (remaining.isEmpty()) "(none)" else remaining.joinToString(", ")}" to 0
                        },
                        onFailure = { "Remove failed: ${it.localizedMessage}" to 1 }
                    )
                }
            }

            "summary", "digest", "report" -> {
                val repoArg = subArgs.getOrNull(1).orEmpty()
                if (repoArg.isNotBlank()) {
                    val parsed = GitHubMonitorService.parseOwnerRepo(repoArg)
                    if (parsed == null) {
                        "Usage: github monitor summary <owner/repo>" to 1
                    } else {
                        gitHubMonitorService.summarizeRepositoryActivity(
                            owner = parsed.first,
                            repo = parsed.second,
                            token = pat.ifBlank { null },
                            recordCursor = true
                        ).fold(
                            onSuccess = { digest -> digest.terminalSummary to 0 },
                            onFailure = { "Summary failed: ${it.localizedMessage}" to 1 }
                        )
                    }
                } else {
                    gitHubMonitorService.pollAllWatchedRepositories(
                        userId = userId,
                        emitToTerminalOnSuccess = false
                    ).fold(
                        onSuccess = { batch ->
                            batch.combinedTerminalSummary to if (batch.errors.isEmpty()) 0 else 2
                        },
                        onFailure = { "Monitor summary failed: ${it.localizedMessage}" to 1 }
                    )
                }
            }

            "poll", "sync", "refresh", "check" -> {
                gitHubMonitorService.pollAllWatchedRepositories(
                    userId = userId,
                    emitToTerminalOnSuccess = false
                ).fold(
                    onSuccess = { batch ->
                        batch.combinedTerminalSummary to if (batch.errors.isEmpty()) 0 else 2
                    },
                    onFailure = { "Monitor poll failed: ${it.localizedMessage}" to 1 }
                )
            }

            "start", "on", "enable" -> {
                val intervalSec = subArgs.getOrNull(1)?.toIntOrNull()
                    ?: prefs.settingsFlow.first().githubMonitorIntervalSec
                gitHubMonitorService.startMonitoring(
                    scope = monitorScope,
                    userId = userId,
                    intervalSeconds = intervalSec
                )
                val repos = prefs.settingsFlow.first().watchedGithubRepos
                "Started Sarah GitHub Monitor Service (interval=${intervalSec.coerceIn(30, 86400)}s, watchlist=${repos.size} repo(s)). New issue & PR digests will stream here." to 0
            }

            "stop", "off", "disable" -> {
                gitHubMonitorService.stopMonitoring(monitorScope)
                "Stopped Sarah GitHub Monitor Service." to 0
            }

            else -> "Usage: github monitor [status | add <o/r> | rm <o/r> | summary [o/r] | poll | start [sec] | stop]" to 1
        }
    }

    suspend fun countPendingSync(userId: String): Int {
        return dataSyncManager.countPendingLocalItems(userId)
    }

    suspend fun flushPendingSync(
        userId: String,
        strategy: ConflictResolutionStrategy = ConflictResolutionStrategy.FEDERATED_AVG
    ): Int {
        if (prefs.settingsFlow.first().localOnlyMode) return 0
        return dataSyncManager.syncAll(userId, strategy).totalSyncedCount
    }

    suspend fun flushPendingSyncDetailed(
        userId: String,
        strategy: ConflictResolutionStrategy = ConflictResolutionStrategy.FEDERATED_AVG
    ): SyncSummary {
        if (prefs.settingsFlow.first().localOnlyMode) {
            return SyncSummary(
                strategy = strategy,
                errors = listOf("Cloud sync blocked: Local-Only Privacy Mode is active.")
            )
        }
        return dataSyncManager.syncAll(userId, strategy)
    }

    private fun formatSyncSummaryForTerminal(summary: SyncSummary): String = buildString {
        appendLine("DataSyncManager (${summary.strategy.name}): ${summary.totalSyncedCount} synced")
        appendLine("  Memories : +${summary.memoriesPushed} pushed, +${summary.memoriesPulled} pulled")
        appendLine("  Hebbian  : +${summary.hebbianNodesPushed} pushed, +${summary.hebbianNodesPulled} pulled, ${summary.hebbianNodesMerged} merged")
        appendLine("  Assoc/Act: +${summary.associationsPushed} pushed, +${summary.associationsPulled} pulled | activationSynced=${summary.activationStateSynced}")
        appendLine("  Ops/Meta : ${summary.skillsPushed}/${summary.skillsPulled} skills(p/l), ${summary.evolutionsPushed}/${summary.evolutionsPulled} evo(p/l), ${summary.auditsPushed} audits")
        summary.matrixDecisions.forEach { d ->
            appendLine("  Matrix[${d.matrixId}]: ${d.outcome.name} rev=${d.resolvedRevision} ep=${d.resolvedEpochs} loss=${"%.4f".format(Locale.US, d.resolvedLoss)}")
        }
        if (summary.errors.isNotEmpty()) {
            append("Errors: ${summary.errors.joinToString("; ").take(320)}")
        } else {
            append("Status: Clean Room <-> Firestore consistency verified.")
        }
    }

    suspend fun runWebResearchAndRefine(userId: String, input: String): Result<WebRefinementReport> {
        val settings = prefs.settingsFlow.first()
        if (settings.localOnlyMode) {
            return Result.failure(IllegalStateException("Web research blocked: Local-Only Privacy Mode is active."))
        }
        if (!settings.allowWebResearch) {
            return Result.failure(IllegalStateException("Web research disabled in Admin Ops Security Policy."))
        }
        return webResearchTool.fetchAndRefine(input, neuralEngine).onSuccess { rep ->
            persistMemory(
                userId = userId,
                content = "Web [${rep.researchResult.title} | ${rep.researchResult.sourceUrl}]: ${rep.researchResult.summaryText.take(1200)}",
                source = "web",
                tags = listOf("web", "research"),
                importance = 0.86
            )
            recordAudit(
                userId = userId,
                action = "WEB_TOOL_REFINE",
                pipeline = "WEB",
                detail = "${rep.researchResult.sourceUrl} (+${rep.triplesLearned} KG triples, hebbian=${rep.hebbianStepsAfter}, loss=${"%.4f".format(Locale.US, rep.lossAfter)})",
                status = "SUCCESS",
                latencyMs = rep.researchResult.fetchMs
            )
        }
    }

    suspend fun refineFromBrowserSnapshot(
        userId: String,
        url: String,
        title: String,
        domText: String
    ): Result<WebRefinementReport> {
        val settings = prefs.settingsFlow.first()
        if (settings.localOnlyMode) {
            return Result.failure(IllegalStateException("Browser refinement blocked: Local-Only Privacy Mode is active."))
        }
        if (!settings.allowWebResearch) {
            return Result.failure(IllegalStateException("Web research disabled in Admin Ops Security Policy."))
        }
        return webResearchTool.refineFromBrowserSnapshot(
            url = url,
            title = title,
            extractedDomText = domText,
            neuralEngine = neuralEngine
        ).onSuccess { rep ->
            persistMemory(
                userId = userId,
                content = "Browser [${rep.researchResult.title} | ${rep.researchResult.sourceUrl}]: ${rep.researchResult.summaryText.take(1200)}",
                source = "web",
                tags = listOf("web", "browser"),
                importance = 0.88
            )
            recordAudit(
                userId = userId,
                action = "BROWSER_DOM_REFINE",
                pipeline = "WEB",
                detail = "${rep.researchResult.sourceUrl} (+${rep.triplesLearned} KG triples, hebbian=${rep.hebbianStepsAfter})",
                status = "SUCCESS",
                latencyMs = rep.researchResult.fetchMs
            )
        }
    }

    suspend fun runGithubRepoBrowse(
        userId: String,
        repo: GitHubRepoDto,
        path: String = ""
    ): Result<RepositoryBrowseSnapshot> {
        val settings = prefs.settingsFlow.first()
        if (settings.localOnlyMode) {
            return Result.failure(IllegalStateException("GitHub access blocked: Local-Only Privacy Mode is active."))
        }
        if (!settings.allowGithubAccess) {
            return Result.failure(IllegalStateException("GitHub access disabled in Admin Ops Security Policy."))
        }
        val parts = repo.fullName.split("/")
        if (parts.size != 2) {
            return Result.failure(IllegalArgumentException("Invalid repository slug '${repo.fullName}'."))
        }
        val pat = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat).ifBlank { null }
        return gitHubIntegrationTool.browseRepositoryTree(
            owner = parts[0],
            repo = parts[1],
            path = path,
            token = pat,
            neuralEngine = neuralEngine
        ).onSuccess { snap ->
            recordAudit(
                userId = userId,
                action = "GITHUB_BROWSE_TREE",
                pipeline = "GITHUB",
                detail = "${repo.fullName}/${path.trim('/')} (${snap.entries.size} entries, +${snap.triplesLearned} KG)",
                status = "SUCCESS",
                latencyMs = snap.latencyMs
            )
        }
    }

    suspend fun runGithubIssues(
        userId: String,
        repo: GitHubRepoDto,
        state: String = "open"
    ): Result<GitHubIssuesReport> {
        val settings = prefs.settingsFlow.first()
        if (settings.localOnlyMode) {
            return Result.failure(IllegalStateException("GitHub issues blocked: Local-Only Privacy Mode is active."))
        }
        if (!settings.allowGithubAccess) {
            return Result.failure(IllegalStateException("GitHub access disabled in Admin Ops Security Policy."))
        }
        val parts = repo.fullName.split("/")
        if (parts.size != 2) {
            return Result.failure(IllegalArgumentException("Invalid repository slug '${repo.fullName}'."))
        }
        val pat = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat).ifBlank { null }
        return gitHubActivityService.listRepositoryIssues(
            owner = parts[0],
            repo = parts[1],
            state = state,
            token = pat,
            neuralEngine = neuralEngine
        ).onSuccess { report ->
            recordAudit(
                userId = userId,
                action = "GITHUB_LIST_ISSUES",
                pipeline = "GITHUB",
                detail = "${repo.fullName}: ${report.issues.size} $state issues",
                status = "SUCCESS",
                latencyMs = report.latencyMs
            )
        }
    }

    suspend fun runGithubPullRequestSummary(
        userId: String,
        repo: GitHubRepoDto,
        state: String = "all"
    ): Result<GitHubPullRequestActivitySummary> {
        val settings = prefs.settingsFlow.first()
        if (settings.localOnlyMode) {
            return Result.failure(IllegalStateException("GitHub PR summary blocked: Local-Only Privacy Mode is active."))
        }
        if (!settings.allowGithubAccess) {
            return Result.failure(IllegalStateException("GitHub access disabled in Admin Ops Security Policy."))
        }
        val parts = repo.fullName.split("/")
        if (parts.size != 2) {
            return Result.failure(IllegalArgumentException("Invalid repository slug '${repo.fullName}'."))
        }
        val pat = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat).ifBlank { null }
        return gitHubActivityService.summarizePullRequestActivity(
            owner = parts[0],
            repo = parts[1],
            state = state,
            token = pat,
            neuralEngine = neuralEngine
        ).onSuccess { summary ->
            recordAudit(
                userId = userId,
                action = "GITHUB_PR_SUMMARY",
                pipeline = "GITHUB",
                detail = "${repo.fullName}: ${summary.totalCount} PRs (${summary.openCount} open, ${summary.mergedCount} merged)",
                status = "SUCCESS",
                latencyMs = summary.latencyMs
            )
        }
    }

    suspend fun runGithubWorkspaceActivity(
        userId: String,
        focusRepo: GitHubRepoDto? = null
    ): Result<GitHubWorkspaceActivitySnapshot> {
        val settings = prefs.settingsFlow.first()
        if (settings.localOnlyMode) {
            return Result.failure(IllegalStateException("GitHub activity blocked: Local-Only Privacy Mode is active."))
        }
        if (!settings.allowGithubAccess) {
            return Result.failure(IllegalStateException("GitHub access disabled in Admin Ops Security Policy."))
        }
        val pat = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat).ifBlank { null }
        return gitHubWorkspaceActivityModule.fetchWorkspaceActivityFeed(
            token = pat,
            focusRepo = focusRepo,
            watchedRepoSlugs = settings.watchedGithubRepos,
            neuralEngine = neuralEngine
        ).onSuccess { snap ->
            recordAudit(
                userId = userId,
                action = "GITHUB_WORKSPACE_ACTIVITY",
                pipeline = "GITHUB",
                detail = "${snap.scopeLabel} (${snap.activities.size} activities, ${snap.repoStatuses.size} repo statuses)",
                status = "SUCCESS",
                latencyMs = snap.latencyMs
            )
        }
    }

    suspend fun runGithubFileAnalysis(
        userId: String,
        repo: GitHubRepoDto,
        item: GitHubContentDto,
        siblingNames: List<String> = emptyList()
    ): Result<RepositoryFileAnalysis> {
        val settings = prefs.settingsFlow.first()
        if (settings.localOnlyMode) {
            return Result.failure(IllegalStateException("GitHub file analysis blocked: Local-Only Privacy Mode is active."))
        }
        if (!settings.allowGithubAccess) {
            return Result.failure(IllegalStateException("GitHub access disabled in Admin Ops Security Policy."))
        }
        val parts = repo.fullName.split("/")
        if (parts.size != 2) {
            return Result.failure(IllegalArgumentException("Invalid repository slug '${repo.fullName}'."))
        }
        val pat = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat).ifBlank { null }
        return gitHubIntegrationTool.retrieveAndAnalyzeFile(
            owner = parts[0],
            repo = parts[1],
            path = item.path,
            token = pat,
            neuralEngine = neuralEngine,
            siblingContext = siblingNames,
            branch = repo.defaultBranch
        ).onSuccess { analysis ->
            persistMemory(
                userId = userId,
                content = "GitHub [${repo.fullName}/${item.path}]: ${analysis.summaryReport}\n${analysis.content.take(800)}",
                source = "github",
                tags = listOf("github", repo.name, analysis.symbols.language.lowercase(Locale.US)),
                importance = 0.88
            )
            recordAudit(
                userId = userId,
                action = "GITHUB_CODE_ANALYZE",
                pipeline = "GITHUB",
                detail = "${repo.fullName}/${item.path} (+${analysis.triplesLearned} KG, expert=${analysis.inference.expert.label})",
                status = "SUCCESS",
                latencyMs = analysis.latencyMs
            )
        }
    }

    private suspend fun executeManualWeightResetForTerminal(): Pair<String, Int> {
        val before = runCatching { neuralEngine.getMetrics() }.getOrNull()
        val after = neuralEngine.resetWeightsToBaseline()
        val snap = neuralEngine.getArchitectureSnapshot()
        val roomMatrices = neuralRepository.getWeightMatricesSnapshot()
        val report = buildString {
            appendLine("Sarah-Neural v1 Manual Weight Reset Complete:")
            before?.let {
                appendLine("  Previous : epochs=${it.epochsTrained} | updates=${it.totalUpdates} | loss=${"%.4f".format(Locale.US, it.lastTrainingLoss)}")
            }
            appendLine("  Restored : epochs=${after.epochsTrained} | updates=${after.totalUpdates} | loss=${"%.4f".format(Locale.US, after.lastTrainingLoss)} | acc=${(after.mlpTrainingAccuracy * 100).toInt()}%")
            appendLine("  Params   : ${snap.totalParams} params | Room matrices=${roomMatrices.size} | CRC-32=${snap.storageCrcVerified}")
            append("  Status   : Baseline MLP, Hebbian, and Room checkpoints re-calibrated.")
        }
        return report to if (snap.storageCrcVerified) 0 else 1
    }

    private suspend fun inspectStateTensorsForTerminal(sliceFilter: String?): Pair<String, Int> {
        neuralEngine.ensureInitialized()
        val snap = neuralEngine.getArchitectureSnapshot()
        val act = neuralEngine.getPersistedActivationState()
        val matrices = neuralRepository.getWeightMatricesSnapshot()
        val hebbNodes = neuralEngine.getHebbianMemoryNodes()
        val filter = sliceFilter?.trim()?.lowercase(Locale.US)

        fun formatSlice(csv: String?, limit: Int = 8): String {
            if (csv.isNullOrBlank()) return "[]"
            val vals = csv.split(",").mapNotNull { it.trim().toFloatOrNull() }
            if (vals.isEmpty()) return "[]"
            val preview = vals.take(limit).joinToString(", ") { "%.3f".format(Locale.US, it) }
            val suffix = if (vals.size > limit) ", ... (len=${vals.size})" else ""
            return "[$preview$suffix]"
        }

        val out = buildString {
            appendLine("Sarah-Neural v1 Internal State Tensors:")
            appendLine("  Pipeline : ${snap.architecturePipeline}")
            if (filter == null || filter in listOf("weights", "matrix", "matrices", "mlp", "embed")) {
                appendLine("  Weight Matrices (${matrices.size} in Room):")
                matrices.forEach { m ->
                    val shape = if (m.matrixId == "mlp_core") {
                        val hidden = m.cols ushr 16
                        val outDim = m.cols and 0xFFFF
                        "${m.rows}→$hidden→$outDim"
                    } else {
                        "${m.rows}×${m.cols}"
                    }
                    appendLine("    • ${m.matrixId.padEnd(18)} shape=[$shape] ||W||F=${"%.3f".format(Locale.US, m.frobeniusNorm)} crc=${m.checksumCrc32.toString(16)} (${m.weightBlob.size} B)")
                }
            }
            if (filter == null || filter in listOf("act", "activation", "relu", "softmax", "hebbian", "trace")) {
                if (act == null) {
                    appendLine("  Activation State: No persisted tensor snapshot yet.")
                } else {
                    appendLine("  Activation Snapshot (query=\"${act.lastQuery.take(44)}\"):")
                    appendLine("    • Active Expert      : ${act.activeExpertLabel} (${(act.confidence * 100).toInt()}%) | SynapticEnergy=${"%.3f".format(Locale.US, act.synapticEnergy)}")
                    if (filter == null || filter == "relu" || filter == "activation" || filter == "act") {
                        appendLine("    • Hidden ReLU [64]   : ${formatSlice(act.hiddenReLuCsv, 8)}")
                    }
                    if (filter == null || filter == "softmax" || filter == "activation" || filter == "act") {
                        val probs = act.expertProbsCsv.split(",").mapNotNull { it.trim().toFloatOrNull() }
                        val dist = CognitiveExpert.entries.mapIndexed { idx, ex ->
                            val p = probs.getOrElse(idx) { 0f }
                            "${ex.domain}=${"%.2f".format(Locale.US, p)}"
                        }.joinToString(" ")
                        appendLine("    • Softmax Probs [8]  : $dist")
                    }
                    if (filter == null || filter == "hebbian" || filter == "activation" || filter == "act") {
                        appendLine("    • HebbianLatent [64] : ${formatSlice(act.hebbianConceptCsv, 8)}")
                    }
                    if (filter == null || filter == "trace" || filter == "hebbian" || filter == "activation" || filter == "act") {
                        appendLine("    • EligibilityTr [64] : ${formatSlice(act.eligibilityTraceCsv, 8)}")
                    }
                }
            }
            appendLine("  Loss Curve Tensor (${snap.recentLossCurve.size}): ${snap.recentLossCurve.takeLast(8).joinToString(", ") { "%.4f".format(Locale.US, it) }}")
            append("  Hebbian Memory Nodes: ${hebbNodes.size} persisted latent attractors (meanBCM=${"%.4f".format(Locale.US, snap.hebbianTelemetry.meanBcmThreshold)})")
        }
        return out to 0
    }

    private suspend fun executeDiagnosticHealthCheck(
        userId: String,
        settings: SarahSettingsState
    ): Pair<String, Int> {
        neuralEngine.ensureInitialized()
        val snap = neuralEngine.getArchitectureSnapshot()
        val metrics = neuralEngine.getMetrics()
        val matrices = neuralRepository.getWeightMatricesSnapshot()
        val act = neuralEngine.getPersistedActivationState()
        val pendingSync = countPendingSync(userId)

        val embCrcOk = SarahWeightStorage.verifyFileIntegrity(installer.embeddingsFile)
        val mlpCrcOk = SarahWeightStorage.verifyFileIntegrity(installer.mlpFile)
        val hebbCrcOk = SarahWeightStorage.verifyFileIntegrity(installer.hebbianFile)
        val noNaN = !snap.lastLoss.isNaN() && !snap.lastLoss.isInfinite() &&
            !snap.mlpAccuracy.isNaN() && !snap.hebbianTelemetry.latentFrobeniusNorm.isNaN() &&
            !snap.hebbianTelemetry.bridgeFrobeniusNorm.isNaN()
        val encoderVec = neuralEngine.encode("diagnostic tensor health probe")
        val encoderNorm = kotlin.math.sqrt(encoderVec.fold(0f) { acc, v -> acc + v * v })
        val mathCheck = neuralEngine.tryEvaluateMath("12 * 8 + 4") == "100"
        val roomOk = matrices.size >= 3 && act != null

        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxMb = rt.maxMemory() / (1024L * 1024L)

        val allHealthy = embCrcOk && mlpCrcOk && hebbCrcOk && noNaN && (encoderNorm > 0.9f) && mathCheck && roomOk && metrics.isHealthy

        val report = buildString {
            appendLine("Sarah-Neural v1 Diagnostic Health Check: ${if (allHealthy) "HEALTHY" else "DEGRADED"}")
            appendLine("  [${if (embCrcOk && mlpCrcOk && hebbCrcOk) "PASS" else "FAIL"}] Disk Storage CRC-32 : emb=$embCrcOk mlp=$mlpCrcOk hebb=$hebbCrcOk (${metrics.totalBytes / 1024} KB)")
            appendLine("  [${if (roomOk) "PASS" else "WARN"}] Room Persistence    : ${matrices.size}/3 matrices | activation=${act != null}")
            appendLine("  [${if (noNaN) "PASS" else "FAIL"}] Tensor Numerical Check: loss=${"%.4f".format(Locale.US, snap.lastLoss)} acc=${(snap.mlpAccuracy * 100).toInt()}% ||W_lat||F=${"%.3f".format(Locale.US, snap.hebbianTelemetry.latentFrobeniusNorm)}")
            appendLine("  [${if (encoderNorm > 0.9f && mathCheck) "PASS" else "FAIL"}] Engine Liveness Probe : ||enc384||=${"%.3f".format(Locale.US, encoderNorm)} | symbolicMath=$mathCheck")
            appendLine("  [INFO] Training Service    : phase=${MLPTrainingLoop.statusFlow.value.phase} | epochs=${snap.epochsTrained}")
            appendLine("  [INFO] WeightPruningService: phase=${WeightPruningService.statusFlow.value.phase} | lastPruned=${WeightPruningService.statusFlow.value.nodesPruned} nodes")
            appendLine("  [INFO] Runtime & Sync      : heap=${usedMb}/${maxMb}MB | network=${if (isNetworkOnline()) "ONLINE" else "OFFLINE"} | pendingSync=$pendingSync")
            append("  [INFO] Security Policy     : web=${settings.allowWebResearch} github=${settings.allowGithubAccess} saf=${settings.allowStorageIndexing} evolve=${settings.allowBackgroundEvolution}")
        }
        return report to if (allHealthy) 0 else 1
    }

    private suspend fun executeWeightPruningForTerminal(userId: String): Pair<String, Int> {
        val rep = WeightPruningService.executePruningPass(
            context = context,
            userId = userId,
            db = db,
            installer = installer,
            neuralRepository = neuralRepository,
            prefs = prefs,
            neuralEngine = neuralEngine
        )
        val out = buildString {
            appendLine("WeightPruningService Pass Complete:")
            appendLine("  Nodes Inspected : ${rep.nodesInspected} | Pruned=${rep.nodesPruned} | Retained=${rep.nodesRemaining}")
            appendLine("  Weights Zeroed  : ${rep.weightsZeroed}/${rep.totalWeightsAnalyzed} (sparsity=${"%.2f".format(Locale.US, rep.sparsityRatio * 100f)}%)")
            appendLine("  Room Reclaimed  : ${rep.reclaimedBytes} B in ${rep.durationMs}ms")
            append("  Summary         : ${rep.summaryMessage}")
        }
        return out to 0
    }
}
