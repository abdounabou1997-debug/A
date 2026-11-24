package com.example.ai

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.ai.v2.ProsodyPlanParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class MaxBlackSpeechSnapshot(
    val isReady: Boolean = false,
    val isSpeaking: Boolean = false,
    val activeVoiceLabel: String = "Max Black Alto • en-US",
    val activePitch: Float = 0.90f,
    val activeSpeechRate: Float = 0.97f,
    val currentUtterancePreview: String = "",
    val progressFraction: Float = 0f
)

/**
 * Human-like Text-to-Speech synthesizer tuned for Kat Dennings' Max Black delivery in "2 Broke Girls":
 * - Selects the highest-clarity, natural female US-English voice available on the Android device.
 * - Calibrates warm alto pitch (~0.88–0.95) and crisp Brooklyn deadpan conversational pacing (~0.94–1.02)
 *   without muddy low-pitch distortion or robotic choppy cadence.
 * - Supports v2 [pause] and [fast] cues via ProsodyPlanParser with real audio silence & pace steps.
 * - Normalizes markdown, stage notes, code punctuation, and formatting symbols into clean natural speech.
 * - Tracks final utterance completion via [UtteranceProgressListener] to seamlessly re-trigger hands-free listening.
 */
class MaxBlackVoiceSynthesizer(
    context: Context
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _snapshot = MutableStateFlow(MaxBlackSpeechSnapshot())
    val snapshot: StateFlow<MaxBlackSpeechSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var completionCallback: (() -> Unit)? = null

    @Volatile
    private var expectedFinalUtteranceId: String? = null

    @Volatile
    private var isShutDown: Boolean = false

    @Volatile
    private var totalQueuedSegments: Int = 1

    @Volatile
    private var segmentStampPrefix: String = ""

    init {
        var createdEngine: TextToSpeech? = null
        createdEngine = TextToSpeech(appContext) { status ->
            if (isShutDown) return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                val engine = createdEngine ?: return@TextToSpeech
                configureBestHumanVoice(engine)
                attachProgressListener(engine)
                _snapshot.value = _snapshot.value.copy(isReady = true)
            }
        }
        tts = createdEngine
    }

    private fun configureBestHumanVoice(engine: TextToSpeech) {
        runCatching { engine.language = Locale.US }
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val chosen = selectBestMaxBlackVoice(voices, Locale.US)
        if (chosen != null) {
            runCatching { engine.voice = chosen }
            _snapshot.value = _snapshot.value.copy(
                activeVoiceLabel = describeVoice(chosen)
            )
        }
        runCatching {
            engine.setPitch(0.90f)
            engine.setSpeechRate(0.97f)
        }
    }

    private fun attachProgressListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val segIdx = utteranceId?.substringAfter("_seg", "")?.toIntOrNull()
                val frac = if (segIdx != null && totalQueuedSegments > 0) {
                    ((segIdx + 1).toFloat() / totalQueuedSegments.toFloat()).coerceIn(0.1f, 0.96f)
                } else {
                    _snapshot.value.progressFraction.coerceAtLeast(0.15f)
                }
                _snapshot.value = _snapshot.value.copy(isSpeaking = true, progressFraction = frac)
            }

            override fun onDone(utteranceId: String?) {
                val expected = expectedFinalUtteranceId
                if (expected != null && utteranceId != expected) {
                    return
                }
                _snapshot.value = _snapshot.value.copy(
                    isSpeaking = false,
                    currentUtterancePreview = "",
                    progressFraction = 0f
                )
                expectedFinalUtteranceId = null
                val callback = completionCallback
                completionCallback = null
                if (callback != null) {
                    mainHandler.post { callback() }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _snapshot.value = _snapshot.value.copy(
                    isSpeaking = false,
                    currentUtterancePreview = "",
                    progressFraction = 0f
                )
                expectedFinalUtteranceId = null
                completionCallback = null
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _snapshot.value = _snapshot.value.copy(
                    isSpeaking = false,
                    currentUtterancePreview = "",
                    progressFraction = 0f
                )
                expectedFinalUtteranceId = null
                completionCallback = null
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                _snapshot.value = _snapshot.value.copy(
                    isSpeaking = false,
                    currentUtterancePreview = "",
                    progressFraction = 0f
                )
                if (interrupted) {
                    expectedFinalUtteranceId = null
                    completionCallback = null
                }
            }
        })
    }

    fun speak(
        rawText: String,
        pitch: Float,
        speechRate: Float,
        profile: VoicePersonalityProfile,
        ttsPitchBias: Float = 0f,
        ttsRateBias: Float = 0f,
        onCompleted: (() -> Unit)? = null
    ): Boolean {
        val engine = tts ?: return false
        if (!_snapshot.value.isReady || isShutDown) return false

        val calibrated = calibrateHumanProsody(
            requestedPitch = pitch,
            requestedRate = speechRate,
            profile = profile,
            ttsPitchBias = ttsPitchBias,
            ttsRateBias = ttsRateBias
        )
        val plan = ProsodyPlanParser.parse(rawText, baseRate = calibrated.second)
        val cleanPlanSegments = plan.segments.mapNotNull { seg ->
            val clean = formatClearSpokenUtterance(seg.text, profile)
            if (clean.isBlank()) null else seg.copy(text = clean)
        }
        if (cleanPlanSegments.isEmpty()) return false

        completionCallback = onCompleted
        totalQueuedSegments = cleanPlanSegments.size.coerceAtLeast(1)
        _snapshot.value = _snapshot.value.copy(
            activePitch = calibrated.first,
            activeSpeechRate = calibrated.second,
            currentUtterancePreview = plan.displayText.take(140),
            progressFraction = 0.08f
        )

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }

        return runCatching {
            engine.setPitch(calibrated.first)
            val stamp = System.currentTimeMillis()
            segmentStampPrefix = "sarah_max_${stamp}"
            val finalId = "sarah_max_${stamp}_seg${cleanPlanSegments.lastIndex}"
            expectedFinalUtteranceId = finalId

            var allOk = true
            cleanPlanSegments.forEachIndexed { idx, seg ->
                val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                if (seg.pauseBeforeMs > 0L) {
                    engine.playSilentUtterance(
                        seg.pauseBeforeMs,
                        if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                        "sarah_max_pause_${stamp}_$idx"
                    )
                }
                engine.setSpeechRate(seg.speedMultiplier.coerceIn(0.84f, 1.32f))
                val speakMode = if (idx == 0 && seg.pauseBeforeMs <= 0L) queueMode else TextToSpeech.QUEUE_ADD
                val uttId = if (idx == cleanPlanSegments.lastIndex) finalId else "sarah_max_${stamp}_seg$idx"
                val result = engine.speak(seg.text, speakMode, params, uttId)
                if (result != TextToSpeech.SUCCESS) {
                    allOk = false
                }
            }
            if (!allOk) {
                expectedFinalUtteranceId = null
                completionCallback = null
                _snapshot.value = _snapshot.value.copy(
                    isSpeaking = false,
                    currentUtterancePreview = "",
                    progressFraction = 0f
                )
                false
            } else {
                true
            }
        }.getOrElse {
            expectedFinalUtteranceId = null
            completionCallback = null
            _snapshot.value = _snapshot.value.copy(
                isSpeaking = false,
                currentUtterancePreview = "",
                progressFraction = 0f
            )
            false
        }
    }

    fun stop() {
        expectedFinalUtteranceId = null
        completionCallback = null
        _snapshot.value = _snapshot.value.copy(
            isSpeaking = false,
            currentUtterancePreview = "",
            progressFraction = 0f
        )
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        isShutDown = true
        completionCallback = null
        _snapshot.value = _snapshot.value.copy(
            isReady = false,
            isSpeaking = false,
            currentUtterancePreview = "",
            progressFraction = 0f
        )
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }

    companion object {

        /**
         * Scores installed Android TTS voices to pick a natural, crystal-clear US-English
         * female alto voice suitable for Max Black rather than male/robotic fallback voices.
         */
        fun selectBestMaxBlackVoice(
            voices: Collection<Voice>,
            preferredLocale: Locale = Locale.US
        ): Voice? {
            if (voices.isEmpty()) return null
            return voices.maxByOrNull { voice -> scoreVoiceForMaxBlack(voice, preferredLocale) }
        }

        internal fun scoreVoiceForMaxBlack(voice: Voice, preferredLocale: Locale = Locale.US): Int {
            var score = 0
            val nameLower = voice.name.lowercase(Locale.US)
            val loc = voice.locale

            // 1. Locale match (strongly prefer en-US Brooklyn/American English)
            if (loc.language.equals(preferredLocale.language, ignoreCase = true)) {
                score += 100
                if (loc.country.equals("US", ignoreCase = true)) {
                    score += 80
                } else if (loc.country.equals("CA", ignoreCase = true)) {
                    score += 35
                }
            } else {
                score -= 200
            }

            // 2. Clarity & audio fidelity
            score += when {
                voice.quality >= Voice.QUALITY_VERY_HIGH -> 90
                voice.quality >= Voice.QUALITY_HIGH -> 65
                voice.quality >= Voice.QUALITY_NORMAL -> 30
                else -> -20
            }

            // Prefer immediate offline high-clarity voices to eliminate cloud lag
            if (!voice.isNetworkConnectionRequired) {
                score += 45
            } else {
                score -= 10
            }

            // Low latency is crucial for snappy deadpan wit
            if (voice.latency <= Voice.LATENCY_NORMAL) {
                score += 20
            }

            // 3. Natural female clear-toned voice tokens (Google TTS & AOSP neural voices)
            val femalePreferredTokens = listOf(
                "sfg", "tpf", "iob", "sfb", "tpd", "female", "woman", "samantha", "ava", "allison", "neural", "natural"
            )
            if (femalePreferredTokens.any { nameLower.contains(it) }) {
                score += 55
            }

            // Penalize known male or heavily synthetic voice signatures
            val avoidTokens = listOf(
                "iom", "iol", "sfd", "male", "man", "espeak", "compact", "pico"
            )
            if (avoidTokens.any { nameLower.contains(it) && !nameLower.contains("female") && !nameLower.contains("woman") }) {
                score -= 70
            }

            return score
        }

        private fun describeVoice(voice: Voice): String {
            val qualityTag = when {
                voice.quality >= Voice.QUALITY_VERY_HIGH -> "Studio HD"
                voice.quality >= Voice.QUALITY_HIGH -> "Clear HD"
                else -> "Standard"
            }
            return "Max Black • ${voice.locale.toLanguageTag()} $qualityTag"
        }

        /**
         * Clamps Android TTS pitch & speech rate so the voice retains Max Black's grounded alto warmth
         * and dry Brooklyn timing without sounding muffled, distorted, or sluggish.
         */
        fun calibrateHumanProsody(
            requestedPitch: Float,
            requestedRate: Float,
            profile: VoicePersonalityProfile,
            ttsPitchBias: Float = 0f,
            ttsRateBias: Float = 0f
        ): Pair<Float, Float> {
            val biasScale = if (profile.isTerminalFormal) 0.16f else 0.28f
            val pitchBaselineFloor = when (profile.inflection) {
                VoiceInflectionStyle.NOIR_VELVET -> 0.84f
                VoiceInflectionStyle.EMPATHETIC_WARM -> 0.86f
                else -> 0.88f
            }
            val clarityPitch = (requestedPitch.coerceAtLeast(pitchBaselineFloor) + ttsPitchBias * biasScale)
                .coerceIn(0.84f, 1.06f)
            val conversationalRate = (requestedRate + 0.03f + ttsRateBias * biasScale)
                .coerceIn(0.86f, 1.12f)
            return clarityPitch to conversationalRate
        }

        /**
         * Converts markdown/code-heavy assistant responses into smooth, human-sounding spoken lines
         * suitable for Max Black vocal synthesis.
         */
        fun formatClearSpokenUtterance(
            rawText: String,
            profile: VoicePersonalityProfile
        ): String {
            val sanitized = ProsodyPlanParser.stripMarkers(rawText)
                .replace(Regex("https?://\\S+"), "a link on screen")
                .replace(Regex("```[\\s\\S]*?```"), " Check the code block on your screen. ")
                .replace(Regex("\\*\\(Delivery[^)]*\\)\\*"), "")
                .replace(Regex("([a-z])_([a-z])", RegexOption.IGNORE_CASE), "$1 $2")
                .replace("->", " to ")
                .replace("=>", " equals ")

            val base = DynamicVoicePersonalityEngine.shapeSpeechUtterance(sanitized, profile)
            // Replace long triple-dots that stall Android TTS prematurely with natural comma beats
            return base
                .replace(Regex("\\.{3,}"), ", ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
