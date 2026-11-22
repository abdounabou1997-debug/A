package com.example.ai

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

enum class SynapticEventType(
    val badge: String,
    val filterGroup: String
) {
    FORWARD_PASS("FORWARD", "FORWARD"),
    LTP_REINFORCE("LTP+", "PLASTICITY"),
    LTD_DEPRESSION("LTD-", "PLASTICITY"),
    HEBBIAN_OJA("OJA/BCM", "HEBBIAN"),
    REPLAY_EPOCH("REPLAY", "REPLAY"),
    PRUNING("PRUNE", "PRUNE"),
    SYSTEM("ENGINE", "SYSTEM")
}

data class SynapticFiringEvent(
    val id: String = UUID.randomUUID().toString(),
    val sequenceNumber: Long,
    val timestampMs: Long = System.currentTimeMillis(),
    val type: SynapticEventType,
    val expertLabel: String,
    val conceptLabel: String,
    val activeNeurons: Int,
    val totalNeurons: Int,
    val confidence: Float,
    val synapticEnergy: Float,
    val deltaMetric: Float = 0f,
    val latencyMs: Long = 1L,
    val detail: String = ""
)

/**
 * Real-time ring-buffered telemetry stream of synaptic firing, Hebbian plasticity,
 * replay, and pruning events emitted by Sarah-Neural v1.
 */
class NeuralLogStream(private val maxEntries: Int = 180) {

    private val sequence = AtomicLong(0L)
    private val lock = Any()

    private val _events = MutableStateFlow<List<SynapticFiringEvent>>(emptyList())
    val events: StateFlow<List<SynapticFiringEvent>> = _events.asStateFlow()

    private val _stream = MutableSharedFlow<SynapticFiringEvent>(
        replay = 0,
        extraBufferCapacity = 64
    )
    val stream: SharedFlow<SynapticFiringEvent> = _stream.asSharedFlow()

    fun emit(
        type: SynapticEventType,
        expertLabel: String,
        conceptLabel: String,
        activeNeurons: Int,
        totalNeurons: Int,
        confidence: Float,
        synapticEnergy: Float,
        deltaMetric: Float = 0f,
        latencyMs: Long = 1L,
        detail: String = ""
    ): SynapticFiringEvent {
        val event = SynapticFiringEvent(
            sequenceNumber = sequence.incrementAndGet(),
            timestampMs = System.currentTimeMillis(),
            type = type,
            expertLabel = expertLabel,
            conceptLabel = conceptLabel.take(48).ifBlank { expertLabel },
            activeNeurons = activeNeurons.coerceAtLeast(0),
            totalNeurons = totalNeurons.coerceAtLeast(1),
            confidence = confidence.coerceIn(0f, 1f),
            synapticEnergy = synapticEnergy.coerceAtLeast(0f),
            deltaMetric = deltaMetric,
            latencyMs = latencyMs.coerceAtLeast(1L),
            detail = detail
        )
        synchronized(lock) {
            val updated = (listOf(event) + _events.value).take(maxEntries)
            _events.value = updated
        }
        _stream.tryEmit(event)
        return event
    }

    fun clear() {
        synchronized(lock) {
            _events.value = emptyList()
        }
    }

    companion object {
        val shared: NeuralLogStream by lazy { NeuralLogStream() }
    }
}
