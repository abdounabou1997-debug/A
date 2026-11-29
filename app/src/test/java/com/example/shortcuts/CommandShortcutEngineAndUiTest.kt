package com.example.shortcuts

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.SarahCognitiveOrchestrator
import com.example.ai.SarahConversationalAction
import com.example.ai.SarahConversationalRouter
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngine
import com.example.ai.SarahStreamUpdate
import com.example.ai.VoiceToTextCommandModule
import com.example.appscli.AppsCliExecutionOutcome
import com.example.appscli.AppsCliResponse
import com.example.core.security.SarahPreferences
import com.example.data.cloud.CloudActivationStateDoc
import com.example.data.cloud.CloudCommandShortcutDoc
import com.example.data.cloud.CloudControllerProfileDoc
import com.example.data.cloud.CloudEvolutionDoc
import com.example.data.cloud.CloudHebbianNodeDoc
import com.example.data.cloud.CloudMemoryDoc
import com.example.data.cloud.CloudNeuralAssociationDoc
import com.example.data.cloud.CloudSkillDoc
import com.example.data.cloud.CloudWeightMatrixDoc
import com.example.data.cloud.SarahCloudRepository
import com.example.data.cloud.SarahCloudSyncGateway
import com.example.data.local.SarahDatabase
import com.example.ui.screens.CommandShortcutScreen
import com.example.ui.theme.SarahTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommandShortcutEngineAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: SarahDatabase
    private lateinit var syncManager: CommandShortcutSyncManager
    private lateinit var engine: CommandShortcutEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        syncManager = CommandShortcutSyncManager(db.commandShortcutDao(), FakeCloudGateway())
        engine = CommandShortcutEngine(syncManager)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun roomPersistenceAndTriggerMatchingWorkAcrossWakePrefixesAndAliases() = runBlocking {
        val userId = "test_user_shortcuts"
        val seeded = syncManager.ensureSeeded(userId)
        assertTrue(seeded.size >= 4)

        val custom = CommandShortcut(
            id = "sc_custom_1",
            userId = userId,
            name = "Focus Checkup",
            triggerPhrase = "focus mode check",
            aliases = listOf("run my focus check", "workspace check"),
            category = ShortcutCategory.PRODUCTIVITY,
            description = "Checks system health and reads active screen",
            steps = listOf(
                ShortcutStep(kind = ShortcutStepKind.TERMINAL, command = "health check", label = "Health Check"),
                ShortcutStep(kind = ShortcutStepKind.DELAY, command = "120", label = "Short Wait"),
                ShortcutStep(kind = ShortcutStepKind.APPS_CLI, command = "screen read", label = "Read Screen")
            )
        )
        syncManager.saveShortcut(custom)

        val stored = syncManager.getShortcutsSnapshot(userId)
        val restored = stored.firstOrNull { it.id == "sc_custom_1" }
        assertNotNull(restored)
        assertEquals(3, restored!!.steps.size)
        assertEquals("focus mode check", restored.triggerPhrase)

        assertEquals("sc_custom_1", CommandShortcutEngine.matchShortcut("Hey Sarah, focus mode check", stored)?.id)
        assertEquals("sc_custom_1", CommandShortcutEngine.matchShortcut("Sarah, please run workspace check!", stored)?.id)

        // Disabled shortcut must not trigger
        syncManager.setEnabled(userId, "sc_custom_1", false)
        val afterDisable = syncManager.getShortcutsSnapshot(userId)
        assertNull(CommandShortcutEngine.matchShortcut("Hey Sarah, focus mode check", afterDisable))
    }

    @Test
    fun chainExecutionRunsSequentialStepsAndHandlesSafetyPauseResumeAndSecureBlock() = runBlocking {
        val userId = "test_user_exec"
        val auditActions = mutableListOf<Pair<String, String>>()
        val dispatches = mutableListOf<String>()

        val chainedWithSensitive = CommandShortcut(
            id = "sc_chain_confirm",
            userId = userId,
            name = "Open & Send Flow",
            triggerPhrase = "send check",
            steps = listOf(
                ShortcutStep(kind = ShortcutStepKind.TERMINAL, command = "status", label = "System Status"),
                ShortcutStep(kind = ShortcutStepKind.APPS_CLI, command = "apps intent gmail send", label = "Send Email"),
                ShortcutStep(kind = ShortcutStepKind.SARAH_ASK, command = "Confirm completion", label = "Summary")
            )
        )
        syncManager.saveShortcut(chainedWithSensitive)

        val env = ShortcutExecutionEnvironment(
            executeAppsCli = { cmd, confirmed ->
                dispatches.add("$cmd|confirmed=$confirmed")
                if (cmd.contains("secure")) {
                    AppsCliExecutionOutcome(
                        response = AppsCliResponse(ok = false, error = "Secure screen blocked"),
                        exitCode = 2,
                        humanText = "Blocked on banking screen",
                        blockedSecureScreen = true
                    )
                } else if (!confirmed && cmd.contains("send")) {
                    AppsCliExecutionOutcome(
                        response = AppsCliResponse(ok = false, error = "CONFIRM_REQUIRED"),
                        exitCode = 3,
                        humanText = "Confirm before sending",
                        requiresConfirmation = true,
                        pendingConfirmationCommand = cmd,
                        confirmationSummary = "Send Gmail message",
                        confirmationRiskNote = "Outgoing message requires user confirmation."
                    )
                } else {
                    AppsCliExecutionOutcome(
                        response = AppsCliResponse(ok = true, data = cmd),
                        exitCode = 0,
                        humanText = "Dispatched $cmd"
                    )
                }
            },
            dispatchLaunchIntent = { _: Intent, _: String, _: String? -> },
            executeTerminal = { _, cmd -> "Terminal OK: $cmd" to 0 },
            executeAskSarah = { _, prompt -> "Sarah reply to $prompt" },
            setLocalOnlyMode = {},
            recordAudit = { _, action, pipeline, _, _, _ -> auditActions.add(pipeline to action) }
        )

        val paused = engine.executeShortcut(userId, chainedWithSensitive, env, viaVoice = true)
        assertEquals(ShortcutExecutionStatus.PAUSED_CONFIRMATION, paused.status)
        assertEquals(2, paused.stepOutcomes.size)
        assertEquals(ShortcutStepStatus.CONFIRM_NEEDED, paused.stepOutcomes.last().status)

        // Now approve and resume remaining steps
        val resumed = engine.approveAndResumePending(userId, env)
        assertNotNull(resumed)
        assertEquals(ShortcutExecutionStatus.COMPLETED, resumed!!.status)
        assertEquals(3, resumed.stepOutcomes.size)
        assertTrue(resumed.stepOutcomes.all { it.status == ShortcutStepStatus.SUCCESS })
        assertTrue(dispatches.any { it.contains("confirmed=true") })
        assertTrue(auditActions.any { it.first == "VOICE" && it.second == "SHORTCUT_CHAIN_RUN" })

        val updated = syncManager.getShortcutsSnapshot(userId).first { it.id == "sc_chain_confirm" }
        assertEquals(1L, updated.runCount)

        // Secure screen must halt chain immediately with BLOCKED
        val blockedChain = CommandShortcut(
            id = "sc_chain_blocked",
            userId = userId,
            name = "Secure Guard Test",
            triggerPhrase = "secure test",
            steps = listOf(
                ShortcutStep(kind = ShortcutStepKind.APPS_CLI, command = "screen read secure", label = "Blocked Screen"),
                ShortcutStep(kind = ShortcutStepKind.TERMINAL, command = "status", label = "Should Never Run")
            )
        )
        val blockedResult = engine.executeShortcut(userId, blockedChain, env, viaVoice = false)
        assertEquals(ShortcutExecutionStatus.BLOCKED, blockedResult.status)
        assertEquals(1, blockedResult.stepOutcomes.size)
        assertEquals(ShortcutStepStatus.BLOCKED, blockedResult.stepOutcomes.first().status)
    }

    @Test
    fun orchestratorRouterAndVoiceModuleIntegrateCommandShortcutsEndToEnd() = runBlocking {
        assertEquals(SarahConversationalAction.OpenShortcuts, SarahConversationalRouter.detectAction("open command shortcuts"))
        assertEquals(SarahConversationalAction.OpenShortcuts, SarahConversationalRouter.detectAction("manage shortcuts"))

        val userId = "orch_shortcut_user"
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
        val prefs = SarahPreferences(context)
        val installer = SarahModelInstaller(context)
        val orchestrator = SarahCognitiveOrchestrator(
            context = context,
            db = db,
            cloud = SarahCloudRepository(context),
            prefs = prefs,
            installer = installer
        )
        orchestrator.neuralEngine.ensureInitialized()
        orchestrator.bootstrapForUser(userId)

        val fastMacro = CommandShortcut(
            id = "sc_orch_macro",
            userId = userId,
            name = "Diagnostics Combo",
            triggerPhrase = "system combo",
            steps = listOf(
                ShortcutStep(kind = ShortcutStepKind.TERMINAL, command = "status", label = "Status"),
                ShortcutStep(kind = ShortcutStepKind.TERMINAL, command = "audit tail", label = "Audit Tail")
            )
        )
        orchestrator.shortcutSyncManager.saveShortcut(fastMacro)

        // 1. Trigger directly inside conversational chat / hands-free voice
        val updates = mutableListOf<SarahStreamUpdate>()
        orchestrator.respondStreaming(userId, "Hey Sarah, system combo", viaVoice = true).collect { updates.add(it) }
        val complete = updates.filterIsInstance<SarahStreamUpdate.Complete>().lastOrNull()
        assertNotNull(complete)
        assertTrue(complete!!.message.text.contains("Diagnostics Combo"))
        assertTrue(complete.message.text.contains("[OK]"))

        // 2. Trigger via terminal CLI
        val (listOut, listCode) = orchestrator.executeTerminalCommand(userId, "shortcut list")
        assertEquals(0, listCode)
        assertTrue(listOut.contains("Diagnostics Combo"))

        val (runOut, runCode) = orchestrator.executeTerminalCommand(userId, "shortcut run system combo")
        assertEquals(0, runCode)
        assertTrue(runOut.contains("Completed 'Diagnostics Combo'"))

        // 3. VoiceToTextCommandModule resolves spoken trigger into shortcut run command
        val dispatched = mutableListOf<String>()
        val voiceModule = VoiceToTextCommandModule(
            context = context,
            neuralEngine = orchestrator.neuralEngine,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            onDispatchCommand = { dispatched.add(it) },
            shortcutTriggerResolver = { transcript ->
                val list = runBlocking { orchestrator.shortcutSyncManager.getShortcutsSnapshot(userId) }
                CommandShortcutEngine.matchShortcut(transcript, list)?.let { "shortcut run ${it.id}" }
            }
        )
        val resolution = voiceModule.processSpokenTranscript("Sarah, system combo")
        assertNotNull(resolution)
        assertEquals("shortcut run sc_orch_macro", resolution!!.resolvedCommand)
        assertTrue(dispatched.contains("shortcut run sc_orch_macro"))
        voiceModule.release()

        // Verify persisted audit entries use firestore.rules allowlisted pipelines only
        val audits = db.opsDao().observeAuditLogs(userId).first()
        assertTrue(audits.any { it.action == "SHORTCUT_CHAIN_RUN" && it.pipeline in setOf("VOICE", "TERMINAL") })
    }

    @Test
    fun composeUiCreatesMultiStepShortcutAndDisplaysLiveExecutionMonitor() {
        val shortcutsState = mutableStateListOf<CommandShortcut>()
        val execState = mutableStateOf(ShortcutExecutionState())

        composeRule.setContent {
            SarahTheme {
                CommandShortcutScreen(
                    userId = "ui_user",
                    shortcuts = shortcutsState,
                    executionState = execState.value,
                    isLocalOnly = false,
                    isOnline = true,
                    onRunShortcut = { id ->
                        val target = shortcutsState.first { it.id == id }
                        execState.value = ShortcutExecutionState(
                            status = ShortcutExecutionStatus.COMPLETED,
                            shortcutId = target.id,
                            shortcutName = target.name,
                            triggerMatched = target.triggerPhrase,
                            totalSteps = target.steps.size,
                            stepOutcomes = target.steps.mapIndexed { idx, s ->
                                ShortcutStepOutcome(
                                    stepIndex = idx,
                                    step = s,
                                    status = ShortcutStepStatus.SUCCESS,
                                    output = "Executed ${s.command}",
                                    durationMs = 12L
                                )
                            },
                            summaryMessage = "Completed '${target.name}' (${target.steps.size}/${target.steps.size} steps)."
                        )
                    },
                    onRunVoiceTriggerPhrase = {},
                    onApprovePausedShortcut = {},
                    onCancelPausedShortcut = {},
                    onDismissExecutionMonitor = { execState.value = ShortcutExecutionState() },
                    onToggleShortcutEnabled = { _, _ -> },
                    onSaveShortcut = { saved -> shortcutsState.add(saved) },
                    onDuplicateShortcut = {},
                    onDeleteShortcut = {},
                    onAddStarterTemplate = {},
                    onSyncCloud = {}
                )
            }
        }

        // Open Shortcut Chain Builder
        composeRule.onNodeWithTag("new_shortcut_button").performClick()
        composeRule.onNodeWithTag("shortcut_editor_dialog").assertIsDisplayed()

        // Fill Name & Trigger
        composeRule.onNodeWithTag("shortcut_name_input").performScrollTo().performTextInput("Evening Brief")
        composeRule.onNodeWithTag("shortcut_trigger_input").performScrollTo().performTextInput("evening brief")

        // Append two chained steps
        composeRule.onNodeWithTag("new_step_command_input").performScrollTo().performTextInput("notifications list")
        composeRule.onNodeWithTag("add_shortcut_step_button").performScrollTo().performClick()

        composeRule.onNodeWithTag("new_step_command_input").performScrollTo().performTextInput("screen read")
        composeRule.onNodeWithTag("add_shortcut_step_button").performScrollTo().performClick()

        // Save shortcut
        composeRule.onNodeWithTag("save_shortcut_button").performScrollTo().performClick()
        assertEquals(1, shortcutsState.size)
        val createdId = shortcutsState.first().id

        // Trigger execution from the UI card and verify monitor card displays step outcomes
        composeRule.onNodeWithTag("run_shortcut_$createdId").performScrollTo().performClick()
        composeRule.onNodeWithTag("shortcut_execution_monitor_card").assertIsDisplayed()
        composeRule.onNodeWithText("Executed notifications list").assertIsDisplayed()
        composeRule.onNodeWithText("Executed screen read").assertIsDisplayed()
    }

    private class FakeCloudGateway : SarahCloudSyncGateway {
        override suspend fun createMemory(
            memoryId: String,
            content: String,
            source: String,
            tags: List<String>,
            importance: Double,
            syncedFromLocal: Boolean
        ) = memoryId

        override suspend fun listMemoriesOnce(limitCount: Long): List<CloudMemoryDoc> = emptyList()
        override suspend fun upsertSkill(
            skillId: String,
            name: String,
            domain: String,
            proficiency: Double,
            usageCount: Long,
            promptTemplate: String,
            version: Long
        ) {}
        override suspend fun createEvolution(
            evolutionId: String,
            title: String,
            moduleName: String,
            rationale: String,
            proposedDiff: String,
            status: String
        ) = evolutionId
        override suspend fun appendAuditLog(
            logId: String,
            action: String,
            pipeline: String,
            detail: String,
            status: String,
            latencyMs: Long,
            integrityHash: String
        ) = logId
        override suspend fun listHebbianNodesOnce(limitCount: Long): List<CloudHebbianNodeDoc> = emptyList()
        override suspend fun upsertHebbianNode(
            nodeId: String,
            conceptLabel: String,
            domain: String,
            source: String,
            vector64Csv: String,
            activationEnergy: Double,
            synapticWeight: Double,
            firingCount: Long,
            cumulativeReward: Double,
            clientUpdatedAtMs: Long
        ) {}
        override suspend fun listSkillsOnce(limitCount: Long): List<CloudSkillDoc> = emptyList()
        override suspend fun listEvolutionsOnce(limitCount: Long): List<CloudEvolutionDoc> = emptyList()
        override suspend fun updateEvolutionStatus(evolutionId: String, status: String) {}
        override suspend fun listNeuralAssociationsOnce(limitCount: Long): List<CloudNeuralAssociationDoc> = emptyList()
        override suspend fun upsertNeuralAssociation(doc: CloudNeuralAssociationDoc) {}
        override suspend fun listActivationStatesOnce(limitCount: Long): List<CloudActivationStateDoc> = emptyList()
        override suspend fun upsertActivationState(doc: CloudActivationStateDoc) {}
        override suspend fun listWeightMatricesOnce(): List<CloudWeightMatrixDoc> = emptyList()
        override suspend fun getWeightMatrixById(matrixId: String): CloudWeightMatrixDoc? = null
        override suspend fun upsertWeightMatrix(doc: CloudWeightMatrixDoc) {}
        override suspend fun listControllerProfilesOnce(limitCount: Long): List<CloudControllerProfileDoc> = emptyList()
        override suspend fun upsertControllerProfile(doc: CloudControllerProfileDoc) {}
        override suspend fun deleteControllerProfile(profileId: String) {}
        override suspend fun listCommandShortcutsOnce(limitCount: Long): List<CloudCommandShortcutDoc> = emptyList()
        override suspend fun upsertCommandShortcut(doc: CloudCommandShortcutDoc) {}
        override suspend fun deleteCommandShortcut(shortcutId: String) {}
    }
}
