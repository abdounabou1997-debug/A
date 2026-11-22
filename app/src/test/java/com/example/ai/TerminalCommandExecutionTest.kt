package com.example.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.SarahPreferences
import com.example.data.cloud.SarahCloudRepository
import com.example.data.local.SarahDatabase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TerminalCommandExecutionTest {

    private lateinit var context: Context
    private lateinit var db: SarahDatabase
    private lateinit var prefs: SarahPreferences
    private lateinit var installer: SarahModelInstaller
    private lateinit var orchestrator: SarahCognitiveOrchestrator
    private val userId = "u_terminal_test"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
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
        db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SarahPreferences(context)
        installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        orchestrator = SarahCognitiveOrchestrator(
            context = context,
            db = db,
            cloud = SarahCloudRepository(context),
            prefs = prefs,
            installer = installer
        )
    }

    @After
    fun tearDown() {
        db.close()
        installer.modelDir.deleteRecursively()
    }

    @Test
    fun terminalCommands_tensorsHealthCheckAndWeightReset_executeEndToEnd() = runBlocking {
        orchestrator.bootstrapForUser(userId)
        orchestrator.neuralEngine.updateWeights(
            input = "inspect kotlin neural architecture weights",
            targetExpert = CognitiveExpert.CODING_GITHUB,
            positive = true
        )
        orchestrator.neuralEngine.processInput("analyze kotlin coroutines and hebbian synapses")

        val (helpOut, helpCode) = orchestrator.executeTerminalCommand(userId, "help")
        assertEquals(0, helpCode)
        assertTrue(helpOut.contains("health check"))
        assertTrue(helpOut.contains("tensors [slice]"))
        assertTrue(helpOut.contains("weight reset"))

        val (tensorsOut, tensorsCode) = orchestrator.executeTerminalCommand(userId, "tensors")
        assertEquals(0, tensorsCode)
        assertTrue(tensorsOut.contains("Internal State Tensors"))
        assertTrue(tensorsOut.contains("mlp_core"))
        assertTrue(tensorsOut.contains("Hidden ReLU"))
        assertTrue(tensorsOut.contains("Softmax Probs"))
        assertTrue(tensorsOut.contains("HebbianLatent"))
        assertTrue(tensorsOut.contains("EligibilityTr"))

        val (sliceOut, sliceCode) = orchestrator.executeTerminalCommand(userId, "tensors relu")
        assertEquals(0, sliceCode)
        assertTrue(sliceOut.contains("Hidden ReLU"))

        val (healthOut, healthCode) = orchestrator.executeTerminalCommand(userId, "health check")
        assertEquals(0, healthCode)
        assertTrue(healthOut.contains("HEALTHY"))
        assertTrue(healthOut.contains("Disk Storage CRC-32"))
        assertTrue(healthOut.contains("Room Persistence"))
        assertTrue(healthOut.contains("Tensor Numerical Check"))
        assertTrue(healthOut.contains("Engine Liveness Probe"))

        val (resetOut, resetCode) = orchestrator.executeTerminalCommand(userId, "weight reset")
        assertEquals(0, resetCode)
        assertTrue(resetOut.contains("Manual Weight Reset Complete"))
        assertTrue(resetOut.contains("CRC-32=true"))
    }
}
