package com.example.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.Interceptor
import okhttp3.Response
import okio.Buffer
import java.io.IOException

enum class NetworkFeature(val label: String) {
    GITHUB("GitHub"),
    WEB_RESEARCH("Web Research"),
    FIRESTORE_SYNC("Cloud Sync"),
    TOR_ONION("Shadow Tor")
}

data class NetworkGateSnapshot(
    val localOnlyMode: Boolean = false,
    val bytesSentByFeature: Map<NetworkFeature, Long> = emptyMap(),
    val bytesReceivedByFeature: Map<NetworkFeature, Long> = emptyMap(),
    val blockedRequestsCount: Long = 0L,
    val lastBlockedFeature: NetworkFeature? = null,
    val lastBlockedReason: String? = null
) {
    val totalBytesSentToday: Long
        get() = bytesSentByFeature.values.sum()

    val totalBytesReceivedToday: Long
        get() = bytesReceivedByFeature.values.sum()

    fun formatCompactSummary(): String = if (localOnlyMode) {
        "Local-Only LOCKED • Sent 0 B • Blocked $blockedRequestsCount"
    } else {
        "Online • Sent ${formatBytes(totalBytesSentToday)} • Recv ${formatBytes(totalBytesReceivedToday)}"
    }

    companion object {
        fun formatBytes(bytes: Long): String = when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
            else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        }
    }
}

/**
 * Single zero-trust network gate shared across every outbound client in Sarah AI.
 *
 * When Local-Only Privacy Mode is active:
 * - All outbound network requests across GitHub, Web Research, Cloud Sync, and Tor are blocked.
 * - Tracks per-feature outbound & inbound bytes so "bytes sent today" stays strictly 0 B offline.
 */
class NetworkGate(initialLocalOnly: Boolean = false) {

    private val _state = MutableStateFlow(NetworkGateSnapshot(localOnlyMode = initialLocalOnly))
    val state: StateFlow<NetworkGateSnapshot> = _state.asStateFlow()

    @Volatile
    private var localOnly: Boolean = initialLocalOnly

    fun setLocalOnlyMode(enabled: Boolean) {
        localOnly = enabled
        _state.update { cur ->
            cur.copy(localOnlyMode = enabled)
        }
    }

    fun isLocalOnly(): Boolean = localOnly

    fun resetDailyCounters() {
        _state.update { cur ->
            cur.copy(
                bytesSentByFeature = emptyMap(),
                bytesReceivedByFeature = emptyMap(),
                blockedRequestsCount = 0L,
                lastBlockedFeature = null,
                lastBlockedReason = null
            )
        }
    }

    fun requireAllowed(feature: NetworkFeature) {
        if (localOnly) {
            val reason = "NetworkGate blocked ${feature.label}: Local-Only Privacy Mode is active."
            _state.update { cur ->
                cur.copy(
                    blockedRequestsCount = cur.blockedRequestsCount + 1L,
                    lastBlockedFeature = feature,
                    lastBlockedReason = reason
                )
            }
            throw LocalOnlyBlockedException(reason)
        }
    }

    fun recordTraffic(feature: NetworkFeature, bytesSent: Long, bytesReceived: Long) {
        if (bytesSent <= 0L && bytesReceived <= 0L) return
        _state.update { cur ->
            val nextSent = cur.bytesSentByFeature.toMutableMap().apply {
                if (bytesSent > 0L) put(feature, (get(feature) ?: 0L) + bytesSent)
            }
            val nextRecv = cur.bytesReceivedByFeature.toMutableMap().apply {
                if (bytesReceived > 0L) put(feature, (get(feature) ?: 0L) + bytesReceived)
            }
            cur.copy(
                bytesSentByFeature = nextSent,
                bytesReceivedByFeature = nextRecv
            )
        }
    }

    fun okHttpInterceptor(feature: NetworkFeature): Interceptor = Interceptor { chain ->
        requireAllowed(feature)
        val req = chain.request()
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

        val response: Response = chain.proceed(req)
        val recvBytes = response.body?.contentLength()?.takeIf { it > 0L }
            ?: response.headers.toString().length.toLong()
        recordTraffic(feature, bytesSent = sentTotal, bytesReceived = recvBytes.coerceAtLeast(0L))
        response
    }

    class LocalOnlyBlockedException(message: String) : IOException(message)

    companion object {
        val shared: NetworkGate by lazy { NetworkGate() }
    }
}
