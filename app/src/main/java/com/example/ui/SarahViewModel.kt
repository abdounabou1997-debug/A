package com.example.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.BatteryPowerSnapshot
import com.example.ai.CameraVisionPipeline
import com.example.ai.CognitiveExpert
import com.example.ai.ConversationSeriousness
import com.example.ai.ConversationSubject
import com.example.ai.InferenceLatencySnapshot
import com.example.ai.KnowledgeGraphAutoExporter
import com.example.ai.KnowledgeGraphBackupState
import com.example.ai.KnowledgeTriple
import com.example.ai.LexiconLearningSnapshot
import com.example.ai.LiveVisionState
import com.example.ai.MLPTrainingLoop
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.NeuralAnomalyKind
import com.example.ai.NeuralArchitectureSnapshot
import com.example.ai.NeuralSnapshotSummary
import com.example.ai.NeuralToastAlert
import com.example.ai.PersonalityContextMode
import com.example.ai.PersonalityDriverSnapshot
import com.example.ai.PersonalityTrait
import com.example.ai.SarahChatMessage
import com.example.ai.SarahCognitiveOrchestrator
import com.example.ai.SarahStreamUpdate
import com.example.ai.SensorAffectSnapshot
import com.example.ai.SynapticFiringEvent
import com.example.ai.UserNeed
import com.example.ai.VoiceCommandModuleState
import com.example.ai.VoiceInteractionPipeline
import com.example.ai.VoiceInteractionState
import com.example.ai.VoiceToTextCommandModule
import com.example.ai.WeightPruningService
import com.example.core.security.AccountDeletionCoordinator
import com.example.core.security.CloudMemoryLevel
import com.example.core.security.SarahCryptoManager
import com.example.core.security.SarahPreferences
import com.example.core.security.SarahSettingsState
import com.example.core.security.TerminalThemeStyle
import com.example.data.cloud.SarahCloudRepository
import kotlinx.coroutines.tasks.await
import com.example.data.local.AuditLogEntity
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.IncidentAlertEntity
import com.example.data.local.LearningNoticeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.NeuralWeightMatrixEntity
import com.example.data.local.SarahDatabase
import com.example.data.local.SkillEvolutionEntity
import com.example.data.local.SkillNodeEntity
import com.example.data.local.TerminalHistoryEntity
import com.example.data.sync.ConflictResolutionStrategy
import com.example.data.sync.SyncProgressState
import com.example.data.sync.SyncSummary
import com.example.integrations.GitHubContentDto
import com.example.integrations.GitHubIssueDto
import com.example.integrations.GitHubIssuesReport
import com.example.integrations.GitHubPullRequestActivitySummary
import com.example.integrations.GitHubRepoDto
import com.example.integrations.GitHubWorkspaceActivitySnapshot
import com.example.integrations.IndexedStorageFile
import com.example.integrations.OnionResearchAgent
import com.example.integrations.RepositoryFileAnalysis
import com.example.integrations.ShadowSarahState
import com.example.integrations.TorProxyStatus
import com.example.integrations.WebRefinementReport
import com.example.integrations.WebResearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

data class SystemTelemetryState(
    val usedHeapMb: Long = 0L,
    val maxHeapMb: Long = 0L,
    val availRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val isOnline: Boolean = true,
    val pendingSyncCount: Int = 0,
    val latencyHistoryMs: List<Float> = listOf(18f, 22f, 15f, 24f, 16f, 14f)
)

data class GitHubBrowserState(
    val isLoading: Boolean = false,
    val authenticatedLogin: String? = null,
    val repos: List<GitHubRepoDto> = emptyList(),
    val selectedRepo: GitHubRepoDto? = null,
    val currentPath: String = "",
    val directoryItems: List<GitHubContentDto> = emptyList(),
    val openFileName: String? = null,
    val openFileContent: String? = null,
    val openFileAnalysis: String? = null,
    val lastFileAnalysis: RepositoryFileAnalysis? = null,
    val selectedRepoSection: Int = 0, // 0 = Files, 1 = Issues, 2 = PR Activity, 3 = Activity & Status
    val issues: List<GitHubIssueDto> = emptyList(),
    val issuesReport: GitHubIssuesReport? = null,
    val prActivitySummary: GitHubPullRequestActivitySummary? = null,
    val isActivityLoading: Boolean = false,
    val activitySnapshot: GitHubWorkspaceActivitySnapshot? = null,
    val activityError: String? = null,
    val error: String? = null
)

data class WebWorkspaceState(
    val isLoading: Boolean = false,
    val lastResult: WebResearchResult? = null,
    val lastRefinement: WebRefinementReport? = null,
    val error: String? = null
)

data class StorageWorkspaceState(
    val isLoading: Boolean = false,
    val indexedFiles: List<IndexedStorageFile> = emptyList(),
    val error: String? = null
)

class SarahViewModel(
    private val currentUserId: String,
    private val orchestrator: SarahCognitiveOrchestrator,
    private val db: SarahDatabase,
    private val cloud: SarahCloudRepository,
    private val prefs: SarahPreferences,
    private val readSystemRamMb: () -> Pair<Long, Long>
) : ViewModel() {

    private val _modelMetrics = MutableStateFlow<ModelWorkspaceMetrics?>(null)
    val modelMetrics: StateFlow<ModelWorkspaceMetrics?> = _modelMetrics.asStateFlow()

    private val _architectureSnapshot = MutableStateFlow<NeuralArchitectureSnapshot?>(null)
    val architectureSnapshot: StateFlow<NeuralArchitectureSnapshot?> = _architectureSnapshot.asStateFlow()

    private val _knowledgeTriples = MutableStateFlow<List<KnowledgeTriple>>(emptyList())
    val knowledgeTriples: StateFlow<List<KnowledgeTriple>> = _knowledgeTriples.asStateFlow()

    private val _ngramTransitions = MutableStateFlow<Map<String, Map<String, Int>>>(emptyMap())
    val ngramTransitions: StateFlow<Map<String, Map<String, Int>>> = _ngramTransitions.asStateFlow()

    private val _messages = MutableStateFlow(
        listOf(
            SarahChatMessage(
                isUser = false,
                text = "Hey! I'm Sarah. Talk to me, ask anything, or drop any file to read, generate, edit, copy, or share.",
                expert = CognitiveExpert.EMPATHIC_CHAT,
                confidence = 0.96f
            )
        )
    )
    val messages: StateFlow<List<SarahChatMessage>> = _messages.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _activeTraces = MutableStateFlow<List<String>>(emptyList())
    val activeTraces: StateFlow<List<String>> = _activeTraces.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _telemetry = MutableStateFlow(SystemTelemetryState())
    val telemetry: StateFlow<SystemTelemetryState> = _telemetry.asStateFlow()

    private val _githubState = MutableStateFlow(GitHubBrowserState())
    val githubState: StateFlow<GitHubBrowserState> = _githubState.asStateFlow()

    private val _webState = MutableStateFlow(WebWorkspaceState())
    val webState: StateFlow<WebWorkspaceState> = _webState.asStateFlow()

    private val _storageState = MutableStateFlow(StorageWorkspaceState())
    val storageState: StateFlow<StorageWorkspaceState> = _storageState.asStateFlow()

    private val onionAgent = OnionResearchAgent()
    private val _shadowSarahState = MutableStateFlow(ShadowSarahState())
    val shadowSarahState: StateFlow<ShadowSarahState> = _shadowSarahState.asStateFlow()

    val settings: StateFlow<SarahSettingsState> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SarahSettingsState())

    val memories: StateFlow<List<MemoryChunkEntity>> = db.memoryDao().observeMemories(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val skills: StateFlow<List<SkillNodeEntity>> = db.skillDao().observeSkills(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val evolutions: StateFlow<List<SkillEvolutionEntity>> = db.skillDao().observeEvolutions(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = db.opsDao().observeAuditLogs(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val incidents: StateFlow<List<IncidentAlertEntity>> = db.opsDao().observeIncidents(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val learningNotices: StateFlow<List<LearningNoticeEntity>> = db.opsDao().observeLearningNotices(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val neuralStateRepo = NeuralStateRepository(db.neuralStateDao())

    val terminalHistory: StateFlow<List<TerminalHistoryEntity>> = db.terminalDao().observeHistory(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val weightMatrices: StateFlow<List<NeuralWeightMatrixEntity>> = neuralStateRepo.observeWeightMatrices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activationState: StateFlow<NeuralActivationStateEntity?> = neuralStateRepo.observeActivationState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val hebbianNodes: StateFlow<List<HebbianMemoryNodeEntity>> = neuralStateRepo.observeHebbianNodes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val mlpServiceStatus: StateFlow<MLPTrainingLoop.LoopStatus> = MLPTrainingLoop.statusFlow
    val pruningServiceStatus: StateFlow<WeightPruningService.PruningStatus> = WeightPruningService.statusFlow

    val syncSummary: StateFlow<SyncSummary?> = orchestrator.dataSyncManager.lastSyncReport
    val isSyncing: StateFlow<Boolean> = orchestrator.dataSyncManager.isSyncing
    val syncProgress: StateFlow<SyncProgressState> = orchestrator.dataSyncManager.syncProgress
    val batteryPowerState: StateFlow<BatteryPowerSnapshot> = orchestrator.batteryUsageService.state
    val inferenceLatency: StateFlow<InferenceLatencySnapshot> = orchestrator.neuralEngine.observeInferenceLatency()
    val activeNeuralAlert: StateFlow<NeuralToastAlert?> = orchestrator.neuralEngine.observeNeuralAlerts()
    val recentNeuralAlerts: StateFlow<List<NeuralToastAlert>> = orchestrator.neuralEngine.observeRecentNeuralAlerts()
    val sensorAffect: StateFlow<SensorAffectSnapshot> = orchestrator.sensorAffectPredictor.snapshot
    val lexiconSnapshot: StateFlow<LexiconLearningSnapshot> = orchestrator.englishLexiconLearner.snapshot
    val personalityState: StateFlow<PersonalityDriverSnapshot> = orchestrator.personalityDriver.state
    val voicePersonalityProfile: StateFlow<com.example.ai.VoicePersonalityProfile> =
        orchestrator.voicePersonalityEngine.activeProfile
    val githubMonitorState: StateFlow<com.example.integrations.GitHubMonitorSnapshot> =
        orchestrator.gitHubMonitorService.state
    val controllerState: StateFlow<com.example.controller.DualShock4StateSnapshot> =
        orchestrator.controllerHub.state
    val activeControllerProfile: StateFlow<com.example.controller.ControllerProfile> =
        orchestrator.controllerHub.activeProfile
    val controllerProfiles: StateFlow<List<com.example.controller.ControllerProfile>> =
        orchestrator.controllerSyncManager.observeProfiles(currentUserId)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000L),
                com.example.controller.ControllerProfile.defaultPresets(currentUserId)
            )
    val controllerVoiceEvents = orchestrator.controllerHub.sarahVoiceEvents

    val commandShortcuts: StateFlow<List<com.example.shortcuts.CommandShortcut>> =
        orchestrator.shortcutSyncManager.observeShortcuts(currentUserId)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000L),
                emptyList()
            )
    val shortcutExecutionState: StateFlow<com.example.shortcuts.ShortcutExecutionState> =
        orchestrator.shortcutEngine.executionState

    val headTrackingState: StateFlow<com.example.headtracking.HeadTrackingState> =
        orchestrator.headGazeController.state

    val knowledgeGraphAutoExporter: KnowledgeGraphAutoExporter = KnowledgeGraphAutoExporter(orchestrator.appContext)
    val kgBackupState: StateFlow<KnowledgeGraphBackupState> = knowledgeGraphAutoExporter.state

    private val _appsDoctorReport = MutableStateFlow<com.example.appscli.DoctorReport?>(null)
    val appsDoctorReport: StateFlow<com.example.appscli.DoctorReport?> = _appsDoctorReport.asStateFlow()

    private val _appsCliLastOutput = MutableStateFlow("")
    val appsCliLastOutput: StateFlow<String> = _appsCliLastOutput.asStateFlow()

    val entanglements: StateFlow<List<com.example.data.local.EntangleEntity>> = db.entangleDao().observeEntanglements()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val qubitManager = com.example.ai.quantum.QubitManager(db)
    val qubitRegistrySnapshot: StateFlow<com.example.ai.quantum.QubitRegistrySnapshot> = qubitManager.snapshot

    private val quantumSoftmax = com.example.ai.quantum.QuantumSoftmax()
    private val quantumPruner = com.example.ai.quantum.QuantumPruner(
        db = db,
        modelDir = java.io.File(orchestrator.appContext.filesDir, "sarah_model")
    )
    private val entangleManager = com.example.ai.quantum.EntangleManager(db)
    private val quantumTrainingLoop = com.example.ai.quantum.QuantumTrainingLoop()

    val quantumCognitiveTelemetry: StateFlow<com.example.ai.quantum.QuantumCognitiveTelemetry> =
        orchestrator.quantumThinkingEngine.telemetry
    val humanInteractionState: StateFlow<com.example.ai.HumanInteractionState> =
        orchestrator.humanInteractiveEngine.state

    // Sarah v2 Reactive Flows
    val sceneDirector: com.example.ai.v2.SceneDirector = orchestrator.sceneDirector
    val sceneDirectorState: StateFlow<com.example.ai.v2.SceneDirectorState> = orchestrator.sceneDirector.state
    val thermalState: StateFlow<com.example.ai.v2.ThermalGovernanceState> = orchestrator.thermalGovernor.state
    val networkGateState: StateFlow<com.example.ai.v2.NetworkGateSnapshot> = orchestrator.networkGate.snapshot
    val v2ActionLog: StateFlow<List<com.example.ai.v2.ActionLogEntry>> = orchestrator.v2ActionLog.entries
    val toolAndroidIntents = orchestrator.toolAndroidIntents

    val acousticBargeInMonitor = com.example.ai.AcousticBargeInMonitor(orchestrator.appContext, viewModelScope)
    val acousticBargeInState: StateFlow<com.example.ai.AcousticBargeInState> = acousticBargeInMonitor.state

    private val _benchReport = MutableStateFlow<com.example.ai.v2.BenchReport?>(null)
    val benchReport: StateFlow<com.example.ai.v2.BenchReport?> = _benchReport.asStateFlow()

    private val _isRunningBench = MutableStateFlow(false)
    val isRunningBench: StateFlow<Boolean> = _isRunningBench.asStateFlow()

    fun executePredictiveSuggestion(suggestion: com.example.ai.v2.PredictiveActionSuggestion) {
        when (suggestion.kind) {
            com.example.ai.v2.HorizonActionKind.OPEN_SCENE -> {
                val scene = suggestion.targetScene ?: com.example.ai.v2.SceneType.ORB
                openStageScene(scene, title = scene.label, subtitle = suggestion.rationale)
            }
            com.example.ai.v2.HorizonActionKind.RUN_BENCHMARK -> {
                openStageScene(com.example.ai.v2.SceneType.DIAGNOSTICS, title = "Hardware & Bench")
                runV2Benchmark()
            }
            com.example.ai.v2.HorizonActionKind.SEND_PROMPT -> {
                val p = suggestion.promptToSend ?: return
                sendMessage(p)
            }
        }
    }

    fun setQuantumPerformanceProfile(
        profile: com.example.ai.quantum.QuantumPerformanceProfile,
        autoBalanced: Boolean
    ) {
        if (autoBalanced) {
            orchestrator.quantumThinkingEngine.enableBalancedAutoGovernor()
        } else {
            orchestrator.quantumThinkingEngine.setPerformanceProfile(profile, manualOverride = true)
        }
        _statusBanner.value = if (autoBalanced) {
            "Balanced Quantum Auto-Governor enabled."
        } else {
            "Quantum Thinking set to ${profile.label}."
        }
    }

    private var quantumPruneEvents: Int = 0
    private var quantumTrainSteps: Long = 0L
    private var lastQuantumPruneSparsity: Float = 0f
    private var lastQuantumEntropy: Double = 0.0
    private val _quantumDiagnostics = MutableStateFlow(com.example.ai.quantum.QuantumDiagnosticsSnapshot())
    val quantumDiagnostics: StateFlow<com.example.ai.quantum.QuantumDiagnosticsSnapshot> = _quantumDiagnostics.asStateFlow()

    fun refreshQuantumDiagnostics() {
        viewModelScope.launch {
            runCatching {
                entangleManager.ensureDefaultEntanglements()
                val nodes = db.neuralStateDao().getHebbianNodesSnapshot()
                val links = db.entangleDao().getAllEntanglements()
                qubitManager.encodeKnowledgeGraph(_knowledgeTriples.value)
                nodes.forEach { qubitManager.encodeHebbianNode(it) }
                _quantumDiagnostics.value = com.example.ai.quantum.QuantumTrainingLoop.buildDiagnosticsSnapshot(
                    nodes = nodes,
                    entanglements = links,
                    previousHistory = _quantumDiagnostics.value.siHistory,
                    pruningEventsCount = quantumPruneEvents,
                    trainingStepsCount = quantumTrainSteps,
                    lastPruneSparsity = lastQuantumPruneSparsity,
                    lastQuantumEntropy = lastQuantumEntropy
                )
            }
        }
    }

    fun runQuantumPruningNow() {
        viewModelScope.launch {
            val report = quantumPruner.prunePersistedMatrix("mlp_core")
            if (report != null) {
                quantumPruneEvents += 1
                lastQuantumPruneSparsity = report.sparsityRatio
                _statusBanner.value = "QIEA Pruned ${report.weightsPruned}/${report.totalWeights} weights (SI=${"%.2f".format(Locale.US, report.superpositionIndexAfter)})"
                orchestrator.recordAudit(
                    userId = currentUserId,
                    action = "QUANTUM_QIEA_PRUNE",
                    pipeline = "LOCAL",
                    detail = "Pruned ${report.weightsPruned} weights, mutated=${report.mutatedCount}, SI=${"%.3f".format(Locale.US, report.superpositionIndexAfter)}",
                    status = "SUCCESS",
                    latencyMs = 14L
                )
            } else {
                _statusBanner.value = "QIEA Prune: No persisted MLP weight matrix ready yet."
            }
            refreshQuantumDiagnostics()
        }
    }

    fun collapseQuantumEntanglement() {
        viewModelScope.launch {
            entangleManager.ensureDefaultEntanglements()
            val updated = entangleManager.collapseForContextMode(personalityState.value.activeContextMode)
            _statusBanner.value = "Bell-State Collapse: Re-normalized $updated entangled partner node(s)."
            refreshQuantumDiagnostics()
        }
    }

    fun runQuantumTrainingStep() {
        viewModelScope.launch {
            val nodes = db.neuralStateDao().getHebbianNodesSnapshot()
            val (updatedNodes, report) = quantumTrainingLoop.step(nodes)
            updatedNodes.forEach { db.neuralStateDao().upsertHebbianNode(it) }
            quantumTrainSteps = report.stepIndex
            val qSoft = quantumSoftmax.forward(
                input = FloatArray(384) { idx -> if (idx % 3 == 0) 0.35f else -0.15f },
                personalityWeights = personalityState.value.effectiveWeights
            )
            lastQuantumEntropy = qSoft.superpositionEntropy
            _statusBanner.value = "Q-Train Step #${report.stepIndex}: ${report.qubitsRotated} qubits rotated, SI=${"%.2f".format(Locale.US, report.superpositionIndex)}"
            refreshQuantumDiagnostics()
        }
    }

    fun toggleAutoExportKnowledgeGraph(enabled: Boolean) {
        knowledgeGraphAutoExporter.setAutoSyncEnabled(enabled)
        viewModelScope.launch {
            prefs.setAutoExportKnowledgeGraph(enabled)
            if (enabled) {
                knowledgeGraphAutoExporter.syncExportNow(
                    memories = memories.value,
                    hebbianNodes = hebbianNodes.value,
                    triples = _knowledgeTriples.value,
                    forceWrite = false
                )
            }
            _statusBanner.value = if (enabled) {
                "KnowledgeGraph automatic JSON backup enabled."
            } else {
                "KnowledgeGraph automatic JSON backup paused (manual export still available)."
            }
        }
    }

    fun exportKnowledgeGraphNow() {
        viewModelScope.launch {
            knowledgeGraphAutoExporter.syncExportNow(
                memories = memories.value,
                hebbianNodes = hebbianNodes.value,
                triples = _knowledgeTriples.value,
                forceWrite = true
            ).fold(
                onSuccess = { st ->
                    orchestrator.recordAudit(
                        userId = currentUserId,
                        action = "KG_JSON_EXPORT",
                        pipeline = "STORAGE",
                        detail = "Exported ${st.nodeCount} nodes, ${st.edgeCount} edges, ${st.tripleCount} triples (${st.lastExportBytes} B)",
                        status = "SUCCESS",
                        latencyMs = 12L
                    )
                    _statusBanner.value = "Saved KnowledgeGraph JSON backup (${st.nodeCount} nodes, ${st.tripleCount} triples)"
                },
                onFailure = { err ->
                    _statusBanner.value = "KnowledgeGraph backup failed: ${err.localizedMessage}"
                }
            )
        }
    }

    fun exportKnowledgeGraphToSafUri(uri: Uri) {
        viewModelScope.launch {
            knowledgeGraphAutoExporter.exportToSafUri(
                uri = uri,
                memories = memories.value,
                hebbianNodes = hebbianNodes.value,
                triples = _knowledgeTriples.value
            ).fold(
                onSuccess = { st ->
                    orchestrator.recordAudit(
                        userId = currentUserId,
                        action = "KG_JSON_EXPORT_SAF",
                        pipeline = "STORAGE",
                        detail = "Saved KnowledgeGraph JSON copy (${st.lastExportBytes} B) via SAF",
                        status = "SUCCESS",
                        latencyMs = 18L
                    )
                    _statusBanner.value = "Exported KnowledgeGraph JSON copy (${st.lastExportBytes / 1024} KB) to device storage."
                },
                onFailure = { err ->
                    _statusBanner.value = "SAF JSON export failed: ${err.localizedMessage}"
                }
            )
        }
    }

    private val _isDeletingAccount = MutableStateFlow(false)
    val isDeletingAccount: StateFlow<Boolean> = _isDeletingAccount.asStateFlow()

    fun setLocalOnlyMode(enabled: Boolean) {
        orchestrator.networkGate.setLocalOnly(enabled)
        voiceInteractionPipeline.refreshPrivacyStatus()
        voiceCommandModule.refreshPrivacyStatus()
        viewModelScope.launch {
            prefs.setLocalOnlyMode(enabled)
            orchestrator.v2ActionLog.record(
                lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                action = "set_local_only",
                tier = com.example.ai.v2.ToolPermissionTier.TIER_B_CONFIRM,
                outcome = if (enabled) "LOCAL_ONLY_ON (0B)" else "HYBRID_ONLINE"
            )
            orchestrator.recordAudit(
                userId = currentUserId,
                action = if (enabled) "LOCAL_ONLY_MODE_ON" else "LOCAL_ONLY_MODE_OFF",
                pipeline = "SECURITY",
                detail = if (enabled) {
                    "Enabled Local-Only Privacy Mode: disabled Firestore sync and external network tools"
                } else {
                    "Disabled Local-Only Privacy Mode: restored cloud sync & network pipelines"
                },
                status = "SUCCESS",
                latencyMs = 2L
            )
            _statusBanner.value = if (enabled) {
                "Local-Only Privacy Mode ON — zero outbound bytes enforced."
            } else {
                "Local-Only Privacy Mode OFF — cloud sync restored."
            }
        }
    }

    fun setCloudConsentAccepted(accepted: Boolean, onPersisted: () -> Unit = {}) {
        viewModelScope.launch {
            prefs.setCloudConsentAccepted(accepted)
            orchestrator.v2ActionLog.record(
                lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                action = "cloud_consent",
                tier = com.example.ai.v2.ToolPermissionTier.TIER_B_CONFIRM,
                outcome = if (accepted) "ACCEPTED" else "DECLINED"
            )
            onPersisted()
        }
    }

    fun setCloudMemoryLevel(level: CloudMemoryLevel) {
        viewModelScope.launch {
            prefs.setCloudMemoryLevel(level)
            orchestrator.v2ActionLog.record(
                lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                action = "cloud_memory_level",
                tier = com.example.ai.v2.ToolPermissionTier.TIER_B_CONFIRM,
                outcome = level.key
            )
            _statusBanner.value = "Cloud memory context set to ${level.label}."
        }
    }

    fun deleteAccountAndAllData(
        activityContext: android.content.Context,
        credentialManager: androidx.credentials.CredentialManager,
        onError: (String) -> Unit = {}
    ) {
        if (_isDeletingAccount.value) return
        viewModelScope.launch {
            _isDeletingAccount.value = true
            val coordinator = AccountDeletionCoordinator(
                reauthenticate = {
                    com.example.ui.auth.GoogleSignInHelper.reauthenticateCurrentUser(
                        activityContext,
                        credentialManager
                    )
                },
                getCurrentUserId = {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                },
                deleteCloudData = { uid ->
                    cloud.deleteAllUserCloudData(uid)
                },
                deleteAuthUser = {
                    val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    if (user != null) {
                        user.delete().await()
                    }
                },
                clearCredentialAndSignOut = {
                    com.example.ui.auth.GoogleSignInHelper.clearCredentialAndSignOut(credentialManager)
                },
                clearLocalDatabase = {
                    db.clearAllTables()
                },
                clearLocalPreferences = {
                    prefs.clearAll()
                },
                deleteVaultKey = {
                    SarahCryptoManager.deleteVaultKey()
                },
                localModelDirectories = {
                    listOf(
                        java.io.File(orchestrator.appContext.filesDir, "sarah_model"),
                        java.io.File(orchestrator.appContext.filesDir, "models"),
                        java.io.File(orchestrator.appContext.filesDir, "neural_snapshots")
                    )
                }
            )
            coordinator.executeDeletion().fold(
                onSuccess = { summary ->
                    _statusBanner.value = "Account and local vault deleted (${summary.cloudDocsDeleted} cloud records purged)."
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Account deletion failed before erasure."
                    _statusBanner.value = msg
                    onError(msg)
                }
            )
            _isDeletingAccount.value = false
        }
    }

    fun setSassLevel(level: Int) {
        val clamped = level.coerceIn(0, 3)
        viewModelScope.launch {
            prefs.setSassLevel(clamped)
            orchestrator.v2ActionLog.record(
                lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                action = "set_sass_level",
                tier = com.example.ai.v2.ToolPermissionTier.TIER_A_AUTO,
                outcome = "LEVEL_$clamped"
            )
            _statusBanner.value = "Persona cadence set to level $clamped (${if (clamped == 0) "Plain Warm" else "Sass $clamped/3"})."
        }
    }

    fun runV2Benchmark() {
        if (_isRunningBench.value) return
        viewModelScope.launch {
            _isRunningBench.value = true
            runCatching {
                orchestrator.benchRunner.runDiagnosticsBench()
            }.onSuccess { report ->
                _benchReport.value = report
                orchestrator.v2ActionLog.record(
                    lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                    action = "run_diagnostics_bench",
                    tier = com.example.ai.v2.ToolPermissionTier.TIER_A_AUTO,
                    outcome = "L0=${"%.1f".format(Locale.US, report.lane0AvgMs)}ms"
                )
                _statusBanner.value = "Hardware Bench: Lane 0 ${"%.2f".format(Locale.US, report.lane0AvgMs)}ms • ${report.recommendedLane.badge}"
            }.onFailure { err ->
                _statusBanner.value = "Bench failed: ${err.localizedMessage}"
            }
            _isRunningBench.value = false
        }
    }

    fun openStageScene(
        scene: com.example.ai.v2.SceneType,
        title: String = scene.label,
        subtitle: String = ""
    ) {
        if (scene == com.example.ai.v2.SceneType.LEARNED) {
            val triples = _knowledgeTriples.value
            val mems = memories.value
            val bullets = buildList {
                triples.takeLast(2).forEach { t ->
                    add("${t.subject} ${t.predicate.replace('_', ' ')} ${t.obj}")
                }
                mems.take(2).forEach { m ->
                    add(m.content.take(96).replace("\n", " "))
                }
            }.distinct().take(3).ifEmpty {
                listOf("Local neural encoder active (${mems.size} memories, ${triples.size} graph links).")
            }
            sceneDirector.showLearnedDigest(
                com.example.ai.v2.StageLearnedDigest(
                    headline = "What I Learned Recently",
                    bullets = bullets
                )
            )
        } else {
            sceneDirector.open(com.example.ai.v2.SceneRequest(scene = scene, title = title, subtitle = subtitle))
            if (scene == com.example.ai.v2.SceneType.GITHUB && _githubState.value.activitySnapshot == null) {
                val st = settings.value
                if (!st.localOnlyMode && st.allowGithubAccess &&
                    (st.hasGithubToken || st.watchedGithubRepos.isNotEmpty() || _githubState.value.selectedRepo != null)
                ) {
                    refreshGithubWorkspaceActivity()
                }
            }
        }
    }

    fun approvePendingTool() {
        if (orchestrator.resolveAgentApproval(true)) return
        val pending = sceneDirectorState.value.pendingConfirmation ?: return
        viewModelScope.launch {
            val out = orchestrator.executeApprovedV2Tool(currentUserId, pending.call)
            _messages.update {
                it + SarahChatMessage(
                    isUser = false,
                    text = out,
                    expert = CognitiveExpert.SYSTEM_TERMINAL,
                    confidence = 0.99f,
                    inferenceLane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX
                )
            }
            _statusBanner.value = out
        }
    }

    fun dismissPendingTool() {
        if (orchestrator.resolveAgentApproval(false)) return
        sceneDirector.clearConfirmation()
        orchestrator.v2ActionLog.record(
            lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
            action = "tier_b_dismissed",
            tier = com.example.ai.v2.ToolPermissionTier.TIER_B_CONFIRM,
            outcome = "CANCELED"
        )
    }

    fun clearV2ActionLog() {
        orchestrator.v2ActionLog.clear()
        _statusBanner.value = "Cleared session Action Log."
    }

    fun updatePersonalityTrait(trait: PersonalityTrait, value: Float) {
        orchestrator.personalityDriver.setTraitWeight(trait, value)
        val snap = orchestrator.personalityDriver.state.value
        orchestrator.voicePersonalityEngine.resolveProfile(
            contextMode = snap.activeContextMode,
            weights = snap.effectiveWeights,
            affect = sensorAffect.value,
            adultModeUnlocked = settings.value.stealthDarkMode && settings.value.adultModeVerified
        )
    }

    fun selectPersonalityContextMode(mode: PersonalityContextMode) {
        orchestrator.personalityDriver.setContextMode(mode)
        val voice = orchestrator.voicePersonalityEngine.onContextModeChanged(
            mode = mode,
            adultModeUnlocked = settings.value.stealthDarkMode && settings.value.adultModeVerified
        )
        viewModelScope.launch {
            prefs.setPersonalityContextMode(mode.name)
            runCatching {
                entangleManager.ensureDefaultEntanglements()
                entangleManager.collapseForContextMode(mode)
                refreshQuantumDiagnostics()
            }
            orchestrator.recordAudit(
                userId = currentUserId,
                action = "CONTEXT_MODE_${mode.name}",
                pipeline = "LOCAL",
                detail = "Switched PersonalityDriver context mode to ${mode.displayName} (voice=${voice.summaryBadge}) & collapsed Bell entanglements",
                status = "SUCCESS",
                latencyMs = 2L
            )
            _statusBanner.value = "Context Mode: ${mode.displayName} • Voice: ${voice.summaryBadge}"
        }
    }

    fun resetPersonalityBaseline() {
        orchestrator.personalityDriver.resetToMaxBlackBaseline()
        orchestrator.voicePersonalityEngine.onContextModeChanged(
            mode = PersonalityContextMode.CASUAL_SARCASM,
            adultModeUnlocked = settings.value.stealthDarkMode && settings.value.adultModeVerified
        )
    }

    private val _isNeuralLogPaused = MutableStateFlow(false)
    val isNeuralLogPaused: StateFlow<Boolean> = _isNeuralLogPaused.asStateFlow()
    private val _pausedNeuralLogSnapshot = MutableStateFlow<List<SynapticFiringEvent>?>(null)

    val neuralLogEvents: StateFlow<List<SynapticFiringEvent>> = combine(
        orchestrator.neuralEngine.observeSynapticLog(),
        _isNeuralLogPaused,
        _pausedNeuralLogSnapshot
    ) { live, paused, frozen ->
        if (paused && frozen != null) frozen else live
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        orchestrator.neuralEngine.observeSynapticLog().value
    )

    private val _localSnapshots = MutableStateFlow<List<NeuralSnapshotSummary>>(emptyList())
    val localSnapshots: StateFlow<List<NeuralSnapshotSummary>> = _localSnapshots.asStateFlow()

    private val _isCreatingSnapshot = MutableStateFlow(false)
    val isCreatingSnapshot: StateFlow<Boolean> = _isCreatingSnapshot.asStateFlow()

    val cameraVisionPipeline: CameraVisionPipeline = CameraVisionPipeline(
        neuralEngine = orchestrator.neuralEngine,
        onSurroundingsMemory = { summaryText, tags ->
            orchestrator.persistMemory(
                userId = currentUserId,
                content = summaryText,
                source = "camera_vision",
                tags = tags,
                importance = 0.80
            )
            refreshLearnedAssociations()
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
        },
        onKnowledgeGraphUpdated = {
            refreshLearnedAssociations()
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
        }
    )
    val liveVisionState: StateFlow<LiveVisionState> = cameraVisionPipeline.state

    val voiceInteractionPipeline: VoiceInteractionPipeline = VoiceInteractionPipeline(
        context = orchestrator.appContext,
        neuralEngine = orchestrator.neuralEngine,
        scope = viewModelScope
    )
    val voiceState: StateFlow<VoiceInteractionState> = voiceInteractionPipeline.state

    val voiceCommandModule: VoiceToTextCommandModule = VoiceToTextCommandModule(
        context = orchestrator.appContext,
        neuralEngine = orchestrator.neuralEngine,
        scope = viewModelScope,
        onDispatchCommand = { cmd -> executeTerminal(cmd) },
        shortcutTriggerResolver = { transcript ->
            com.example.shortcuts.CommandShortcutEngine
                .matchShortcut(transcript, commandShortcuts.value)
                ?.let { "shortcut run ${it.id}" }
        }
    )
    val voiceCommandState: StateFlow<VoiceCommandModuleState> = voiceCommandModule.state

    fun startVoiceCommandListening() {
        voiceCommandModule.startListening()
    }

    fun stopVoiceCommandListening() {
        voiceCommandModule.stopListening()
    }

    fun toggleVoiceCommandAutoExecute() {
        voiceCommandModule.toggleAutoExecute()
    }

    fun reportVoiceCommandPermissionDenied() {
        voiceCommandModule.reportPermissionDenied()
    }

    fun confirmAdultAgeAndSummonDarkMode() {
        viewModelScope.launch {
            prefs.confirmAdultAge(true)
            toggleStealthDarkMode(true, bypassAgeCheck = true)
            orchestrator.recordAudit(
                userId = currentUserId,
                action = "ADULT_18_CONFIRMED",
                pipeline = "SECURITY",
                detail = "User confirmed 18+ age requirement for Full Dark Mode",
                status = "SUCCESS",
                latencyMs = 2L
            )
        }
    }

    fun toggleStealthDarkMode(enabled: Boolean, bypassAgeCheck: Boolean = false) {
        viewModelScope.launch {
            if (enabled && !bypassAgeCheck && !settings.value.adultModeVerified) {
                _statusBanner.value = "18+ age confirmation is required before summoning Dark Mode Sarah."
                return@launch
            }
            prefs.setStealthDarkMode(enabled)
            _shadowSarahState.update { it.copy(isSummoned = enabled, error = null) }
            orchestrator.voicePersonalityEngine.onContextModeChanged(
                mode = personalityState.value.activeContextMode,
                adultModeUnlocked = enabled && (bypassAgeCheck || settings.value.adultModeVerified)
            )
            if (enabled) {
                val host = settings.value.torProxyHost
                val port = settings.value.torProxyPort
                val status = onionAgent.probeTorProxy(host, port)
                _shadowSarahState.update {
                    it.copy(
                        isSummoned = true,
                        proxyHost = host,
                        proxyPort = port,
                        proxyStatus = status
                    )
                }
                _statusBanner.value = if (status == TorProxyStatus.CONNECTED) {
                    "Shadow Sarah (18+) summoned • Full Dark Mode active (Tor SOCKS5 connected)"
                } else {
                    "Shadow Sarah (18+) summoned • Full Dark Mode active (start Orbot/Tor on $host:$port for .onion access)"
                }
            } else {
                _statusBanner.value = "Shadow Sarah dismissed • Returned to Sarah Warm Mode"
            }
        }
    }

    fun probeTorProxy(host: String, port: Int) {
        viewModelScope.launch {
            val cleanHost = host.trim().ifBlank { "127.0.0.1" }
            val cleanPort = port.coerceIn(1, 65535)
            prefs.updateTorProxyConfig(cleanHost, cleanPort)
            val status = onionAgent.probeTorProxy(cleanHost, cleanPort)
            _shadowSarahState.update {
                it.copy(
                    proxyHost = cleanHost,
                    proxyPort = cleanPort,
                    proxyStatus = status,
                    error = if (status == TorProxyStatus.OFFLINE) {
                        "Local Tor/Orbot SOCKS5 proxy unreachable at $cleanHost:$cleanPort. Start Orbot to browse .onion sites anonymously."
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun browseOnionSafely(rawUrl: String, host: String, port: Int) {
        if (settings.value.localOnlyMode) {
            _shadowSarahState.update {
                it.copy(error = "Blocked: Local-Only Privacy Mode restricts Sarah to purely on-device processing.")
            }
            return
        }
        if (!settings.value.stealthDarkMode) {
            _shadowSarahState.update {
                it.copy(error = "Summon Shadow Sarah (Full Dark Mode) before accessing .onion services.")
            }
            return
        }
        viewModelScope.launch {
            val cleanHost = host.trim().ifBlank { "127.0.0.1" }
            val cleanPort = port.coerceIn(1, 65535)
            prefs.updateTorProxyConfig(cleanHost, cleanPort)
            _shadowSarahState.update {
                it.copy(isBrowsing = true, proxyHost = cleanHost, proxyPort = cleanPort, error = null)
            }

            val result = onionAgent.fetchAndExtract(rawUrl, cleanHost, cleanPort)
            result.onSuccess { report ->
                var newSkillsCount = 0
                if (report.safetyChecksPassed) {
                    val combinedText = buildString {
                        append(report.title)
                        append(". ")
                        append(report.summary)
                        if (report.extractedFacts.isNotEmpty()) {
                            append(" ")
                            append(report.extractedFacts.joinToString(" "))
                        }
                    }
                    orchestrator.neuralEngine.learnFromText(combinedText, source = "web_research")
                    val vec64Csv = orchestrator.neuralEngine.compressTo64Csv(
                        orchestrator.neuralEngine.encode(combinedText)
                    )
                    db.memoryDao().upsertMemory(
                        MemoryChunkEntity(
                            id = "onion_${System.currentTimeMillis()}",
                            userId = currentUserId,
                            content = "[Shadow .onion] ${report.title}: ${report.summary}".take(500),
                            source = "web_research",
                            tagsCsv = "onion,tor,web_research,shadow_sarah",
                            vectorCsv = vec64Csv,
                            syncedToCloud = false
                        )
                    )
                    report.extractedSkills.forEach { sk ->
                        db.skillDao().upsertSkill(
                            SkillNodeEntity(
                                id = "onion_skill_${sk.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")}",
                                userId = currentUserId,
                                name = sk.name,
                                domain = sk.domain,
                                proficiency = 0.72,
                                usageCount = 1L,
                                promptTemplate = sk.promptTemplate
                            )
                        )
                        newSkillsCount++
                    }
                    refreshLearnedAssociations()
                }
                orchestrator.recordAudit(
                    userId = currentUserId,
                    action = "ONION_RESEARCH",
                    pipeline = "SHADOW_SARAH",
                    detail = "${report.title} (${report.statusNote})",
                    status = if (report.safetyChecksPassed) "OK" else "WARNING",
                    latencyMs = report.fetchMs
                )
                _shadowSarahState.update { cur ->
                    cur.copy(
                        isBrowsing = false,
                        proxyStatus = TorProxyStatus.CONNECTED,
                        lastReport = report,
                        history = (listOf(report) + cur.history).take(12),
                        totalFactsCollected = cur.totalFactsCollected + report.extractedFacts.size,
                        totalSkillsAcquired = cur.totalSkillsAcquired + newSkillsCount,
                        error = null
                    )
                }
                _statusBanner.value = "Shadow Sarah collected ${report.extractedFacts.size} facts & $newSkillsCount skills safely."
            }.onFailure { err ->
                val msg = err.message ?: "Failed to reach .onion service via SOCKS5 $cleanHost:$cleanPort"
                _shadowSarahState.update {
                    it.copy(
                        isBrowsing = false,
                        proxyStatus = if (msg.contains("onion", true) && msg.contains("Only valid", true)) {
                            it.proxyStatus
                        } else {
                            TorProxyStatus.OFFLINE
                        },
                        error = msg
                    )
                }
            }
        }
    }

    init {
        orchestrator.batteryUsageService.startMonitoring(viewModelScope)
        orchestrator.sensorAffectPredictor.startMonitoring()
        orchestrator.controllerHub.startMonitoring()
        viewModelScope.launch {
            runCatching {
                val metrics = orchestrator.bootstrapForUser(currentUserId)
                voiceInteractionPipeline.refreshPrivacyStatus()
                voiceCommandModule.refreshPrivacyStatus()
                _modelMetrics.value = metrics
                _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                refreshLearnedAssociations()
                refreshWorkspaceFiles()
                _localSnapshots.value = orchestrator.snapshotManager.listLocalSnapshots()
                // Attempt background flush & cross-device restore on startup only when signed in & online
                val signedIn = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null
                if (signedIn && !settings.value.localOnlyMode && orchestrator.isNetworkOnline()) {
                    val synced = orchestrator.flushPendingSync(currentUserId)
                    if (synced > 0) {
                        _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                        _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                        refreshLearnedAssociations()
                    }
                }
            }.onFailure { err ->
                Log.e(TAG, "Bootstrap failed", err)
                _statusBanner.value = "Model bootstrap warning: ${err.localizedMessage}"
            }
        }
        viewModelScope.launch {
            mlpServiceStatus.collect { status ->
                if (status.phase == MLPTrainingLoop.LoopPhase.COMPLETED) {
                    _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                    _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                refreshTelemetry()
                orchestrator.thermalGovernor.sampleNow()
                delay(4000L)
            }
        }
        viewModelScope.launch {
            sceneDirector.uiEvents.collect { evt ->
                when (evt) {
                    is com.example.ai.v2.UiEvent.ApproveTool -> approvePendingTool()
                    is com.example.ai.v2.UiEvent.DismissTool -> dismissPendingTool()
                    is com.example.ai.v2.UiEvent.CancelTimelineItem -> sceneDirector.removeTimelineItem(evt.itemId)
                    is com.example.ai.v2.UiEvent.UpdateDraftBody -> sceneDirector.updateDraftBody(evt.body)
                    is com.example.ai.v2.UiEvent.ToggleLocalOnly -> setLocalOnlyMode(evt.enabled)
                    is com.example.ai.v2.UiEvent.SetSassLevel -> setSassLevel(evt.level)
                    is com.example.ai.v2.UiEvent.RunBenchmark -> runV2Benchmark()
                    is com.example.ai.v2.UiEvent.ExecuteTerminal -> executeTerminal(evt.command)
                    is com.example.ai.v2.UiEvent.TriggerSelfImprovement -> triggerSelfImprovementCycle()
                    is com.example.ai.v2.UiEvent.ExportKnowledgeGraph -> exportKnowledgeGraphNow()
                    is com.example.ai.v2.UiEvent.DeleteMemory -> deleteMemory(evt.memoryId)
                    is com.example.ai.v2.UiEvent.SearchGithub -> searchPublicGithubRepos(evt.query)
                    is com.example.ai.v2.UiEvent.LoadMyGithubRepos -> loadGithubRepos()
                    is com.example.ai.v2.UiEvent.OpenGithubRepoSlug -> {
                        val repoDto = _githubState.value.repos.firstOrNull {
                            it.fullName.equals(evt.fullName, ignoreCase = true)
                        } ?: GitHubRepoDto(
                            id = evt.fullName.hashCode().toLong(),
                            name = evt.fullName.substringAfter('/', evt.fullName),
                            fullName = evt.fullName,
                            description = null,
                            language = null,
                            stars = 0,
                            private = false,
                            defaultBranch = "main",
                            htmlUrl = "https://github.com/${evt.fullName}"
                        )
                        openGithubRepo(repoDto, evt.path)
                    }
                    is com.example.ai.v2.UiEvent.OpenGithubFilePath -> {
                        val item = _githubState.value.directoryItems.firstOrNull { it.path == evt.path }
                        if (item != null) openGithubFile(item)
                    }
                    is com.example.ai.v2.UiEvent.SelectGithubRepoSection -> selectGithubRepoSection(evt.section)
                    is com.example.ai.v2.UiEvent.RefreshGithubActivity -> refreshGithubWorkspaceActivity()
                    is com.example.ai.v2.UiEvent.RunWebResearch -> runWebResearch(evt.query)
                    is com.example.ai.v2.UiEvent.CreateQuickNote -> createSandboxDocument(
                        fileName = evt.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "sarah_note" } + ".md",
                        content = evt.body,
                        formatExt = "md"
                    )
                    is com.example.ai.v2.UiEvent.AskSarah -> sendMessage(evt.prompt)
                    is com.example.ai.v2.UiEvent.SetClarityMode -> {
                        sceneDirector.setClarityMode(evt.mode)
                        orchestrator.v2ActionLog.record(
                            lane = com.example.ai.v2.InferenceLane.LANE_0_REFLEX,
                            action = "clarity_mode",
                            tier = com.example.ai.v2.ToolPermissionTier.TIER_A_AUTO,
                            outcome = evt.mode.shortBadge
                        )
                        _statusBanner.value = "Clarity mode set to ${evt.mode.label}"
                    }
                    is com.example.ai.v2.UiEvent.RunFutureSocietyBrief -> {
                        viewModelScope.launch {
                            val report = orchestrator.runFutureSocietyAnalysis(evt.domain, evt.inputText)
                            _statusBanner.value = "${report.domain.badge} brief ready (#${report.provenance.artifactHashShort})"
                        }
                    }
                    is com.example.ai.v2.UiEvent.InspectCodeSnippet -> {
                        sceneDirector.openCodeSnippet(evt.language, evt.code)
                    }
                    else -> Unit
                }
            }
        }
        // Persist active Stage scene & timeline timers cleanly across restarts
        viewModelScope.launch {
            var firstEmission = true
            sceneDirectorState.collect { st ->
                if (firstEmission) {
                    firstEmission = false
                    return@collect
                }
                delay(250L)
                prefs.savePersistedStageJson(sceneDirector.exportSnapshotJson())
            }
        }
        // Automatic synchronized JSON backup whenever KnowledgeGraph memories, Hebbian nodes, or triples change
        viewModelScope.launch {
            combine(
                memories,
                hebbianNodes,
                _knowledgeTriples,
                settings
            ) { mems, hebb, triples, st ->
                Triple(Triple(mems, hebb, triples), st.autoExportKnowledgeGraph, Unit)
            }.collect { (graphData, autoEnabled, _) ->
                knowledgeGraphAutoExporter.setAutoSyncEnabled(autoEnabled)
                if (autoEnabled && (graphData.first.isNotEmpty() || graphData.second.isNotEmpty() || graphData.third.isNotEmpty())) {
                    delay(450L)
                    knowledgeGraphAutoExporter.syncExportNow(
                        memories = graphData.first,
                        hebbianNodes = graphData.second,
                        triples = graphData.third,
                        forceWrite = false
                    )
                }
            }
        }
        // Keep CameraVisionPipeline's high-rate head-pose observer synced with HeadGazeNavigationController
        viewModelScope.launch {
            headTrackingState.collect { ht ->
                val shouldStream = ht.config.enabled ||
                    ht.status == com.example.headtracking.HeadTrackingStatus.CALIBRATING
                if (shouldStream) {
                    cameraVisionPipeline.setHeadPoseObserver(active = true) { bitmap ->
                        val pose = orchestrator.facePoseEstimator.estimatePose(
                            bitmap = bitmap,
                            mirrorFrontCamera = true
                        )
                        if (pose != null) {
                            orchestrator.headGazeController.processPoseSample(pose)
                        } else {
                            orchestrator.headGazeController.onNoFaceFrame()
                        }
                    }
                } else {
                    cameraVisionPipeline.setHeadPoseObserver(active = false, observer = null)
                }
            }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun refreshBatteryPowerTelemetry() {
        val snap = orchestrator.batteryUsageService.sampleDeviceBattery()
        _statusBanner.value = "Battery sampled: ${snap.batteryPercent}% (${snap.chargeSource}) • ${"%.1f".format(Locale.US, snap.estimatedNeuralPowerMw)} mW"
    }

    fun resetBatteryPowerTelemetry() {
        orchestrator.batteryUsageService.resetSession()
        _statusBanner.value = "Reset Sarah-Neural v1 session power counters."
    }

    fun toggleBatteryEcoMode() {
        val snap = orchestrator.batteryUsageService.toggleEcoMode()
        _statusBanner.value = if (snap.ecoModeForced) {
            "Eco Battery Saver enabled (${snap.recommendedProfile.label})."
        } else {
            "Adaptive power profile restored (${snap.recommendedProfile.label})."
        }
    }

    fun toggleNeuralLogPaused() {
        val nextPaused = !_isNeuralLogPaused.value
        _pausedNeuralLogSnapshot.value = if (nextPaused) {
            orchestrator.neuralEngine.observeSynapticLog().value
        } else {
            null
        }
        _isNeuralLogPaused.value = nextPaused
    }

    fun clearNeuralLog() {
        orchestrator.neuralEngine.clearSynapticLog()
        if (_isNeuralLogPaused.value) {
            _pausedNeuralLogSnapshot.value = emptyList()
        }
    }

    fun fireNeuralDiagnosticPulse() {
        viewModelScope.launch {
            val res = orchestrator.neuralEngine.processInput(
                "diagnostic synaptic probe telemetry hebbian routing check"
            )
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
            _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
            refreshLearnedAssociations()
            _statusBanner.value = "Synaptic probe fired -> ${res.expert.label} (${(res.confidence * 100).toInt()}%, ${res.latencyMs}ms)"
        }
    }

    fun clearInferenceLatency() {
        orchestrator.neuralEngine.clearInferenceLatency()
    }

    fun dismissNeuralAlert() {
        orchestrator.neuralEngine.dismissNeuralAlert()
    }

    fun triggerSelfHealingCheck(simulatedAnomaly: NeuralAnomalyKind? = null) {
        viewModelScope.launch {
            val alert = orchestrator.neuralEngine.runSelfHealingDiagnostics(simulatedAnomaly)
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
            _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
            if (alert == null) {
                _statusBanner.value = "Sarah-Neural v1 self-healing scan: all synapses & latencies healthy"
            }
        }
    }

    fun saveLocalNeuralSnapshot(label: String = "") {
        if (_isCreatingSnapshot.value) return
        viewModelScope.launch {
            _isCreatingSnapshot.value = true
            val t0 = System.currentTimeMillis()
            runCatching {
                orchestrator.snapshotManager.saveLocalSnapshot(currentUserId, label)
            }.onSuccess { summary ->
                _localSnapshots.value = orchestrator.snapshotManager.listLocalSnapshots()
                val dur = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                orchestrator.recordAudit(
                    userId = currentUserId,
                    action = "NEURAL_SNAPSHOT_SAVED",
                    pipeline = "OPS",
                    detail = "Saved ${summary.fileName} (${summary.sizeBytes / 1024} KB, sha256:${summary.sha256Short})",
                    status = "SUCCESS",
                    latencyMs = dur
                )
                _statusBanner.value = "Snapshot saved: ${summary.fileName} (${summary.sizeBytes / 1024} KB)"
            }.onFailure { err ->
                _statusBanner.value = "Snapshot failed: ${err.localizedMessage ?: "Unknown error"}"
            }
            _isCreatingSnapshot.value = false
        }
    }

    fun exportNeuralSnapshotToUri(uri: Uri, label: String = "") {
        if (_isCreatingSnapshot.value) return
        viewModelScope.launch {
            _isCreatingSnapshot.value = true
            val t0 = System.currentTimeMillis()
            orchestrator.snapshotManager.exportSnapshotToUri(currentUserId, uri, label).fold(
                onSuccess = { summary ->
                    val dur = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    orchestrator.recordAudit(
                        userId = currentUserId,
                        action = "NEURAL_SNAPSHOT_EXPORTED",
                        pipeline = "OPS",
                        detail = "Exported ${summary.fileName} (${summary.sizeBytes / 1024} KB, sha256:${summary.sha256Short})",
                        status = "SUCCESS",
                        latencyMs = dur
                    )
                    _statusBanner.value = "Exported Sarah-Neural snapshot (${summary.sizeBytes / 1024} KB • sha256:${summary.sha256Short})"
                },
                onFailure = { err ->
                    _statusBanner.value = "Export failed: ${err.localizedMessage ?: "Unable to write file"}"
                }
            )
            _isCreatingSnapshot.value = false
        }
    }

    fun deleteLocalNeuralSnapshot(fileName: String) {
        viewModelScope.launch {
            val deleted = orchestrator.snapshotManager.deleteLocalSnapshot(fileName)
            if (deleted) {
                _localSnapshots.value = orchestrator.snapshotManager.listLocalSnapshots()
                _statusBanner.value = "Deleted local snapshot $fileName"
            }
        }
    }

    private suspend fun refreshLearnedAssociations() {
        val (triples, transitions) = orchestrator.neuralEngine.exportLearnedAssociations()
        _knowledgeTriples.value = triples
        _ngramTransitions.value = transitions
    }

    private suspend fun refreshTelemetry() {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = rt.maxMemory() / (1024 * 1024)
        val (availRam, totalRam) = readSystemRamMb()
        val pending = orchestrator.countPendingSync(currentUserId)
        val online = orchestrator.isNetworkOnline()
        _telemetry.update { cur ->
            cur.copy(
                usedHeapMb = usedMb,
                maxHeapMb = maxMb,
                availRamMb = availRam,
                totalRamMb = totalRam,
                isOnline = online,
                pendingSyncCount = pending
            )
        }
    }

    fun sendMessage(
        text: String,
        attachedBitmap: Bitmap? = null,
        viaVoice: Boolean = false,
        onCompleteReply: ((String) -> Unit)? = null
    ) {
        val clean = text.trim()
        if ((clean.isBlank() && attachedBitmap == null) || _isGenerating.value) return
        val prompt = clean.ifBlank { "Analyze this visual frame for me." }

        _messages.update {
            it + SarahChatMessage(
                isUser = true,
                text = if (attachedBitmap != null) "[Visual Attached] $prompt" else prompt
            )
        }
        _isGenerating.value = true
        _streamingText.value = ""
        _activeTraces.value = emptyList()

        val priorTurns = _messages.value.takeLast(6).map { it.isUser to it.text }
        viewModelScope.launch {
            try {
                orchestrator.respondStreaming(
                    userId = currentUserId,
                    query = prompt,
                    attachedBitmap = attachedBitmap,
                    viaVoice = viaVoice,
                    recentHistory = priorTurns
                ).collect { update ->
                    when (update) {
                        is SarahStreamUpdate.Trace -> _activeTraces.update { it + update.step }
                        is SarahStreamUpdate.Token -> _streamingText.value = update.accumulatedText
                        is SarahStreamUpdate.Complete -> {
                            _messages.update { it + update.message }
                            _streamingText.value = ""
                            _activeTraces.value = emptyList()
                            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                            _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                            refreshLearnedAssociations()
                            _telemetry.update { cur ->
                                cur.copy(
                                    latencyHistoryMs = (cur.latencyHistoryMs + update.message.latencyMs.toFloat()).takeLast(14)
                                )
                            }
                            onCompleteReply?.invoke(update.message.prosodySpokenText)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Inference error", e)
                _messages.update {
                    it + SarahChatMessage(
                        isUser = false,
                        text = "Whoa, hit a snag in my cognitive router: ${e.localizedMessage ?: "Unknown error"}. Check the Ops Dashboard for diagnostics!"
                    )
                }
            } finally {
                _isGenerating.value = false
                refreshTelemetry()
            }
        }
    }

    fun giveFeedback(messageId: String, positive: Boolean) {
        val list = _messages.value
        val msgIndex = list.indexOfFirst { it.id == messageId }
        if (msgIndex < 0) return
        val targetMsg = list[msgIndex]
        val userPrompt = list.take(msgIndex).lastOrNull { it.isUser }?.text ?: targetMsg.text

        _messages.update { cur ->
            cur.map { if (it.id == messageId) it.copy(feedbackGiven = positive) else it }
        }
        viewModelScope.launch {
            val newLoss = orchestrator.applyFeedback(currentUserId, userPrompt, targetMsg.expert, positive)
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
            _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
            _statusBanner.value = "SGD Weight Update: ${targetMsg.expert.label} (loss=${"%.4f".format(Locale.US, newLoss)})"
        }
    }

    fun executeTerminal(command: String) {
        val clean = command.trim()
        if (clean.isBlank()) return
        if (clean.equals("clear", ignoreCase = true)) {
            viewModelScope.launch {
                db.terminalDao().clearHistory(currentUserId)
                _appsCliLastOutput.value = ""
            }
            return
        }
        viewModelScope.launch {
            val t0 = System.currentTimeMillis()
            val (output, exitCode) = orchestrator.executeTerminalCommand(currentUserId, clean)
            val dur = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            db.terminalDao().insertEntry(
                TerminalHistoryEntity(
                    userId = currentUserId,
                    command = clean,
                    output = output,
                    exitCode = exitCode,
                    durationMs = dur
                )
            )
            if (com.example.appscli.AppsCliCommandRegistry.isAppsCliCommand(clean) || clean.equals("confirm", ignoreCase = true)) {
                _appsCliLastOutput.value = output
                _appsDoctorReport.value = orchestrator.appsCliEngine.inspectDoctor()
            }
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
            _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
            refreshLearnedAssociations()
            refreshTelemetry()
        }
    }

    fun refreshAppsDoctor() {
        viewModelScope.launch {
            _appsDoctorReport.value = orchestrator.appsCliEngine.inspectDoctor()
        }
    }

    fun executeAppsCliFromWorkspace(command: String) {
        val clean = command.trim()
        if (clean.isBlank()) return
        executeTerminal(clean)
    }

    fun triggerSelfImprovementCycle() {
        viewModelScope.launch {
            val mems = db.memoryDao().getMemoriesSnapshot(currentUserId)
            val replay = orchestrator.neuralEngine.updateWeightsBatch(mems)
            val hebb = orchestrator.neuralEngine.triggerHebbianLearning(
                text = "self improvement replay epoch ${replay.epochsTotal} synaptic consolidation",
                expert = CognitiveExpert.MEMORY_RECALL,
                reward = 0.85f
            )
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
            _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
            orchestrator.recordAudit(
                userId = currentUserId,
                action = "NEURAL_SELF_IMPROVE",
                pipeline = "LOCAL",
                detail = "MLP epoch #${replay.epochsTotal} loss=${"%.4f".format(Locale.US, replay.avgLossAfter)} + Hebbian steps=${hebb.stepsTotal}",
                status = "SUCCESS",
                latencyMs = replay.durationMs
            )
            _statusBanner.value = "Self-Improvement Complete: loss ${"%.4f".format(Locale.US, replay.avgLossAfter)}, Hebbian steps=${hebb.stepsTotal}"
        }
    }

    fun launchMlpTrainingService(appContext: android.content.Context) {
        MLPTrainingLoop.start(appContext, currentUserId, epochs = 4, asForeground = false)
        _statusBanner.value = "MLPTrainingLoop Background Service started for local weight optimization."
    }

    fun runWeightPruningNow(appContext: android.content.Context = orchestrator.appContext) {
        viewModelScope.launch {
            val rep = WeightPruningService.executePruningPass(
                context = appContext,
                userId = currentUserId,
                db = db,
                installer = orchestrator.installer,
                neuralRepository = orchestrator.neuralRepository,
                prefs = prefs,
                neuralEngine = orchestrator.neuralEngine
            )
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
            _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
            refreshTelemetry()
            _statusBanner.value = "WeightPruningService pruned ${rep.nodesPruned} near-zero nodes (-${rep.reclaimedBytes} B)."
        }
    }

    fun updateTerminalConfig(prompt: String, theme: TerminalThemeStyle) {
        viewModelScope.launch {
            prefs.updateTerminalConfig(prompt, theme)
            orchestrator.recordAudit(currentUserId, "TERMINAL_THEME", "TERMINAL", "Updated prompt='$prompt' theme=${theme.label}", "SUCCESS", 3L)
        }
    }

    fun saveAndVerifyGithubToken(rawPat: String) {
        val trimmed = rawPat.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            _githubState.update { it.copy(isLoading = true, error = null) }
            prefs.saveGithubPat(trimmed)
            val userRes = orchestrator.gitHubService.verifyToken(trimmed)
            userRes.fold(
                onSuccess = { user ->
                    val reposRes = orchestrator.gitHubService.listMyRepos(trimmed)
                    _githubState.update {
                        it.copy(
                            isLoading = false,
                            authenticatedLogin = user.login,
                            repos = reposRes.getOrDefault(emptyList()),
                            error = null
                        )
                    }
                    orchestrator.recordAudit(currentUserId, "GITHUB_PAT_SAVED", "SECURITY", "Encrypted PAT verified for @${user.login}", "SUCCESS", 45L)
                    _statusBanner.value = "GitHub PAT encrypted in Android Keystore for @${user.login}"
                    refreshGithubWorkspaceActivity(focusRepo = null)
                },
                onFailure = { err ->
                    _githubState.update { it.copy(isLoading = false, error = err.localizedMessage ?: "Token verification failed") }
                    orchestrator.recordAudit(currentUserId, "GITHUB_PAT_FAILED", "SECURITY", err.localizedMessage ?: "Failed", "ERROR", 25L)
                }
            )
        }
    }

    fun loadGithubRepos() {
        viewModelScope.launch {
            val st = settings.value
            if (st.localOnlyMode) {
                _githubState.update { it.copy(error = "Blocked: Local-Only Privacy Mode restricts Sarah to on-device processing.") }
                return@launch
            }
            if (!st.allowGithubAccess) {
                _githubState.update { it.copy(error = "GitHub access disabled by Security Policy") }
                return@launch
            }
            val pat = SarahCryptoManager.decryptSecret(st.encryptedGithubPat)
            if (pat.isBlank()) {
                _githubState.update { it.copy(error = "Add your GitHub Personal Access Token above or search public repos.") }
                return@launch
            }
            _githubState.update { it.copy(isLoading = true, error = null) }
            orchestrator.gitHubService.listMyRepos(pat).fold(
                onSuccess = { repos ->
                    _githubState.update { it.copy(isLoading = false, repos = repos, selectedRepo = null, openFileContent = null) }
                    refreshGithubWorkspaceActivity(focusRepo = null)
                },
                onFailure = { err ->
                    _githubState.update { it.copy(isLoading = false, error = err.localizedMessage) }
                }
            )
        }
    }

    fun searchPublicGithubRepos(query: String) {
        if (query.isBlank()) return
        if (settings.value.localOnlyMode) {
            _githubState.update { it.copy(error = "Blocked: Local-Only Privacy Mode restricts Sarah to on-device processing.") }
            return
        }
        viewModelScope.launch {
            _githubState.update { it.copy(isLoading = true, error = null) }
            val pat = SarahCryptoManager.decryptSecret(settings.value.encryptedGithubPat).ifBlank { null }
            orchestrator.gitHubService.searchRepos(query.trim(), pat).fold(
                onSuccess = { repos ->
                    _githubState.update { it.copy(isLoading = false, repos = repos, selectedRepo = null, openFileContent = null) }
                    orchestrator.recordAudit(currentUserId, "GITHUB_SEARCH", "GITHUB", "Searched '$query' (${repos.size} repos)", "SUCCESS", 40L)
                },
                onFailure = { err ->
                    _githubState.update { it.copy(isLoading = false, error = err.localizedMessage) }
                }
            )
        }
    }

    fun watchGithubRepo(rawRepo: String) {
        val clean = rawRepo.trim()
        if (clean.isBlank()) return
        executeTerminal("github monitor add $clean")
    }

    fun unwatchGithubRepo(rawRepo: String) {
        val clean = rawRepo.trim()
        if (clean.isBlank()) return
        executeTerminal("github monitor remove $clean")
    }

    fun pollGithubMonitorNow() {
        executeTerminal("github monitor poll")
    }

    fun toggleGithubMonitorService() {
        val currentlyRunning = githubMonitorState.value.isMonitoring
        executeTerminal(if (currentlyRunning) "github monitor stop" else "github monitor start")
    }

    fun openGithubRepo(repo: GitHubRepoDto, path: String = "") {
        viewModelScope.launch {
            _githubState.update {
                it.copy(
                    isLoading = true,
                    selectedRepo = repo,
                    currentPath = path,
                    openFileContent = null,
                    lastFileAnalysis = null,
                    selectedRepoSection = 0,
                    issues = emptyList(),
                    issuesReport = null,
                    prActivitySummary = null,
                    error = null
                )
            }
            orchestrator.runGithubRepoBrowse(currentUserId, repo, path).fold(
                onSuccess = { snapshot ->
                    _githubState.update { it.copy(isLoading = false, directoryItems = snapshot.entries) }
                    refreshLearnedAssociations()
                    _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                },
                onFailure = { err ->
                    _githubState.update { it.copy(isLoading = false, error = err.localizedMessage) }
                }
            )
        }
    }

    fun selectGithubRepoSection(section: Int) {
        val repo = _githubState.value.selectedRepo
        _githubState.update { it.copy(selectedRepoSection = section, error = null) }
        if (repo != null) {
            if (section == 1 && _githubState.value.issuesReport == null) {
                loadGithubRepoIssues(repo, "open")
            } else if (section == 2 && _githubState.value.prActivitySummary == null) {
                loadGithubRepoPullRequests(repo, "all")
            } else if (section == 3) {
                val loadedForRepo = _githubState.value.activitySnapshot?.scopeLabel.equals(repo.fullName, ignoreCase = true)
                if (!loadedForRepo) {
                    refreshGithubWorkspaceActivity(focusRepo = repo)
                }
            }
        }
    }

    fun refreshGithubWorkspaceActivity(focusRepo: GitHubRepoDto? = _githubState.value.selectedRepo) {
        viewModelScope.launch {
            _githubState.update { it.copy(isActivityLoading = true, activityError = null) }
            orchestrator.runGithubWorkspaceActivity(currentUserId, focusRepo).fold(
                onSuccess = { snapshot ->
                    _githubState.update {
                        it.copy(
                            isActivityLoading = false,
                            authenticatedLogin = snapshot.authenticatedLogin ?: it.authenticatedLogin,
                            activitySnapshot = snapshot,
                            activityError = null
                        )
                    }
                    if (snapshot.triplesLearned > 0) {
                        refreshLearnedAssociations()
                        _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                    }
                    _statusBanner.value = snapshot.summaryHeadline
                },
                onFailure = { err ->
                    _githubState.update {
                        it.copy(
                            isActivityLoading = false,
                            activityError = err.localizedMessage ?: "Failed to load GitHub activity feed"
                        )
                    }
                }
            )
        }
    }

    fun loadGithubRepoIssues(repo: GitHubRepoDto, state: String = "open") {
        viewModelScope.launch {
            _githubState.update { it.copy(isLoading = true, selectedRepoSection = 1, error = null) }
            orchestrator.runGithubIssues(currentUserId, repo, state).fold(
                onSuccess = { report ->
                    _githubState.update {
                        it.copy(
                            isLoading = false,
                            issues = report.issues,
                            issuesReport = report,
                            error = null
                        )
                    }
                    refreshLearnedAssociations()
                    _statusBanner.value = "Loaded ${report.issues.size} $state issues for ${repo.fullName}"
                },
                onFailure = { err ->
                    _githubState.update { it.copy(isLoading = false, error = err.localizedMessage) }
                }
            )
        }
    }

    fun loadGithubRepoPullRequests(repo: GitHubRepoDto, state: String = "all") {
        viewModelScope.launch {
            _githubState.update { it.copy(isLoading = true, selectedRepoSection = 2, error = null) }
            orchestrator.runGithubPullRequestSummary(currentUserId, repo, state).fold(
                onSuccess = { summary ->
                    _githubState.update {
                        it.copy(
                            isLoading = false,
                            prActivitySummary = summary,
                            error = null
                        )
                    }
                    refreshLearnedAssociations()
                    _statusBanner.value = summary.headline
                },
                onFailure = { err ->
                    _githubState.update { it.copy(isLoading = false, error = err.localizedMessage) }
                }
            )
        }
    }

    fun openGithubFile(item: GitHubContentDto) {
        val repo = _githubState.value.selectedRepo ?: return
        if (item.type == "dir") {
            openGithubRepo(repo, item.path)
            return
        }
        val siblings = _githubState.value.directoryItems
            .filter { it.path != item.path }
            .take(8)
            .map { if (it.type == "dir") "${it.name}/" else it.name }
        viewModelScope.launch {
            _githubState.update { it.copy(isLoading = true, error = null) }
            orchestrator.runGithubFileAnalysis(currentUserId, repo, item, siblings).fold(
                onSuccess = { analysis ->
                    _githubState.update {
                        it.copy(
                            isLoading = false,
                            openFileName = item.path,
                            openFileContent = analysis.content.take(6000),
                            openFileAnalysis = analysis.summaryReport,
                            lastFileAnalysis = analysis
                        )
                    }
                    refreshLearnedAssociations()
                    _modelMetrics.value = analysis.metricsAfter ?: orchestrator.neuralEngine.getMetrics()
                    _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                    _statusBanner.value = "Analyzed ${item.name} (+${analysis.triplesLearned} KG, ${analysis.inference.expert.label})"
                },
                onFailure = { err ->
                    _githubState.update { it.copy(isLoading = false, error = err.localizedMessage) }
                }
            )
        }
    }

    fun runWebResearch(input: String) {
        val clean = input.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _webState.update { it.copy(isLoading = true, error = null) }
            orchestrator.runWebResearchAndRefine(currentUserId, clean).fold(
                onSuccess = { report ->
                    _webState.update {
                        it.copy(
                            isLoading = false,
                            lastResult = report.researchResult,
                            lastRefinement = report,
                            error = null
                        )
                    }
                    refreshLearnedAssociations()
                    _modelMetrics.value = report.metricsAfter ?: orchestrator.neuralEngine.getMetrics()
                    _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                    _statusBanner.value = "Refined Sarah-Neural from web (+${report.triplesLearned} KG triples, loss ${"%.4f".format(Locale.US, report.lossAfter)})"
                    refreshTelemetry()
                },
                onFailure = { err ->
                    _webState.update { it.copy(isLoading = false, error = err.localizedMessage ?: "Web request failed") }
                }
            )
        }
    }

    fun refineFromBrowserContent(url: String, title: String, visibleText: String) {
        viewModelScope.launch {
            _webState.update { it.copy(isLoading = true, error = null) }
            orchestrator.refineFromBrowserSnapshot(
                userId = currentUserId,
                url = url,
                title = title,
                domText = visibleText
            ).fold(
                onSuccess = { report ->
                    _webState.update {
                        it.copy(
                            isLoading = false,
                            lastResult = report.researchResult,
                            lastRefinement = report,
                            error = null
                        )
                    }
                    refreshLearnedAssociations()
                    _modelMetrics.value = report.metricsAfter ?: orchestrator.neuralEngine.getMetrics()
                    _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                    _statusBanner.value = "Browser page ingested (+${report.triplesLearned} KG triples, Hebbian=${report.hebbianStepsAfter})"
                    refreshTelemetry()
                },
                onFailure = { err ->
                    _webState.update { it.copy(isLoading = false, error = err.localizedMessage ?: "Browser DOM parse failed") }
                }
            )
        }
    }

    fun indexStorageDocument(uri: Uri) {
        viewModelScope.launch {
            if (!settings.value.allowStorageIndexing) {
                _storageState.update { it.copy(error = "Storage indexing disabled in Admin Ops Security Policy.") }
                return@launch
            }
            _storageState.update { it.copy(isLoading = true, error = null) }
            orchestrator.storageIndexer.indexSingleDocument(uri).fold(
                onSuccess = { file ->
                    val learned = orchestrator.ingestIndexedFile(currentUserId, file)
                    _storageState.update {
                        it.copy(isLoading = false, indexedFiles = (listOf(file) + it.indexedFiles).distinctBy { f -> f.uriString })
                    }
                    refreshLearnedAssociations()
                    _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                    _statusBanner.value = "Indexed ${file.displayName} (+$learned KG triples)"
                },
                onFailure = { err ->
                    _storageState.update { it.copy(isLoading = false, error = err.localizedMessage) }
                }
            )
        }
    }

    fun indexStorageFolder(treeUri: Uri) {
        viewModelScope.launch {
            if (!settings.value.allowStorageIndexing) {
                _storageState.update { it.copy(error = "Storage indexing disabled in Admin Ops Security Policy.") }
                return@launch
            }
            _storageState.update { it.copy(isLoading = true, error = null) }
            orchestrator.storageIndexer.indexDirectoryTree(treeUri).fold(
                onSuccess = { files ->
                    var totalTriples = 0
                    files.forEach { file -> totalTriples += orchestrator.ingestIndexedFile(currentUserId, file) }
                    _storageState.update {
                        it.copy(isLoading = false, indexedFiles = (files + it.indexedFiles).distinctBy { f -> f.uriString })
                    }
                    refreshLearnedAssociations()
                    _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                    _statusBanner.value = "Indexed ${files.size} files from folder (+$totalTriples triples)"
                },
                onFailure = { err ->
                    _storageState.update { it.copy(isLoading = false, error = err.localizedMessage) }
                }
            )
        }
    }

    fun updateEvolutionStatus(evolutionId: String, newStatus: String) {
        viewModelScope.launch {
            db.skillDao().updateEvolutionStatus(evolutionId, newStatus, synced = false)
            runCatching {
                cloud.updateEvolutionStatus(evolutionId, newStatus)
                db.skillDao().updateEvolutionStatus(evolutionId, newStatus, synced = true)
            }
            if (newStatus == "applied") {
                val mems = db.memoryDao().getMemoriesSnapshot(currentUserId)
                orchestrator.neuralEngine.runReplayEpoch(mems)
                _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
            }
            orchestrator.recordAudit(currentUserId, "EVOLUTION_${newStatus.uppercase(Locale.US)}", "LOCAL", "Evolution $evolutionId marked $newStatus", "SUCCESS", 10L)
            _statusBanner.value = "Skill evolution $newStatus"
        }
    }

    fun markLearningNoticesRead() {
        viewModelScope.launch {
            db.opsDao().markAllNoticesRead(currentUserId)
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            db.memoryDao().deleteMemoryById(memoryId)
            if (!settings.value.localOnlyMode) {
                runCatching { cloud.deleteMemory(memoryId) }
            }
            orchestrator.recordAudit(currentUserId, "MEMORY_DELETE", "LOCAL", "Deleted memory $memoryId", "SUCCESS", 4L)
        }
    }

    fun toggleCapability(
        allowWeb: Boolean? = null,
        allowGithub: Boolean? = null,
        allowStorage: Boolean? = null,
        allowEvolution: Boolean? = null,
        voiceAutoSpeak: Boolean? = null
    ) {
        viewModelScope.launch {
            prefs.setCapabilityToggle(allowWeb, allowGithub, allowStorage, allowEvolution, voiceAutoSpeak)
            orchestrator.recordAudit(currentUserId, "SECURITY_POLICY_UPDATE", "SECURITY", "Updated runtime capability gates", "SUCCESS", 3L)
        }
    }

    fun resolveIncident(incidentId: String, nextStatus: String) {
        viewModelScope.launch {
            db.opsDao().updateIncidentStatus(incidentId, nextStatus, synced = false)
            if (!settings.value.localOnlyMode) {
                runCatching {
                    cloud.updateIncidentStatus(incidentId, nextStatus)
                    db.opsDao().updateIncidentStatus(incidentId, nextStatus, synced = true)
                }
            }
            orchestrator.recordAudit(currentUserId, "INCIDENT_${nextStatus.uppercase(Locale.US)}", "OPS", "Incident $incidentId -> $nextStatus", "SUCCESS", 5L)
        }
    }

    fun syncDataWithConflictResolution(
        strategy: ConflictResolutionStrategy = ConflictResolutionStrategy.FEDERATED_AVG
    ) {
        if (isSyncing.value) return
        if (settings.value.localOnlyMode) {
            _statusBanner.value = "Local-Only Privacy Mode is active: Cloud sync is disabled."
            return
        }
        viewModelScope.launch {
            val t0 = System.currentTimeMillis()
            val summary = orchestrator.flushPendingSyncDetailed(currentUserId, strategy)
            _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
            _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
            refreshLearnedAssociations()
            refreshTelemetry()
            val dur = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            val matrixSummary = summary.matrixDecisions.joinToString(", ") {
                "${it.matrixId}=${it.outcome.name}"
            }.ifBlank { "no-matrix-changes" }
            orchestrator.recordAudit(
                userId = currentUserId,
                action = "DATA_SYNC_${strategy.name}",
                pipeline = "OPS",
                detail = "Synced ${summary.totalSyncedCount} items (hebbian=${summary.hebbianNodesPushed + summary.hebbianNodesPulled + summary.hebbianNodesMerged}; $matrixSummary)",
                status = if (summary.errors.isEmpty()) "SUCCESS" else "WARNING",
                latencyMs = dur
            )
            _statusBanner.value = if (summary.errors.isEmpty()) {
                "DataSync (${strategy.name}): ${summary.totalSyncedCount} items reconciled across Room & Firestore."
            } else {
                "DataSync finished with ${summary.errors.size} warning(s): ${summary.errors.first()}"
            }
        }
    }

    fun runRecoveryTool(tool: RecoveryAction) {
        viewModelScope.launch {
            when (tool) {
                RecoveryAction.FLUSH_SYNC -> {
                    if (settings.value.localOnlyMode) {
                        _statusBanner.value = "Recovery: Cloud sync skipped (Local-Only Privacy Mode active)."
                        return@launch
                    }
                    val t0 = System.currentTimeMillis()
                    val summary = orchestrator.flushPendingSyncDetailed(currentUserId)
                    _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                    _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                    refreshTelemetry()
                    _statusBanner.value = "Recovery: Reconciled ${summary.totalSyncedCount} items via ${summary.strategy.name}."
                    orchestrator.recordAudit(
                        userId = currentUserId,
                        action = "RECOVERY_FLUSH_SYNC",
                        pipeline = "OPS",
                        detail = "Synced ${summary.totalSyncedCount} records (err=${summary.errors.size})",
                        status = if (summary.errors.isEmpty()) "SUCCESS" else "WARNING",
                        latencyMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    )
                }
                RecoveryAction.REPLAY_TRAIN -> {
                    val rep = orchestrator.neuralEngine.runReplayEpoch(db.memoryDao().getMemoriesSnapshot(currentUserId))
                    _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                    _statusBanner.value = "Replay Epoch #${rep.epochsTotal}: loss ${"%.4f".format(Locale.US, rep.avgLossAfter)}"
                    orchestrator.recordAudit(currentUserId, "RECOVERY_REPLAY_TRAIN", "LOCAL", "Trained ${rep.samplesTrained} samples", "SUCCESS", rep.durationMs)
                }
                RecoveryAction.RESET_MODEL_WEIGHTS -> {
                    _modelMetrics.value = orchestrator.neuralEngine.resetWeightsToBaseline()
                    refreshLearnedAssociations()
                    _statusBanner.value = "Reset Sarah-Neural weights to clean calibrated baseline."
                    orchestrator.recordAudit(currentUserId, "RECOVERY_RESET_WEIGHTS", "OPS", "Reset local weights in filesDir/sarah_model", "WARNING", 48L)
                }
                RecoveryAction.WIPE_GITHUB_TOKEN -> {
                    prefs.clearGithubPat()
                    _githubState.value = GitHubBrowserState()
                    _statusBanner.value = "Wiped encrypted GitHub PAT from device vault."
                    orchestrator.recordAudit(currentUserId, "RECOVERY_WIPE_PAT", "SECURITY", "Cleared Keystore-encrypted GitHub token", "WARNING", 4L)
                }
                RecoveryAction.DIAGNOSTIC_TEST_ALERT -> {
                    orchestrator.recordIncident(
                        userId = currentUserId,
                        severity = "WARN",
                        component = "OpsWatchdog",
                        message = "Manual telemetry drill triggered — verify recovery pipeline & audit log.",
                        recoveryAction = "FLUSH_SYNC"
                    )
                    _statusBanner.value = "Diagnostic alert injected into Incident Queue."
                }
                RecoveryAction.PRUNE_WEIGHTS -> {
                    val rep = WeightPruningService.executePruningPass(
                        context = orchestrator.appContext,
                        userId = currentUserId,
                        db = db,
                        installer = orchestrator.installer,
                        neuralRepository = orchestrator.neuralRepository,
                        prefs = prefs,
                        neuralEngine = orchestrator.neuralEngine
                    )
                    _modelMetrics.value = orchestrator.neuralEngine.getMetrics()
                    _architectureSnapshot.value = orchestrator.neuralEngine.getArchitectureSnapshot()
                    refreshTelemetry()
                    _statusBanner.value = "WeightPruningService pruned ${rep.nodesPruned} near-zero nodes (-${rep.reclaimedBytes} B)."
                }
            }
        }
    }

    private val fileStudio = com.example.integrations.SarahFileStudio(orchestrator.appContext)
    private val _workspaceFiles = MutableStateFlow<List<com.example.integrations.SarahFileArtifact>>(emptyList())
    val workspaceFiles: StateFlow<List<com.example.integrations.SarahFileArtifact>> = _workspaceFiles.asStateFlow()

    val predictiveSuggestions: StateFlow<List<com.example.ai.v2.PredictiveActionSuggestion>> = combine(
        _messages,
        memories,
        _knowledgeTriples,
        _workspaceFiles,
        combine(sceneDirectorState, thermalState, networkGateState, liveVisionState) { st, th, ng, vis ->
            listOf(st, th, ng, vis)
        }
    ) { msgs, mems, triples, files, sysTuple ->
        val st = sysTuple[0] as com.example.ai.v2.SceneDirectorState
        val th = sysTuple[1] as com.example.ai.v2.ThermalGovernanceState
        val ng = sysTuple[2] as com.example.ai.v2.NetworkGateSnapshot
        val vis = sysTuple[3] as LiveVisionState
        com.example.ai.v2.PredictiveHorizonEngine.computeSuggestions(
            messages = msgs,
            memories = mems,
            triples = triples,
            workspaceFiles = files,
            activeScene = st.current.scene,
            thermalState = th,
            networkGate = ng,
            liveVisionState = vis
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun refreshWorkspaceFiles() {
        _workspaceFiles.value = fileStudio.listWorkspaceFiles()
    }

    fun readPickedFile(uri: Uri, onCompleteReply: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            _isGenerating.value = true
            fileStudio.readFromUri(uri).fold(
                onSuccess = { summary ->
                    refreshWorkspaceFiles()
                    if (!summary.fullText.isNullOrBlank()) {
                        runCatching {
                            orchestrator.neuralEngine.learnFromText(summary.fullText.take(2500), source = "file_studio")
                        }
                    }
                    val reply = summary.summaryNarrative
                    recordConversationalExchange(
                        userPrompt = "Read ${summary.artifact.fileName}",
                        sarahReply = reply,
                        traces = listOf("File Studio", summary.artifact.formatBadge),
                        fileArtifact = summary.artifact
                    )
                    _statusBanner.value = "Loaded ${summary.artifact.fileName}"
                    onCompleteReply?.invoke(reply)
                },
                onFailure = { err ->
                    val reply = "I couldn't read that file: ${err.localizedMessage ?: "unreadable stream"}."
                    recordConversationalExchange("Open file", reply, listOf("File Studio"))
                    onCompleteReply?.invoke(reply)
                }
            )
            _isGenerating.value = false
        }
    }

    fun generateWorkspaceFile(
        userPrompt: String,
        fileName: String,
        formatExt: String,
        onCompleteReply: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _isGenerating.value = true
            val content = buildGeneratedFileBody(userPrompt, fileName, formatExt)
            fileStudio.generateFile(fileName, content, formatExt).fold(
                onSuccess = { artifact ->
                    refreshWorkspaceFiles()
                    val reply = "Generated **${artifact.fileName}** (${artifact.formatBadge}, ${com.example.integrations.SarahFileStudio.formatBytes(artifact.sizeBytes)}). Tap below to share, copy, save, or ask me to modify it."
                    recordConversationalExchange(
                        userPrompt = userPrompt,
                        sarahReply = reply,
                        traces = listOf("File Studio", "Generated ${artifact.formatBadge}"),
                        fileArtifact = artifact
                    )
                    onCompleteReply?.invoke(reply)
                },
                onFailure = { err ->
                    val reply = "File generation failed: ${err.localizedMessage ?: "unknown error"}."
                    recordConversationalExchange(userPrompt, reply, listOf("File Studio"))
                    onCompleteReply?.invoke(reply)
                }
            )
            _isGenerating.value = false
        }
    }

    fun modifyWorkspaceFile(
        userPrompt: String,
        fileNameHint: String?,
        instruction: String,
        appendMode: Boolean,
        onCompleteReply: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _isGenerating.value = true
            val mode = if (appendMode) com.example.integrations.FileModifyMode.APPEND else com.example.integrations.FileModifyMode.APPEND
            fileStudio.modifyFile(
                fileNameHint = fileNameHint,
                mode = mode,
                newContent = instruction
            ).fold(
                onSuccess = { artifact ->
                    refreshWorkspaceFiles()
                    val reply = "Updated **${artifact.fileName}** (${com.example.integrations.SarahFileStudio.formatBytes(artifact.sizeBytes)}). Ready to copy, save, or share."
                    recordConversationalExchange(
                        userPrompt = userPrompt,
                        sarahReply = reply,
                        traces = listOf("File Studio", "Modified"),
                        fileArtifact = artifact
                    )
                    onCompleteReply?.invoke(reply)
                },
                onFailure = { err ->
                    val reply = err.localizedMessage ?: "Couldn't modify that file."
                    recordConversationalExchange(userPrompt, reply, listOf("File Studio"))
                    onCompleteReply?.invoke(reply)
                }
            )
            _isGenerating.value = false
        }
    }

    fun copyWorkspaceFile(
        userPrompt: String,
        sourceHint: String?,
        targetName: String?,
        onCompleteReply: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            fileStudio.copyFile(sourceHint, targetName).fold(
                onSuccess = { copy ->
                    refreshWorkspaceFiles()
                    val reply = "Copied to **${copy.fileName}** (${com.example.integrations.SarahFileStudio.formatBytes(copy.sizeBytes)})."
                    recordConversationalExchange(
                        userPrompt = userPrompt,
                        sarahReply = reply,
                        traces = listOf("File Studio", "Copied"),
                        fileArtifact = copy
                    )
                    onCompleteReply?.invoke(reply)
                },
                onFailure = { err ->
                    val reply = err.localizedMessage ?: "No file available to copy yet."
                    recordConversationalExchange(userPrompt, reply, listOf("File Studio"))
                    onCompleteReply?.invoke(reply)
                }
            )
        }
    }

    fun findFileForShare(fileNameHint: String?): com.example.integrations.SarahFileArtifact? {
        return fileStudio.findWorkspaceFile(fileNameHint)
    }

    fun buildFileShareIntent(artifact: com.example.integrations.SarahFileArtifact): Result<android.content.Intent> {
        return fileStudio.buildShareIntent(artifact)
    }

    fun copyFileToClipboard(artifact: com.example.integrations.SarahFileArtifact) {
        fileStudio.copyContentToClipboard(artifact)
        _statusBanner.value = "Copied ${artifact.fileName} to clipboard"
    }

    fun exportFileArtifactToSaf(artifact: com.example.integrations.SarahFileArtifact, targetUri: Uri) {
        viewModelScope.launch {
            fileStudio.exportToSafUri(artifact, targetUri).fold(
                onSuccess = { bytes ->
                    _statusBanner.value = "Saved ${artifact.fileName} (${com.example.integrations.SarahFileStudio.formatBytes(bytes)})"
                },
                onFailure = { err ->
                    _statusBanner.value = "Save failed: ${err.localizedMessage}"
                }
            )
        }
    }

    fun readDocumentPreviewContent(artifact: com.example.integrations.SarahFileArtifact): String {
        return fileStudio.readFullDocumentPreview(artifact)
    }

    fun createSandboxDocument(
        fileName: String,
        content: String,
        formatExt: String,
        onCreated: ((com.example.integrations.SarahFileArtifact) -> Unit)? = null
    ) {
        viewModelScope.launch {
            fileStudio.generateFile(fileName, content, formatExt).fold(
                onSuccess = { artifact ->
                    refreshWorkspaceFiles()
                    _statusBanner.value = "Created ${artifact.fileName} (${com.example.integrations.SarahFileStudio.formatBytes(artifact.sizeBytes)})"
                    onCreated?.invoke(artifact)
                },
                onFailure = { err ->
                    _statusBanner.value = "Create failed: ${err.localizedMessage}"
                }
            )
        }
    }

    fun saveEditedSandboxDocument(
        artifact: com.example.integrations.SarahFileArtifact,
        updatedContent: String,
        onSaved: ((com.example.integrations.SarahFileArtifact) -> Unit)? = null
    ) {
        viewModelScope.launch {
            fileStudio.modifyFile(
                fileNameHint = artifact.fileName,
                mode = com.example.integrations.FileModifyMode.REPLACE_ALL,
                newContent = updatedContent
            ).fold(
                onSuccess = { updated ->
                    refreshWorkspaceFiles()
                    _statusBanner.value = "Saved ${updated.fileName}"
                    onSaved?.invoke(updated)
                },
                onFailure = { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to save ${artifact.fileName}"
                }
            )
        }
    }

    fun duplicateSandboxDocument(
        artifact: com.example.integrations.SarahFileArtifact,
        onCopied: ((com.example.integrations.SarahFileArtifact) -> Unit)? = null
    ) {
        viewModelScope.launch {
            fileStudio.copyFile(artifact.fileName, null).fold(
                onSuccess = { copy ->
                    refreshWorkspaceFiles()
                    _statusBanner.value = "Duplicated as ${copy.fileName}"
                    onCopied?.invoke(copy)
                },
                onFailure = { err ->
                    _statusBanner.value = err.localizedMessage ?: "Duplicate failed"
                }
            )
        }
    }

    fun renameSandboxDocument(
        artifact: com.example.integrations.SarahFileArtifact,
        newName: String,
        onRenamed: ((com.example.integrations.SarahFileArtifact) -> Unit)? = null
    ) {
        viewModelScope.launch {
            fileStudio.renameFile(artifact, newName).fold(
                onSuccess = { renamed ->
                    refreshWorkspaceFiles()
                    _statusBanner.value = "Renamed to ${renamed.fileName}"
                    onRenamed?.invoke(renamed)
                },
                onFailure = { err ->
                    _statusBanner.value = err.localizedMessage ?: "Rename failed"
                }
            )
        }
    }

    fun deleteSandboxDocument(
        artifact: com.example.integrations.SarahFileArtifact,
        onDeleted: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            fileStudio.deleteFile(artifact).fold(
                onSuccess = {
                    refreshWorkspaceFiles()
                    _statusBanner.value = "Deleted ${artifact.fileName}"
                    onDeleted?.invoke()
                },
                onFailure = { err ->
                    _statusBanner.value = err.localizedMessage ?: "Delete failed"
                }
            )
        }
    }

    fun listWorkspaceFilesInChat(userPrompt: String, onCompleteReply: ((String) -> Unit)? = null) {
        val files = fileStudio.listWorkspaceFiles()
        _workspaceFiles.value = files
        val reply = if (files.isEmpty()) {
            "Your File Studio is empty right now. Tap the file icon or ask me to generate a PDF, JSON, CSV, Markdown, image, or ZIP file."
        } else {
            val listing = files.take(12).joinToString("\n") {
                "• **${it.fileName}** (${it.formatBadge}, ${com.example.integrations.SarahFileStudio.formatBytes(it.sizeBytes)})"
            }
            "Here are your ${files.size} managed file(s):\n$listing"
        }
        recordConversationalExchange(
            userPrompt = userPrompt,
            sarahReply = reply,
            traces = listOf("File Studio"),
            fileArtifact = files.firstOrNull()
        )
        onCompleteReply?.invoke(reply)
    }

    private fun buildGeneratedFileBody(prompt: String, fileName: String, ext: String): String {
        val cleanTopic = prompt
            .replace(Regex("""^(?:please\s+)?(?:generate|create|make|write|build)\s+(?:a|an|me\s+a)?\s*""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { fileName.substringBeforeLast('.') }
        val timestamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(java.util.Date())
        return when (ext.lowercase(Locale.US)) {
            "json" -> """
                |{
                |  "title": "${cleanTopic.replace("\"", "'")}",
                |  "generatedBy": "Sarah AI",
                |  "createdAt": "$timestamp",
                |  "status": "ready"
                |}
            """.trimMargin()
            "csv" -> "item,category,status,updated_at\n\"${cleanTopic.replace("\"", "'")}\",sarah_studio,ready,$timestamp\n"
            "html" -> """
                |<!DOCTYPE html>
                |<html lang="en">
                |<head><meta charset="UTF-8"><title>${cleanTopic}</title></head>
                |<body style="font-family:sans-serif;background:#110E0D;color:#FAF5F0;padding:32px;">
                |  <h1>${cleanTopic}</h1>
                |  <p>Generated by Sarah AI on $timestamp.</p>
                |</body>
                |</html>
            """.trimMargin()
            "md" -> "# $cleanTopic\n\n_Generated by Sarah AI • ${timestamp}_\n\n- Ready to edit, copy, export, or share.\n"
            "kt" -> "// Generated by Sarah AI ($timestamp)\n// Topic: $cleanTopic\n\nfun main() {\n    println(\"$cleanTopic\")\n}\n"
            "py" -> "# Generated by Sarah AI ($timestamp)\n# Topic: $cleanTopic\n\ndef main():\n    print(\"$cleanTopic\")\n\nif __name__ == \"__main__\":\n    main()\n"
            else -> "$cleanTopic\n\nGenerated by Sarah AI • $timestamp\n"
        }
    }

    fun recordConversationalExchange(
        userPrompt: String,
        sarahReply: String,
        traces: List<String> = emptyList(),
        fileArtifact: com.example.integrations.SarahFileArtifact? = null
    ) {
        val userMsg = SarahChatMessage(
            isUser = true,
            text = userPrompt
        )
        val replyMsg = SarahChatMessage(
            isUser = false,
            text = sarahReply,
            expert = com.example.ai.CognitiveExpert.SYSTEM_TERMINAL,
            confidence = 0.99f,
            toolTraces = traces,
            latencyMs = 4L,
            fileArtifact = fileArtifact
        )
        _messages.value = _messages.value + userMsg + replyMsg
    }

    enum class RecoveryAction {
        FLUSH_SYNC,
        REPLAY_TRAIN,
        RESET_MODEL_WEIGHTS,
        WIPE_GITHUB_TOKEN,
        DIAGNOSTIC_TEST_ALERT,
        PRUNE_WEIGHTS
    }

    fun selectControllerProfile(profileId: String) {
        viewModelScope.launch {
            orchestrator.controllerSyncManager.activateProfile(currentUserId, profileId)
            prefs.setControllerConfig(activeProfileId = profileId)
            val chosen = controllerProfiles.value.firstOrNull { it.id == profileId }
            if (chosen != null) {
                orchestrator.controllerHub.updateProfile(chosen.copy(isActive = true))
                orchestrator.controllerHub.hapticsEngine.trigger(
                    chosen.hapticPreset,
                    com.example.controller.ControllerHapticEvent.PROFILE_SWITCH
                )
                _statusBanner.value = "Switched DS4 profile to ${chosen.name}"
            }
        }
    }

    fun createControllerProfile(
        name: String,
        category: com.example.controller.ControllerProfileCategory
    ) {
        viewModelScope.launch {
            val base = activeControllerProfile.value
            val created = base.copy(
                id = "ds4_${System.currentTimeMillis()}",
                userId = currentUserId,
                name = name.trim().ifBlank { "Custom DS4" }.take(60),
                category = category,
                buttonMappings = com.example.controller.ControllerProfile.defaultMappingsFor(category),
                isActive = true,
                updatedAtMs = System.currentTimeMillis(),
                syncedToCloud = false
            )
            val saved = orchestrator.controllerSyncManager.saveProfile(created, markActive = true)
            prefs.setControllerConfig(activeProfileId = saved.id)
            orchestrator.controllerHub.updateProfile(saved)
            _statusBanner.value = "Created & activated DS4 profile '${saved.name}'"
        }
    }

    fun deleteControllerProfile(profileId: String) {
        viewModelScope.launch {
            val offline = settings.value.ds4OfflineMode || settings.value.localOnlyMode
            orchestrator.controllerSyncManager.deleteProfile(
                userId = currentUserId,
                profileId = profileId,
                offlineMode = offline,
                isOnline = orchestrator.isNetworkOnline()
            )
            controllerProfiles.value.firstOrNull { it.id != profileId }?.let { fallback ->
                orchestrator.controllerHub.updateProfile(fallback)
            }
            _statusBanner.value = "Removed custom controller profile"
        }
    }

    fun updateControllerSensitivity(
        cursorSensitivity: Float,
        touchpadSensitivity: Float,
        deadzone: Float,
        predictionHorizonMs: Float
    ) {
        val current = activeControllerProfile.value
        val updated = current.copy(
            cursorSensitivity = cursorSensitivity.coerceIn(0.4f, 3.0f),
            touchpadSensitivity = touchpadSensitivity.coerceIn(0.4f, 3.0f),
            deadzone = deadzone.coerceIn(0.02f, 0.28f),
            predictionHorizonMs = predictionHorizonMs.coerceIn(0f, 28f),
            updatedAtMs = System.currentTimeMillis(),
            syncedToCloud = false
        )
        orchestrator.controllerHub.updateProfile(updated)
        viewModelScope.launch {
            orchestrator.controllerSyncManager.saveProfile(updated, markActive = true)
        }
    }

    fun selectControllerHapticPreset(preset: com.example.controller.HapticProfilePreset) {
        val updated = activeControllerProfile.value.copy(
            hapticPreset = preset,
            updatedAtMs = System.currentTimeMillis(),
            syncedToCloud = false
        )
        orchestrator.controllerHub.updateProfile(updated)
        orchestrator.controllerHub.hapticsEngine.trigger(
            preset,
            com.example.controller.ControllerHapticEvent.CURSOR_CLICK
        )
        viewModelScope.launch {
            orchestrator.controllerSyncManager.saveProfile(updated, markActive = true)
        }
    }

    fun remapControllerButton(
        button: com.example.controller.DualShock4Button,
        action: com.example.controller.ControllerMappedAction
    ) {
        val current = activeControllerProfile.value
        val nextMappings = current.buttonMappings.toMutableMap().apply {
            this[button] = action
        }
        val updated = current.copy(
            buttonMappings = nextMappings,
            updatedAtMs = System.currentTimeMillis(),
            syncedToCloud = false
        )
        orchestrator.controllerHub.updateProfile(updated)
        viewModelScope.launch {
            orchestrator.controllerSyncManager.saveProfile(updated, markActive = true)
            _statusBanner.value = "Mapped ${button.displayName} → ${action.displayName}"
        }
    }

    fun testControllerButton(button: com.example.controller.DualShock4Button) {
        orchestrator.controllerHub.simulateButtonPress(button)
    }

    fun sendControllerTouchpadDelta(dx: Float, dy: Float) {
        orchestrator.controllerHub.simulateTouchpadDelta(dx, dy)
    }

    fun toggleControllerOverlay(visible: Boolean) {
        orchestrator.controllerHub.setOverlayVisible(visible)
        viewModelScope.launch { prefs.setControllerConfig(overlayEnabled = visible) }
    }

    fun toggleControllerCursor(enabled: Boolean) {
        orchestrator.controllerHub.setCursorEnabled(enabled)
    }

    fun toggleControllerOfflineMode(offline: Boolean) {
        orchestrator.controllerHub.setOfflineMode(offline)
        viewModelScope.launch {
            prefs.setControllerConfig(offlineMode = offline)
            _statusBanner.value = if (offline) {
                "DS4 Offline Travel Mode ON — profiles stay purely in Room"
            } else {
                "DS4 Cloud Sync ready"
            }
        }
    }

    fun syncControllerProfilesCloud() {
        viewModelScope.launch {
            val offline = settings.value.ds4OfflineMode || settings.value.localOnlyMode
            orchestrator.controllerHub.setCloudSyncStatus(true, "Syncing profiles…")
            orchestrator.controllerSyncManager.syncWithCloud(
                userId = currentUserId,
                offlineMode = offline,
                isOnline = orchestrator.isNetworkOnline()
            ).fold(
                onSuccess = { res ->
                    orchestrator.controllerHub.setCloudSyncStatus(false, res.message)
                    _statusBanner.value = res.message
                },
                onFailure = { err ->
                    val msg = "Sync note: ${err.localizedMessage ?: "Saved offline"}"
                    orchestrator.controllerHub.setCloudSyncStatus(false, msg)
                    _statusBanner.value = msg
                }
            )
        }
    }

    fun autoTuneControllerForDevice() {
        val tuned = orchestrator.controllerHub.autoTuneForCurrentDevice()
        viewModelScope.launch {
            orchestrator.controllerSyncManager.saveProfile(tuned, markActive = true)
            val specs = controllerState.value.deviceSpecs
            _statusBanner.value = "Sarah optimized for ${specs.deviceTierLabel}: ${tuned.pollingCapHz}Hz • ${tuned.predictionHorizonMs.toInt()}ms prediction"
        }
    }

    fun refreshControllerHardware() {
        orchestrator.controllerHub.refreshHardwareSpecs()
        orchestrator.controllerHub.refreshHardwareStatus()
    }

    fun saveCommandShortcut(shortcut: com.example.shortcuts.CommandShortcut) {
        viewModelScope.launch {
            val saved = orchestrator.shortcutSyncManager.saveShortcut(
                shortcut.copy(userId = shortcut.userId.ifBlank { currentUserId })
            )
            _statusBanner.value = "Saved shortcut '${saved.name}' (\"${saved.triggerPhrase}\")"
        }
    }

    fun toggleCommandShortcutEnabled(shortcutId: String, enabled: Boolean) {
        viewModelScope.launch {
            orchestrator.shortcutSyncManager.setEnabled(currentUserId, shortcutId, enabled)
            _statusBanner.value = if (enabled) "Shortcut enabled" else "Shortcut paused"
        }
    }

    fun duplicateCommandShortcut(shortcut: com.example.shortcuts.CommandShortcut) {
        viewModelScope.launch {
            val copy = shortcut.copy(
                id = "sc_${java.util.UUID.randomUUID().toString().take(12)}",
                userId = currentUserId,
                name = "${shortcut.name} (Copy)".take(80),
                triggerPhrase = "${shortcut.triggerPhrase} 2".take(120),
                runCount = 0L,
                lastRunAtMs = 0L,
                syncedToCloud = false,
                updatedAtMs = System.currentTimeMillis()
            )
            val saved = orchestrator.shortcutSyncManager.saveShortcut(copy)
            _statusBanner.value = "Duplicated '${saved.name}'"
        }
    }

    fun addStarterShortcutTemplate(template: com.example.shortcuts.CommandShortcut) {
        viewModelScope.launch {
            val existing = commandShortcuts.value
            val duplicate = existing.any { it.id == template.id }
            val next = if (duplicate) {
                template.copy(
                    id = "sc_${java.util.UUID.randomUUID().toString().take(12)}",
                    userId = currentUserId,
                    name = "${template.name} #${existing.size + 1}".take(80),
                    triggerPhrase = "${template.triggerPhrase} ${existing.size + 1}".take(120),
                    runCount = 0L,
                    lastRunAtMs = 0L,
                    syncedToCloud = false,
                    updatedAtMs = System.currentTimeMillis()
                )
            } else {
                template.copy(
                    userId = currentUserId,
                    syncedToCloud = false,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            val saved = orchestrator.shortcutSyncManager.saveShortcut(next)
            _statusBanner.value = "Added starter shortcut '${saved.name}'"
        }
    }

    fun deleteCommandShortcut(shortcutId: String) {
        viewModelScope.launch {
            orchestrator.shortcutSyncManager.deleteShortcut(
                userId = currentUserId,
                shortcutId = shortcutId,
                offlineMode = settings.value.localOnlyMode,
                isOnline = orchestrator.isNetworkOnline()
            )
            _statusBanner.value = "Deleted command shortcut"
        }
    }

    fun runCommandShortcutById(shortcutId: String, viaVoice: Boolean = false) {
        viewModelScope.launch {
            val target = commandShortcuts.value.firstOrNull { it.id == shortcutId }
                ?: orchestrator.shortcutEngine.findByQuery(currentUserId, shortcutId)
            if (target == null) {
                _statusBanner.value = "Shortcut not found"
                return@launch
            }
            val res = orchestrator.shortcutEngine.executeShortcut(
                userId = currentUserId,
                shortcut = target,
                env = orchestrator.createShortcutExecutionEnvironment(),
                viaVoice = viaVoice
            )
            _statusBanner.value = res.summaryMessage
            _appsDoctorReport.value = orchestrator.appsCliEngine.inspectDoctor()
        }
    }

    fun runCommandShortcutByUtterance(utterance: String, viaVoice: Boolean = true) {
        viewModelScope.launch {
            val matched = orchestrator.shortcutEngine.findEnabledMatch(currentUserId, utterance)
            if (matched == null) {
                _statusBanner.value = "No enabled shortcut matched \"$utterance\""
                return@launch
            }
            val res = orchestrator.shortcutEngine.executeShortcut(
                userId = currentUserId,
                shortcut = matched,
                env = orchestrator.createShortcutExecutionEnvironment(),
                viaVoice = viaVoice
            )
            _statusBanner.value = res.summaryMessage
        }
    }

    fun approvePausedCommandShortcut() {
        viewModelScope.launch {
            val res = orchestrator.shortcutEngine.approveAndResumePending(
                userId = currentUserId,
                env = orchestrator.createShortcutExecutionEnvironment()
            )
            if (res != null) {
                _statusBanner.value = res.summaryMessage
            }
        }
    }

    fun cancelPausedCommandShortcut() {
        viewModelScope.launch {
            val res = orchestrator.shortcutEngine.cancelPendingShortcut(
                userId = currentUserId,
                env = orchestrator.createShortcutExecutionEnvironment()
            )
            if (res != null) {
                _statusBanner.value = res.summaryMessage
            }
        }
    }

    fun dismissShortcutExecutionMonitor() {
        orchestrator.shortcutEngine.clearExecutionState()
    }

    fun syncCommandShortcutsCloud() {
        viewModelScope.launch {
            orchestrator.shortcutSyncManager.syncWithCloud(
                userId = currentUserId,
                offlineMode = settings.value.localOnlyMode,
                isOnline = orchestrator.isNetworkOnline()
            ).fold(
                onSuccess = { res -> _statusBanner.value = res.message },
                onFailure = { err -> _statusBanner.value = "Sync note: ${err.localizedMessage ?: "Saved offline"}" }
            )
        }
    }

    fun toggleHeadTracking(enabled: Boolean) {
        if (enabled) {
            orchestrator.controllerHub.refreshHardwareSpecs()
        }
        orchestrator.headGazeController.setEnabled(enabled)
        _statusBanner.value = if (enabled) {
            "Head & Gaze Navigation ON — move your head to steer cursor"
        } else {
            "Head & Gaze Navigation OFF"
        }
    }

    fun startHeadTrackingCalibration() {
        orchestrator.controllerHub.refreshHardwareSpecs()
        orchestrator.headGazeController.startCalibration(enableAfterCalibration = true)
        _statusBanner.value = "Look at the center reticle to calibrate neutral head pose…"
    }

    fun resetHeadTrackingCalibration() {
        orchestrator.headGazeController.resetCalibration()
        _statusBanner.value = "Head & Gaze center calibration reset to 0°"
    }

    fun resumeHeadTracking() {
        orchestrator.headGazeController.resumeFromPause()
        _statusBanner.value = "Head & Gaze Navigation resumed"
    }

    fun updateHeadTrackingConfig(config: com.example.headtracking.HeadTrackingConfig) {
        orchestrator.headGazeController.applyConfig(config, notifyPersistence = true)
    }

    fun refreshHeadTrackingReadiness(cameraGranted: Boolean, accessibilityActive: Boolean) {
        orchestrator.headGazeController.updateEnvironmentReadiness(
            cameraPermissionGranted = cameraGranted,
            accessibilityServiceEnabled = accessibilityActive
        )
        orchestrator.controllerHub.setAccessibilityEnabled(accessibilityActive)
    }

    override fun onCleared() {
        orchestrator.batteryUsageService.stopMonitoring()
        orchestrator.sensorAffectPredictor.stopMonitoring()
        orchestrator.controllerHub.stopMonitoring()
        cameraVisionPipeline.setHeadPoseObserver(active = false, observer = null)
        orchestrator.facePoseEstimator.close()
        cameraVisionPipeline.shutdown()
        voiceInteractionPipeline.shutdown()
        acousticBargeInMonitor.stopMonitoring()
        voiceCommandModule.release()
        super.onCleared()
    }

    private companion object {
        const val TAG = "SarahVM"
    }
}
