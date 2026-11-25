package com.example.ai.v2

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.Interceptor
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean

enum class NetworkFeature(val key: String, val displayName: String) {
    WEB("web", "Web Research"),
    GITHUB("github", "GitHub API"),
    FIRESTORE("firestore", "Cloud Backup Sync"),
    MODEL_DOWNLOAD("model_download", "Model Packages"),
    GEMINI("gemini", "Gemini Cloud Reasoning"),
    TOR_ONION("tor_onion", "Shadow Tor")
}

data class NetworkGateSnapshot(
    val localOnlyEnabled: Boolean = false,
    val bytesSentByFeature: Map<String, Long> = emptyMap(),
    val blockedRequestsCount: Int = 0,
    val lastBlockedFeature: String? = null,
    val lastBlockedReason: String? = null,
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
 * Single privacy & bandwidth gate for all outbound network calls (Web, GitHub, Firestore, Models,
 * Gemini, Tor). When Local-Only mode is enabled, every outbound feature check is denied and daily
 * byte counters report zero transmitted bytes.
 *
 * Documented unavoidable OS/SDK exception: Firebase Auth ID token refresh when signed in and the
 * device has connectivity; shown explicitly in Diagnostics.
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
        val reason = "${feature.displayName} blocked: Local-Only Privacy Mode is active (0 bytes sent)."
        _snapshot.update { cur ->
            cur.copy(
                localOnlyEnabled = true,
                blockedRequestsCount = cur.blockedRequestsCount + 1,
                lastBlockedFeature = feature.displayName,
                lastBlockedReason = reason
            )
        }
        return false
    }

    fun requireAllowed(feature: NetworkFeature) {
        if (!checkAllowed(feature)) {
            throw LocalOnlyBlockedException(
                "${feature.displayName} blocked: Local-Only Privacy Mode is active (0 bytes sent)."
            )
        }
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

    fun okHttpInterceptor(
        feature: NetworkFeature,
        extraHeaders: Map<String, String> = emptyMap()
    ): Interceptor = Interceptor { chain ->
        requireAllowed(feature)
        val original = chain.request()
        val reqBuilder = original.newBuilder()
        extraHeaders.forEach { (name, value) ->
            if (original.header(name) == null) {
                reqBuilder.header(name, value)
            }
        }
        val req = reqBuilder.build()
        val headerBytes = req.headers.toString().length.toLong() + req.url.toString().length.toLong()
        val bodyBytes = runCatching {
            val body = req.body ?: return@runCatching 0L
            val len = body.contentLength()
            if (len >= 0L) len else {
                val buf = Buffer()
                body.writeTo(buf)
                buf.size
            }
        }.getOrDefault(0L)
        val sentTotal = (headerBytes + bodyBytes).coerceAtLeast(1L)
        recordBytesSent(feature, sentTotal)
        val response: Response = chain.proceed(req)
        response
    }

    fun resetForTests() {
        localOnlyFlag.set(false)
        _snapshot.value = NetworkGateSnapshot()
    }

    class LocalOnlyBlockedException(message: String) : IOException(message)

    companion object {
        const val AUTH_TOKEN_REFRESH_EXCEPTION_NOTE =
            "Firebase Auth ID-token refresh is managed by Google Play Services while signed in and online; every app pipeline (Gemini, Firestore, GitHub, Web, Tor, Models) is hard-blocked at 0 B."
        val shared: NetworkGate by lazy { NetworkGate() }
    }
}
