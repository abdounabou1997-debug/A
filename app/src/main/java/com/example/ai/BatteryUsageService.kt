package com.example.ai

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

enum class NeuralWorkloadCategory(
    val label: String,
    val nominalMw: Float
) {
    INFERENCE("Neural Inference", 165f),
    TRAINING("SGD & Replay", 310f),
    HEBBIAN("Hebbian Plasticity", 190f),
    VISION("CameraX Vision", 360f),
    VOICE("Voice Pipeline", 210f),
    BACKGROUND("Background Ops", 120f)
}

enum class PowerOptimizationProfile(val label: String) {
    FULL_THROUGHPUT("Full Throughput"),
    BALANCED("Balanced Adaptive"),
    ECO_SAVER("Eco Battery Saver")
}

data class WorkloadPowerStats(
    val category: NeuralWorkloadCategory,
    val invocations: Long = 0L,
    val activeComputeMs: Long = 0L,
    val energyMwh: Double = 0.0,
    val estimatedMah: Double = 0.0,
    val avgPowerMw: Float = 0f,
    val sharePercent: Float = 0f
)

data class BatteryPowerSnapshot(
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val chargeSource: String = "BATTERY",
    val isPowerSaveMode: Boolean = false,
    val thermalStatusLabel: String = "NOMINAL",
    val temperatureCelsius: Float = 28.0f,
    val voltageMv: Int = 3900,
    val hardwareCurrentMa: Float = 0f,
    val hardwarePowerMw: Float = 0f,
    val hardwareEnergyCounterMwh: Double? = null,
    val sessionStartMs: Long = System.currentTimeMillis(),
    val baselineBatteryPercent: Int = 100,
    val batteryDeltaPercent: Int = 0,
    val estimatedNeuralPowerMw: Float = 0f,
    val peakNeuralPowerMw: Float = 0f,
    val sessionEnergyMwh: Double = 0.0,
    val sessionConsumedMah: Double = 0.0,
    val totalNeuralOps: Long = 0L,
    val totalActiveComputeMs: Long = 0L,
    val cpuTimeMs: Long = 0L,
    val efficiencyOpsPerMwh: Float = 0f,
    val recommendedProfile: PowerOptimizationProfile = PowerOptimizationProfile.BALANCED,
    val ecoModeForced: Boolean = false,
    val breakdown: List<WorkloadPowerStats> = emptyList(),
    val powerHistoryMw: List<Float> = listOf(0f, 0f),
    val lastSampledAtMs: Long = System.currentTimeMillis(),
    val statusSummary: String = "Standby — ready to meter Sarah-Neural v1 compute energy"
)

/**
 * Tracks Android battery hardware telemetry via [BatteryManager] & [PowerManager] alongside
 * fine-grained power and energy attribution (mW, mWh, mAh) for Sarah-Neural v1 engine workloads
 * (inference, SGD replay, Hebbian plasticity, CameraX vision, voice routing, and background ops).
 */
class BatteryUsageService(
    context: Context
) {
    private val appContext = context.applicationContext
    private val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val lock = Any()
    private val categoryAccumulators = LinkedHashMap<NeuralWorkloadCategory, MutableCategoryStats>()
    private val historyMw = ArrayDeque<Float>(MAX_HISTORY_POINTS)

    private var sessionStartMs: Long = System.currentTimeMillis()
    private var baselineBatteryPercent: Int? = null
    private var cpuBaselineMs: Long? = null
    private var latestNeuralPowerMw: Float = 0f
    private var peakNeuralPowerMw: Float = 0f
    private var ecoModeForced: Boolean = false
    private var monitorJob: Job? = null

    private val _state = MutableStateFlow(BatteryPowerSnapshot())
    val state: StateFlow<BatteryPowerSnapshot> = _state.asStateFlow()

    init {
        NeuralWorkloadCategory.entries.forEach { cat ->
            categoryAccumulators[cat] = MutableCategoryStats(cat)
        }
        historyMw.addLast(0f)
        sampleDeviceBattery()
    }

    fun startMonitoring(scope: CoroutineScope, intervalMs: Long = DEFAULT_POLL_INTERVAL_MS) {
        synchronized(lock) {
            if (monitorJob?.isActive == true) return
            monitorJob = scope.launch(Dispatchers.Default) {
                while (isActive) {
                    sampleDeviceBattery(decayIdle = true)
                    delay(intervalMs.coerceAtLeast(1000L))
                }
            }
        }
    }

    fun stopMonitoring() {
        synchronized(lock) {
            monitorJob?.cancel()
            monitorJob = null
        }
    }

    fun setEcoModeForced(enabled: Boolean): BatteryPowerSnapshot {
        synchronized(lock) {
            ecoModeForced = enabled
        }
        return sampleDeviceBattery()
    }

    fun toggleEcoMode(): BatteryPowerSnapshot {
        val next = synchronized(lock) {
            ecoModeForced = !ecoModeForced
            ecoModeForced
        }
        return sampleDeviceBattery().also {
            _state.value = it.copy(
                statusSummary = if (next) {
                    "Eco Battery Saver active — adaptive neural throttling enabled"
                } else {
                    it.statusSummary
                }
            )
        }
    }

    fun resetSession(): BatteryPowerSnapshot {
        synchronized(lock) {
            sessionStartMs = System.currentTimeMillis()
            baselineBatteryPercent = null
            cpuBaselineMs = readProcessCpuMs()
            latestNeuralPowerMw = 0f
            peakNeuralPowerMw = 0f
            categoryAccumulators.values.forEach { it.reset() }
            historyMw.clear()
            historyMw.addLast(0f)
        }
        return sampleDeviceBattery()
    }

    fun sampleDeviceBattery(decayIdle: Boolean = false): BatteryPowerSnapshot {
        val hw = readHardwareBatteryInfo()
        val snapshot = synchronized(lock) {
            if (baselineBatteryPercent == null) {
                baselineBatteryPercent = hw.percent
            }
            if (cpuBaselineMs == null) {
                cpuBaselineMs = hw.processCpuMs
            }
            if (decayIdle && latestNeuralPowerMw > 0.5f) {
                latestNeuralPowerMw *= 0.65f
                appendHistoryLocked(latestNeuralPowerMw)
            }
            buildSnapshotLocked(hw)
        }
        _state.value = snapshot
        return snapshot
    }

    fun recordNeuralWorkload(
        category: NeuralWorkloadCategory,
        durationMs: Long,
        operationsCount: Int = 1,
        intensity: Float = 1.0f
    ): BatteryPowerSnapshot {
        val hw = readHardwareBatteryInfo()
        val safeDurationMs = durationMs.coerceAtLeast(1L)
        val safeOps = operationsCount.coerceAtLeast(1)

        val snapshot = synchronized(lock) {
            if (baselineBatteryPercent == null) {
                baselineBatteryPercent = hw.percent
            }
            if (cpuBaselineMs == null) {
                cpuBaselineMs = hw.processCpuMs
            }

            val thermalFactor = when (hw.thermalStatusLabel) {
                "LIGHT" -> 1.04f
                "MODERATE" -> 1.09f
                "SEVERE" -> 1.15f
                "CRITICAL" -> 1.22f
                else -> 1.0f
            }
            val voltageScalar = (hw.voltageMv / 3850f).coerceIn(0.85f, 1.18f)
            val ecoScalar = if (ecoModeForced || hw.isPowerSaveMode) 0.84f else 1.0f
            val baseModelMw = category.nominalMw * intensity.coerceIn(0.4f, 2.5f) *
                voltageScalar * thermalFactor * ecoScalar

            val calibratedMw = if (!hw.isCharging && hw.hardwarePowerMw > 15f) {
                (0.82f * baseModelMw) + (0.18f * hw.hardwarePowerMw.coerceAtMost(950f))
            } else {
                baseModelMw
            }

            val deltaMwh = calibratedMw.toDouble() * (safeDurationMs.toDouble() / 3_600_000.0)
            val packVoltageV = (hw.voltageMv.coerceAtLeast(3000) / 1000.0)
            val deltaMah = deltaMwh / packVoltageV

            val stats = categoryAccumulators.getOrPut(category) { MutableCategoryStats(category) }
            stats.invocations += safeOps.toLong()
            stats.activeComputeMs += safeDurationMs
            stats.energyMwh += deltaMwh
            stats.estimatedMah += deltaMah
            stats.powerWeightedSum += calibratedMw * safeDurationMs.toFloat()

            latestNeuralPowerMw = calibratedMw
            if (calibratedMw > peakNeuralPowerMw) {
                peakNeuralPowerMw = calibratedMw
            }
            appendHistoryLocked(calibratedMw)
            buildSnapshotLocked(hw)
        }

        _state.value = snapshot
        return snapshot
    }

    private fun appendHistoryLocked(mw: Float) {
        if (historyMw.size >= MAX_HISTORY_POINTS) {
            historyMw.removeFirst()
        }
        historyMw.addLast(mw.coerceAtLeast(0f))
    }

    private fun buildSnapshotLocked(hw: HardwareBatterySample): BatteryPowerSnapshot {
        val totalMwh = categoryAccumulators.values.sumOf { it.energyMwh }
        val totalMah = categoryAccumulators.values.sumOf { it.estimatedMah }
        val totalOps = categoryAccumulators.values.sumOf { it.invocations }
        val totalMs = categoryAccumulators.values.sumOf { it.activeComputeMs }

        val breakdown = categoryAccumulators.values
            .map { acc ->
                val share = if (totalMwh > 1e-12) ((acc.energyMwh / totalMwh) * 100.0).toFloat() else 0f
                val avgMw = if (acc.activeComputeMs > 0L) acc.powerWeightedSum / acc.activeComputeMs else 0f
                WorkloadPowerStats(
                    category = acc.category,
                    invocations = acc.invocations,
                    activeComputeMs = acc.activeComputeMs,
                    energyMwh = acc.energyMwh,
                    estimatedMah = acc.estimatedMah,
                    avgPowerMw = avgMw,
                    sharePercent = share
                )
            }
            .sortedByDescending { it.energyMwh }

        val basePct = baselineBatteryPercent ?: hw.percent
        val deltaPct = if (!hw.isCharging) (basePct - hw.percent).coerceAtLeast(0) else 0
        val efficiency = if (totalMwh > 1e-7) (totalOps / totalMwh).toFloat() else 0f
        val profile = when {
            ecoModeForced || hw.isPowerSaveMode -> PowerOptimizationProfile.ECO_SAVER
            !hw.isCharging && hw.percent <= 20 -> PowerOptimizationProfile.ECO_SAVER
            hw.isCharging -> PowerOptimizationProfile.FULL_THROUGHPUT
            else -> PowerOptimizationProfile.BALANCED
        }
        val cpuDeltaMs = ((hw.processCpuMs - (cpuBaselineMs ?: hw.processCpuMs))).coerceAtLeast(0L)

        val summary = buildString {
            append("${hw.percent}% (${hw.chargeSource})")
            if (hw.isCharging) append(" • Charging")
            if (profile == PowerOptimizationProfile.ECO_SAVER) append(" • Eco Throttle")
            if (totalOps > 0L) {
                append(" • ${formatEnergy(totalMwh)} across $totalOps ops")
            }
        }

        return BatteryPowerSnapshot(
            batteryPercent = hw.percent,
            isCharging = hw.isCharging,
            chargeSource = hw.chargeSource,
            isPowerSaveMode = hw.isPowerSaveMode,
            thermalStatusLabel = hw.thermalStatusLabel,
            temperatureCelsius = hw.temperatureC,
            voltageMv = hw.voltageMv,
            hardwareCurrentMa = hw.hardwareCurrentMa,
            hardwarePowerMw = hw.hardwarePowerMw,
            hardwareEnergyCounterMwh = hw.hardwareEnergyMwh,
            sessionStartMs = sessionStartMs,
            baselineBatteryPercent = basePct,
            batteryDeltaPercent = deltaPct,
            estimatedNeuralPowerMw = latestNeuralPowerMw,
            peakNeuralPowerMw = peakNeuralPowerMw,
            sessionEnergyMwh = totalMwh,
            sessionConsumedMah = totalMah,
            totalNeuralOps = totalOps,
            totalActiveComputeMs = totalMs,
            cpuTimeMs = cpuDeltaMs,
            efficiencyOpsPerMwh = efficiency,
            recommendedProfile = profile,
            ecoModeForced = ecoModeForced,
            breakdown = breakdown,
            powerHistoryMw = if (historyMw.size >= 2) historyMw.toList() else listOf(0f, latestNeuralPowerMw),
            lastSampledAtMs = System.currentTimeMillis(),
            statusSummary = summary
        )
    }

    private fun readHardwareBatteryInfo(): HardwareBatterySample {
        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val intentPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null
        val propPct = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrNull()?.takeIf { it in 0..100 }
        val percent = intentPct ?: propPct ?: 100

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged > 0

        val chargeSource = when {
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "AC"
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> "USB"
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "WIRELESS"
            isCharging -> "CHARGER"
            else -> "BATTERY"
        }

        val rawVoltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val voltageMv = when {
            rawVoltage in 1..20 -> rawVoltage * 1000
            rawVoltage in 2000..15000 -> rawVoltage
            else -> 3900
        }

        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val tempC = if (rawTemp > 0) rawTemp / 10f else 28.0f

        val rawCurrentMicroA = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        }.getOrNull() ?: Int.MIN_VALUE
        val currentMa = if (rawCurrentMicroA != Int.MIN_VALUE && rawCurrentMicroA != 0) {
            abs(rawCurrentMicroA) / 1000f
        } else {
            0f
        }
        val hwPowerMw = if (currentMa > 0f) (voltageMv / 1000f) * currentMa else 0f

        val rawEnergyNwh = runCatching {
            batteryManager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)
        }.getOrNull() ?: Long.MIN_VALUE
        val hwEnergyMwh = if (rawEnergyNwh > 0L && rawEnergyNwh != Long.MIN_VALUE) {
            rawEnergyNwh / 1_000_000.0
        } else {
            null
        }

        val powerSave = runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false)
        val thermalLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (runCatching { powerManager?.currentThermalStatus }.getOrNull()) {
                PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
                PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
                PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "CRITICAL"
                else -> "NOMINAL"
            }
        } else {
            "NOMINAL"
        }

        return HardwareBatterySample(
            percent = percent,
            isCharging = isCharging,
            chargeSource = chargeSource,
            voltageMv = voltageMv,
            temperatureC = tempC,
            hardwareCurrentMa = currentMa,
            hardwarePowerMw = hwPowerMw,
            hardwareEnergyMwh = hwEnergyMwh,
            isPowerSaveMode = powerSave,
            thermalStatusLabel = thermalLabel,
            processCpuMs = readProcessCpuMs()
        )
    }

    private fun readProcessCpuMs(): Long {
        return runCatching { Process.getElapsedCpuTime() }.getOrDefault(0L)
    }

    private data class MutableCategoryStats(
        val category: NeuralWorkloadCategory,
        var invocations: Long = 0L,
        var activeComputeMs: Long = 0L,
        var energyMwh: Double = 0.0,
        var estimatedMah: Double = 0.0,
        var powerWeightedSum: Float = 0f
    ) {
        fun reset() {
            invocations = 0L
            activeComputeMs = 0L
            energyMwh = 0.0
            estimatedMah = 0.0
            powerWeightedSum = 0f
        }
    }

    private data class HardwareBatterySample(
        val percent: Int,
        val isCharging: Boolean,
        val chargeSource: String,
        val voltageMv: Int,
        val temperatureC: Float,
        val hardwareCurrentMa: Float,
        val hardwarePowerMw: Float,
        val hardwareEnergyMwh: Double?,
        val isPowerSaveMode: Boolean,
        val thermalStatusLabel: String,
        val processCpuMs: Long
    )

    companion object {
        private const val DEFAULT_POLL_INTERVAL_MS = 3500L
        private const val MAX_HISTORY_POINTS = 18
        private val activeRef = AtomicReference<BatteryUsageService?>(null)

        fun setActiveInstance(service: BatteryUsageService?) {
            activeRef.set(service)
        }

        fun activeOrNull(): BatteryUsageService? = activeRef.get()

        fun formatEnergy(energyMwh: Double): String {
            return when {
                energyMwh < 0.001 -> "${"%.2f".format(Locale.US, energyMwh * 1000.0)} µWh"
                energyMwh < 1.0 -> "${"%.3f".format(Locale.US, energyMwh)} mWh"
                else -> "${"%.2f".format(Locale.US, energyMwh)} mWh"
            }
        }

        fun formatCharge(mah: Double): String {
            return when {
                mah < 0.001 -> "${"%.2f".format(Locale.US, mah * 1000.0)} µAh"
                mah < 1.0 -> "${"%.3f".format(Locale.US, mah)} mAh"
                else -> "${"%.2f".format(Locale.US, mah)} mAh"
            }
        }
    }
}
