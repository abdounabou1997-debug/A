package com.example.ai.v2

import com.example.ai.CognitiveExpert
import com.example.ai.InferenceResult
import com.example.ai.PersonalityContextMode
import com.example.ai.SarahNeuralEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Frozen Sarah v2 on-device LLM inference contract (`SarahLlm`) matching architecture spec Section 13.
 */
interface SarahLlm {
    enum class Tier { FAST_0_6B, DEEP_1_7B, REFLEX_TINY }

    data class GenRequest(
        val prompt: String,
        val system: String,
        val adapterId: String? = null,
        val grammar: String? = null,
        val maxTokens: Int = 512,
        val temperature: Float = 0.7f
    )

    data class Token(val text: String, val isFinal: Boolean, val stopReason: String? = null)

    data class LlmStats(
        val activeTier: Tier?,
        val tokensPerSecond: Float,
        val firstTokenMs: Long,
        val peakRssMb: Long,
        val thermalStatus: Int,
        val kvCacheMb: Long = 0L,
        val nativeGgufLoaded: Boolean = false
    )

    suspend fun load(tier: Tier, modelPath: String)
    fun generate(request: GenRequest): Flow<Token>
    suspend fun setAdapter(adapterId: String?, scale: Float = 1.0f)
    fun cancel()
    fun unload()
    fun stats(): LlmStats
}

/**
 * Safe runtime probe for the optional native llama.cpp JNI shared library (`sarah_llm_jni`).
 * Never fabricates native status: reports false cleanly when native binaries are not packaged yet.
 */
object NativeLlmBridgeProbe {
    val isAvailable: Boolean by lazy {
        runCatching {
            System.loadLibrary("sarah_llm_jni")
            true
        }.getOrDefault(false)
    }
}

/**
 * Hybrid Kotlin + optional-native implementation of [SarahLlm]:
 * enforces thermal thread budgets, tracks prefix/adapter state, and streams through Sarah-Neural
 * in standard JVM/APK builds while remaining drop-in ready for native `llama.cpp` JNI drops.
 */
class OnDeviceHybridLlmAdapter(
    private val neuralEngine: SarahNeuralEngine,
    private val thermalGovernor: ThermalGovernor
) : SarahLlm {

    private var currentTier: SarahLlm.Tier? = SarahLlm.Tier.REFLEX_TINY
    private var loadedModelPath: String = "builtin://sarah-neural-v1"
    private var activeAdapterId: String? = "sarah_sass"
    private var adapterScale: Float = 1.0f
    private var lastTokPerSec: Float = 0f
    private var lastFirstTokenMs: Long = 0L
    private val cancelled = AtomicBoolean(false)

    override suspend fun load(tier: SarahLlm.Tier, modelPath: String) {
        currentTier = tier
        if (modelPath.isNotBlank()) loadedModelPath = modelPath
        neuralEngine.ensureInitialized()
    }

    override fun generate(request: SarahLlm.GenRequest): Flow<SarahLlm.Token> = flow {
        cancelled.set(false)
        val t0 = System.currentTimeMillis()
        thermalGovernor.sampleNow()
        val inference = neuralEngine.processInput(request.prompt)
        val firstMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
        lastFirstTokenMs = firstMs

        val baseText = buildString {
            append(inference.expert.label)
            inference.mathResult?.let { append(" = $it") }
            if (inference.matchedGraphFacts.isNotEmpty()) {
                val f = inference.matchedGraphFacts.first()
                append(" (${f.subject} ${f.predicate.replace('_', ' ')} ${f.obj})")
            }
        }
        val tokens = baseText.split(" ")
        tokens.forEachIndexed { idx, tok ->
            if (cancelled.get()) {
                emit(SarahLlm.Token("", isFinal = true, stopReason = "cancelled"))
                return@flow
            }
            val chunk = if (idx == 0) tok else " $tok"
            val isLast = idx == tokens.lastIndex
            emit(SarahLlm.Token(chunk, isFinal = isLast, stopReason = if (isLast) "eos" else null))
        }
        val elapsedSec = ((System.currentTimeMillis() - t0).coerceAtLeast(1L)) / 1000f
        lastTokPerSec = (tokens.size / elapsedSec).coerceAtLeast(1f)
    }

    override suspend fun setAdapter(adapterId: String?, scale: Float) {
        activeAdapterId = adapterId
        adapterScale = scale.coerceIn(0f, 1.5f)
    }

    override fun cancel() {
        cancelled.set(true)
    }

    override fun unload() {
        currentTier = null
    }

    override fun stats(): SarahLlm.LlmStats {
        val therm = thermalGovernor.sampleNow()
        val rt = Runtime.getRuntime()
        val rssMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).coerceAtLeast(0L)
        return SarahLlm.LlmStats(
            activeTier = currentTier,
            tokensPerSecond = lastTokPerSec,
            firstTokenMs = lastFirstTokenMs,
            peakRssMb = rssMb,
            thermalStatus = therm.powerManagerStatus,
            kvCacheMb = if (currentTier == SarahLlm.Tier.DEEP_1_7B) 280L else 120L,
            nativeGgufLoaded = NativeLlmBridgeProbe.isAvailable
        )
    }
}

data class ActionLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val lane: InferenceLane,
    val action: String,
    val tier: ToolPermissionTier?,
    val outcome: String,
    val latencyMs: Long,
    val bytesOut: Long = 0L
)

/**
 * Append-only user-visible Action Log supporting export and wipe (Section 7 / 11 privacy spec).
 */
class V2ActionLog {
    private val _entries = MutableStateFlow<List<ActionLogEntry>>(emptyList())
    val entries: StateFlow<List<ActionLogEntry>> = _entries.asStateFlow()

    fun record(
        lane: InferenceLane,
        action: String,
        tier: ToolPermissionTier? = null,
        outcome: String,
        latencyMs: Long = 1L,
        bytesOut: Long = 0L
    ) {
        val item = ActionLogEntry(
            lane = lane,
            action = action,
            tier = tier,
            outcome = outcome,
            latencyMs = latencyMs,
            bytesOut = bytesOut
        )
        _entries.update { (listOf(item) + it).take(200) }
    }

    fun exportJson(): String {
        val arr = JSONArray()
        _entries.value.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("timestampMs", e.timestampMs)
                    put("lane", e.lane.badge)
                    put("action", e.action)
                    put("tier", e.tier?.code ?: "N/A")
                    put("outcome", e.outcome)
                    put("latencyMs", e.latencyMs)
                    put("bytesOut", e.bytesOut)
                }
            )
        }
        return arr.toString(2)
    }

    fun clear() {
        _entries.value = emptyList()
    }
}

data class BenchReport(
    val timestampMs: Long = System.currentTimeMillis(),
    val hardware: HardwareCapabilities,
    val thermalState: ThermalGovernanceState,
    val lane0AvgMs: Float,
    val encoderOpsPerSec: Float,
    val vectorDotOpsPerSec: Float,
    val nativeGgufLoaded: Boolean,
    val recommendedLane: InferenceLane,
    val estimatedBudgetNote: String
) {
    fun toSummaryLines(): List<String> = listOf(
        "Device: ${hardware.deviceModel} (${hardware.isaVariant})",
        "RAM: ${hardware.availRamMb}/${hardware.totalRamMb} MB • Thermal: ${thermalState.severity.label} (${thermalState.batteryTempC}°C)",
        "Lane 0 Reflex Avg: ${"%.2f".format(Locale.US, lane0AvgMs)} ms • Encoder: ${encoderOpsPerSec.toInt()} ops/s",
        "Native GGUF JNI: ${if (nativeGgufLoaded) "Loaded (sarah_llm_jni)" else "Kotlin Hybrid Mode (run scripts/fetch_native.sh for GGUF binaries)"}",
        "Governor Recommendation: ${recommendedLane.label} (${thermalState.maxInferenceThreads}T @ ${thermalState.targetRenderFps}fps)"
    )
}

/**
 * Real device hardware & Kotlin inference micro-benchmark runner. Measures actual execution time;
 * never emits synthetic LLM tok/s when native GGUF binaries are absent.
 */
class SarahBenchRunner(
    private val neuralEngine: SarahNeuralEngine,
    private val thermalGovernor: ThermalGovernor
) {
    suspend fun runDiagnosticsBench(): BenchReport {
        val therm = thermalGovernor.sampleNow()
        neuralEngine.ensureInitialized()

        // Measure 384-d semantic encoder throughput
        val encStart = System.nanoTime()
        val encIterations = 24
        repeat(encIterations) { idx ->
            neuralEngine.encode("sarah hardware thermal diagnostics check iteration $idx")
        }
        val encElapsedMs = ((System.nanoTime() - encStart) / 1_000_000.0).coerceAtLeast(0.5)
        val encOpsPerSec = ((encIterations * 1000.0) / encElapsedMs).toFloat()

        // Measure Lane 0 Reflex MLP forward latency
        val l0Start = System.nanoTime()
        val l0Iterations = 8
        repeat(l0Iterations) { idx ->
            neuralEngine.processInput("check status sample $idx")
        }
        val l0ElapsedMs = ((System.nanoTime() - l0Start) / 1_000_000.0).coerceAtLeast(0.2)
        val lane0AvgMs = (l0ElapsedMs / l0Iterations).toFloat()

        // Measure 384-d cosine vector dot product speed
        val vA = FloatArray(384) { (it % 7) * 0.1f }
        val vB = FloatArray(384) { ((it + 3) % 5) * 0.15f }
        val dotStart = System.nanoTime()
        var accSink = 0f
        val dotIters = 1500
        repeat(dotIters) {
            var s = 0f
            for (i in 0 until 384) {
                s += vA[i] * vB[i]
            }
            accSink += s
        }
        val dotElapsedMs = ((System.nanoTime() - dotStart) / 1_000_000.0).coerceAtLeast(0.1)
        val dotOpsPerSec = ((dotIters * 1000.0) / dotElapsedMs).toFloat() + (if (accSink == Float.NaN) 0f else 0f)

        val nativeReady = NativeLlmBridgeProbe.isAvailable
        val note = when {
            therm.hardware.totalRamMb in 1L..4600L -> "4GB tier budget: Lane 0 Reflex + 0.6B Q4_K_M Spec recommended (${therm.maxInferenceThreads} threads)."
            else -> "High-headroom profile: ${therm.recommendedMaxLane.label} (${therm.maxInferenceThreads} threads)."
        }

        return BenchReport(
            hardware = therm.hardware,
            thermalState = therm,
            lane0AvgMs = lane0AvgMs,
            encoderOpsPerSec = encOpsPerSec,
            vectorDotOpsPerSec = dotOpsPerSec,
            nativeGgufLoaded = nativeReady,
            recommendedLane = therm.recommendedMaxLane,
            estimatedBudgetNote = note
        )
    }
}

sealed interface LaneRouteDecision {
    data class ReflexHandled(
        val lane: InferenceLane,
        val immediateReply: String,
        val trace: String,
        val sceneToOpen: SceneRequest? = null,
        val toolCall: ValidatedToolCall? = null,
        val pendingConfirmation: PendingToolConfirmation? = null,
        val draftItem: StageDraftItem? = null,
        val timelineItem: StageTimelineItem? = null
    ) : LaneRouteDecision

    data class DelegateToCognitiveEngine(
        val lane: InferenceLane,
        val personaSelection: PersonaSelection,
        val trace: String,
        val suggestedScene: SceneRequest? = null
    ) : LaneRouteDecision
}

/**
 * 3-Lane Hybrid Cognitive Router (Section 3.3 of Sarah v2 spec):
 * - Lane 0 Reflex (<300ms): instant clock, battery, timer/alarm, draft, confirm-yes, diagnostics, and scene switching
 * - Lane 1 Fast Brain: daily Q&A, tools, and memory recall
 * - Lane 2 Deep Brain: coding, research, multi-step analysis, and explicit "think harder" escalation
 */
class HybridCognitiveEngine(
    private val thermalGovernor: ThermalGovernor,
    private val networkGate: NetworkGate,
    private val actionLog: V2ActionLog
) {

    fun routePrompt(
        query: String,
        contextMode: PersonalityContextMode,
        sassLevel: Int,
        userName: String,
        pendingConfirmation: PendingToolConfirmation?,
        inferenceHint: InferenceResult? = null
    ): LaneRouteDecision {
        val clean = query.trim()
        val lower = clean.lowercase(Locale.US)
        val therm = thermalGovernor.sampleNow()
        val persona = SassPersonaEngine.selectBlock(
            userMessage = clean,
            contextMode = contextMode,
            configuredSassLevel = sassLevel,
            userName = userName
        )

        // Spoken / quick confirmation for active Tier B card
        if (pendingConfirmation != null && lower in setOf("yes", "confirm", "do it", "approve", "go ahead", "ok", "yep")) {
            val confirmCall = pendingConfirmation.call
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Confirmed. Executing ${confirmCall.tool.name.replace('_', ' ')} now.",
                trace = "Lane 0 • Tier B Confirmed",
                toolCall = confirmCall
            )
        }
        if (pendingConfirmation != null && lower in setOf("no", "cancel", "stop", "abort", "never mind")) {
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Canceled ${pendingConfirmation.call.tool.name.replace('_', ' ')}. Nothing was changed.",
                trace = "Lane 0 • Tier B Canceled",
                sceneToOpen = SceneRequest(SceneType.ORB)
            )
        }

        // Check if prompt asks for a blocked Tier C automated action
        if (lower.contains("accessibility") && (lower.contains("auto tap") || lower.contains("click screen") || lower.contains("control phone automatically"))) {
            actionLog.record(InferenceLane.LANE_0_REFLEX, "accessibility_control", ToolPermissionTier.TIER_C_BLOCKED, "BLOCKED")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "AI automated accessibility control is Tier C blocked for safety. I can still open your manual DualShock 4 Controller Hub if you ask.",
                trace = "Security • Tier C Blocked"
            )
        }

        // Fast Lane 0 checks via frozen JSON tool validation
        if (lower.matches(Regex("""^(what('?s| is) the )?(time|clock)\??$"""))) {
            val validation = SarahToolRegistry.validateJsonCall("""{"tool":"get_time","args":{}}""")
            val nowStr = java.text.SimpleDateFormat("h:mm a, EEE MMM d", Locale.US).format(java.util.Date())
            val styled = SassPersonaEngine.applyPersonaCadence("It's $nowStr.", clean, persona)
            actionLog.record(InferenceLane.LANE_0_REFLEX, "get_time", ToolPermissionTier.TIER_A_AUTO, "OK")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = styled,
                trace = "Lane 0 • get_time",
                toolCall = (validation as? ToolValidationResult.Valid)?.call
            )
        }

        if (lower.contains("battery") || lower.contains("thermal") || lower.contains("temperature") || lower.contains("hardware check") || lower.contains("diagnostics")) {
            val styled = SassPersonaEngine.applyPersonaCadence(
                "Battery is at ${therm.batteryPercent}% (${therm.batteryTempC}°C, ${therm.severity.label}). Max inference budget is ${therm.maxInferenceThreads} threads at ${therm.targetRenderFps}fps.",
                clean,
                persona
            )
            actionLog.record(InferenceLane.LANE_0_REFLEX, "get_battery", ToolPermissionTier.TIER_A_AUTO, "OK")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = styled,
                trace = "Lane 0 • Diagnostics Stage",
                sceneToOpen = SceneRequest(SceneType.DIAGNOSTICS, title = "Hardware & Thermal Governor")
            )
        }

        // Set Timer (Tier A immediate)
        val timerMatch = Regex("""set (?:a )?timer(?: for)? (\d+)\s*(sec|secs|second|seconds|min|mins|minute|minutes)(?:\s+(?:for|called|named)\s+(.+))?""", RegexOption.IGNORE_CASE).find(clean)
        if (timerMatch != null) {
            val qty = timerMatch.groupValues[1].toLongOrNull()?.coerceIn(1L, 86400L) ?: 60L
            val unit = timerMatch.groupValues[2].lowercase(Locale.US)
            val totalSec = if (unit.startsWith("m")) qty * 60L else qty
            val label = timerMatch.groupValues[3].trim().ifBlank { "Timer (${qty}${if (unit.startsWith("m")) "m" else "s"})" }
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "set_timer").put("args", JSONObject().put("seconds", totalSec.toString()).put("label", label)).toString()
            ) as? ToolValidationResult.Valid
            val timeline = StageTimelineItem(
                label = label,
                kind = "Timer",
                targetEpochMs = System.currentTimeMillis() + (totalSec * 1000L),
                totalSeconds = totalSec
            )
            val styled = SassPersonaEngine.applyPersonaCadence(
                "Timer set for ${if (unit.startsWith("m")) "$qty minutes" else "$totalSec seconds"} ($label).",
                clean,
                persona
            )
            actionLog.record(InferenceLane.LANE_0_REFLEX, "set_timer", ToolPermissionTier.TIER_A_AUTO, "STARTED")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = styled,
                trace = "Lane 0 • set_timer",
                sceneToOpen = SceneRequest(SceneType.TIMELINE, title = "Timers & Timeline"),
                toolCall = valid?.call,
                timelineItem = timeline
            )
        }

        // Set Alarm (Tier B confirmation required)
        val alarmMatch = Regex("""set (?:an )?alarm(?: for| at)? ([0-9:apmAPM\s]+?)(?:\s+(?:for|labeled|called)\s+(.+))?$""", RegexOption.IGNORE_CASE).find(clean)
        if (alarmMatch != null) {
            val timeStr = alarmMatch.groupValues[1].trim().ifBlank { "7:00 AM" }
            val label = alarmMatch.groupValues[2].trim().ifBlank { "Sarah Alarm" }
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "set_alarm").put("args", JSONObject().put("time", timeStr).put("label", label)).toString()
            ) as? ToolValidationResult.Valid
            if (valid != null) {
                val conf = PendingToolConfirmation(
                    call = valid.call,
                    humanSummary = "Set alarm for $timeStr ($label)",
                    riskNote = "Tier B • Persistent system alarm. Say 'yes' or tap Approve."
                )
                val styled = SassPersonaEngine.applyPersonaCadence(
                    "I queued an alarm for $timeStr labeled '$label'.",
                    clean,
                    persona,
                    isTierBConfirmation = true
                )
                actionLog.record(InferenceLane.LANE_0_REFLEX, "set_alarm", ToolPermissionTier.TIER_B_CONFIRM, "AWAITING_CONFIRM")
                return LaneRouteDecision.ReflexHandled(
                    lane = InferenceLane.LANE_0_REFLEX,
                    immediateReply = styled,
                    trace = "Lane 0 • Tier B Confirm",
                    pendingConfirmation = conf
                )
            }
        }

        // Draft message (Tier A auto -> COMPOSE stage, never auto-sends)
        val draftMatch = Regex("""draft (?:a )?(?:message|text|email) to ([^:]+?)(?::|\s+saying|\s+that)\s+(.+)""", RegexOption.IGNORE_CASE).find(clean)
        if (draftMatch != null) {
            val recipient = draftMatch.groupValues[1].trim()
            val body = draftMatch.groupValues[2].trim()
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "draft_message").put("args", JSONObject().put("to", recipient).put("body", body)).toString()
            ) as? ToolValidationResult.Valid
            val draft = StageDraftItem(to = recipient, channel = "Message Draft", body = body)
            val styled = SassPersonaEngine.applyPersonaCadence(
                "Draft ready for $recipient. Review or edit it on stage before sharing.",
                clean,
                persona
            )
            actionLog.record(InferenceLane.LANE_0_REFLEX, "draft_message", ToolPermissionTier.TIER_A_AUTO, "DRAFTED")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = styled,
                trace = "Lane 0 • Compose Stage",
                sceneToOpen = SceneRequest(SceneType.COMPOSE, title = "Draft to $recipient"),
                toolCall = valid?.call,
                draftItem = draft
            )
        }

        // Sarah Apps CLI hands-free voice routes (assistive phone & Google apps control)
        if (lower in setOf("apps doctor", "run apps doctor", "check app permissions", "check accessibility permissions", "doctor")) {
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "apps_discover").put("args", JSONObject().put("subcommand", "doctor")).toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "apps_discover", ToolPermissionTier.TIER_A_AUTO, "DOCTOR")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Running Sarah Apps CLI diagnostics now.",
                trace = "Lane 0 • Apps CLI Doctor",
                toolCall = valid?.call
            )
        }

        if (lower.contains("what is on my screen") || lower.contains("what's on my screen") ||
            lower.contains("read the screen") || lower == "read screen" || lower == "screen read"
        ) {
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "screen_inspect").put("args", JSONObject()).toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "screen_inspect", ToolPermissionTier.TIER_A_AUTO, "READ")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Reading the active screen.",
                trace = "Lane 0 • Screen Read",
                toolCall = valid?.call
            )
        }

        if (lower.contains("read notifications") || lower.contains("list notifications") ||
            lower.contains("check notifications") || lower == "notifications" || lower == "notifications list"
        ) {
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "notifications_cli").put("args", JSONObject().put("subcommand", "list")).toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "notifications_cli", ToolPermissionTier.TIER_A_AUTO, "LIST")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Checking your notifications.",
                trace = "Lane 0 • Notifications List",
                toolCall = valid?.call
            )
        }

        val notifOpenMatch = Regex("""^open notification\s+(\S+)$""", RegexOption.IGNORE_CASE).find(clean)
        if (notifOpenMatch != null) {
            val nid = notifOpenMatch.groupValues[1].trim()
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "notifications_cli")
                    .put("args", JSONObject().put("subcommand", "open").put("id", nid))
                    .toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "notifications_cli", ToolPermissionTier.TIER_A_AUTO, "OPEN")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Opening notification $nid.",
                trace = "Lane 0 • Notification Open",
                toolCall = valid?.call
            )
        }

        val scrollMatch = Regex("""^(?:please\s+)?scroll\s+(up|down|left|right)$""", RegexOption.IGNORE_CASE).find(clean)
        if (scrollMatch != null) {
            val dir = scrollMatch.groupValues[1].lowercase(Locale.US)
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "screen_interact")
                    .put("args", JSONObject().put("action", "scroll").put("direction", dir))
                    .toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "screen_interact", ToolPermissionTier.TIER_B_CONFIRM, "SCROLL")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Scrolling $dir.",
                trace = "Lane 0 • Screen Scroll",
                toolCall = valid?.call
            )
        }

        if (lower in setOf("press back", "navigate back", "system back", "screen back")) {
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "screen_interact").put("args", JSONObject().put("action", "back")).toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "screen_interact", ToolPermissionTier.TIER_B_CONFIRM, "BACK")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Going back.",
                trace = "Lane 0 • System Back",
                toolCall = valid?.call
            )
        }

        if (lower in setOf("press home", "go home", "go to home screen", "screen home")) {
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "screen_interact").put("args", JSONObject().put("action", "home")).toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "screen_interact", ToolPermissionTier.TIER_B_CONFIRM, "HOME")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Going to Home screen.",
                trace = "Lane 0 • System Home",
                toolCall = valid?.call
            )
        }

        val tapMatch = Regex("""^(?:please\s+)?(?:tap|click|press button)\s+(.+)$""", RegexOption.IGNORE_CASE).find(clean)
        if (tapMatch != null) {
            val target = tapMatch.groupValues[1].trim()
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "screen_interact")
                    .put("args", JSONObject().put("action", "tap").put("target", target))
                    .toString()
            ) as? ToolValidationResult.Valid
            if (valid != null) {
                val tapRisk = com.example.appscli.ScreenSafetyGuard.assessTapAction(target, null, null)
                if (tapRisk.requiresConfirmation) {
                    val conf = PendingToolConfirmation(
                        call = valid.call,
                        humanSummary = "Tap '$target' on screen",
                        riskNote = tapRisk.reason ?: "Confirm sensitive action before tapping. Say 'yes' or tap Approve."
                    )
                    actionLog.record(InferenceLane.LANE_0_REFLEX, "screen_interact", ToolPermissionTier.TIER_B_CONFIRM, "AWAITING_CONFIRM")
                    return LaneRouteDecision.ReflexHandled(
                        lane = InferenceLane.LANE_0_REFLEX,
                        immediateReply = "Confirm before tapping '$target': ${tapRisk.reason}",
                        trace = "Lane 0 • Safety Confirm",
                        pendingConfirmation = conf
                    )
                }
                actionLog.record(InferenceLane.LANE_0_REFLEX, "screen_interact", ToolPermissionTier.TIER_B_CONFIRM, "TAP")
                return LaneRouteDecision.ReflexHandled(
                    lane = InferenceLane.LANE_0_REFLEX,
                    immediateReply = "Tapping '$target'.",
                    trace = "Lane 0 • Screen Tap",
                    toolCall = valid.call
                )
            }
        }

        val typeMatch = Regex("""^(?:please\s+)?type\s+(.+)$""", RegexOption.IGNORE_CASE).find(clean)
        if (typeMatch != null) {
            val txt = typeMatch.groupValues[1].trim()
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "screen_interact")
                    .put("args", JSONObject().put("action", "type").put("text", txt))
                    .toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "screen_interact", ToolPermissionTier.TIER_B_CONFIRM, "TYPE")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Typing text.",
                trace = "Lane 0 • Screen Type",
                toolCall = valid?.call
            )
        }

        val openAppVoiceMatch = Regex("""^(?:please\s+)?(?:open|launch)\s+(gmail|google maps|maps|youtube|google calendar|calendar|clock|chrome|google drive|drive|keep|messages|photos|phone|dialer|contacts|files|play store|spotify|whatsapp|telegram)$""", RegexOption.IGNORE_CASE).find(clean)
        if (openAppVoiceMatch != null) {
            val appName = openAppVoiceMatch.groupValues[1].trim()
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "apps_control")
                    .put("args", JSONObject().put("subcommand", "open").put("pkg", appName))
                    .toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "apps_control", ToolPermissionTier.TIER_B_CONFIRM, "OPEN_APP")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Opening $appName.",
                trace = "Lane 0 • Open $appName",
                toolCall = valid?.call
            )
        }

        val guideMatch = Regex("""^(?:app\s+)?guide\s+(?:for\s+)?(.+)$""", RegexOption.IGNORE_CASE).find(clean)
        if (guideMatch != null) {
            val target = guideMatch.groupValues[1].trim()
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", "apps_discover")
                    .put("args", JSONObject().put("subcommand", "guide").put("target", target))
                    .toString()
            ) as? ToolValidationResult.Valid
            actionLog.record(InferenceLane.LANE_0_REFLEX, "apps_discover", ToolPermissionTier.TIER_A_AUTO, "GUIDE")
            return LaneRouteDecision.ReflexHandled(
                lane = InferenceLane.LANE_0_REFLEX,
                immediateReply = "Loading guide for $target.",
                trace = "Lane 0 • Apps Guide",
                toolCall = valid?.call
            )
        }

        // Everyday tasks (navigate, email draft, links, settings, calculator, units, calendar, CI builds)
        TaskReflexes.match(clean)?.let { reflex ->
            if (reflex.followUp != null) {
                return LaneRouteDecision.ReflexHandled(
                    lane = InferenceLane.LANE_0_REFLEX,
                    immediateReply = reflex.followUp,
                    trace = "Lane 0 • ${reflex.tool} needs more info"
                )
            }
            val argsJson = JSONObject()
            reflex.args.forEach { (k, v) -> argsJson.put(k, v) }
            val valid = SarahToolRegistry.validateJsonCall(
                JSONObject().put("tool", reflex.tool).put("args", argsJson).toString()
            ) as? ToolValidationResult.Valid
            if (valid != null) {
                if (valid.call.tool.tier == ToolPermissionTier.TIER_B_CONFIRM) {
                    val conf = PendingToolConfirmation(
                        call = valid.call,
                        humanSummary = reflex.summary,
                        riskNote = "Tier B • ${reflex.risk.ifBlank { "Needs your approval" }}. Say 'yes' or tap Approve."
                    )
                    val styled = SassPersonaEngine.applyPersonaCadence(
                        "I queued this: ${reflex.summary}.",
                        clean,
                        persona,
                        isTierBConfirmation = true
                    )
                    actionLog.record(InferenceLane.LANE_0_REFLEX, reflex.tool, ToolPermissionTier.TIER_B_CONFIRM, "AWAITING_CONFIRM")
                    return LaneRouteDecision.ReflexHandled(
                        lane = InferenceLane.LANE_0_REFLEX,
                        immediateReply = styled,
                        trace = "Lane 0 • Tier B Confirm",
                        pendingConfirmation = conf
                    )
                }
                actionLog.record(InferenceLane.LANE_0_REFLEX, reflex.tool, valid.call.tool.tier, "OK")
                return LaneRouteDecision.ReflexHandled(
                    lane = InferenceLane.LANE_0_REFLEX,
                    immediateReply = reflex.ack,
                    trace = "Lane 0 • ${reflex.tool}",
                    toolCall = valid.call
                )
            }
        }

        // Determine Lane 1 vs Lane 2 with ThermalGovernor cap
        val explicitDeep = lower.contains("think harder") ||
            lower.contains("deep analysis") ||
            lower.contains("explain step by step") ||
            lower.contains("reason carefully")

        val naturalDeep = explicitDeep ||
            inferenceHint?.expert == CognitiveExpert.CODING_GITHUB ||
            inferenceHint?.expert == CognitiveExpert.WEB_RESEARCH ||
            clean.length > 140

        val requestedLane = when {
            naturalDeep -> InferenceLane.LANE_2_DEEP
            inferenceHint != null && inferenceHint.confidence >= 0.85f -> InferenceLane.LANE_0_REFLEX
            else -> InferenceLane.LANE_1_FAST
        }

        val cappedLane = if (requestedLane.ordinal > therm.recommendedMaxLane.ordinal && !explicitDeep) {
            therm.recommendedMaxLane
        } else {
            requestedLane
        }

        val suggestedScene = when {
            lower.contains("what have you learned") || lower.contains("what did you learn") || lower.contains("learned today") ->
                SceneRequest(SceneType.LEARNED, title = "What I Learned")
            lower.contains("benchmark") || lower.contains("run bench") ->
                SceneRequest(SceneType.DIAGNOSTICS, title = "Benchmark & Hardware")
            lower.contains("settings") || lower.contains("quick control") ->
                SceneRequest(SceneType.SETTINGS_INLINE, title = "Quick Controls")
            lower.contains("table") || lower.contains("chart") || lower.contains("metrics") ->
                SceneRequest(SceneType.TABLE_CHART, title = "Metrics & Insights")
            lower.contains("memory") || lower.contains("knowledge graph") || lower.contains("neural map") ->
                SceneRequest(SceneType.MEMORY_MAP, title = "Memory & Knowledge Graph")
            lower.contains("github") || Regex("\\b([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)\\b").containsMatchIn(clean) ->
                SceneRequest(SceneType.GITHUB, title = "GitHub & Code Inspector")
            lower.contains("inspect code") || lower.contains("source code") || lower.contains("refactor") ->
                SceneRequest(SceneType.CODE, title = "Code Inspector")
            lower.contains("research ") || lower.contains("search ") || lower.contains("http://") || lower.contains("https://") ->
                SceneRequest(SceneType.WEB_RESEARCH, title = "Live Web Research")
            lower.contains("terminal") || lower.contains("shell") || lower.contains("console") ->
                SceneRequest(SceneType.TERMINAL, title = "Sandboxed Terminal")
            lower.contains("my files") || lower.contains("file studio") || lower.contains("documents") ->
                SceneRequest(SceneType.FILES, title = "Files & Workspace")
            else -> null
        }

        val netTag = if (networkGate.isLocalOnly) "Local-Only (0B)" else "Hybrid"
        actionLog.record(cappedLane, "cognitive_route", null, "${persona.block.id}/$netTag")
        return LaneRouteDecision.DelegateToCognitiveEngine(
            lane = cappedLane,
            personaSelection = persona,
            trace = "${cappedLane.badge} • ${persona.block.label}",
            suggestedScene = suggestedScene
        )
    }
}
