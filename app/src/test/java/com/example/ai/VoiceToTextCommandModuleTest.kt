package com.example.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VoiceToTextCommandModuleTest {

    @Test
    fun resolveSpokenCommand_mapsNaturalLanguageAndWakePrefixToCanonicalCommands() {
        assertEquals(
            "health check" to VoiceCommandCategory.ENGINE_CONTROL,
            VoiceToTextCommandModule.resolveSpokenCommand("Hey Sarah, run health check")
        )
        assertEquals(
            "tensors" to VoiceCommandCategory.ENGINE_CONTROL,
            VoiceToTextCommandModule.resolveSpokenCommand("Sarah inspect tensors")
        )
        assertEquals(
            "prune" to VoiceCommandCategory.ENGINE_CONTROL,
            VoiceToTextCommandModule.resolveSpokenCommand("prune weights now")
        )
        assertEquals(
            "flush sync" to VoiceCommandCategory.SYNC_BACKUP,
            VoiceToTextCommandModule.resolveSpokenCommand("ok sarah sync firestore")
        )
        assertEquals(
            "ask explain kotlin coroutines" to VoiceCommandCategory.NEURAL_QUERY,
            VoiceToTextCommandModule.resolveSpokenCommand("Sarah explain kotlin coroutines")
        )
    }

    @Test
    fun processSpokenTranscript_pipesIntoSarahNeuralEngineV1AndDispatchesCommand() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        val engine = SarahNeuralEngineV1(installer = installer)
        engine.ensureInitialized()

        val dispatched = mutableListOf<String>()
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val module = VoiceToTextCommandModule(
            context = context,
            neuralEngine = engine,
            scope = testScope,
            onDispatchCommand = { dispatched.add(it) }
        )

        try {
            val res1 = module.processSpokenTranscript("Hey Sarah run health check", 0.96f)
            assertNotNull(res1)
            assertEquals("health check", res1!!.resolvedCommand)
            assertEquals(VoiceCommandCategory.ENGINE_CONTROL, res1.category)
            assertTrue(res1.autoExecuted)
            assertEquals(listOf("health check"), dispatched)
            assertEquals(1L, module.state.value.totalVoiceCommands)

            // Disable auto-execute and verify transcript is still piped through Sarah-Neural v1 without auto-dispatch
            module.toggleAutoExecute()
            assertFalse(module.state.value.autoExecute)

            val res2 = module.processSpokenTranscript("analyze coroutine dispatchers", 0.92f)
            assertNotNull(res2)
            assertEquals("ask analyze coroutine dispatchers", res2!!.resolvedCommand)
            assertEquals(VoiceCommandCategory.NEURAL_QUERY, res2.category)
            assertFalse(res2.autoExecuted)
            assertEquals(listOf("health check"), dispatched)
            assertEquals(2L, module.state.value.totalVoiceCommands)
        } finally {
            module.release()
            testScope.cancel()
        }
    }
}
