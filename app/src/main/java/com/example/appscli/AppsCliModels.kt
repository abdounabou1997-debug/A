package com.example.appscli

import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject

/**
 * Standard machine-readable envelope returned by all Sarah Apps CLI commands when `--json` is passed.
 */
data class AppsCliResponse(
    val ok: Boolean,
    val data: Any? = null,
    val error: String? = null
) {
    fun toJsonString(pretty: Boolean = true): String {
        val obj = JSONObject().apply {
            put("ok", ok)
            put("data", toJsonValue(data))
            put("error", error ?: JSONObject.NULL)
        }
        return if (pretty) obj.toString(2) else obj.toString()
    }

    companion object {
        fun toJsonValue(value: Any?): Any {
            return when (value) {
                null -> JSONObject.NULL
                is JSONObject, is JSONArray, is String, is Number, is Boolean -> value
                is AppSummary -> JSONObject().apply {
                    put("packageName", value.packageName)
                    put("label", value.label)
                    put("versionName", value.versionName)
                    put("isGoogleApp", value.isGoogleApp)
                    put("isLaunchable", value.isLaunchable)
                    put("category", value.category)
                }
                is AppInfoDetail -> JSONObject().apply {
                    put("packageName", value.packageName)
                    put("label", value.label)
                    put("versionName", value.versionName)
                    put("versionCode", value.versionCode)
                    put("isGoogleApp", value.isGoogleApp)
                    put("isSystemApp", value.isSystemApp)
                    put("isLaunchable", value.isLaunchable)
                    put("enabled", value.enabled)
                    put("category", value.category)
                    put("supportedIntents", JSONArray(value.supportedIntents))
                    put("guideCached", value.guideCached)
                }
                is AppGuide -> value.toJsonObject()
                is ScreenNodeInfo -> JSONObject().apply {
                    put("index", value.index)
                    put("viewId", value.viewId ?: JSONObject.NULL)
                    put("text", value.text ?: JSONObject.NULL)
                    put("contentDescription", value.contentDescription ?: JSONObject.NULL)
                    put("className", value.className ?: JSONObject.NULL)
                    put("clickable", value.clickable)
                    put("editable", value.editable)
                    put("scrollable", value.scrollable)
                    put("isPassword", value.isPassword)
                    put(
                        "bounds",
                        JSONObject().apply {
                            put("left", value.boundsLeft)
                            put("top", value.boundsTop)
                            put("right", value.boundsRight)
                            put("bottom", value.boundsBottom)
                            put("centerX", value.centerX)
                            put("centerY", value.centerY)
                        }
                    )
                }
                is ScreenSnapshot -> JSONObject().apply {
                    put("activePackage", value.activePackage ?: JSONObject.NULL)
                    put("windowTitle", value.windowTitle ?: JSONObject.NULL)
                    put("nodeCount", value.nodeCount)
                    put("isSecureScreen", value.isSecureScreen)
                    put("secureReason", value.secureReason ?: JSONObject.NULL)
                    put("nodes", JSONArray().apply {
                        value.nodes.forEach { put(toJsonValue(it)) }
                    })
                }
                is NotificationSnapshot -> JSONObject().apply {
                    put("id", value.id)
                    put("key", value.key)
                    put("packageName", value.packageName)
                    put("appLabel", value.appLabel)
                    put("title", value.title)
                    put("text", value.text)
                    put("postTimeMs", value.postTimeMs)
                    put("hasContentIntent", value.hasContentIntent)
                    put("isOngoing", value.isOngoing)
                }
                is DoctorCheckItem -> JSONObject().apply {
                    put("key", value.key)
                    put("title", value.title)
                    put("granted", value.granted)
                    put("requiredForFullVoiceControl", value.requiredForFullVoiceControl)
                    put("detail", value.detail)
                    put("actionHint", value.actionHint)
                }
                is DoctorReport -> JSONObject().apply {
                    put("readyCount", value.readyCount)
                    put("totalChecks", value.totalChecks)
                    put("fullDeviceModeReady", value.fullDeviceModeReady)
                    put("installedAppCount", value.installedAppCount)
                    put("googleAppCount", value.googleAppCount)
                    put("checks", JSONArray().apply {
                        value.checks.forEach { put(toJsonValue(it)) }
                    })
                }
                is CommandSpec -> JSONObject().apply {
                    put("domain", value.domain)
                    put("verb", value.verb)
                    put("syntax", value.syntax)
                    put("description", value.description)
                    put("riskLevel", value.riskLevel)
                }
                is Map<*, *> -> JSONObject().apply {
                    value.entries.forEach { (k, v) ->
                        if (k != null) put(k.toString(), toJsonValue(v))
                    }
                }
                is Iterable<*> -> JSONArray().apply {
                    value.forEach { put(toJsonValue(it)) }
                }
                else -> value.toString()
            }
        }
    }
}

data class AppsCliExecutionOutcome(
    val response: AppsCliResponse,
    val humanText: String,
    val exitCode: Int,
    val requiresConfirmation: Boolean = false,
    val pendingConfirmationCommand: String? = null,
    val confirmationSummary: String? = null,
    val confirmationRiskNote: String? = null,
    val blockedSecureScreen: Boolean = false,
    val launchIntent: Intent? = null,
    val chooserTitle: String? = null,
    val actionCategory: String = "APPS_CLI",
    val auditActionName: String = "APPS_CLI_EXEC"
) {
    fun renderOutput(asJson: Boolean): String =
        if (asJson) response.toJsonString() else humanText
}

data class AppSummary(
    val packageName: String,
    val label: String,
    val versionName: String = "",
    val isGoogleApp: Boolean = false,
    val isLaunchable: Boolean = true,
    val category: String = "App"
)

data class AppInfoDetail(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val isGoogleApp: Boolean,
    val isSystemApp: Boolean,
    val isLaunchable: Boolean,
    val enabled: Boolean,
    val category: String,
    val supportedIntents: List<String>,
    val guideCached: Boolean
)

data class AppGuide(
    val packageName: String,
    val appLabel: String,
    val isGoogleApp: Boolean,
    val cached: Boolean,
    val generatedAtMs: Long,
    val summary: String,
    val capabilities: List<String>,
    val voiceWorkflows: List<String>,
    val commonUiTargets: List<String>,
    val sampleCommands: List<String>
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("packageName", packageName)
        put("appLabel", appLabel)
        put("isGoogleApp", isGoogleApp)
        put("cached", cached)
        put("generatedAtMs", generatedAtMs)
        put("summary", summary)
        put("capabilities", JSONArray(capabilities))
        put("voiceWorkflows", JSONArray(voiceWorkflows))
        put("commonUiTargets", JSONArray(commonUiTargets))
        put("sampleCommands", JSONArray(sampleCommands))
    }

    companion object {
        fun fromJsonObject(obj: JSONObject, cached: Boolean): AppGuide {
            fun jsonList(name: String): List<String> {
                val arr = obj.optJSONArray(name) ?: return emptyList()
                return buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i, "").trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }
            return AppGuide(
                packageName = obj.optString("packageName"),
                appLabel = obj.optString("appLabel"),
                isGoogleApp = obj.optBoolean("isGoogleApp", false),
                cached = cached,
                generatedAtMs = obj.optLong("generatedAtMs", System.currentTimeMillis()),
                summary = obj.optString("summary"),
                capabilities = jsonList("capabilities"),
                voiceWorkflows = jsonList("voiceWorkflows"),
                commonUiTargets = jsonList("commonUiTargets"),
                sampleCommands = jsonList("sampleCommands")
            )
        }
    }
}

data class ScreenNodeInfo(
    val index: Int,
    val viewId: String? = null,
    val text: String? = null,
    val contentDescription: String? = null,
    val className: String? = null,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val isPassword: Boolean = false,
    val boundsLeft: Int = 0,
    val boundsTop: Int = 0,
    val boundsRight: Int = 0,
    val boundsBottom: Int = 0
) {
    val centerX: Int get() = (boundsLeft + boundsRight) / 2
    val centerY: Int get() = (boundsTop + boundsBottom) / 2

    val primaryLabel: String
        get() = text?.takeIf { it.isNotBlank() }
            ?: contentDescription?.takeIf { it.isNotBlank() }
            ?: viewId?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: className?.substringAfterLast('.')?.takeIf { it.isNotBlank() }
            ?: "Node#$index"
}

data class ScreenSnapshot(
    val activePackage: String? = null,
    val windowTitle: String? = null,
    val nodes: List<ScreenNodeInfo> = emptyList(),
    val isSecureScreen: Boolean = false,
    val secureReason: String? = null
) {
    val nodeCount: Int get() = nodes.size
}

data class NotificationSnapshot(
    val id: String,
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTimeMs: Long,
    val hasContentIntent: Boolean,
    val isOngoing: Boolean = false
)

data class DoctorCheckItem(
    val key: String,
    val title: String,
    val granted: Boolean,
    val requiredForFullVoiceControl: Boolean,
    val detail: String,
    val actionHint: String
)

data class DoctorReport(
    val readyCount: Int,
    val totalChecks: Int,
    val fullDeviceModeReady: Boolean,
    val checks: List<DoctorCheckItem>,
    val installedAppCount: Int,
    val googleAppCount: Int
)

data class CommandSpec(
    val domain: String,
    val verb: String,
    val syntax: String,
    val description: String,
    val riskLevel: String
)

sealed interface AppsCliCommand {
    val asJson: Boolean

    data class AppsList(val allPackages: Boolean, override val asJson: Boolean) : AppsCliCommand
    data class AppsInfo(val packageOrName: String, override val asJson: Boolean) : AppsCliCommand
    data class AppsOpen(val packageOrName: String, override val asJson: Boolean) : AppsCliCommand
    data class AppsSearch(val query: String, override val asJson: Boolean) : AppsCliCommand
    data class AppsIntent(
        val packageOrName: String,
        val action: String,
        val extras: List<String>,
        val confirmed: Boolean,
        override val asJson: Boolean
    ) : AppsCliCommand
    data class AppsGuide(
        val packageOrName: String,
        val refresh: Boolean,
        override val asJson: Boolean
    ) : AppsCliCommand

    data class ScreenRead(override val asJson: Boolean) : AppsCliCommand
    data class ScreenTap(
        val target: String,
        val confirmed: Boolean,
        override val asJson: Boolean
    ) : AppsCliCommand
    data class ScreenType(
        val text: String,
        val confirmed: Boolean,
        override val asJson: Boolean
    ) : AppsCliCommand
    data class ScreenScroll(val direction: String, override val asJson: Boolean) : AppsCliCommand
    data class ScreenBack(override val asJson: Boolean) : AppsCliCommand
    data class ScreenHome(override val asJson: Boolean) : AppsCliCommand

    data class NotificationsList(override val asJson: Boolean) : AppsCliCommand
    data class NotificationsOpen(
        val id: String,
        val confirmed: Boolean,
        override val asJson: Boolean
    ) : AppsCliCommand

    data class Doctor(override val asJson: Boolean) : AppsCliCommand
    data class Help(override val asJson: Boolean) : AppsCliCommand
}
