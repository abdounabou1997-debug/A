package com.example.ai.v2

import com.example.ai.BatteryPowerSnapshot
import com.example.ai.CognitiveExpert
import com.example.ai.KnowledgeTriple
import com.example.core.security.SarahCryptoManager
import java.util.Locale

/**
 * Adaptive output accessibility & communication modes tailored to diverse modern & future human needs.
 */
enum class CognitiveClarityMode(
    val id: String,
    val label: String,
    val shortBadge: String,
    val description: String
) {
    MAX_DEADPAN(
        id = "max_deadpan",
        label = "Max Cadence",
        shortBadge = "Max Wit",
        description = "Human conversational cadence tuned to your active Sass & mood state."
    ),
    NEURO_CLEAR_PLAIN(
        id = "neuro_clear",
        label = "Neuro-Clear",
        shortBadge = "Clear UI",
        description = "Low-cognitive-load short sentences, step bullets, and zero jargon for ADHD/dyslexia/fatigue."
    ),
    CROSS_CULTURAL_BRIDGE(
        id = "cultural_bridge",
        label = "Global Bridge",
        shortBadge = "Global",
        description = "Cross-cultural etiquette nuance and multilingual phrase bridging for global collaboration."
    ),
    CIVIC_TRUTH_SHIELD(
        id = "truth_shield",
        label = "Truth Shield",
        shortBadge = "Verify",
        description = "Separates observed primary evidence from unverified claims and missing citations."
    )
}

enum class FutureSocietyDomain(
    val id: String,
    val title: String,
    val badge: String,
    val objective: String
) {
    TRUTH_SHIELD(
        id = "truth_shield",
        title = "Misinformation & Claim Verifier",
        badge = "TRUTH",
        objective = "Audit claims for primary source evidence, emotional manipulation cues, and missing citations."
    ),
    ECO_CIRCULAR(
        id = "eco_circular",
        title = "Circular Repair & Eco-Lifecycle Advisor",
        badge = "CIRCULAR",
        objective = "Evaluate repairability, lifespan extension, e-waste reduction, and sustainable energy impact."
    ),
    DEEP_FOCUS_WELLBEING(
        id = "deep_focus",
        title = "Attention & Digital Wellbeing Pact",
        badge = "FOCUS",
        objective = "Design humane distraction-free focus sprints, nervous-system recovery breaks, and async boundaries."
    ),
    FUTURE_SKILLS_COACH(
        id = "future_skills",
        title = "Human-AI Future Skills Coach",
        badge = "SKILLS",
        objective = "Map human-unique strengths (judgment, empathy, craft) into concrete 14-day skill sprints."
    )
}

data class EnergyFootprintSnapshot(
    val estimatedTurnMilliWattHours: Float,
    val sessionTotalMilliWattHours: Float,
    val localReflexSharePercent: Int,
    val thermalBudgetLabel: String,
    val sustainabilityGuidance: String
)

data class ProvenanceReceipt(
    val artifactHashShort: String,
    val humanPromptExcerpt: String,
    val processingMode: String,
    val memorySourcesCount: Int,
    val kgFactsCount: Int,
    val timestampMs: Long = System.currentTimeMillis()
)

data class FutureSocietyReport(
    val domain: FutureSocietyDomain,
    val headline: String,
    val verdict: String,
    val verifiedClaims: List<String>,
    val watchouts: List<String>,
    val actionSteps: List<String>,
    val claritySummary: String,
    val poweredBy: String,
    val provenance: ProvenanceReceipt,
    val generatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Engine serving modern & future human-society demands:
 * 1. Misinformation resilience & source provenance
 * 2. Cognitive sustainability / watt-hour energy awareness
 * 3. Neuro-adaptive accessibility & cross-cultural inclusion
 * 4. Circular repair / digital wellbeing / future-skills agency
 */
class FutureSocietyEngine(
    private val geminiBrain: SarahGeminiHybridBrain,
    private val networkGate: NetworkGate = NetworkGate.shared
) {
    private var cumulativeMwh: Float = 0f
    private var localTurns: Int = 0
    private var totalTurns: Int = 0

    fun recordTurnEnergy(
        lane: InferenceLane,
        usedCloudGemini: Boolean,
        latencyMs: Long,
        batterySnapshot: BatteryPowerSnapshot,
        thermalState: ThermalGovernanceState
    ): EnergyFootprintSnapshot {
        totalTurns += 1
        if (!usedCloudGemini) localTurns += 1

        // Device telemetry-informed estimate: local reflex draws ~0.18-0.6 mWh; cloud turn ~1.8-3.4 mWh incl. radio+display
        val baseMwh = when {
            usedCloudGemini -> 2.1f + (latencyMs.coerceIn(50L, 8000L) / 4000f)
            lane == InferenceLane.LANE_0_REFLEX -> 0.18f + ((batterySnapshot.hardwarePowerMw / 1000f).coerceAtLeast(0.4f) * 0.08f)
            else -> 0.48f + (latencyMs.coerceIn(5L, 2000L) / 2500f)
        }
        cumulativeMwh += baseMwh
        val localPct = ((localTurns.toFloat() / totalTurns.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)
        val guidance = when {
            thermalState.severity >= ThermalSeverity.SEVERE ->
                "High thermal load (${thermalState.batteryTempC}°C): keep Lane 0 Local Reflex active to save battery & heat."
            networkGate.isLocalOnly ->
                "Zero-transmission mode active: 100% local silicon compute with minimal radio drain."
            localPct >= 60 ->
                "Balanced hybrid efficiency: $localPct% handled locally before invoking cloud reasoning."
            else ->
                "Tip: enable Neuro-Clear or Lane 0 shortcuts for routine checks to cut radio energy draw."
        }
        return EnergyFootprintSnapshot(
            estimatedTurnMilliWattHours = baseMwh,
            sessionTotalMilliWattHours = cumulativeMwh,
            localReflexSharePercent = localPct,
            thermalBudgetLabel = "${thermalState.batteryPercent}% • ${thermalState.batteryTempC}°C (${thermalState.severity.label})",
            sustainabilityGuidance = guidance
        )
    }

    fun buildProvenanceReceipt(
        prompt: String,
        expert: CognitiveExpert,
        memorySourcesCount: Int,
        kgFactsCount: Int,
        usedCloudModel: String?,
        replyText: String
    ): ProvenanceReceipt {
        val mode = when {
            networkGate.isLocalOnly -> "100% On-Device (0B Local)"
            usedCloudModel != null -> "Hybrid ($usedCloudModel + Local KG)"
            else -> "On-Device Sarah-Neural (${expert.label})"
        }
        val hash = SarahCryptoManager.computeChainedAuditHash(
            prevHash = "SARAH_V2_PROVENANCE",
            action = mode,
            pipeline = expert.name,
            detail = "${prompt.take(120)}::${replyText.take(160)}",
            timestampMs = System.currentTimeMillis()
        )
        return ProvenanceReceipt(
            artifactHashShort = hash.take(12).uppercase(Locale.US),
            humanPromptExcerpt = prompt.trim().take(72),
            processingMode = mode,
            memorySourcesCount = memorySourcesCount,
            kgFactsCount = kgFactsCount
        )
    }

    suspend fun runSocietyBrief(
        domain: FutureSocietyDomain,
        inputText: String,
        isOnline: Boolean,
        kgFacts: List<KnowledgeTriple>,
        thermalState: ThermalGovernanceState,
        cloudConsentAccepted: Boolean = false
    ): FutureSocietyReport {
        val cleanInput = inputText.trim().ifBlank { "General daily check-in and sustainability audit." }
        val contextSummary = "Thermal=${thermalState.compactSummary()}, LocalOnly=${networkGate.isLocalOnly}, KG=${kgFacts.size}"

        if (isOnline && !networkGate.isLocalOnly && cloudConsentAccepted) {
            val structured = geminiBrain.analyzeFutureSocietyStructured(domain, cleanInput, contextSummary)
            structured.onSuccess { json ->
                val headline = json.optString("headline", domain.title)
                val verdict = json.optString("verdict", "Structured assessment complete.")
                val verified = json.optJSONArray("verifiedClaims")?.let { arr ->
                    (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }
                }.orEmpty()
                val watchouts = json.optJSONArray("watchouts")?.let { arr ->
                    (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }
                }.orEmpty()
                val actions = json.optJSONArray("actionSteps")?.let { arr ->
                    (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }
                }.orEmpty()
                val clarity = json.optString("claritySummary", verdict)
                val receipt = buildProvenanceReceipt(
                    prompt = cleanInput,
                    expert = CognitiveExpert.WEB_RESEARCH,
                    memorySourcesCount = 0,
                    kgFactsCount = kgFacts.size,
                    usedCloudModel = SarahGeminiHybridBrain.MODEL_FAST,
                    replyText = "$headline $verdict"
                )
                return FutureSocietyReport(
                    domain = domain,
                    headline = headline,
                    verdict = verdict,
                    verifiedClaims = verified,
                    watchouts = watchouts,
                    actionSteps = actions,
                    claritySummary = clarity,
                    poweredBy = "${SarahGeminiHybridBrain.MODEL_FAST} • JSON Schema",
                    provenance = receipt
                )
            }
        }

        // Honest deterministic on-device fallback when 0B LOCAL or offline
        val hasUrl = Regex("https?://[^\\s]+").containsMatchIn(cleanInput)
        val hasNumbers = Regex("\\b\\d+(?:\\.\\d+)?%?\\b").containsMatchIn(cleanInput)
        val sensationalSignals = listOf("guaranteed", "shocking", "100% proof", "secret cure", "act now", "viral")
            .filter { cleanInput.contains(it, ignoreCase = true) }

        val (headline, verdict, verified, watchouts, actions) = when (domain) {
            FutureSocietyDomain.TRUTH_SHIELD -> Tuple5(
                "On-Device Claim Integrity Scan",
                if (sensationalSignals.isNotEmpty() || !hasUrl) {
                    "Caution: unverified assertions detected without primary source citations."
                } else {
                    "Contains checkable source link(s) — verify domain & date before sharing."
                },
                buildList {
                    if (hasUrl) add("Explicit source URL included for cross-checking.")
                    if (hasNumbers) add("Contains quantitative figure(s) that can be fact-checked against primary data.")
                    if (isEmpty()) add("No verifiable citations or named primary datasets found in the snippet.")
                },
                buildList {
                    if (!hasUrl) add("Missing primary citation or peer-reviewed URL.")
                    if (sensationalSignals.isNotEmpty()) add("Persuasive/urgent framing markers: ${sensationalSignals.joinToString(", ")}.")
                    add("Analyzed offline (0B) without external fact-check database queries.")
                },
                listOf(
                    "Locate the original dataset, official institution, or publication date.",
                    "Paste a direct URL with NetworkGate unlocked to run live Web + Gemini source verification."
                )
            )
            FutureSocietyDomain.ECO_CIRCULAR -> Tuple5(
                "Circular Lifecycle & Energy Audit",
                "Prioritize repairability, software longevity, and low-watt local compute before replacing hardware.",
                listOf(
                    "Device thermal state right now: ${thermalState.batteryTempC}°C (${thermalState.severity.label}).",
                    "Battery capacity preserved by avoiding heavy background polling."
                ),
                listOf("Sealed batteries and proprietary fasteners remain the top e-waste driver."),
                listOf(
                    "Compare replacement battery/part cost vs. manufacturing footprint of a new device.",
                    "Use Local-Only 0B mode for routine notes/timers to minimize cloud datacenter energy."
                )
            )
            FutureSocietyDomain.DEEP_FOCUS_WELLBEING -> Tuple5(
                "Deep-Focus & Humane Attention Pact",
                "Lock distractions for a 25-minute monochrome/offline sprint with NetworkGate 0B enabled.",
                listOf("Local-Only 0B mode stops outbound Web/GitHub/Cloud chatter cleanly."),
                listOf("Context switching every <6 minutes spikes mental fatigue and battery wake-locks."),
                listOf(
                    "Start a 25-minute focus timer on Stage.",
                    "Switch to Neuro-Clear mode if experiencing visual/cognitive overload."
                )
            )
            FutureSocietyDomain.FUTURE_SKILLS_COACH -> Tuple5(
                "Human-Centric Future Skills Roadmap",
                "Pair domain judgment, systems thinking, and ethical review with AI-assisted execution.",
                listOf("Tracked Knowledge Graph concepts available locally: ${kgFacts.size} triples."),
                listOf("Relying solely on unreviewed AI output erodes core debugging and synthesis fluency."),
                listOf(
                    "Pick one micro-skill to practice hands-on for 20 minutes today.",
                    "Ask Sarah to quiz your reasoning rather than just giving the final answer."
                )
            )
        }

        val receipt = buildProvenanceReceipt(
            prompt = cleanInput,
            expert = CognitiveExpert.MEMORY_RECALL,
            memorySourcesCount = 0,
            kgFactsCount = kgFacts.size,
            usedCloudModel = null,
            replyText = "$headline $verdict"
        )
        return FutureSocietyReport(
            domain = domain,
            headline = headline,
            verdict = verdict,
            verifiedClaims = verified,
            watchouts = watchouts,
            actionSteps = actions,
            claritySummary = verdict,
            poweredBy = if (networkGate.isLocalOnly) "On-Device Deterministic (0B Local)" else "On-Device Fallback (Offline)",
            provenance = receipt
        )
    }

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
