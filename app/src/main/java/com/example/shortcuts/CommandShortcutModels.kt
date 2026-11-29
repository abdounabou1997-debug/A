package com.example.shortcuts

import com.example.data.local.CommandShortcutEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

enum class ShortcutCategory(
    val displayName: String,
    val shortBadge: String
) {
    ASSISTIVE_VOICE("Assistive Voice", "VOICE"),
    GOOGLE_APPS("Google Apps", "APPS"),
    SYSTEM_OPS("System Ops", "OPS"),
    PRODUCTIVITY("Productivity", "FLOW")
}

enum class ShortcutStepKind(
    val displayName: String,
    val shortTag: String,
    val placeholder: String
) {
    APPS_CLI("Apps CLI", "APPS", "e.g. apps open gmail or screen read"),
    TERMINAL("Terminal", "TERM", "e.g. health check or flush sync"),
    SARAH_ASK("Ask Sarah", "ASK", "e.g. Summarize my notifications"),
    LOCAL_ONLY("Privacy Mode", "PRIV", "on or off"),
    DELAY("Wait Delay (ms)", "WAIT", "e.g. 1200")
}

data class ShortcutStep(
    val id: String = UUID.randomUUID().toString(),
    val kind: ShortcutStepKind = ShortcutStepKind.APPS_CLI,
    val command: String = "",
    val label: String = "",
    val stopOnError: Boolean = true,
    val enabled: Boolean = true
) {
    fun displayLabel(): String {
        val clean = label.trim()
        return if (clean.isNotBlank()) clean else "${kind.shortTag}: ${command.trim().take(48)}"
    }

    fun isPotentiallySensitive(): Boolean {
        if (kind != ShortcutStepKind.APPS_CLI) return false
        val lower = command.trim().lowercase(Locale.US)
        return lower.contains(" send") ||
            lower.contains(" delete") ||
            lower.contains(" pay") ||
            lower.contains(" install") ||
            lower.startsWith("screen tap") ||
            lower.startsWith("notifications open")
    }
}

data class CommandShortcut(
    val id: String = "sc_${UUID.randomUUID().toString().take(12)}",
    val userId: String = "",
    val name: String = "",
    val triggerPhrase: String = "",
    val aliases: List<String> = emptyList(),
    val category: ShortcutCategory = ShortcutCategory.ASSISTIVE_VOICE,
    val description: String = "",
    val steps: List<ShortcutStep> = emptyList(),
    val isEnabled: Boolean = true,
    val runCount: Long = 0L,
    val lastRunAtMs: Long = 0L,
    val syncedToCloud: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun allNormalizedTriggers(): List<String> {
        return (listOf(triggerPhrase) + aliases)
            .map { normalizeTrigger(it) }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun aliasesCsv(): String = aliases
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(", ")
        .take(300)

    fun toEntity(): CommandShortcutEntity {
        return CommandShortcutEntity(
            id = id.take(120).ifBlank { "sc_${UUID.randomUUID().toString().take(12)}" },
            userId = userId,
            name = name.trim().take(80).ifBlank { "Voice Shortcut" },
            triggerPhrase = triggerPhrase.trim().take(120).ifBlank { "run shortcut" },
            aliasesCsv = aliasesCsv(),
            category = category.name,
            description = description.trim().take(300),
            stepsJson = encodeStepsJson(steps).take(16000),
            isEnabled = isEnabled,
            runCount = runCount.coerceAtLeast(0L),
            lastRunAtMs = lastRunAtMs.coerceAtLeast(0L),
            syncedToCloud = syncedToCloud,
            updatedAtMs = updatedAtMs
        )
    }

    companion object {
        private val WAKE_PREFIX_REGEX =
            Regex("^(hey\\s+sarah|ok\\s+sarah|okay\\s+sarah|sarah)[,:\\s]+", RegexOption.IGNORE_CASE)
        private val RUN_VERB_REGEX =
            Regex("^(please\\s+)?(run|execute|trigger|activate|start|launch)\\s+(the\\s+)?(shortcut\\s+|macro\\s+)?", RegexOption.IGNORE_CASE)

        fun normalizeTrigger(raw: String): String {
            var current = raw.trim()
            current = current.replace(WAKE_PREFIX_REGEX, "").trim()
            current = current.replace(RUN_VERB_REGEX, "").trim()
            return current.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9\\s/_-]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun encodeStepsJson(steps: List<ShortcutStep>): String {
            val arr = JSONArray()
            steps.take(16).forEach { step ->
                arr.put(
                    JSONObject().apply {
                        put("id", step.id.ifBlank { UUID.randomUUID().toString().take(8) })
                        put("kind", step.kind.name)
                        put("command", step.command.trim().take(500))
                        put("label", step.label.trim().take(80))
                        put("stopOnError", step.stopOnError)
                        put("enabled", step.enabled)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeStepsJson(rawJson: String): List<ShortcutStep> {
            if (rawJson.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(rawJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val kindName = obj.optString("kind", ShortcutStepKind.APPS_CLI.name)
                        val kind = ShortcutStepKind.entries.firstOrNull { it.name == kindName }
                            ?: ShortcutStepKind.APPS_CLI
                        val cmd = obj.optString("command", "").trim()
                        if (cmd.isNotBlank() || kind == ShortcutStepKind.DELAY) {
                            add(
                                ShortcutStep(
                                    id = obj.optString("id", "step_$i").ifBlank { "step_$i" },
                                    kind = kind,
                                    command = cmd,
                                    label = obj.optString("label", ""),
                                    stopOnError = obj.optBoolean("stopOnError", true),
                                    enabled = obj.optBoolean("enabled", true)
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun fromEntity(entity: CommandShortcutEntity): CommandShortcut {
            val cat = ShortcutCategory.entries.firstOrNull { it.name == entity.category }
                ?: ShortcutCategory.ASSISTIVE_VOICE
            val parsedAliases = entity.aliasesCsv
                .split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
            return CommandShortcut(
                id = entity.id,
                userId = entity.userId,
                name = entity.name,
                triggerPhrase = entity.triggerPhrase,
                aliases = parsedAliases,
                category = cat,
                description = entity.description,
                steps = decodeStepsJson(entity.stepsJson),
                isEnabled = entity.isEnabled,
                runCount = entity.runCount,
                lastRunAtMs = entity.lastRunAtMs,
                syncedToCloud = entity.syncedToCloud,
                updatedAtMs = entity.updatedAtMs
            )
        }

        fun starterTemplates(userId: String): List<CommandShortcut> {
            val now = System.currentTimeMillis()
            return listOf(
                CommandShortcut(
                    id = "shortcut_morning_brief",
                    userId = userId,
                    name = "Morning Hands-Free Briefing",
                    triggerPhrase = "morning briefing",
                    aliases = listOf("start my day", "daily brief"),
                    category = ShortcutCategory.ASSISTIVE_VOICE,
                    description = "Lists live notifications, checks system health, and asks Sarah for a daily focus summary.",
                    steps = listOf(
                        ShortcutStep(
                            id = "mb_1",
                            kind = ShortcutStepKind.APPS_CLI,
                            command = "notifications list",
                            label = "Read Active Notifications",
                            stopOnError = false
                        ),
                        ShortcutStep(
                            id = "mb_2",
                            kind = ShortcutStepKind.TERMINAL,
                            command = "health check",
                            label = "Run Neural Diagnostics",
                            stopOnError = false
                        ),
                        ShortcutStep(
                            id = "mb_3",
                            kind = ShortcutStepKind.SARAH_ASK,
                            command = "Summarize my recent memories and give me a concise morning briefing.",
                            label = "Daily Briefing Summary",
                            stopOnError = false
                        )
                    ),
                    isEnabled = true,
                    updatedAtMs = now
                ),
                CommandShortcut(
                    id = "shortcut_check_gmail",
                    userId = userId,
                    name = "Open Gmail & Read Screen",
                    triggerPhrase = "check my gmail",
                    aliases = listOf("open gmail and read", "read my emails"),
                    category = ShortcutCategory.GOOGLE_APPS,
                    description = "Opens Gmail, waits briefly for UI settle, and reads accessible screen elements.",
                    steps = listOf(
                        ShortcutStep(
                            id = "gm_1",
                            kind = ShortcutStepKind.APPS_CLI,
                            command = "apps open gmail",
                            label = "Open Gmail",
                            stopOnError = true
                        ),
                        ShortcutStep(
                            id = "gm_2",
                            kind = ShortcutStepKind.DELAY,
                            command = "1200",
                            label = "Wait for Inbox UI (1.2s)",
                            stopOnError = false
                        ),
                        ShortcutStep(
                            id = "gm_3",
                            kind = ShortcutStepKind.APPS_CLI,
                            command = "screen read",
                            label = "Read Screen Content",
                            stopOnError = false
                        )
                    ),
                    isEnabled = true,
                    updatedAtMs = now - 1000L
                ),
                CommandShortcut(
                    id = "shortcut_maps_home",
                    userId = userId,
                    name = "Hands-Free Google Maps",
                    triggerPhrase = "open maps mode",
                    aliases = listOf("hands free maps", "check google maps"),
                    category = ShortcutCategory.GOOGLE_APPS,
                    description = "Launches Google Maps, waits for navigation controls, and inspects screen accessibility nodes.",
                    steps = listOf(
                        ShortcutStep(
                            id = "mp_1",
                            kind = ShortcutStepKind.APPS_CLI,
                            command = "apps open maps",
                            label = "Launch Google Maps",
                            stopOnError = true
                        ),
                        ShortcutStep(
                            id = "mp_2",
                            kind = ShortcutStepKind.DELAY,
                            command = "1000",
                            label = "Settle Map UI (1.0s)",
                            stopOnError = false
                        ),
                        ShortcutStep(
                            id = "mp_3",
                            kind = ShortcutStepKind.APPS_CLI,
                            command = "screen read",
                            label = "Read Map Screen",
                            stopOnError = false
                        )
                    ),
                    isEnabled = true,
                    updatedAtMs = now - 2000L
                ),
                CommandShortcut(
                    id = "shortcut_neural_sync",
                    userId = userId,
                    name = "Neural Tune & Cloud Backup",
                    triggerPhrase = "tune and sync",
                    aliases = listOf("train and backup", "system tuneup"),
                    category = ShortcutCategory.SYSTEM_OPS,
                    description = "Trains an experience replay batch, consolidates Hebbian traces, and syncs Room to Firestore.",
                    steps = listOf(
                        ShortcutStep(
                            id = "ns_1",
                            kind = ShortcutStepKind.TERMINAL,
                            command = "model train",
                            label = "Train Replay Epoch",
                            stopOnError = true
                        ),
                        ShortcutStep(
                            id = "ns_2",
                            kind = ShortcutStepKind.TERMINAL,
                            command = "model hebbian",
                            label = "Hebbian Plasticity Pass",
                            stopOnError = false
                        ),
                        ShortcutStep(
                            id = "ns_3",
                            kind = ShortcutStepKind.TERMINAL,
                            command = "flush sync",
                            label = "Sync Pending Cloud Data",
                            stopOnError = false
                        )
                    ),
                    isEnabled = true,
                    updatedAtMs = now - 3000L
                )
            )
        }
    }
}

data class ShortcutActionPreset(
    val id: String,
    val label: String,
    val kind: ShortcutStepKind,
    val command: String
)

object CommandShortcutStepPresets {
    val presets: List<ShortcutActionPreset> = listOf(
        ShortcutActionPreset("p_gmail", "Open Gmail", ShortcutStepKind.APPS_CLI, "apps open gmail"),
        ShortcutActionPreset("p_maps", "Open Maps", ShortcutStepKind.APPS_CLI, "apps open maps"),
        ShortcutActionPreset("p_yt", "Open YouTube", ShortcutStepKind.APPS_CLI, "apps open youtube"),
        ShortcutActionPreset("p_chrome", "Open Chrome", ShortcutStepKind.APPS_CLI, "apps open chrome"),
        ShortcutActionPreset("p_read", "Read Screen", ShortcutStepKind.APPS_CLI, "screen read"),
        ShortcutActionPreset("p_scroll", "Scroll Down", ShortcutStepKind.APPS_CLI, "screen scroll"),
        ShortcutActionPreset("p_back", "Go Back", ShortcutStepKind.APPS_CLI, "screen back"),
        ShortcutActionPreset("p_home", "Home Screen", ShortcutStepKind.APPS_CLI, "screen home"),
        ShortcutActionPreset("p_notif", "Notifications", ShortcutStepKind.APPS_CLI, "notifications list"),
        ShortcutActionPreset("p_doctor", "Apps Doctor", ShortcutStepKind.APPS_CLI, "doctor"),
        ShortcutActionPreset("p_wait", "Wait 1.2s", ShortcutStepKind.DELAY, "1200"),
        ShortcutActionPreset("p_health", "Health Check", ShortcutStepKind.TERMINAL, "health check"),
        ShortcutActionPreset("p_train", "Train Model", ShortcutStepKind.TERMINAL, "model train"),
        ShortcutActionPreset("p_sync", "Sync Cloud", ShortcutStepKind.TERMINAL, "flush sync"),
        ShortcutActionPreset("p_priv_on", "Local-Only ON", ShortcutStepKind.LOCAL_ONLY, "on"),
        ShortcutActionPreset("p_ask", "Ask Brief", ShortcutStepKind.SARAH_ASK, "Summarize what is on my screen or in my recent logs.")
    )
}

enum class ShortcutStepStatus {
    PENDING,
    RUNNING,
    SUCCESS,
    CONFIRM_NEEDED,
    BLOCKED,
    FAILED,
    SKIPPED
}

data class ShortcutStepOutcome(
    val stepIndex: Int,
    val step: ShortcutStep,
    val status: ShortcutStepStatus,
    val output: String = "",
    val exitCode: Int = 0,
    val durationMs: Long = 0L
)

enum class ShortcutExecutionStatus {
    IDLE,
    RUNNING,
    PAUSED_CONFIRMATION,
    BLOCKED,
    COMPLETED,
    FAILED
}

data class ShortcutExecutionState(
    val status: ShortcutExecutionStatus = ShortcutExecutionStatus.IDLE,
    val shortcutId: String = "",
    val shortcutName: String = "",
    val triggerMatched: String = "",
    val currentStepIndex: Int = -1,
    val totalSteps: Int = 0,
    val stepOutcomes: List<ShortcutStepOutcome> = emptyList(),
    val summaryMessage: String = "",
    val pendingConfirmationCommand: String? = null,
    val pendingStepLabel: String? = null,
    val pendingConfirmationSummary: String? = null,
    val pendingConfirmationRiskNote: String? = null,
    val pausedShortcut: CommandShortcut? = null,
    val pausedStepIndex: Int = -1,
    val pausedViaVoice: Boolean = false,
    val totalDurationMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val isActive: Boolean
        get() = status != ShortcutExecutionStatus.IDLE

    val isPausedForConfirmation: Boolean
        get() = status == ShortcutExecutionStatus.PAUSED_CONFIRMATION && pausedShortcut != null
}
