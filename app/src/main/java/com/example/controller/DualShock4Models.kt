package com.example.controller

import android.view.KeyEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

enum class DualShock4Button(
    val shortLabel: String,
    val displayName: String,
    val keyCodes: Set<Int>
) {
    CROSS("✕", "Cross (X)", setOf(KeyEvent.KEYCODE_BUTTON_A)),
    CIRCLE("○", "Circle (O)", setOf(KeyEvent.KEYCODE_BUTTON_B)),
    SQUARE("□", "Square", setOf(KeyEvent.KEYCODE_BUTTON_X)),
    TRIANGLE("△", "Triangle", setOf(KeyEvent.KEYCODE_BUTTON_Y)),
    L1("L1", "L1 Bumper", setOf(KeyEvent.KEYCODE_BUTTON_L1)),
    R1("R1", "R1 Bumper", setOf(KeyEvent.KEYCODE_BUTTON_R1)),
    L2("L2", "L2 Trigger", setOf(KeyEvent.KEYCODE_BUTTON_L2)),
    R2("R2", "R2 Trigger", setOf(KeyEvent.KEYCODE_BUTTON_R2)),
    SHARE("SHARE", "Share", setOf(KeyEvent.KEYCODE_BUTTON_SELECT)),
    OPTIONS("OPT", "Options", setOf(KeyEvent.KEYCODE_BUTTON_START)),
    PS("PS", "PS Home / Voice", setOf(KeyEvent.KEYCODE_BUTTON_MODE)),
    L3("L3", "Left Stick Click", setOf(KeyEvent.KEYCODE_BUTTON_THUMBL)),
    R3("R3", "Right Stick Click", setOf(KeyEvent.KEYCODE_BUTTON_THUMBR)),
    TOUCHPAD_CLICK("PAD", "Touchpad Click", setOf(KeyEvent.KEYCODE_BUTTON_1, KeyEvent.KEYCODE_BUTTON_C)),
    DPAD_UP("↑", "D-Pad Up", setOf(KeyEvent.KEYCODE_DPAD_UP)),
    DPAD_DOWN("↓", "D-Pad Down", setOf(KeyEvent.KEYCODE_DPAD_DOWN)),
    DPAD_LEFT("←", "D-Pad Left", setOf(KeyEvent.KEYCODE_DPAD_LEFT)),
    DPAD_RIGHT("→", "D-Pad Right", setOf(KeyEvent.KEYCODE_DPAD_RIGHT));

    companion object {
        fun fromKeyCode(keyCode: Int): DualShock4Button? {
            return entries.firstOrNull { keyCode in it.keyCodes }
        }
    }
}

enum class ControllerMappedAction(
    val shortLabel: String,
    val displayName: String,
    val category: String
) {
    MOUSE_LEFT_CLICK("Tap", "Cursor Left Click", "Cursor"),
    MOUSE_RIGHT_BACK("Right/Back", "Secondary / Back", "Cursor"),
    SCROLL_UP("Scroll ↑", "Scroll Up", "Gesture"),
    SCROLL_DOWN("Scroll ↓", "Scroll Down", "Gesture"),
    SWIPE_LEFT("Swipe ←", "Swipe Left / Prev", "Gesture"),
    SWIPE_RIGHT("Swipe →", "Swipe Right / Next", "Gesture"),
    HOME("Home", "System Home", "System"),
    RECENTS("Recents", "Recent Apps", "System"),
    BACK("Back", "Navigate Back", "System"),
    SARAH_VOICE_TALK("Sarah Mic", "Speak to Sarah AI", "Sarah AI"),
    TOGGLE_CURSOR("Cursor On/Off", "Toggle Mouse Cursor", "Driver"),
    TOGGLE_OVERLAY("HUD Overlay", "Toggle Mapping HUD", "Driver"),
    MEDIA_PLAY_PAUSE("Play/Pause", "Media Play / Pause", "Media"),
    DPAD_SELECT("Confirm", "Direct Select", "Navigation")
}

enum class ControllerProfileCategory(val label: String) {
    SYSTEM_NAVIGATION("Navigation"),
    GAMING_PRECISION("Gaming"),
    PRODUCTIVITY("Productivity")
}

enum class HapticProfilePreset(
    val label: String,
    val description: String,
    val baseAmplitude: Int
) {
    OFF("Silent", "No tactile vibration (max battery)", 0),
    PRECISION_MICRO("Micro-Click", "Crisp 14ms cursor tap impulse", 110),
    DUALSENSE_TACTILE("Tactile Wave", "Adaptive dual-pulse trigger feedback", 185),
    RACING_PULSE("Sport Pulse", "Sharp high-torque rumble response", 230),
    SILENT_ECO("Eco Soft", "Ultra-low power 8ms gentle tick", 72)
}

enum class ControllerThermalMode(val label: String, val maxPollingHz: Int) {
    ULTRA_250HZ("Ultra 250Hz", 250),
    BALANCED_125HZ("Balanced 125Hz", 125),
    ECO_60HZ("Eco 60Hz", 60)
}

@Serializable
data class ControllerDeviceSpecs(
    val modelName: String = "Android Device",
    val totalRamMb: Long = 4096L,
    val availRamMb: Long = 2048L,
    val cpuCores: Int = 8,
    val refreshRateHz: Int = 60,
    val screenWidthPx: Int = 1080,
    val screenHeightPx: Int = 2400,
    val thermalStatusLabel: String = "Nominal",
    val thermalSeverity: Int = 0, // 0=none, 1=light, 2=moderate, 3+=severe
    val deviceBatteryPercent: Int = 85,
    val recommendedPollingHz: Int = 125,
    val recommendedPredictionMs: Float = 14f,
    val deviceTierLabel: String = "Balanced High-Refresh"
)

data class ControllerProfile(
    val id: String = UUID.randomUUID().toString(),
    val userId: String = "local_offline_user",
    val name: String,
    val category: ControllerProfileCategory = ControllerProfileCategory.SYSTEM_NAVIGATION,
    val cursorSensitivity: Float = 1.35f,
    val touchpadSensitivity: Float = 1.45f,
    val deadzone: Float = 0.08f,
    val predictionHorizonMs: Float = 14f,
    val smoothingFactor: Float = 0.28f,
    val hapticPreset: HapticProfilePreset = HapticProfilePreset.PRECISION_MICRO,
    val pollingCapHz: Int = 125,
    val buttonMappings: Map<DualShock4Button, ControllerMappedAction> = defaultMappingsFor(category),
    val isActive: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val syncedToCloud: Boolean = false
) {
    fun encodeMappingsJson(): String {
        val raw = buttonMappings.entries.associate { (k, v) -> k.name to v.name }
        return jsonCodec.encodeToString(raw)
    }

    companion object {
        private val jsonCodec = Json { ignoreUnknownKeys = true }

        fun decodeMappingsJson(
            rawJson: String,
            fallbackCategory: ControllerProfileCategory = ControllerProfileCategory.SYSTEM_NAVIGATION
        ): Map<DualShock4Button, ControllerMappedAction> {
            val base = defaultMappingsFor(fallbackCategory).toMutableMap()
            if (rawJson.isBlank()) return base
            runCatching {
                val decoded = jsonCodec.decodeFromString<Map<String, String>>(rawJson)
                decoded.forEach { (btnKey, actKey) ->
                    val btn = runCatching { DualShock4Button.valueOf(btnKey) }.getOrNull()
                    val act = runCatching { ControllerMappedAction.valueOf(actKey) }.getOrNull()
                    if (btn != null && act != null) {
                        base[btn] = act
                    }
                }
            }
            return base
        }

        fun defaultMappingsFor(category: ControllerProfileCategory): Map<DualShock4Button, ControllerMappedAction> {
            return when (category) {
                ControllerProfileCategory.SYSTEM_NAVIGATION -> mapOf(
                    DualShock4Button.CROSS to ControllerMappedAction.MOUSE_LEFT_CLICK,
                    DualShock4Button.CIRCLE to ControllerMappedAction.BACK,
                    DualShock4Button.SQUARE to ControllerMappedAction.RECENTS,
                    DualShock4Button.TRIANGLE to ControllerMappedAction.SARAH_VOICE_TALK,
                    DualShock4Button.L1 to ControllerMappedAction.SWIPE_LEFT,
                    DualShock4Button.R1 to ControllerMappedAction.SWIPE_RIGHT,
                    DualShock4Button.L2 to ControllerMappedAction.SCROLL_DOWN,
                    DualShock4Button.R2 to ControllerMappedAction.SCROLL_UP,
                    DualShock4Button.PS to ControllerMappedAction.HOME,
                    DualShock4Button.TOUCHPAD_CLICK to ControllerMappedAction.MOUSE_LEFT_CLICK,
                    DualShock4Button.OPTIONS to ControllerMappedAction.TOGGLE_OVERLAY,
                    DualShock4Button.SHARE to ControllerMappedAction.TOGGLE_CURSOR,
                    DualShock4Button.L3 to ControllerMappedAction.SARAH_VOICE_TALK,
                    DualShock4Button.R3 to ControllerMappedAction.MEDIA_PLAY_PAUSE
                )

                ControllerProfileCategory.GAMING_PRECISION -> mapOf(
                    DualShock4Button.CROSS to ControllerMappedAction.MOUSE_LEFT_CLICK,
                    DualShock4Button.CIRCLE to ControllerMappedAction.MOUSE_RIGHT_BACK,
                    DualShock4Button.SQUARE to ControllerMappedAction.DPAD_SELECT,
                    DualShock4Button.TRIANGLE to ControllerMappedAction.SARAH_VOICE_TALK,
                    DualShock4Button.L1 to ControllerMappedAction.SCROLL_DOWN,
                    DualShock4Button.R1 to ControllerMappedAction.SCROLL_UP,
                    DualShock4Button.L2 to ControllerMappedAction.MOUSE_RIGHT_BACK,
                    DualShock4Button.R2 to ControllerMappedAction.MOUSE_LEFT_CLICK,
                    DualShock4Button.PS to ControllerMappedAction.TOGGLE_OVERLAY,
                    DualShock4Button.TOUCHPAD_CLICK to ControllerMappedAction.TOGGLE_CURSOR,
                    DualShock4Button.OPTIONS to ControllerMappedAction.TOGGLE_OVERLAY,
                    DualShock4Button.SHARE to ControllerMappedAction.RECENTS
                )

                ControllerProfileCategory.PRODUCTIVITY -> mapOf(
                    DualShock4Button.CROSS to ControllerMappedAction.MOUSE_LEFT_CLICK,
                    DualShock4Button.CIRCLE to ControllerMappedAction.BACK,
                    DualShock4Button.SQUARE to ControllerMappedAction.SARAH_VOICE_TALK,
                    DualShock4Button.TRIANGLE to ControllerMappedAction.TOGGLE_OVERLAY,
                    DualShock4Button.L1 to ControllerMappedAction.SWIPE_LEFT,
                    DualShock4Button.R1 to ControllerMappedAction.SWIPE_RIGHT,
                    DualShock4Button.L2 to ControllerMappedAction.SCROLL_DOWN,
                    DualShock4Button.R2 to ControllerMappedAction.SCROLL_UP,
                    DualShock4Button.PS to ControllerMappedAction.HOME,
                    DualShock4Button.TOUCHPAD_CLICK to ControllerMappedAction.MOUSE_LEFT_CLICK,
                    DualShock4Button.OPTIONS to ControllerMappedAction.MEDIA_PLAY_PAUSE,
                    DualShock4Button.SHARE to ControllerMappedAction.TOGGLE_CURSOR
                )
            }
        }

        fun defaultPresets(userId: String): List<ControllerProfile> = listOf(
            ControllerProfile(
                id = "ds4_nav_default",
                userId = userId,
                name = "System Navigation",
                category = ControllerProfileCategory.SYSTEM_NAVIGATION,
                cursorSensitivity = 1.35f,
                touchpadSensitivity = 1.45f,
                deadzone = 0.08f,
                predictionHorizonMs = 14f,
                smoothingFactor = 0.28f,
                hapticPreset = HapticProfilePreset.PRECISION_MICRO,
                pollingCapHz = 125,
                buttonMappings = defaultMappingsFor(ControllerProfileCategory.SYSTEM_NAVIGATION),
                isActive = true
            ),
            ControllerProfile(
                id = "ds4_fps_gaming",
                userId = userId,
                name = "Zero-Lag Gaming",
                category = ControllerProfileCategory.GAMING_PRECISION,
                cursorSensitivity = 1.85f,
                touchpadSensitivity = 1.75f,
                deadzone = 0.05f,
                predictionHorizonMs = 18f,
                smoothingFactor = 0.18f,
                hapticPreset = HapticProfilePreset.DUALSENSE_TACTILE,
                pollingCapHz = 250,
                buttonMappings = defaultMappingsFor(ControllerProfileCategory.GAMING_PRECISION),
                isActive = false
            ),
            ControllerProfile(
                id = "ds4_productivity",
                userId = userId,
                name = "Minimalist Desk",
                category = ControllerProfileCategory.PRODUCTIVITY,
                cursorSensitivity = 1.15f,
                touchpadSensitivity = 1.25f,
                deadzone = 0.10f,
                predictionHorizonMs = 11f,
                smoothingFactor = 0.34f,
                hapticPreset = HapticProfilePreset.SILENT_ECO,
                pollingCapHz = 125,
                buttonMappings = defaultMappingsFor(ControllerProfileCategory.PRODUCTIVITY),
                isActive = false
            )
        )
    }
}

sealed interface ControllerDispatchedGesture {
    data class Tap(val x: Float, val y: Float) : ControllerDispatchedGesture
    data class LongPress(
        val x: Float,
        val y: Float,
        val durationMs: Long = 560L
    ) : ControllerDispatchedGesture

    data class Swipe(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val durationMs: Long = 180L
    ) : ControllerDispatchedGesture

    data class DragStroke(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val durationMs: Long = 220L
    ) : ControllerDispatchedGesture

    data class TouchHoldStart(val x: Float, val y: Float) : ControllerDispatchedGesture
    data class TouchHoldMove(val x: Float, val y: Float) : ControllerDispatchedGesture
    data class TouchHoldEnd(val x: Float, val y: Float) : ControllerDispatchedGesture

    data object GlobalBack : ControllerDispatchedGesture
    data object GlobalHome : ControllerDispatchedGesture
    data object GlobalRecents : ControllerDispatchedGesture
    data object MediaPlayPause : ControllerDispatchedGesture
}

data class DualShock4StateSnapshot(
    val connected: Boolean = false,
    val connectionTransport: String = "Standby (Bluetooth / USB HID)",
    val deviceName: String = "DualShock 4 Wireless Controller",
    val vendorId: Int = 0,
    val productId: Int = 0,
    val controllerBatteryPct: Int = 100,
    val isBatteryCharging: Boolean = false,
    val lowBatteryThresholdPct: Int = 20,
    val lowBatteryAlert: Boolean = false,
    val cursorX: Float = 540f,
    val cursorY: Float = 1100f,
    val predictedX: Float = 540f,
    val predictedY: Float = 1100f,
    val velocityX: Float = 0f,
    val velocityY: Float = 0f,
    val predictedLatencySavedMs: Float = 0f,
    val quantumCoherence: Double = 0.92,
    val effectivePollingHz: Int = 125,
    val thermalGovernorActive: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val cursorEnabled: Boolean = true,
    val isDragPressed: Boolean = false,
    val overlayVisible: Boolean = false,
    val isOfflineMode: Boolean = false,
    val isSyncingCloud: Boolean = false,
    val cloudSyncNote: String = "Local cache ready",
    val bluetoothPermissionGranted: Boolean = false,
    val lastDispatchedAction: String = "Ready",
    val activeButtons: Set<DualShock4Button> = emptySet(),
    val deviceSpecs: ControllerDeviceSpecs = ControllerDeviceSpecs(),
    val headTrackingActive: Boolean = false,
    val dwellProgress: Float = 0f
)
