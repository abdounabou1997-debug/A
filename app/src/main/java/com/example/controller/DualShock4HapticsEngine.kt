package com.example.controller

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.os.CombinedVibration
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class ControllerHapticEvent {
    CURSOR_CLICK,
    BACK_NAVIGATION,
    SCROLL_TICK,
    SARAH_VOICE_READY,
    PROFILE_SWITCH,
    LOW_BATTERY_ALERT
}

/**
 * Tactile feedback engine supporting customizable [HapticProfilePreset] curves on both the
 * Android host vibrator and connected DualShock 4 [InputDevice] rumble motors (Android 12+).
 */
class DualShock4HapticsEngine(context: Context) {

    private val appContext = context.applicationContext

    @Suppress("DEPRECATION")
    private val systemVibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun trigger(
        preset: HapticProfilePreset,
        event: ControllerHapticEvent,
        targetDeviceId: Int? = null
    ) {
        if (preset == HapticProfilePreset.OFF) return

        val (timings, amplitudes) = patternFor(preset, event)
        if (timings.isEmpty()) return

        // 1. Trigger controller motor rumble when supported on API 31+
        var controllerRumbled = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && targetDeviceId != null && targetDeviceId > 0) {
            runCatching {
                val im = appContext.getSystemService(Context.INPUT_SERVICE) as? InputManager
                val dev = im?.getInputDevice(targetDeviceId)
                val vm = dev?.vibratorManager
                if (vm != null && vm.vibratorIds.isNotEmpty()) {
                    val effect = createEffect(timings, amplitudes)
                    vm.vibrate(CombinedVibration.createParallel(effect))
                    controllerRumbled = true
                }
            }
        }

        // 2. Fallback / companion subtle phone tactile confirmation
        if (!controllerRumbled || event == ControllerHapticEvent.LOW_BATTERY_ALERT || event == ControllerHapticEvent.SARAH_VOICE_READY) {
            val vib = systemVibrator ?: return
            if (!vib.hasVibrator()) return
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(createEffect(timings, amplitudes))
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(timings, -1)
                }
            }
        }
    }

    private fun createEffect(timings: LongArray, amplitudes: IntArray): VibrationEffect {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        } else {
            @Suppress("DEPRECATION")
            VibrationEffect.createOneShot(timings.sum().coerceAtLeast(12L), VibrationEffect.DEFAULT_AMPLITUDE)
        }
    }

    companion object {
        internal fun patternFor(
            preset: HapticProfilePreset,
            event: ControllerHapticEvent
        ): Pair<LongArray, IntArray> {
            val amp = preset.baseAmplitude.coerceIn(1, 255)
            return when (event) {
                ControllerHapticEvent.CURSOR_CLICK -> when (preset) {
                    HapticProfilePreset.OFF -> longArrayOf() to intArrayOf()
                    HapticProfilePreset.PRECISION_MICRO -> longArrayOf(0L, 14L) to intArrayOf(0, amp)
                    HapticProfilePreset.DUALSENSE_TACTILE -> longArrayOf(0L, 12L, 14L, 18L) to intArrayOf(0, amp, 0, (amp * 0.72f).toInt())
                    HapticProfilePreset.RACING_PULSE -> longArrayOf(0L, 26L) to intArrayOf(0, amp)
                    HapticProfilePreset.SILENT_ECO -> longArrayOf(0L, 8L) to intArrayOf(0, amp)
                }

                ControllerHapticEvent.BACK_NAVIGATION ->
                    longArrayOf(0L, 10L, 18L, 12L) to intArrayOf(0, (amp * 0.65f).toInt(), 0, (amp * 0.45f).toInt())

                ControllerHapticEvent.SCROLL_TICK ->
                    longArrayOf(0L, 6L) to intArrayOf(0, (amp * 0.45f).toInt().coerceAtLeast(20))

                ControllerHapticEvent.SARAH_VOICE_READY ->
                    longArrayOf(0L, 16L, 24L, 22L) to intArrayOf(0, (amp * 0.8f).toInt(), 0, amp)

                ControllerHapticEvent.PROFILE_SWITCH ->
                    longArrayOf(0L, 14L, 18L, 14L, 18L, 24L) to intArrayOf(0, 90, 0, 140, 0, amp)

                ControllerHapticEvent.LOW_BATTERY_ALERT ->
                    longArrayOf(0L, 40L, 50L, 40L, 50L, 70L) to intArrayOf(0, 180, 0, 180, 0, 230)
            }
        }
    }
}
