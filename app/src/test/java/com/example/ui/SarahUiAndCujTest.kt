package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.ai.BatteryPowerSnapshot
import com.example.ai.CognitiveExpert
import com.example.ai.InferenceLatencySample
import com.example.ai.InferenceLatencySnapshot
import com.example.ai.InferenceResult
import com.example.ai.KnowledgeTriple
import com.example.ai.LatencyHealthStatus
import com.example.ai.LiveVisionFrameResult
import com.example.ai.LiveVisionState
import com.example.ai.MLPTrainingLoop
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.NeuralAnomalyKind
import com.example.ai.NeuralArchitectureSnapshot
import com.example.ai.NeuralSnapshotSummary
import com.example.ai.NeuralToastAlert
import com.example.ai.NeuralWorkloadCategory
import com.example.ai.PowerOptimizationProfile
import com.example.ai.RemediationStatus
import com.example.ai.SarahChatMessage
import com.example.ai.SarahHebbianLearner
import com.example.ai.SarahVisionAnalyzer
import com.example.ai.SynapticEventType
import com.example.ai.SynapticFiringEvent
import com.example.ai.VisionAnalysisResult
import com.example.ai.VisualColorCluster
import com.example.ai.VoiceCommandCategory
import com.example.ai.VoiceCommandModuleState
import com.example.ai.VoiceCommandResolution
import com.example.ai.VoiceInteractionState
import com.example.ai.VoicePhase
import com.example.ai.VoiceUtteranceResult
import com.example.ai.WeightPruningService
import com.example.ai.WorkloadPowerStats
import com.example.core.security.SarahCryptoManager
import com.example.core.security.SarahSettingsState
import com.example.data.local.AuditLogEntity
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.IncidentAlertEntity
import com.example.data.local.LearningNoticeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralWeightMatrixEntity
import com.example.data.local.SkillEvolutionEntity
import com.example.data.local.SkillNodeEntity
import com.example.data.local.TerminalHistoryEntity
import com.example.data.sync.ConflictResolutionStrategy
import com.example.data.sync.MatrixResolutionOutcome
import com.example.data.sync.MatrixSyncDecision
import com.example.data.sync.SyncProgressState
import com.example.data.sync.SyncStage
import com.example.data.sync.SyncSummary
import com.example.integrations.CodeSymbolSummary
import com.example.integrations.OnionCrawlReport
import com.example.integrations.OnionExtractedSkill
import com.example.integrations.ParsedWebDocument
import com.example.integrations.RepositoryFileAnalysis
import com.example.integrations.ShadowSarahState
import com.example.integrations.TorProxyStatus
import com.example.integrations.WebRefinementReport
import com.example.integrations.WebResearchResult
import com.example.ui.SarahViewModel.RecoveryAction
import com.example.ui.auth.AuthScreen
import com.example.ui.components.NeuralAlertToastHost
import com.example.ui.screens.AdminOpsScreen
import com.example.ui.screens.MemorySkillsScreen
import com.example.ui.screens.SarahHubScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.SarahTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SarahUiAndCujTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun authScreen_rendersBrandingAndSignInButton() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("com.aistudio.sarahai.kqzxvm")
                    .setProjectId("demo-no-project")
                    .setApiKey("fake-api-key")
                    .build()
            )
        }
        composeRule.setContent {
            SarahTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SARAH AI").assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sarahHubScreen_sendMessage_invokesCallbackWithText() {
        var sentPrompt = ""
        composeRule.setContent {
            SarahTheme {
                SarahHubScreen(
                    messages = listOf(
                        SarahChatMessage(
                            isUser = false,
                            text = "Sarah-Neural v1 online.",
                            expert = CognitiveExpert.EMPATHIC_CHAT
                        )
                    ),
                    isGenerating = false,
                    streamingText = "",
                    activeTraces = emptyList(),
                    modelMetrics = ModelWorkspaceMetrics(
                        installedPath = "/data/user/0/sarah_model",
                        totalBytes = 512_000L,
                        parameterCount = 123_500L,
                        kgTripleCount = 12,
                        ngramStatesCount = 48,
                        epochsTrained = 19L,
                        totalUpdates = 250L,
                        lastTrainingLoss = 0.24f,
                        isHealthy = true,
                        artifacts = emptyList()
                    ),
                    isOnline = true,
                    unreadNoticesCount = 1,
                    settings = SarahSettingsState(),
                    onSendMessage = { text, _, _, _ -> sentPrompt = text },
                    onFeedback = { _, _ -> },
                    onToggleVoiceAutoSpeak = {},
                    onOpenNotices = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_input_field").performTextInput("Compute sqrt(64)")
        composeRule.onNodeWithTag("send_message_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Compute sqrt(64)", sentPrompt)
    }

    @Test
    fun sarahHubScreen_headerMoodPillAndHeroOrb_renderCleanly() {
        composeRule.setContent {
            SarahTheme {
                SarahHubScreen(
                    messages = emptyList(),
                    isGenerating = false,
                    streamingText = "",
                    activeTraces = emptyList(),
                    modelMetrics = ModelWorkspaceMetrics(
                        installedPath = "/data/user/0/sarah_model",
                        totalBytes = 512_000L,
                        parameterCount = 128_200L,
                        kgTripleCount = 14,
                        ngramStatesCount = 48,
                        epochsTrained = 22L,
                        totalUpdates = 310L,
                        lastTrainingLoss = 0.125f,
                        hebbianUpdates = 44L,
                        isHealthy = true,
                        artifacts = emptyList()
                    ),
                    isOnline = true,
                    unreadNoticesCount = 0,
                    settings = SarahSettingsState(),
                    onSendMessage = { _, _, _, _ -> },
                    onFeedback = { _, _ -> },
                    onToggleVoiceAutoSpeak = {},
                    onOpenNotices = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sarah_mood_tonality_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Warm").assertIsDisplayed()
        composeRule.onNodeWithTag("sarah_uhd_living_orb").assertIsDisplayed()
        composeRule.onNodeWithText("Hi, I'm Sarah").assertIsDisplayed()
    }

    @Test
    fun sarahHubScreen_cameraVisionHud_rendersLiveNeuralFrameTelemetry() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.CAMERA)

        val liveState = LiveVisionState(
            isActive = true,
            framesProcessed = 4L,
            hebbianConsolidations = 2L,
            latestResult = LiveVisionFrameResult(
                vision = VisionAnalysisResult(
                    width = 640,
                    height = 480,
                    aspectLabel = "Landscape (640x480)",
                    meanLuminance = 132f,
                    rmsContrast = 54f,
                    edgeDensity = 0.28f,
                    warmthRatio = 0.35f,
                    dominantColors = listOf(
                        VisualColorCluster("Warm Amber", "#E89A3C", 0.55f),
                        VisualColorCluster("Obsidian", "#181C24", 0.45f)
                    ),
                    sceneClassification = "Document, Schematic, or Structured Text Layout",
                    summaryNarrative = "Live telemetry"
                ),
                inference = InferenceResult(
                    expert = CognitiveExpert.VISION_AUDIO,
                    confidence = 0.91f,
                    expertDistribution = mapOf(CognitiveExpert.VISION_AUDIO to 0.91f),
                    embedding384 = FloatArray(384),
                    embedding64Csv = "",
                    matchedGraphFacts = emptyList(),
                    mathResult = null,
                    latencyMs = 9L
                ),
                frameNumber = 4L,
                fps = 2.8f,
                processingLatencyMs = 9L,
                hebbianUpdated = true,
                timestampMs = 1000L,
                visualDescriptorPrompt = "camera vision frame"
            )
        )

        composeRule.setContent {
            SarahTheme {
                SarahHubScreen(
                    messages = emptyList(),
                    isGenerating = false,
                    streamingText = "",
                    activeTraces = emptyList(),
                    modelMetrics = null,
                    isOnline = true,
                    unreadNoticesCount = 0,
                    settings = SarahSettingsState(),
                    liveVisionState = liveState,
                    onSendMessage = { _, _, _, _ -> },
                    onFeedback = { _, _ -> },
                    onToggleVoiceAutoSpeak = {},
                    onOpenNotices = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_vision_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("live_vision_hud").assertIsDisplayed()
        composeRule.onNodeWithText("Document, Schematic, or Structured Text Layout").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE 4F").assertIsDisplayed()
        composeRule.onNodeWithText("Hebbian x2").assertIsDisplayed()
    }

    @Test
    fun cameraVisionOverlay_supportsPauseResumeConsolidateAskSarahAndClose() {
        var closed = false
        var consolidated = false
        var askedSceneResult: LiveVisionFrameResult? = null
        val frameResult = LiveVisionFrameResult(
            vision = VisionAnalysisResult(
                width = 640,
                height = 480,
                aspectLabel = "Landscape (640x480)",
                meanLuminance = 148f,
                rmsContrast = 62f,
                edgeDensity = 0.34f,
                warmthRatio = 0.58f,
                dominantColors = listOf(
                    VisualColorCluster("Terracotta", "#FF7A59", 0.62f),
                    VisualColorCluster("Obsidian", "#181C24", 0.38f)
                ),
                sceneClassification = "High-Contrast Structural Scene",
                summaryNarrative = "Live edge telemetry"
            ),
            inference = InferenceResult(
                expert = CognitiveExpert.VISION_AUDIO,
                confidence = 0.93f,
                expertDistribution = mapOf(CognitiveExpert.VISION_AUDIO to 0.93f),
                embedding384 = FloatArray(384),
                embedding64Csv = "",
                matchedGraphFacts = emptyList(),
                mathResult = null,
                latencyMs = 7L
            ),
            frameNumber = 7L,
            fps = 3.1f,
            processingLatencyMs = 7L,
            hebbianUpdated = true,
            timestampMs = 2000L,
            visualDescriptorPrompt = "camera vision high contrast structural"
        )

        composeRule.setContent {
            SarahTheme {
                com.example.ui.components.CameraVisionOverlay(
                    liveVisionState = LiveVisionState(
                        isActive = true,
                        isPaused = false,
                        framesProcessed = 7L,
                        hebbianConsolidations = 3L,
                        latestResult = frameResult
                    ),
                    cameraVisionPipeline = null,
                    onClose = { closed = true },
                    onImageCaptured = {},
                    onConsolidateScene = { consolidated = true },
                    onAnalyzeWithSarah = { askedSceneResult = it }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_vision_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("live_vision_hud").assertIsDisplayed()
        composeRule.onNodeWithTag("capture_camera_frame_button").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_flip_lens_button").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE 7F").assertIsDisplayed()
        composeRule.onNodeWithText("High-Contrast Structural Scene").assertIsDisplayed()
        composeRule.onNodeWithText("Hebbian x3").assertIsDisplayed()

        // Pause -> shows PAUSED, Resume -> restores LIVE 7F
        composeRule.onNodeWithTag("camera_toggle_analysis_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("PAUSED").assertIsDisplayed()

        composeRule.onNodeWithTag("camera_toggle_analysis_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("LIVE 7F").assertIsDisplayed()

        composeRule.onNodeWithTag("camera_consolidate_scene_button").performClick()
        composeRule.onNodeWithTag("camera_ask_sarah_button").performClick()
        composeRule.onNodeWithTag("camera_overlay_close_button").performClick()
        composeRule.waitForIdle()

        assertTrue(consolidated)
        assertEquals(frameResult, askedSceneResult)
        assertTrue(closed)
    }

    @Test
    fun sarahHubScreen_voiceDialogueHud_rendersNeuralSpeechTelemetry() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

        val voiceUiState = VoiceInteractionState(
            phase = VoicePhase.COMPLETED,
            isAvailable = true,
            isListening = false,
            isProcessing = false,
            utterancesProcessed = 2L,
            hebbianConsolidations = 2L,
            statusMessage = "Routed to Math & Logic (94%)",
            latestResult = VoiceUtteranceResult(
                transcript = "Calculate sqrt(144)",
                recognitionConfidence = 0.96f,
                alternatives = emptyList(),
                inference = InferenceResult(
                    expert = CognitiveExpert.MATH_LOGIC,
                    confidence = 0.94f,
                    expertDistribution = mapOf(CognitiveExpert.MATH_LOGIC to 0.94f),
                    embedding384 = FloatArray(384),
                    embedding64Csv = "",
                    matchedGraphFacts = emptyList(),
                    mathResult = "12",
                    latencyMs = 7L
                ),
                hebbianUpdated = true,
                hebbianStepsTotal = 33L,
                triplesLearned = 1,
                processingLatencyMs = 8L,
                timestampMs = 1000L
            )
        )

        composeRule.setContent {
            SarahTheme {
                SarahHubScreen(
                    messages = emptyList(),
                    isGenerating = false,
                    streamingText = "",
                    activeTraces = emptyList(),
                    modelMetrics = null,
                    isOnline = true,
                    unreadNoticesCount = 0,
                    settings = SarahSettingsState(),
                    voiceState = voiceUiState,
                    onSendMessage = { _, _, _, _ -> },
                    onFeedback = { _, _ -> },
                    onToggleVoiceAutoSpeak = {},
                    onOpenNotices = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_mode_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_dialogue_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_neural_hud").assertIsDisplayed()
        composeRule.onNodeWithText("ROUTED 2").assertIsDisplayed()
        composeRule.onNodeWithText("ASR 96%").assertIsDisplayed()
        composeRule.onNodeWithText("Hebbian x33").assertIsDisplayed()
        composeRule.onNodeWithText("+1 KG").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_listen_button").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_close_button").performClick()
    }

    @Test
    fun terminalScreen_quickChipAndCommandInput_executeCommands() {
        val executed = mutableListOf<String>()
        composeRule.setContent {
            SarahTheme {
                TerminalScreen(
                    history = listOf(
                        TerminalHistoryEntity(
                            id = 1L,
                            userId = "u1",
                            command = "status",
                            output = "Core Engine : Sarah-Neural-v1",
                            exitCode = 0,
                            durationMs = 4L
                        )
                    ),
                    settings = SarahSettingsState(),
                    onExecuteCommand = { executed.add(it) },
                    onUpdateConfig = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_cmd_status")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("terminal_command_input").performTextInput("model inspect")
        composeRule.onNodeWithTag("terminal_run_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("status", "model inspect"), executed)
    }

    @Test
    fun terminalEmulator_rendersEngineControlsTensorsHealthAndResetConfirmation() {
        val executed = mutableListOf<String>()
        composeRule.setContent {
            SarahTheme {
                com.example.ui.components.TerminalEmulator(
                    history = emptyList(),
                    settings = SarahSettingsState(),
                    modelMetrics = ModelWorkspaceMetrics(
                        installedPath = "/files/sarah_model",
                        totalBytes = 512_000L,
                        parameterCount = 128_200L,
                        kgTripleCount = 16,
                        ngramStatesCount = 64,
                        epochsTrained = 19L,
                        totalUpdates = 210L,
                        lastTrainingLoss = 0.1423f,
                        isHealthy = true,
                        artifacts = emptyList()
                    ),
                    architectureSnapshot = NeuralArchitectureSnapshot(
                        modelName = "Sarah-Neural-v1",
                        architecturePipeline = "HashEmbed(256×384) → MLP(384→64 ReLU→8 Softmax)",
                        embeddingParams = 98304L,
                        mlpParams = 25160L,
                        hebbianParams = 4736L,
                        totalParams = 128200L,
                        epochsTrained = 19L,
                        totalUpdates = 210L,
                        mlpAccuracy = 0.96f,
                        lastLoss = 0.1423f,
                        hebbianTelemetry = SarahHebbianLearner.HebbianTelemetry(
                            stepsTotal = 44L,
                            latentFrobeniusNorm = 5.42f,
                            bridgeFrobeniusNorm = 1.88f,
                            activeSynapseRatio = 0.72f,
                            meanBcmThreshold = 0.16f
                        ),
                        recentLossCurve = listOf(0.85f, 0.42f, 0.1423f),
                        storagePath = "/files/sarah_model",
                        storageCrcVerified = true
                    ),
                    onExecuteCommand = { executed.add(it) },
                    onUpdateConfig = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("terminal_emulator_root").assertIsDisplayed()
        composeRule.onNodeWithText("CRC-32 OK").assertIsDisplayed()
        composeRule.onNodeWithText("128k params • ep 19").assertIsDisplayed()

        composeRule.onNodeWithTag("terminal_tensors_button").performClick()
        composeRule.onNodeWithTag("terminal_health_button").performClick()
        composeRule.onNodeWithTag("terminal_weight_reset_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("confirm_weight_reset_button").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_weight_reset_button").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("tensors", "health check", "weight reset"), executed)
    }

    @Test
    fun memorySkillsScreen_rendersMemoriesAndTabs() {
        composeRule.setContent {
            SarahTheme {
                MemorySkillsScreen(
                    memories = listOf(
                        MemoryChunkEntity(
                            id = "m1",
                            userId = "u1",
                            content = "Offline vector recall ready",
                            source = "chat",
                            tagsCsv = "local",
                            vectorCsv = "0.1,0.2",
                            syncedToCloud = true
                        )
                    ),
                    skills = listOf(
                        SkillNodeEntity(
                            id = "s1",
                            userId = "u1",
                            name = "Kotlin Inspector",
                            domain = "Coding",
                            proficiency = 0.88,
                            usageCount = 5L,
                            promptTemplate = "Analyze code"
                        )
                    ),
                    evolutions = listOf(
                        SkillEvolutionEntity(
                            id = "e1",
                            userId = "u1",
                            title = "Replay Upgrade",
                            moduleName = "SarahNeuralMLP",
                            rationale = "Improved routing confidence",
                            proposedDiff = "+0.05 weight boost"
                        )
                    ),
                    triples = listOf(KnowledgeTriple("sarah", "uses", "local storage")),
                    notices = listOf(
                        LearningNoticeEntity(
                            id = "n1",
                            userId = "u1",
                            title = "Epoch Done",
                            summary = "Consolidated 12 memories",
                            metricDelta = "Loss -0.04"
                        )
                    ),
                    onDeleteMemory = {},
                    onUpdateEvolutionStatus = { _, _ -> },
                    onMarkNoticesRead = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Offline vector recall ready").assertIsDisplayed()
    }

    @Test
    fun memorySkillsScreen_neuralStateTab_rendersMatricesActivationAndHebbianNodes() {
        var cycleClicked = false
        var serviceClicked = false
        var pruneClicked = false
        composeRule.setContent {
            SarahTheme {
                MemorySkillsScreen(
                    memories = emptyList(),
                    skills = emptyList(),
                    evolutions = emptyList(),
                    triples = emptyList(),
                    notices = emptyList(),
                    weightMatrices = listOf(
                        NeuralWeightMatrixEntity(
                            matrixId = "mlp_core",
                            rows = 384,
                            cols = (64 shl 16) or 8,
                            weightBlob = ByteArray(2048),
                            frobeniusNorm = 12.45f,
                            epochsTrained = 19L,
                            totalUpdates = 210L,
                            lastLoss = 0.14f
                        )
                    ),
                    activationState = NeuralActivationStateEntity(
                        lastQuery = "analyze kotlin coroutines",
                        activeExpertIndex = 0,
                        activeExpertLabel = "Coding & GitHub",
                        confidence = 0.94f,
                        eligibilityTraceCsv = "0.12,0.34,0.05",
                        synapticEnergy = 2.41f,
                        epochsTrained = 19L,
                        hebbianSteps = 44L
                    ),
                    hebbianNodes = listOf(
                        HebbianMemoryNodeEntity(
                            nodeId = "hebb_coding_kotlin",
                            conceptLabel = "Kotlin Coroutines",
                            domain = "Coding",
                            source = "inference",
                            vector64Csv = "0.1,0.2",
                            activationEnergy = 1.2f,
                            synapticWeight = 0.89f,
                            firingCount = 7L,
                            cumulativeReward = 2.5f
                        )
                    ),
                    architectureSnapshot = NeuralArchitectureSnapshot(
                        modelName = "Sarah-Neural-v1",
                        architecturePipeline = "HashEmbed(256×384) → MLP(384→64 ReLU→8 Softmax)",
                        embeddingParams = 98304L,
                        mlpParams = 25160L,
                        hebbianParams = 4736L,
                        totalParams = 128200L,
                        epochsTrained = 19L,
                        totalUpdates = 210L,
                        mlpAccuracy = 0.96f,
                        lastLoss = 0.14f,
                        hebbianTelemetry = SarahHebbianLearner.HebbianTelemetry(
                            stepsTotal = 44L,
                            latentFrobeniusNorm = 5.42f,
                            bridgeFrobeniusNorm = 1.88f,
                            activeSynapseRatio = 0.72f,
                            meanBcmThreshold = 0.16f
                        ),
                        recentLossCurve = listOf(0.85f, 0.42f, 0.14f),
                        storagePath = "/files/sarah_model",
                        storageCrcVerified = true
                    ),
                    mlpServiceStatus = MLPTrainingLoop.LoopStatus(
                        phase = MLPTrainingLoop.LoopPhase.COMPLETED,
                        statusMessage = "Trained 24 samples"
                    ),
                    initialTab = 4,
                    onDeleteMemory = {},
                    onUpdateEvolutionStatus = { _, _ -> },
                    onMarkNoticesRead = {},
                    onRunSelfImprovement = { cycleClicked = true },
                    onStartMlpBackgroundService = { serviceClicked = true },
                    onRunWeightPruning = { pruneClicked = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sarah-Neural-v1 Architecture").assertIsDisplayed()
        composeRule.onNodeWithText("CRC-32 VERIFIED").assertIsDisplayed()
        composeRule.onNodeWithTag("run_neural_cycle_button").performClick()
        composeRule.onNodeWithTag("neural_state_list").performScrollToNode(hasTestTag("start_mlp_service_button"))
        composeRule.onNodeWithTag("start_mlp_service_button").performClick()
        composeRule.onNodeWithTag("neural_state_list").performScrollToNode(hasTestTag("run_weight_pruning_button"))
        composeRule.onNodeWithTag("run_weight_pruning_button").performClick()
        composeRule.onNodeWithTag("neural_state_list").performScrollToNode(hasText("Persistent Activation State (Room)"))
        composeRule.onNodeWithText("Persistent Activation State (Room)").assertIsDisplayed()
        composeRule.onNodeWithTag("neural_state_list").performScrollToNode(hasText("mlp_core"))
        composeRule.onNodeWithText("mlp_core").assertIsDisplayed()
        composeRule.onNodeWithTag("neural_state_list").performScrollToNode(hasText("Kotlin Coroutines"))
        composeRule.onNodeWithText("Kotlin Coroutines").assertIsDisplayed()
        assertTrue(cycleClicked)
        assertTrue(serviceClicked)
        assertTrue(pruneClicked)
    }

    @Test
    fun workspaceScreen_switchesAllThreeSubTabs() {
        val sampleResearch = WebResearchResult(
            title = "Hebbian Plasticity",
            sourceUrl = "https://example.org/hebbian",
            summaryText = "• Oja normalization bounds synaptic weight growth.",
            wordCount = 7,
            fetchMs = 42L
        )
        val sampleReport = WebRefinementReport(
            document = ParsedWebDocument(
                title = sampleResearch.title,
                sourceUrl = sampleResearch.sourceUrl,
                metaDescription = "",
                headings = listOf("Plasticity"),
                summaryBullets = listOf("Oja normalization bounds synaptic weight growth."),
                summaryText = sampleResearch.summaryText,
                rawTextExcerpt = sampleResearch.summaryText,
                wordCount = 7,
                fetchMs = 42L
            ),
            researchResult = sampleResearch,
            triplesLearned = 4,
            hebbianStepsAfter = 19L,
            lossBefore = 0.28f,
            lossAfter = 0.19f,
            metricsAfter = null
        )
        composeRule.setContent {
            SarahTheme {
                WorkspaceScreen(
                    githubState = GitHubBrowserState(),
                    webState = WebWorkspaceState(
                        lastResult = sampleResearch,
                        lastRefinement = sampleReport
                    ),
                    storageState = StorageWorkspaceState(),
                    settings = SarahSettingsState(),
                    onSaveGithubToken = {},
                    onLoadMyRepos = {},
                    onSearchPublicRepos = {},
                    onOpenRepo = { _, _ -> },
                    onOpenFile = {},
                    onRunWebResearch = {},
                    onIndexDocument = {},
                    onIndexFolder = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("github_pat_input").assertIsDisplayed()
        composeRule.onNodeWithTag("workspace_tab_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("web_research_input").assertIsDisplayed()
        composeRule.onNodeWithTag("open_web_browser_button").assertIsDisplayed()
        composeRule.onNodeWithTag("web_refinement_report_card").assertIsDisplayed()
        composeRule.onNodeWithText("+4 KG Triples").assertIsDisplayed()
        composeRule.onNodeWithTag("workspace_tab_2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("saf_pick_file_button").assertIsDisplayed()
    }

    @Test
    fun workspaceScreen_githubNeuralAnalysisCard_rendersContextTelemetry() {
        val sampleFileAnalysis = RepositoryFileAnalysis(
            owner = "sarah",
            repo = "neural-core",
            path = "src/SynapticRouter.kt",
            branch = "main",
            content = "class SynapticRouter {\n    suspend fun route() = Unit\n}",
            symbols = CodeSymbolSummary(
                language = "Kotlin",
                packageOrModule = "com.sarah",
                imports = listOf("kotlinx.coroutines.flow.StateFlow"),
                types = listOf("SynapticRouter"),
                functions = listOf("route"),
                totalLines = 3,
                nonBlankLines = 3,
                todoCount = 0,
                complexityHints = listOf("Coroutines/Async")
            ),
            contextNotes = listOf("WeightMatrix.kt"),
            inference = InferenceResult(
                expert = CognitiveExpert.CODING_GITHUB,
                confidence = 0.93f,
                expertDistribution = mapOf(CognitiveExpert.CODING_GITHUB to 0.93f),
                embedding384 = FloatArray(384),
                embedding64Csv = "",
                matchedGraphFacts = emptyList(),
                mathResult = null,
                latencyMs = 6L
            ),
            triplesLearned = 3,
            hebbianStepsAfter = 28L,
            lossBefore = 0.25f,
            lossAfter = 0.19f,
            metricsAfter = null,
            summaryReport = "Context-Aware Analysis — sarah/neural-core/src/SynapticRouter.kt (Kotlin)",
            latencyMs = 45L
        )
        composeRule.setContent {
            SarahTheme {
                WorkspaceScreen(
                    githubState = GitHubBrowserState(
                        openFileName = "src/SynapticRouter.kt",
                        openFileContent = sampleFileAnalysis.content,
                        openFileAnalysis = sampleFileAnalysis.summaryReport,
                        lastFileAnalysis = sampleFileAnalysis
                    ),
                    webState = WebWorkspaceState(),
                    storageState = StorageWorkspaceState(),
                    settings = SarahSettingsState(),
                    onSaveGithubToken = {},
                    onLoadMyRepos = {},
                    onSearchPublicRepos = {},
                    onOpenRepo = { _, _ -> },
                    onOpenFile = {},
                    onRunWebResearch = {},
                    onIndexDocument = {},
                    onIndexFolder = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("github_neural_analysis_card").assertIsDisplayed()
        composeRule.onNodeWithText("Kotlin • 93%").assertIsDisplayed()
        composeRule.onNodeWithText("+3 KG Triples").assertIsDisplayed()
        composeRule.onNodeWithText("Hebbian #28").assertIsDisplayed()
        composeRule.onNodeWithText("Coroutines/Async").assertIsDisplayed()
    }

    @Test
    fun adminOpsScreen_recoveryAndCapabilityToggles_triggerCallbacks() {
        var lastRecovery: RecoveryAction? = null
        var webToggleSeen: Boolean? = null
        var syncStrategySeen: ConflictResolutionStrategy? = null
        composeRule.setContent {
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(usedHeapMb = 64L, maxHeapMb = 512L, availRamMb = 2048L, totalRamMb = 4096L),
                    modelMetrics = null,
                    settings = SarahSettingsState(),
                    incidents = listOf(
                        IncidentAlertEntity(
                            id = "inc1",
                            userId = "u1",
                            severity = "WARN",
                            component = "SyncQueue",
                            message = "2 local items waiting for network",
                            recoveryAction = "FLUSH_SYNC"
                        )
                    ),
                    auditLogs = listOf(
                        AuditLogEntity(
                            id = "aud1",
                            userId = "u1",
                            action = "MODEL_INSTALL",
                            pipeline = "LOCAL",
                            detail = "Installed weights",
                            status = "SUCCESS",
                            latencyMs = 12L,
                            integrityHash = "abcdef1234567890abcdef1234567890"
                        )
                    ),
                    syncSummary = SyncSummary(
                        memoriesPushed = 2,
                        hebbianNodesMerged = 1,
                        matrixDecisions = listOf(
                            MatrixSyncDecision(
                                matrixId = "mlp_core",
                                outcome = MatrixResolutionOutcome.MERGED_FEDAVG,
                                localEpochs = 19L,
                                remoteEpochs = 20L,
                                resolvedEpochs = 20L,
                                localLoss = 0.20f,
                                remoteLoss = 0.16f,
                                resolvedLoss = 0.178f,
                                resolvedRevision = 5L,
                                detail = "FedAvg merged"
                            )
                        )
                    ),
                    onSyncNow = { syncStrategySeen = it },
                    onToggleCapability = { web, _, _, _ -> webToggleSeen = web },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = { lastRecovery = it },
                    onSignOut = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("sync_data_manager_button"))
        composeRule.onNodeWithText("MERGED_FEDAVG").assertIsDisplayed()
        composeRule.onNodeWithTag("sync_data_manager_button").performClick()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("toggle_web_research"))
        composeRule.onNodeWithTag("toggle_web_research").performClick()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("recovery_flush_sync"))
        composeRule.onNodeWithTag("recovery_flush_sync").performClick()
        composeRule.waitForIdle()
        assertEquals(ConflictResolutionStrategy.FEDERATED_AVG, syncStrategySeen)
        assertEquals(RecoveryAction.FLUSH_SYNC, lastRecovery)
        assertEquals(false, webToggleSeen)

        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("recovery_prune_weights"))
        composeRule.onNodeWithTag("recovery_prune_weights").performClick()
        composeRule.waitForIdle()
        assertEquals(RecoveryAction.PRUNE_WEIGHTS, lastRecovery)
    }

    @Test
    fun adminOpsScreen_batteryUsageCard_displaysPowerMetricsAndHandlesControls() {
        var refreshed = false
        var ecoToggled = false
        var reset = false
        val powerSnapshot = BatteryPowerSnapshot(
            batteryPercent = 78,
            isCharging = false,
            chargeSource = "BATTERY",
            thermalStatusLabel = "NOMINAL",
            temperatureCelsius = 31.2f,
            voltageMv = 3980,
            hardwareCurrentMa = 320f,
            estimatedNeuralPowerMw = 194.5f,
            peakNeuralPowerMw = 362f,
            sessionEnergyMwh = 0.248,
            sessionConsumedMah = 0.062,
            totalNeuralOps = 24L,
            totalActiveComputeMs = 1420L,
            recommendedProfile = PowerOptimizationProfile.BALANCED,
            breakdown = listOf(
                WorkloadPowerStats(
                    category = NeuralWorkloadCategory.INFERENCE,
                    invocations = 16L,
                    activeComputeMs = 640L,
                    energyMwh = 0.148,
                    estimatedMah = 0.037,
                    avgPowerMw = 165f,
                    sharePercent = 60f
                ),
                WorkloadPowerStats(
                    category = NeuralWorkloadCategory.VISION,
                    invocations = 8L,
                    activeComputeMs = 780L,
                    energyMwh = 0.100,
                    estimatedMah = 0.025,
                    avgPowerMw = 360f,
                    sharePercent = 40f
                )
            ),
            powerHistoryMw = listOf(120f, 165f, 240f, 194.5f)
        )

        composeRule.setContent {
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(),
                    modelMetrics = null,
                    settings = SarahSettingsState(),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    batteryPower = powerSnapshot,
                    onRefreshBatteryTelemetry = { refreshed = true },
                    onToggleBatteryEcoMode = { ecoToggled = true },
                    onResetBatteryTelemetry = { reset = true },
                    onToggleCapability = { _, _, _, _ -> },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("battery_usage_card"))
        composeRule.onNodeWithTag("battery_usage_card").assertIsDisplayed()
        composeRule.onNodeWithText("Sarah-Neural v1 Power Monitor").assertIsDisplayed()
        composeRule.onNodeWithText("78% • BATTERY").assertIsDisplayed()
        composeRule.onNodeWithText("194.5 mW").assertIsDisplayed()
        composeRule.onNodeWithText("24 ops").assertIsDisplayed()
        composeRule.onNodeWithText("Neural Inference (x16)").assertIsDisplayed()
        composeRule.onNodeWithText("CameraX Vision (x8)").assertIsDisplayed()

        composeRule.onNodeWithTag("battery_refresh_button").performClick()
        composeRule.onNodeWithTag("battery_eco_toggle").performClick()
        composeRule.onNodeWithTag("battery_reset_button").performClick()
        composeRule.waitForIdle()

        assertTrue(refreshed)
        assertTrue(ecoToggled)
        assertTrue(reset)
    }

    @Test
    fun visionAnalyzerAndCryptoManager_produceValidTelemetryAndChainedHashes() {
        val bmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        for (y in 0 until 80) {
            for (x in 0 until 120) {
                val c = if ((x / 10 + y / 10) % 2 == 0) Color.rgb(255, 107, 91) else Color.rgb(10, 12, 16)
                bmp.setPixel(x, y, c)
            }
        }
        val vision = SarahVisionAnalyzer.analyzeBitmap(bmp)
        assertTrue(vision.edgeDensity > 0.05f)
        assertTrue(vision.dominantColors.isNotEmpty())
        assertTrue(vision.summaryNarrative.contains("Sobel Edge Density"))

        val encrypted = SarahCryptoManager.encryptSecret("ghp_sample_token_value")
        assertNotEquals("ghp_sample_token_value", encrypted)
        assertEquals("ghp_sample_token_value", SarahCryptoManager.decryptSecret(encrypted))

        val h1 = SarahCryptoManager.computeChainedAuditHash("0000", "INSTALL", "LOCAL", "ok", 1000L)
        val h2 = SarahCryptoManager.computeChainedAuditHash(h1, "TRAIN", "LOCAL", "epoch", 2000L)
        assertEquals(64, h1.length)
        assertEquals(64, h2.length)
        assertNotEquals(h1, h2)
    }

    @Test
    fun memorySkillsScreen_d3DashboardTab_rendersDistributionAndLayerFilters() {
        composeRule.setContent {
            SarahTheme {
                MemorySkillsScreen(
                    memories = listOf(
                        MemoryChunkEntity(
                            id = "m_d3",
                            userId = "u1",
                            content = "Hebbian plasticity consolidates episodic memories",
                            source = "chat",
                            tagsCsv = "neural",
                            vectorCsv = "0.1,0.3",
                            importance = 0.88,
                            syncedToCloud = true
                        )
                    ),
                    skills = emptyList(),
                    evolutions = emptyList(),
                    triples = listOf(
                        KnowledgeTriple("sarah", "stores", "synaptic weights", weight = 1.2f, source = "local"),
                        KnowledgeTriple("d3", "visualizes", "memory layers", weight = 0.9f, source = "local")
                    ),
                    notices = emptyList(),
                    weightMatrices = listOf(
                        NeuralWeightMatrixEntity(
                            matrixId = "mlp_core",
                            rows = 384,
                            cols = (64 shl 16) or 8,
                            weightBlob = ByteArray(1024),
                            frobeniusNorm = 11.2f,
                            epochsTrained = 10L,
                            totalUpdates = 75L,
                            lastLoss = 0.19f
                        )
                    ),
                    activationState = NeuralActivationStateEntity(
                        lastQuery = "visualize neural memory",
                        activeExpertIndex = 1,
                        activeExpertLabel = "Memory Recall",
                        confidence = 0.92f,
                        eligibilityTraceCsv = "0.2,0.4",
                        synapticEnergy = 1.9f,
                        epochsTrained = 10L,
                        hebbianSteps = 21L
                    ),
                    hebbianNodes = listOf(
                        HebbianMemoryNodeEntity(
                            nodeId = "h_d3",
                            conceptLabel = "Synaptic Association",
                            domain = "Memory",
                            source = "inference",
                            vector64Csv = "0.2,0.5",
                            activationEnergy = 1.3f,
                            synapticWeight = 0.87f,
                            firingCount = 8L,
                            cumulativeReward = 2.1f
                        )
                    ),
                    ngramTransitions = mapOf(
                        "synaptic weights" to mapOf("converge" to 4)
                    ),
                    initialTab = 5,
                    onDeleteMemory = {},
                    onUpdateEvolutionStatus = { _, _ -> },
                    onMarkNoticesRead = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("d3_memory_dashboard").assertIsDisplayed()
        composeRule.onNodeWithTag("d3_summary_card").assertIsDisplayed()
        composeRule.onNodeWithText("6 assoc").assertIsDisplayed()

        composeRule.onNodeWithTag("d3_memory_dashboard").performScrollToNode(hasTestTag("d3_filter_row"))
        composeRule.onNodeWithTag("d3_filter_row").performScrollToNode(hasTestTag("d3_filter_HEBBIAN"))
        composeRule.onNodeWithTag("d3_filter_HEBBIAN").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("d3_memory_dashboard").performScrollToNode(hasTestTag("d3_webview_container"))
        composeRule.onNodeWithTag("d3_webview_container").assertIsDisplayed()

        composeRule.onNodeWithTag("d3_memory_dashboard").performScrollToNode(hasTestTag("d3_selected_node_card"))
        composeRule.onNodeWithTag("d3_selected_node_card").assertIsDisplayed()

        composeRule.onNodeWithTag("d3_memory_dashboard").performScrollToNode(hasTestTag("d3_layer_card_KNOWLEDGE_GRAPH"))
        composeRule.onNodeWithTag("d3_layer_card_KNOWLEDGE_GRAPH").assertIsDisplayed()
        composeRule.onNodeWithTag("d3_layer_card_KNOWLEDGE_GRAPH").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("d3_memory_dashboard").performScrollToNode(hasTestTag("d3_selected_node_card"))
        composeRule.onNodeWithText("2 associations", substring = true).assertIsDisplayed()
    }

    @Test
    fun adminOpsScreen_neuralNodeEfficiencyCard_showsActiveVsPrunedAndTriggersPrune() {
        var triggeredRecovery: RecoveryAction? = null
        val nodes = listOf(
            HebbianMemoryNodeEntity(
                nodeId = "h_act_1",
                conceptLabel = "Structured Concurrency",
                domain = "Coding",
                source = "chat",
                vector64Csv = "0.5,0.4,0.3,0.4",
                activationEnergy = 1.25f,
                synapticWeight = 0.86f,
                firingCount = 8L
            ),
            HebbianMemoryNodeEntity(
                nodeId = "h_act_2",
                conceptLabel = "Vector Memory",
                domain = "Memory",
                source = "web",
                vector64Csv = "0.4,0.5,0.4,0.3",
                activationEnergy = 0.95f,
                synapticWeight = 0.78f,
                firingCount = 5L
            ),
            HebbianMemoryNodeEntity(
                nodeId = "h_weak_candidate",
                conceptLabel = "Sub-threshold Signal",
                domain = "General",
                source = "chat",
                vector64Csv = "0.01,0.01,0.01",
                activationEnergy = 0.02f,
                synapticWeight = 0.05f,
                firingCount = 1L
            )
        )
        val pruningStatus = WeightPruningService.PruningStatus(
            phase = WeightPruningService.PruningPhase.COMPLETED,
            lastRunAtMs = 1_700_000_000_000L,
            nodesInspected = 10,
            nodesPruned = 7,
            nodesRemaining = 3,
            cumulativeNodesPruned = 7,
            weightsZeroed = 18,
            reclaimedBytes = 1280L,
            sparsityRatio = 0.22f
        )

        composeRule.setContent {
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(),
                    modelMetrics = null,
                    settings = SarahSettingsState(cumulativePrunedNodes = 7, lastPruningReclaimedBytes = 1280L),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    hebbianNodes = nodes,
                    pruningServiceStatus = pruningStatus,
                    onToggleCapability = { _, _, _, _ -> },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = { triggeredRecovery = it },
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("neural_node_efficiency_card"))
        composeRule.onNodeWithTag("neural_node_efficiency_card").assertIsDisplayed()
        composeRule.onNodeWithTag("active_nodes_metric").assertIsDisplayed()
        composeRule.onNodeWithTag("pruned_nodes_metric").assertIsDisplayed()

        composeRule.onNodeWithText("Neural Node Efficiency").assertIsDisplayed()
        composeRule.onNodeWithText("3 active").assertIsDisplayed()
        composeRule.onNodeWithText("7 pruned").assertIsDisplayed()
        composeRule.onNodeWithText("2 healthy • 1 near-zero").assertIsDisplayed()
        composeRule.onNodeWithText("-1280 B • 22% sparse").assertIsDisplayed()
        composeRule.onNodeWithText("Active 30% • Pruned 70% • Tracked 10").assertIsDisplayed()

        composeRule.onNodeWithTag("efficiency_prune_now_button").performClick()
        composeRule.waitForIdle()
        assertEquals(RecoveryAction.PRUNE_WEIGHTS, triggeredRecovery)
    }

    @Test
    fun adminOpsScreen_neuralLogCard_streamsAndFiltersSynapticEvents() {
        var pauseClicked = false
        var probeClicked = false
        var clearClicked = false
        val sampleEvents = listOf(
            SynapticFiringEvent(
                sequenceNumber = 42L,
                type = SynapticEventType.FORWARD_PASS,
                expertLabel = "Coding & GitHub",
                conceptLabel = "kotlin coroutines flow",
                activeNeurons = 29,
                totalNeurons = 64,
                confidence = 0.94f,
                synapticEnergy = 2.41f,
                latencyMs = 5L,
                detail = "ReLU 29/64 • Latent 18/64 • KG=2"
            ),
            SynapticFiringEvent(
                sequenceNumber = 41L,
                type = SynapticEventType.LTP_REINFORCE,
                expertLabel = "Coding & GitHub",
                conceptLabel = "positive reinforcement",
                activeNeurons = 31,
                totalNeurons = 64,
                confidence = 0.96f,
                synapticEnergy = 2.55f,
                latencyMs = 7L,
                detail = "SGD loss=0.1412 • reward=1.00"
            ),
            SynapticFiringEvent(
                sequenceNumber = 40L,
                type = SynapticEventType.HEBBIAN_OJA,
                expertLabel = "Memory & Knowledge",
                conceptLabel = "oja homeostatic consolidation",
                activeNeurons = 22,
                totalNeurons = 64,
                confidence = 0.88f,
                synapticEnergy = 1.92f,
                latencyMs = 3L,
                detail = "Oja+BCM step #19 • θ=0.165"
            )
        )

        composeRule.setContent {
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(),
                    modelMetrics = null,
                    settings = SarahSettingsState(),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    neuralLogEvents = sampleEvents,
                    isNeuralLogPaused = false,
                    onToggleNeuralLogPaused = { pauseClicked = true },
                    onClearNeuralLog = { clearClicked = true },
                    onFireNeuralProbe = { probeClicked = true },
                    onToggleCapability = { _, _, _, _ -> },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("neural_log_card"))
        composeRule.onNodeWithTag("neural_log_card").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE • 3").assertIsDisplayed()
        composeRule.onNodeWithText("#42 • Coding & GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("ReLU 29/64 • Latent 18/64 • KG=2").assertIsDisplayed()

        // Filter to Hebbian only
        composeRule.onNodeWithTag("neural_log_filter_row").performScrollToNode(hasTestTag("neural_log_filter_HEBBIAN"))
        composeRule.onNodeWithTag("neural_log_filter_HEBBIAN").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("#40 • Memory & Knowledge").assertIsDisplayed()
        composeRule.onNodeWithText("#42 • Coding & GitHub").assertDoesNotExist()

        // Back to ALL and test control buttons
        composeRule.onNodeWithTag("neural_log_filter_row").performScrollToNode(hasTestTag("neural_log_filter_ALL"))
        composeRule.onNodeWithTag("neural_log_filter_ALL").performClick()
        composeRule.onNodeWithTag("neural_log_pause_button").performClick()
        composeRule.onNodeWithTag("neural_log_probe_button").performClick()
        composeRule.onNodeWithTag("neural_log_clear_button").performClick()
        composeRule.waitForIdle()

        assertTrue(pauseClicked)
        assertTrue(probeClicked)
        assertTrue(clearClicked)
    }

    @Test
    fun adminOpsScreen_neuralSnapshotCard_savesAndListsSnapshots() {
        var savedLabel: String? = null
        var deletedFile: String? = null
        val existingSnapshots = listOf(
            NeuralSnapshotSummary(
                snapshotId = "snap-1",
                label = "v1.1-baseline",
                fileName = "sarah-neural-v1-1-baseline.json",
                absolutePath = "/files/sarah_snapshots/sarah-neural-v1-1-baseline.json",
                createdAtMs = 1_700_000_000_000L,
                sizeBytes = 24_576L,
                matrixCount = 3,
                hebbianNodeCount = 12,
                memoryCount = 8,
                kgTripleCount = 19,
                ngramCount = 42,
                sha256Short = "a1b2c3d4e5f6"
            )
        )

        composeRule.setContent {
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(),
                    modelMetrics = null,
                    settings = SarahSettingsState(),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    localSnapshots = existingSnapshots,
                    isCreatingSnapshot = false,
                    onSaveLocalSnapshot = { savedLabel = it },
                    onDeleteLocalSnapshot = { deletedFile = it },
                    onToggleCapability = { _, _, _, _ -> },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("neural_snapshot_card"))
        composeRule.onNodeWithTag("neural_snapshot_card").assertIsDisplayed()
        composeRule.onNodeWithText("Memory State Snapshots").assertIsDisplayed()
        composeRule.onNodeWithText("1 SAVED").assertIsDisplayed()
        composeRule.onNodeWithText("v1.1-baseline").assertIsDisplayed()
        composeRule.onNodeWithTag("snapshot_export_saf_button").assertIsDisplayed()

        composeRule.onNodeWithTag("snapshot_label_input").performTextInput("pre-pruning")
        composeRule.onNodeWithTag("snapshot_save_local_button").performClick()
        composeRule.onNodeWithTag("snapshot_delete_sarah-neural-v1-1-baseline.json").performClick()
        composeRule.waitForIdle()

        assertEquals("pre-pruning", savedLabel)
        assertEquals("sarah-neural-v1-1-baseline.json", deletedFile)
    }

    @Test
    fun adminOpsScreen_roomFirestoreSyncIndicator_showsLiveProgressAndStages() {
        val activeProgress = SyncProgressState(
            stage = SyncStage.ASSOCIATIONS,
            progress = 0.50f,
            completedSteps = 2,
            totalSteps = 6,
            itemsTransferred = 14,
            statusDetail = "Syncing knowledge graph & Markov n-grams...",
            errorCount = 0
        )

        composeRule.setContent {
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(isOnline = true, pendingSyncCount = 4),
                    modelMetrics = null,
                    settings = SarahSettingsState(),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    syncProgress = activeProgress,
                    isSyncing = true,
                    onToggleCapability = { _, _, _, _ -> },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("data_sync_manager_card"))
        composeRule.onNodeWithTag("sync_visual_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("sync_progress_bar").assertIsDisplayed()
        composeRule.onNodeWithText("Room SQLite").assertIsDisplayed()
        composeRule.onNodeWithText("Cloud Firestore").assertIsDisplayed()
        composeRule.onNodeWithText("50%").assertIsDisplayed()
        composeRule.onNodeWithText("Stage 3/6 • KG & N-grams").assertIsDisplayed()
        composeRule.onNodeWithText("14 synced • 4 queued").assertIsDisplayed()
    }

    @Test
    fun adminOpsScreen_inferenceLatencyMonitor_rendersLineChartStatsAndActions() {
        var probeClicked = false
        var clearClicked = false
        val latencySnapshot = InferenceLatencySnapshot(
            samples = listOf(
                InferenceLatencySample(sequenceNumber = 1L, latencyMs = 14.2f, expertLabel = "Coding & GitHub"),
                InferenceLatencySample(sequenceNumber = 2L, latencyMs = 11.8f, expertLabel = "Memory & Knowledge"),
                InferenceLatencySample(sequenceNumber = 3L, latencyMs = 13.5f, expertLabel = "Math & Logic"),
                InferenceLatencySample(sequenceNumber = 4L, latencyMs = 9.4f, expertLabel = "Coding & GitHub")
            ),
            latestMs = 9.4f,
            averageMs = 12.2f,
            p50Ms = 11.8f,
            p95Ms = 14.2f,
            minMs = 9.4f,
            maxMs = 14.2f,
            trendDeltaMs = -1.6f,
            totalInferences = 4L,
            slaTargetMs = 25f,
            healthStatus = LatencyHealthStatus.OPTIMAL
        )

        composeRule.setContent {
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(),
                    modelMetrics = null,
                    settings = SarahSettingsState(),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    inferenceLatency = latencySnapshot,
                    onRunLatencyProbe = { probeClicked = true },
                    onClearLatencyMonitor = { clearClicked = true },
                    onToggleCapability = { _, _, _, _ -> },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("inference_latency_monitor_card"))
        composeRule.onNodeWithTag("inference_latency_monitor_card").assertIsDisplayed()
        composeRule.onNodeWithTag("inference_latency_line_chart").assertIsDisplayed()
        composeRule.onNodeWithText("Sarah-Neural v1 Inference Latency").assertIsDisplayed()
        composeRule.onNodeWithText("9.4 ms").assertIsDisplayed()
        composeRule.onNodeWithText("OPTIMAL").assertIsDisplayed()
        composeRule.onNodeWithText("12.2ms").assertIsDisplayed()
        composeRule.onNodeWithText("11.8ms").assertIsDisplayed()

        composeRule.onNodeWithTag("latency_window_10").performClick()
        composeRule.onNodeWithTag("latency_run_probe_button").performClick()
        composeRule.onNodeWithTag("latency_reset_button").performClick()
        composeRule.waitForIdle()

        assertTrue(probeClicked)
        assertTrue(clearClicked)
    }

    @Test
    fun neuralAlertToastHost_rendersSelfHealingAlertAndDismisses() {
        var dismissed = false
        val alert = NeuralToastAlert(
            id = 7L,
            kind = NeuralAnomalyKind.SYNAPTIC_FIRING_ERROR,
            title = "Synaptic Firing Error",
            message = "Dead ReLU collapse on Coding & GitHub",
            remediationAction = "Sanitized 6 weights, restored ReLU floor & damped LR=0.0170",
            remediationStatus = RemediationStatus.AUTO_FIXED,
            synapticEnergy = 0f
        )

        composeRule.setContent {
            SarahTheme {
                NeuralAlertToastHost(
                    alert = alert,
                    onDismiss = { dismissed = true },
                    autoDismissMs = 0L
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("neural_alert_toast").assertIsDisplayed()
        composeRule.onNodeWithText("Synaptic Firing Error").assertIsDisplayed()
        composeRule.onNodeWithText("AUTO-FIXED").assertIsDisplayed()
        composeRule.onNodeWithText("Self-Heal: Sanitized 6 weights, restored ReLU floor & damped LR=0.0170")
            .assertIsDisplayed()

        composeRule.onNodeWithTag("neural_alert_toast_dismiss").performClick()
        composeRule.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun terminalScreen_voiceCommandModule_rendersDeckWaveformAndControls() {
        var autoToggled = false
        var stopped = false
        val executed = mutableListOf<String>()

        composeRule.setContent {
            SarahTheme {
                TerminalScreen(
                    history = emptyList(),
                    settings = SarahSettingsState(),
                    voiceCommandState = VoiceCommandModuleState(
                        phase = VoicePhase.LISTENING,
                        isListening = true,
                        autoExecute = false,
                        rmsDb = 6.5f,
                        rmsWaveform = listOf(0.3f, 0.7f, 0.9f, 0.5f),
                        liveTranscript = "run health check",
                        latestResolution = VoiceCommandResolution(
                            rawTranscript = "run health check",
                            resolvedCommand = "health check",
                            category = VoiceCommandCategory.ENGINE_CONTROL,
                            expertLabel = "Coding & GitHub",
                            confidence = 0.93f,
                            recognitionConfidence = 0.95f,
                            latencyMs = 9L,
                            autoExecuted = false
                        ),
                        totalVoiceCommands = 1L
                    ),
                    onStopVoiceCommand = { stopped = true },
                    onToggleVoiceAutoExecute = { autoToggled = true },
                    onExecuteCommand = { executed.add(it) },
                    onUpdateConfig = { _, _ -> }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_command_module_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_cmd_waveform").assertIsDisplayed()
        composeRule.onNodeWithTag("terminal_voice_mic_button").assertIsDisplayed()
        composeRule.onNodeWithText("LISTENING").assertIsDisplayed()
        composeRule.onNodeWithText("AUTO-RUN OFF").assertIsDisplayed()

        composeRule.onNodeWithTag("voice_cmd_auto_toggle").performClick()
        composeRule.onNodeWithTag("voice_cmd_manual_dispatch").performClick()
        composeRule.onNodeWithTag("terminal_voice_mic_button").performClick()
        composeRule.waitForIdle()

        assertTrue(autoToggled)
        assertTrue(stopped)
        assertEquals(listOf("health check"), executed)
    }

    @Test
    fun memorySkillsScreen_knowledgeGraphTab_linksRoomMemoriesAndWebEntities() {
        composeRule.setContent {
            SarahTheme {
                MemorySkillsScreen(
                    memories = listOf(
                        MemoryChunkEntity(
                            id = "m_web_kg",
                            userId = "u1",
                            content = "Room SQLite caches web research entities offline",
                            source = "web_research",
                            tagsCsv = "room,sqlite,web",
                            vectorCsv = "0.1,0.2",
                            syncedToCloud = true
                        )
                    ),
                    skills = emptyList(),
                    evolutions = emptyList(),
                    triples = listOf(
                        KnowledgeTriple(
                            subject = "Room SQLite",
                            predicate = "stores",
                            obj = "Web Research Entities",
                            weight = 1.6f,
                            source = "web_research"
                        )
                    ),
                    notices = emptyList(),
                    hebbianNodes = listOf(
                        HebbianMemoryNodeEntity(
                            nodeId = "h_room",
                            conceptLabel = "Room SQLite",
                            domain = "Memory",
                            source = "inference",
                            vector64Csv = "0.2,0.3",
                            activationEnergy = 1.1f,
                            synapticWeight = 0.88f,
                            firingCount = 4L,
                            cumulativeReward = 1.5f
                        )
                    ),
                    initialTab = 1,
                    onDeleteMemory = {},
                    onUpdateEvolutionStatus = { _, _ -> },
                    onMarkNoticesRead = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_graph_component").assertIsDisplayed()
        composeRule.onNodeWithTag("knowledge_graph_canvas").assertIsDisplayed()
        composeRule.onNodeWithText("Room ↔ Web Knowledge Graph").assertIsDisplayed()
        composeRule.onNodeWithTag("kg_filter_WEB_RESEARCH").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("kg_node_chip_0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_graph_tab_list")
            .performScrollToNode(hasTestTag("open_d3_from_kg_chip"))
        composeRule.onNodeWithTag("kg_selected_node_inspector").assertIsDisplayed()
    }

    @Test
    fun workspaceScreen_shadowSarahTab_togglesStealthModeAndExtractsSkills() {
        var toggledTo: Boolean? = null
        var probedProxy: Pair<String, Int>? = null
        var browsedUrl: String? = null
        val onionUrl = "http://${"a".repeat(56)}.onion/research"

        composeRule.setContent {
            SarahTheme(stealthDarkMode = true) {
                WorkspaceScreen(
                    githubState = GitHubBrowserState(),
                    webState = WebWorkspaceState(),
                    storageState = StorageWorkspaceState(),
                    settings = SarahSettingsState(stealthDarkMode = true),
                    shadowSarahState = ShadowSarahState(
                        isSummoned = true,
                        proxyStatus = TorProxyStatus.CONNECTED,
                        totalFactsCollected = 4,
                        totalSkillsAcquired = 2,
                        history = listOf(
                            OnionCrawlReport(
                                url = onionUrl,
                                title = "Privacy Cryptography Archive",
                                summary = "Layered onion encryption notes.",
                                extractedFacts = listOf("Tor circuits isolate exit traffic."),
                                extractedSkills = listOf(
                                    OnionExtractedSkill(
                                        name = "Privacy Cryptography",
                                        domain = "Security",
                                        promptTemplate = "Apply crypto"
                                    )
                                ),
                                sanitizedBytes = 256,
                                fetchMs = 88L,
                                proxyUsed = "SOCKS5 127.0.0.1:9050",
                                safetyChecksPassed = true,
                                statusNote = "Zero-JS sanitized"
                            )
                        )
                    ),
                    initialSubTab = 3,
                    onSaveGithubToken = {},
                    onLoadMyRepos = {},
                    onSearchPublicRepos = {},
                    onOpenRepo = { _, _ -> },
                    onOpenFile = {},
                    onRunWebResearch = {},
                    onIndexDocument = {},
                    onIndexFolder = {},
                    onToggleStealthDarkMode = { toggledTo = it },
                    onProbeTorProxy = { h, p -> probedProxy = h to p },
                    onBrowseOnionUrl = { u, _, _ -> browsedUrl = u }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shadow_sarah_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Sarah-Noir • Shadow Agent").assertIsDisplayed()
        composeRule.onNodeWithText("TOR SOCKS5 ONLINE").assertIsDisplayed()

        composeRule.onNodeWithTag("toggle_stealth_dark_mode_button").performClick()
        composeRule.onNodeWithTag("shadow_sarah_panel").performScrollToNode(hasTestTag("onion_crawl_button"))
        composeRule.onNodeWithTag("onion_url_input").performTextInput(onionUrl)
        composeRule.onNodeWithTag("onion_crawl_button").performClick()
        composeRule.onNodeWithTag("tor_probe_button").performClick()
        composeRule.waitForIdle()

        assertEquals(false, toggledTo)
        assertEquals(onionUrl, browsedUrl)
        assertEquals("127.0.0.1" to 9050, probedProxy)
    }

    @Test
    fun workspaceScreen_shadowSarahTab_requires18PlusAgeConfirmationBeforeSummon() {
        var ageConfirmed = false
        composeRule.setContent {
            SarahTheme(stealthDarkMode = false) {
                WorkspaceScreen(
                    githubState = GitHubBrowserState(),
                    webState = WebWorkspaceState(),
                    storageState = StorageWorkspaceState(),
                    settings = SarahSettingsState(stealthDarkMode = false, adultModeVerified = false),
                    shadowSarahState = ShadowSarahState(isSummoned = false),
                    initialSubTab = 3,
                    onSaveGithubToken = {},
                    onLoadMyRepos = {},
                    onSearchPublicRepos = {},
                    onOpenRepo = { _, _ -> },
                    onOpenFile = {},
                    onRunWebResearch = {},
                    onIndexDocument = {},
                    onIndexFolder = {},
                    onConfirmAdultAge = { ageConfirmed = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toggle_stealth_dark_mode_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("adult_age_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("adult_age_checkbox").performClick()
        composeRule.onNodeWithTag("confirm_18_plus_button").performClick()
        composeRule.waitForIdle()

        assertTrue(ageConfirmed)
    }

    @Test
    fun adminOpsScreen_synapticHeatmapCard_displaysFocusTopicsAndHandlesCellSelectionAndPulse() {
        var pulseFired = false
        val now = System.currentTimeMillis()
        val nodes = listOf(
            HebbianMemoryNodeEntity(
                nodeId = "hm_1",
                conceptLabel = "Jetpack Compose",
                domain = "Coding",
                source = "chat",
                vector64Csv = "0.2,0.4",
                activationEnergy = 0.95f,
                synapticWeight = 0.91f,
                firingCount = 19L,
                lastFiredAtMs = now - 2_000L
            ),
            HebbianMemoryNodeEntity(
                nodeId = "hm_2",
                conceptLabel = "Tor Cryptography",
                domain = "Security",
                source = "onion",
                vector64Csv = "0.1,0.3",
                activationEnergy = 0.52f,
                synapticWeight = 0.64f,
                firingCount = 7L,
                lastFiredAtMs = now - 40_000L
            )
        )
        val events = listOf(
            SynapticFiringEvent(
                sequenceNumber = 1L,
                timestampMs = now - 1_000L,
                type = SynapticEventType.FORWARD_PASS,
                expertLabel = "Coding",
                conceptLabel = "Jetpack Compose",
                activeNeurons = 48,
                totalNeurons = 64,
                confidence = 0.94f,
                synapticEnergy = 1.35f
            )
        )

        composeRule.setContent {
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(),
                    modelMetrics = null,
                    settings = SarahSettingsState(),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    hebbianNodes = nodes,
                    neuralLogEvents = events,
                    onFireNeuralProbe = { pulseFired = true },
                    onToggleCapability = { _, _, _, _ -> },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("synaptic_heatmap_card"))
        composeRule.onNodeWithTag("synaptic_heatmap_card").assertIsDisplayed()
        composeRule.onNodeWithTag("synaptic_heatmap_grid").assertIsDisplayed()
        composeRule.onNodeWithText("FOCUS: Jetpack Compose").assertIsDisplayed()

        composeRule.onNodeWithTag("heatmap_cell_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("heatmap_selected_inspector").assertIsDisplayed()
        composeRule.onNodeWithText("Tor Cryptography (Security)").assertIsDisplayed()

        composeRule.onNodeWithTag("heatmap_pulse_button").performClick()
        composeRule.waitForIdle()
        assertTrue(pulseFired)
    }

    @Test
    fun adminOpsScreen_neuralContextModeCard_togglesModesAndUpdatesTraitWeights() {
        val driver = com.example.ai.PersonalityDriver()
        var lastSelectedMode: com.example.ai.PersonalityContextMode? = null

        composeRule.setContent {
            val personalityState = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(driver.state.value)
            }
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(),
                    modelMetrics = null,
                    settings = SarahSettingsState(),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    personalityState = personalityState.value,
                    onSelectContextMode = { mode ->
                        lastSelectedMode = mode
                        driver.setContextMode(mode)
                        personalityState.value = driver.state.value
                    },
                    onToggleCapability = { _, _, _, _ -> },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("neural_context_mode_card"))
        composeRule.onNodeWithTag("neural_context_mode_card").assertIsDisplayed()
        composeRule.onNodeWithText("Sarah-Neural Context Mode").assertIsDisplayed()

        composeRule.onNodeWithTag("context_mode_ACADEMIC_RESEARCH").performClick()
        composeRule.waitForIdle()
        assertEquals(com.example.ai.PersonalityContextMode.ACADEMIC_RESEARCH, lastSelectedMode)
        composeRule.onNodeWithText("12%").assertIsDisplayed()

        composeRule.onNodeWithTag("context_mode_TECHNICAL_CODING").performClick()
        composeRule.waitForIdle()
        assertEquals(com.example.ai.PersonalityContextMode.TECHNICAL_CODING, lastSelectedMode)
        composeRule.onNodeWithText("28%").assertIsDisplayed()
        assertEquals(0.78f, driver.state.value.effectiveWeights.quickWit, 0.001f)
    }

    @Test
    fun voiceWaveformCanvas_rendersLiveAudioReadoutAndCanvasDuringListening() {
        composeRule.setContent {
            SarahTheme {
                com.example.ui.components.SarahVoiceWaveformCanvas(
                    isListening = true,
                    isProcessing = false,
                    rmsDb = 7.4f,
                    phase = VoicePhase.LISTENING,
                    compact = false
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sarah_voice_waveform_canvas").assertIsDisplayed()
        composeRule.onNodeWithText("Neural Audio Oscilloscope").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE AUDIO • 7.4 dB").assertIsDisplayed()
    }

    @Test
    fun sarahHubScreen_displaysSandboxedTerminalOutputInChat() {
        val dispatched = mutableListOf<String>()
        val terminalMsg = SarahChatMessage(
            id = "term_msg_1",
            isUser = false,
            text = "Ran `uname -a` inside the local sandbox. Clean exit (4ms) — here's the raw readout:",
            expert = CognitiveExpert.CODING_GITHUB,
            confidence = 0.99f,
            toolTraces = listOf("Sandbox Terminal", "EXIT 0"),
            latencyMs = 4L,
            terminalBlock = com.example.ai.TerminalExecutionBlock(
                command = "uname -a",
                output = "Linux Pixel Android/14 (API 34) arm64-v8a [sandbox]",
                exitCode = 0,
                durationMs = 4L,
                workingDir = "/sandbox"
            )
        )

        val historyMsgs = listOf(
            SarahChatMessage(id = "m1", isUser = true, text = "Hey Sarah"),
            SarahChatMessage(id = "m2", isUser = true, text = "!uname -a"),
            terminalMsg
        )

        composeRule.setContent {
            SarahTheme {
                SarahHubScreen(
                    messages = historyMsgs,
                    isGenerating = false,
                    streamingText = "",
                    activeTraces = emptyList(),
                    modelMetrics = null,
                    isOnline = true,
                    unreadNoticesCount = 0,
                    settings = SarahSettingsState(),
                    onSendMessage = { prompt, _, _, _ -> dispatched.add(prompt) },
                    onFeedback = { _, _ -> },
                    onToggleVoiceAutoSpeak = {},
                    onOpenNotices = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_terminal_output_block").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_terminal_stdout").assertIsDisplayed()
        composeRule.onNodeWithText("$ uname -a").assertIsDisplayed()
        composeRule.onNodeWithText("Linux Pixel Android/14 (API 34) arm64-v8a [sandbox]").assertIsDisplayed()

        // Open the inline Sandboxed Terminal quick-launch drawer and tap `!uname -a`
        composeRule.onNodeWithTag("chat_sandbox_terminal_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_sandbox_terminal_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("sandbox_chip_uname").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("!uname -a"), dispatched)
    }

    @Test
    fun adminOpsScreen_localOnlyPrivacyToggle_switchesAndUpdatesBadge() {
        val toggledStates = mutableListOf<Boolean>()
        composeRule.setContent {
            val localOnly = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(false)
            }
            SarahTheme {
                AdminOpsScreen(
                    userEmail = "operator@sarah.ai",
                    telemetry = SystemTelemetryState(),
                    modelMetrics = null,
                    settings = SarahSettingsState(localOnlyMode = localOnly.value),
                    incidents = emptyList(),
                    auditLogs = emptyList(),
                    onToggleCapability = { _, _, _, _ -> },
                    onToggleLocalOnlyMode = { enabled ->
                        localOnly.value = enabled
                        toggledStates.add(enabled)
                    },
                    onResolveIncident = { _, _ -> },
                    onRunRecovery = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_ops_list").performScrollToNode(hasTestTag("local_only_mode_card"))
        composeRule.onNodeWithTag("local_only_mode_card").assertIsDisplayed()
        composeRule.onNodeWithText("Local-Only Privacy Mode").assertIsDisplayed()
        composeRule.onNodeWithText("CLOUD SYNC").assertIsDisplayed()

        composeRule.onNodeWithTag("local_only_mode_switch").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("LOCAL-ONLY").assertIsDisplayed()
        assertEquals(listOf(true), toggledStates)

        composeRule.onNodeWithTag("local_only_mode_switch").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("CLOUD SYNC").assertIsDisplayed()
        assertEquals(listOf(true, false), toggledStates)
    }

    @Test
    fun sarahHubScreen_ownerAdminButton_visibleOnlyForOwner() {
        var adminOpened = false
        val isOwner = androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            SarahTheme {
                SarahHubScreen(
                    messages = emptyList(),
                    isGenerating = false,
                    streamingText = "",
                    activeTraces = emptyList(),
                    modelMetrics = null,
                    isOnline = true,
                    unreadNoticesCount = 0,
                    settings = SarahSettingsState(),
                    isOwnerAdmin = isOwner.value,
                    userDisplayName = if (isOwner.value) "Abdessamad Naboulsi" else "Guest User",
                    onOpenOwnerAdmin = { adminOpened = true },
                    onSendMessage = { _, _, _, _ -> },
                    onFeedback = { _, _ -> },
                    onToggleVoiceAutoSpeak = {},
                    onOpenNotices = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sarah_welcome_hero").assertIsDisplayed()
        composeRule.onNodeWithTag("owner_admin_button").assertDoesNotExist()

        isOwner.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Hey Abdessamad").assertIsDisplayed()
        composeRule.onNodeWithTag("owner_admin_button").assertIsDisplayed()
        composeRule.onNodeWithTag("owner_admin_button").performClick()
        composeRule.waitForIdle()
        assertTrue(adminOpened)
    }

    @Test
    fun sarahHubScreen_activeVoiceListening_displaysPulseOverlayAndBanner() {
        val voiceState = androidx.compose.runtime.mutableStateOf(
            VoiceInteractionState(phase = VoicePhase.IDLE, isListening = false)
        )
        composeRule.setContent {
            SarahTheme {
                SarahHubScreen(
                    messages = emptyList(),
                    isGenerating = false,
                    streamingText = "",
                    activeTraces = emptyList(),
                    modelMetrics = null,
                    isOnline = true,
                    unreadNoticesCount = 0,
                    settings = SarahSettingsState(),
                    voiceState = voiceState.value,
                    onSendMessage = { _, _, _, _ -> },
                    onFeedback = { _, _ -> },
                    onToggleVoiceAutoSpeak = {},
                    onOpenNotices = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_listening_pulse_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("voice_listening_status_banner").assertDoesNotExist()

        voiceState.value = VoiceInteractionState(
            phase = VoicePhase.LISTENING,
            isListening = true,
            rmsDb = 6.2f,
            partialTranscript = "show my memory"
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("voice_listening_pulse_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_listening_status_banner").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE MIC").assertIsDisplayed()
        composeRule.onNodeWithText("Listening: \"show my memory\"").assertIsDisplayed()
    }

    @Test
    fun adminOpsScreen_quantumMetricsSection_rendersBlochAndTriggersActions() {
        var pruneClicked = false
        var collapseClicked = false
        var trainClicked = false
        val qSnapshot = com.example.ai.quantum.QuantumDiagnosticsSnapshot(
            superpositionIndex = 0.62,
            siHistory = listOf(0.45f, 0.54f, 0.62f),
            topBlochQubits = listOf(
                com.example.ai.quantum.BlochQubitPoint(
                    nodeId = "q1",
                    label = "Kotlin Coroutines",
                    domain = "Tech",
                    alpha = 0.62,
                    beta = 0.78,
                    blochTheta = 1.80,
                    blochPhi = 0.90,
                    probabilityZero = 0.3844,
                    probabilityOne = 0.6156
                )
            ),
            entanglementCount = 1,
            entanglementDensity = 0.50f,
            pruningEventsCount = 2,
            trainingStepsCount = 4L,
            activeEntanglements = listOf(
                com.example.data.local.EntangleEntity(
                    id = "e1",
                    nodeAId = "q1",
                    nodeBId = "q2",
                    correlationCoeff = 0.78,
                    contextLabelA = "Tech",
                    contextLabelB = "Sarcasm"
                )
            )
        )

        composeRule.setContent {
            SarahTheme {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    com.example.ui.components.QuantumMetricsSection(
                        snapshot = qSnapshot,
                        onRunQuantumPrune = { pruneClicked = true },
                        onCollapseEntanglement = { collapseClicked = true },
                        onRunQuantumTrainStep = { trainClicked = true }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quantum_metrics_card").assertIsDisplayed()
        composeRule.onNodeWithText("Quantum-Neural Diagnostics").assertIsDisplayed()
        composeRule.onNodeWithText("SI 0.62").assertIsDisplayed()
        composeRule.onNodeWithTag("bloch_sphere_view").assertExists()
        composeRule.onNodeWithTag("entangle_heatmap_card").assertExists()
        composeRule.onNodeWithText("Tech ↔ Sarcasm").assertExists()

        composeRule.onNodeWithTag("quantum_run_prune_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("quantum_collapse_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("quantum_train_step_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(pruneClicked)
        assertTrue(collapseClicked)
        assertTrue(trainClicked)
    }
}




