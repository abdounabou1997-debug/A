package com.example.ui.components

import android.app.Application
import android.content.Intent
import android.speech.RecognitionListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngineV1
import com.example.ai.SpeechRecognizerClient
import com.example.ai.VoiceInteractionPipeline
import com.example.ai.VoiceInteractionState
import com.example.ai.VoicePhase
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.example.ui.theme.SarahTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceWaveformOverlayTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: SarahDatabase
    private lateinit var installer: SarahModelInstaller

    private class DummySpeechClient : SpeechRecognizerClient {
        var listener: RecognitionListener? = null
        override fun isRecognitionAvailable(): Boolean = true
        override fun setRecognitionListener(listener: RecognitionListener) {
            this.listener = listener
        }
        override fun startListening(intent: Intent) = Unit
        override fun stopListening() = Unit
        override fun cancel() = Unit
        override fun destroy() = Unit
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        installer = SarahModelInstaller(app).also { it.modelDir.deleteRecursively() }
    }

    @After
    fun tearDown() {
        db.close()
        installer.modelDir.deleteRecursively()
    }

    @Test
    fun waveformMathNormalizesBothRmsAndDbfsAndBuildsResponsiveSpectrum() {
        assertEquals(0f, VoiceOverlayWaveformMath.normalizeAudioLevel(-2f), 0.001f)
        assertEquals(0.5f, VoiceOverlayWaveformMath.normalizeAudioLevel(5f), 0.001f)
        assertEquals(1f, VoiceOverlayWaveformMath.normalizeAudioLevel(12f), 0.001f)
        assertEquals(0f, VoiceOverlayWaveformMath.normalizeAudioLevel(Float.NaN), 0.001f)

        assertEquals(0f, VoiceOverlayWaveformMath.normalizeAudioLevel(-60f), 0.001f)
        assertTrue(VoiceOverlayWaveformMath.normalizeAudioLevel(-18f) > 0.70f)

        val quietBars = VoiceOverlayWaveformMath.buildDisplaySamples(
            history = listOf(0.08f, 0.08f, 0.09f),
            currentLevel = 0.08f,
            barCount = 28,
            isListening = true,
            isProcessing = false,
            phaseRadians = 0.4f
        )
        val loudBars = VoiceOverlayWaveformMath.buildDisplaySamples(
            history = listOf(0.78f, 0.88f, 0.96f),
            currentLevel = 0.94f,
            barCount = 28,
            isListening = true,
            isProcessing = false,
            phaseRadians = 0.4f
        )
        assertEquals(28, quietBars.size)
        assertEquals(28, loudBars.size)
        assertTrue(loudBars[14] > quietBars[14] * 2f)

        val prevCaps = List(28) { 0.80f }
        val decayedCaps = VoiceOverlayWaveformMath.computePeakCaps(quietBars, prevCaps, decayRate = 0.90f)
        assertEquals(0.72f, decayedCaps[14], 0.01f)
    }

    @Test
    fun voiceInteractionPipelineCapturesRmsAndPcm16LevelsIntoHistory() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine = SarahNeuralEngineV1(
            installer = installer,
            neuralRepository = NeuralStateRepository(db.neuralStateDao())
        )
        val pipeline = VoiceInteractionPipeline(
            context = app,
            neuralEngine = engine,
            scope = scope,
            recognizerFactory = { DummySpeechClient() }
        )

        pipeline.recognitionListener.onReadyForSpeech(null)
        pipeline.recognitionListener.onRmsChanged(6.4f)
        pipeline.recognitionListener.onRmsChanged(10.6f)

        val afterRms = pipeline.state.value
        assertTrue(afterRms.normalizedAudioLevel > 0.85f)
        assertTrue(afterRms.peakAudioLevel >= afterRms.normalizedAudioLevel)
        assertEquals(2, afterRms.audioLevelHistory.size)

        val pcmSamples = 160
        val pcmBytes = ByteArray(pcmSamples * 2)
        for (i in 0 until pcmSamples) {
            val s = (sin(2.0 * PI * i / 20.0) * 16000.0).roundToInt().toShort()
            pcmBytes[i * 2] = (s.toInt() and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
        }
        pipeline.recognitionListener.onBufferReceived(pcmBytes)
        val afterPcm = pipeline.state.value
        assertEquals(3, afterPcm.audioLevelHistory.size)
        assertTrue(afterPcm.rmsDb < -2.5f)
        assertTrue(afterPcm.normalizedAudioLevel > 0.7f)

        pipeline.cancelListening()
        val afterCancel = pipeline.state.value
        assertEquals(0f, afterCancel.normalizedAudioLevel, 0.001f)
        assertEquals(0f, afterCancel.peakAudioLevel, 0.001f)
        assertTrue(afterCancel.audioLevelHistory.isEmpty())

        pipeline.shutdown()
        scope.cancel()
    }

    @Test
    fun voiceWaveformOverlayRendersCleanCanvasReactiveToLiveMicLevels() {
        var visible by mutableStateOf(false)
        var voiceState by mutableStateOf(VoiceInteractionState())

        composeRule.setContent {
            SarahTheme {
                VoiceWaveformOverlay(
                    visible = visible,
                    voiceState = voiceState
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_waveform_overlay").assertDoesNotExist()

        visible = true
        voiceState = VoiceInteractionState(
            phase = VoicePhase.LISTENING,
            isListening = true,
            rmsDb = 7.4f,
            normalizedAudioLevel = 0.67f,
            peakAudioLevel = 0.82f,
            audioLevelHistory = listOf(0.25f, 0.42f, 0.68f, 0.82f, 0.67f)
        )

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_waveform_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_waveform_overlay_canvas").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Real-time voice waveform (listening)").assertIsDisplayed()
    }
}
