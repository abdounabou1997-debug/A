package com.example.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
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
class NeuralLogStreamTest {

    private lateinit var context: Context
    private lateinit var installer: SarahModelInstaller
    private lateinit var logStream: NeuralLogStream

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        logStream = NeuralLogStream(maxEntries = 32)
    }

    @After
    fun tearDown() {
        installer.modelDir.deleteRecursively()
    }

    @Test
    fun sarahNeuralEngine_emitsRealTimeSynapticFiringEventsAcrossPipelineOperations() = runBlocking {
        val engine = SarahNeuralEngine(
            installer = installer,
            neuralLogStream = logStream
        )

        val liveCollected = async(start = CoroutineStart.UNDISPATCHED) {
            engine.observeSynapticStream().take(4).toList()
        }

        engine.ensureInitialized()
        engine.processInput("analyze kotlin coroutines github repository")
        engine.updateWeights("analyze kotlin coroutines github repository", CognitiveExpert.CODING_GITHUB, positive = true)
        engine.triggerHebbianLearning("structured concurrency coroutine scope", CognitiveExpert.CODING_GITHUB, reward = 0.9f)

        val streamed = liveCollected.await()
        assertEquals(4, streamed.size)
        assertTrue(streamed.any { it.type == SynapticEventType.SYSTEM })
        assertTrue(streamed.any { it.type == SynapticEventType.FORWARD_PASS && it.activeNeurons > 0 })
        assertTrue(streamed.any { it.type == SynapticEventType.LTP_REINFORCE })
        assertTrue(streamed.any { it.type == SynapticEventType.HEBBIAN_OJA })

        val snapshot = engine.observeSynapticLog().value
        assertEquals(4, snapshot.size)
        // Newest-first ring ordering
        assertEquals(SynapticEventType.HEBBIAN_OJA, snapshot.first().type)

        engine.clearSynapticLog()
        assertTrue(engine.observeSynapticLog().value.isEmpty())
    }
}
