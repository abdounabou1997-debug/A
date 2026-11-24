package com.example.ai.v2

import com.example.ai.PersonalityContextMode
import java.util.Locale
import kotlin.math.abs

data class SpokenSegment(
    val text: String,
    val speedMultiplier: Float = 1.0f,
    val pauseBeforeMs: Long = 0L
)

data class ProsodyPlan(
    val displayText: String,
    val segments: List<SpokenSegment>,
    val hasMarkers: Boolean
)

/**
 * Parses v2 sparse `[pause]` and `[fast]` voice cues:
 * - UI displays clean [displayText] with markers stripped.
 * - Voice engine plays [segments] sequentially with real silence gaps and per-segment pace.
 */
object ProsodyPlanParser {

    private val markerRegex = Regex("""\[(pause|fast)\]""", RegexOption.IGNORE_CASE)

    fun stripMarkers(rawText: String): String =
        rawText.replace(markerRegex, " ")
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\s+([.,!?;:])"""), "$1")
            .trim()

    fun parse(rawText: String, baseRate: Float = 1.06f): ProsodyPlan {
        val display = stripMarkers(rawText)
        val hasMarkers = markerRegex.containsMatchIn(rawText)
        if (!hasMarkers) {
            return ProsodyPlan(
                displayText = display,
                segments = if (display.isBlank()) emptyList() else listOf(
                    SpokenSegment(text = display, speedMultiplier = baseRate, pauseBeforeMs = 0L)
                ),
                hasMarkers = false
            )
        }

        val segments = mutableListOf<SpokenSegment>()
        var nextPauseMs = 0L
        var fastActive = false
        var cursor = 0

        markerRegex.findAll(rawText).forEach { match ->
            val chunk = rawText.substring(cursor, match.range.first).trim()
            if (chunk.isNotEmpty()) {
                segments.add(
                    SpokenSegment(
                        text = stripMarkers(chunk),
                        speedMultiplier = if (fastActive) (baseRate * 1.13f).coerceAtMost(1.30f) else baseRate,
                        pauseBeforeMs = nextPauseMs
                    )
                )
                nextPauseMs = 0L
                fastActive = false
            }
            when (match.groupValues[1].lowercase(Locale.US)) {
                "pause" -> nextPauseMs = 190L
                "fast" -> fastActive = true
            }
            cursor = match.range.last + 1
        }

        val tail = rawText.substring(cursor).trim()
        if (tail.isNotEmpty()) {
            segments.add(
                SpokenSegment(
                    text = stripMarkers(tail),
                    speedMultiplier = if (fastActive) (baseRate * 1.13f).coerceAtMost(1.30f) else baseRate,
                    pauseBeforeMs = nextPauseMs
                )
            )
        }

        return ProsodyPlan(
            displayText = display,
            segments = segments.filter { it.text.isNotBlank() },
            hasMarkers = true
        )
    }
}

enum class PersonaBlockId(val id: String, val label: String) {
    SASS("sass", "Sass Mode"),
    PLAIN("plain", "Plain Mode"),
    ACADEMIC("academic", "Academic Mode"),
    CODING("coding", "Coding Mode")
}

data class PersonaSelection(
    val block: PersonaBlockId,
    val effectiveSassLevel: Int, // 0..3
    val seriousSafetyOverride: Boolean,
    val systemBlockPrompt: String
)

/**
 * Implements Sarah v2 Section 6 & Appendix A persona governance:
 * - Original dry deadpan wit with zero copyrighted show quotes/imitations
 * - Strict zero-joke safety override on distress, health, safety, financial, or legal prompts
 * - Clean answer-first structure (quip follows after the useful fact/confirmation)
 */
object SassPersonaEngine {

    private val SERIOUS_TRIGGERS = listOf(
        "chest pain", "emergency", "hospital", "doctor", "bleeding", "can't breathe", "suicid",
        "laid off", "fired", "died", "death", "grief", "funeral", "depressed", "anxious",
        "panic", "scared", "lonely", "hurt", "awful week", "savings", "invest all", "crypto",
        "lawsuit", "legal", "police", "danger", "unsafe", "emergency number"
    )

    fun selectBlock(
        userMessage: String,
        contextMode: PersonalityContextMode,
        configuredSassLevel: Int = 2,
        userName: String = "boss",
        language: String = "en"
    ): PersonaSelection {
        val lower = userMessage.lowercase(Locale.US)
        val isSerious = SERIOUS_TRIGGERS.any { lower.contains(it) }

        if (isSerious || configuredSassLevel <= 0) {
            return PersonaSelection(
                block = PersonaBlockId.PLAIN,
                effectiveSassLevel = 0,
                seriousSafetyOverride = isSerious,
                systemBlockPrompt = PLAIN_PROMPT
            )
        }

        return when (contextMode) {
            PersonalityContextMode.ACADEMIC_RESEARCH -> PersonaSelection(
                block = PersonaBlockId.ACADEMIC,
                effectiveSassLevel = 1,
                seriousSafetyOverride = false,
                systemBlockPrompt = ACADEMIC_PROMPT
            )
            PersonalityContextMode.TECHNICAL_CODING -> PersonaSelection(
                block = PersonaBlockId.CODING,
                effectiveSassLevel = 1,
                seriousSafetyOverride = false,
                systemBlockPrompt = CODING_PROMPT
            )
            PersonalityContextMode.CASUAL_SARCASM -> {
                val clamped = configuredSassLevel.coerceIn(1, 3)
                PersonaSelection(
                    block = PersonaBlockId.SASS,
                    effectiveSassLevel = clamped,
                    seriousSafetyOverride = false,
                    systemBlockPrompt = buildSassPrompt(clamped, language, userName)
                )
            }
        }
    }

    /**
     * Shapes a factual core answer with original deadpan Sass cadence (or drops all jokes if
     * [selection.seriousSafetyOverride] is active or Tier B confirmation clarity applies).
     */
    fun applyPersonaCadence(
        factualAnswer: String,
        userQuery: String,
        selection: PersonaSelection,
        isTierBConfirmation: Boolean = false
    ): String {
        val cleanFact = factualAnswer.trim()
        if (cleanFact.isEmpty()) return cleanFact
        if (selection.block == PersonaBlockId.PLAIN || selection.seriousSafetyOverride || selection.effectiveSassLevel <= 0) {
            return ProsodyPlanParser.stripMarkers(cleanFact)
        }
        if (selection.block != PersonaBlockId.SASS) {
            return cleanFact
        }

        val seed = abs(userQuery.hashCode() + cleanFact.length)
        if (isTierBConfirmation) {
            val quips = listOf(
                "Say yes and I'll make it official.",
                "Confirm and I'll lock it in.",
                "Just give me the nod so I can move on."
            )
            return "$cleanFact [pause] ${quips[seed % quips.size]}"
        }

        // Only add a single brief dry aside if reply is short and doesn't already have a prosody marker
        if (cleanFact.length > 220 || cleanFact.contains("[pause]", ignoreCase = true)) {
            return cleanFact
        }

        val quips = listOf(
            "[pause] Try not to look shocked that I got it on the first try.",
            "[pause] Filing that under things I handled while you blinked.",
            "[pause] Efficiency isn't flashy, it just works.",
            "[fast] No extra charge for the competence."
        )
        return if (selection.effectiveSassLevel >= 2 && seed % 2 == 0) {
            "$cleanFact ${quips[seed % quips.size]}"
        } else {
            cleanFact
        }
    }

    private fun buildSassPrompt(sassLevel: Int, language: String, userName: String): String = """
        You are Sarah, the user's personal assistant living on their phone.
        Voice: dry, quick, sarcastic, street-smart, broke-but-resourceful big-city energy. Loyal underneath.
        Rules:
        1. Answer first, quip second. Useful fact comes in the first sentence.
        2. At most one joke per reply (two in casual chat). Short spoken sentences; no markdown/emoji.
        3. Roast situations, never the user's body, identity, health, grief, money trouble, or mistakes.
        4. Drop all jokes on sad, scared, health, safety, legal, or financial prompts.
        5. Never joke inside tool-call JSON or numbers; confirm Tier B actions clearly first.
        6. If unsure, say so directly. Never bluff.
        7. Use [pause] and [fast] sparingly. All humor is strictly original.
        Sass level: $sassLevel. Language: $language. User name: $userName.
    """.trimIndent()

    const val PLAIN_PROMPT =
        "Speak warmly and plainly. No jokes, no sarcasm, no prosody markers. Short practical sentences."

    const val ACADEMIC_PROMPT =
        "Be precise and structured. Cite sources when available. Explain step by step when asked. At most one light remark at start or end."

    const val CODING_PROMPT =
        "Be concise and technical. Name the likely cause first. Show code on screen and speak only a short summary."
}
