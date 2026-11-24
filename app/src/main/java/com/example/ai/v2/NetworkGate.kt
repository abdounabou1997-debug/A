package com.example.ai.v2

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean

enum class NetworkFeature(val key: String, val displayName: String) {
    WEB("web", "Web Research"),
    GITHUB("github", "GitHub API"),
    FIRESTORE("firestore", "Cloud Backup Sync"),
    MODEL_DOWNLOAD("model_download", "Model Packages"),
    GEMINI("gemini", "Gemini Cloud Reasoning")
}

data class NetworkGateSnapshot(
    val localOnlyEnabled: Boolean = false,
    val bytesSentByFeature: Map<String, Long> = emptyMap(),
    val blockedRequestsCount: Int = 0,
    val lastBlockedFeature: String? = null,
    val dayKey: Int = currentDayKey()
) {
    val totalBytesSentToday: Long
        get() = if (localOnlyEnabled) 0L else bytesSentByFeature.values.sum()

    fun bytesFor(feature: NetworkFeature): Long =
        if (localOnlyEnabled) 0L else (bytesSentByFeature[feature.key] ?: 0L)

    companion object {
        fun currentDayKey(): Int {
            val cal = Calendar.getInstance()
            return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        }
    }
}

/**
 * Single privacy & bandwidth gate for all outbound network calls (Web, GitHub, Firestore, Models).
 * When Local-Only mode is enabled, every outbound feature check is denied and daily byte counters
 * strictly report zero transmitted bytes.
 */
class NetworkGate {

    private val localOnlyFlag = AtomicBoolean(false)
    private val _snapshot = MutableStateFlow(NetworkGateSnapshot())
    val snapshot: StateFlow<NetworkGateSnapshot> = _snapshot.asStateFlow()

    val isLocalOnly: Boolean
        get() = localOnlyFlag.get()

    fun setLocalOnly(enabled: Boolean) {
        localOnlyFlag.set(enabled)
        _snapshot.update { cur ->
            val today = NetworkGateSnapshot.currentDayKey()
            val resetMap = if (enabled || cur.dayKey != today) emptyMap() else cur.bytesSentByFeature
            cur.copy(
                localOnlyEnabled = enabled,
                bytesSentByFeature = resetMap,
                dayKey = today
            )
        }
    }

    fun checkAllowed(feature: NetworkFeature): Boolean {
        if (!localOnlyFlag.get()) return true
        _snapshot.update { cur ->
            cur.copy(
                localOnlyEnabled = true,
                blockedRequestsCount = cur.blockedRequestsCount + 1,
                lastBlockedFeature = feature.displayName
            )
        }
        return false
    }

    fun recordBytesSent(feature: NetworkFeature, bytes: Long) {
        if (bytes <= 0L || localOnlyFlag.get()) return
        val today = NetworkGateSnapshot.currentDayKey()
        _snapshot.update { cur ->
            val baseMap = if (cur.dayKey == today) cur.bytesSentByFeature.toMutableMap() else mutableMapOf()
            baseMap[feature.key] = (baseMap[feature.key] ?: 0L) + bytes
            cur.copy(
                bytesSentByFeature = baseMap,
                dayKey = today
            )
        }
    }

    fun resetForTests() {
        localOnlyFlag.set(false)
        _snapshot.value = NetworkGateSnapshot()
    }

    companion object {
        val shared: NetworkGate by lazy { NetworkGate() }
    }
}
