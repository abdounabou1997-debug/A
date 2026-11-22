package com.example.ai

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class NeuralAnomalyKind(val badge: String) {
    SYNAPTIC_FIRING_ERROR("SYNAPTIC ERR"),
    CRITICAL_LATENCY_SPIKE("LATENCY SPIKE")
}

enum class RemediationStatus(val label: String) {
    DETECTED("DETECTED"),
    AUTO_FIXED("AUTO-FIXED"),
    MANUAL_ACTION_NEEDED("NEEDS REVIEW")
}

data class NeuralToastAlert(
    val id: Long,
    val kind: NeuralAnomalyKind,
    val title: String,
    val message: String,
    val remediationAction: String,
    val remediationStatus: RemediationStatus,
    val latencyMs: Float? = null,
    val synapticEnergy: Float? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Central toast notification & self-healing alert bus for Sarah-Neural v1.
 * Emits structured alerts whenever the engine detects a synaptic firing anomaly (NaN/Inf, dead ReLU,
 * exploding energy) or a critical inference latency spike, along with the engine's auto-remediation result.
 */
class NeuralAlertNotifier(
    private val maxHistory: Int = 30
) {
    private val lock = Any()
    private var nextId = 1L

    private val _activeToast = MutableStateFlow<NeuralToastAlert?>(null)
    val activeToast: StateFlow<NeuralToastAlert?> = _activeToast.asStateFlow()

    private val _recentAlerts = MutableStateFlow<List<NeuralToastAlert>>(emptyList())
    val recentAlerts: StateFlow<List<NeuralToastAlert>> = _recentAlerts.asStateFlow()

    private val _events = MutableSharedFlow<NeuralToastAlert>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<NeuralToastAlert> = _events.asSharedFlow()

    fun emitAlert(
        kind: NeuralAnomalyKind,
        title: String,
        message: String,
        remediationAction: String,
        remediationStatus: RemediationStatus,
        latencyMs: Float? = null,
        synapticEnergy: Float? = null,
        timestampMs: Long = System.currentTimeMillis()
    ): NeuralToastAlert {
        val alert = synchronized(lock) {
            val created = NeuralToastAlert(
                id = nextId++,
                kind = kind,
                title = title,
                message = message,
                remediationAction = remediationAction,
                remediationStatus = remediationStatus,
                latencyMs = latencyMs,
                synapticEnergy = synapticEnergy,
                timestampMs = timestampMs
            )
            _activeToast.value = created
            _recentAlerts.value = (listOf(created) + _recentAlerts.value).take(maxHistory)
            created
        }
        _events.tryEmit(alert)
        return alert
    }

    fun dismissActiveToast() {
        synchronized(lock) {
            _activeToast.value = null
        }
    }

    fun clearHistory() {
        synchronized(lock) {
            _activeToast.value = null
            _recentAlerts.value = emptyList()
        }
    }

    companion object {
        val shared: NeuralAlertNotifier by lazy { NeuralAlertNotifier() }
    }
}
