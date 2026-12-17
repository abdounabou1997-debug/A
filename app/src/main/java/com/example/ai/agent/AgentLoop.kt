package com.example.ai.agent

import com.example.ai.v2.RegisteredTool
import com.example.ai.v2.SarahToolRegistry
import com.example.ai.v2.ToolPermissionTier
import com.example.ai.v2.ToolValidationResult
import com.example.ai.v2.ValidatedToolCall
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONObject

/** The model behind the loop (cloud Gemini today; an on-device LLM can implement the same contract later). */
fun interface AgentBrain {
    suspend fun step(system: String, transcript: String): Result<String>
}

data class AgentToolOutcome(val ok: Boolean, val text: String)

fun interface AgentToolRunner {
    suspend fun run(call: ValidatedToolCall): AgentToolOutcome
}

data class ApprovalRequest(
    val call: ValidatedToolCall,
    val summary: String,
    val risk: String,
    /** Outside content was read earlier in this run, so the request may have been influenced by it. */
    val tainted: Boolean
)

fun interface AgentApprover {
    suspend fun approve(request: ApprovalRequest): Boolean
}

data class AgentConfig(
    val maxSteps: Int = 6,
    val maxInvalidReplies: Int = 2,
    val autonomy: AutonomyLevel = AutonomyLevel.BALANCED,
    val observationLimit: Int = 2500,
    /** Tool names the planner may use in this run; null means every registered tool. */
    val allowedTools: Set<String>? = null
)

sealed interface AgentEvent {
    data class Thinking(val step: Int) : AgentEvent
    data class AwaitingApproval(val request: ApprovalRequest) : AgentEvent
    data class ToolRequested(val step: Int, val name: String, val args: Map<String, String>) : AgentEvent
    data class ToolFinished(val step: Int, val name: String, val ok: Boolean, val preview: String) : AgentEvent
    data class Rejected(val step: Int, val name: String, val reason: String) : AgentEvent
    data class Declined(val step: Int, val name: String) : AgentEvent
    data class Final(val text: String, val toolsUsed: Int, val steps: Int, val trail: List<String>) : AgentEvent
    data class Failed(val reason: String, val toolsUsed: Int, val trail: List<String>) : AgentEvent
}

/** Safety rules shared by the loop, the orchestrator and the tests. */
object AgentPolicy {

    /** Tools whose output comes from outside Sarah (web, repos, other apps, command output). */
    val UNTRUSTED_SOURCES: Set<String> = setOf(
        "web_fetch", "web_search", "github_read", "github_issues", "github_runs", "shell_exec",
        "screen_inspect", "screen_interact", "notifications_cli", "analyze_image"
    )

    /** High-impact tools that always ask, whatever the autonomy level. */
    val ALWAYS_ASK: Set<String> = setOf("shell_exec", "github_build")

    /** Local, read-only look-ups that run without asking even in cautious mode. */
    val CAUTIOUS_AUTO: Set<String> = setOf(
        "get_time", "get_battery", "calculate", "convert_units", "memory_search", "search_files", "show_scene"
    )

    /** Tools that expose what is on the screen or in notifications; withheld from the cloud planner by default. */
    val DEVICE_CONTENT_TOOLS: Set<String> = setOf("screen_inspect", "screen_interact", "notifications_cli", "analyze_image")

    fun allowedToolNames(shareDeviceContentWithCloud: Boolean): Set<String> =
        SarahToolRegistry.registeredTools.map { it.name }
            .filter { shareDeviceContentWithCloud || it !in DEVICE_CONTENT_TOOLS }
            .toSet()

    fun needsApproval(tool: RegisteredTool, autonomy: AutonomyLevel, tainted: Boolean): Boolean {
        if (tool.name in ALWAYS_ASK) return true
        return when (tool.tier) {
            ToolPermissionTier.TIER_C_BLOCKED -> true
            ToolPermissionTier.TIER_B_CONFIRM -> autonomy != AutonomyLevel.HANDS_ON || tainted
            ToolPermissionTier.TIER_A_AUTO -> autonomy == AutonomyLevel.CAUTIOUS && tool.name !in CAUTIOUS_AUTO
        }
    }

    fun looksFailed(text: String): Boolean {
        val t = text.trim().lowercase()
        return listOf(
            "shell denied", "i couldn't", "i couldn\u2019t", "couldn't", "i need ", "that doesn't", "i only open",
            "github access is switched off", "the workflow must", "that branch name", "unknown tool", "error"
        ).any { t.startsWith(it) }
    }
}

/**
 * Sarah's plan-act-observe loop. One JSON decision per model turn; each tool call is validated against the
 * frozen registry, gated by tier and autonomy, and its output is fed back as quoted data. Pure coroutine
 * logic over small interfaces, so it is fully testable with a fake model.
 */
class AgentLoop(
    private val brain: AgentBrain,
    private val runner: AgentToolRunner,
    private val approver: AgentApprover,
    private val config: AgentConfig = AgentConfig()
) {

    private fun key(name: String, args: Map<String, String>) =
        name + args.toSortedMap().entries.joinToString("|") { "${it.key}=${it.value}" }

    private fun describe(call: ValidatedToolCall): String {
        val shown = call.args.entries.joinToString(", ") { "${it.key}=${it.value.take(80)}" }
        return "${call.tool.summary}${if (shown.isEmpty()) "" else " ($shown)"}"
    }

    private fun risk(tool: RegisteredTool, tainted: Boolean): String {
        val base = when {
            tool.name in AgentPolicy.ALWAYS_ASK -> "High-impact: always needs your approval"
            tool.tier == ToolPermissionTier.TIER_B_CONFIRM -> "Outward-facing action"
            else -> "Runs on your phone"
        }
        return if (tainted) "$base. Warning: this step came after reading outside content." else base
    }

    fun run(goal: String, context: String = ""): Flow<AgentEvent> = flow {
        val catalog = SarahToolRegistry.registeredTools.filter { config.allowedTools?.contains(it.name) ?: true }
        val steps = mutableListOf<AgentStep>()
        val seen = mutableMapOf<String, Int>()
        var tainted = false
        var invalid = 0
        var denials = 0
        var toolsUsed = 0
        var feedback: String? = null

        fun trail() = steps.map { "${it.toolName} ${if (it.ok) "ok" else "failed"}" }

        for (stepNo in 1..config.maxSteps) {
            emit(AgentEvent.Thinking(stepNo))
            val raw = brain.step(
                AgentPrompts.system(catalog, config, tainted),
                AgentPrompts.transcript(goal, context, steps, feedback, config.observationLimit)
            ).getOrElse { err ->
                emit(AgentEvent.Failed(err.message ?: "The model didn't answer.", toolsUsed, trail()))
                return@flow
            }
            feedback = null

            when (val reply = AgentReplyParser.parse(raw)) {
                is AgentReply.Final -> {
                    emit(AgentEvent.Final(reply.text, toolsUsed, stepNo, trail()))
                    return@flow
                }

                is AgentReply.Invalid -> {
                    invalid++
                    if (invalid > config.maxInvalidReplies) {
                        emit(AgentEvent.Failed("The model kept replying in an unusable format.", toolsUsed, trail()))
                        return@flow
                    }
                    feedback = "Your last reply was not usable: ${reply.reason} Reply with ONE JSON object with the keys thought, tool, argsJson, final."
                }

                is AgentReply.ToolUse -> {
                    val name = reply.name
                    val argsJson = JSONObject().also { o -> reply.args.forEach { (k, v) -> o.put(k, v) } }
                    val rejection: String? = when {
                        config.allowedTools != null && name !in config.allowedTools -> "Tool '$name' is not available in this run."
                        else -> when (val v = SarahToolRegistry.validateJsonCall(
                            JSONObject().put("tool", name).put("args", argsJson).toString()
                        )) {
                            is ToolValidationResult.Invalid -> v.reason
                            is ToolValidationResult.Blocked -> v.reason
                            is ToolValidationResult.Valid -> null
                        }
                    }
                    if (rejection != null) {
                        invalid++
                        emit(AgentEvent.Rejected(stepNo, name, rejection))
                        if (invalid > config.maxInvalidReplies) {
                            emit(AgentEvent.Failed("I kept asking for tools I can't use.", toolsUsed, trail()))
                            return@flow
                        }
                        steps += AgentStep(name, reply.args, "Rejected: $rejection", ok = false, untrusted = false)
                        continue
                    }

                    val valid = (SarahToolRegistry.validateJsonCall(
                        JSONObject().put("tool", name).put("args", argsJson).toString()
                    ) as ToolValidationResult.Valid).call
                    val tool = valid.tool

                    val repeats = (seen[key(name, valid.args)] ?: 0) + 1
                    seen[key(name, valid.args)] = repeats
                    if (repeats >= 3) {
                        emit(AgentEvent.Failed("I got stuck repeating the same step.", toolsUsed, trail()))
                        return@flow
                    }
                    if (repeats == 2) {
                        steps += AgentStep(
                            name, valid.args,
                            "You already ran this exact call. Do not repeat it: use the earlier result, try something different, or give the final answer.",
                            ok = false, untrusted = false
                        )
                        continue
                    }

                    if (AgentPolicy.needsApproval(tool, config.autonomy, tainted)) {
                        val request = ApprovalRequest(valid, describe(valid), risk(tool, tainted), tainted)
                        emit(AgentEvent.AwaitingApproval(request))
                        if (!approver.approve(request)) {
                            denials++
                            emit(AgentEvent.Declined(stepNo, name))
                            if (denials >= 2) {
                                emit(AgentEvent.Final("Okay, I've stopped here because you declined twice.", toolsUsed, stepNo, trail()))
                                return@flow
                            }
                            steps += AgentStep(
                                name, valid.args,
                                "The user declined this action. Do not retry it; offer an alternative or finish.",
                                ok = false, untrusted = false
                            )
                            continue
                        }
                    }

                    emit(AgentEvent.ToolRequested(stepNo, name, valid.args))
                    val outcome = try {
                        runner.run(valid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AgentToolOutcome(false, "The tool crashed: ${e.message ?: e.javaClass.simpleName}")
                    }
                    toolsUsed++
                    val untrusted = name in AgentPolicy.UNTRUSTED_SOURCES
                    if (untrusted) tainted = true
                    steps += AgentStep(name, valid.args, outcome.text, outcome.ok, untrusted)
                    emit(AgentEvent.ToolFinished(stepNo, name, outcome.ok, outcome.text.take(160)))
                }
            }
        }
        emit(AgentEvent.Failed("I ran out of steps (${config.maxSteps}) before finishing.", toolsUsed, trail()))
    }
}
