package com.example.ai

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class VoiceCommandCategory(val badge: String) {
    ENGINE_CONTROL("ENGINE"),
    SYNC_BACKUP("SYNC"),
    NEURAL_QUERY("NEURAL")
}

data class VoiceCommandResolution(
    val rawTranscript: String,
    val resolvedCommand: String,
    val category: VoiceCommandCategory,
    val expertLabel: String,
    val confidence: Float,
    val recognitionConfidence: Float,
    val latencyMs: Long,
    val autoExecuted: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class VoiceCommandModuleState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val autoExecute: Boolean = true,
    val rmsDb: Float = 0f,
    val rmsWaveform: List<Float> = emptyList(),
    val liveTranscript: String = "",
    val latestResolution: VoiceCommandResolution? = null,
    val recentCommands: List<VoiceCommandResolution> = emptyList(),
    val totalVoiceCommands: Long = 0L,
    val statusMessage: String = "Tap mic to pipe voice commands into Sarah-Neural v1",
    val lastError: String? = null
)

/**
 * Voice-to-text command integration module that captures live microphone audio via Android
 * [android.speech.SpeechRecognizer] (through [VoiceInteractionPipeline]), runs real-time
 * [SarahNeuralEngine] inference & Hebbian consolidation on the transcript, parses natural-language
 * intent into Sarah-Neural v1 commands, and dispatches them for execution.
 */
class VoiceToTextCommandModule(
    context: Context,
    private val neuralEngine: SarahNeuralEngine,
    private val scope: CoroutineScope,
    private val onDispatchCommand: (String) -> Unit = {},
    private val shortcutTriggerResolver: ((String) -> String?)? = null,
    recognizerFactory: (Context) -> SpeechRecognizerClient = { ctx ->
        AndroidSpeechRecognizerClient(ctx)
    }
) {
    internal val pipeline = VoiceInteractionPipeline(
        context = context.applicationContext,
        neuralEngine = neuralEngine,
        scope = scope,
        autoHebbianConsolidation = true,
        recognizerFactory = recognizerFactory
    )

    private val _state = MutableStateFlow(VoiceCommandModuleState())
    val state: StateFlow<VoiceCommandModuleState> = _state.asStateFlow()

    private val commandCounter = AtomicLong(0L)
    private var collectorJob: Job? = null

    init {
        collectorJob = scope.launch {
            pipeline.state.collect { vState ->
                val normalizedLevel = ((vState.rmsDb + 2f) / 12f).coerceIn(0.08f, 1f)
                _state.update { cur ->
                    val nextWave = if (vState.isListening) {
                        (cur.rmsWaveform + normalizedLevel).takeLast(16)
                    } else if (vState.phase == VoicePhase.IDLE || vState.phase == VoicePhase.ERROR) {
                        emptyList()
                    } else {
                        cur.rmsWaveform
                    }
                    cur.copy(
                        phase = vState.phase,
                        isListening = vState.isListening,
                        isProcessing = vState.isProcessing,
                        rmsDb = vState.rmsDb,
                        rmsWaveform = nextWave,
                        liveTranscript = vState.partialTranscript.ifBlank { vState.finalTranscript },
                        statusMessage = vState.statusMessage,
                        lastError = vState.lastError
                    )
                }
            }
        }
    }

    fun startListening(locale: Locale = Locale.getDefault()): Boolean {
        return pipeline.startListening(
            locale = locale,
            onUtteranceProcessed = { utterance ->
                handleRecognizedUtterance(utterance)
            }
        )
    }

    fun stopListening() {
        pipeline.stopListening()
    }

    fun cancelListening() {
        pipeline.cancelListening()
    }

    fun refreshPrivacyStatus() {
        pipeline.refreshPrivacyStatus()
    }

    fun toggleAutoExecute() {
        _state.update { it.copy(autoExecute = !it.autoExecute) }
    }

    fun reportPermissionDenied() {
        _state.update {
            it.copy(
                phase = VoicePhase.ERROR,
                isListening = false,
                lastError = "Microphone permission is required for voice commands.",
                statusMessage = "Grant RECORD_AUDIO permission to use voice commands."
            )
        }
    }

    /**
     * Direct entry point for processing a recognized transcript through Sarah-Neural v1
     * and dispatching the resolved command (used by both live speech callbacks and tests).
     */
    suspend fun processSpokenTranscript(
        transcript: String,
        recognitionConfidence: Float = 0.95f
    ): VoiceCommandResolution? {
        val cleaned = transcript.trim()
        if (cleaned.isBlank()) return null

        val utterance = pipeline.processTranscript(
            transcript = cleaned,
            recognitionConfidence = recognitionConfidence,
            alternatives = emptyList()
        ) ?: return null

        return handleRecognizedUtterance(utterance)
    }

    private fun handleRecognizedUtterance(utterance: VoiceUtteranceResult): VoiceCommandResolution {
        val shortcutMatch = shortcutTriggerResolver?.invoke(utterance.transcript)
        val (resolvedCmd, category) = if (!shortcutMatch.isNullOrBlank()) {
            shortcutMatch to VoiceCommandCategory.ENGINE_CONTROL
        } else {
            resolveSpokenCommand(utterance.transcript)
        }
        val shouldDispatch = _state.value.autoExecute
        val resolution = VoiceCommandResolution(
            rawTranscript = utterance.transcript,
            resolvedCommand = resolvedCmd,
            category = category,
            expertLabel = utterance.inference.expert.label,
            confidence = utterance.inference.confidence,
            recognitionConfidence = utterance.recognitionConfidence,
            latencyMs = utterance.processingLatencyMs,
            autoExecuted = shouldDispatch
        )
        val total = commandCounter.incrementAndGet()
        _state.update { cur ->
            cur.copy(
                latestResolution = resolution,
                recentCommands = (listOf(resolution) + cur.recentCommands).take(12),
                totalVoiceCommands = total,
                liveTranscript = utterance.transcript,
                statusMessage = "Piped -> `$resolvedCmd` (${utterance.inference.expert.label} ${(utterance.inference.confidence * 100).toInt()}%)"
            )
        }
        if (shouldDispatch) {
            onDispatchCommand(resolvedCmd)
        }
        return resolution
    }

    fun release() {
        collectorJob?.cancel()
        collectorJob = null
        pipeline.shutdown()
    }

    companion object {
        private val WAKE_PREFIX_REGEX = Regex("^(hey\\s+sarah|ok\\s+sarah|sarah)[,:\\s]+", RegexOption.IGNORE_CASE)

        /**
         * Translates natural-language spoken audio transcripts into canonical Sarah-Neural v1 commands.
         * Unmatched utterances are routed directly to `ask <transcript>` for full neural inference.
         */
        fun resolveSpokenCommand(rawTranscript: String): Pair<String, VoiceCommandCategory> {
            val stripped = rawTranscript.trim()
                .replace(WAKE_PREFIX_REGEX, "")
                .trim()
            val normalized = stripped.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9\\s/_.-]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            if (normalized.isBlank()) {
                return "status" to VoiceCommandCategory.ENGINE_CONTROL
            }

            return when {
                normalized.contains("health check") ||
                    normalized.contains("diagnostics") ||
                    normalized.contains("diagnostic") ||
                    normalized.contains("run health") ->
                    "health check" to VoiceCommandCategory.ENGINE_CONTROL

                normalized.contains("tensor") ||
                    normalized.contains("inspect weights") ||
                    normalized == "weights" ->
                    "tensors" to VoiceCommandCategory.ENGINE_CONTROL

                normalized.contains("inspect model") ||
                    normalized.contains("model inspect") ||
                    normalized.contains("architecture") ->
                    "model inspect" to VoiceCommandCategory.ENGINE_CONTROL

                normalized.contains("model train") ||
                    normalized.contains("run training") ||
                    normalized.contains("train model") ||
                    normalized == "train" ->
                    "model train" to VoiceCommandCategory.ENGINE_CONTROL

                normalized.contains("hebbian") ||
                    normalized.contains("synaptic consolidation") ->
                    "model hebbian" to VoiceCommandCategory.ENGINE_CONTROL

                normalized.contains("prune") ||
                    normalized.contains("trim weights") ->
                    "prune" to VoiceCommandCategory.ENGINE_CONTROL

                normalized.contains("flush sync") ||
                    normalized.contains("cloud sync") ||
                    normalized.contains("sync firestore") ||
                    normalized == "sync" ->
                    "flush sync" to VoiceCommandCategory.SYNC_BACKUP

                normalized.contains("audit") ->
                    "audit tail" to VoiceCommandCategory.SYNC_BACKUP

                normalized.contains("skills") ->
                    "skills list" to VoiceCommandCategory.SYNC_BACKUP

                normalized.contains("monitor") && normalized.contains("github") ||
                    normalized.contains("pull request") ||
                    normalized.contains("issue summary") ||
                    normalized.contains("repo summary") ||
                    normalized.contains("github summary") ->
                    "github monitor summary" to VoiceCommandCategory.SYNC_BACKUP

                normalized.contains("dualshock") ||
                    normalized.contains("dualshok") ||
                    normalized.contains("ds4") ||
                    normalized.contains("controller") ||
                    normalized.contains("mouse cursor") ->
                    "controller status" to VoiceCommandCategory.ENGINE_CONTROL

                normalized.contains("github") ->
                    "github inspect" to VoiceCommandCategory.SYNC_BACKUP

                normalized == "status" || normalized.contains("system status") ->
                    "status" to VoiceCommandCategory.ENGINE_CONTROL

                normalized == "help" || normalized.contains("list commands") ->
                    "help" to VoiceCommandCategory.ENGINE_CONTROL

                normalized.startsWith("ask ") ->
                    stripped to VoiceCommandCategory.NEURAL_QUERY

                else ->
                    "ask $stripped" to VoiceCommandCategory.NEURAL_QUERY
            }
        }
    }
}
