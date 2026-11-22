package com.example.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ceil

enum class LatencyHealthStatus(val label: String) {
    IDLE("IDLE"),
    OPTIMAL("OPTIMAL"),
    ELEVATED("ELEVATED"),
    HIGH("HIGH")
}

data class InferenceLatencySample(
    val sequenceNumber: Long,
    val latencyMs: Float,
    val expertLabel: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class InferenceLatencySnapshot(
    val samples: List<InferenceLatencySample> = emptyList(),
    val latestMs: Float = 0f,
    val averageMs: Float = 0f,
    val p50Ms: Float = 0f,
    val p95Ms: Float = 0f,
    val minMs: Float = 0f,
    val maxMs: Float = 0f,
    val trendDeltaMs: Float = 0f,
    val totalInferences: Long = 0L,
    val slaTargetMs: Float = 25f,
    val healthStatus: LatencyHealthStatus = LatencyHealthStatus.IDLE
)

/**
 * Thread-safe rolling telemetry monitor that records Sarah-Neural v1 inference durations in milliseconds
 * and computes live percentile, average, peak, and trend metrics for the Admin Ops line chart.
 */
class InferenceLatencyMonitor(
    private val maxSamples: Int = 60,
    private val slaTargetMs: Float = 25f
) {
    private val lock = Any()
    private val buffer = ArrayDeque<InferenceLatencySample>(maxSamples)
    private var nextSequence = 1L
    private var totalCount = 0L

    private val _snapshot = MutableStateFlow(InferenceLatencySnapshot(slaTargetMs = slaTargetMs))
    val snapshot: StateFlow<InferenceLatencySnapshot> = _snapshot.asStateFlow()

    fun record(
        latencyMs: Float,
        expertLabel: String,
        timestampMs: Long = System.currentTimeMillis()
    ): InferenceLatencySnapshot {
        val clampedMs = latencyMs.coerceAtLeast(0.1f)
        return synchronized(lock) {
            val sample = InferenceLatencySample(
                sequenceNumber = nextSequence++,
                latencyMs = clampedMs,
                expertLabel = expertLabel,
                timestampMs = timestampMs
            )
            if (buffer.size >= maxSamples) {
                buffer.removeFirst()
            }
            buffer.addLast(sample)
            totalCount++
            val updated = computeSnapshotLocked()
            _snapshot.value = updated
            updated
        }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            totalCount = 0L
            nextSequence = 1L
            _snapshot.value = InferenceLatencySnapshot(slaTargetMs = slaTargetMs)
        }
    }

    private fun computeSnapshotLocked(): InferenceLatencySnapshot {
        if (buffer.isEmpty()) {
            return InferenceLatencySnapshot(slaTargetMs = slaTargetMs)
        }
        val list = buffer.toList()
        val values = list.map { it.latencyMs }
        val sorted = values.sorted()
        val latest = list.last().latencyMs
        val avg = values.average().toFloat()
        val p50 = percentile(sorted, 0.50)
        val p95 = percentile(sorted, 0.95)
        val minVal = sorted.first()
        val maxVal = sorted.last()

        val trendDelta = if (values.size >= 4) {
            val split = values.size / 2
            val olderAvg = values.subList(0, split).average().toFloat()
            val recentAvg = values.subList(split, values.size).average().toFloat()
            recentAvg - olderAvg
        } else if (values.size >= 2) {
            values.last() - values.first()
        } else {
            0f
        }

        val health = when {
            p95 <= slaTargetMs && latest <= slaTargetMs * 1.2f -> LatencyHealthStatus.OPTIMAL
            p95 <= slaTargetMs * 2.4f -> LatencyHealthStatus.ELEVATED
            else -> LatencyHealthStatus.HIGH
        }

        return InferenceLatencySnapshot(
            samples = list,
            latestMs = latest,
            averageMs = avg,
            p50Ms = p50,
            p95Ms = p95,
            minMs = minVal,
            maxMs = maxVal,
            trendDeltaMs = trendDelta,
            totalInferences = totalCount,
            slaTargetMs = slaTargetMs,
            healthStatus = health
        )
    }

    private fun percentile(sorted: List<Float>, fraction: Double): Float {
        if (sorted.isEmpty()) return 0f
        val idx = (ceil(fraction * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    companion object {
        val shared: InferenceLatencyMonitor by lazy { InferenceLatencyMonitor() }
    }
}
