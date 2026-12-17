package com.example.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.headtracking.HeadTrackingConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.sarahDataStore: DataStore<Preferences> by preferencesDataStore(name = "sarah_security_prefs")

enum class TerminalThemeStyle(val label: String, val hexAccent: Long) {
    OBSIDIAN_CORAL("Warm Terracotta", 0xFFFF7A59),
    CYBER_CYAN("Botanical Sage", 0xFF6DD3B5),
    AMBER_VT100("Honey Amber", 0xFFFFBE73)
}

enum class CloudMemoryLevel(
    val key: String,
    val label: String,
    val description: String
) {
    NONE("NONE", "None", "Send 0 stored memories or KG facts"),
    TOP_3("TOP_3", "Top 3 (~200 tok)", "Send at most 3 memories capped at ~200 tokens"),
    FULL("FULL", "Full", "Send recalled memories and KG context (redacted)")
}

data class SarahSettingsState(
    val encryptedGithubPat: String = "",
    val hasGithubToken: Boolean = false,
    val terminalPrompt: String = "sarah@local:~$",
    val terminalTheme: TerminalThemeStyle = TerminalThemeStyle.OBSIDIAN_CORAL,
    val allowWebResearch: Boolean = true,
    val allowGithubAccess: Boolean = true,
    val allowStorageIndexing: Boolean = true,
    val allowBackgroundEvolution: Boolean = true,
    val voiceAutoSpeak: Boolean = true,
    val lastAuditHash: String = "00000000000000000000000000000000",
    val cumulativePrunedNodes: Int = 0,
    val lastPruningReclaimedBytes: Long = 0L,
    val stealthDarkMode: Boolean = false,
    val torProxyHost: String = "127.0.0.1",
    val torProxyPort: Int = 9050,
    val adultModeVerified: Boolean = false,
    val adultAgeConfirmedAtMs: Long = 0L,
    val personalityContextMode: String = "CASUAL_SARCASM",
    val autoExportKnowledgeGraph: Boolean = true,
    val localOnlyMode: Boolean = false,
    val watchedGithubRepos: List<String> = emptyList(),
    val githubMonitorEnabled: Boolean = false,
    val githubMonitorIntervalSec: Int = 300,
    val githubMonitorLastCursors: Map<String, String> = emptyMap(),
    val activeControllerProfileId: String = "ds4_nav_default",
    val ds4OfflineMode: Boolean = false,
    val ds4OverlayEnabled: Boolean = false,
    val ds4LowBatteryThreshold: Int = 20,
    val sassLevel: Int = 2,
    val agentAutonomy: String = "balanced",
    val persistedStageJson: String = "",
    val cloudConsentAccepted: Boolean = false,
    val cloudMemoryLevel: CloudMemoryLevel = CloudMemoryLevel.NONE,
    val headTrackingConfig: HeadTrackingConfig = HeadTrackingConfig()
)

class SarahPreferences(private val context: Context) {
    private object Keys {
        val ENCRYPTED_GITHUB_PAT = stringPreferencesKey("encrypted_github_pat")
        val TERMINAL_PROMPT = stringPreferencesKey("terminal_prompt")
        val TERMINAL_THEME = stringPreferencesKey("terminal_theme")
        val ALLOW_WEB_RESEARCH = booleanPreferencesKey("allow_web_research")
        val ALLOW_GITHUB_ACCESS = booleanPreferencesKey("allow_github_access")
        val ALLOW_STORAGE_INDEXING = booleanPreferencesKey("allow_storage_indexing")
        val ALLOW_BACKGROUND_EVOLUTION = booleanPreferencesKey("allow_background_evolution")
        val VOICE_AUTO_SPEAK = booleanPreferencesKey("voice_auto_speak")
        val LAST_AUDIT_HASH = stringPreferencesKey("last_audit_hash")
        val CUMULATIVE_PRUNED_NODES = intPreferencesKey("cumulative_pruned_nodes")
        val LAST_PRUNING_RECLAIMED_BYTES = longPreferencesKey("last_pruning_reclaimed_bytes")
        val STEALTH_DARK_MODE = booleanPreferencesKey("stealth_dark_mode")
        val TOR_PROXY_HOST = stringPreferencesKey("tor_proxy_host")
        val TOR_PROXY_PORT = intPreferencesKey("tor_proxy_port")
        val ADULT_MODE_VERIFIED = booleanPreferencesKey("adult_mode_verified")
        val ADULT_AGE_CONFIRMED_AT_MS = longPreferencesKey("adult_age_confirmed_at_ms")
        val PERSONALITY_CONTEXT_MODE = stringPreferencesKey("personality_context_mode")
        val AUTO_EXPORT_KNOWLEDGE_GRAPH = booleanPreferencesKey("auto_export_knowledge_graph")
        val LOCAL_ONLY_MODE = booleanPreferencesKey("local_only_mode")
        val WATCHED_GITHUB_REPOS = stringPreferencesKey("watched_github_repos")
        val GITHUB_MONITOR_ENABLED = booleanPreferencesKey("github_monitor_enabled")
        val GITHUB_MONITOR_INTERVAL_SEC = intPreferencesKey("github_monitor_interval_sec")
        val GITHUB_MONITOR_CURSORS = stringPreferencesKey("github_monitor_cursors")
        val ACTIVE_CONTROLLER_PROFILE_ID = stringPreferencesKey("active_controller_profile_id")
        val DS4_OFFLINE_MODE = booleanPreferencesKey("ds4_offline_mode")
        val DS4_OVERLAY_ENABLED = booleanPreferencesKey("ds4_overlay_enabled")
        val DS4_LOW_BATTERY_THRESHOLD = intPreferencesKey("ds4_low_battery_threshold")
        val SASS_LEVEL = intPreferencesKey("sass_level")
        val AGENT_AUTONOMY = stringPreferencesKey("agent_autonomy")
        val PERSISTED_STAGE_JSON = stringPreferencesKey("persisted_stage_json")
        val CLOUD_CONSENT_ACCEPTED = booleanPreferencesKey("cloud_consent_accepted")
        val CLOUD_MEMORY_LEVEL = stringPreferencesKey("cloud_memory_level")
        val HEAD_TRACKING_CONFIG_JSON = stringPreferencesKey("head_tracking_config_json")
    }

    val settingsFlow: Flow<SarahSettingsState> = context.sarahDataStore.data.map { prefs ->
        val encryptedPat = prefs[Keys.ENCRYPTED_GITHUB_PAT].orEmpty()
        val themeName = prefs[Keys.TERMINAL_THEME] ?: TerminalThemeStyle.OBSIDIAN_CORAL.name
        val theme = runCatching { TerminalThemeStyle.valueOf(themeName) }
            .getOrDefault(TerminalThemeStyle.OBSIDIAN_CORAL)
        val cloudLevelName = prefs[Keys.CLOUD_MEMORY_LEVEL] ?: CloudMemoryLevel.NONE.name
        val cloudMemoryLevel = runCatching { CloudMemoryLevel.valueOf(cloudLevelName) }
            .getOrDefault(CloudMemoryLevel.NONE)
        SarahSettingsState(
            encryptedGithubPat = encryptedPat,
            hasGithubToken = encryptedPat.isNotBlank(),
            terminalPrompt = prefs[Keys.TERMINAL_PROMPT] ?: "sarah@local:~$",
            terminalTheme = theme,
            allowWebResearch = prefs[Keys.ALLOW_WEB_RESEARCH] ?: true,
            allowGithubAccess = prefs[Keys.ALLOW_GITHUB_ACCESS] ?: true,
            allowStorageIndexing = prefs[Keys.ALLOW_STORAGE_INDEXING] ?: true,
            allowBackgroundEvolution = prefs[Keys.ALLOW_BACKGROUND_EVOLUTION] ?: true,
            voiceAutoSpeak = prefs[Keys.VOICE_AUTO_SPEAK] ?: true,
            lastAuditHash = prefs[Keys.LAST_AUDIT_HASH] ?: "00000000000000000000000000000000",
            cumulativePrunedNodes = prefs[Keys.CUMULATIVE_PRUNED_NODES] ?: 0,
            lastPruningReclaimedBytes = prefs[Keys.LAST_PRUNING_RECLAIMED_BYTES] ?: 0L,
            stealthDarkMode = prefs[Keys.STEALTH_DARK_MODE] ?: false,
            torProxyHost = prefs[Keys.TOR_PROXY_HOST] ?: "127.0.0.1",
            torProxyPort = prefs[Keys.TOR_PROXY_PORT] ?: 9050,
            adultModeVerified = prefs[Keys.ADULT_MODE_VERIFIED] ?: false,
            adultAgeConfirmedAtMs = prefs[Keys.ADULT_AGE_CONFIRMED_AT_MS] ?: 0L,
            personalityContextMode = prefs[Keys.PERSONALITY_CONTEXT_MODE] ?: "CASUAL_SARCASM",
            autoExportKnowledgeGraph = prefs[Keys.AUTO_EXPORT_KNOWLEDGE_GRAPH] ?: true,
            localOnlyMode = prefs[Keys.LOCAL_ONLY_MODE] ?: false,
            watchedGithubRepos = parseWatchedRepos(prefs[Keys.WATCHED_GITHUB_REPOS]),
            githubMonitorEnabled = prefs[Keys.GITHUB_MONITOR_ENABLED] ?: false,
            githubMonitorIntervalSec = (prefs[Keys.GITHUB_MONITOR_INTERVAL_SEC] ?: 300).coerceIn(30, 86400),
            githubMonitorLastCursors = parseMonitorCursors(prefs[Keys.GITHUB_MONITOR_CURSORS]),
            activeControllerProfileId = prefs[Keys.ACTIVE_CONTROLLER_PROFILE_ID] ?: "ds4_nav_default",
            ds4OfflineMode = prefs[Keys.DS4_OFFLINE_MODE] ?: false,
            ds4OverlayEnabled = prefs[Keys.DS4_OVERLAY_ENABLED] ?: false,
            ds4LowBatteryThreshold = (prefs[Keys.DS4_LOW_BATTERY_THRESHOLD] ?: 20).coerceIn(5, 50),
            sassLevel = (prefs[Keys.SASS_LEVEL] ?: 2).coerceIn(0, 3),
            agentAutonomy = prefs[Keys.AGENT_AUTONOMY] ?: "balanced",
            persistedStageJson = prefs[Keys.PERSISTED_STAGE_JSON].orEmpty(),
            cloudConsentAccepted = prefs[Keys.CLOUD_CONSENT_ACCEPTED] ?: false,
            cloudMemoryLevel = cloudMemoryLevel,
            headTrackingConfig = decodeHeadTrackingConfig(prefs[Keys.HEAD_TRACKING_CONFIG_JSON])
        )
    }

    suspend fun saveGithubPat(rawToken: String) {
        val encrypted = SarahCryptoManager.encryptSecret(rawToken.trim())
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_GITHUB_PAT] = encrypted
        }
    }

    suspend fun clearGithubPat() {
        context.sarahDataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_GITHUB_PAT)
        }
    }

    suspend fun updateTerminalConfig(prompt: String, theme: TerminalThemeStyle) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.TERMINAL_PROMPT] = prompt.trim().ifBlank { "sarah@local:~$" }.take(32)
            prefs[Keys.TERMINAL_THEME] = theme.name
        }
    }

    suspend fun setCapabilityToggle(
        allowWeb: Boolean? = null,
        allowGithub: Boolean? = null,
        allowStorage: Boolean? = null,
        allowEvolution: Boolean? = null,
        voiceAutoSpeak: Boolean? = null
    ) {
        context.sarahDataStore.edit { prefs ->
            allowWeb?.let { prefs[Keys.ALLOW_WEB_RESEARCH] = it }
            allowGithub?.let { prefs[Keys.ALLOW_GITHUB_ACCESS] = it }
            allowStorage?.let { prefs[Keys.ALLOW_STORAGE_INDEXING] = it }
            allowEvolution?.let { prefs[Keys.ALLOW_BACKGROUND_EVOLUTION] = it }
            voiceAutoSpeak?.let { prefs[Keys.VOICE_AUTO_SPEAK] = it }
        }
    }

    suspend fun setStealthDarkMode(enabled: Boolean) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.STEALTH_DARK_MODE] = enabled
        }
    }

    suspend fun confirmAdultAge(verified: Boolean) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.ADULT_MODE_VERIFIED] = verified
            prefs[Keys.ADULT_AGE_CONFIRMED_AT_MS] = if (verified) System.currentTimeMillis() else 0L
            if (!verified) {
                prefs[Keys.STEALTH_DARK_MODE] = false
            }
        }
    }

    suspend fun setPersonalityContextMode(modeName: String) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.PERSONALITY_CONTEXT_MODE] = modeName
        }
    }

    suspend fun setAutoExportKnowledgeGraph(enabled: Boolean) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.AUTO_EXPORT_KNOWLEDGE_GRAPH] = enabled
        }
    }

    suspend fun setLocalOnlyMode(enabled: Boolean) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.LOCAL_ONLY_MODE] = enabled
        }
    }

    suspend fun setAgentAutonomy(level: String) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.AGENT_AUTONOMY] = level
        }
    }

    suspend fun setSassLevel(level: Int) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.SASS_LEVEL] = level.coerceIn(0, 3)
        }
    }

    suspend fun savePersistedStageJson(json: String) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.PERSISTED_STAGE_JSON] = json.take(8192)
        }
    }

    suspend fun setCloudConsentAccepted(accepted: Boolean) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.CLOUD_CONSENT_ACCEPTED] = accepted
        }
    }

    suspend fun setCloudMemoryLevel(level: CloudMemoryLevel) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.CLOUD_MEMORY_LEVEL] = level.name
        }
    }

    suspend fun clearAll() {
        context.sarahDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    suspend fun updateTorProxyConfig(host: String, port: Int) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.TOR_PROXY_HOST] = host.trim().ifBlank { "127.0.0.1" }
            prefs[Keys.TOR_PROXY_PORT] = port.coerceIn(1, 65535)
        }
    }

    suspend fun updateLastAuditHash(hash: String) {
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.LAST_AUDIT_HASH] = hash
        }
    }

    suspend fun recordPruningStats(nodesPrunedThisPass: Int, reclaimedBytesThisPass: Long): Int {
        var updatedTotal = 0
        context.sarahDataStore.edit { prefs ->
            val current = prefs[Keys.CUMULATIVE_PRUNED_NODES] ?: 0
            updatedTotal = current + nodesPrunedThisPass.coerceAtLeast(0)
            prefs[Keys.CUMULATIVE_PRUNED_NODES] = updatedTotal
            if (reclaimedBytesThisPass > 0L) {
                prefs[Keys.LAST_PRUNING_RECLAIMED_BYTES] = reclaimedBytesThisPass
            }
        }
        return updatedTotal
    }

    suspend fun addWatchedGithubRepo(ownerRepo: String): List<String> {
        val clean = normalizeOwnerRepo(ownerRepo) ?: return parseWatchedRepos(null)
        var updated = emptyList<String>()
        context.sarahDataStore.edit { prefs ->
            val current = parseWatchedRepos(prefs[Keys.WATCHED_GITHUB_REPOS])
            updated = (current.filterNot { it.equals(clean, ignoreCase = true) } + clean).distinct()
            prefs[Keys.WATCHED_GITHUB_REPOS] = updated.joinToString("\n")
        }
        return updated
    }

    suspend fun removeWatchedGithubRepo(ownerRepo: String): List<String> {
        val clean = normalizeOwnerRepo(ownerRepo) ?: ownerRepo.trim()
        var updated = emptyList<String>()
        context.sarahDataStore.edit { prefs ->
            val current = parseWatchedRepos(prefs[Keys.WATCHED_GITHUB_REPOS])
            updated = current.filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.WATCHED_GITHUB_REPOS] = updated.joinToString("\n")
        }
        return updated
    }

    suspend fun setGithubMonitorConfig(enabled: Boolean? = null, intervalSec: Int? = null) {
        context.sarahDataStore.edit { prefs ->
            enabled?.let { prefs[Keys.GITHUB_MONITOR_ENABLED] = it }
            intervalSec?.let { prefs[Keys.GITHUB_MONITOR_INTERVAL_SEC] = it.coerceIn(30, 86400) }
        }
    }

    suspend fun updateGithubMonitorCursor(repoFullName: String, cursorSignature: String) {
        val cleanRepo = normalizeOwnerRepo(repoFullName) ?: return
        context.sarahDataStore.edit { prefs ->
            val map = parseMonitorCursors(prefs[Keys.GITHUB_MONITOR_CURSORS]).toMutableMap()
            map[cleanRepo] = cursorSignature
            prefs[Keys.GITHUB_MONITOR_CURSORS] = map.entries.joinToString("\n") { "${it.key}=${it.value}" }
        }
    }

    suspend fun setControllerConfig(
        activeProfileId: String? = null,
        offlineMode: Boolean? = null,
        overlayEnabled: Boolean? = null,
        lowBatteryThreshold: Int? = null
    ) {
        context.sarahDataStore.edit { prefs ->
            activeProfileId?.let { prefs[Keys.ACTIVE_CONTROLLER_PROFILE_ID] = it }
            offlineMode?.let { prefs[Keys.DS4_OFFLINE_MODE] = it }
            overlayEnabled?.let { prefs[Keys.DS4_OVERLAY_ENABLED] = it }
            lowBatteryThreshold?.let { prefs[Keys.DS4_LOW_BATTERY_THRESHOLD] = it.coerceIn(5, 50) }
        }
    }

    suspend fun saveHeadTrackingConfig(config: HeadTrackingConfig) {
        val clean = config.clamped()
        val encoded = JSONObject().apply {
            put("enabled", clean.enabled)
            put("sensitivityX", clean.sensitivityX.toDouble())
            put("sensitivityY", clean.sensitivityY.toDouble())
            put("deadzoneDeg", clean.deadzoneDeg.toDouble())
            put("smoothingAlpha", clean.smoothingAlpha.toDouble())
            put("dwellClickEnabled", clean.dwellClickEnabled)
            put("dwellTimeMs", clean.dwellTimeMs)
            put("dwellRadiusPx", clean.dwellRadiusPx.toDouble())
            put("blinkClickEnabled", clean.blinkClickEnabled)
            put("winkBackEnabled", clean.winkBackEnabled)
            put("smileVoiceEnabled", clean.smileVoiceEnabled)
            put("headTiltScrollEnabled", clean.headTiltScrollEnabled)
            put("eyesClosedPauseEnabled", clean.eyesClosedPauseEnabled)
            put("invertX", clean.invertX)
            put("invertY", clean.invertY)
            put("calYaw", clean.calibratedCenterYawDeg.toDouble())
            put("calPitch", clean.calibratedCenterPitchDeg.toDouble())
            put("calGazeX", clean.calibratedGazeOffsetX.toDouble())
            put("calGazeY", clean.calibratedGazeOffsetY.toDouble())
        }.toString()
        context.sarahDataStore.edit { prefs ->
            prefs[Keys.HEAD_TRACKING_CONFIG_JSON] = encoded
        }
    }

    companion object {
        internal fun decodeHeadTrackingConfig(raw: String?): HeadTrackingConfig {
            if (raw.isNullOrBlank()) return HeadTrackingConfig()
            return runCatching {
                val obj = JSONObject(raw)
                HeadTrackingConfig(
                    enabled = obj.optBoolean("enabled", false),
                    sensitivityX = obj.optDouble("sensitivityX", 1.45).toFloat(),
                    sensitivityY = obj.optDouble("sensitivityY", 1.45).toFloat(),
                    deadzoneDeg = obj.optDouble("deadzoneDeg", 2.6).toFloat(),
                    smoothingAlpha = obj.optDouble("smoothingAlpha", 0.32).toFloat(),
                    dwellClickEnabled = obj.optBoolean("dwellClickEnabled", true),
                    dwellTimeMs = obj.optLong("dwellTimeMs", 1100L),
                    dwellRadiusPx = obj.optDouble("dwellRadiusPx", 42.0).toFloat(),
                    blinkClickEnabled = obj.optBoolean("blinkClickEnabled", true),
                    winkBackEnabled = obj.optBoolean("winkBackEnabled", true),
                    smileVoiceEnabled = obj.optBoolean("smileVoiceEnabled", false),
                    headTiltScrollEnabled = obj.optBoolean("headTiltScrollEnabled", true),
                    eyesClosedPauseEnabled = obj.optBoolean("eyesClosedPauseEnabled", true),
                    invertX = obj.optBoolean("invertX", false),
                    invertY = obj.optBoolean("invertY", false),
                    calibratedCenterYawDeg = obj.optDouble("calYaw", 0.0).toFloat(),
                    calibratedCenterPitchDeg = obj.optDouble("calPitch", 0.0).toFloat(),
                    calibratedGazeOffsetX = obj.optDouble("calGazeX", 0.0).toFloat(),
                    calibratedGazeOffsetY = obj.optDouble("calGazeY", 0.0).toFloat()
                ).clamped()
            }.getOrDefault(HeadTrackingConfig())
        }

        internal fun normalizeOwnerRepo(raw: String): String? {
            val cleaned = raw.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .trim('/')
            val parts = cleaned.split("/").filter { it.isNotBlank() }
            if (parts.size < 2) return null
            return "${parts[0]}/${parts[1]}"
        }

        private fun parseWatchedRepos(encoded: String?): List<String> {
            if (encoded.isNullOrBlank()) return emptyList()
            return encoded.lineSequence()
                .mapNotNull { normalizeOwnerRepo(it) }
                .distinctBy { it.lowercase(java.util.Locale.US) }
                .toList()
        }

        private fun parseMonitorCursors(encoded: String?): Map<String, String> {
            if (encoded.isNullOrBlank()) return emptyMap()
            return encoded.lineSequence()
                .mapNotNull { line ->
                    val idx = line.indexOf('=')
                    if (idx <= 0) null
                    else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
                }
                .filter { it.first.isNotBlank() }
                .toMap()
        }
    }
}
