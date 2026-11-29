package com.example.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.ai.v2.NetworkGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class VoicePhase {
    IDLE,
    INITIALIZING,
    READY,
    LISTENING,
    PROCESSING,
    COMPLETED,
    ERROR,
    UNAVAILABLE
}

data class VoiceUtteranceResult(
    val transcript: String,
    val recognitionConfidence: Float,
    val alternatives: List<String>,
    val inference: InferenceResult,
    val hebbianUpdated: Boolean,
    val hebbianStepsTotal: Long,
    val triplesLearned: Int,
    val processingLatencyMs: Long,
    val timestampMs: Long
)

data class VoiceInteractionState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val isAvailable: Boolean = true,
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val isHandsFree: Boolean = false,
    val rmsDb: Float = 0f,
    val normalizedAudioLevel: Float = 0f,
    val peakAudioLevel: Float = 0f,
    val audioLevelHistory: List<Float> = emptyList(),
    val partialTranscript: String = "",
    val finalTranscript: String = "",
    val utterancesProcessed: Long = 0L,
    val hebbianConsolidations: Long = 0L,
    val latestResult: VoiceUtteranceResult? = null,
    val statusMessage: String = "Tap Speak to start voice recognition...",
    val lastErrorCode: Int? = null,
    val lastError: String? = null,
    val offlineRecognizerActive: Boolean = false,
    val offlineSpeechPackMissing: Boolean = false,
    val privacyNotice: String? = null
)

/**
 * Abstraction over Android [SpeechRecognizer] to guarantee main-looper thread safety
 * and allow deterministic local JVM Robolectric testing.
 */
interface SpeechRecognizerClient {
    fun isRecognitionAvailable(): Boolean
    fun isOnDeviceRecognitionAvailable(): Boolean = false
    fun isUsingOnDeviceRecognizer(): Boolean = false
    fun setRecognitionListener(listener: RecognitionListener)
    fun startListening(intent: Intent)
    fun stopListening()
    fun cancel()
    fun destroy()
}

class AndroidSpeechRecognizerClient(
    context: Context
) : SpeechRecognizerClient {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var recognizer: SpeechRecognizer? = null
    @Volatile
    private var activeListener: RecognitionListener? = null
    @Volatile
    private var createdOnDevice: Boolean? = null

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    override fun isRecognitionAvailable(): Boolean {
        return runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false) ||
            isOnDeviceRecognitionAvailable()
    }

    override fun isOnDeviceRecognitionAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }.getOrDefault(false)
    }

    override fun isUsingOnDeviceRecognizer(): Boolean = createdOnDevice == true

    private fun ensureRecognizerOnMain() {
        val preferOnDevice = NetworkGate.shared.isLocalOnly && isOnDeviceRecognitionAvailable()
        if (recognizer != null && createdOnDevice == preferOnDevice) {
            return
        }
        runCatching { recognizer?.destroy() }
        recognizer = null
        createdOnDevice = null
        if (preferOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val onDevice = runCatching {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            }.getOrNull()
            if (onDevice != null) {
                recognizer = onDevice
                createdOnDevice = true
            }
        }
        if (recognizer == null &&
            runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)
        ) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            createdOnDevice = false
        }
        activeListener?.let { listener ->
            recognizer?.setRecognitionListener(listener)
        }
    }

    override fun setRecognitionListener(listener: RecognitionListener) {
        activeListener = listener
        runOnMain {
            ensureRecognizerOnMain()
            recognizer?.setRecognitionListener(listener)
        }
    }

    override fun startListening(intent: Intent) {
        runOnMain {
            ensureRecognizerOnMain()
            recognizer?.startListening(intent)
        }
    }

    override fun stopListening() {
        runOnMain {
            recognizer?.stopListening()
        }
    }

    override fun cancel() {
        runOnMain {
            recognizer?.cancel()
        }
    }

    override fun destroy() {
        runOnMain {
            recognizer?.destroy()
            recognizer = null
            createdOnDevice = null
        }
    }
}

/**
 * Android [SpeechRecognizer] -> [SarahNeuralEngine] voice interaction pipeline.
 *
 * Manages runtime speech recognition lifecycle, partial/final transcript capture,
 * RMS audio metering, and real-time dispatch into Sarah-Neural v1 (`processInput`,
 * `learnFromText`, and reward-modulated `triggerHebbianLearning`).
 */
class VoiceInteractionPipeline(
    context: Context,
    private val neuralEngine: SarahNeuralEngine,
    private val scope: CoroutineScope,
    private val autoHebbianConsolidation: Boolean = true,
    private val recognizerFactory: (Context) -> SpeechRecognizerClient = { ctx ->
        AndroidSpeechRecognizerClient(ctx)
    }
) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(VoiceInteractionState())
    val state: StateFlow<VoiceInteractionState> = _state.asStateFlow()

    private val enginePrepared = AtomicBoolean(false)
    private val utteranceCounter = AtomicLong(0L)
    private val hebbianCounter = AtomicLong(0L)

    private val clientLock = Any()
    @Volatile
    private var speechClient: SpeechRecognizerClient? = null
    @Volatile
    private var onUtteranceReadyCallback: ((VoiceUtteranceResult) -> Unit)? = null
    @Volatile
    private var handsFreeActive: Boolean = false
    @Volatile
    private var activeLocale: Locale = Locale.getDefault()
    @Volatile
    private var retryJob: Job? = null

    internal val recognitionListener: RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.update {
                it.copy(
                    phase = VoicePhase.READY,
                    isListening = true,
                    isProcessing = false,
                    lastErrorCode = null,
                    lastError = null,
                    statusMessage = "Listening... speak to Sarah"
                )
            }
        }

        override fun onBeginningOfSpeech() {
            _state.update {
                it.copy(
                    phase = VoicePhase.LISTENING,
                    isListening = true,
                    statusMessage = "Capturing speech..."
                )
            }
        }

        override fun onRmsChanged(rmsdB: Float) {
            recordMicRmsSample(rmsdB)
        }

        override fun onBufferReceived(buffer: ByteArray?) {
            val pcmDb = computePcm16RmsDb(buffer) ?: return
            recordMicRmsSample(pcmDb)
        }

        override fun onEndOfSpeech() {
            _state.update {
                it.copy(
                    isListening = false,
                    rmsDb = 0f,
                    normalizedAudioLevel = 0f,
                    peakAudioLevel = 0f,
                    statusMessage = "Finalizing speech recognition..."
                )
            }
        }

        override fun onError(error: Int) {
            val isRecoverableTimeout = error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
            if (handsFreeActive && isRecoverableTimeout) {
                _state.update {
                    it.copy(
                        phase = VoicePhase.READY,
                        isListening = false,
                        isProcessing = false,
                        rmsDb = 0f,
                        normalizedAudioLevel = 0f,
                        peakAudioLevel = 0f,
                        audioLevelHistory = emptyList(),
                        lastErrorCode = error,
                        lastError = null,
                        statusMessage = "Hands-free listening active — speak anytime..."
                    )
                }
                scheduleHandsFreeRetry(delayMs = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 750L else 420L)
                return
            }

            val message = mapSpeechError(error)
            _state.update {
                it.copy(
                    phase = VoicePhase.ERROR,
                    isListening = false,
                    isProcessing = false,
                    rmsDb = 0f,
                    normalizedAudioLevel = 0f,
                    peakAudioLevel = 0f,
                    audioLevelHistory = emptyList(),
                    lastErrorCode = error,
                    lastError = message,
                    statusMessage = message
                )
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotBlank()) {
                _state.update {
                    it.copy(
                        phase = VoicePhase.LISTENING,
                        partialTranscript = partial,
                        statusMessage = partial
                    )
                }
            }
        }

        override fun onResults(results: Bundle?) {
            val matches = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val primaryTranscript = matches.firstOrNull().orEmpty()
            if (primaryTranscript.isBlank()) {
                _state.update {
                    it.copy(
                        phase = VoicePhase.ERROR,
                        isListening = false,
                        isProcessing = false,
                        rmsDb = 0f,
                        lastErrorCode = SpeechRecognizer.ERROR_NO_MATCH,
                        lastError = "No speech recognized. Tap Speak to try again.",
                        statusMessage = "No speech recognized. Tap Speak to try again."
                    )
                }
                return
            }

            val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
            val rawConfidence = scores?.firstOrNull()?.takeIf { it in 0f..1f } ?: 0.90f
            val alternatives = matches.drop(1)

            _state.update {
                it.copy(
                    phase = VoicePhase.PROCESSING,
                    isListening = false,
                    isProcessing = true,
                    rmsDb = 0f,
                    partialTranscript = primaryTranscript,
                    finalTranscript = primaryTranscript,
                    statusMessage = "Processing voice via Sarah-Neural..."
                )
            }

            scope.launch {
                try {
                    val result = processTranscript(
                        transcript = primaryTranscript,
                        recognitionConfidence = rawConfidence,
                        alternatives = alternatives
                    )
                    onUtteranceReadyCallback?.invoke(result)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val errText = t.localizedMessage ?: "Neural voice processing error"
                    _state.update {
                        it.copy(
                            phase = VoicePhase.ERROR,
                            isListening = false,
                            isProcessing = false,
                            lastError = errText,
                            statusMessage = errText
                        )
                    }
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun getOrInitClient(): SpeechRecognizerClient = synchronized(clientLock) {
        val existing = speechClient
        if (existing != null) return existing
        val created = recognizerFactory(appContext)
        created.setRecognitionListener(recognitionListener)
        speechClient = created
        return created
    }

    fun checkAvailability(): Boolean {
        val client = getOrInitClient()
        val available = runCatching { client.isRecognitionAvailable() }.getOrDefault(false)
        updateSpeechPrivacyStatus(client, available)
        return available
    }

    fun refreshPrivacyStatus() {
        val client = getOrInitClient()
        val available = runCatching { client.isRecognitionAvailable() }.getOrDefault(false)
        updateSpeechPrivacyStatus(client, available)
    }

    private fun updateSpeechPrivacyStatus(client: SpeechRecognizerClient, available: Boolean) {
        val localOnly = NetworkGate.shared.isLocalOnly
        val hasOnDevice = runCatching { client.isOnDeviceRecognitionAvailable() }.getOrDefault(false)
        val offlineActive = localOnly && hasOnDevice
        val packMissing = localOnly && !hasOnDevice
        val notice = when {
            packMissing -> OFFLINE_SPEECH_PACK_MISSING_NOTICE
            offlineActive -> "On-device SpeechRecognizer active (0 B voice egress)."
            else -> null
        }
        _state.update {
            it.copy(
                isAvailable = available,
                phase = if (!available && it.phase == VoicePhase.IDLE) VoicePhase.UNAVAILABLE else it.phase,
                offlineRecognizerActive = offlineActive,
                offlineSpeechPackMissing = packMissing,
                privacyNotice = notice
            )
        }
    }

    @JvmOverloads
    fun buildRecognizerIntent(
        locale: Locale = Locale.getDefault(),
        localOnly: Boolean = NetworkGate.shared.isLocalOnly
    ): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 950L)
            if (localOnly) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
    }

    fun setHandsFreeMode(enabled: Boolean) {
        handsFreeActive = enabled
        if (!enabled) {
            retryJob?.cancel()
            retryJob = null
        }
        _state.update { cur ->
            cur.copy(
                isHandsFree = enabled,
                statusMessage = if (enabled && !cur.isListening && !cur.isProcessing) {
                    "Hands-free voice mode armed — listening..."
                } else {
                    cur.statusMessage
                }
            )
        }
    }

    fun resumeHandsFreeListening(locale: Locale = activeLocale): Boolean {
        if (!handsFreeActive) return false
        return startListening(locale = locale, onUtteranceProcessed = onUtteranceReadyCallback)
    }

    private fun scheduleHandsFreeRetry(delayMs: Long) {
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(delayMs)
            if (handsFreeActive && !_state.value.isProcessing) {
                startListening(locale = activeLocale, onUtteranceProcessed = onUtteranceReadyCallback)
            }
        }
    }

    /**
     * Begins Android [SpeechRecognizer] capture. If [RECORD_AUDIO] permission is missing or
     * speech recognition service is unavailable, updates [state] gracefully without throwing.
     */
    fun startListening(
        locale: Locale = Locale.getDefault(),
        onUtteranceProcessed: ((VoiceUtteranceResult) -> Unit)? = null
    ): Boolean {
        activeLocale = locale
        if (onUtteranceProcessed != null) {
            onUtteranceReadyCallback = onUtteranceProcessed
        }
        retryJob?.cancel()
        retryJob = null

        val hasAudioPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasAudioPermission) {
            val msg = "Microphone permission is required for SpeechRecognizer."
            _state.update {
                it.copy(
                    phase = VoicePhase.ERROR,
                    isListening = false,
                    isProcessing = false,
                    lastErrorCode = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                    lastError = msg,
                    statusMessage = msg
                )
            }
            return false
        }

        val client = getOrInitClient()
        if (!client.isRecognitionAvailable()) {
            val msg = "Android SpeechRecognizer service is unavailable on this device."
            _state.update {
                it.copy(
                    phase = VoicePhase.UNAVAILABLE,
                    isAvailable = false,
                    isListening = false,
                    isProcessing = false,
                    lastError = msg,
                    statusMessage = msg
                )
            }
            return false
        }

        updateSpeechPrivacyStatus(client, available = true)
        _state.update {
            it.copy(
                phase = VoicePhase.INITIALIZING,
                isAvailable = true,
                isProcessing = false,
                partialTranscript = "",
                lastErrorCode = null,
                lastError = null,
                statusMessage = if (it.offlineRecognizerActive) {
                    "Initializing on-device SpeechRecognizer..."
                } else {
                    "Initializing Android SpeechRecognizer..."
                }
            )
        }
        client.setRecognitionListener(recognitionListener)
        client.startListening(buildRecognizerIntent(locale, localOnly = NetworkGate.shared.isLocalOnly))
        return true
    }

    fun stopListening() {
        runCatching { speechClient?.stopListening() }
        _state.update {
            it.copy(
                isListening = false,
                rmsDb = 0f,
                normalizedAudioLevel = 0f,
                peakAudioLevel = 0f,
                statusMessage = "Stopping microphone..."
            )
        }
    }

    fun cancelListening() {
        retryJob?.cancel()
        retryJob = null
        handsFreeActive = false
        runCatching { speechClient?.cancel() }
        _state.update {
            it.copy(
                phase = if (it.isAvailable) VoicePhase.IDLE else VoicePhase.UNAVAILABLE,
                isListening = false,
                isProcessing = false,
                isHandsFree = false,
                rmsDb = 0f,
                normalizedAudioLevel = 0f,
                peakAudioLevel = 0f,
                audioLevelHistory = emptyList(),
                statusMessage = "Tap Speak to start voice recognition..."
            )
        }
    }

    fun resetSession() {
        cancelListening()
        onUtteranceReadyCallback = null
    }

    fun shutdown() {
        resetSession()
        synchronized(clientLock) {
            runCatching { speechClient?.destroy() }
            speechClient = null
        }
    }

    /**
     * Feeds recognized speech text directly into [SarahNeuralEngine.processInput],
     * distills Knowledge Graph / N-gram facts under `"voice"`, and triggers reward-modulated
     * Hebbian plasticity consolidation.
     */
    suspend fun processTranscript(
        transcript: String,
        recognitionConfidence: Float = 0.92f,
        alternatives: List<String> = emptyList()
    ): VoiceUtteranceResult = withContext(Dispatchers.Default) {
        val clean = transcript.trim()
        require(clean.isNotBlank()) { "Voice transcript cannot be blank." }

        val startMs = System.currentTimeMillis()
        if (enginePrepared.compareAndSet(false, true)) {
            neuralEngine.ensureInitialized()
        }

        _state.update {
            it.copy(
                phase = VoicePhase.PROCESSING,
                isListening = false,
                isProcessing = true,
                finalTranscript = clean,
                statusMessage = "Routing speech through Sarah-Neural v1..."
            )
        }

        val inference = neuralEngine.processInput(clean)
        val triplesLearned = neuralEngine.learnFromText(clean, source = "voice")

        var hebbUpdated = false
        val hebbSteps = if (autoHebbianConsolidation) {
            val modulatedReward = (0.84f * recognitionConfidence.coerceIn(0.45f, 1.0f))
            val telemetry = neuralEngine.triggerHebbianLearning(
                text = "voice speech audio $clean",
                expert = inference.expert,
                reward = modulatedReward
            )
            hebbUpdated = true
            hebbianCounter.incrementAndGet()
            telemetry.stepsTotal
        } else {
            neuralEngine.getHebbianTelemetry().stepsTotal
        }

        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        BatteryUsageService.activeOrNull()?.recordNeuralWorkload(
            category = NeuralWorkloadCategory.VOICE,
            durationMs = latency,
            operationsCount = 1,
            intensity = 0.9f
        )
        val now = System.currentTimeMillis()
        val count = utteranceCounter.incrementAndGet()
        val result = VoiceUtteranceResult(
            transcript = clean,
            recognitionConfidence = recognitionConfidence.coerceIn(0f, 1f),
            alternatives = alternatives,
            inference = inference,
            hebbianUpdated = hebbUpdated,
            hebbianStepsTotal = hebbSteps,
            triplesLearned = triplesLearned,
            processingLatencyMs = latency,
            timestampMs = now
        )

        _state.update {
            it.copy(
                phase = VoicePhase.COMPLETED,
                isAvailable = true,
                isListening = false,
                isProcessing = false,
                rmsDb = 0f,
                normalizedAudioLevel = 0f,
                peakAudioLevel = 0f,
                audioLevelHistory = emptyList(),
                partialTranscript = clean,
                finalTranscript = clean,
                utterancesProcessed = count,
                hebbianConsolidations = hebbianCounter.get(),
                latestResult = result,
                lastErrorCode = null,
                lastError = null,
                statusMessage = "Routed to ${inference.expert.label} (${(inference.confidence * 100).toInt()}%)"
            )
        }
        return@withContext result
    }

    internal fun mapSpeechError(errorCode: Int): String = when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error — check microphone input."
        SpeechRecognizer.ERROR_CLIENT -> "Speech client cancelled or busy."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission (RECORD_AUDIO) required."
        SpeechRecognizer.ERROR_NETWORK -> "Network speech service error — offline recognizer unavailable."
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network request timed out."
        SpeechRecognizer.ERROR_NO_MATCH -> "Could not recognize speech — tap Speak to try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "SpeechRecognizer busy — wait a moment and retry."
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition server error — tap Speak to retry."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected — tap Speak when ready."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "Selected language not supported by recognizer."
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Speech recognition language pack unavailable."
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "Too many speech requests — try again shortly."
        else -> "Speech service code $errorCode — tap Speak to retry."
    }

    fun updateMicrophoneLevel(rmsDb: Float) {
        recordMicRmsSample(rmsDb)
    }

    private fun recordMicRmsSample(rmsDb: Float) {
        if (!rmsDb.isFinite()) return
        val normalized = normalizeAudioLevel(rmsDb)
        _state.update { cur ->
            val nextPeak = maxOf(normalized, cur.peakAudioLevel * 0.92f).coerceIn(0f, 1f)
            val nextHistory = (cur.audioLevelHistory + normalized).takeLast(MAX_WAVEFORM_HISTORY)
            cur.copy(
                rmsDb = rmsDb,
                normalizedAudioLevel = normalized,
                peakAudioLevel = nextPeak,
                audioLevelHistory = nextHistory
            )
        }
    }

    companion object {
        const val MAX_WAVEFORM_HISTORY = 32
        const val OFFLINE_SPEECH_PACK_MISSING_NOTICE =
            "Offline speech pack missing, voice may use Google's servers. Install the offline language pack or use text."

        fun normalizeAudioLevel(rmsDb: Float): Float {
            if (!rmsDb.isFinite()) return 0f
            return if (rmsDb < -2.5f) {
                // AudioRecord dBFS range (~ -60 dBFS silence to ~ -2.5 dBFS peak)
                ((rmsDb + 60f) / 57.5f).coerceIn(0f, 1f)
            } else {
                // Android SpeechRecognizer RMS range (~ -2 dB quiet to +12 dB loud)
                ((rmsDb + 2f) / 14f).coerceIn(0f, 1f)
            }
        }

        internal fun computePcm16RmsDb(buffer: ByteArray?): Float? {
            if (buffer == null || buffer.size < 2) return null
            val sampleCount = buffer.size / 2
            var sumSq = 0.0
            for (i in 0 until sampleCount) {
                val lo = buffer[i * 2].toInt() and 0xFF
                val hi = buffer[i * 2 + 1].toInt()
                val sample = (hi shl 8) or lo
                val norm = sample / 32768.0
                sumSq += norm * norm
            }
            val rms = kotlin.math.sqrt(sumSq / sampleCount).coerceAtLeast(1e-6)
            return (20.0 * kotlin.math.log10(rms)).toFloat()
        }
    }
}
