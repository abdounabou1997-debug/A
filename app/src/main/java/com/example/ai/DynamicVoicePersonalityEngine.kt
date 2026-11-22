package com.example.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Expressive vocal inflection regimes produced by [DynamicVoicePersonalityEngine]
 * to shift Android TextToSpeech prosody and spoken phrasing by Context Mode.
 */
enum class VoiceInflectionStyle(
    val label: String,
    val cadenceHint: String
) {
    FORMAL_PRECISION(
        label = "Formal & Crisp",
        cadenceHint = "Measured articulation, authoritative precision, zero filler"
    ),
    ANALYTICAL_AUTHORITATIVE(
        label = "Analytical & Measured",
        cadenceHint = "Structured pacing, composed intonation, deliberate clause breaks"
    ),
    EMPATHETIC_WARM(
        label = "Empathetic & Grounded",
        cadenceHint = "Warm lower tone, gentle unhurried cadence, supportive emphasis"
    ),
    DEADPAN_WIT(
        label = "Deadpan Wit",
        cadenceHint = "Dry Brooklyn alto timing with crisp punchline drop"
    ),
    ENERGIZED_BANTER(
        label = "Playful & Lively",
        cadenceHint = "Lifted pitch inflection, brisk energetic tempo"
    ),
    NOIR_VELVET(
        label = "Husky Noir Velvet",
        cadenceHint = "Low smoky resonance, unhurried late-night delivery"
    )
}

/**
 * Snapshot of the currently active vocal delivery calibration.
 */
data class VoicePersonalityProfile(
    val contextMode: PersonalityContextMode = PersonalityContextMode.CASUAL_SARCASM,
    val inflection: VoiceInflectionStyle = VoiceInflectionStyle.DEADPAN_WIT,
    val pitch: Float = 0.87f,
    val speechRate: Float = 0.94f,
    val expressiveness: Float = 0.72f,
    val pauseCadenceMs: Long = 240L,
    val isTerminalFormal: Boolean = false,
    val summaryBadge: String = "Deadpan Wit • 0.87x / 0.94x"
)

/**
 * Dynamic Voice Personality Engine for Sarah AI.
 *
 * Adjusts TTS pitch, speed (`speechRate`), and emotional inflection phrasing in real time
 * based on Sarah AI's active [PersonalityContextMode], operational mode (e.g., formal crisp
 * cadence for terminal commands vs. empathetic warmth for personal/vulnerable conversation),
 * modulated [PersonalityTraitWeights], and live [SensorAffectSnapshot].
 */
class DynamicVoicePersonalityEngine(
    initialContextMode: PersonalityContextMode = PersonalityContextMode.CASUAL_SARCASM
) {
    private val _activeProfile = MutableStateFlow(
        baselineForContextMode(initialContextMode, adultModeUnlocked = false)
    )
    val activeProfile: StateFlow<VoicePersonalityProfile> = _activeProfile.asStateFlow()

    /**
     * Immediately recalibrates the engine when the user or orchestrator switches [PersonalityContextMode].
     */
    fun onContextModeChanged(
        mode: PersonalityContextMode,
        adultModeUnlocked: Boolean = false
    ): VoicePersonalityProfile {
        val next = baselineForContextMode(mode, adultModeUnlocked)
        _activeProfile.value = next
        return next
    }

    /**
     * Resolves a context-aware [VoicePersonalityProfile] factoring in Context Mode,
     * terminal/CLI execution state, emotional affect, conversational seriousness, and trait weights.
     */
    fun resolveProfile(
        contextMode: PersonalityContextMode,
        weights: PersonalityTraitWeights = contextMode.defaultWeights,
        analysis: ConversationalContextAnalysis? = null,
        sentiment: SentimentProfile? = null,
        affect: SensorAffectSnapshot? = null,
        isTerminalCommand: Boolean = false,
        isCodingOrSystemExpert: Boolean = false,
        adultModeUnlocked: Boolean = false,
        updateState: Boolean = true
    ): VoicePersonalityProfile {
        val w = weights.clamped()
        val vulnerability = sentiment?.vulnerability ?: 0f
        val playfulness = sentiment?.playfulness ?: 0f

        val isEmpatheticNeed = !isTerminalCommand && (
            analysis?.seriousness == ConversationSeriousness.REAL_TALK_SERIOUS ||
                analysis?.subject == ConversationSubject.EMOTIONAL_SUPPORT ||
                analysis?.need == UserNeed.VENTING ||
                vulnerability >= 0.42f ||
                affect?.state == PredictedEmotionalState.EXHAUSTED_DRAINED ||
                affect?.state == PredictedEmotionalState.WIRED_ANXIOUS ||
                affect?.state == PredictedEmotionalState.RESTLESS_FRUSTRATED ||
                (w.warmLoyalty >= 0.80f && w.sarcasm <= 0.55f)
            )

        val isAdultNoir = !isTerminalCommand && adultModeUnlocked && (
            analysis?.isAdultTopic == true ||
                analysis?.seriousness == ConversationSeriousness.INTIMATE_ADULT ||
                affect?.state == PredictedEmotionalState.LATE_NIGHT_INTIMATE ||
                w.candor18Plus >= 0.80f
            )

        val isPlayfulBanter = !isTerminalCommand && !isEmpatheticNeed &&
            contextMode == PersonalityContextMode.CASUAL_SARCASM && (
            playfulness >= 0.45f ||
                analysis?.seriousness == ConversationSeriousness.PLAYFUL_ROAST ||
                affect?.state == PredictedEmotionalState.ENERGIZED_PLAYFUL
            )

        val profile = when {
            // 1. Terminal commands (or system/coding operations in Technical mode) -> Formal & Crisp
            isTerminalCommand || (isCodingOrSystemExpert && contextMode == PersonalityContextMode.TECHNICAL_CODING) -> {
                val basePitch = if (isTerminalCommand) 0.95f else 0.93f
                val baseRate = if (isTerminalCommand) 1.04f else 1.01f
                val pitch = (basePitch + (w.quickWit - 0.6f) * 0.02f).coerceIn(0.90f, 1.02f)
                val rate = (baseRate + (w.quickWit - 0.6f) * 0.04f).coerceIn(0.96f, 1.10f)
                buildProfile(
                    contextMode = contextMode,
                    inflection = VoiceInflectionStyle.FORMAL_PRECISION,
                    pitch = pitch,
                    speechRate = rate,
                    expressiveness = 0.24f,
                    pauseCadenceMs = 150L,
                    isTerminalFormal = isTerminalCommand || isCodingOrSystemExpert
                )
            }

            // 2. Empathetic conversation -> Warm lower tone & gentle unhurried pace
            isEmpatheticNeed -> {
                val pitch = (0.83f - vulnerability * 0.03f + (w.warmLoyalty - 0.55f) * 0.03f)
                    .coerceIn(0.77f, 0.87f)
                val rate = (0.85f - vulnerability * 0.04f)
                    .coerceIn(0.78f, 0.90f)
                buildProfile(
                    contextMode = contextMode,
                    inflection = VoiceInflectionStyle.EMPATHETIC_WARM,
                    pitch = pitch,
                    speechRate = rate,
                    expressiveness = 0.88f,
                    pauseCadenceMs = 360L,
                    isTerminalFormal = false
                )
            }

            // 3. 18+ Noir Velvet -> Low husky cadence
            isAdultNoir -> {
                val pitch = (0.80f - w.candor18Plus * 0.03f).coerceIn(0.75f, 0.84f)
                val rate = (0.86f - w.warmLoyalty * 0.02f).coerceIn(0.80f, 0.91f)
                buildProfile(
                    contextMode = contextMode,
                    inflection = VoiceInflectionStyle.NOIR_VELVET,
                    pitch = pitch,
                    speechRate = rate,
                    expressiveness = 0.82f,
                    pauseCadenceMs = 340L,
                    isTerminalFormal = false
                )
            }

            // 4. Technical Coding context mode -> Crisp focused engineering cadence
            contextMode == PersonalityContextMode.TECHNICAL_CODING -> {
                val pitch = (0.93f + (w.quickWit - 0.5f) * 0.03f).coerceIn(0.89f, 0.99f)
                val rate = (1.01f + (w.quickWit - 0.5f) * 0.04f).coerceIn(0.95f, 1.08f)
                buildProfile(
                    contextMode = contextMode,
                    inflection = VoiceInflectionStyle.FORMAL_PRECISION,
                    pitch = pitch,
                    speechRate = rate,
                    expressiveness = 0.36f,
                    pauseCadenceMs = 175L,
                    isTerminalFormal = isCodingOrSystemExpert
                )
            }

            // 5. Academic Research context mode -> Structured analytical voice
            contextMode == PersonalityContextMode.ACADEMIC_RESEARCH -> {
                val pitch = (0.89f + (w.warmLoyalty - 0.5f) * 0.02f).coerceIn(0.85f, 0.94f)
                val rate = (0.90f + (w.quickWit - 0.5f) * 0.03f).coerceIn(0.84f, 0.96f)
                buildProfile(
                    contextMode = contextMode,
                    inflection = VoiceInflectionStyle.ANALYTICAL_AUTHORITATIVE,
                    pitch = pitch,
                    speechRate = rate,
                    expressiveness = 0.48f,
                    pauseCadenceMs = 290L,
                    isTerminalFormal = false
                )
            }

            // 6. Playful banter in Casual Sarcasm mode
            isPlayfulBanter -> {
                val pitch = (0.94f + w.sass * 0.03f).coerceIn(0.89f, 1.02f)
                val rate = (1.01f + w.quickWit * 0.04f).coerceIn(0.95f, 1.09f)
                buildProfile(
                    contextMode = contextMode,
                    inflection = VoiceInflectionStyle.ENERGIZED_BANTER,
                    pitch = pitch,
                    speechRate = rate,
                    expressiveness = 0.92f,
                    pauseCadenceMs = 200L,
                    isTerminalFormal = false
                )
            }

            // 7. Default Max Black Deadpan Wit baseline
            else -> {
                val pitch = (0.87f + w.sass * 0.02f - w.sarcasm * 0.03f).coerceIn(0.80f, 0.93f)
                val rate = (0.94f + w.quickWit * 0.03f - w.warmLoyalty * 0.02f).coerceIn(0.86f, 1.01f)
                buildProfile(
                    contextMode = contextMode,
                    inflection = VoiceInflectionStyle.DEADPAN_WIT,
                    pitch = pitch,
                    speechRate = rate,
                    expressiveness = 0.74f,
                    pauseCadenceMs = 245L,
                    isTerminalFormal = false
                )
            }
        }

        if (updateState) {
            _activeProfile.value = profile
        }
        return profile
    }

    /**
     * Shapes terminal command commentary to match formal/crisp vs. contextual tone cleanly.
     */
    fun formatTerminalCommentary(
        command: String,
        exitCode: Int,
        isBlocked: Boolean,
        durationMs: Long
    ): String {
        return when {
            isBlocked ->
                "Security policy blocked `$command` inside the local sandbox. No host state was modified."
            exitCode == 0 ->
                "Executed `$command` in the local sandbox. Completed with exit code 0 in ${durationMs}ms."
            else ->
                "Executed `$command` in the local sandbox. Process terminated with exit code $exitCode (${durationMs}ms)."
        }
    }

    companion object {
        fun baselineForContextMode(
            mode: PersonalityContextMode,
            adultModeUnlocked: Boolean = false
        ): VoicePersonalityProfile {
            return when {
                adultModeUnlocked && mode == PersonalityContextMode.CASUAL_SARCASM -> buildProfile(
                    contextMode = mode,
                    inflection = VoiceInflectionStyle.NOIR_VELVET,
                    pitch = 0.80f,
                    speechRate = 0.86f,
                    expressiveness = 0.82f,
                    pauseCadenceMs = 340L,
                    isTerminalFormal = false
                )
                mode == PersonalityContextMode.TECHNICAL_CODING -> buildProfile(
                    contextMode = mode,
                    inflection = VoiceInflectionStyle.FORMAL_PRECISION,
                    pitch = 0.94f,
                    speechRate = 1.02f,
                    expressiveness = 0.34f,
                    pauseCadenceMs = 170L,
                    isTerminalFormal = false
                )
                mode == PersonalityContextMode.ACADEMIC_RESEARCH -> buildProfile(
                    contextMode = mode,
                    inflection = VoiceInflectionStyle.ANALYTICAL_AUTHORITATIVE,
                    pitch = 0.89f,
                    speechRate = 0.90f,
                    expressiveness = 0.48f,
                    pauseCadenceMs = 290L,
                    isTerminalFormal = false
                )
                else -> buildProfile(
                    contextMode = mode,
                    inflection = VoiceInflectionStyle.DEADPAN_WIT,
                    pitch = 0.87f,
                    speechRate = 0.94f,
                    expressiveness = 0.74f,
                    pauseCadenceMs = 245L,
                    isTerminalFormal = false
                )
            }
        }

        private fun buildProfile(
            contextMode: PersonalityContextMode,
            inflection: VoiceInflectionStyle,
            pitch: Float,
            speechRate: Float,
            expressiveness: Float,
            pauseCadenceMs: Long,
            isTerminalFormal: Boolean
        ): VoicePersonalityProfile {
            val badge = "${inflection.label} • ${"%.2f".format(Locale.US, pitch)}x / ${"%.2f".format(Locale.US, speechRate)}x"
            return VoicePersonalityProfile(
                contextMode = contextMode,
                inflection = inflection,
                pitch = pitch,
                speechRate = speechRate,
                expressiveness = expressiveness,
                pauseCadenceMs = pauseCadenceMs,
                isTerminalFormal = isTerminalFormal,
                summaryBadge = badge
            )
        }

        /**
         * Shapes spoken text punctuation and strips markdown/stage cues so Android `TextToSpeech`
         * delivers natural emotional inflection matching [profile].
         */
        fun shapeSpeechUtterance(
            rawText: String,
            profile: VoicePersonalityProfile
        ): String {
            val stripped = rawText
                .replace(Regex("\\*\\(Delivery[^)]*\\)\\*"), "")
                .replace(Regex("[*`#•]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            val shaped = when (profile.inflection) {
                VoiceInflectionStyle.FORMAL_PRECISION -> {
                    stripped
                        .replace(Regex("^(Honestly|Look|Yeah|Hey|Okay),\\s+", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("\\s*[—–]+\\s*"), ". ")
                        .replace(Regex("!+"), ".")
                        .replace("...", ".")
                }
                VoiceInflectionStyle.ANALYTICAL_AUTHORITATIVE -> {
                    stripped
                        .replace(Regex("\\s*[—–]+\\s*"), "; ")
                        .replace(Regex("!+"), ".")
                }
                VoiceInflectionStyle.EMPATHETIC_WARM -> {
                    stripped
                        .replace(Regex("\\s*[—–]+\\s*"), "... ")
                        .replace(Regex("!{2,}"), ".")
                }
                VoiceInflectionStyle.NOIR_VELVET -> {
                    stripped
                        .replace(Regex("\\s*[—–]+\\s*"), "... ")
                }
                VoiceInflectionStyle.ENERGIZED_BANTER -> {
                    stripped
                        .replace(Regex("\\s*[—–]+\\s*"), ", ")
                }
                VoiceInflectionStyle.DEADPAN_WIT -> {
                    stripped
                        .replace(Regex("\\s*[—–]+\\s*"), "... ")
                }
            }
                .replace(Regex("\\s+"), " ")
                .trim()

            return if (shaped.length <= 460) {
                shaped
            } else {
                shaped.take(460).substringBeforeLast(" ").ifBlank { shaped.take(460) }
            }
        }
    }
}
