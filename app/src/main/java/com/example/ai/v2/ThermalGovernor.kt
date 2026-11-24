package com.example.ai.v2

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

enum class InferenceLane(val badge: String, val label: String) {
    LANE_0_REFLEX("L0 REFLEX", "Reflex Router (<300ms)"),
    LANE_1_FAST("L1 FAST", "Fast Brain (Qwen3-0.6B Spec)"),
    LANE_2_DEEP("L2 DEEP", "Deep Brain (Qwen3-1.7B Spec)")
}

enum class ThermalSeverity(val label: String) {
    NOMINAL("Nominal"),
    FAIR("Warm"),
    MODERATE("Throttling Soon"),
    SEVERE("Thermal Throttle"),
    CRITICAL("Critical Heat")
}

data class HardwareCapabilities(
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val primaryAbi: String = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
    val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
    val hasArmDotProd: Boolean = false,
    val totalRamMb: Long = 0L,
    val availRamMb: Long = 0L,
    val isLowRamDevice: Boolean = false
) {
    val isaVariant: String
        get() = when {
            primaryAbi.contains("arm64") && hasArmDotProd -> "armv8.2-a+dotprod (asimddp)"
            primaryAbi.contains("arm64") -> "armv8-a NEON baseline"
            else -> primaryAbi
        }
}

data class ThermalGovernanceState(
    val severity: ThermalSeverity = ThermalSeverity.NOMINAL,
    val powerManagerStatus: Int = 0,
    val batteryPercent: Int = 100,
    val batteryTempC: Float = 30.0f,
    val isCharging: Boolean = false,
    val isPowerSaveMode: Boolean = false,
    val maxInferenceThreads: Int = 4,
    val recommendedMaxLane: InferenceLane = InferenceLane.LANE_2_DEEP,
    val targetRenderFps: Int = 60,
    val allowBackgroundSleepCycle: Boolean = false,
    val hardware: HardwareCapabilities = HardwareCapabilities(),
    val lastSampledAtMs: Long = System.currentTimeMillis()
) {
    val shouldCapAnimations: Boolean
        get() = targetRenderFps <= 30 || severity >= ThermalSeverity.MODERATE || isPowerSaveMode

    fun compactSummary(): String = String.format(
        Locale.US,
        "%s • %.1f°C • %dT • %dMB free",
        severity.label,
        batteryTempC,
        maxInferenceThreads,
        hardware.availRamMb
    )
}

/**
 * Monitors Android PowerManager thermal state, battery telemetry, MemoryInfo, and CPU ISA flags
 * (such as `asimddp` ARM dotprod) to keep inference and UI rendering within budget-phone thermal
 * and memory ceilings.
 */
class ThermalGovernor(private val context: Context) {

    private val appContext = context.applicationContext
    private val cachedCapabilities: HardwareCapabilities by lazy { probeHardware() }

    private val _state = MutableStateFlow(ThermalGovernanceState())
    val state: StateFlow<ThermalGovernanceState> = _state.asStateFlow()

    init {
        sampleNow()
    }

    fun sampleNow(): ThermalGovernanceState {
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)
        val availRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)

        val hw = cachedCapabilities.copy(
            totalRamMb = totalRamMb,
            availRamMb = availRamMb,
            isLowRamDevice = activityManager?.isLowRamDevice == true || memInfo.lowMemory
        )

        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100

        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
        val batteryTempC = (rawTemp / 10f).coerceIn(10f, 85f)

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val isPowerSave = powerManager?.isPowerSaveMode == true
        val pmThermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
        } else {
            0
        }

        val severity = resolveSeverity(pmThermal, batteryTempC)

        val coreCount = hw.cpuCores
        val maxThreads = when {
            severity >= ThermalSeverity.CRITICAL -> 2
            severity == ThermalSeverity.SEVERE || isPowerSave -> 2
            severity == ThermalSeverity.MODERATE -> 3.coerceAtMost(coreCount)
            coreCount >= 8 -> 4 // Optimal big+little balance on Helio G81 (2x A75 + 6x A55)
            else -> coreCount.coerceIn(2, 4)
        }

        val maxLane = when {
            severity >= ThermalSeverity.SEVERE -> InferenceLane.LANE_0_REFLEX
            severity == ThermalSeverity.MODERATE || isPowerSave || hw.isLowRamDevice -> InferenceLane.LANE_1_FAST
            availRamMb in 1L..950L -> InferenceLane.LANE_1_FAST
            else -> InferenceLane.LANE_2_DEEP
        }

        val targetFps = if (severity >= ThermalSeverity.MODERATE || isPowerSave) 30 else 60
        val allowSleep = isCharging && batteryPct >= 30 && !isPowerSave && severity <= ThermalSeverity.FAIR

        val snapshot = ThermalGovernanceState(
            severity = severity,
            powerManagerStatus = pmThermal,
            batteryPercent = batteryPct,
            batteryTempC = batteryTempC,
            isCharging = isCharging,
            isPowerSaveMode = isPowerSave,
            maxInferenceThreads = maxThreads,
            recommendedMaxLane = maxLane,
            targetRenderFps = targetFps,
            allowBackgroundSleepCycle = allowSleep,
            hardware = hw,
            lastSampledAtMs = System.currentTimeMillis()
        )
        _state.value = snapshot
        return snapshot
    }

    private fun resolveSeverity(pmThermal: Int, batteryTempC: Float): ThermalSeverity {
        val osSeverity = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when {
                pmThermal >= PowerManager.THERMAL_STATUS_CRITICAL -> ThermalSeverity.CRITICAL
                pmThermal == PowerManager.THERMAL_STATUS_SEVERE -> ThermalSeverity.SEVERE
                pmThermal == PowerManager.THERMAL_STATUS_MODERATE -> ThermalSeverity.MODERATE
                pmThermal == PowerManager.THERMAL_STATUS_LIGHT -> ThermalSeverity.FAIR
                else -> ThermalSeverity.NOMINAL
            }
        } else {
            ThermalSeverity.NOMINAL
        }

        val tempSeverity = when {
            batteryTempC >= 46f -> ThermalSeverity.CRITICAL
            batteryTempC >= 42.5f -> ThermalSeverity.SEVERE
            batteryTempC >= 39.5f -> ThermalSeverity.MODERATE
            batteryTempC >= 36.5f -> ThermalSeverity.FAIR
            else -> ThermalSeverity.NOMINAL
        }

        return if (osSeverity.ordinal >= tempSeverity.ordinal) osSeverity else tempSeverity
    }

    private fun probeHardware(): HardwareCapabilities {
        val cpuInfo = runCatching {
            val file = File("/proc/cpuinfo")
            if (file.exists() && file.canRead()) file.readText() else ""
        }.getOrDefault("")

        val hasDotProd = cpuInfo.contains("asimddp", ignoreCase = true) ||
            cpuInfo.contains("dotprod", ignoreCase = true)

        return HardwareCapabilities(
            hasArmDotProd = hasDotProd
        )
    }
}
