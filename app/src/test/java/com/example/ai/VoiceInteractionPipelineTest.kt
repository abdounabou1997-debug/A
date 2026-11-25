package com.example.ai

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.v2.NetworkGate
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceInteractionPipelineTest {

    private lateinit var app: Application
    private lateinit var db: SarahDatabase
    private lateinit var installer: SarahModelInstaller
    private lateinit var engine: SarahNeuralEngine

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        installer = SarahModelInstaller(app).also { it.modelDir.deleteRecursively() }
        engine = SarahNeuralEngineV1(
            installer = installer,
            neuralRepository = NeuralStateRepository(db.neuralStateDao())
        )
        runBlocking {
            engine.ensureInitialized(forceWarmup = true)
        }
    }

    @After
    fun tearDown() {
        NetworkGate.shared.resetForTests()
        db.close()
        installer.modelDir.deleteRecursively()
    }

    @Test
    fun startListening_withoutRecordAudioPermission_updatesErrorStateAndReturnsFalse() {
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val fakeClient = FakeSpeechRecognizerClient(available = true)
        val pipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { fakeClient }
        )

        val started = pipeline.startListening()
        assertFalse(started)
        assertEquals(VoicePhase.ERROR, pipeline.state.value.phase)
        assertEquals(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, pipeline.state.value.lastErrorCode)
        assertFalse(fakeClient.startCalled)

        pipeline.shutdown()
        scope.cancel()
    }

    @Test
    fun startListening_unavailableSpeechService_marksUnavailableGracefully() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val fakeClient = FakeSpeechRecognizerClient(available = false)
        val pipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { fakeClient }
        )

        val started = pipeline.startListening()
        assertFalse(started)
        assertFalse(pipeline.state.value.isAvailable)
        assertEquals(VoicePhase.UNAVAILABLE, pipeline.state.value.phase)
        assertFalse(fakeClient.startCalled)

        pipeline.shutdown()
        scope.cancel()
    }

    @Test
    fun recognitionListenerLifecycle_capturesSpeechAndRoutesIntoSarahNeuralEngine() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val fakeClient = FakeSpeechRecognizerClient(available = true)
        val pipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { fakeClient }
        )

        val hebbBefore = engine.getHebbianTelemetry().stepsTotal
        val utteranceDeferred = CompletableDeferred<VoiceUtteranceResult>()

        val started = pipeline.startListening { utterance ->
            utteranceDeferred.complete(utterance)
        }
        assertTrue(started)
        assertTrue(fakeClient.startCalled)
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, fakeClient.lastIntent?.action)
        assertEquals(true, fakeClient.lastIntent?.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))

        val listener = fakeClient.listener!!
        listener.onReadyForSpeech(Bundle())
        assertEquals(VoicePhase.READY, pipeline.state.value.phase)
        assertTrue(pipeline.state.value.isListening)

        listener.onBeginningOfSpeech()
        assertEquals(VoicePhase.LISTENING, pipeline.state.value.phase)

        listener.onRmsChanged(7.25f)
        assertEquals(7.25f, pipeline.state.value.rmsDb, 0.001f)

        val partialBundle = Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("Calculate 12"))
        }
        listener.onPartialResults(partialBundle)
        assertEquals("Calculate 12", pipeline.state.value.partialTranscript)

        val finalBundle = Bundle().apply {
            putStringArrayList(
                SpeechRecognizer.RESULTS_RECOGNITION,
                arrayListOf("Calculate 12 * 8", "Calculate 12 plus 8")
            )
            putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, floatArrayOf(0.95f, 0.42f))
        }
        listener.onResults(finalBundle)

        val utterance = withTimeout(5000L) { utteranceDeferred.await() }
        assertEquals("Calculate 12 * 8", utterance.transcript)
        assertEquals(0.95f, utterance.recognitionConfidence, 0.001f)
        assertEquals(listOf("Calculate 12 plus 8"), utterance.alternatives)
        assertEquals("96", utterance.inference.mathResult)
        assertEquals(CognitiveExpert.MATH_LOGIC, utterance.inference.expert)
        assertTrue(utterance.hebbianUpdated)
        assertTrue(utterance.hebbianStepsTotal > hebbBefore)

        val st = pipeline.state.value
        assertEquals(VoicePhase.COMPLETED, st.phase)
        assertFalse(st.isListening)
        assertFalse(st.isProcessing)
        assertEquals(1L, st.utterancesProcessed)
        assertEquals(1L, st.hebbianConsolidations)
        assertEquals(utterance, st.latestResult)

        pipeline.shutdown()
        assertTrue(fakeClient.destroyed)
        scope.cancel()
    }

    @Test
    fun processTranscript_distillsVoiceKnowledgeTriplesAndRejectsBlankInput() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val pipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { FakeSpeechRecognizerClient(available = true) }
        )

        val blankErr = runCatching { pipeline.processTranscript("   \n  ") }
        assertTrue(blankErr.isFailure)

        val res = pipeline.processTranscript(
            transcript = "Voice assistant uses local neural weights for fast inference.",
            recognitionConfidence = 0.91f
        )
        assertEquals("Voice assistant uses local neural weights for fast inference.", res.transcript)
        assertTrue(res.triplesLearned >= 1)
        assertTrue(res.hebbianUpdated)
        assertNotNull(res.inference)

        val learnedTriples = engine.getKnowledgeTriples()
        assertTrue(learnedTriples.any { it.subject == "voice assistant" && it.predicate == "uses" })

        pipeline.shutdown()
        scope.cancel()
    }

    @Test
    fun recognitionListenerOnError_updatesErrorCodeAndStopsListening() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val fakeClient = FakeSpeechRecognizerClient(available = true)
        val pipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { fakeClient }
        )

        pipeline.recognitionListener.onReadyForSpeech(Bundle())
        assertTrue(pipeline.state.value.isListening)

        pipeline.recognitionListener.onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        assertFalse(pipeline.state.value.isListening)
        assertEquals(VoicePhase.ERROR, pipeline.state.value.phase)
        assertEquals(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, pipeline.state.value.lastErrorCode)
        assertTrue(pipeline.state.value.statusMessage.contains("No speech detected"))

        pipeline.shutdown()
        scope.cancel()
    }

    @Test
    fun handsFreeMode_recoversFromSpeechTimeoutAndSupportsVoiceExitActions(): Unit = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val fakeClient = FakeSpeechRecognizerClient(available = true)
        val pipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { fakeClient }
        )

        pipeline.setHandsFreeMode(true)
        assertTrue(pipeline.state.value.isHandsFree)
        assertTrue(pipeline.startListening { })
        fakeClient.startCalled = false

        // Silence timeout in hands-free mode should stay READY instead of failing fatally
        pipeline.recognitionListener.onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        assertEquals(VoicePhase.READY, pipeline.state.value.phase)
        assertEquals(null, pipeline.state.value.lastError)
        assertTrue(pipeline.resumeHandsFreeListening())
        assertTrue(fakeClient.startCalled)

        pipeline.cancelListening()
        assertFalse(pipeline.state.value.isHandsFree)

        assertTrue(SarahConversationalRouter.detectAction("hands-free mode") is SarahConversationalAction.OpenVoice)
        assertTrue(SarahConversationalRouter.detectAction("stop listening") is SarahConversationalAction.StopHandsFreeVoice)
        assertEquals(
            SarahConversationalAction.SetVoiceAutoSpeak(enabled = false),
            SarahConversationalRouter.detectAction("mute voice")
        )

        pipeline.shutdown()
        scope.cancel()
    }

    @Test
    fun buildRecognizerIntent_includesPreferOfflineOnlyWhenLocalOnlyEnabled() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val fakeClient = FakeSpeechRecognizerClient(available = true, onDeviceAvailable = false)
        val pipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { fakeClient }
        )

        NetworkGate.shared.setLocalOnly(false)
        val onlineIntent = pipeline.buildRecognizerIntent()
        assertFalse(onlineIntent.hasExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE))

        NetworkGate.shared.setLocalOnly(true)
        val offlineIntent = pipeline.buildRecognizerIntent()
        assertTrue(offlineIntent.hasExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE))
        assertTrue(offlineIntent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))

        pipeline.shutdown()
        scope.cancel()
    }

    @Test
    fun localOnlySpeechStatus_reportsMissingPackNoticeOrOnDeviceActive() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        NetworkGate.shared.setLocalOnly(true)

        val missingPackPipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { FakeSpeechRecognizerClient(available = true, onDeviceAvailable = false) }
        )
        missingPackPipeline.checkAvailability()
        assertTrue(missingPackPipeline.state.value.offlineSpeechPackMissing)
        assertFalse(missingPackPipeline.state.value.offlineRecognizerActive)
        assertEquals(
            VoiceInteractionPipeline.OFFLINE_SPEECH_PACK_MISSING_NOTICE,
            missingPackPipeline.state.value.privacyNotice
        )
        missingPackPipeline.shutdown()

        val onDevicePipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { FakeSpeechRecognizerClient(available = true, onDeviceAvailable = true) }
        )
        onDevicePipeline.checkAvailability()
        assertFalse(onDevicePipeline.state.value.offlineSpeechPackMissing)
        assertTrue(onDevicePipeline.state.value.offlineRecognizerActive)
        onDevicePipeline.shutdown()

        scope.cancel()
    }

    private class FakeSpeechRecognizerClient(
        private val available: Boolean,
        private val onDeviceAvailable: Boolean = false
    ) : SpeechRecognizerClient {
        var listener: RecognitionListener? = null
        var lastIntent: Intent? = null
        var startCalled = false
        var destroyed = false

        override fun isRecognitionAvailable(): Boolean = available

        override fun isOnDeviceRecognitionAvailable(): Boolean = onDeviceAvailable

        override fun isUsingOnDeviceRecognizer(): Boolean =
            onDeviceAvailable && NetworkGate.shared.isLocalOnly

        override fun setRecognitionListener(listener: RecognitionListener) {
            this.listener = listener
        }

        override fun startListening(intent: Intent) {
            startCalled = true
            lastIntent = intent
        }

        override fun stopListening() = Unit

        override fun cancel() = Unit

        override fun destroy() {
            destroyed = true
        }
    }
}
