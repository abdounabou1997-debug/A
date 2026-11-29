package com.example.shortcuts

import android.content.Intent
import com.example.appscli.AppsCliExecutionOutcome
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class ShortcutExecutionEnvironment(
    val executeAppsCli: suspend (command: String, confirmed: Boolean) -> AppsCliExecutionOutcome,
    val dispatchLaunchIntent: (intent: Intent, summary: String, chooserTitle: String?) -> Unit,
    val executeTerminal: suspend (userId: String, command: String) -> Pair<String, Int>,
    val executeAskSarah: suspend (userId: String, prompt: String) -> String,
    val setLocalOnlyMode: suspend (enabled: Boolean) -> Unit,
    val recordAudit: suspend (
        userId: String,
        action: String,
        pipeline: String,
        detail: String,
        status: String,
        latencyMs: Long
    ) -> Unit
)

/**
 * Matches spoken/typed triggers against user [CommandShortcut] definitions and executes
 * multi-step action chains sequentially with Apps CLI safety pause/resume and zero-trust auditing.
 */
class CommandShortcutEngine(
    private val syncManager: CommandShortcutSyncManager
) {
    private val _executionState = MutableStateFlow(ShortcutExecutionState())
    val executionState: StateFlow<ShortcutExecutionState> = _executionState.asStateFlow()

    suspend fun findEnabledMatch(userId: String, rawUtterance: String): CommandShortcut? {
        val shortcuts = syncManager.getShortcutsSnapshot(userId)
        return matchShortcut(rawUtterance, shortcuts)
    }

    suspend fun resolveVoiceTriggerCommand(userId: String, rawUtterance: String): String? {
        val matched = findEnabledMatch(userId, rawUtterance) ?: return null
        return "shortcut run ${matched.id}"
    }

    suspend fun findByQuery(userId: String, rawQuery: String): CommandShortcut? {
        val shortcuts = syncManager.getShortcutsSnapshot(userId)
        val clean = rawQuery.trim()
        if (clean.isBlank()) return null
        return shortcuts.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            ?: shortcuts.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            ?: matchShortcut(clean, shortcuts, includeDisabled = true)
            ?: shortcuts.firstOrNull {
                it.name.contains(clean, ignoreCase = true) ||
                    it.triggerPhrase.contains(clean, ignoreCase = true)
            }
    }

    fun clearExecutionState() {
        _executionState.value = ShortcutExecutionState()
    }

    fun isConfirmationUtterance(rawUtterance: String): Boolean {
        val norm = CommandShortcut.normalizeTrigger(rawUtterance)
        return norm in setOf(
            "yes", "confirm", "approve", "proceed", "continue",
            "yes confirm", "approve action", "confirm shortcut", "resume shortcut"
        )
    }

    fun isCancelUtterance(rawUtterance: String): Boolean {
        val norm = CommandShortcut.normalizeTrigger(rawUtterance)
        return norm in setOf("no", "cancel", "stop", "abort", "cancel shortcut")
    }

    suspend fun executeShortcut(
        userId: String,
        shortcut: CommandShortcut,
        env: ShortcutExecutionEnvironment,
        viaVoice: Boolean = false,
        onStepProgress: suspend (ShortcutStepOutcome) -> Unit = {}
    ): ShortcutExecutionState {
        return runChainFromIndex(
            userId = userId,
            shortcut = shortcut,
            startIndex = 0,
            priorOutcomes = emptyList(),
            confirmCurrentStep = false,
            env = env,
            viaVoice = viaVoice,
            onStepProgress = onStepProgress
        )
    }

    suspend fun approveAndResumePending(
        userId: String,
        env: ShortcutExecutionEnvironment,
        onStepProgress: suspend (ShortcutStepOutcome) -> Unit = {}
    ): ShortcutExecutionState? {
        val current = _executionState.value
        val pausedShortcut = current.pausedShortcut ?: return null
        if (current.status != ShortcutExecutionStatus.PAUSED_CONFIRMATION || current.pausedStepIndex < 0) {
            return null
        }
        val completedBeforePause = current.stepOutcomes
            .filter { it.stepIndex < current.pausedStepIndex }
        return runChainFromIndex(
            userId = userId,
            shortcut = pausedShortcut,
            startIndex = current.pausedStepIndex,
            priorOutcomes = completedBeforePause,
            confirmCurrentStep = true,
            env = env,
            viaVoice = current.pausedViaVoice,
            onStepProgress = onStepProgress
        )
    }

    suspend fun cancelPendingShortcut(userId: String, env: ShortcutExecutionEnvironment): ShortcutExecutionState? {
        val current = _executionState.value
        val paused = current.pausedShortcut ?: return null
        val cancelledState = current.copy(
            status = ShortcutExecutionStatus.FAILED,
            summaryMessage = "Cancelled '${paused.name}' before sensitive step.",
            pendingConfirmationCommand = null,
            pendingStepLabel = null,
            pendingConfirmationSummary = null,
            pendingConfirmationRiskNote = null,
            pausedShortcut = null,
            pausedStepIndex = -1,
            updatedAtMs = System.currentTimeMillis()
        )
        _executionState.value = cancelledState
        env.recordAudit(
            userId,
            "SHORTCUT_CANCELLED",
            if (current.pausedViaVoice) "VOICE" else "TERMINAL",
            "Cancelled '${paused.name}' at step ${current.pausedStepIndex + 1}",
            "WARNING",
            current.totalDurationMs.coerceAtLeast(1L)
        )
        return cancelledState
    }

    private suspend fun runChainFromIndex(
        userId: String,
        shortcut: CommandShortcut,
        startIndex: Int,
        priorOutcomes: List<ShortcutStepOutcome>,
        confirmCurrentStep: Boolean,
        env: ShortcutExecutionEnvironment,
        viaVoice: Boolean,
        onStepProgress: suspend (ShortcutStepOutcome) -> Unit
    ): ShortcutExecutionState {
        val chainStartMs = System.currentTimeMillis()
        val steps = shortcut.steps
        if (steps.isEmpty()) {
            val emptyState = ShortcutExecutionState(
                status = ShortcutExecutionStatus.FAILED,
                shortcutId = shortcut.id,
                shortcutName = shortcut.name,
                triggerMatched = shortcut.triggerPhrase,
                totalSteps = 0,
                summaryMessage = "Shortcut '${shortcut.name}' has no steps configured."
            )
            _executionState.value = emptyState
            return emptyState
        }

        val outcomes = priorOutcomes.toMutableList()
        val pipeline = if (viaVoice) "VOICE" else "TERMINAL"

        for (index in startIndex until steps.size) {
            val step = steps[index]
            if (!step.enabled) {
                val skipped = ShortcutStepOutcome(
                    stepIndex = index,
                    step = step,
                    status = ShortcutStepStatus.SKIPPED,
                    output = "Step disabled — skipped.",
                    exitCode = 0,
                    durationMs = 0L
                )
                outcomes.add(skipped)
                _executionState.value = ShortcutExecutionState(
                    status = ShortcutExecutionStatus.RUNNING,
                    shortcutId = shortcut.id,
                    shortcutName = shortcut.name,
                    triggerMatched = shortcut.triggerPhrase,
                    currentStepIndex = index,
                    totalSteps = steps.size,
                    stepOutcomes = outcomes.toList(),
                    summaryMessage = "Skipped ${step.displayLabel()}",
                    totalDurationMs = (System.currentTimeMillis() - chainStartMs).coerceAtLeast(1L)
                )
                continue
            }

            _executionState.value = ShortcutExecutionState(
                status = ShortcutExecutionStatus.RUNNING,
                shortcutId = shortcut.id,
                shortcutName = shortcut.name,
                triggerMatched = shortcut.triggerPhrase,
                currentStepIndex = index,
                totalSteps = steps.size,
                stepOutcomes = outcomes + ShortcutStepOutcome(
                    stepIndex = index,
                    step = step,
                    status = ShortcutStepStatus.RUNNING,
                    output = "Running ${step.displayLabel()}..."
                ),
                summaryMessage = "Step ${index + 1}/${steps.size}: ${step.displayLabel()}",
                totalDurationMs = (System.currentTimeMillis() - chainStartMs).coerceAtLeast(1L)
            )

            val stepStartMs = System.currentTimeMillis()
            val shouldConfirmNow = confirmCurrentStep && index == startIndex

            when (step.kind) {
                ShortcutStepKind.APPS_CLI -> {
                    val outcome = env.executeAppsCli(step.command, shouldConfirmNow)
                    val stepDur = (System.currentTimeMillis() - stepStartMs).coerceAtLeast(1L)
                    when {
                        outcome.blockedSecureScreen || outcome.exitCode == 2 -> {
                            val blockedOutcome = ShortcutStepOutcome(
                                stepIndex = index,
                                step = step,
                                status = ShortcutStepStatus.BLOCKED,
                                output = outcome.humanText.ifBlank { outcome.response.error ?: "Blocked on secure screen" },
                                exitCode = outcome.exitCode,
                                durationMs = stepDur
                            )
                            outcomes.add(blockedOutcome)
                            onStepProgress(blockedOutcome)
                            val totalDur = (System.currentTimeMillis() - chainStartMs).coerceAtLeast(1L)
                            val blockedState = ShortcutExecutionState(
                                status = ShortcutExecutionStatus.BLOCKED,
                                shortcutId = shortcut.id,
                                shortcutName = shortcut.name,
                                triggerMatched = shortcut.triggerPhrase,
                                currentStepIndex = index,
                                totalSteps = steps.size,
                                stepOutcomes = outcomes.toList(),
                                summaryMessage = "Blocked at step ${index + 1}/${steps.size}: ${blockedOutcome.output}",
                                totalDurationMs = totalDur
                            )
                            _executionState.value = blockedState
                            env.recordAudit(
                                userId,
                                "SHORTCUT_BLOCKED",
                                pipeline,
                                "Shortcut '${shortcut.name}' halted on step ${index + 1} (${step.command})",
                                "DENIED",
                                totalDur
                            )
                            return blockedState
                        }

                        outcome.requiresConfirmation || outcome.exitCode == 3 -> {
                            val pauseOutcome = ShortcutStepOutcome(
                                stepIndex = index,
                                step = step,
                                status = ShortcutStepStatus.CONFIRM_NEEDED,
                                output = outcome.confirmationSummary ?: outcome.humanText,
                                exitCode = outcome.exitCode,
                                durationMs = stepDur
                            )
                            outcomes.add(pauseOutcome)
                            onStepProgress(pauseOutcome)
                            val totalDur = (System.currentTimeMillis() - chainStartMs).coerceAtLeast(1L)
                            val pausedState = ShortcutExecutionState(
                                status = ShortcutExecutionStatus.PAUSED_CONFIRMATION,
                                shortcutId = shortcut.id,
                                shortcutName = shortcut.name,
                                triggerMatched = shortcut.triggerPhrase,
                                currentStepIndex = index,
                                totalSteps = steps.size,
                                stepOutcomes = outcomes.toList(),
                                summaryMessage = "Paused at step ${index + 1}/${steps.size} awaiting user confirmation.",
                                pendingConfirmationCommand = outcome.pendingConfirmationCommand ?: step.command,
                                pendingStepLabel = step.displayLabel(),
                                pendingConfirmationSummary = outcome.confirmationSummary ?: outcome.humanText,
                                pendingConfirmationRiskNote = outcome.confirmationRiskNote
                                    ?: "Sensitive action requires your confirmation before resuming the chain.",
                                pausedShortcut = shortcut,
                                pausedStepIndex = index,
                                pausedViaVoice = viaVoice,
                                totalDurationMs = totalDur
                            )
                            _executionState.value = pausedState
                            env.recordAudit(
                                userId,
                                "SHORTCUT_AWAIT_CONFIRM",
                                pipeline,
                                "Shortcut '${shortcut.name}' paused for safety at step ${index + 1}",
                                "WARNING",
                                totalDur
                            )
                            return pausedState
                        }

                        else -> {
                            outcome.launchIntent?.let {
                                env.dispatchLaunchIntent(it, outcome.humanText, outcome.chooserTitle)
                            }
                            val ok = outcome.exitCode == 0
                            val stepOutcome = ShortcutStepOutcome(
                                stepIndex = index,
                                step = step,
                                status = if (ok) ShortcutStepStatus.SUCCESS else ShortcutStepStatus.FAILED,
                                output = outcome.humanText.ifBlank { outcome.response.error ?: "Done" },
                                exitCode = outcome.exitCode,
                                durationMs = stepDur
                            )
                            outcomes.add(stepOutcome)
                            onStepProgress(stepOutcome)
                            if (!ok && step.stopOnError) {
                                return failAtStep(userId, shortcut, index, steps.size, outcomes, chainStartMs, pipeline, env)
                            }
                        }
                    }
                }

                ShortcutStepKind.TERMINAL -> {
                    val (out, code) = env.executeTerminal(userId, step.command)
                    val stepDur = (System.currentTimeMillis() - stepStartMs).coerceAtLeast(1L)
                    val ok = code == 0
                    val stepOutcome = ShortcutStepOutcome(
                        stepIndex = index,
                        step = step,
                        status = if (ok) ShortcutStepStatus.SUCCESS else ShortcutStepStatus.FAILED,
                        output = out,
                        exitCode = code,
                        durationMs = stepDur
                    )
                    outcomes.add(stepOutcome)
                    onStepProgress(stepOutcome)
                    if (!ok && step.stopOnError) {
                        return failAtStep(userId, shortcut, index, steps.size, outcomes, chainStartMs, pipeline, env)
                    }
                }

                ShortcutStepKind.SARAH_ASK -> {
                    val reply = env.executeAskSarah(userId, step.command)
                    val stepDur = (System.currentTimeMillis() - stepStartMs).coerceAtLeast(1L)
                    val stepOutcome = ShortcutStepOutcome(
                        stepIndex = index,
                        step = step,
                        status = ShortcutStepStatus.SUCCESS,
                        output = reply,
                        exitCode = 0,
                        durationMs = stepDur
                    )
                    outcomes.add(stepOutcome)
                    onStepProgress(stepOutcome)
                }

                ShortcutStepKind.LOCAL_ONLY -> {
                    val enable = step.command.trim().lowercase(Locale.US) !in setOf("off", "false", "0", "disable")
                    env.setLocalOnlyMode(enable)
                    val stepDur = (System.currentTimeMillis() - stepStartMs).coerceAtLeast(1L)
                    val stepOutcome = ShortcutStepOutcome(
                        stepIndex = index,
                        step = step,
                        status = ShortcutStepStatus.SUCCESS,
                        output = if (enable) "Local-Only Privacy Mode enabled." else "Local-Only Privacy Mode disabled.",
                        exitCode = 0,
                        durationMs = stepDur
                    )
                    outcomes.add(stepOutcome)
                    onStepProgress(stepOutcome)
                }

                ShortcutStepKind.DELAY -> {
                    val ms = (step.command.trim().toLongOrNull() ?: 1000L).coerceIn(100L, 5000L)
                    delay(ms)
                    val stepDur = (System.currentTimeMillis() - stepStartMs).coerceAtLeast(1L)
                    val stepOutcome = ShortcutStepOutcome(
                        stepIndex = index,
                        step = step,
                        status = ShortcutStepStatus.SUCCESS,
                        output = "Waited ${ms}ms for UI settle.",
                        exitCode = 0,
                        durationMs = stepDur
                    )
                    outcomes.add(stepOutcome)
                    onStepProgress(stepOutcome)
                }
            }
        }

        val totalDur = (System.currentTimeMillis() - chainStartMs).coerceAtLeast(1L)
        syncManager.recordRunStats(userId, shortcut.id)
        val succeededCount = outcomes.count { it.status == ShortcutStepStatus.SUCCESS }
        val finalState = ShortcutExecutionState(
            status = ShortcutExecutionStatus.COMPLETED,
            shortcutId = shortcut.id,
            shortcutName = shortcut.name,
            triggerMatched = shortcut.triggerPhrase,
            currentStepIndex = steps.lastIndex,
            totalSteps = steps.size,
            stepOutcomes = outcomes.toList(),
            summaryMessage = "Completed '${shortcut.name}' ($succeededCount/${steps.size} steps succeeded in ${totalDur}ms).",
            totalDurationMs = totalDur
        )
        _executionState.value = finalState
        env.recordAudit(
            userId,
            "SHORTCUT_CHAIN_RUN",
            pipeline,
            "Executed '${shortcut.name}' ($succeededCount/${steps.size} steps) in ${totalDur}ms",
            "SUCCESS",
            totalDur
        )
        return finalState
    }

    private suspend fun failAtStep(
        userId: String,
        shortcut: CommandShortcut,
        index: Int,
        totalSteps: Int,
        outcomes: List<ShortcutStepOutcome>,
        chainStartMs: Long,
        pipeline: String,
        env: ShortcutExecutionEnvironment
    ): ShortcutExecutionState {
        val totalDur = (System.currentTimeMillis() - chainStartMs).coerceAtLeast(1L)
        val last = outcomes.lastOrNull()
        val state = ShortcutExecutionState(
            status = ShortcutExecutionStatus.FAILED,
            shortcutId = shortcut.id,
            shortcutName = shortcut.name,
            triggerMatched = shortcut.triggerPhrase,
            currentStepIndex = index,
            totalSteps = totalSteps,
            stepOutcomes = outcomes.toList(),
            summaryMessage = "Stopped '${shortcut.name}' at step ${index + 1}/$totalSteps: ${last?.output ?: "Step failed"}",
            totalDurationMs = totalDur
        )
        _executionState.value = state
        env.recordAudit(
            userId,
            "SHORTCUT_CHAIN_FAIL",
            pipeline,
            "Failed '${shortcut.name}' at step ${index + 1}: ${last?.output?.take(120).orEmpty()}",
            "WARNING",
            totalDur
        )
        return state
    }

    companion object {
        fun matchShortcut(
            rawUtterance: String,
            shortcuts: List<CommandShortcut>,
            includeDisabled: Boolean = false
        ): CommandShortcut? {
            val normalizedInput = CommandShortcut.normalizeTrigger(rawUtterance)
            if (normalizedInput.isBlank()) return null

            val candidates = if (includeDisabled) shortcuts else shortcuts.filter { it.isEnabled }
            if (candidates.isEmpty()) return null

            // 1. Exact trigger or alias match (prefer longest normalized trigger)
            var bestExact: Pair<CommandShortcut, Int>? = null
            for (shortcut in candidates) {
                for (trig in shortcut.allNormalizedTriggers()) {
                    if (normalizedInput == trig) {
                        if (bestExact == null || trig.length > bestExact.second) {
                            bestExact = shortcut to trig.length
                        }
                    }
                }
            }
            if (bestExact != null) return bestExact.first

            // 2. Bounded phrase match when speaker embeds trigger cleanly at word boundaries
            var bestPhrase: Pair<CommandShortcut, Int>? = null
            for (shortcut in candidates) {
                for (trig in shortcut.allNormalizedTriggers()) {
                    if (trig.length < 5) continue
                    val boundaryRegex = Regex("""(^|\s)${Regex.escape(trig)}($|\s)""")
                    if (boundaryRegex.containsMatchIn(normalizedInput)) {
                        if (bestPhrase == null || trig.length > bestPhrase.second) {
                            bestPhrase = shortcut to trig.length
                        }
                    }
                }
            }
            return bestPhrase?.first
        }

        fun formatExecutionMarkdown(state: ShortcutExecutionState): String = buildString {
            val icon = when (state.status) {
                ShortcutExecutionStatus.COMPLETED -> "⚡"
                ShortcutExecutionStatus.PAUSED_CONFIRMATION -> "🛡️"
                ShortcutExecutionStatus.BLOCKED -> "🔒"
                ShortcutExecutionStatus.FAILED -> "⚠️"
                else -> "⏳"
            }
            appendLine("$icon **Shortcut:** ${state.shortcutName} (`${state.triggerMatched}`)")
            state.stepOutcomes.forEach { outcome ->
                val badge = when (outcome.status) {
                    ShortcutStepStatus.SUCCESS -> "OK"
                    ShortcutStepStatus.CONFIRM_NEEDED -> "CONFIRM"
                    ShortcutStepStatus.BLOCKED -> "BLOCKED"
                    ShortcutStepStatus.FAILED -> "FAIL"
                    ShortcutStepStatus.SKIPPED -> "SKIP"
                    else -> "..."
                }
                val preview = outcome.output.replace("\n", " ").trim().take(160)
                appendLine("${outcome.stepIndex + 1}. [$badge] **${outcome.step.displayLabel()}** — $preview")
            }
            if (state.isPausedForConfirmation) {
                appendLine()
                appendLine("**Confirmation Required:** ${state.pendingConfirmationSummary ?: state.pendingStepLabel}")
                append("Say **\"confirm\"** or tap **Approve & Resume** in Command Shortcuts.")
            } else {
                appendLine()
                append(state.summaryMessage)
            }
        }.trim()
    }
}
